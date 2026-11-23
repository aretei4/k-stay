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
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.chip.Chip
import com.google.android.material.tabs.TabLayout
import com.khaga.mobile.kstay.R
import com.khaga.mobile.kstay.data.license.AppAccess
import com.khaga.mobile.kstay.data.license.LicenseRepository
import com.khaga.mobile.kstay.data.local.dao.BookingListItem
import com.khaga.mobile.kstay.data.local.entity.BookingSourceEntity
import com.khaga.mobile.kstay.data.local.entity.BookingStatus
import com.khaga.mobile.kstay.data.repository.BookingRepository
import com.khaga.mobile.kstay.data.repository.SetupRepository
import com.khaga.mobile.kstay.databinding.FragmentBookingListBinding
import com.khaga.mobile.kstay.ui.common.collectWhileStarted
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

/** FR-10 — tabs, source filter chips and search over one query. */
@AndroidEntryPoint
class BookingListFragment : Fragment() {

    private var binding: FragmentBookingListBinding? = null
    private val viewModel: BookingListViewModel by viewModels()

    private val adapter = BookingAdapter { open(it) }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, state: Bundle?): View =
        FragmentBookingListBinding.inflate(inflater, container, false).also { binding = it }.root

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val b = binding ?: return

        b.bookingList.layoutManager = LinearLayoutManager(requireContext())
        b.bookingList.adapter = adapter

        b.toolbar.inflateMenu(R.menu.menu_search)
        b.toolbar.setOnMenuItemClickListener { item ->
            if (item.itemId == R.id.action_search) {
                b.searchBox.isVisible = !b.searchBox.isVisible
                if (!b.searchBox.isVisible) b.searchInput.setText("")
                true
            } else {
                false
            }
        }

        BookingTab.entries.forEach { tab ->
            b.tabs.addTab(b.tabs.newTab().setText(getString(tab.titleRes)).setTag(tab))
        }
        b.tabs.addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
            override fun onTabSelected(tab: TabLayout.Tab) {
                viewModel.setTab(tab.tag as BookingTab)
            }
            override fun onTabUnselected(tab: TabLayout.Tab) = Unit
            override fun onTabReselected(tab: TabLayout.Tab) = Unit
        })

        b.searchInput.doAfterTextChanged { viewModel.setQuery(it?.toString().orEmpty()) }

        b.addBooking.setOnClickListener { findNavController().navigate(R.id.bookingFormFragment) }

        viewModel.access.collectWhileStarted(viewLifecycleOwner) {
            b.addBooking.isVisible = it != AppAccess.READ_ONLY
        }

        viewModel.sources.collectWhileStarted(viewLifecycleOwner) { sources ->
            buildSourceChips(sources)
        }

        viewModel.rows.collectWhileStarted(viewLifecycleOwner) { rows ->
            adapter.submitList(rows)
            b.emptyView.isVisible = rows.isEmpty()
            b.bookingList.isVisible = rows.isNotEmpty()
        }
    }

    private fun buildSourceChips(sources: List<BookingSourceEntity>) {
        val b = binding ?: return
        if (b.sourceChips.childCount > 0) return

        fun chip(label: String, id: Long?): Chip = Chip(requireContext()).apply {
            text = label
            isCheckable = true
            setOnClickListener { viewModel.setSource(id) }
        }

        val all = chip(getString(R.string.all_sources), null)
        all.isChecked = true
        b.sourceChips.addView(all)
        sources.forEach { b.sourceChips.addView(chip(it.name, it.id)) }
    }

    private fun open(item: BookingListItem) {
        findNavController().navigate(
            R.id.bookingDetailFragment,
            bundleOf("bookingId" to item.booking.id),
        )
    }

    override fun onDestroyView() {
        binding?.bookingList?.adapter = null
        binding = null
        super.onDestroyView()
    }
}

enum class BookingTab(val titleRes: Int, val statuses: List<BookingStatus>, val newestFirst: Boolean) {
    UPCOMING(R.string.tab_upcoming, listOf(BookingStatus.CONFIRMED), false),
    IN_HOUSE(R.string.tab_in_house, listOf(BookingStatus.CHECKED_IN), false),
    PAST(R.string.tab_past, listOf(BookingStatus.CHECKED_OUT), true),
    CANCELLED(R.string.tab_cancelled, listOf(BookingStatus.CANCELLED, BookingStatus.NO_SHOW), true),
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class BookingListViewModel @Inject constructor(
    private val bookingRepository: BookingRepository,
    setupRepository: SetupRepository,
    licenseRepository: LicenseRepository,
) : ViewModel() {

    private data class Filters(val tab: BookingTab, val query: String, val sourceId: Long?)

    private val filters = MutableStateFlow(Filters(BookingTab.UPCOMING, "", null))

    val access: StateFlow<AppAccess> = licenseRepository.access

    val sources: StateFlow<List<BookingSourceEntity>> = setupRepository.observeActiveSources()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val rows: StateFlow<List<BookingRow>> = filters
        .flatMapLatest { f ->
            bookingRepository.search(
                statuses = f.tab.statuses,
                query = f.query,
                sourceId = f.sourceId,
                newestFirst = f.tab.newestFirst,
            )
        }
        .let { flow ->
            kotlinx.coroutines.flow.combine(flow, filters) { items, f ->
                items.groupedByDay(useCheckOut = f.tab == BookingTab.PAST)
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun setTab(tab: BookingTab) { filters.value = filters.value.copy(tab = tab) }
    fun setQuery(query: String) { filters.value = filters.value.copy(query = query) }
    fun setSource(sourceId: Long?) { filters.value = filters.value.copy(sourceId = sourceId) }
}
