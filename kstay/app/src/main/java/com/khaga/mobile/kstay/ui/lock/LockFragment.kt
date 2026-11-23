package com.khaga.mobile.kstay.ui.lock

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.GridLayout
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.core.view.isInvisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.fragment.findNavController
import androidx.navigation.navOptions
import com.google.android.material.button.MaterialButton
import com.khaga.mobile.kstay.R
import com.khaga.mobile.kstay.data.backup.BackupRepository
import com.khaga.mobile.kstay.data.repository.AuthRepository
import com.khaga.mobile.kstay.data.repository.SetupRepository
import com.khaga.mobile.kstay.databinding.FragmentLockBinding
import com.khaga.mobile.kstay.ui.common.collectWhileStarted
import com.khaga.mobile.kstay.ui.common.dp
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/** PIN unlock (FR-3). Any active user's PIN opens the app. */
@AndroidEntryPoint
class LockFragment : Fragment() {

    private var binding: FragmentLockBinding? = null
    private val viewModel: LockViewModel by viewModels()
    private val dots = mutableListOf<View>()

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, state: Bundle?): View =
        FragmentLockBinding.inflate(inflater, container, false).also { binding = it }.root

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val b = binding ?: return

        // The lock screen is the floor of the back stack.
        requireActivity().onBackPressedDispatcher.addCallback(
            viewLifecycleOwner,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() = requireActivity().finish()
            },
        )

        buildDots(b.pinDots)
        buildKeypad(b.keypad)

        b.forgotPin.setOnClickListener {
            findNavController().navigate(R.id.backupFragment)
        }

        viewModel.hotelName.collectWhileStarted(viewLifecycleOwner) { b.hotelName.text = it }

        viewModel.state.collectWhileStarted(viewLifecycleOwner) { state ->
            dots.forEachIndexed { index, dot ->
                dot.setBackgroundResource(
                    if (index < state.length) R.drawable.bg_pin_dot_filled else R.drawable.bg_pin_dot,
                )
            }
            b.errorText.isInvisible = !state.error
            if (state.unlocked) {
                findNavController().navigate(
                    R.id.dashboardFragment,
                    null,
                    navOptions { popUpTo(R.id.nav_graph) { inclusive = true } },
                )
            }
        }
    }

    private fun buildDots(container: ViewGroup) {
        container.removeAllViews()
        dots.clear()
        repeat(MAX_PIN) {
            val dot = View(requireContext())
            val size = requireContext().dp(13)
            dot.layoutParams = ViewGroup.MarginLayoutParams(size, size).apply {
                marginEnd = requireContext().dp(12)
            }
            dot.setBackgroundResource(R.drawable.bg_pin_dot)
            container.addView(dot)
            dots += dot
        }
    }

    private fun buildKeypad(grid: GridLayout) {
        grid.removeAllViews()
        val keys = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "", "0", "<")
        keys.forEach { key ->
            val button = MaterialButton(requireContext(), null, com.google.android.material.R.attr.materialButtonOutlinedStyle)
            button.text = if (key == "<") getString(R.string.delete_digit) else key
            button.isEnabled = key.isNotEmpty()
            button.textSize = if (key == "<") 12f else 20f
            button.layoutParams = GridLayout.LayoutParams().apply {
                width = requireContext().dp(84)
                height = requireContext().dp(58)
                setMargins(requireContext().dp(6), requireContext().dp(6), requireContext().dp(6), requireContext().dp(6))
            }
            button.setOnClickListener {
                when (key) {
                    "<" -> viewModel.backspace()
                    "" -> Unit
                    else -> viewModel.press(key)
                }
            }
            grid.addView(button)
        }
    }

    override fun onDestroyView() {
        binding = null
        super.onDestroyView()
    }

    companion object { const val MAX_PIN = 6 }
}

data class LockState(val length: Int = 0, val error: Boolean = false, val unlocked: Boolean = false)

@HiltViewModel
class LockViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    private val backupRepository: BackupRepository,
    setupRepository: SetupRepository,
) : ViewModel() {

    private var pin = ""

    private val _state = MutableStateFlow(LockState())
    val state: StateFlow<LockState> = _state

    private val _hotelName = MutableStateFlow("")
    val hotelName: StateFlow<String> = _hotelName

    init {
        viewModelScope.launch {
            _hotelName.value = setupRepository.hotel()?.name.orEmpty()
        }
    }

    fun press(digit: String) {
        if (pin.length >= LockFragment.MAX_PIN) return
        pin += digit
        _state.value = LockState(pin.length)
        if (pin.length >= MIN_PIN) tryUnlock()
    }

    fun backspace() {
        if (pin.isEmpty()) return
        pin = pin.dropLast(1)
        _state.value = LockState(pin.length)
    }

    private fun tryUnlock() {
        val attempt = pin
        viewModelScope.launch {
            val user = authRepository.unlock(attempt)
            if (user != null) {
                // Prepare the key the nightly backup job will use.
                backupRepository.rememberBackupKey(attempt)
                _state.value = LockState(attempt.length, unlocked = true)
            } else if (attempt.length >= LockFragment.MAX_PIN) {
                pin = ""
                _state.value = LockState(0, error = true)
            }
        }
    }

    companion object { const val MIN_PIN = 4 }
}
