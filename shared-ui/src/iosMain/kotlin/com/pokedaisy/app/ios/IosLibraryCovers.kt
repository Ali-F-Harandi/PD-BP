@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)

package com.pokedaisy.app.ios

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.pokedaisy.app.companion.data.writeAtomically
import com.pokedaisy.app.companion.i18n.tr
import com.pokedaisy.app.companion.ui.*
import com.pokedaisy.app.game.RomPicker
import kotlinx.cinterop.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okio.FileSystem
import okio.SYSTEM
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.jetbrains.skia.Rect
import org.jetbrains.skia.SamplingMode
import org.jetbrains.skia.Surface
import org.jetbrains.skia.impl.use
import platform.CoreFoundation.*
import platform.CoreGraphics.CGImageRelease
import platform.Foundation.CFBridgingRetain
import platform.Foundation.NSURL
import platform.ImageIO.*
import platform.PhotosUI.*
import platform.UIKit.UIImage
import platform.UIKit.UIImagePNGRepresentation
import platform.UIKit.UIViewController
import platform.UIKit.modalInPresentation
import platform.UniformTypeIdentifiers.UTTypeImage
import platform.darwin.NSObject
import platform.posix.memcpy
import kotlin.math.roundToInt

/**
 * SET COVER on iOS: a picture from Photos or Files, framed in a square crop (pan / pinch), saved as a PNG at [file] (the
 * library's own cover path), then [saved] (the host marks it manual and redraws). The library draws the covers and has
 * REPLACE / RESET COVER itself.
 */
internal class IosLibraryCovers(
    private val host: () -> UIViewController,
    private val error: (String) -> Unit,
    private val file: (String) -> okio.Path,
    private val saved: (String) -> Unit,
) {
    private enum class Source(val label: String) { PHOTOS("PHOTOS"), FILES("FILES") }
    private class Request(val rom: String)
    private class Picked(val rom: String, val image: Image)
    private var choosing by mutableStateOf<String?>(null)
    private var loading by mutableStateOf<Request?>(null)
    private var picked by mutableStateOf<Picked?>(null)
    private var saving by mutableStateOf(false)
    private var photoDelegate: PHPickerViewControllerDelegateProtocol? = null

    fun choose(rom: String) { choosing = rom }

    @Composable
    fun Dialogs(m: GbaTextMetrics, small: GbaTextMetrics) {
        val scope = rememberCoroutineScope()
        choosing?.let { rom ->
            OptionSelector(tr("SET COVER"), Source.entries, Source.PHOTOS, { tr(it.label) }, m,
                onPick = { source ->
                    choosing = null
                    pick(rom, source, scope)
                },
                onDismiss = { choosing = null })
        }
        if (loading != null) {
            OptionConfirm(tr("SET COVER"), tr("LOADING…"), tr("CANCEL"), m,
                onConfirm = { loading = null }, onDismiss = { loading = null }, cancelLabel = null)
        }
        picked?.let { selection ->
            key(selection) {
                CoverCropEditor(selection.image, m, small, saving, dismiss = { if (!saving) picked = null }) { crop ->
                    saving = true
                    scope.launch {
                        val written = withContext(Dispatchers.Default) {
                            runCatching {
                                val out = file(selection.rom)
                                out.parent?.let { FileSystem.SYSTEM.createDirectories(it) }
                                out.writeAtomically(renderCover(selection.image, crop))
                            }.isSuccess
                        }
                        saving = false
                        if (written) {
                            saved(selection.rom)
                            picked = null
                        } else {
                            error(tr("Couldn't save the cover"))
                        }
                    }
                }
            }
        }
    }

    private fun pick(rom: String, source: Source, scope: CoroutineScope) {
        val request = Request(rom)
        loading = request
        fun finish(image: Image?, cancelled: Boolean) {
            if (loading !== request) return
            loading = null
            if (image != null) picked = Picked(rom, image)
            else if (!cancelled) error(tr("Couldn't open the image"))
        }
        val from = host()
        val presented = when {
            from.presentedViewController != null -> false
            source == Source.PHOTOS -> pickPhoto(from, scope, ::finish)
            // The picked copy is read while the picker's callback runs (RomPicker.pickImage).
            else -> RomPicker.pickImage(from) { path ->
                if (path == null) finish(null, cancelled = true)
                else finish(readCoverImage(NSURL.fileURLWithPath(path)), cancelled = false)
            }
        }
        if (!presented) finish(null, cancelled = false)
    }

    private fun pickPhoto(from: UIViewController, scope: CoroutineScope, finish: (Image?, Boolean) -> Unit): Boolean {
        val config = PHPickerConfiguration().apply {
            filter = PHPickerFilter.imagesFilter
            selectionLimit = 1
        }
        val controller = PHPickerViewController(config)
        controller.modalInPresentation = true
        val delegate = object : NSObject(), PHPickerViewControllerDelegateProtocol {
            override fun picker(picker: PHPickerViewController, didFinishPicking: List<*>) {
                photoDelegate = null
                val provider = (didFinishPicking.firstOrNull() as? PHPickerResult)?.itemProvider
                picker.dismissViewControllerAnimated(true, completion = null)
                if (provider == null) {
                    finish(null, true)
                } else {
                    provider.loadFileRepresentationForTypeIdentifier(UTTypeImage.identifier) { url, _ ->
                        // The provider deletes the temporary file as soon as this callback returns.
                        val image = url?.let(::readCoverImage)
                        scope.launch { finish(image, false) }
                    }
                }
            }
        }
        photoDelegate = delegate
        controller.delegate = delegate
        return runCatching { from.presentViewController(controller, animated = true, completion = null) }
            .onFailure { photoDelegate = null }.isSuccess
    }
}

