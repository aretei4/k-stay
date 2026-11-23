package com.khaga.mobile.kstay.ui.checkin

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ContentResolver
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.ImageView
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.FileProvider
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.ViewModel
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewModelScope
import androidx.navigation.fragment.findNavController
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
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
import com.khaga.mobile.kstay.util.Photos
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject

/** FR-8 — ID proof, the real guest count and the arrival time. */
@AndroidEntryPoint
class CheckInFragment : Fragment() {

    private var binding: FragmentCheckInBinding? = null
    private val viewModel: CheckInViewModel by viewModels()

    @Inject lateinit var snapshotter: DbSnapshotter

    /** The photos this check-in will be saved with, per side of the ID. */
    private val photos = mutableMapOf<IdSide, File>()

    /** Which side the camera app is photographing right now, and into what file. */
    private var pending: Pair<IdSide, File>? = null

    /**
     * The ML Kit scanner finds the card's edges, waits for a sharp frame and hands
     * back a cropped, deskewed page — the camera app's autofocus alone could not do
     * that. It brings its own camera UI, so this app still asks for no CAMERA
     * permission, and [captureWithCamera] takes over wherever it cannot run.
     */
    private val scanDocument =
        registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
            val (side, target) = pending ?: return@registerForActivityResult
            pending = null

            val page = GmsDocumentScanningResult.fromActivityResultIntent(result.data)
                ?.pages
                ?.firstOrNull()
            if (result.resultCode != Activity.RESULT_OK || page == null) return@registerForActivityResult

