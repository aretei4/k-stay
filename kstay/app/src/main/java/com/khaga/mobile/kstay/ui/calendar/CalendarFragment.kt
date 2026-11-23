package com.khaga.mobile.kstay.ui.calendar

import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import androidx.core.os.bundleOf
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.fragment.findNavController
import com.khaga.mobile.kstay.R
import com.khaga.mobile.kstay.data.license.AppAccess
import com.khaga.mobile.kstay.data.license.LicenseRepository
import com.khaga.mobile.kstay.data.local.dao.CalendarCell
import com.khaga.mobile.kstay.data.local.entity.RoomEntity
import com.khaga.mobile.kstay.data.repository.BookingRepository
import com.khaga.mobile.kstay.data.repository.SetupRepository
import com.khaga.mobile.kstay.databinding.FragmentCalendarBinding
import com.khaga.mobile.kstay.databinding.ItemCalendarRowBinding
import com.khaga.mobile.kstay.ui.common.collectWhileStarted
import com.khaga.mobile.kstay.ui.common.dp
import com.khaga.mobile.kstay.util.Dates
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

/** FR-4 / FR-6 — rooms down the side, the next 14 days across. */
@AndroidEntryPoint
class CalendarFragment : Fragment() {

    private var binding: FragmentCalendarBinding? = null
    private val viewModel: CalendarViewModel by viewModels()

    private lateinit var adapter: CalendarAdapter

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, state: Bundle?): View =
        FragmentCalendarBinding.inflate(inflater, container, false).also { binding = it }.root

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val b = binding ?: return

        adapter = CalendarAdapter(
            onBooking = { bookingId ->
                findNavController().navigate(R.id.bookingDetailFragment, bundleOf("bookingId" to bookingId))
            },
            onFreeCell = { roomId, day ->
                if (viewModel.access.value != AppAccess.READ_ONLY) {
                    findNavController().navigate(
                        R.id.bookingFormFragment,
                        bundleOf("roomId" to roomId, "checkInDay" to day),
                    )
                }
            },
        )
        b.calendarRows.layoutManager = LinearLayoutManager(requireContext())
        b.calendarRows.adapter = adapter

        b.prevWeek.setOnClickListener { viewModel.shiftWeek(-1) }
        b.nextWeek.setOnClickListener { viewModel.shiftWeek(1) }

        viewModel.grid.collectWhileStarted(viewLifecycleOwner) { grid ->
            b.rangeLabel.text = "${Dates.dayMonth(grid.from)} – ${Dates.dayMonth(grid.from + CalendarViewModel.DAYS - 1)}"
            renderHeader(grid.from)
            adapter.submitList(grid.rows)
        }
    }

    private fun renderHeader(from: Long) {
        val b = binding ?: return
        b.dayHeader.removeAllViews()

        val spacer = TextView(requireContext())
        spacer.width = requireContext().dp(CalendarAdapter.ROOM_COL_DP)
        b.dayHeader.addView(spacer)

        repeat(CalendarViewModel.DAYS) { index ->
            val day = from + index
            val label = TextView(requireContext()).apply {
                width = requireContext().dp(CalendarAdapter.DAY_COL_DP)
                gravity = Gravity.CENTER
                textSize = 11f
                setPadding(0, requireContext().dp(8), 0, requireContext().dp(8))
                text = "${Dates.weekday(day)}\n${Dates.dayOfMonth(day)}"
                if (day == Dates.today()) {
                    setTextColor(requireContext().getColor(R.color.navy))
                    setTypeface(typeface, android.graphics.Typeface.BOLD)
                } else {
                    setTextColor(requireContext().getColor(R.color.muted))
                }
            }
            b.dayHeader.addView(label)
        }
    }

    override fun onDestroyView() {
        binding?.calendarRows?.adapter = null
        binding = null
        super.onDestroyView()
    }
}

/** One room, with its booked stretches laid out across the day columns. */
data class CalendarRow(
    val room: RoomEntity,
    val from: Long,
    val cells: List<CalendarCell>,
)

data class CalendarGrid(val from: Long, val rows: List<CalendarRow>)

