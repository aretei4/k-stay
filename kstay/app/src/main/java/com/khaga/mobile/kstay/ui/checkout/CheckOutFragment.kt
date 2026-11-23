package com.khaga.mobile.kstay.ui.checkout

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.fragment.findNavController
import androidx.navigation.navOptions
import com.google.android.material.chip.Chip
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.khaga.mobile.kstay.R
import com.khaga.mobile.kstay.data.local.entity.ChargeType
import com.khaga.mobile.kstay.data.local.entity.PaymentMode
import com.khaga.mobile.kstay.data.repository.BookingRepository
import com.khaga.mobile.kstay.databinding.DialogAddChargeBinding
import com.khaga.mobile.kstay.databinding.FragmentCheckOutBinding
import com.khaga.mobile.kstay.domain.model.BookingDetail
import com.khaga.mobile.kstay.domain.model.CheckOutResult
import com.khaga.mobile.kstay.domain.usecase.CheckOutBooking
import com.khaga.mobile.kstay.ui.booking.label
import com.khaga.mobile.kstay.ui.common.addKeyValue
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
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/** FR-9 — extras, discount, balance and the payment that frees the room. */
@AndroidEntryPoint
class CheckOutFragment : Fragment() {

    private var binding: FragmentCheckOutBinding? = null
    private val viewModel: CheckOutViewModel by viewModels()

    private val bookingId: Long get() = arguments?.getLong("bookingId") ?: 0L

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, state: Bundle?): View =
        FragmentCheckOutBinding.inflate(inflater, container, false).also { binding = it }.root

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val b = binding ?: return
        b.toolbar.setNavigationOnClickListener { findNavController().popBackStack() }

        PaymentMode.entries.filter { it != PaymentMode.OTA_PREPAID }.forEach { mode ->
            b.modeChips.addView(
                Chip(requireContext()).apply {
                    text = mode.label()
                    isCheckable = true
                    isChecked = mode == PaymentMode.CASH
                    setOnClickListener { viewModel.setMode(mode) }
                },
            )
        }

        b.addCharge.setOnClickListener { showAddChargeDialog() }
        b.billButton.setOnClickListener {
            findNavController().navigate(R.id.billFragment, bundleOf("bookingId" to bookingId))
        }
        b.settleButton.setOnClickListener { viewModel.settle(bookingId, b.gstSwitch.isChecked) }

        viewModel.load(bookingId)

        viewModel.state.collectWhileStarted(viewLifecycleOwner) { state ->
            val detail = state.detail ?: return@collectWhileStarted
            val booking = detail.item.booking

            b.toolbar.title = getString(R.string.check_out_room, detail.rooms.joinToString { it.roomNo })
            b.guestName.text = detail.guest.name
            b.stayLine.text = "${Dates.range(booking.checkInDate, booking.checkOutDate)} · " +
                resources.getQuantityString(
                    R.plurals.nights_plural,
                    Dates.nights(booking.checkInDate, booking.checkOutDate),
                    Dates.nights(booking.checkInDate, booking.checkOutDate),
                )

            b.chargeLines.removeAllViews()
            val nights = Dates.nights(booking.checkInDate, booking.checkOutDate).coerceAtLeast(1)
            b.chargeLines.addKeyValue(
                getString(R.string.room) + " · ${nights * detail.rooms.size} × " +
                    Money.format(if (detail.rooms.isEmpty()) 0 else booking.totalAmount / (nights * detail.rooms.size)),
                Money.format(booking.totalAmount),
            )
            state.lines.forEachIndexed { index, line ->
                val row = b.chargeLines.addKeyValue(line.label, Money.format(line.amountPaise))
                row.root.setOnClickListener { viewModel.removeLine(index) }
            }

            b.grossTotal.text = Money.format(state.gross)

            b.paymentLines.removeAllViews()
            detail.payments.forEach {
                b.paymentLines.addKeyValue(it.mode.label(), Money.format(it.amount))
            }

            val due = state.balance
            b.balanceLabel.setText(
                when {
                    due > 0 -> R.string.balance_to_collect
                    due < 0 -> R.string.refund_due
                    else -> R.string.nothing_to_collect
                },
            )
            b.balanceValue.text = Money.format(kotlin.math.abs(due))
            b.balanceValue.setTextColor(
                requireContext().getColor(if (due > 0) R.color.red else R.color.green),
            )
            b.collectCard.isVisible = due > 0
        }

        viewModel.events.collectWhileStarted(viewLifecycleOwner) { event ->
            when (event) {
                is CheckOutEvent.Done -> findNavController().navigate(
                    R.id.billFragment,
                    bundleOf("bookingId" to event.bookingId),
                    navOptions { popUpTo(R.id.checkOutFragment) { inclusive = true } },
                )
                is CheckOutEvent.Error -> view.snack(event.message)
            }
        }
    }

    private fun showAddChargeDialog() {
        val dialogBinding = DialogAddChargeBinding.inflate(layoutInflater)
        val types = ChargeType.entries.filter { it != ChargeType.ROOM }
        dialogBinding.chargeType.setAdapter(
            ArrayAdapter(requireContext(), android.R.layout.simple_list_item_1, types.map { it.label() }),
        )
        dialogBinding.chargeType.setValue(ChargeType.FOOD.label())

        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.add_charge_or_discount)
            .setView(dialogBinding.root)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.add) { _, _ ->
                val type = types.firstOrNull { it.label() == dialogBinding.chargeType.text.toString() }
                    ?: ChargeType.OTHER
                val label = dialogBinding.chargeLabel.text.toString().ifBlank { type.label() }
                val amount = Money.rupeesToPaise(dialogBinding.chargeAmount.text.toString())
                if (amount != 0L) viewModel.addLine(CheckOutBooking.ChargeLine(type, label, amount))
            }
            .show()
    }

    override fun onDestroyView() {
        binding = null
        super.onDestroyView()
    }
}