private const val MAX_EDIT_PIXELS = 2048
private const val MAX_COVER_PIXELS = 480
private const val COVER_BACKGROUND = 0xFF202124

/** ImageIO downsamples during decode and applies EXIF orientation, including to HEIF photos. */
private fun readCoverImage(url: NSURL): Image? = runCatching {
    val fileUrl = CFBridgingRetain(url) ?: return null
    val source = try { CGImageSourceCreateWithURL(fileUrl.reinterpret(), null) } finally { CFRelease(fileUrl) } ?: return null
    val cgImage = try { coverThumbnail(source) } finally { CFRelease(source) } ?: return null
    try {
        val png = UIImagePNGRepresentation(UIImage.imageWithCGImage(cgImage)) ?: return null
        val bytes = ByteArray(png.length.toInt())
        bytes.usePinned { memcpy(it.addressOf(0), png.bytes, png.length) }
        Image.makeFromEncoded(bytes)
    } finally {
        CGImageRelease(cgImage)
    }
}.getOrNull()

private fun coverThumbnail(source: CGImageSourceRef) = memScoped {
    val maxPixels = alloc<IntVar>().apply { value = MAX_EDIT_PIXELS }
    val size = CFNumberCreate(null, kCFNumberIntType, maxPixels.ptr) ?: return@memScoped null
    try {
        val options = CFDictionaryCreateMutable(null, 3, kCFTypeDictionaryKeyCallBacks.ptr, kCFTypeDictionaryValueCallBacks.ptr)
            ?: return@memScoped null
        try {
            CFDictionarySetValue(options, kCGImageSourceCreateThumbnailFromImageAlways, kCFBooleanTrue)
            CFDictionarySetValue(options, kCGImageSourceCreateThumbnailWithTransform, kCFBooleanTrue)
            CFDictionarySetValue(options, kCGImageSourceThumbnailMaxPixelSize, size)
            CGImageSourceCreateThumbnailAtIndex(source, 0u, options.reinterpret())
        } finally {
            CFRelease(options)
        }
    } finally {
        CFRelease(size)
    }
}

