package com.khaga.mobile.kstay.ui.settings

import android.Manifest
import android.content.Context
import android.bluetooth.BluetoothAdapter
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.fragment.findNavController
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.khaga.mobile.kstay.R
import com.khaga.mobile.kstay.data.print.CurrencyStyle
import com.khaga.mobile.kstay.data.print.PairedPrinter
import com.khaga.mobile.kstay.data.print.PaperWidth
import com.khaga.mobile.kstay.data.print.PdfPaperSize
import com.khaga.mobile.kstay.data.print.PrintRepository
import com.khaga.mobile.kstay.data.print.PrinterSettings
import com.khaga.mobile.kstay.data.print.PrinterType
import com.khaga.mobile.kstay.data.print.UsbPrinter
import com.khaga.mobile.kstay.databinding.FragmentPrinterBinding
import com.khaga.mobile.kstay.domain.print.PrintResult
import com.khaga.mobile.kstay.ui.common.collectWhileStarted
import com.khaga.mobile.kstay.ui.common.message
import com.khaga.mobile.kstay.ui.common.setValue
import com.khaga.mobile.kstay.ui.common.snack
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * More > Printer (PR-6, PR-7).
 *
 * Only the fields that matter for the chosen printer type are on screen: an
 * owner setting up a Bluetooth printer is never asked for an IP address.
 */
@AndroidEntryPoint
class PrinterFragment : Fragment() {

    private var binding: FragmentPrinterBinding? = null
    private val viewModel: PrinterViewModel by viewModels()

    /** Edited in place as the owner taps around, written only on Save. */
    private var draft = PrinterSettings()

