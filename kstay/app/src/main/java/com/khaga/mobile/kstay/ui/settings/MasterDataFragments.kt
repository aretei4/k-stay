package com.khaga.mobile.kstay.ui.settings

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.khaga.mobile.kstay.BuildConfig
import com.khaga.mobile.kstay.R
import com.khaga.mobile.kstay.data.local.entity.BookingSourceEntity
import com.khaga.mobile.kstay.data.local.entity.RoomEntity
import com.khaga.mobile.kstay.data.local.entity.RoomType
import com.khaga.mobile.kstay.data.local.entity.UserEntity
import com.khaga.mobile.kstay.data.license.LicenseRepository
import com.khaga.mobile.kstay.data.repository.SetupRepository
import com.khaga.mobile.kstay.databinding.DialogAddRoomBinding
import com.khaga.mobile.kstay.databinding.DialogAddUserBinding
import com.khaga.mobile.kstay.databinding.DialogAmountBinding
import com.khaga.mobile.kstay.databinding.FragmentHotelProfileBinding
import com.khaga.mobile.kstay.databinding.FragmentSimpleListBinding
import com.khaga.mobile.kstay.ui.common.TwoLineAdapter
import com.khaga.mobile.kstay.ui.common.collectWhileStarted
import com.khaga.mobile.kstay.ui.common.snack
import com.khaga.mobile.kstay.ui.common.setValue
import com.khaga.mobile.kstay.ui.setup.label
import com.khaga.mobile.kstay.util.Money
import com.khaga.mobile.kstay.util.PinHasher
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/* ============================= hotel profile ============================= */

@AndroidEntryPoint
class HotelProfileFragment : Fragment() {

    private var binding: FragmentHotelProfileBinding? = null
    private val viewModel: MasterDataViewModel by viewModels()

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, state: Bundle?): View =
        FragmentHotelProfileBinding.inflate(inflater, container, false).also { binding = it }.root

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val b = binding ?: return
        b.toolbar.title = getString(R.string.hotel_profile)
        b.toolbar.setNavigationOnClickListener { findNavController().popBackStack() }

        // The licence id only means something when this build has a server to
        // ask. Without one the app never calls out, so the field stays hidden.
        val licensed = BuildConfig.LICENSE_URL.isNotBlank()
        b.licenceIdField.isVisible = licensed
        b.licenceIdHint.isVisible = licensed
        if (licensed) {
            viewModel.licenceId.collectWhileStarted(viewLifecycleOwner) { id ->
                if (b.licenceId.text.isNullOrBlank()) b.licenceId.setValue(id.orEmpty())
            }
        }

        viewModel.hotel.collectWhileStarted(viewLifecycleOwner) { hotel ->
            hotel ?: return@collectWhileStarted
            if (b.hotelName.text.isNullOrBlank()) {
                b.hotelName.setValue(hotel.name)
                b.hotelAddress.setValue(hotel.address)
                b.hotelPhone.setValue(hotel.phone)
                b.hotelGstin.setValue(hotel.gstin.orEmpty())
                b.checkInTime.setValue(hotel.checkInTime)
                b.checkOutTime.setValue(hotel.checkOutTime)
            }
        }

        b.saveButton.setOnClickListener {
            viewModel.saveHotel(
                name = b.hotelName.text.toString(),
                address = b.hotelAddress.text.toString(),
                phone = b.hotelPhone.text.toString(),
                gstin = b.hotelGstin.text.toString(),
                checkIn = b.checkInTime.text.toString(),
                checkOut = b.checkOutTime.text.toString(),
            )
            if (licensed) viewModel.saveLicenceId(b.licenceId.text.toString())
            findNavController().popBackStack()
        }
    }

    override fun onDestroyView() {
        binding = null
        super.onDestroyView()
    }
}

/* ============================= rooms ============================= */

@AndroidEntryPoint
class RoomsFragment : Fragment() {

    private var binding: FragmentSimpleListBinding? = null
    private val viewModel: MasterDataViewModel by viewModels()

