package com.khaga.mobile.kstay.ui.checkout

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.fragment.findNavController
import com.khaga.mobile.kstay.R
import com.khaga.mobile.kstay.data.local.entity.PrintLogEntity
import com.khaga.mobile.kstay.data.print.PrintRepository
import com.khaga.mobile.kstay.data.print.PrinterSettings
import com.khaga.mobile.kstay.databinding.FragmentBillBinding
import com.khaga.mobile.kstay.domain.print.BillData
import com.khaga.mobile.kstay.domain.print.BillRenderer
import com.khaga.mobile.kstay.domain.print.PrintResult
import com.khaga.mobile.kstay.ui.common.addDivider
import com.khaga.mobile.kstay.ui.common.addKeyValue
import com.khaga.mobile.kstay.ui.common.collectWhileStarted
import com.khaga.mobile.kstay.ui.common.message
import com.khaga.mobile.kstay.ui.common.snack
import com.khaga.mobile.kstay.util.Dates
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject

/**
 * The bill on screen, on paper and as a PDF (FR-9, FR-15).
 *
 * Everything here renders the one [BillData] the printers are handed, so the
 * figures the guest reads on the phone are the figures that come out of the
 * printer (PN-5).
 */
@AndroidEntryPoint
class BillFragment : Fragment() {

    private var binding: FragmentBillBinding? = null
    private val viewModel: BillViewModel by viewModels()

    private val bookingId: Long get() = arguments?.getLong("bookingId") ?: 0L

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, state: Bundle?): View =
        FragmentBillBinding.inflate(inflater, container, false).also { binding = it }.root

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val b = binding ?: return
        b.toolbar.title = getString(R.string.bill_pdf)
        b.toolbar.setNavigationOnClickListener { findNavController().popBackStack() }

        viewModel.load(bookingId)

        b.printBill.setOnClickListener { viewModel.print(bookingId, requireActivity()) }
        // PR-1: the long press is how staff reach a different printer.
        b.printBill.setOnLongClickListener {
            findNavController().navigate(R.id.printerFragment)
            true
        }
        b.shareBill.setOnClickListener { viewModel.share(bookingId) }

        viewModel.state.collectWhileStarted(viewLifecycleOwner) { state ->
            val bill = state.bill ?: return@collectWhileStarted
            render(bill, state.settings)
            b.printBill.isEnabled = !state.printing
        }

        // PR-8 — what was printed, when, and by whom.
        viewModel.history(bookingId).collectWhileStarted(viewLifecycleOwner) { all ->
            // This card is about the bill, so advance receipts are not counted.
            val bills = all.filter { it.docKind == PrintLogEntity.DOC_BILL }
            b.printHistory.isVisible = bills.isNotEmpty()
            bills.firstOrNull()?.let { latest ->
                b.printHistory.text = getString(
                    R.string.print_history,
                    bills.sumOf { it.copies },
                    Dates.timestamp(latest.printedAt),
                )
            }
        }

        viewModel.events.collectWhileStarted(viewLifecycleOwner) { event ->
            when (event) {
                is BillEvent.Share -> sharePdf(event.file)
                is BillEvent.Printed -> view.snack(getString(R.string.printed))
                is BillEvent.Error -> view.snack(event.message)
            }
        }
    }

    private fun render(bill: BillData, settings: PrinterSettings) {
        val b = binding ?: return

        b.hotelName.text = bill.hotel.name
        b.hotelMeta.text = buildString {
            append(bill.hotel.address)
            if (bill.hotel.phone.isNotBlank()) append("\nPhone ").append(bill.hotel.phone)
            if (settings.printGstin && !bill.hotel.gstin.isNullOrBlank()) {
                append(" · GSTIN ").append(bill.hotel.gstin)
            }
        }

        b.duplicateBadge.isVisible = bill.duplicate
        b.billNoLine.text = getString(R.string.bill_no_line, bill.billNo, Dates.timestamp(bill.printedAt))

        b.billTo.text = listOf(bill.guest.name, bill.guest.mobile)
            .filter { it.isNotBlank() }
            .joinToString(" · ")

        b.stayLine.text = getString(
            R.string.bill_stay_line,
            bill.stay.roomNumbers.joinToString(", "),
            Dates.dayMonthYear(bill.stay.checkInDay),
            Dates.dayMonthYear(bill.stay.checkOutDay),
            bill.stay.nights,
        )

        b.billLines.removeAllViews()
        bill.lines.forEach { b.billLines.addKeyValue(it.label, money(it.amount, settings)) }
        if (bill.discount != 0L) {
            b.billLines.addKeyValue(getString(R.string.discount), money(-bill.discount, settings))
        }
        bill.taxes.forEach { b.billLines.addKeyValue(it.label, money(it.amount, settings)) }

        b.billLines.addDivider()
        b.billLines.addKeyValue(getString(R.string.total), money(bill.total, settings), bold = true)

        bill.payments.forEach {
            b.billLines.addKeyValue(
                Dates.dayMonth(it.day) + " · " + it.modeLabel,
                money(it.amount, settings),
            )
        }

        b.billLines.addDivider()
        b.billLines.addKeyValue(
            getString(if (bill.balance > 0) R.string.balance else R.string.paid_in_full),
            money(if (bill.balance > 0) bill.balance else bill.paid, settings),
            bold = true,
        )
    }

    /** The owner's chosen symbol, so the screen reads like the paper does. */
    private fun money(paise: Long, settings: PrinterSettings): String =
        settings.currency.symbol + " " + BillRenderer.amount(paise)

    private fun sharePdf(file: File) {
        val uri = viewModel.shareUri(file)
        val intent = Intent(Intent.ACTION_SEND)
            .setType("application/pdf")
            .putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        startActivity(Intent.createChooser(intent, getString(R.string.share_bill)))
    }

    override fun onDestroyView() {
        binding = null
        super.onDestroyView()
    }
}