    private val askBluetooth = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) showDevicePicker() else view?.snack(getString(R.string.print_err_permission))
    }

    private val enableBluetooth = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) {
        if (viewModel.bluetoothOn()) showDevicePicker()
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, state: Bundle?): View =
        FragmentPrinterBinding.inflate(inflater, container, false).also { binding = it }.root

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val b = binding ?: return
        b.toolbar.setNavigationOnClickListener { findNavController().popBackStack() }

        draft = viewModel.current()
        bindDropdowns()
        render()

        b.bluetoothDevice.setOnClickListener { pickBluetoothDevice() }
        b.usbDevice.setOnClickListener { pickUsbDevice() }
        b.testPrint.setOnClickListener {
            commitTypedFields()
            viewModel.save(draft)
            viewModel.testPrint(requireActivity())
        }
        b.save.setOnClickListener {
            commitTypedFields()
            viewModel.save(draft)
            view.snack(getString(R.string.printer_saved))
            findNavController().popBackStack()
        }

        viewModel.events.collectWhileStarted(viewLifecycleOwner) { event ->
            when (event) {
                is PrinterEvent.Printed -> view.snack(getString(R.string.printed))
                is PrinterEvent.Failed -> view.snack(event.reason)
            }
        }
    }

    /* ---------------- dropdowns ---------------- */

    private fun bindDropdowns() {
        val b = binding ?: return

        b.printerType.setAdapter(adapter(PrinterType.entries.map { it.label() }))
        b.printerType.setOnItemClickListener { _, _, index, _ ->
            // Keep an address typed but not yet saved: render() is about to
            // overwrite the fields from the draft.
            commitTypedFields()
            draft = draft.copy(type = PrinterType.entries[index])
            render()
        }

        b.paperWidth.setAdapter(adapter(PaperWidth.entries.map { it.label }))
        b.paperWidth.setOnItemClickListener { _, _, index, _ ->
            draft = draft.copy(paperWidth = PaperWidth.entries[index])
        }

        b.pdfSize.setAdapter(adapter(PdfPaperSize.entries.map { it.label }))
        b.pdfSize.setOnItemClickListener { _, _, index, _ ->
            draft = draft.copy(pdfPaperSize = PdfPaperSize.entries[index])
        }

        b.copies.setAdapter(adapter((1..PrinterSettings.MAX_COPIES).map { it.toString() }))
        b.copies.setOnItemClickListener { _, _, index, _ ->
            draft = draft.copy(copies = index + 1)
        }

        b.currency.setAdapter(adapter(CurrencyStyle.entries.map { it.label }))
        b.currency.setOnItemClickListener { _, _, index, _ ->
            draft = draft.copy(currency = CurrencyStyle.entries[index])
        }

        b.codePage.setAdapter(adapter(CODE_PAGES.map { it?.toString() ?: getString(R.string.code_page_default) }))
        b.codePage.setOnItemClickListener { _, _, index, _ ->
            draft = draft.copy(codePage = CODE_PAGES[index])
        }

        b.cutPaper.setOnCheckedChangeListener { _, checked -> draft = draft.copy(cutPaper = checked) }
        b.printGstin.setOnCheckedChangeListener { _, checked -> draft = draft.copy(printGstin = checked) }
        b.maskMobile.setOnCheckedChangeListener { _, checked -> draft = draft.copy(maskGuestMobile = checked) }
    }

    private fun adapter(items: List<String>) =
        ArrayAdapter(requireContext(), android.R.layout.simple_list_item_1, items)

    /** Puts [draft] on screen, and shows only the fields this type uses. */
    private fun render() {
        val b = binding ?: return

        b.printerType.setValue(draft.type.label())
        b.bluetoothGroup.isVisible = draft.type == PrinterType.BLUETOOTH
        b.networkGroup.isVisible = draft.type == PrinterType.NETWORK
        b.usbGroup.isVisible = draft.type == PrinterType.USB
        b.paperWidthField.isVisible = draft.isThermal
        b.codePageField.isVisible = draft.isThermal
        b.cutPaper.isVisible = draft.isThermal
        b.pdfSizeField.isVisible = draft.type == PrinterType.ANDROID
        // The Android print dialog asks for copies itself.
        b.copies.isEnabled = draft.isThermal

        b.bluetoothDevice.setValue(
            draft.bluetoothName.ifBlank { draft.bluetoothAddress },
        )
        b.usbDevice.setValue(usbLabel())
        b.printerIp.setValue(draft.ip)
        b.printerPort.setValue(draft.port.toString())
        b.paperWidth.setValue(draft.paperWidth.label)
        b.pdfSize.setValue(draft.pdfPaperSize.label)
        b.copies.setValue(draft.copies.toString())
        b.currency.setValue(draft.currency.label)
        b.codePage.setValue(draft.codePage?.toString() ?: getString(R.string.code_page_default))
        b.gstRate.setValue(draft.gstRatePercent.toString())
        b.footerText.setValue(draft.footerText)
        b.cutPaper.isChecked = draft.cutPaper
        b.printGstin.isChecked = draft.printGstin
        b.maskMobile.isChecked = draft.maskGuestMobile
    }

    /** Free-text fields are read when they are needed, not on every keystroke. */
    private fun commitTypedFields() {
        val b = binding ?: return
        draft = draft.copy(
            ip = b.printerIp.text.toString().trim(),
            port = b.printerPort.text.toString().trim().toIntOrNull() ?: PrinterSettings.DEFAULT_PORT,
            footerText = b.footerText.text.toString().trim().ifBlank { PrinterSettings.DEFAULT_FOOTER },
            gstRatePercent = b.gstRate.text.toString().trim().toDoubleOrNull()
                ?.coerceIn(0.0, MAX_GST_RATE)
                ?: PrinterSettings.DEFAULT_GST_RATE,
        )
    }

    /* ---------------- Bluetooth ---------------- */

    private fun pickBluetoothDevice() {
        if (!viewModel.bluetoothAvailable()) {
            view?.snack(getString(R.string.print_err_device_not_found))
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !viewModel.hasBluetoothPermission()) {
            askBluetooth.launch(Manifest.permission.BLUETOOTH_CONNECT)
            return
        }
        if (!viewModel.bluetoothOn()) {
            enableBluetooth.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
            return
        }
        showDevicePicker()
    }

    private fun showDevicePicker() {
        val devices = viewModel.pairedPrinters()
        if (devices.isEmpty()) {
            MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.bluetooth_device)
                .setMessage(R.string.bluetooth_none_paired)
                .setPositiveButton(R.string.open_settings) { _, _ ->
                    startActivity(Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS))
                }
                .setNegativeButton(R.string.cancel, null)
                .show()
            return
        }
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.choose_printer)
            .setItems(devices.map { it.label() }.toTypedArray()) { _, index ->
                val chosen = devices[index]
                draft = draft.copy(bluetoothAddress = chosen.address, bluetoothName = chosen.name)
                render()
            }
            .show()
    }

    /* ---------------- USB ---------------- */

    private fun usbLabel(): String = when {
        !draft.usbConfigured -> ""
        draft.usbName.isBlank() ->
            "%04x:%04x".format(draft.usbVendorId, draft.usbProductId)
        else -> draft.usbName + "  (" +
            "%04x:%04x".format(draft.usbVendorId, draft.usbProductId) + ")"
    }

    /**
     * Lists what is plugged in right now.
     *
     * Access is asked for here so the owner finds out during setup rather than
     * in front of a guest, but it is asked for again at print time: Android
     * withdraws USB permission when the cable is pulled.
     */
    private fun pickUsbDevice() {
        if (!viewModel.usbAvailable()) {
            view?.snack(getString(R.string.usb_no_host))
            return
        }
        val devices = viewModel.attachedUsbPrinters()
        if (devices.isEmpty()) {
            MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.usb_device)
                .setMessage(R.string.usb_none_attached)
                .setPositiveButton(R.string.ok, null)
                .show()
            return
        }
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.choose_printer)
            .setItems(devices.map { it.label() }.toTypedArray()) { _, index ->
                val chosen = devices[index]
                draft = draft.copy(
                    usbVendorId = chosen.vendorId,
                    usbProductId = chosen.productId,
                    usbName = chosen.name,
                )
                render()
                // Saving first means the request asks about the device just picked.
                viewModel.save(draft)
                viewModel.requestUsbPermission()
            }
            .show()
    }

    override fun onDestroyView() {
        binding = null
        super.onDestroyView()
    }

    private companion object {
        /** `null` means "leave the printer on its own default". */
        val CODE_PAGES: List<Int?> = listOf(null, 437, 850, 852, 858, 860, 863, 865, 1252)
        const val MAX_GST_RATE = 50.0
    }
}

