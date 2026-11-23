package com.khaga.mobile.kstay.ui.setup

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.fragment.findNavController
import androidx.navigation.navOptions
import androidx.recyclerview.widget.LinearLayoutManager
import com.khaga.mobile.kstay.R
import com.khaga.mobile.kstay.data.backup.BackupRepository
import com.khaga.mobile.kstay.data.local.entity.RoomEntity
import com.khaga.mobile.kstay.data.local.entity.RoomType
import com.khaga.mobile.kstay.data.repository.AuthRepository
import com.khaga.mobile.kstay.data.repository.SetupRepository
import com.khaga.mobile.kstay.databinding.FragmentSetupHotelBinding
import com.khaga.mobile.kstay.databinding.FragmentSetupOwnerBinding
import com.khaga.mobile.kstay.databinding.FragmentSetupRoomsBinding
import com.khaga.mobile.kstay.ui.common.TwoLineAdapter
import com.khaga.mobile.kstay.ui.common.collectWhileStarted
import com.khaga.mobile.kstay.ui.common.snack
import com.khaga.mobile.kstay.ui.common.setValue
import com.khaga.mobile.kstay.util.Money
import com.khaga.mobile.kstay.util.PinHasher
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/* ============================= step 1: owner ============================= */

@AndroidEntryPoint
class SetupOwnerFragment : Fragment() {

    private var binding: FragmentSetupOwnerBinding? = null
    private val viewModel: SetupViewModel by viewModels({ requireActivity() })

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, state: Bundle?): View =
        FragmentSetupOwnerBinding.inflate(inflater, container, false).also { binding = it }.root

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val b = binding ?: return
        b.stepLabel.text = getString(R.string.setup_step, 1)

        fun validate() {
            val pin = b.pin.text?.toString().orEmpty()
            val confirm = b.pinConfirm.text?.toString().orEmpty()
            val pinOk = PinHasher.isValidPin(pin)
            val match = pinOk && pin == confirm

            if (confirm.isEmpty()) {
                b.pinHint.text = ""
            } else {
                b.pinHint.text = getString(if (match) R.string.pins_match else R.string.pins_differ)
                b.pinHint.setTextColor(
                    requireContext().getColor(if (match) R.color.green else R.color.red),
                )
            }

            b.nextButton.isEnabled = match &&
                b.ownerName.text?.toString()?.isNotBlank() == true &&
                (b.ownerMobile.text?.length ?: 0) >= 10
        }

        listOf(b.ownerName, b.ownerMobile, b.pin, b.pinConfirm).forEach {
            it.doAfterTextChanged { validate() }
        }
        validate()

        b.nextButton.setOnClickListener {
            viewModel.ownerName = b.ownerName.text.toString().trim()
            viewModel.ownerMobile = b.ownerMobile.text.toString().trim()
            viewModel.pin = b.pin.text.toString()
            findNavController().navigate(R.id.setupHotelFragment)
        }
    }

    override fun onDestroyView() {
        binding = null
        super.onDestroyView()
    }
}

/* ============================= step 2: hotel ============================= */

@AndroidEntryPoint
class SetupHotelFragment : Fragment() {

    private var binding: FragmentSetupHotelBinding? = null
    private val viewModel: SetupViewModel by viewModels({ requireActivity() })

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, state: Bundle?): View =
        FragmentSetupHotelBinding.inflate(inflater, container, false).also { binding = it }.root

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val b = binding ?: return
        b.toolbar.title = getString(R.string.hotel_details)
        b.toolbar.setNavigationOnClickListener { findNavController().popBackStack() }

        b.checkInTime.setValue(DEFAULT_CHECK_IN)
        b.checkOutTime.setValue(DEFAULT_CHECK_OUT)

        b.nextButton.setOnClickListener {
            val name = b.hotelName.text.toString().trim()
            if (name.isEmpty()) {
                view.snack(getString(R.string.hotel_name))
                return@setOnClickListener
            }
            viewModel.hotelName = name
            viewModel.address = b.hotelAddress.text.toString().trim()
            viewModel.phone = b.hotelPhone.text.toString().trim()
            viewModel.gstin = b.hotelGstin.text.toString().trim()
            viewModel.checkInTime = b.checkInTime.text.toString().trim()
            viewModel.checkOutTime = b.checkOutTime.text.toString().trim()

            viewModel.persistOwnerAndHotel()
            findNavController().navigate(R.id.setupRoomsFragment)
        }
    }

    override fun onDestroyView() {
        binding = null
        super.onDestroyView()
    }

    companion object {
        const val DEFAULT_CHECK_IN = "12:00 PM"
        const val DEFAULT_CHECK_OUT = "11:00 AM"
    }
}

