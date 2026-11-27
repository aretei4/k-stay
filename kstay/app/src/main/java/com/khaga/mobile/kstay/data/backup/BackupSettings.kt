package com.khaga.mobile.kstay.data.backup

import com.khaga.mobile.kstay.util.SecurePrefs
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/** Where this hotel's backups go. Drive remains the default (NFR-13). */
enum class BackupDestination { DRIVE, SERVER }

/**
 * The owner's choice of backup destination, and the credentials for their own
 * server when they have one.
 *
 * The api key is a credential, so it lives in [SecurePrefs] on the Android
 * keystore rather than in the database that gets backed up — a key inside the
 * backup it authorises would be a circular mess.
 */
@Singleton
class BackupSettings @Inject constructor(
    private val securePrefs: SecurePrefs,
) {

    private val _destination = MutableStateFlow(readDestination())
    val destination: StateFlow<BackupDestination> = _destination.asStateFlow()

    private fun readDestination(): BackupDestination =
        runCatching { BackupDestination.valueOf(securePrefs.get(KEY_DESTINATION).orEmpty()) }
            .getOrDefault(BackupDestination.DRIVE)

    var serverUrl: String
        get() = securePrefs.get(KEY_SERVER_URL).orEmpty()
        set(value) = securePrefs.put(KEY_SERVER_URL, value.trim().trimEnd('/'))

    var apiKey: String
        get() = securePrefs.get(KEY_SERVER_KEY).orEmpty()
        set(value) = securePrefs.put(KEY_SERVER_KEY, value.trim())

    /** True once both halves are present; nothing is sent before that. */
    val serverConfigured: Boolean
        get() = serverUrl.isNotBlank() && apiKey.isNotBlank()

    fun setDestination(value: BackupDestination) {
        securePrefs.put(KEY_DESTINATION, value.name)
        _destination.value = value
    }

    /** Forgets the server credentials without touching what is already stored there. */
    fun clearServer() {
        securePrefs.remove(KEY_SERVER_URL)
        securePrefs.remove(KEY_SERVER_KEY)
        setDestination(BackupDestination.DRIVE)
    }

    private companion object {
        const val KEY_DESTINATION = "backup_destination"
        const val KEY_SERVER_URL = "backup_server_url"
        const val KEY_SERVER_KEY = "backup_server_key"
    }
}