    private val adapter = TwoLineAdapter<RoomEntity>(
        idOf = { it.id },
        title = { it.roomNo },
        subtitle = { "${it.type.label()} · ${Money.format(it.baseRate)} · ${it.maxGuests} guests" },
        actionLabel = { "Remove" },
        onAction = { },
    )

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, state: Bundle?): View =
        FragmentSimpleListBinding.inflate(inflater, container, false).also { binding = it }.root

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val b = binding ?: return
        b.toolbar.title = getString(R.string.your_rooms)
        b.toolbar.setNavigationOnClickListener { findNavController().popBackStack() }
        b.headerNote.setText(R.string.room_cap_note)

        val listAdapter = TwoLineAdapter<RoomEntity>(
            idOf = { it.id },
            title = { it.roomNo },
            subtitle = { "${it.type.label()} · ${Money.format(it.baseRate)} · ${it.maxGuests} guests" },
            actionLabel = { getString(R.string.remove) },
            onAction = { room -> viewModel.deleteRoom(room.id) },
        )
        b.list.layoutManager = LinearLayoutManager(requireContext())
        b.list.adapter = listAdapter

        b.addButton.setOnClickListener { showAddRoomDialog() }

        viewModel.rooms.collectWhileStarted(viewLifecycleOwner) { rooms ->
            listAdapter.submitList(rooms)
            b.headerNote.text = getString(R.string.room_count, rooms.size) + " · " + getString(R.string.room_cap_note)
            b.addButton.isEnabled = rooms.size < RoomEntity.MAX_ROOMS
        }
    }

    private fun showAddRoomDialog() {
        val dialogBinding = DialogAddRoomBinding.inflate(layoutInflater)
        dialogBinding.roomType.setAdapter(
            ArrayAdapter(requireContext(), android.R.layout.simple_list_item_1, RoomType.entries.map { it.label() }),
        )
        dialogBinding.roomType.setValue(RoomType.STANDARD.label())

        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.add_room)
            .setView(dialogBinding.root)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.add) { _, _ ->
                val no = dialogBinding.roomNo.text.toString().trim()
                val rate = Money.rupeesToPaise(dialogBinding.rate.text.toString())
                val guests = dialogBinding.maxGuests.text.toString().toIntOrNull() ?: 2
                val type = RoomType.entries.firstOrNull { it.label() == dialogBinding.roomType.text.toString() }
                    ?: RoomType.STANDARD
                if (no.isEmpty() || rate <= 0) {
                    requireView().snack(getString(R.string.rate_per_night))
                    return@setPositiveButton
                }
                viewModel.addRoom(no, type, rate, guests) { added ->
                    if (!added) requireView().snack(getString(R.string.room_limit_reached))
                }
            }
            .show()
    }

    override fun onDestroyView() {
        binding?.list?.adapter = null
        binding = null
        super.onDestroyView()
    }
}

/* ============================= users ============================= */

@AndroidEntryPoint
class UsersFragment : Fragment() {

    private var binding: FragmentSimpleListBinding? = null
    private val viewModel: MasterDataViewModel by viewModels()

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, state: Bundle?): View =
        FragmentSimpleListBinding.inflate(inflater, container, false).also { binding = it }.root

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val b = binding ?: return
        b.toolbar.title = getString(R.string.users_and_pin)
        b.toolbar.setNavigationOnClickListener { findNavController().popBackStack() }
        b.headerNote.setText(R.string.staff_role_note)

        val listAdapter = TwoLineAdapter<UserEntity>(
            idOf = { it.id },
            title = { it.name },
            subtitle = { "${it.role.name.lowercase().replaceFirstChar { c -> c.uppercase() }} · ${it.mobile}" },
            actionLabel = { getString(R.string.change_pin) },
            onAction = { user -> showChangePinDialog(user) },
        )
        b.list.layoutManager = LinearLayoutManager(requireContext())
        b.list.adapter = listAdapter

        b.addButton.setOnClickListener { showAddUserDialog() }

        viewModel.users.collectWhileStarted(viewLifecycleOwner) { listAdapter.submitList(it) }
    }

    private fun showAddUserDialog() {
        val dialogBinding = DialogAddUserBinding.inflate(layoutInflater)
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.add_staff_user)
            .setView(dialogBinding.root)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.add) { _, _ ->
                val pin = dialogBinding.pin.text.toString()
                if (!PinHasher.isValidPin(pin)) {
                    requireView().snack(getString(R.string.pin_rule))
                    return@setPositiveButton
                }
                viewModel.addStaff(
                    dialogBinding.name.text.toString().trim(),
                    dialogBinding.mobile.text.toString().trim(),
                    pin,
                )
            }
            .show()
    }

    private fun showChangePinDialog(user: UserEntity) {
        val dialogBinding = DialogAmountBinding.inflate(layoutInflater)
        dialogBinding.message.text = user.name
        dialogBinding.amountInput.inputType =
            android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_VARIATION_PASSWORD

        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.change_pin)
            .setView(dialogBinding.root)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.save) { _, _ ->
                val pin = dialogBinding.amountInput.text.toString()
                if (PinHasher.isValidPin(pin)) {
                    viewModel.changePin(user.id, pin)
                } else {
                    requireView().snack(getString(R.string.pin_rule))
                }
            }
            .show()
    }

    override fun onDestroyView() {
        binding?.list?.adapter = null
        binding = null
        super.onDestroyView()
    }
}

/* ============================= sources ============================= */

@AndroidEntryPoint
class SourcesFragment : Fragment() {

