package com.khaga.mobile.kstay.ui.checkin

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.FileProvider
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.fragment.findNavController
import com.khaga.mobile.kstay.R
import com.khaga.mobile.kstay.data.backup.DbSnapshotter
import com.khaga.mobile.kstay.data.repository.BookingRepository
import com.khaga.mobile.kstay.databinding.FragmentCheckInBinding
import com.khaga.mobile.kstay.domain.model.BookingDetail
import com.khaga.mobile.kstay.domain.model.CheckInResult
import com.khaga.mobile.kstay.domain.usecase.CheckInBooking
import com.khaga.mobile.kstay.ui.common.collectWhileStarted
import com.khaga.mobile.kstay.ui.common.snack
import com.khaga.mobile.kstay.ui.common.setValue
import com.khaga.mobile.kstay.util.Dates
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject

/** FR-8 — ID proof, the real guest count and the arrival time. */
@AndroidEntryPoint
class CheckInFragment : Fragment() {

    private var binding: FragmentCheckInBinding? = null
    private val viewModel: CheckInViewModel by viewModels()

    @Inject lateinit var snapshotter: DbSnapshotter

    private var photoFile: File? = null
    private var photoUri: Uri? = null

    private val takePicture = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            binding?.idPhoto?.setImageURI(photoUri)
            binding?.takePhoto?.setText(R.string.retake_photo)
        } else {
            photoFile?.delete()
            photoFile = null
        }
    }

    private val bookingId: Long get() = arguments?.getLong("bookingId") ?: 0L

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, state: Bundle?): View =
        FragmentCheckInBinding.inflate(inflater, container, false).also { binding = it }.root

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val b = binding ?: return
        b.toolbar.setNavigationOnClickListener { findNavController().popBackStack() }

        b.idType.setAdapter(ArrayAdapter(requireContext(), android.R.layout.simple_list_item_1, ID_TYPES))
        b.idType.setValue(ID_TYPES.first())
        b.arrivalTime.text = getString(R.string.now_at, Dates.time(System.currentTimeMillis()))

        b.takePhoto.setOnClickListener { capturePhoto() }

        viewModel.load(bookingId)

        viewModel.detail.collectWhileStarted(viewLifecycleOwner) { detail ->
            if (detail == null) return@collectWhileStarted
            val booking = detail.item.booking
            b.toolbar.title = getString(R.string.check_in_room, detail.rooms.joinToString { it.roomNo })
            b.guestName.text = detail.guest.name
            b.stayLine.text = "${Dates.range(booking.checkInDate, booking.checkOutDate)} · " +
                resources.getQuantityString(
                    R.plurals.nights_plural,
                    Dates.nights(booking.checkInDate, booking.checkOutDate),
                    Dates.nights(booking.checkInDate, booking.checkOutDate),
                )
            if (b.adults.text.isNullOrBlank()) b.adults.setValue(booking.adults.toString())
            if (b.children.text.isNullOrBlank()) b.children.setValue(booking.children.toString())
            detail.guest.idNumber?.let { if (b.idNumber.text.isNullOrBlank()) b.idNumber.setValue(it) }
        }

        b.confirmButton.setOnClickListener {
            viewModel.confirm(
                bookingId = bookingId,
                idType = b.idType.text.toString(),
                idNumber = b.idNumber.text.toString(),
                idPhotoPath = photoFile?.absolutePath,
                adults = b.adults.text.toString().toIntOrNull() ?: 1,
                children = b.children.text.toString().toIntOrNull() ?: 0,
            )
        }

        viewModel.events.collectWhileStarted(viewLifecycleOwner) { event ->
            when (event) {
                is CheckInEvent.Done -> findNavController().popBackStack()
                is CheckInEvent.Error -> view.snack(event.message)
            }
        }
    }

    /**
     * The camera app writes straight into app-private storage through the
     * FileProvider, so the photo never lands in the shared gallery (NFR-8).
     */
    private fun capturePhoto() {
        val target = File(snapshotter.photosDir, "id_${bookingId}_${System.currentTimeMillis()}.jpg")
        val uri = FileProvider.getUriForFile(
            requireContext(),
            "${requireContext().packageName}.fileprovider",
            target,
        )
        val intent = Intent(MediaStore.ACTION_IMAGE_CAPTURE)
            .putExtra(MediaStore.EXTRA_OUTPUT, uri)
            .addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION)

        if (intent.resolveActivity(requireContext().packageManager) == null) {
            requireView().snack(getString(R.string.take_photo))
            return
        }
        photoFile = target
        photoUri = uri
        takePicture.launch(intent)
    }

    override fun onDestroyView() {
        binding = null
        super.onDestroyView()
    }

    companion object {
        val ID_TYPES = listOf("Aadhaar", "Driving licence", "Passport", "Voter ID", "PAN")
    }
}

sealed interface CheckInEvent {
    data object Done : CheckInEvent
    data class Error(val message: String) : CheckInEvent
}

@HiltViewModel
class CheckInViewModel @Inject constructor(
    private val bookingRepository: BookingRepository,
    private val checkInBooking: CheckInBooking,
) : ViewModel() {

    private val _detail = MutableStateFlow<BookingDetail?>(null)
    val detail: StateFlow<BookingDetail?> = _detail

    private val _events = MutableSharedFlow<CheckInEvent>()
    val events: SharedFlow<CheckInEvent> = _events

    fun load(bookingId: Long) {
        viewModelScope.launch { _detail.value = bookingRepository.detail(bookingId) }
    }

    fun confirm(
        bookingId: Long,
        idType: String,
        idNumber: String,
        idPhotoPath: String?,
        adults: Int,
        children: Int,
    ) {
        viewModelScope.launch {
            when (val result = checkInBooking(bookingId, idType, idNumber, idPhotoPath, adults, children)) {
                CheckInResult.Success -> _events.emit(CheckInEvent.Done)
                is CheckInResult.Invalid -> _events.emit(CheckInEvent.Error(result.message))
                is CheckInResult.RoomOccupied -> _events.emit(
                    CheckInEvent.Error("Room ${result.roomNumbers.joinToString()} is still occupied"),
                )
            }
        }
    }
}
