package com.khaga.mobile.kstay.ui.dashboard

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
import androidx.recyclerview.widget.LinearLayoutManager
import com.khaga.mobile.kstay.R
import com.khaga.mobile.kstay.data.license.AppAccess
import com.khaga.mobile.kstay.data.license.LicenseRepository
import com.khaga.mobile.kstay.data.local.dao.BookingListItem
import com.khaga.mobile.kstay.data.local.entity.RoomEntity
import com.khaga.mobile.kstay.data.repository.BookingRepository
import com.khaga.mobile.kstay.data.repository.SetupRepository
import com.khaga.mobile.kstay.databinding.FragmentDashboardBinding
import com.khaga.mobile.kstay.domain.model.DashboardSummary
import com.khaga.mobile.kstay.ui.booking.BookingAdapter
import com.khaga.mobile.kstay.ui.booking.BookingRow
import com.khaga.mobile.kstay.ui.common.collectWhileStarted
import com.khaga.mobile.kstay.util.Dates
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

/** FR-4 — today at a glance. */
@AndroidEntryPoint
class DashboardFragment : Fragment() {

    private var binding: FragmentDashboardBinding? = null
    private val viewModel: DashboardViewModel by viewModels()

    private val arrivals = BookingAdapter { open(it) }
    private val departures = BookingAdapter { open(it) }
    private val inHouse = BookingAdapter { open(it) }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, state: Bundle?): View =
        FragmentDashboardBinding.inflate(inflater, container, false).also { binding = it }.root

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val b = binding ?: return

        listOf(b.arrivalsList to arrivals, b.departuresList to departures, b.inHouseList to inHouse)
            .forEach { (list, adapter) ->
                list.layoutManager = LinearLayoutManager(requireContext())
                list.adapter = adapter
            }

        b.tileArrivals.tileLabel.setText(R.string.arrivals)
        b.tileDepartures.tileLabel.setText(R.string.departures)
        b.tileInHouse.tileLabel.setText(R.string.in_house)
        b.tileFree.tileLabel.setText(R.string.free_tonight)

        b.addBooking.setOnClickListener {
            findNavController().navigate(R.id.bookingFormFragment)
        }

        viewModel.hotelName.collectWhileStarted(viewLifecycleOwner) { name ->
            b.toolbar.title = getString(R.string.dashboard_title, Dates.full(Dates.today()))
            b.toolbar.subtitle = name
        }

        viewModel.access.collectWhileStarted(viewLifecycleOwner) { access ->
            val readOnly = access == AppAccess.READ_ONLY
            b.readOnlyBanner.isVisible = readOnly
            b.addBooking.isVisible = !readOnly
        }

        viewModel.summary.collectWhileStarted(viewLifecycleOwner) { summary ->
            b.tileArrivals.tileValue.text = summary.arrivals.size.toString()
            b.tileDepartures.tileValue.text = summary.departures.size.toString()
            b.tileInHouse.tileValue.text = summary.inHouse.size.toString()
            b.tileFree.tileValue.text =
                getString(R.string.free_of_total, summary.freeRooms.size, summary.totalRooms)

            b.occupancyPercent.text = getString(R.string.percent, summary.occupancyPercent)
            b.occupancyBar.setProgressCompat(summary.occupancyPercent, true)

            arrivals.submitList(summary.arrivals.map { BookingRow.Item(it) })
            departures.submitList(summary.departures.map { BookingRow.Item(it) })
            inHouse.submitList(summary.inHouse.map { BookingRow.Item(it) })

            b.arrivalsEmpty.isVisible = summary.arrivals.isEmpty()
            b.departuresEmpty.isVisible = summary.departures.isEmpty()
            b.inHouseEmpty.isVisible = summary.inHouse.isEmpty()
        }
    }

    private fun open(item: BookingListItem) {
        findNavController().navigate(
            R.id.bookingDetailFragment,
            bundleOf("bookingId" to item.booking.id),
        )
    }

    override fun onDestroyView() {
        binding?.arrivalsList?.adapter = null
        binding?.departuresList?.adapter = null
        binding?.inHouseList?.adapter = null
        binding = null
        super.onDestroyView()
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class DashboardViewModel @Inject constructor(
    bookingRepository: BookingRepository,
    setupRepository: SetupRepository,
    licenseRepository: LicenseRepository,
) : ViewModel() {

    val access: StateFlow<AppAccess> = licenseRepository.access

    val hotelName: Flow<String> = setupRepository.observeHotel().map { it?.name.orEmpty() }

    val summary: StateFlow<DashboardSummary> = combine(
        bookingRepository.observeArrivals(),
        bookingRepository.observeDepartures(),
        bookingRepository.observeInHouse(),
        bookingRepository.observeOccupiedRoomIds(),
        setupRepository.observeRooms(),
    ) { arrivals, departures, inHouse, occupiedIds, rooms ->
        val active = rooms.filter { it.active }
        DashboardSummary(
            arrivals = arrivals,
            departures = departures,
            inHouse = inHouse,
            freeRooms = active.filterNot { it.id in occupiedIds },
            totalRooms = active.size,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = DashboardSummary(emptyList(), emptyList(), emptyList(), emptyList<RoomEntity>(), 0),
    )
}
