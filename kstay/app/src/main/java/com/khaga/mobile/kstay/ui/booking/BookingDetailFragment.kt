package com.khaga.mobile.kstay.ui.booking

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.fragment.findNavController
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.khaga.mobile.kstay.R
import com.khaga.mobile.kstay.data.license.AppAccess
import com.khaga.mobile.kstay.data.license.LicenseRepository
import com.khaga.mobile.kstay.data.local.entity.BookingStatus
import com.khaga.mobile.kstay.data.print.PrintRepository
import com.khaga.mobile.kstay.data.remote.NotificationSender
import com.khaga.mobile.kstay.data.repository.BookingRepository
import com.khaga.mobile.kstay.data.repository.SetupRepository
import com.khaga.mobile.kstay.databinding.DialogAmountBinding
import com.khaga.mobile.kstay.databinding.FragmentBookingDetailBinding
import com.khaga.mobile.kstay.domain.model.BookingDetail
import com.khaga.mobile.kstay.domain.usecase.CancelBooking
import com.khaga.mobile.kstay.ui.common.addDivider
import com.khaga.mobile.kstay.ui.common.addKeyValue
import com.khaga.mobile.kstay.ui.common.bindSourceBadge
import com.khaga.mobile.kstay.ui.common.bindStatusBadge
import com.khaga.mobile.kstay.ui.common.collectWhileStarted
import com.khaga.mobile.kstay.ui.common.message
import com.khaga.mobile.kstay.ui.common.snack
import com.khaga.mobile.kstay.domain.print.PrintResult
import com.khaga.mobile.kstay.util.Dates
import com.khaga.mobile.kstay.util.Money
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/** FR-7 — the booking in full, plus every action it can take next. */
@AndroidEntryPoint
class BookingDetailFragment : Fragment() {

    private var binding: FragmentBookingDetailBinding? = null
    private val viewModel: BookingDetailViewModel by viewModels()

    @Inject lateinit var notificationSender: NotificationSender

    private val bookingId: Long get() = arguments?.getLong("bookingId") ?: 0L

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, state: Bundle?): View =
        FragmentBookingDetailBinding.inflate(inflater, container, false).also { binding = it }.root

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val b = binding ?: return
        b.toolbar.title = getString(R.string.booking)
        b.toolbar.setNavigationOnClickListener { findNavController().popBackStack() }

        viewModel.load(bookingId)

        viewModel.detail.collectWhileStarted(viewLifecycleOwner) { detail ->
            if (detail != null) render(detail)
            updateActionBar()
        }
        viewModel.access.collectWhileStarted(viewLifecycleOwner) { updateActionBar() }
        viewModel.printEvents.collectWhileStarted(viewLifecycleOwner) { view.snack(it) }
    }

    /**
     * Both flows feed this: the licence state usually lands before the booking has
     * loaded, and asking then would read a null status and leave the bar hidden.
     */
    private fun updateActionBar() {
        val b = binding ?: return
        b.actionBar.isVisible = viewModel.access.value != AppAccess.READ_ONLY &&
            viewModel.detail.value?.item?.booking?.status.isActive()
    }

    private fun BookingStatus?.isActive() =
        this == BookingStatus.CONFIRMED || this == BookingStatus.CHECKED_IN

    private fun render(detail: BookingDetail) {
        val b = binding ?: return
        val booking = detail.item.booking

        b.statusBadge.bindStatusBadge(booking.status)
        b.sourceBadge.bindSourceBadge(detail.item.sourceName)
        b.guestName.text = detail.guest.name
        // An OTA booking can have no number; nothing to show and nothing to call.
        val mobile = detail.guest.mobile.takeIf { it.isNotBlank() }
        b.guestMobile.text = mobile ?: getString(R.string.no_mobile_on_file)
        b.callButton.isVisible = mobile != null
        b.whatsappButton.isVisible = mobile != null
        b.otaRefLine.isVisible = booking.otaRef != null
        b.otaRefLine.text = "${detail.item.sourceName} · ${booking.otaRef.orEmpty()} · ${booking.bookingNo}"

        b.callButton.setOnClickListener {
            startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:${detail.guest.mobile}")))
        }
        b.whatsappButton.setOnClickListener {
            val message = getString(
                R.string.whatsapp_message,
                detail.guest.name,
                Dates.range(booking.checkInDate, booking.checkOutDate),
                detail.item.roomNumbers.orEmpty(),
            )
            startActivity(notificationSender.shareIntent(detail.guest.mobile, message))
        }

        b.stayLines.removeAllViews()
        b.stayLines.addKeyValue(getString(R.string.check_in), "${Dates.full(booking.checkInDate)} · ${viewModel.checkInTime}")
        b.stayLines.addKeyValue(getString(R.string.check_out), "${Dates.full(booking.checkOutDate)} · ${viewModel.checkOutTime}")
        b.stayLines.addKeyValue(
            getString(if (detail.rooms.size > 1) R.string.rooms else R.string.room),
            detail.rooms.joinToString { it.roomNo },
        )
        b.stayLines.addKeyValue(
            getString(R.string.nights),
            Dates.nights(booking.checkInDate, booking.checkOutDate).toString(),
        )
        b.stayLines.addKeyValue(
            getString(R.string.guests),
            if (booking.children > 0) {
                getString(R.string.guests_line_children, booking.adults, booking.children)
            } else {
                getString(R.string.guests_line, booking.adults)
            },
        )
        detail.guest.idNumber?.let {
            b.stayLines.addKeyValue(getString(R.string.id_proof), "${detail.guest.idType.orEmpty()} · $it")
        }

        b.paymentLines.removeAllViews()
        b.paymentLines.addKeyValue(getString(R.string.total), Money.format(detail.gross), bold = true)
        b.paymentLines.addKeyValue(getString(R.string.paid), Money.format(detail.paid))
        b.paymentLines.addKeyValue(getString(R.string.balance), Money.format(detail.balance), bold = true)
        if (detail.payments.isNotEmpty() || detail.charges.isNotEmpty()) b.paymentLines.addDivider()
        detail.charges.forEach {
            b.paymentLines.addKeyValue(it.note ?: it.type.name, Money.format(it.amount))
        }
        detail.payments.forEach {
            b.paymentLines.addKeyValue(
                "${Dates.dayMonth(Dates.millisToEpochDay(it.paidAt))} · ${it.mode.label()}",
                Money.format(it.amount),
            )
        }

        b.notesCard.isVisible = !booking.notes.isNullOrBlank()
        b.notes.text = booking.notes.orEmpty()

        b.viewBill.isVisible = booking.status == BookingStatus.CHECKED_OUT
        b.viewBill.setOnClickListener {
            findNavController().navigate(R.id.billFragment, bundleOf("bookingId" to booking.id))
        }

        // PR-2 - the final bill once the guest has left, an advance receipt
        // while they are still staying and have paid something.
        b.printBill.isVisible = booking.status == BookingStatus.CHECKED_OUT
        b.printBill.setOnClickListener { viewModel.printBill(booking.id, requireActivity()) }

        b.printReceipt.isVisible = booking.status != BookingStatus.CHECKED_OUT && detail.paid > 0
        b.printReceipt.setOnClickListener {
            viewModel.printAdvanceReceipt(booking.id, requireActivity())
        }

        // actions
        val canCheckIn = booking.status == BookingStatus.CONFIRMED && booking.checkInDate <= Dates.today()
        val canCheckOut = booking.status == BookingStatus.CHECKED_IN

        b.primaryAction.isVisible = canCheckIn || canCheckOut
        b.primaryAction.setText(if (canCheckOut) R.string.do_check_out else R.string.do_check_in)
        b.primaryAction.setOnClickListener {
            val target = if (canCheckOut) R.id.checkOutFragment else R.id.checkInFragment
            findNavController().navigate(target, bundleOf("bookingId" to booking.id))
        }

        b.noShowAction.isVisible = booking.status == BookingStatus.CONFIRMED
        b.cancelAction.setOnClickListener { confirmCancel(detail, noShow = false) }
        b.noShowAction.setOnClickListener { confirmCancel(detail, noShow = true) }
    }

    /** Keeps the booking for reports and records anything retained as a payment. */
    private fun confirmCancel(detail: BookingDetail, noShow: Boolean) {
        val dialogBinding = DialogAmountBinding.inflate(layoutInflater)
        dialogBinding.message.text = getString(
            R.string.rooms_released_note,
            detail.rooms.joinToString { it.roomNo },
            Dates.range(detail.item.booking.checkInDate, detail.item.booking.checkOutDate),
        )

        MaterialAlertDialogBuilder(requireContext())
            .setTitle(if (noShow) R.string.confirm_no_show_title else R.string.confirm_cancel_title)
            .setView(dialogBinding.root)
            .setNegativeButton(R.string.keep_booking, null)
            .setPositiveButton(if (noShow) R.string.mark_no_show else R.string.cancel_booking) { _, _ ->
                viewModel.cancel(
                    bookingId = detail.item.booking.id,
                    noShow = noShow,
                    retainedPaise = Money.rupeesToPaise(dialogBinding.amountInput.text.toString()),
                )
                findNavController().popBackStack()
            }
            .show()
    }

    override fun onDestroyView() {
        binding = null
        super.onDestroyView()
    }
}

