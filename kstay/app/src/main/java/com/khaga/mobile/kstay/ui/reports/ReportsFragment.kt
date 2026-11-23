package com.khaga.mobile.kstay.ui.reports

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.chip.Chip
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.progressindicator.LinearProgressIndicator
import com.khaga.mobile.kstay.R
import com.khaga.mobile.kstay.data.license.AppAccess
import com.khaga.mobile.kstay.data.license.LicenseRepository
import com.khaga.mobile.kstay.data.local.dao.IdProofRow
import com.khaga.mobile.kstay.data.local.dao.SourceRevenueRow
import com.khaga.mobile.kstay.data.repository.BookingRepository
import com.khaga.mobile.kstay.data.repository.SetupRepository
import com.khaga.mobile.kstay.databinding.FragmentReportsBinding
import com.khaga.mobile.kstay.databinding.ItemIdProofBinding
import com.khaga.mobile.kstay.domain.model.ReportSummary
import com.khaga.mobile.kstay.ui.booking.BookingAdapter
import com.khaga.mobile.kstay.ui.booking.BookingRow
import com.khaga.mobile.kstay.ui.common.addDivider
import com.khaga.mobile.kstay.ui.common.bindSourceBadge
import com.khaga.mobile.kstay.ui.common.collectWhileStarted
import com.khaga.mobile.kstay.ui.common.dp
import com.khaga.mobile.kstay.ui.common.snack
import com.khaga.mobile.kstay.util.CsvExporter
import com.khaga.mobile.kstay.util.Dates
import com.khaga.mobile.kstay.util.Money
import com.khaga.mobile.kstay.util.Photos
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject

/** FR-11 — occupancy, revenue and commission by source, pending balances, CSV. */
@AndroidEntryPoint
class ReportsFragment : Fragment() {

    private var binding: FragmentReportsBinding? = null
    private val viewModel: ReportsViewModel by viewModels()

    private val pendingAdapter = BookingAdapter { item ->
        findNavController().navigate(
            R.id.bookingDetailFragment,
            bundleOf("bookingId" to item.booking.id),
        )
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, state: Bundle?): View =
        FragmentReportsBinding.inflate(inflater, container, false).also { binding = it }.root

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val b = binding ?: return

        b.pendingList.layoutManager = LinearLayoutManager(requireContext())
        b.pendingList.adapter = pendingAdapter

        b.tileOccupancy.tileLabel.setText(R.string.occupancy)
        b.tileRevenue.tileLabel.setText(R.string.revenue)
        b.tileAvgRate.tileLabel.setText(R.string.avg_rate)
        b.tileRoomNights.tileLabel.setText(R.string.room_nights)

        ReportRange.entries.forEach { range ->
            b.rangeChips.addView(
                Chip(requireContext()).apply {
                    text = getString(range.labelRes)
                    isCheckable = true
                    isChecked = range == ReportRange.DAYS_7
                    setOnClickListener { viewModel.setRange(range) }
                },
            )
        }

        b.exportCsv.setOnClickListener { viewModel.exportCsv() }

        viewModel.summary.collectWhileStarted(viewLifecycleOwner) { render(it) }

        viewModel.idProofs.collectWhileStarted(viewLifecycleOwner) { renderIdProofs(it) }
        viewModel.access.collectWhileStarted(viewLifecycleOwner) { renderIdProofs(viewModel.idProofs.value) }