/** Render the same rectangle as the preview, including its background when fitted. */
private fun renderCover(image: Image, crop: IosCoverCrop): ByteArray {
    val side = crop.edge.roundToInt().coerceIn(1, MAX_COVER_PIXELS)
    val scale = side / crop.edge
    return Surface.makeRasterN32Premul(side, side).use { surface ->
        surface.canvas.clear(COVER_BACKGROUND.toInt())
        surface.canvas.drawImageRect(image, Rect.makeWH(image.width.toFloat(), image.height.toFloat()),
            Rect.makeXYWH(-crop.left * scale, -crop.top * scale, image.width * scale, image.height * scale),
            SamplingMode.LINEAR, null, true)
        surface.makeImageSnapshot().use { result ->
            result.encodeToData(EncodedImageFormat.PNG)?.use { it.bytes } ?: error("PNG encode failed")
        }
    }
}

@Composable
private fun CoverCropEditor(
    image: Image,
    m: GbaTextMetrics,
    small: GbaTextMetrics,
    saving: Boolean,
    dismiss: () -> Unit,
    save: (IosCoverCrop) -> Unit,
) {
    val bitmap = remember(image) { image.toComposeImageBitmap() }
    var crop by remember(image) { mutableStateOf(IosCoverCrop(image.width, image.height)) }
    OptionOverlay(dismiss, Modifier.widthIn(max = 460.dp).fillMaxWidth()) {
        BoxWithConstraints {
            Column(Modifier.height(minOf(maxHeight, maxWidth + 92.dp)),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OptionTitleWindow(tr("CROP COVER"), m, onBack = dismiss)
                Canvas(Modifier.fillMaxWidth().weight(1f).clipToBounds().pointerInput(saving) {
                    if (!saving) detectTransformGestures { centroid, pan, zoom, _ ->
                        val side = minOf(size.width, size.height) * 0.84f
                        if (side > 0) crop = crop.adjust(zoom, pan.x / side, pan.y / side,
                            (centroid.x - size.width / 2f) / side, (centroid.y - size.height / 2f) / side)
                    }
                }) {
                    val side = size.minDimension * 0.84f
                    val scale = side / crop.edge
                    val left = center.x - side / 2f
                    val top = center.y - side / 2f
                    val right = left + side
                    val bottom = top + side
                    drawRect(Color(COVER_BACKGROUND))
                    drawImage(bitmap, dstOffset = IntOffset((left - crop.left * scale).roundToInt(),
                        (top - crop.top * scale).roundToInt()), dstSize = IntSize(
                        (image.width * scale).roundToInt().coerceAtLeast(1),
                        (image.height * scale).roundToInt().coerceAtLeast(1)), filterQuality = FilterQuality.Medium)
                    val shade = Color.Black.copy(alpha = 0.64f)
                    drawRect(shade, size = Size(size.width, top))
                    drawRect(shade, Offset(0f, bottom), Size(size.width, size.height - bottom))
                    drawRect(shade, Offset(0f, top), Size(left, side))
                    drawRect(shade, Offset(right, top), Size(size.width - right, side))
                    drawRect(Color.White, Offset(left, top), Size(side, side), style = Stroke(2.dp.toPx()))
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OptionButton("−", small, onClick = { crop = crop.adjust(0.8f, 0f, 0f) },
                        enabled = !saving && crop.zoom > crop.minZoom, contentDescription = tr("ZOOM OUT"))
                    OptionButton("+", small, onClick = { crop = crop.adjust(1.25f, 0f, 0f) },
                        enabled = !saving && crop.zoom < crop.maxZoom, contentDescription = tr("ZOOM IN"))
                    Spacer(Modifier.weight(1f))
                    OptionButton(tr("CANCEL"), small, onClick = dismiss, enabled = !saving)
                    OptionButton(tr("SAVE"), small, onClick = { save(crop) }, enabled = !saving, emphasis = true)
                }
            }
        }
    }
}
