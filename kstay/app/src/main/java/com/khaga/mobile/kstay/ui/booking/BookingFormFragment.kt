package com.khaga.mobile.kstay.ui.booking

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.fragment.findNavController
import androidx.navigation.navOptions
import com.google.android.material.chip.Chip
import com.google.android.material.datepicker.MaterialDatePicker
import com.khaga.mobile.kstay.R
import com.khaga.mobile.kstay.data.local.entity.BookingSourceEntity
import com.khaga.mobile.kstay.data.local.entity.PaymentMode
import com.khaga.mobile.kstay.data.local.entity.RoomEntity
import com.khaga.mobile.kstay.data.repository.AuthRepository
import com.khaga.mobile.kstay.data.repository.BookingRepository
import com.khaga.mobile.kstay.data.repository.SetupRepository
import com.khaga.mobile.kstay.databinding.FragmentBookingFormBinding
import com.khaga.mobile.kstay.domain.model.BookingDraft
import com.khaga.mobile.kstay.domain.model.SaveBookingResult
import com.khaga.mobile.kstay.domain.usecase.CheckAvailability
import com.khaga.mobile.kstay.domain.usecase.CreateBooking
import com.khaga.mobile.kstay.ui.common.collectWhileStarted
import com.khaga.mobile.kstay.ui.common.snack
import com.khaga.mobile.kstay.ui.common.setValue
import com.khaga.mobile.kstay.util.Dates
import com.khaga.mobile.kstay.util.Money
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** FR-5 — add or edit a booking; only free rooms are offered (FR-6). */
@AndroidEntryPoint
class BookingFormFragment : Fragment() {

    private var binding: FragmentBookingFormBinding? = null
    private val viewModel: BookingFormViewModel by viewModels()

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, state: Bundle?): View =
        FragmentBookingFormBinding.inflate(inflater, container, false).also { binding = it }.root

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val b = binding ?: return
        val bookingId = arguments?.getLong("bookingId") ?: 0L
        val presetRoom = arguments?.getLong("roomId") ?: 0L
        val presetDay = arguments?.getLong("checkInDay") ?: -1L

        b.toolbar.title = getString(if (bookingId == 0L) R.string.new_booking else R.string.edit_booking)
        b.toolbar.setNavigationOnClickListener { findNavController().popBackStack() }

        viewModel.load(bookingId, presetRoom, presetDay)

        b.checkInDate.setOnClickListener { pickDate(true) }
        b.checkOutDate.setOnClickListener { pickDate(false) }

        buildPaymentModeChips()

        listOf(b.guestMobile to { viewModel.onMobileChanged(b.guestMobile.text.toString()) }).forEach { (field, action) ->
            field.doAfterTextChanged { action() }
        }

        b.saveButton.setOnClickListener {
            viewModel.save(
                guestName = b.guestName.text.toString(),
                guestMobile = b.guestMobile.text.toString(),
                adults = b.adults.text.toString().toIntOrNull() ?: 1,
                children = b.children.text.toString().toIntOrNull() ?: 0,
                otaRef = b.otaRef.text.toString(),
                totalPaise = Money.rupeesToPaise(b.total.text.toString()),
                advancePaise = Money.rupeesToPaise(b.advance.text.toString()),
                notes = b.notes.text.toString(),
            )
        }

        viewModel.sources.collectWhileStarted(viewLifecycleOwner) { buildSourceChips(it) }

        viewModel.state.collectWhileStarted(viewLifecycleOwner) { state ->
            b.checkInDate.text = Dates.full(state.checkIn)
            b.checkOutDate.text = Dates.full(state.checkOut)
            b.nightsLabel.text = resources.getQuantityString(
                R.plurals.nights_plural,
                Dates.nights(state.checkIn, state.checkOut),
                Dates.nights(state.checkIn, state.checkOut),
            )
            b.freeRoomsLabel.text = getString(R.string.free_for_these_dates, state.freeRooms.size)
            buildRoomChips(state.freeRooms, state.selectedRoomIds)

            val source = state.sources.firstOrNull { it.id == state.sourceId }
            b.otaRefBox.isVisible = source?.isOta == true
            b.otaRefBox.hint = getString(R.string.ota_booking_id, source?.name.orEmpty())
            // An OTA hides the guest's number often enough that asking for it would
            // stop the booking being saved at all.
            b.guestMobileBox.hint = getString(
                if (source?.isOta == true) R.string.mobile_optional else R.string.mobile,
            )

            b.returningGuest.isVisible = state.earlierStays > 0
            b.returningGuest.text = getString(R.string.returning_guest, state.earlierStays)

            if (state.suggestedTotal > 0 && b.total.text.isNullOrBlank()) {
                b.total.setValue(Money.editable(state.suggestedTotal))
            }
            state.guestName?.let { if (b.guestName.text.isNullOrBlank()) b.guestName.setValue(it) }
        }

        viewModel.events.collectWhileStarted(viewLifecycleOwner) { event ->
            when (event) {
                is FormEvent.Saved -> findNavController().navigate(
                    R.id.bookingDetailFragment,
                    bundleOf("bookingId" to event.bookingId),
                    navOptions { popUpTo(R.id.bookingFormFragment) { inclusive = true } },
                )
                is FormEvent.Error -> view.snack(event.message)
            }
        }
    }

    private fun pickDate(isCheckIn: Boolean) {
        val state = viewModel.state.value
        val picker = MaterialDatePicker.Builder.datePicker()
            .setSelection(Dates.epochDayToMillis(if (isCheckIn) state.checkIn else state.checkOut))
            .build()
        picker.addOnPositiveButtonClickListener { millis ->
            viewModel.setDate(Dates.millisToEpochDay(millis), isCheckIn)
        }
        picker.show(parentFragmentManager, "date")
    }

    private fun buildSourceChips(sources: List<BookingSourceEntity>) {
        val b = binding ?: return
        if (b.sourceChips.childCount == sources.size && sources.isNotEmpty()) return
        b.sourceChips.removeAllViews()
        sources.forEach { source ->
            val chip = Chip(requireContext()).apply {
                text = source.name
                isCheckable = true
                isChecked = source.id == viewModel.state.value.sourceId
                setOnClickListener { viewModel.setSource(source.id) }
            }
            b.sourceChips.addView(chip)
        }
    }

    private fun buildRoomChips(rooms: List<RoomEntity>, selected: Set<Long>) {
        val b = binding ?: return
        b.roomChips.removeAllViews()
        rooms.forEach { room ->
            val chip = Chip(requireContext()).apply {
                text = room.roomNo
                isCheckable = true
                isChecked = room.id in selected
                setOnClickListener { viewModel.toggleRoom(room.id) }
            }
            b.roomChips.addView(chip)
        }
    }

    private fun buildPaymentModeChips() {
        val b = binding ?: return
        PaymentMode.entries.forEach { mode ->
            val chip = Chip(requireContext()).apply {
                text = mode.label()
                isCheckable = true
                isChecked = mode == PaymentMode.CASH
                setOnClickListener { viewModel.setPaymentMode(mode) }
            }
            b.paymentModeChips.addView(chip)
        }
    }

    override fun onDestroyView() {
        binding = null
        super.onDestroyView()
    }
}

