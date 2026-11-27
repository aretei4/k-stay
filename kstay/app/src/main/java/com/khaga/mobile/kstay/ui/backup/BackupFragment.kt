package com.khaga.mobile.kstay.ui.backup

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.fragment.findNavController
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.khaga.mobile.kstay.R
import com.khaga.mobile.kstay.data.backup.BackupDestination
import com.khaga.mobile.kstay.data.backup.BackupFile
import com.khaga.mobile.kstay.data.backup.BackupRepository
import com.khaga.mobile.kstay.data.backup.BackupResult
import com.khaga.mobile.kstay.data.backup.BackupSettings
import com.khaga.mobile.kstay.data.backup.BackupWorker
import com.khaga.mobile.kstay.data.backup.RestoreResult
import com.khaga.mobile.kstay.databinding.DialogBackupServerBinding
import com.khaga.mobile.kstay.databinding.DialogPinBinding
import com.khaga.mobile.kstay.databinding.FragmentBackupBinding
import com.khaga.mobile.kstay.ui.common.TwoLineAdapter
import com.khaga.mobile.kstay.ui.common.collectWhileStarted
import com.khaga.mobile.kstay.ui.common.snack
import com.khaga.mobile.kstay.util.Dates
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/** FR-13 — backup and restore, to Google Drive or the hotel's own server. */
@AndroidEntryPoint
class BackupFragment : Fragment() {

    private var binding: FragmentBackupBinding? = null
    private val viewModel: BackupViewModel by viewModels()

    private val consentLauncher = registerForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult(),
    ) { viewModel.refresh() }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, state: Bundle?): View =
        FragmentBackupBinding.inflate(inflater, container, false).also { binding = it }.root

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val b = binding ?: return
        b.toolbar.title = getString(R.string.backup_and_restore)
        b.toolbar.setNavigationOnClickListener { findNavController().popBackStack() }

        val adapter = TwoLineAdapter<BackupFile>(
            idOf = { it.id },
            title = { Dates.timestamp(it.createdAtMillis) },
            subtitle = { "${"%.1f".format(it.sizeBytes / 1_048_576.0)} MB · v${it.schemaVersion}" },
            actionLabel = { getString(R.string.restore) },
            onAction = { file -> confirmRestore(file) },
        )
        b.backupList.layoutManager = androidx.recyclerview.widget.LinearLayoutManager(requireContext())
        b.backupList.adapter = adapter

        b.destinationDrive.setOnClickListener { viewModel.setDestination(BackupDestination.DRIVE) }
        b.destinationServer.setOnClickListener { viewModel.setDestination(BackupDestination.SERVER) }
        b.configureServer.setOnClickListener { editServer() }

        b.backupNow.setOnClickListener { viewModel.backupNow() }
        b.exportFile.setOnClickListener { viewModel.exportToFile() }
        b.autoBackupSwitch.setOnCheckedChangeListener { _, checked ->
            viewModel.setAutoBackup(checked)
            if (checked) BackupWorker.schedule(requireContext()) else BackupWorker.cancel(requireContext())
        }

        viewModel.state.collectWhileStarted(viewLifecycleOwner) { state ->
            val onServer = state.destination == BackupDestination.SERVER
            // Set, never toggled: a listener here would fight the state it renders.
            b.destinationDrive.isChecked = !onServer
            b.destinationServer.isChecked = onServer
            b.configureServer.isVisible = onServer

            val empty = if (onServer) R.string.server_not_set else R.string.connect_drive
            b.accountLine.text = state.account.ifEmpty { getString(empty) }
            b.lastBackupLine.text = state.lastBackup
            b.autoBackupSwitch.isChecked = state.autoBackup
            adapter.submitList(state.backups)
            b.noBackups.isVisible = state.backups.isEmpty()
            b.backupNow.isEnabled = !state.busy
        }

        viewModel.events.collectWhileStarted(viewLifecycleOwner) { event ->
            when (event) {
                is BackupEvent.Message -> view.snack(event.text)
                is BackupEvent.Consent -> consentLauncher.launch(
                    IntentSenderRequest.Builder(event.pendingIntent.intentSender).build(),
                )
                is BackupEvent.Share -> startActivity(
                    Intent.createChooser(
                        Intent(Intent.ACTION_SEND)
                            .setType("application/zip")
                            .putExtra(Intent.EXTRA_STREAM, event.uri)
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
                        getString(R.string.export_to_file),
                    ),
                )
            }
        }

        viewModel.refresh()
    }

    /**
     * The address and key for the hotel's own server. Both are held in
     * EncryptedSharedPreferences, so neither ends up inside a backup.
     */
    private fun editServer() {
        val dialogBinding = DialogBackupServerBinding.inflate(layoutInflater)
        dialogBinding.serverUrl.setText(viewModel.serverUrl())
        dialogBinding.serverKey.setText(viewModel.serverKey())

        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.server_settings)
            .setView(dialogBinding.root)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.save) { _, _ ->
                viewModel.saveServer(
                    dialogBinding.serverUrl.text.toString(),
                    dialogBinding.serverKey.text.toString(),
                )
            }
            .show()
    }

    /** Restoring replaces everything on the phone, so it asks for the owner PIN. */
    private fun confirmRestore(file: BackupFile) {
        val dialogBinding = DialogPinBinding.inflate(layoutInflater)
        dialogBinding.message.text = getString(
            R.string.restore_warning,
            Dates.timestamp(file.createdAtMillis),
        )

        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.restore_confirm)
            .setView(dialogBinding.root)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.restore) { _, _ ->
                viewModel.restore(file, dialogBinding.pinInput.text.toString())
            }
            .show()
    }

    override fun onDestroyView() {
        binding?.backupList?.adapter = null
        binding = null
        super.onDestroyView()
    }
}

