package com.khaga.mobile.kstay.ui.common

import android.content.Context
import android.graphics.PorterDuff
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.google.android.material.snackbar.Snackbar
import com.khaga.mobile.kstay.R
import com.khaga.mobile.kstay.data.local.entity.BookingStatus
import com.khaga.mobile.kstay.databinding.PartKvLineBinding
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

/** Collects a flow only while the view is started. */
fun <T> Flow<T>.collectWhileStarted(owner: LifecycleOwner, block: (T) -> Unit) {
    owner.lifecycleScope.launch {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            collect { block(it) }
        }
    }
}

fun View.snack(message: String) {
    Snackbar.make(this, message, Snackbar.LENGTH_LONG).show()
}

fun View.showIf(condition: Boolean) {
    isVisible = condition
}

/**
 * Source colours follow the UX spec: Direct green, MakeMyTrip red, Agoda purple,
 * Booking.com blue, Goibibo amber, Airbnb pink, anything else grey.
 */
fun TextView.bindSourceBadge(sourceName: String) {
    val (fg, bg) = when (sourceName.lowercase()) {
        "direct" -> R.color.green to R.color.green_bg
        "makemytrip", "mmt" -> R.color.red to R.color.red_bg
        "agoda" -> R.color.purple to R.color.purple_bg
        "booking.com" -> R.color.blue to R.color.blue_bg
        "goibibo" -> R.color.amber to R.color.amber_bg
        "airbnb" -> R.color.pink to R.color.pink_bg
        else -> R.color.muted to R.color.grey_bg
    }
    text = sourceName
    setTextColor(ContextCompat.getColor(context, fg))
    tintBadge(ContextCompat.getColor(context, bg))
}

fun TextView.bindStatusBadge(status: BookingStatus) {
    val (label, fg, bg) = when (status) {
        BookingStatus.CONFIRMED -> Triple("Confirmed", R.color.navy, R.color.navy_light)
        BookingStatus.CHECKED_IN -> Triple("In-house", R.color.green, R.color.green_bg)
        BookingStatus.CHECKED_OUT -> Triple("Checked out", R.color.muted, R.color.grey_bg)
        BookingStatus.CANCELLED -> Triple("Cancelled", R.color.red, R.color.red_bg)
        BookingStatus.NO_SHOW -> Triple("No-show", R.color.red, R.color.red_bg)
    }
    text = label
    setTextColor(ContextCompat.getColor(context, fg))
    tintBadge(ContextCompat.getColor(context, bg))
}

private fun TextView.tintBadge(color: Int) {
    background = ContextCompat.getDrawable(context, R.drawable.bg_badge)?.mutate()?.apply {
        setColorFilter(color, PorterDuff.Mode.SRC_IN)
    }
}

/** Adds a "label ..... value" line to a container, the way the detail cards read. */
fun ViewGroup.addKeyValue(key: String, value: String, bold: Boolean = false): PartKvLineBinding {
    val binding = PartKvLineBinding.inflate(LayoutInflater.from(context), this, true)
    binding.key.text = key
    binding.value.text = value
    if (bold) binding.value.setTypeface(binding.value.typeface, android.graphics.Typeface.BOLD)
    return binding
}

fun ViewGroup.addDivider() {
    val line = View(context)
    line.layoutParams = ViewGroup.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        context.dp(1),
    )
    line.setBackgroundColor(ContextCompat.getColor(context, R.color.line))
    addView(line)
}

fun Context.dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