        viewModel.events.collectWhileStarted(viewLifecycleOwner) { event ->
            when (event) {
                is ReportsEvent.Csv -> shareCsv(event.file)
                is ReportsEvent.IdPhotosDeleted -> view.snack(getString(R.string.delete_id_photos_done))
                is ReportsEvent.Error -> view.snack(event.message)
            }
        }
    }

    private fun render(summary: ReportSummary) {
        val b = binding ?: return

        b.rangeLabel.text = "${Dates.dayMonth(summary.fromDay)} – ${Dates.dayMonth(summary.toDay)}"
        b.tileOccupancy.tileValue.text = getString(R.string.percent, summary.occupancyPercent)
        b.tileRevenue.tileValue.text = Money.format(summary.revenue)
        b.tileRevenue.tileValue.textSize = 20f
        b.tileAvgRate.tileValue.text = Money.format(summary.averageRate)
        b.tileAvgRate.tileValue.textSize = 20f
        b.tileRoomNights.tileValue.text = summary.roomNights.toString()

        b.sourceLines.removeAllViews()
        val max = summary.bySource.maxOfOrNull { it.revenue } ?: 1L
        if (summary.bySource.isEmpty()) {
            b.sourceLines.addView(
                android.widget.TextView(requireContext()).apply {
                    setText(R.string.nothing_here)
                    setTextColor(requireContext().getColor(R.color.muted))
                },
            )
        }
        summary.bySource.forEach { row -> addSourceRow(row, max) }

        pendingAdapter.submitList(summary.pendingDues.map { BookingRow.Item(it) })
    }

    private fun addSourceRow(row: SourceRevenueRow, maxRevenue: Long) {
        val b = binding ?: return
        val context = requireContext()

        val container = android.widget.LinearLayout(context).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            setPadding(0, 0, 0, context.dp(14))
        }

        val head = android.widget.LinearLayout(context)
        val badge = android.widget.TextView(context).apply {
            setPadding(context.dp(9), context.dp(3), context.dp(9), context.dp(3))
            textSize = 11.5f
            bindSourceBadge(row.sourceName)
        }
        val amount = android.widget.TextView(context).apply {
            text = Money.format(row.revenue)
            textSize = 14f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(context.getColor(R.color.ink))
            layoutParams = android.widget.LinearLayout.LayoutParams(
                0,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                1f,
            )
            gravity = android.view.Gravity.END
        }
        head.addView(badge)
        head.addView(amount)
        container.addView(head)

        val bar = LinearProgressIndicator(context).apply {
            this.max = 100
            trackCornerRadius = context.dp(99)
            trackThickness = context.dp(8)
            setProgressCompat(((row.revenue * 100) / maxRevenue.coerceAtLeast(1)).toInt(), false)
        }
        container.addView(bar)

        if (row.commissionPct > 0) {
            val commission = Math.round(row.revenue * row.commissionPct / 100.0)
            container.addView(
                android.widget.TextView(context).apply {
                    text = getString(
                        R.string.commission_line,
                        row.commissionPct.toInt().toString(),
                        Money.format(commission),
                        Money.format(row.revenue - commission),
                    )
                    textSize = 12f
                    setTextColor(context.getColor(R.color.muted))
                },
            )
        }
        b.sourceLines.addView(container)
    }

    /**
     * FR-11 — the ID proofs the phone is still holding, so the owner can look at
     * what was photographed and delete it once the stay is settled (NFR-8).
     */
    private fun renderIdProofs(rows: List<IdProofRow>) {
        val b = binding ?: return
        val context = requireContext()
        b.idProofLines.removeAllViews()

        if (rows.isEmpty()) {
            b.idProofLines.addView(
                android.widget.TextView(context).apply {
                    setText(R.string.no_id_proofs)
                    setTextColor(context.getColor(R.color.muted))
                    setPadding(0, context.dp(10), 0, context.dp(10))
                },
            )
            return
        }

        val canDelete = viewModel.access.value != AppAccess.READ_ONLY
        rows.forEachIndexed { index, row ->
            if (index > 0) b.idProofLines.addDivider()
            val item = ItemIdProofBinding.inflate(layoutInflater, b.idProofLines, true)
            item.proofName.text = row.guestName
            item.proofId.text = listOfNotNull(row.idType, row.idNumber)
                .filter { it.isNotBlank() }
                .joinToString(" · ")
            item.proofId.isVisible = item.proofId.text.isNotBlank()
            item.proofStay.text = row.lastStayDay
                ?.let { getString(R.string.last_stay, Dates.full(it)) }
                .orEmpty()
            item.proofStay.isVisible = row.lastStayDay != null
            bindThumbnail(item.proofFront, row.frontPath)
            bindThumbnail(item.proofBack, row.backPath)
            item.deleteProof.isVisible = canDelete
            item.deleteProof.setOnClickListener { confirmDeleteIdPhotos(row) }
        }
    }

    private fun bindThumbnail(view: ImageView, path: String?) {
        val bitmap = path?.let { Photos.decodeUpright(File(it), THUMB_PX) }
        if (bitmap == null) {
            // Either that side was never photographed, or the file is gone.
            view.setImageResource(R.drawable.ic_camera)
            view.alpha = 0.3f
        } else {
            view.setImageBitmap(bitmap)
            view.alpha = 1f
        }
    }

    private fun confirmDeleteIdPhotos(row: IdProofRow) {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.delete_id_photos)
            .setMessage(getString(R.string.delete_id_photos_ask, row.guestName))
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.delete) { _, _ -> viewModel.deleteIdPhotos(row.guestId) }
            .show()
    }

    private fun shareCsv(file: File) {
        val uri = androidx.core.content.FileProvider.getUriForFile(
            requireContext(),
            "${requireContext().packageName}.fileprovider",
            file,
        )
        startActivity(
            Intent.createChooser(
                Intent(Intent.ACTION_SEND)
                    .setType("text/csv")
                    .putExtra(Intent.EXTRA_STREAM, uri)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
                getString(R.string.export_csv),
            ),
        )
    }

    override fun onDestroyView() {
        binding?.pendingList?.adapter = null
        binding = null
        super.onDestroyView()
    }

    private companion object {
        /** The thumbnails are 110dp tall; this reads clearly without the decode cost. */
        const val THUMB_PX = 480
    }
}

