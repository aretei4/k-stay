package com.khaga.mobile.kstay.ui.common

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.khaga.mobile.kstay.databinding.ItemTwoLineBinding

/**
 * One list row with a title, a subtitle and an optional trailing action.
 * Rooms, staff users, booking sources and the backup list all use it.
 */
class TwoLineAdapter<T : Any>(
    private val idOf: (T) -> Any,
    private val title: (T) -> String,
    private val subtitle: (T) -> String,
    private val actionLabel: ((T) -> String?)? = null,
    private val onAction: ((T) -> Unit)? = null,
    private val onClick: ((T) -> Unit)? = null,
) : ListAdapter<T, TwoLineAdapter<T>.Holder>(diff(idOf)) {

    inner class Holder(val binding: ItemTwoLineBinding) : RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder =
        Holder(ItemTwoLineBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val item = getItem(position)
        holder.binding.title.text = title(item)
        holder.binding.subtitle.text = subtitle(item)

        val label = actionLabel?.invoke(item)
        holder.binding.action.isVisible = label != null
        holder.binding.action.text = label.orEmpty()
        holder.binding.action.setOnClickListener { onAction?.invoke(item) }

        holder.binding.root.setOnClickListener { onClick?.invoke(item) }
        holder.binding.root.isClickable = onClick != null
    }

    companion object {
        private fun <T : Any> diff(idOf: (T) -> Any) = object : DiffUtil.ItemCallback<T>() {
            override fun areItemsTheSame(oldItem: T, newItem: T) = idOf(oldItem) == idOf(newItem)
            override fun areContentsTheSame(oldItem: T, newItem: T) = oldItem == newItem
        }
    }
}