    private var binding: FragmentSimpleListBinding? = null
    private val viewModel: MasterDataViewModel by viewModels()

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, state: Bundle?): View =
        FragmentSimpleListBinding.inflate(inflater, container, false).also { binding = it }.root

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val b = binding ?: return
        b.toolbar.title = getString(R.string.sources_and_commission)
        b.toolbar.setNavigationOnClickListener { findNavController().popBackStack() }
        b.headerNote.setText(R.string.commission_pct)

        val listAdapter = TwoLineAdapter<BookingSourceEntity>(
            idOf = { it.id },
            title = { it.name },
            subtitle = { if (it.isOta) "OTA · ${it.commissionPct.toInt()}%" else "Direct · no commission" },
            actionLabel = { getString(R.string.edit) },
            onAction = { source -> showCommissionDialog(source) },
        )
        b.list.layoutManager = LinearLayoutManager(requireContext())
        b.list.adapter = listAdapter

        b.addButton.setOnClickListener { showAddSourceDialog() }

        viewModel.sources.collectWhileStarted(viewLifecycleOwner) { listAdapter.submitList(it) }
    }

    private fun showCommissionDialog(source: BookingSourceEntity) {
        val dialogBinding = DialogAmountBinding.inflate(layoutInflater)
        dialogBinding.message.text = source.name
        dialogBinding.amountInput.setValue(source.commissionPct.toInt().toString())

        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.commission_pct)
            .setView(dialogBinding.root)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.save) { _, _ ->
                val pct = dialogBinding.amountInput.text.toString().toDoubleOrNull() ?: 0.0
                viewModel.updateSource(source.copy(commissionPct = pct))
            }
            .show()
    }

    private fun showAddSourceDialog() {
        val dialogBinding = DialogAmountBinding.inflate(layoutInflater)
        dialogBinding.message.setText(R.string.source)
        dialogBinding.amountInput.inputType = android.text.InputType.TYPE_CLASS_TEXT

        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.source)
            .setView(dialogBinding.root)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.add) { _, _ ->
                val name = dialogBinding.amountInput.text.toString().trim()
                if (name.isNotEmpty()) viewModel.addSource(name)
            }
            .show()
    }

    override fun onDestroyView() {
        binding?.list?.adapter = null
        binding = null
        super.onDestroyView()
    }
}

/* ============================= shared view model ============================= */

@HiltViewModel
class MasterDataViewModel @Inject constructor(
    private val setupRepository: SetupRepository,
    private val licenseRepository: LicenseRepository,
) : ViewModel() {

    val rooms: StateFlow<List<RoomEntity>> = setupRepository.observeRooms()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val users: StateFlow<List<UserEntity>> = setupRepository.observeUsers()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val sources: StateFlow<List<BookingSourceEntity>> = setupRepository.observeSources()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _hotel = MutableStateFlow<com.khaga.mobile.kstay.data.local.entity.HotelEntity?>(null)
    val hotel: StateFlow<com.khaga.mobile.kstay.data.local.entity.HotelEntity?> = _hotel

    private val _licenceId = MutableStateFlow<String?>(null)

    /** What this hotel is called on the licence server; null until entered. */
    val licenceId: StateFlow<String?> = _licenceId

    init {
        viewModelScope.launch {
            _hotel.value = setupRepository.hotel()
            _licenceId.value = licenseRepository.hotelId()
        }
    }

    fun saveLicenceId(value: String) {
        viewModelScope.launch {
            licenseRepository.setHotelId(value)
            _licenceId.value = licenseRepository.hotelId()
        }
    }

    fun saveHotel(name: String, address: String, phone: String, gstin: String, checkIn: String, checkOut: String) {
        viewModelScope.launch {
            val current = setupRepository.hotel()
            setupRepository.saveHotel(
                setupRepository.newHotel(name, address, phone, gstin, checkIn, checkOut)
                    .copy(createdAt = current?.createdAt ?: System.currentTimeMillis()),
            )
        }
    }

    fun addRoom(roomNo: String, type: RoomType, ratePaise: Long, maxGuests: Int, done: (Boolean) -> Unit) {
        viewModelScope.launch { done(setupRepository.addRoom(roomNo, type, ratePaise, maxGuests)) }
    }

    fun deleteRoom(id: Long) {
        viewModelScope.launch { setupRepository.deleteRoom(id) }
    }

    fun addStaff(name: String, mobile: String, pin: String) {
        viewModelScope.launch { setupRepository.addStaff(name, mobile, pin) }
    }

    fun changePin(userId: Long, pin: String) {
        viewModelScope.launch { setupRepository.changePin(userId, pin) }
    }

    fun updateSource(source: BookingSourceEntity) {
        viewModelScope.launch { setupRepository.updateSource(source) }
    }

    fun addSource(name: String) {
        viewModelScope.launch { setupRepository.addSource(name, 0.0, isOta = false) }
    }
}