/* ============================= step 3: rooms ============================= */

@AndroidEntryPoint
class SetupRoomsFragment : Fragment() {

    private var binding: FragmentSetupRoomsBinding? = null
    private val viewModel: SetupViewModel by viewModels({ requireActivity() })

    private val adapter = TwoLineAdapter<RoomEntity>(
        idOf = { it.id },
        title = { it.roomNo },
        subtitle = { "${it.type.label()} · ${Money.format(it.baseRate)}" },
    )

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, state: Bundle?): View =
        FragmentSetupRoomsBinding.inflate(inflater, container, false).also { binding = it }.root

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val b = binding ?: return
        b.toolbar.title = getString(R.string.add_your_rooms)
        b.toolbar.setNavigationOnClickListener { findNavController().popBackStack() }

        b.roomList.layoutManager = LinearLayoutManager(requireContext())
        b.roomList.adapter = adapter

        b.roomType.setAdapter(
            ArrayAdapter(requireContext(), android.R.layout.simple_list_item_1, RoomType.entries.map { it.label() }),
        )
        b.roomType.setValue(RoomType.STANDARD.label())

        b.addRangeButton.setOnClickListener {
            val from = b.fromRoom.text.toString().toIntOrNull()
            val to = b.toRoom.text.toString().toIntOrNull() ?: from
            val rate = Money.rupeesToPaise(b.roomRate.text.toString())
            val guests = b.maxGuests.text.toString().toIntOrNull() ?: 2
            val type = RoomType.entries.firstOrNull { it.label() == b.roomType.text.toString() } ?: RoomType.STANDARD

            if (from == null || to == null || to < from) {
                view.snack(getString(R.string.from_room_no))
                return@setOnClickListener
            }
            if (rate <= 0) {
                view.snack(getString(R.string.rate_per_night))
                return@setOnClickListener
            }
            viewModel.addRooms(from, to, type, rate, guests) { added ->
                if (added == 0) view.snack(getString(R.string.room_limit_reached))
                b.fromRoom.setText("")
                b.toRoom.setText("")
            }
        }

        viewModel.rooms.collectWhileStarted(viewLifecycleOwner) { rooms ->
            adapter.submitList(rooms)
            b.roomCount.text = getString(R.string.room_count, rooms.size)
            b.addRangeButton.isEnabled = rooms.size < RoomEntity.MAX_ROOMS
            b.finishButton.isEnabled = rooms.isNotEmpty()
        }

        b.finishButton.setOnClickListener {
            viewModel.finish {
                findNavController().navigate(
                    R.id.dashboardFragment,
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

fun RoomType.label(): String = name.lowercase().replaceFirstChar { it.uppercase() }

/* ============================= shared view model ============================= */

@HiltViewModel
class SetupViewModel @Inject constructor(
    private val setupRepository: SetupRepository,
    private val authRepository: AuthRepository,
    private val backupRepository: BackupRepository,
) : ViewModel() {

    var ownerName: String = ""
    var ownerMobile: String = ""
    var pin: String = ""

    var hotelName: String = ""
    var address: String = ""
    var phone: String = ""
    var gstin: String = ""
    var checkInTime: String = SetupHotelFragment.DEFAULT_CHECK_IN
    var checkOutTime: String = SetupHotelFragment.DEFAULT_CHECK_OUT

    private val _rooms = MutableStateFlow<List<RoomEntity>>(emptyList())
    val rooms: StateFlow<List<RoomEntity>> = _rooms

    init {
        viewModelScope.launch {
            setupRepository.seedSourcesIfEmpty()
            setupRepository.observeRooms().collect { _rooms.value = it }
        }
    }

    /** Written at the end of step 2 so the wizard can be left and resumed. */
    fun persistOwnerAndHotel() {
        viewModelScope.launch {
            if (setupRepository.owner() == null && pin.isNotEmpty()) {
                setupRepository.createOwner(ownerName, ownerMobile, pin)
            }
            setupRepository.saveHotel(
                setupRepository.newHotel(hotelName, address, phone, gstin, checkInTime, checkOutTime),
            )
        }
    }

    fun addRooms(from: Int, to: Int, type: RoomType, ratePaise: Long, maxGuests: Int, done: (Int) -> Unit) {
        viewModelScope.launch {
            done(setupRepository.addRoomRange(from, to, type, ratePaise, maxGuests))
        }
    }

    fun finish(done: () -> Unit) {
        viewModelScope.launch {
            setupRepository.markSetupDone()
            // Sign the owner in straight away so the dashboard opens unlocked.
            if (pin.isNotEmpty()) {
                authRepository.unlock(pin)
                backupRepository.rememberBackupKey(pin)
            }
            done()
        }
    }
}