class CalendarAdapter(
    private val onBooking: (Long) -> Unit,
    private val onFreeCell: (roomId: Long, day: Long) -> Unit,
) : ListAdapter<CalendarRow, CalendarAdapter.Holder>(DIFF) {

    inner class Holder(val binding: ItemCalendarRowBinding) : RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder =
        Holder(ItemCalendarRowBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val row = getItem(position)
        val context = holder.binding.root.context
        val dayWidth = context.dp(DAY_COL_DP)

        holder.binding.roomNo.text = row.room.roomNo
        holder.binding.cells.removeAllViews()
        holder.binding.cells.layoutParams.width = dayWidth * CalendarViewModel.DAYS

        val occupied = BooleanArray(CalendarViewModel.DAYS)

        row.cells.forEach { cell ->
            val start = (cell.cellCheckIn - row.from).coerceAtLeast(0L).toInt()
            val end = (cell.cellCheckOut - row.from).coerceAtMost(CalendarViewModel.DAYS.toLong()).toInt()
            val span = (end - start).coerceAtLeast(1)
            for (i in start until (start + span).coerceAtMost(CalendarViewModel.DAYS)) occupied[i] = true

            val bar = TextView(context).apply {
                text = shortName(cell.guestName)
                textSize = 11f
                maxLines = 1
                gravity = Gravity.CENTER_VERTICAL
                setPadding(context.dp(8), 0, context.dp(4), 0)
                setBackgroundResource(R.drawable.bg_calendar_bar)
                background.mutate().setTint(context.getColor(backgroundFor(cell.sourceName)))
                setTextColor(context.getColor(foregroundFor(cell.sourceName)))
                setOnClickListener { onBooking(cell.bookingId) }
            }
            val params = FrameLayout.LayoutParams(dayWidth * span - context.dp(6), context.dp(28))
            params.leftMargin = dayWidth * start + context.dp(3)
            params.topMargin = context.dp(10)
            holder.binding.cells.addView(bar, params)
        }

        // The first free day gets a tap target that pre-fills the booking form.
        val firstFree = occupied.indexOfFirst { !it }
        if (firstFree >= 0) {
            val plus = TextView(context).apply {
                text = "+"
                textSize = 15f
                gravity = Gravity.CENTER
                setBackgroundResource(R.drawable.bg_calendar_free)
                setTextColor(context.getColor(R.color.muted))
                setOnClickListener { onFreeCell(row.room.id, row.from + firstFree) }
            }
            val params = FrameLayout.LayoutParams(context.dp(30), context.dp(26))
            params.leftMargin = dayWidth * firstFree + context.dp(4)
            params.topMargin = context.dp(11)
            holder.binding.cells.addView(plus, params)
        }
    }

    private fun shortName(name: String): String {
        val parts = name.trim().split(Regex("\\s+"))
        return if (parts.size > 1) "${parts.first().first()}. ${parts.last()}" else name
    }

    private fun backgroundFor(source: String) = when (source.lowercase()) {
        "direct" -> R.color.green_bg
        "makemytrip", "mmt" -> R.color.red_bg
        "agoda" -> R.color.purple_bg
        "booking.com" -> R.color.blue_bg
        "goibibo" -> R.color.amber_bg
        "airbnb" -> R.color.pink_bg
        else -> R.color.grey_bg
    }

    private fun foregroundFor(source: String) = when (source.lowercase()) {
        "direct" -> R.color.green
        "makemytrip", "mmt" -> R.color.red
        "agoda" -> R.color.purple
        "booking.com" -> R.color.blue
        "goibibo" -> R.color.amber
        "airbnb" -> R.color.pink
        else -> R.color.muted
    }

    companion object {
        const val ROOM_COL_DP = 52
        const val DAY_COL_DP = 64

        private val DIFF = object : DiffUtil.ItemCallback<CalendarRow>() {
            override fun areItemsTheSame(oldItem: CalendarRow, newItem: CalendarRow) =
                oldItem.room.id == newItem.room.id
            override fun areContentsTheSame(oldItem: CalendarRow, newItem: CalendarRow) = oldItem == newItem
        }
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class CalendarViewModel @Inject constructor(
    private val bookingRepository: BookingRepository,
    setupRepository: SetupRepository,
    licenseRepository: LicenseRepository,
) : ViewModel() {

    private val weekOffset = MutableStateFlow(0)

    val access: StateFlow<AppAccess> = licenseRepository.access

    val grid: StateFlow<CalendarGrid> = weekOffset
        .flatMapLatest { offset ->
            val from = Dates.today() + offset * DAYS
            combine(
                setupRepository.observeRooms(),
                bookingRepository.observeCalendar(from, from + DAYS),
            ) { rooms, cells ->
                CalendarGrid(
                    from = from,
                    rows = rooms.filter { it.active }.map { room ->
                        CalendarRow(room, from, cells.filter { it.roomId == room.id })
                    },
                )
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CalendarGrid(Dates.today(), emptyList()))

    fun shiftWeek(direction: Int) {
        weekOffset.value += direction
    }

    companion object {
        /** A week fits a phone; the doc asks for 7–14 days. */
        const val DAYS = 7
    }
}
