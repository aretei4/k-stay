package com.khaga.mobile.kstay.data.repository

import com.khaga.mobile.kstay.data.local.dao.UserDao
import com.khaga.mobile.kstay.data.local.entity.UserEntity
import com.khaga.mobile.kstay.data.local.entity.UserRole
import com.khaga.mobile.kstay.util.PinHasher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * PIN unlock and the 5-minute idle lock (FR-3).
 *
 * The session lives in memory only, so killing the app always re-locks it.
 */
@Singleton
class AuthRepository @Inject constructor(
    private val userDao: UserDao,
) {

    private val _currentUser = MutableStateFlow<UserEntity?>(null)
    val currentUser: StateFlow<UserEntity?> = _currentUser.asStateFlow()

    private var lastInteractionAt: Long = 0L

    val isUnlocked: Boolean get() = _currentUser.value != null && !isIdleExpired()

    val isOwner: Boolean get() = _currentUser.value?.role == UserRole.OWNER

    /** Tries the PIN against every active user and signs the matching one in. */
    suspend fun unlock(pin: String): UserEntity? {
        val match = userDao.allActive().firstOrNull { PinHasher.verify(pin, it.pinSalt, it.pinHash) }
        if (match != null) {
            _currentUser.value = match
            touch()
        }
        return match
    }

    fun lock() {
        _currentUser.value = null
        lastInteractionAt = 0L
    }

    /** Called on every user interaction so the idle timer restarts. */
    fun touch() {
        lastInteractionAt = System.currentTimeMillis()
    }

    fun isIdleExpired(): Boolean =
        lastInteractionAt > 0L && System.currentTimeMillis() - lastInteractionAt > IDLE_TIMEOUT_MS

    companion object {
        const val IDLE_TIMEOUT_MS = 5 * 60 * 1000L
    }
}
