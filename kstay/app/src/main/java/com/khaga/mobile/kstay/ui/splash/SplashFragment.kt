package com.khaga.mobile.kstay.ui.splash

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.fragment.findNavController
import androidx.navigation.navOptions
import com.khaga.mobile.kstay.R
import com.khaga.mobile.kstay.data.license.AppAccess
import com.khaga.mobile.kstay.data.license.LicenseRepository
import com.khaga.mobile.kstay.data.local.entity.HotelEntity
import com.khaga.mobile.kstay.data.repository.SetupRepository
import com.khaga.mobile.kstay.databinding.FragmentSplashBinding
import com.khaga.mobile.kstay.ui.common.collectWhileStarted
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Checks setup, seeds the booking sources and reads the cached licence. */
@AndroidEntryPoint
class SplashFragment : Fragment() {

    private var binding: FragmentSplashBinding? = null
    private val viewModel: SplashViewModel by viewModels()

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, state: Bundle?): View =
        FragmentSplashBinding.inflate(inflater, container, false).also { binding = it }.root

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        binding?.statusText?.setText(R.string.app_name)

        viewModel.destination.collectWhileStarted(viewLifecycleOwner) { target ->
            val id = when (target) {
                SplashTarget.SETUP -> R.id.setupOwnerFragment
                SplashTarget.LOCK -> R.id.lockFragment
                SplashTarget.DISABLED -> R.id.appDisabledFragment
            }
            findNavController().navigate(
                id,
                null,
                navOptions { popUpTo(R.id.splashFragment) { inclusive = true } },
            )
        }
        viewModel.start()
    }

    override fun onDestroyView() {
        binding = null
        super.onDestroyView()
    }
}

enum class SplashTarget { SETUP, LOCK, DISABLED }

@HiltViewModel
class SplashViewModel @Inject constructor(
    private val setupRepository: SetupRepository,
    private val licenseRepository: LicenseRepository,
) : ViewModel() {

    private val _destination = MutableSharedFlow<SplashTarget>(replay = 1)
    val destination: SharedFlow<SplashTarget> = _destination

    private var started = false

    fun start() {
        if (started) return
        started = true

        viewModelScope.launch {
            setupRepository.seedSourcesIfEmpty()
            licenseRepository.loadCached()

            val access = licenseRepository.refresh(HotelEntity.HOTEL_ID.toString()).access
            val setupDone = setupRepository.isSetupDone()

            _destination.emit(
                when {
                    access == AppAccess.DISABLED -> SplashTarget.DISABLED
                    !setupDone -> SplashTarget.SETUP
                    else -> SplashTarget.LOCK
                },
            )
        }
    }
}