@HiltViewModel
class BookingDetailViewModel @Inject constructor(
    private val bookingRepository: BookingRepository,
    private val setupRepository: SetupRepository,
    private val cancelBooking: CancelBooking,
    private val printRepository: PrintRepository,
    @ApplicationContext private val context: Context,
    licenseRepository: LicenseRepository,
) : ViewModel() {

    private val _detail = MutableStateFlow<BookingDetail?>(null)
    val detail: StateFlow<BookingDetail?> = _detail

    private val _printEvents = MutableSharedFlow<String>()

    /** A message for the snackbar: what printed, or why it did not. */
    val printEvents: SharedFlow<String> = _printEvents

    fun printBill(bookingId: Long, activity: Activity) {
        report { printRepository.printBill(bookingId, activity) }
    }

    fun printAdvanceReceipt(bookingId: Long, activity: Activity) {
        report { printRepository.printAdvanceReceipt(bookingId, activity) }
    }

    private fun report(block: suspend () -> PrintResult) {
        viewModelScope.launch {
            _printEvents.emit(
                when (val result = block()) {
                    is PrintResult.Success -> context.getString(R.string.printed)
                    is PrintResult.Failed ->
                        result.reason.message(context, printRepository.settings.value)
                },
            )
        }
    }

    val access: StateFlow<AppAccess> = licenseRepository.access

    var checkInTime: String = ""
        private set
    var checkOutTime: String = ""
        private set

    fun load(bookingId: Long) {
        viewModelScope.launch {
            setupRepository.hotel()?.let {
                checkInTime = it.checkInTime
                checkOutTime = it.checkOutTime
            }
            // Re-read on every emission so a check-in or payment shows at once.
            bookingRepository.observeBooking(bookingId).collect {
                _detail.value = bookingRepository.detail(bookingId)
            }
        }
    }

    fun cancel(bookingId: Long, noShow: Boolean, retainedPaise: Long) {
        viewModelScope.launch { cancelBooking(bookingId, noShow, retainedPaise) }
    }
}