fun PaymentMode.label(): String = when (this) {
    PaymentMode.CASH -> "Cash"
    PaymentMode.UPI -> "UPI"
    PaymentMode.CARD -> "Card"
    PaymentMode.OTA_PREPAID -> "OTA prepaid"
}

data class BookingFormState(
    val bookingId: Long = 0,
    val sources: List<BookingSourceEntity> = emptyList(),
    val sourceId: Long = 0,
    val checkIn: Long = Dates.today(),
    val checkOut: Long = Dates.today() + 1,
    val freeRooms: List<RoomEntity> = emptyList(),
    val selectedRoomIds: Set<Long> = emptySet(),
    val suggestedTotal: Long = 0,
    val earlierStays: Int = 0,
    val guestName: String? = null,
)

sealed interface FormEvent {
    data class Saved(val bookingId: Long) : FormEvent
    data class Error(val message: String) : FormEvent
}

@HiltViewModel
class BookingFormViewModel @Inject constructor(
    private val bookingRepository: BookingRepository,
    private val setupRepository: SetupRepository,
    private val authRepository: AuthRepository,
    private val createBooking: CreateBooking,
    private val checkAvailability: CheckAvailability,
) : ViewModel() {

    private val _state = MutableStateFlow(BookingFormState())
    val state: StateFlow<BookingFormState> = _state

    private val _events = MutableSharedFlow<FormEvent>()
    val events: SharedFlow<FormEvent> = _events

    private var paymentMode = PaymentMode.CASH
    private var loaded = false

    val sources: StateFlow<List<BookingSourceEntity>> = setupRepository.observeActiveSources()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun load(bookingId: Long, presetRoomId: Long, presetDay: Long) {
        if (loaded) return
        loaded = true

        viewModelScope.launch {
            val all = setupRepository.activeSources()
            val existing = bookingId.takeIf { it != 0L }?.let { bookingRepository.detail(it) }

            val checkIn = existing?.item?.booking?.checkInDate
                ?: presetDay.takeIf { it >= 0 }
                ?: Dates.today()
            val checkOut = existing?.item?.booking?.checkOutDate ?: (checkIn + 1)

            _state.value = _state.value.copy(
                bookingId = bookingId,
                sources = all,
                sourceId = existing?.item?.booking?.sourceId ?: all.firstOrNull()?.id ?: 0L,
                checkIn = checkIn,
                checkOut = checkOut,
                selectedRoomIds = existing?.rooms?.map { it.id }?.toSet()
                    ?: setOfNotNull(presetRoomId.takeIf { it != 0L }),
                guestName = existing?.guest?.name,
            )
            refreshRooms()
        }
    }

    fun setSource(id: Long) {
        _state.value = _state.value.copy(sourceId = id)
    }

    fun setPaymentMode(mode: PaymentMode) {
        paymentMode = mode
    }

    fun setDate(day: Long, isCheckIn: Boolean) {
        val current = _state.value
        val checkIn = if (isCheckIn) day else current.checkIn
        var checkOut = if (isCheckIn) current.checkOut else day
        if (checkOut <= checkIn) checkOut = checkIn + 1
        _state.value = current.copy(checkIn = checkIn, checkOut = checkOut)
        refreshRooms()
    }

    fun toggleRoom(roomId: Long) {
        val selected = _state.value.selectedRoomIds.toMutableSet()
        if (!selected.add(roomId)) selected.remove(roomId)
        _state.value = _state.value.copy(selectedRoomIds = selected)
        recalcSuggestedTotal()
    }

    fun onMobileChanged(mobile: String) {
        if (mobile.length < 10) return
        viewModelScope.launch {
            val guest = bookingRepository.guestByMobile(mobile) ?: return@launch
            _state.value = _state.value.copy(
                guestName = guest.name,
                earlierStays = bookingRepository.earlierStays(guest.id),
            )
        }
    }

    private fun refreshRooms() {
        viewModelScope.launch {
            val s = _state.value
            val free = checkAvailability.freeRooms(s.checkIn, s.checkOut, s.bookingId)
            val stillSelected = s.selectedRoomIds.filter { id -> free.any { it.id == id } }.toSet()
            _state.value = s.copy(freeRooms = free, selectedRoomIds = stillSelected)
            recalcSuggestedTotal()
        }
    }

    private fun recalcSuggestedTotal() {
        val s = _state.value
        val nights = Dates.nights(s.checkIn, s.checkOut).coerceAtLeast(1)
        val total = s.freeRooms
            .filter { it.id in s.selectedRoomIds }
            .sumOf { it.baseRate * nights }
        _state.value = s.copy(suggestedTotal = total)
    }

    fun save(
        guestName: String,
        guestMobile: String,
        adults: Int,
        children: Int,
        otaRef: String,
        totalPaise: Long,
        advancePaise: Long,
        notes: String,
    ) {
        val s = _state.value
        viewModelScope.launch {
            val draft = BookingDraft(
                id = s.bookingId,
                sourceId = s.sourceId,
                otaRef = otaRef,
                guestName = guestName,
                guestMobile = guestMobile,
                adults = adults,
                children = children,
                roomIds = s.selectedRoomIds.toList(),
                checkIn = s.checkIn,
                checkOut = s.checkOut,
                totalAmount = if (totalPaise > 0) totalPaise else s.suggestedTotal,
                advanceAmount = advancePaise,
                advanceMode = paymentMode,
                notes = notes,
            )
            when (val result = createBooking(draft, authRepository.currentUser.value?.id ?: 0L)) {
                is SaveBookingResult.Success -> _events.emit(FormEvent.Saved(result.bookingId))
                is SaveBookingResult.Invalid -> _events.emit(FormEvent.Error(result.message))
                SaveBookingResult.DuplicateOtaRef ->
                    _events.emit(FormEvent.Error("This OTA booking ID is already saved for that source"))
                is SaveBookingResult.RoomTaken -> {
                    _events.emit(FormEvent.Error("Room ${result.roomNumbers.joinToString()} is no longer free"))
                    refreshRooms()
                }
            }
        }
    }
}
