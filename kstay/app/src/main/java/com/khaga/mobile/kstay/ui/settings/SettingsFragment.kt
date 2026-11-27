package com.khaga.mobile.kstay.ui.settings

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
import androidx.navigation.navOptions
import com.khaga.mobile.kstay.R
import com.khaga.mobile.kstay.data.backup.BackupRepository
import com.khaga.mobile.kstay.data.license.AppAccess
import com.khaga.mobile.kstay.data.license.LicenseRepository
import com.khaga.mobile.kstay.data.print.PrintRepository
import com.khaga.mobile.kstay.data.print.PrinterSettings
import com.khaga.mobile.kstay.data.print.PrinterType
import com.khaga.mobile.kstay.data.local.entity.RoomEntity
import com.khaga.mobile.kstay.data.repository.AuthRepository
import com.khaga.mobile.kstay.data.repository.SetupRepository
import com.khaga.mobile.kstay.databinding.FragmentSettingsBinding
import com.khaga.mobile.kstay.databinding.PartSettingRowBinding
import com.khaga.mobile.kstay.ui.common.collectWhileStarted
import com.khaga.mobile.kstay.util.Dates
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** FR-14 — the hub for hotel, rooms, users, sources, reports and backup. */
@AndroidEntryPoint
class SettingsFragment : Fragment() {

    private var binding: FragmentSettingsBinding? = null
    private val viewModel: SettingsViewModel by viewModels()

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, state: Bundle?): View =
        FragmentSettingsBinding.inflate(inflater, container, false).also { binding = it }.root

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val b = binding ?: return

        b.lockNow.setOnClickListener {
            viewModel.lock()
            findNavController().navigate(
                R.id.lockFragment,
                null,
                navOptions { popUpTo(R.id.nav_graph) { inclusive = true } },
            )
        }

        b.aboutLine.text = getString(R.string.about_line, com.khaga.mobile.kstay.BuildConfig.VERSION_NAME)

        viewModel.access.collectWhileStarted(viewLifecycleOwner) {
            b.readOnlyBanner.isVisible = it == AppAccess.READ_ONLY
        }

        viewModel.state.collectWhileStarted(viewLifecycleOwner) { state ->
            b.toolbar.subtitle = state.hotelName
            b.backupStatus.text = state.backupLine
            b.backupStatus.setTextColor(
                requireContext().getColor(if (state.backupStale) R.color.red else R.color.muted),
            )
            renderRows(state, viewModel.printerLine.value)
        }

        // The rest of this screen is loaded once, but the printer can be changed
        // and come straight back here, so that row follows its settings instead
        // of showing the previous printer until the app restarts.
        viewModel.printerLine.collectWhileStarted(viewLifecycleOwner) { line ->
            renderRows(viewModel.state.value, line)
        }
    }

    private fun renderRows(state: SettingsState, printerLine: String) {
        val b = binding ?: return
        b.settingRows.removeAllViews()

        fun row(title: Int, subtitle: String, destination: Int, ownerOnly: Boolean = true) {
            if (ownerOnly && !state.isOwner) return
            val rowBinding = PartSettingRowBinding.inflate(layoutInflater, b.settingRows, true)
            rowBinding.rowTitle.setText(title)
            rowBinding.rowSubtitle.text = subtitle
            rowBinding.root.setOnClickListener { findNavController().navigate(destination) }
        }

        row(R.string.hotel_profile, state.hotelAddress, R.id.hotelProfileFragment)
        row(R.string.your_rooms, getString(R.string.room_count, state.roomCount), R.id.roomsFragment)
        row(R.string.users_and_pin, state.ownerName, R.id.usersFragment)
        row(R.string.sources_and_commission, state.sourceNames, R.id.sourcesFragment)
        row(R.string.reports, getString(R.string.revenue_by_source), R.id.reportsFragment, ownerOnly = false)
        row(R.string.printer, printerLine, R.id.printerFragment)
        row(R.string.backup_and_restore, state.accountLine, R.id.backupFragment)
    }

    override fun onDestroyView() {
        binding = null
        super.onDestroyView()
    }
}

data class SettingsState(
    val hotelName: String = "",
    val hotelAddress: String = "",
    val roomCount: Int = 0,
    val ownerName: String = "",
    val sourceNames: String = "",
    val accountLine: String = "",
    val backupLine: String = "",
    val backupStale: Boolean = false,
    val isOwner: Boolean = true,
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val setupRepository: SetupRepository,
    private val backupRepository: BackupRepository,
    private val printRepository: PrintRepository,
    private val authRepository: AuthRepository,
    licenseRepository: LicenseRepository,
) : ViewModel() {

    val access: StateFlow<AppAccess> = licenseRepository.access

    private val _state = MutableStateFlow(SettingsState())
    val state: StateFlow<SettingsState> = _state

    init {
        viewModelScope.launch {
            val hotel = setupRepository.hotel()
            val sources = setupRepository.activeSources()
            val last = backupRepository.lastBackupAt()

            _state.value = SettingsState(
                hotelName = hotel?.name.orEmpty(),
                hotelAddress = hotel?.address.orEmpty(),
                roomCount = setupRepository.roomCount(),
                ownerName = setupRepository.owner()?.name.orEmpty(),
                sourceNames = sources.joinToString(" · ") { it.name },
                accountLine = backupRepository.accountName() ?: "",
                backupLine = last?.let { "Last backup ${Dates.timestamp(it)}" } ?: "Not backed up yet",
                backupStale = backupRepository.isStale(),
                isOwner = authRepository.isOwner,
            )
        }
    }

    /** Follows the stored printer settings, so the row is never a version behind. */
    val printerLine: StateFlow<String> = printRepository.settings
        .map { describe(it) }
        .stateIn(
            viewModelScope,
            SharingStarted.Eagerly,
            describe(printRepository.settings.value),
        )

    /** "58 mm Bluetooth - Thermal 58" or, before setup, what is still missing. */
    private fun describe(settings: PrinterSettings): String {
        return when {
            !settings.configured -> "Not set up"
            settings.type == PrinterType.BLUETOOTH ->
                settings.paperWidth.label + " Bluetooth · " +
                    settings.bluetoothName.ifBlank { settings.bluetoothAddress }
            settings.type == PrinterType.NETWORK ->
                settings.paperWidth.label + " Wi-Fi · " + settings.ip + ":" + settings.port
            settings.type == PrinterType.USB ->
                settings.paperWidth.label + " USB · " +
                    settings.usbName.ifBlank { "printer" }
            else -> "Android printer · " + settings.pdfPaperSize.label
        }
    }

    fun lock() = authRepository.lock()

    companion object {
        val MAX_ROOMS = RoomEntity.MAX_ROOMS
    }
}