data class BillState(
    val bill: BillData? = null,
    val settings: PrinterSettings = PrinterSettings(),
    val printing: Boolean = false,
)

sealed interface BillEvent {
    data class Share(val file: File) : BillEvent
    data object Printed : BillEvent
    data class Error(val message: String) : BillEvent
}

@HiltViewModel
class BillViewModel @Inject constructor(
    private val printRepository: PrintRepository,
    @ApplicationContext private val context: Context,
) : ViewModel() {

    private val _state = MutableStateFlow(BillState())
    val state: StateFlow<BillState> = _state

    private val _events = MutableSharedFlow<BillEvent>()
    val events: SharedFlow<BillEvent> = _events

    fun load(bookingId: Long) {
        viewModelScope.launch {
            _state.value = _state.value.copy(
                bill = printRepository.billFor(bookingId),
                settings = printRepository.settings.value,
            )
        }
    }

    fun print(bookingId: Long, activity: Activity) {
        if (_state.value.printing) return
        _state.value = _state.value.copy(printing = true)
        viewModelScope.launch {
            val result = printRepository.printBill(bookingId, activity)
            _state.value = _state.value.copy(printing = false)
            when (result) {
                is PrintResult.Success -> {
                    _events.emit(BillEvent.Printed)
                    // The reprint that follows must say DUPLICATE.
                    load(bookingId)
                }
                is PrintResult.Failed ->
                    _events.emit(
                        BillEvent.Error(result.reason.message(context, printRepository.settings.value)),
                    )
            }
        }
    }

    fun share(bookingId: Long) {
        viewModelScope.launch {
            runCatching { printRepository.pdfFor(bookingId) }
                .onSuccess { file ->
                    if (file == null) {
                        _events.emit(BillEvent.Error(context.getString(R.string.print_err_printer)))
                    } else {
                        _events.emit(BillEvent.Share(file))
                    }
                }
                .onFailure {
                    _events.emit(BillEvent.Error(it.message ?: "Could not create the PDF"))
                }
        }
    }

    fun shareUri(file: File) = printRepository.shareUri(file)

    fun history(bookingId: Long) = printRepository.printHistory(bookingId)
}