private fun PairedPrinter.label(): String = name + "  (" + address + ")"

private fun UsbPrinter.label(): String =
    name + "  (" + idLabel + (if (printerClass) ")" else ", vendor class)")

fun PrinterType.label(): String = when (this) {
    PrinterType.BLUETOOTH -> "Bluetooth receipt printer"
    PrinterType.NETWORK -> "Wi-Fi receipt printer"
    PrinterType.USB -> "USB receipt printer (OTG)"
    PrinterType.ANDROID -> "Normal printer (Android)"
}

sealed interface PrinterEvent {
    data object Printed : PrinterEvent
    data class Failed(val reason: String) : PrinterEvent
}

@HiltViewModel
class PrinterViewModel @Inject constructor(
    private val printRepository: PrintRepository,
    @ApplicationContext private val context: Context,
) : ViewModel() {

    private val _events = MutableSharedFlow<PrinterEvent>()
    val events: SharedFlow<PrinterEvent> = _events

    fun current(): PrinterSettings = printRepository.settings.value

    fun save(value: PrinterSettings) = printRepository.save(value)

    fun pairedPrinters() = printRepository.pairedPrinters()

    fun attachedUsbPrinters() = printRepository.attachedUsbPrinters()

    fun usbAvailable() = printRepository.usbAvailable()

    /** Fire and forget: the result shows up as the system permission dialog. */
    fun requestUsbPermission() {
        viewModelScope.launch { printRepository.requestUsbPermission() }
    }

    fun bluetoothAvailable() = printRepository.bluetoothAvailable()

    fun bluetoothOn() = printRepository.bluetoothOn()

    fun hasBluetoothPermission() = printRepository.hasBluetoothPermission()

    fun testPrint(activity: android.app.Activity) {
        viewModelScope.launch {
            when (val result = printRepository.testPrint(activity)) {
                is PrintResult.Success -> _events.emit(PrinterEvent.Printed)
                is PrintResult.Failed ->
                    _events.emit(PrinterEvent.Failed(result.reason.message(context, current())))
            }
        }
    }
}
