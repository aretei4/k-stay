package com.khaga.mobile.kstay.ui.checkin

import android.content.ActivityNotFoundException
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.os.Bundle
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

    /** The photo this check-in will be saved with. */
    private var photoFile: File? = null

    /** The file the camera app is writing into right now, if any. */
    private var pendingFile: File? = null

    private val takePhoto = registerForActivityResult(ActivityResultContracts.TakePicture()) { saved ->
        val pending = pendingFile
        pendingFile = null
        if (saved && (pending?.length() ?: 0L) > 0L) {
            // Only drop the photo being replaced once its replacement is on disk, so
            // backing out of a retake leaves the first one in place.
            photoFile?.takeIf { it != pending }?.delete()
            photoFile = pending
            showPhoto()
        } else {
            pending?.delete()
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

        photoFile = savedInstanceState?.getString(STATE_PHOTO)?.let(::File)?.takeIf { it.exists() }
        pendingFile = savedInstanceState?.getString(STATE_PENDING)?.let(::File)
        if (photoFile != null) showPhoto()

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
     *
     * There is deliberately no `resolveActivity` check first: from Android 11 that
     * returns null unless the camera app is visible to this one, so it reported "no
     * camera" on phones that have one. Launching and catching the miss is honest.
     */
    private fun capturePhoto() {
        val target = File(snapshotter.photosDir, "id_${bookingId}_${System.currentTimeMillis()}.jpg")
        pendingFile = target
        try {
            takePhoto.launch(
                FileProvider.getUriForFile(
                    requireContext(),
                    "${requireContext().packageName}.fileprovider",
                    target,
                ),
            )
        } catch (e: ActivityNotFoundException) {
            pendingFile = null
            requireView().snack(getString(R.string.no_camera_app))
        }
    }

    private fun showPhoto() {
        val b = binding ?: return
        val file = photoFile ?: return
        val bitmap = decodeUpright(file)
        if (bitmap == null) {
            photoFile = null
            requireView().snack(getString(R.string.photo_not_saved))
            return
        }
        b.idPhoto.setImageBitmap(bitmap)
        b.takePhoto.setText(R.string.retake_photo)
    }

    /**
     * A full-size camera JPEG is tens of megabytes once decoded, which the old
     * `setImageURI` did on the main thread, so it is sampled down to what the slot
     * can use. BitmapFactory also ignores the EXIF orientation, which left a
     * portrait shot lying on its side.
     */
    private fun decodeUpright(file: File, maxPx: Int = 1280): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > maxPx) sample *= 2
        val bitmap = BitmapFactory.decodeFile(
            file.absolutePath,
            BitmapFactory.Options().apply { inSampleSize = sample },
        ) ?: return null

        @Suppress("DEPRECATION")
        val orientation = runCatching {
            android.media.ExifInterface(file.absolutePath).getAttributeInt(
                android.media.ExifInterface.TAG_ORIENTATION,
                android.media.ExifInterface.ORIENTATION_NORMAL,
            )
        }.getOrDefault(android.media.ExifInterface.ORIENTATION_NORMAL)

        val degrees = when (orientation) {
            android.media.ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            android.media.ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            android.media.ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> return bitmap
        }
        return Bitmap.createBitmap(
            bitmap,
            0,
            0,
            bitmap.width,
            bitmap.height,
            Matrix().apply { postRotate(degrees) },
            true,
        )
    }

    /**
     * The camera app is heavy, so this fragment is often recreated behind it.
     * Without the path, a photo that was taken is dropped on the way back.
     */
    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        photoFile?.let { outState.putString(STATE_PHOTO, it.absolutePath) }
        pendingFile?.let { outState.putString(STATE_PENDING, it.absolutePath) }
    }

    override fun onDestroyView() {
        binding = null
        super.onDestroyView()
    }

    companion object {
        val ID_TYPES = listOf("Aadhaar", "Driving licence", "Passport", "Voter ID", "PAN")
        private const val STATE_PHOTO = "idPhotoPath"
        private const val STATE_PENDING = "pendingPhotoPath"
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
