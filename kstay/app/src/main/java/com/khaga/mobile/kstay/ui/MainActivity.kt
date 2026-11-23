package com.khaga.mobile.kstay.ui

import android.os.Bundle
import android.view.MotionEvent
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.isVisible
import androidx.lifecycle.ViewModel
import androidx.navigation.NavController
import androidx.navigation.fragment.NavHostFragment
import androidx.navigation.ui.setupWithNavController
import com.khaga.mobile.kstay.R
import com.khaga.mobile.kstay.data.license.AppAccess
import com.khaga.mobile.kstay.data.license.LicenseRepository
import com.khaga.mobile.kstay.data.repository.AuthRepository
import com.khaga.mobile.kstay.databinding.ActivityMainBinding
import com.khaga.mobile.kstay.ui.common.collectWhileStarted
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject

/**
 * The single Activity: nav host, bottom navigation, the licence gate and the
 * 5-minute idle lock (FR-3, NFR-6, NFR-10).
 */
@AndroidEntryPoint
class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var navController: NavController
    private val viewModel: MainViewModel by viewModels()

    /** Destinations that show the bottom bar. */
    private val tabs = setOf(
        R.id.dashboardFragment,
        R.id.bookingListFragment,
        R.id.calendarFragment,
        R.id.reportsFragment,
        R.id.settingsFragment,
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val host = supportFragmentManager.findFragmentById(R.id.navHost) as NavHostFragment
        navController = host.navController
        binding.bottomNav.setupWithNavController(navController)

        navController.addOnDestinationChangedListener { _, destination, _ ->
            val onTab = destination.id in tabs
            binding.bottomNav.isVisible = onTab
            binding.navHost.setPadding(0, 0, 0, if (onTab) binding.bottomNav.height else 0)
        }

        // DISABLED clears the back stack and parks the app on the disabled screen.
        viewModel.access.collectWhileStarted(this) { access ->
            if (access == AppAccess.DISABLED && navController.currentDestination?.id != R.id.appDisabledFragment) {
                navController.navigate(
                    R.id.appDisabledFragment,
                    null,
                    androidx.navigation.navOptions {
                        popUpTo(R.id.nav_graph) { inclusive = true }
                    },
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // Coming back after five idle minutes re-locks the app.
        if (viewModel.shouldLock() && navController.currentDestination?.id !in lockExempt) {
            viewModel.lock()
            navController.navigate(R.id.lockFragment)
        }
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        viewModel.touch()
        return super.dispatchTouchEvent(event)
    }

    private val lockExempt = setOf(
        R.id.lockFragment,
        R.id.splashFragment,
        R.id.appDisabledFragment,
        R.id.setupOwnerFragment,
        R.id.setupHotelFragment,
        R.id.setupRoomsFragment,
    )
}

@HiltViewModel
class MainViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    licenseRepository: LicenseRepository,
) : ViewModel() {

    val access: StateFlow<AppAccess> = licenseRepository.access

    fun shouldLock(): Boolean = authRepository.currentUser.value != null && authRepository.isIdleExpired()

    fun lock() = authRepository.lock()

    fun touch() = authRepository.touch()
}