data class BackupScreenState(
    val destination: BackupDestination = BackupDestination.DRIVE,
    val account: String = "",
    val lastBackup: String = "",
    val autoBackup: Boolean = true,
    val backups: List<BackupFile> = emptyList(),
    val busy: Boolean = false,
)

sealed interface BackupEvent {
    data class Message(val text: String) : BackupEvent
    data class Consent(val pendingIntent: android.app.PendingIntent) : BackupEvent
    data class Share(val uri: Uri) : BackupEvent
}

@HiltViewModel
class BackupViewModel @Inject constructor(
    private val backupRepository: BackupRepository,
    private val backupSettings: BackupSettings,
) : ViewModel() {

    private val _state = MutableStateFlow(BackupScreenState())
    val state: StateFlow<BackupScreenState> = _state

    private val _events = MutableSharedFlow<BackupEvent>()
    val events: SharedFlow<BackupEvent> = _events

    fun refresh() {
        viewModelScope.launch {
            val last = backupRepository.lastBackupAt()
            _state.value = _state.value.copy(
                destination = backupSettings.destination.value,
                account = backupRepository.accountName().orEmpty(),
                lastBackup = last?.let { "Last backup ${Dates.timestamp(it)}" } ?: "Not backed up yet",
                autoBackup = backupRepository.isAutoBackupOn(),
                backups = backupRepository.listBackups(),
            )
        }
    }

    fun serverUrl(): String = backupSettings.serverUrl

    fun serverKey(): String = backupSettings.apiKey

    fun setDestination(value: BackupDestination) {
        backupSettings.setDestination(value)
        refresh()
    }

    fun saveServer(url: String, key: String) {
        backupSettings.serverUrl = url
        backupSettings.apiKey = key
        if (backupSettings.serverConfigured) {
            backupSettings.setDestination(BackupDestination.SERVER)
        }
        viewModelScope.launch { _events.emit(BackupEvent.Message("Server settings saved")) }
        refresh()
    }

    fun setAutoBackup(on: Boolean) {
        viewModelScope.launch { backupRepository.setAutoBackup(on) }
    }

    fun backupNow() {
        viewModelScope.launch {
            _state.value = _state.value.copy(busy = true)
            when (val result = backupRepository.backupNow()) {
                is BackupResult.Success -> {
                    _events.emit(BackupEvent.Message("Backed up"))
                    refresh()
                }
                is BackupResult.NeedsConsent -> _events.emit(BackupEvent.Consent(result.pendingIntent))
                BackupResult.NotSignedIn -> _events.emit(
                    BackupEvent.Message(
                        if (backupSettings.destination.value == BackupDestination.SERVER) {
                            "Set the server address and key first"
                        } else {
                            "Connect a Google account first"
                        },
                    ),
                )
                is BackupResult.Failed -> _events.emit(BackupEvent.Message(result.message))
            }
            _state.value = _state.value.copy(busy = false)
        }
    }

    fun exportToFile() {
        viewModelScope.launch {
            val uri = backupRepository.exportToFile()
            if (uri == null) {
                _events.emit(BackupEvent.Message("Unlock the app once so the backup key can be prepared"))
            } else {
                _events.emit(BackupEvent.Share(uri))
            }
        }
    }

    fun restore(file: BackupFile, pin: String) {
        viewModelScope.launch {
            when (val result = backupRepository.restore(file, pin)) {
                RestoreResult.Success -> _events.emit(BackupEvent.Message("Restored. Reopen the app to use it."))
                RestoreResult.WrongPin -> _events.emit(BackupEvent.Message("That PIN does not open this backup"))
                is RestoreResult.NewerSchema -> _events.emit(
                    BackupEvent.Message("This backup needs a newer version of the app"),
                )
                is RestoreResult.Failed -> _events.emit(BackupEvent.Message(result.message))
            }
        }
    }
}
