package com.khaga.mobile.kstay.ui.checkout

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.FileProvider
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.fragment.findNavController
import com.khaga.mobile.kstay.R
import com.khaga.mobile.kstay.data.local.entity.HotelEntity
import com.khaga.mobile.kstay.data.repository.BookingRepository
import com.khaga.mobile.kstay.data.repository.SetupRepository
import com.khaga.mobile.kstay.databinding.FragmentBillBinding
import com.khaga.mobile.kstay.domain.model.BookingDetail
import com.khaga.mobile.kstay.ui.booking.label
import com.khaga.mobile.kstay.ui.common.addDivider
import com.khaga.mobile.kstay.ui.common.addKeyValue
import com.khaga.mobile.kstay.ui.common.collectWhileStarted
import com.khaga.mobile.kstay.ui.common.snack
import com.khaga.mobile.kstay.util.BillPdfGenerator
import com.khaga.mobile.kstay.util.Dates
import com.khaga.mobile.kstay.util.Money
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject

/** The bill on screen, and the same thing as a PDF to share or print. */
@AndroidEntryPoint
class BillFragment : Fragment() {

    private var binding: FragmentBillBinding? = null
    private val viewModel: BillViewModel by viewModels()

    private val bookingId: Long get() = arguments?.getLong("bookingId") ?: 0L

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, state: Bundle?): View =
        FragmentBillBinding.inflate(inflater, container, false).also { binding = it }.root

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val b = binding ?: return
        b.toolbar.title = getString(R.string.bill_pdf)
        b.toolbar.setNavigationOnClickListener { findNavController().popBackStack() }

        viewModel.load(bookingId)

        b.savePdf.setOnClickListener { viewModel.makePdf(print = true) }
        b.shareBill.setOnClickListener { viewModel.makePdf(print = false) }

        viewModel.state.collectWhileStarted(viewLifecycleOwner) { state ->
            val detail = state.detail ?: return@collectWhileStarted
            val hotel = state.hotel ?: return@collectWhileStarted
            render(detail, hotel)
        }

        viewModel.events.collectWhileStarted(viewLifecycleOwner) { event ->
            when (event) {
                is BillEvent.Share -> sharePdf(event.file, event.print)
                is BillEvent.Error -> view.snack(event.message)
            }
        }
    }

    private fun render(detail: BookingDetail, hotel: HotelEntity) {
        val b = binding ?: return
        val booking = detail.item.booking

        b.hotelName.text = hotel.name
        b.hotelMeta.text = buildString {
            append(hotel.address)
            append("\nPhone ").append(hotel.phone)
            if (booking.gstInvoice && !hotel.gstin.isNullOrBlank()) append(" · GSTIN ").append(hotel.gstin)
        }
        b.billTo.text = listOf(detail.guest.name, detail.guest.mobile)
            .filter { it.isNotBlank() }
            .joinToString(" · ")

        val nights = Dates.nights(booking.checkInDate, booking.checkOutDate)
        b.stayLine.text = getString(
            R.string.bill_stay_line,
            detail.rooms.joinToString { it.roomNo },
            Dates.dayMonthYear(booking.checkInDate),
            Dates.dayMonthYear(booking.checkOutDate),
            nights,
        )

        b.billLines.removeAllViews()
        val roomNights = (nights * detail.rooms.size).coerceAtLeast(1)
        b.billLines.addKeyValue(
            "Room charges ($roomNights × ${Money.format(booking.totalAmount / roomNights)})",
            Money.format(booking.totalAmount),
        )
        detail.charges.forEach {
            b.billLines.addKeyValue(it.note ?: it.type.label(), Money.format(it.amount))
        }
        b.billLines.addDivider()
        b.billLines.addKeyValue(getString(R.string.total), Money.format(detail.gross), bold = true)
        detail.payments.forEach {
            b.billLines.addKeyValue(
                "${Dates.dayMonth(Dates.localDay(it.paidAt))} · ${it.mode.label()}",
                Money.format(it.amount),
            )
        }
        b.billLines.addDivider()
        val due = detail.balance
        b.billLines.addKeyValue(
            getString(if (due > 0) R.string.balance else R.string.paid_in_full),
            Money.format(if (due > 0) due else detail.paid),
            bold = true,
        )
    }

    private fun sharePdf(file: File, print: Boolean) {
        val uri = FileProvider.getUriForFile(
            requireContext(),
            "${requireContext().packageName}.fileprovider",
            file,
        )
        val intent = Intent(Intent.ACTION_SEND)
            .setType("application/pdf")
            .putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        startActivity(Intent.createChooser(intent, getString(if (print) R.string.bill_pdf else R.string.share_bill)))
    }

    override fun onDestroyView() {
        binding = null
        super.onDestroyView()
    }
}

data class BillState(val detail: BookingDetail? = null, val hotel: HotelEntity? = null)

sealed interface BillEvent {
    data class Share(val file: File, val print: Boolean) : BillEvent
    data class Error(val message: String) : BillEvent
}

@HiltViewModel
class BillViewModel @Inject constructor(
    private val bookingRepository: BookingRepository,
    private val setupRepository: SetupRepository,
    private val pdfGenerator: BillPdfGenerator,
) : ViewModel() {

    private val _state = MutableStateFlow(BillState())
    val state: StateFlow<BillState> = _state

    private val _events = MutableSharedFlow<BillEvent>()
    val events: SharedFlow<BillEvent> = _events

    fun load(bookingId: Long) {
        viewModelScope.launch {
            _state.value = BillState(
                detail = bookingRepository.detail(bookingId),
                hotel = setupRepository.hotel(),
            )
        }
    }

    fun makePdf(print: Boolean) {
        val detail = _state.value.detail
        val hotel = _state.value.hotel
        if (detail == null || hotel == null) return

        viewModelScope.launch {
            runCatching { pdfGenerator.create(hotel, detail) }
                .onSuccess { _events.emit(BillEvent.Share(it, print)) }
                .onFailure { _events.emit(BillEvent.Error(it.message ?: "Could not create the PDF")) }
        }
    }
}