            val resolver = requireContext().contentResolver
            viewLifecycleOwner.lifecycleScope.launch {
                val copied = withContext(Dispatchers.IO) { copyInto(resolver, page.imageUri, target) }
                if (copied) {
                    photos.put(side, target)?.takeIf { it != target }?.delete()
                    showPhoto(side)
                } else {
                    target.delete()
                    requireView().snack(getString(R.string.photo_not_saved))
                }
            }
        }

    private val takePhoto = registerForActivityResult(ActivityResultContracts.TakePicture()) { saved ->
        val (side, file) = pending ?: return@registerForActivityResult
        pending = null
        if (saved && file.length() > 0L) {
            // Only drop the photo being replaced once its replacement is on disk, so
            // backing out of a retake leaves the first one in place.
            photos.put(side, file)?.takeIf { it != file }?.delete()
            showPhoto(side)
        } else {
            file.delete()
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

        b.idPhotoFront.setOnClickListener { capturePhoto(IdSide.FRONT) }
        b.idPhotoBack.setOnClickListener { capturePhoto(IdSide.BACK) }
        b.removeFront.setOnClickListener { removePhoto(IdSide.FRONT) }
        b.removeBack.setOnClickListener { removePhoto(IdSide.BACK) }

        savedInstanceState?.getString(STATE_PENDING_SIDE)?.let { name ->
            val file = savedInstanceState.getString(STATE_PENDING)?.let(::File)
            if (file != null) pending = IdSide.valueOf(name) to file
        }
        IdSide.entries.forEach { side ->
            savedInstanceState?.getString(side.stateKey)
                ?.let(::File)
                ?.takeIf { it.exists() }
                ?.let { photos[side] = it }
            showPhoto(side)
        }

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
                idPhotoFront = photos[IdSide.FRONT]?.absolutePath,
                idPhotoBack = photos[IdSide.BACK]?.absolutePath,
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
    private fun capturePhoto(side: IdSide) {
        val target = File(
            snapshotter.photosDir,
            "id_${bookingId}_${side.suffix}_${System.currentTimeMillis()}.jpg",
        )
        pending = side to target

        GmsDocumentScanning.getClient(SCANNER_OPTIONS)
            .getStartScanIntent(requireActivity())
            .addOnSuccessListener { sender ->
                if (binding == null) return@addOnSuccessListener
                runCatching { scanDocument.launch(IntentSenderRequest.Builder(sender).build()) }
                    .onFailure { captureWithCamera(side, target) }
            }
            .addOnFailureListener {
                // No Play services, or the scanner module has never been downloaded
                // and there is no connection to fetch it. The stay still gets its ID.
                if (binding == null) return@addOnFailureListener
                requireView().snack(getString(R.string.scanner_unavailable))
                captureWithCamera(side, target)
            }
    }

    /** The plain camera app, for when the scanner cannot run. */
    private fun captureWithCamera(side: IdSide, target: File) {
        pending = side to target
        try {
            takePhoto.launch(
                FileProvider.getUriForFile(
                    requireContext(),
                    "${requireContext().packageName}.fileprovider",
                    target,
                ),
            )
        } catch (e: ActivityNotFoundException) {
            pending = null
            requireView().snack(getString(R.string.no_camera_app))
        }
    }

    /** The scanner writes to its own cache, so the page is copied before it goes. */
    private fun copyInto(resolver: ContentResolver, source: Uri, target: File): Boolean =
        runCatching {
            resolver.openInputStream(source)?.use { input ->
                target.outputStream().use { output -> input.copyTo(output) }
            } ?: return false
            target.length() > 0
        }.getOrDefault(false)

    /** Throws the photo away here and now; nothing has been written to the guest yet. */
    private fun removePhoto(side: IdSide) {
        photos.remove(side)?.delete()
        showPhoto(side)
    }

    private fun showPhoto(side: IdSide) {
        val b = binding ?: return
        val image: ImageView
        val remove: View
        when (side) {
            IdSide.FRONT -> {
                image = b.idPhotoFront
                remove = b.removeFront
            }
            IdSide.BACK -> {
                image = b.idPhotoBack
                remove = b.removeBack
            }
        }

        val file = photos[side]
        if (file == null) {
            image.setImageResource(R.drawable.ic_camera)
            remove.isVisible = false
            return
        }

        val bitmap = Photos.decodeUpright(file, SLOT_PX)
        if (bitmap == null) {
            photos.remove(side)
            requireView().snack(getString(R.string.photo_not_saved))
            showPhoto(side)
            return
        }
        image.setImageBitmap(bitmap)
        remove.isVisible = true
    }

    /**
     * The camera app is heavy, so this fragment is often recreated behind it.
     * Without the paths, a photo that was taken is dropped on the way back.
     */
    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        IdSide.entries.forEach { side ->
            photos[side]?.let { outState.putString(side.stateKey, it.absolutePath) }
        }
        pending?.let { (side, file) ->
            outState.putString(STATE_PENDING_SIDE, side.name)
            outState.putString(STATE_PENDING, file.absolutePath)
        }
    }

    override fun onDestroyView() {
        binding = null
        super.onDestroyView()
    }

    /** The two sides of an ID proof, each with its own slot on this screen. */
    enum class IdSide(val suffix: String, val stateKey: String) {
        FRONT("front", "idPhotoFrontPath"),
        BACK("back", "idPhotoBackPath"),
    }

    companion object {
        val ID_TYPES = listOf("Aadhaar", "Driving licence", "Passport", "Voter ID", "PAN")
        private const val STATE_PENDING = "pendingPhotoPath"
        private const val STATE_PENDING_SIDE = "pendingPhotoSide"

        /** Big enough to read an ID number off the slot, small enough to decode fast. */
        private const val SLOT_PX = 1280

        /**
         * One page, JPEG, no gallery import: an ID proof is photographed here and
         * now, and nothing from the shared gallery belongs in the guest record.
         */
        private val SCANNER_OPTIONS = GmsDocumentScannerOptions.Builder()
            .setGalleryImportAllowed(false)
            .setPageLimit(1)
            .setResultFormats(GmsDocumentScannerOptions.RESULT_FORMAT_JPEG)
            .setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_FULL)
            .build()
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
        idPhotoFront: String?,
        idPhotoBack: String?,
        adults: Int,
        children: Int,
    ) {
        viewModelScope.launch {
            val result = checkInBooking(
                bookingId = bookingId,
                idType = idType,
                idNumber = idNumber,
                idPhotoFront = idPhotoFront,
                idPhotoBack = idPhotoBack,
                adults = adults,
                children = children,
            )
            when (result) {
                CheckInResult.Success -> _events.emit(CheckInEvent.Done)
                is CheckInResult.Invalid -> _events.emit(CheckInEvent.Error(result.message))
                is CheckInResult.RoomOccupied -> _events.emit(
                    CheckInEvent.Error("Room ${result.roomNumbers.joinToString()} is still occupied"),
                )
            }
        }
    }
}
