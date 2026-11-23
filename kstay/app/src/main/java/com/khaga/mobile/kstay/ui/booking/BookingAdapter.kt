package com.khaga.mobile.kstay.ui.booking

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.khaga.mobile.kstay.R
import com.khaga.mobile.kstay.data.local.dao.BookingListItem
import com.khaga.mobile.kstay.data.local.entity.BookingStatus
import com.khaga.mobile.kstay.databinding.ItemBookingBinding
import com.khaga.mobile.kstay.databinding.ItemDayHeaderBinding
import com.khaga.mobile.kstay.ui.common.bindSourceBadge
import com.khaga.mobile.kstay.util.Dates
import com.khaga.mobile.kstay.util.Money

sealed interface BookingRow {
    data class Header(val label: String) : BookingRow
    data class Item(val booking: BookingListItem) : BookingRow
}

/** Groups items under a day heading, the way the Bookings tabs read. */
fun List<BookingListItem>.groupedByDay(useCheckOut: Boolean = false): List<BookingRow> {
    val rows = mutableListOf<BookingRow>()
    var lastDay: Long? = null
    forEach { item ->
        val day = if (useCheckOut) item.booking.checkOutDate else item.booking.checkInDate
        if (day != lastDay) {
            rows += BookingRow.Header(Dates.relativeDay(day))
            lastDay = day
        }
        rows += BookingRow.Item(item)
    }
    return rows
}

class BookingAdapter(
    private val onClick: (BookingListItem) -> Unit,
) : ListAdapter<BookingRow, RecyclerView.ViewHolder>(DIFF) {

    override fun getItemViewType(position: Int): Int =
        if (getItem(position) is BookingRow.Header) TYPE_HEADER else TYPE_ITEM

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return if (viewType == TYPE_HEADER) {
            HeaderHolder(ItemDayHeaderBinding.inflate(inflater, parent, false))
        } else {
            ItemHolder(ItemBookingBinding.inflate(inflater, parent, false))
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val row = getItem(position)) {
            is BookingRow.Header -> (holder as HeaderHolder).binding.headerText.text = row.label
            is BookingRow.Item -> (holder as ItemHolder).bind(row.booking)
        }
    }

    inner class HeaderHolder(val binding: ItemDayHeaderBinding) : RecyclerView.ViewHolder(binding.root)

    inner class ItemHolder(private val binding: ItemBookingBinding) : RecyclerView.ViewHolder(binding.root) {

        fun bind(item: BookingListItem) {
            val context = binding.root.context
            val booking = item.booking
            val nights = Dates.nights(booking.checkInDate, booking.checkOutDate)

            binding.roomChip.text = item.roomNumbers.orEmpty().ifEmpty { "–" }
            binding.guestName.text = item.guestName
            binding.stayLine.text = context.getString(
                R.string.stay_summary,
                Dates.range(booking.checkInDate, booking.checkOutDate),
                nights,
                item.roomNumbers.orEmpty(),
            )
            binding.sourceBadge.bindSourceBadge(item.sourceName)
            binding.amount.text = Money.format(item.grossAmount)

            val due = item.balanceAmount
            when {
                booking.status == BookingStatus.CANCELLED || booking.status == BookingStatus.NO_SHOW -> {
                    binding.moneyLine.setText(R.string.cancelled_rooms_released)
                    binding.moneyLine.setTextColor(context.getColor(R.color.muted))
                }
                due > 0 -> {
                    binding.moneyLine.text = context.getString(R.string.balance_x, Money.format(due))
                    binding.moneyLine.setTextColor(context.getColor(R.color.red))
                }
                else -> {
                    binding.moneyLine.setText(R.string.paid_in_full)
                    binding.moneyLine.setTextColor(context.getColor(R.color.green))
                }
            }
            binding.moneyLine.isVisible = true
            binding.root.setOnClickListener { onClick(item) }
        }
    }

    companion object {
        private const val TYPE_HEADER = 0
        private const val TYPE_ITEM = 1

        private val DIFF = object : DiffUtil.ItemCallback<BookingRow>() {
            override fun areItemsTheSame(oldItem: BookingRow, newItem: BookingRow): Boolean = when {
                oldItem is BookingRow.Header && newItem is BookingRow.Header -> oldItem.label == newItem.label
                oldItem is BookingRow.Item && newItem is BookingRow.Item ->
                    oldItem.booking.booking.id == newItem.booking.booking.id
                else -> false
            }

            override fun areContentsTheSame(oldItem: BookingRow, newItem: BookingRow): Boolean = oldItem == newItem
        }
    }
}