fun ChargeType.label(): String = when (this) {
    ChargeType.ROOM -> "Room"
    ChargeType.FOOD -> "Food"
    ChargeType.LAUNDRY -> "Laundry"
    ChargeType.EXTRA_BED -> "Extra bed"
    ChargeType.OTHER -> "Other"
    ChargeType.DISCOUNT -> "Discount"
}

data class CheckOutState(
    val detail: BookingDetail? = null,
    val lines: List<CheckOutBooking.ChargeLine> = emptyList(),
) {
    private val extras: Long
        get() = lines.sumOf { if (it.type == ChargeType.DISCOUNT) -kotlin.math.abs(it.amountPaise) else it.amountPaise }

    val gross: Long get() = (detail?.item?.booking?.totalAmount ?: 0L) + extras
    val balance: Long get() = gross - (detail?.paid ?: 0L)
}

sealed interface CheckOutEvent {
    data class Done(val bookingId: Long) : CheckOutEvent
    data class Error(val message: String) : CheckOutEvent
}

@HiltViewModel
class CheckOutViewModel @Inject constructor(
    private val bookingRepository: BookingRepository,
    private val checkOutBooking: CheckOutBooking,
) : ViewModel() {

    private val _state = MutableStateFlow(CheckOutState())
    val state: StateFlow<CheckOutState> = _state

    private val _events = MutableSharedFlow<CheckOutEvent>()
    val events: SharedFlow<CheckOutEvent> = _events

    private var mode = PaymentMode.CASH

    fun load(bookingId: Long) {
        viewModelScope.launch {
            val detail = bookingRepository.detail(bookingId)
            _state.value = CheckOutState(
                detail = detail,
                // Extras already on the booking stay editable on this screen.
                lines = detail?.charges.orEmpty()
                    .filter { it.type != ChargeType.ROOM }
                    .map { CheckOutBooking.ChargeLine(it.type, it.note ?: it.type.label(), it.amount) },
            )
        }
    }

    fun setMode(value: PaymentMode) { mode = value }

    fun addLine(line: CheckOutBooking.ChargeLine) {
        _state.value = _state.value.copy(lines = _state.value.lines + line)
    }

    fun removeLine(index: Int) {
        _state.value = _state.value.copy(
            lines = _state.value.lines.filterIndexed { i, _ -> i != index },
        )
    }

    fun settle(bookingId: Long, gstInvoice: Boolean) {
        val collect = _state.value.balance.coerceAtLeast(0)
        viewModelScope.launch {
            when (val result = checkOutBooking(bookingId, _state.value.lines, collect, mode, gstInvoice)) {
                is CheckOutResult.Success -> _events.emit(CheckOutEvent.Done(result.bookingId))
                is CheckOutResult.Invalid -> _events.emit(CheckOutEvent.Error(result.message))
            }
        }
    }
}