enum class ReportRange(val days: Int, val labelRes: Int) {
    DAYS_7(7, R.string.last_7_days),
    DAYS_30(30, R.string.last_30_days),
    DAYS_90(90, R.string.this_quarter),
}

sealed interface ReportsEvent {
    data class Csv(val file: File) : ReportsEvent
    data object IdPhotosDeleted : ReportsEvent
    data class Error(val message: String) : ReportsEvent
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class ReportsViewModel @Inject constructor(
    private val bookingRepository: BookingRepository,
    private val setupRepository: SetupRepository,
    private val csvExporter: CsvExporter,
    licenseRepository: LicenseRepository,
) : ViewModel() {

    val access: StateFlow<AppAccess> = licenseRepository.access

    private val range = MutableStateFlow(ReportRange.DAYS_7)

    private val _events = MutableSharedFlow<ReportsEvent>()
    val events: SharedFlow<ReportsEvent> = _events

    val summary: StateFlow<ReportSummary> = range
        .flatMapLatest { selected ->
            val to = Dates.today() + 1
            val from = to - selected.days
            combine(
                bookingRepository.observeRevenueBySource(from, to),
                bookingRepository.observeRoomNights(from, to),
                bookingRepository.observePendingDues(),
                setupRepository.observeRooms(),
            ) { bySource, roomNights, pending, rooms ->
                ReportSummary(
                    fromDay = from,
                    toDay = to - 1,
                    roomNights = roomNights,
                    capacityNights = rooms.count { it.active }.toLong() * selected.days,
                    bySource = bySource,
                    pendingDues = pending,
                )
            }
        }
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5_000),
            ReportSummary(Dates.today(), Dates.today(), 0, 0, emptyList(), emptyList()),
        )

    val idProofs: StateFlow<List<IdProofRow>> = bookingRepository.observeIdProofs()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun setRange(value: ReportRange) { range.value = value }

    fun deleteIdPhotos(guestId: Long) {
        viewModelScope.launch {
            runCatching { bookingRepository.deleteIdPhotos(guestId) }
                .onSuccess { _events.emit(ReportsEvent.IdPhotosDeleted) }
                .onFailure { _events.emit(ReportsEvent.Error(it.message ?: "Could not delete the photos")) }
        }
    }

    fun exportCsv() {
        viewModelScope.launch {
            val selected = range.value
            val to = Dates.today() + 1
            val from = to - selected.days
            runCatching {
                csvExporter.exportBookings(
                    rows = bookingRepository.bookingsInRange(from, to),
                    fileName = "kstay_bookings_${Dates.isoDate(from)}_${Dates.isoDate(to - 1)}.csv",
                )
            }
                .onSuccess { _events.emit(ReportsEvent.Csv(it)) }
                .onFailure { _events.emit(ReportsEvent.Error(it.message ?: "Export failed")) }
        }
    }
}
