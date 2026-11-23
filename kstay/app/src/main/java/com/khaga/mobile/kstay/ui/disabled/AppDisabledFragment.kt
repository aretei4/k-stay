package com.khaga.mobile.kstay.ui.disabled

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.OnBackPressedCallback
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.fragment.findNavController
import androidx.navigation.navOptions
import com.khaga.mobile.kstay.R
import com.khaga.mobile.kstay.data.backup.BackupRepository
import com.khaga.mobile.kstay.data.backup.BackupResult
import com.khaga.mobile.kstay.data.license.AppAccess
import com.khaga.mobile.kstay.data.license.LicenseRepository
import com.khaga.mobile.kstay.data.local.entity.HotelEntity
import com.khaga.mobile.kstay.databinding.FragmentAppDisabledBinding
import com.khaga.mobile.kstay.ui.common.collectWhileStarted
import com.khaga.mobile.kstay.ui.common.snack
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Shown when the remote status is DISABLED. Backup and export stay available so
 * a hotel's data is never held hostage (NFR-10).
 */
@AndroidEntryPoint
class AppDisabledFragment : Fragment() {

    private var binding: FragmentAppDisabledBinding? = null
    private val viewModel: AppDisabledViewModel by viewModels()

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, state: Bundle?): View =
        FragmentAppDisabledBinding.inflate(inflater, container, false).also { binding = it }.root

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val b = binding ?: return

        requireActivity().onBackPressedDispatcher.addCallback(
            viewLifecycleOwner,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() = requireActivity().finish()
            },
        )

        viewModel.message.collectWhileStarted(viewLifecycleOwner) { message ->
            if (!message.isNullOrBlank()) b.disabledMessage.text = message
        }

        b.checkAgain.setOnClickListener { viewModel.checkAgain() }
        b.backupMyData.setOnClickListener { viewModel.backupNow() }

        viewModel.events.collectWhileStarted(viewLifecycleOwner) { event ->
            when (event) {
                is DisabledEvent.Message -> view.snack(event.text)
                DisabledEvent.Released -> findNavController().navigate(
                    R.id.splashFragment,
                    null,
                    navOptions { popUpTo(R.id.nav_graph) { inclusive = true } },
                )
            }
        }
    }

    override fun onDestroyView() {
        binding = null
        super.onDestroyView()
    }
}

sealed interface DisabledEvent {
    data class Message(val text: String) : DisabledEvent
    data object Released : DisabledEvent
}

@HiltViewModel
class AppDisabledViewModel @Inject constructor(
    private val licenseRepository: LicenseRepository,
    private val backupRepository: BackupRepository,
) : ViewModel() {

    val message: StateFlow<String?> = licenseRepository.message

    private val _events = MutableSharedFlow<DisabledEvent>()
    val events: SharedFlow<DisabledEvent> = _events

    fun checkAgain() {
        viewModelScope.launch {
            val status = licenseRepository.refresh(HotelEntity.HOTEL_ID.toString())
            if (status.access == AppAccess.DISABLED) {
                _events.emit(DisabledEvent.Message("Still disabled — contact support"))
            } else {
                _events.emit(DisabledEvent.Released)
            }
        }
    }

    fun backupNow() {
        viewModelScope.launch {
            val text = when (val result = backupRepository.backupNow()) {
                is BackupResult.Success -> "Backed up to Google Drive"
                is BackupResult.Failed -> result.message
                else -> "Connect a Google account on this phone first"
            }
            _events.emit(DisabledEvent.Message(text))
        }
    }
}
