@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)

package com.pokedaisy.app.ios

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.pokedaisy.app.companion.i18n.tk
import com.pokedaisy.app.companion.i18n.tr
import com.pokedaisy.app.companion.ui.GbaTextMetrics
import com.pokedaisy.app.companion.ui.MyLookHost
import com.pokedaisy.app.companion.ui.MyLookState
import com.pokedaisy.app.companion.ui.OptionSelector
import com.pokedaisy.app.companion.ui.theme.LookImportError
import com.pokedaisy.app.companion.ui.theme.LookLimits
import com.pokedaisy.app.companion.ui.theme.LookSlot
import com.pokedaisy.app.companion.ui.theme.PictureKind
import com.pokedaisy.app.companion.ui.theme.PictureMotion
import com.pokedaisy.app.companion.ui.theme.ThemeFiles
import com.pokedaisy.app.companion.ui.theme.ThemePackZip
import com.pokedaisy.app.game.RomPicker
import kotlinx.cinterop.IntVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.useContents
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okio.Buffer
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath
import okio.SYSTEM
import okio.buffer
import okio.use
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.jetbrains.skia.Rect
import org.jetbrains.skia.SamplingMode
import org.jetbrains.skia.Surface
import org.jetbrains.skia.impl.use
import platform.CoreFoundation.CFDataCreate
import platform.CoreFoundation.CFDictionaryCreateMutable
import platform.CoreFoundation.CFDictionaryGetValue
import platform.CoreFoundation.CFDictionarySetValue
import platform.CoreFoundation.CFNumberCreate
import platform.CoreFoundation.CFNumberGetValue
import platform.CoreFoundation.CFNumberRef
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.kCFBooleanTrue
import platform.CoreFoundation.kCFNumberIntType
import platform.CoreFoundation.kCFTypeDictionaryKeyCallBacks
import platform.CoreFoundation.kCFTypeDictionaryValueCallBacks
import platform.CoreGraphics.CGImageAlphaInfo
import platform.CoreGraphics.CGImageGetAlphaInfo
import platform.CoreGraphics.CGImageRelease
import platform.Foundation.NSData
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSThread
import platform.ImageIO.CGImageSourceCopyPropertiesAtIndex
import platform.ImageIO.CGImageSourceCreateThumbnailAtIndex
import platform.ImageIO.CGImageSourceCreateWithData
import platform.ImageIO.CGImageSourceRef
import platform.ImageIO.kCGImagePropertyPixelHeight
import platform.ImageIO.kCGImagePropertyPixelWidth
import platform.ImageIO.kCGImageSourceCreateThumbnailFromImageAlways
import platform.ImageIO.kCGImageSourceCreateThumbnailWithTransform
import platform.ImageIO.kCGImageSourceThumbnailMaxPixelSize
import platform.PhotosUI.PHPickerConfiguration
import platform.PhotosUI.PHPickerFilter
import platform.PhotosUI.PHPickerResult
import platform.PhotosUI.PHPickerViewController
import platform.PhotosUI.PHPickerViewControllerDelegateProtocol
import platform.UIKit.UIImage
import platform.UIKit.UIImageJPEGRepresentation
import platform.UIKit.UIImagePNGRepresentation
import platform.UIKit.UIScreen
import platform.UIKit.UIViewController
import platform.UIKit.modalInPresentation
import platform.UniformTypeIdentifiers.UTTypeImage
import platform.darwin.NSObject
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue
import platform.posix.memcpy
import kotlin.math.roundToInt

/** What a picked picture became on iOS: a still one (scaled, JPEG / PNG bytes) or a moving one (the file as it was). */
class PickedLookPicture(val bytes: ByteArray, val animated: Boolean)

/**
 * MY LOOK's pictures on iOS: a picked file checked ([LookLimits]) and scaled to the screen's longer side (1280..2560 px)
 * via ImageIO (which downsamples during decode and applies EXIF orientation, including HEIF photos from Photos).
 */
object IosLookPictures {
    fun screenLongestPixels(): Int = runCatching {
        UIScreen.mainScreen.nativeBounds.useContents {
            maxOf(size.width, size.height).roundToInt()
        }
    }.getOrDefault(1920).coerceIn(1280, 2560)

    /** Reads [path] up to [max] bytes, refusing past [max] without reading the rest. */
    fun readFileCapped(path: Path, max: Int, what: String): ByteArray {
        val out = Buffer()
        try {
            FileSystem.SYSTEM.source(path).buffer().use { src ->
                while (true) {
                    val n = src.read(out, 64L * 1024L)
                    if (n < 0L) break
                    if (out.size > max.toLong()) LookLimits.checkSize(out.size, max, what)
                }
            }
        } catch (e: LookImportError) {
            throw e
        } catch (_: Throwable) {
            throw LookImportError("That file couldn't be read.")
        }
        LookLimits.checkSize(out.size, max, what)
        return out.readByteArray()
    }

    /** Reads and validates a picture from [path] on disk. */
    fun pickFromFile(path: Path, allowAnimated: Boolean = true, maxLongestSide: Int = screenLongestPixels()): PickedLookPicture =
        fromBytes(readFileCapped(path, LookLimits.PICTURE_BYTES, "picture"), allowAnimated, maxLongestSide)

    /**
     * Validates [raw] against [LookLimits] and scales still pictures to [maxLongestSide] (coerced to 1280..2560).
     * Moving GIF / WebP files are kept as-is when [allowAnimated] is true.
     * When [allowHeif] is true (e.g. picking from iOS Photos), HEIF/HEIC images are accepted and transcoded to JPEG/PNG.
     */
    fun fromBytes(
        raw: ByteArray,
        allowAnimated: Boolean = true,
        maxLongestSide: Int = screenLongestPixels(),
        allowHeif: Boolean = false,
    ): PickedLookPicture {
        LookLimits.checkSize(raw.size.toLong(), LookLimits.PICTURE_BYTES, "picture")
        val kind = PictureKind.of(raw)
        if (kind == null && !allowHeif) {
            throw LookImportError("Not a picture: PNG, JPEG, WebP or GIF")
        }
        val animated = kind != null && allowAnimated && PictureMotion.isAnimated(raw)
        val (w, h) = imageDimensions(raw) ?: throw LookImportError("Not a picture: PNG, JPEG, WebP or GIF")
        LookLimits.checkPictureSize(w, h, animated)
        if (animated) {
            LookLimits.checkSize(raw.size.toLong(), LookLimits.ANIMATION_BYTES, "moving picture")
            return PickedLookPicture(raw, animated = true)
        }
        val longest = maxLongestSide.coerceIn(1280, 2560)
        val scaled = scaleWithImageIo(raw, longest)
            ?: scaleWithSkia(raw, longest)
            ?: throw LookImportError("Not a picture: PNG, JPEG, WebP or GIF")
        return PickedLookPicture(scaled, animated = false)
    }

    private fun imageDimensions(raw: ByteArray): Pair<Int, Int>? {
        PictureMotion.size(raw)?.let { return it }
        imageIoDimensions(raw)?.let { return it }
        return runCatching {
            Image.makeFromEncoded(raw).use { it.width to it.height }
        }.getOrNull()
    }

    private fun imageIoDimensions(raw: ByteArray): Pair<Int, Int>? = withImageSource(raw) { source ->
        val props = CGImageSourceCopyPropertiesAtIndex(source, 0u, null) ?: return@withImageSource null
        try {
            val w = cfInt(CFDictionaryGetValue(props, kCGImagePropertyPixelWidth)) ?: return@withImageSource null
            val h = cfInt(CFDictionaryGetValue(props, kCGImagePropertyPixelHeight)) ?: return@withImageSource null
            w to h
        } finally {
            CFRelease(props)
        }
    }

    private fun cfInt(ref: kotlinx.cinterop.COpaquePointer?): Int? {
        if (ref == null) return null
        return memScoped {
            val v = alloc<IntVar>()
            val num: CFNumberRef = ref.reinterpret()
            if (CFNumberGetValue(num, kCFNumberIntType, v.ptr)) v.value else null
        }
    }

    private fun scaleWithImageIo(raw: ByteArray, longest: Int): ByteArray? = withImageSource(raw) { source ->
        val cgImage = memScoped {
            val maxPx = alloc<IntVar>().apply { value = longest }
            val sizeNum = CFNumberCreate(null, kCFNumberIntType, maxPx.ptr) ?: return@memScoped null
            try {
                val options = CFDictionaryCreateMutable(
                    null, 3, kCFTypeDictionaryKeyCallBacks.ptr, kCFTypeDictionaryValueCallBacks.ptr,
                ) ?: return@memScoped null
                try {
                    CFDictionarySetValue(options, kCGImageSourceCreateThumbnailFromImageAlways, kCFBooleanTrue)
                    CFDictionarySetValue(options, kCGImageSourceCreateThumbnailWithTransform, kCFBooleanTrue)
                    CFDictionarySetValue(options, kCGImageSourceThumbnailMaxPixelSize, sizeNum)
                    CGImageSourceCreateThumbnailAtIndex(source, 0u, options.reinterpret())
                } finally {
                    CFRelease(options)
                }
            } finally {
                CFRelease(sizeNum)
            }
        } ?: return@withImageSource null
        try {
            val alpha = CGImageGetAlphaInfo(cgImage)
            val hasAlpha = alpha == CGImageAlphaInfo.kCGImageAlphaFirst ||
                alpha == CGImageAlphaInfo.kCGImageAlphaLast ||
                alpha == CGImageAlphaInfo.kCGImageAlphaPremultipliedFirst ||
                alpha == CGImageAlphaInfo.kCGImageAlphaPremultipliedLast
            val uiImage = UIImage.imageWithCGImage(cgImage)
            val data: NSData = (if (hasAlpha) UIImagePNGRepresentation(uiImage) else UIImageJPEGRepresentation(uiImage, 0.90))
                ?: return@withImageSource null
            nsDataToByteArray(data)
        } finally {
            CGImageRelease(cgImage)
        }
    }

    private fun scaleWithSkia(raw: ByteArray, longest: Int): ByteArray? = runCatching {
        Image.makeFromEncoded(raw).use { img ->
            val k = minOf(1f, longest.toFloat() / maxOf(img.width, img.height))
            val targetW = (img.width * k).roundToInt().coerceAtLeast(1)
            val targetH = (img.height * k).roundToInt().coerceAtLeast(1)
            val format = if (img.isOpaque) EncodedImageFormat.JPEG else EncodedImageFormat.PNG
            if (k < 1f) {
                Surface.makeRasterN32Premul(targetW, targetH).use { surface ->
                    surface.canvas.drawImageRect(
                        img,
                        Rect.makeWH(img.width.toFloat(), img.height.toFloat()),
                        Rect.makeWH(targetW.toFloat(), targetH.toFloat()),
                        SamplingMode.LINEAR, null, true,
                    )
                    surface.makeImageSnapshot().use { snap ->
                        snap.encodeToData(format, 90)?.use { it.bytes }
                    }
                }
            } else {
                img.encodeToData(format, 90)?.use { it.bytes }
            }
        }
    }.getOrNull()

    private fun <T> withImageSource(raw: ByteArray, block: (CGImageSourceRef) -> T?): T? {
        if (raw.isEmpty()) return null
        val cfData = raw.usePinned { pinned ->
            CFDataCreate(null, pinned.addressOf(0).reinterpret(), raw.size.toLong())
        } ?: return null
        val source = try {
            CGImageSourceCreateWithData(cfData, null)
        } finally {
            CFRelease(cfData)
        } ?: return null
        return try {
            block(source)
        } finally {
            CFRelease(source)
        }
    }

    private fun nsDataToByteArray(data: NSData): ByteArray {
        val len = data.length.toInt()
        if (len == 0) return ByteArray(0)
        return ByteArray(len).also { out ->
            out.usePinned { memcpy(it.addressOf(0), data.bytes, data.length) }
        }
    }
}

/**
 * iOS [MyLookHost] implementation: Photos or Files picker for pictures, Files picker for themes & fonts,
 * and document exporter for theme packs (.zip).
 */
internal class IosLookPicker(
    private val host: () -> UIViewController,
    private val state: MyLookState,
) : MyLookHost {
    private enum class PictureSource(val label: String) { PHOTOS("PHOTOS"), FILES("FILES") }
    private class PictureRequest(val slot: LookSlot, val themeId: Int?, val onResult: ((Result<PickedLookPicture>) -> Unit)?)

    private var choosingPicture by mutableStateOf<PictureRequest?>(null)
    private var photoDelegate: PHPickerViewControllerDelegateProtocol? = null
    private val scope = CoroutineScope(Dispatchers.IO)

    private inline fun onMain(crossinline block: () -> Unit) {
        if (NSThread.isMainThread) block() else dispatch_async(dispatch_get_main_queue()) { block() }
    }

    override fun pickPicture(slot: LookSlot, themeId: Int?) {
        choosingPicture = PictureRequest(slot, themeId, null)
    }

    /** Opens the Photos / Files chooser for CUSTOMIZE's ADD A PICTURE, calling [onResult] on the main thread. */
    fun pickPictureForWizard(slot: LookSlot, onResult: (Result<PickedLookPicture>) -> Unit) {
        choosingPicture = PictureRequest(slot, null, onResult)
    }

    @Composable
    fun Dialogs(m: GbaTextMetrics) {
        choosingPicture?.let { req ->
            OptionSelector(
                tr("CHOOSE A PICTURE"), PictureSource.entries, PictureSource.PHOTOS, { tr(it.label) }, m,
                onPick = { source ->
                    choosingPicture = null
                    launchPicturePick(req, source)
                },
                onDismiss = { choosingPicture = null },
            )
        }
    }

    private fun deliverPicture(req: PictureRequest, result: Result<PickedLookPicture>) {
        onMain {
            val custom = req.onResult
            if (custom != null) {
                custom(result)
            } else {
                result.onSuccess { p -> state.onPicturePicked(req.slot, req.themeId, p.bytes, p.animated) }
                    .onFailure { state.onError(tk("NOT A PICTURE"), it) }
            }
        }
    }

    private fun launchPicturePick(req: PictureRequest, source: PictureSource) {
        val from = host()
        if (from.presentedViewController != null) return
        when (source) {
            PictureSource.PHOTOS -> {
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
                        if (provider == null) return
                        provider.loadFileRepresentationForTypeIdentifier(UTTypeImage.identifier) { url, _ ->
                            // The provider deletes the temporary file as soon as this callback returns, so read synchronously here.
                            val rawResult = runCatching {
                                val path = url?.path?.toPath() ?: throw LookImportError("That file couldn't be read.")
                                IosLookPictures.readFileCapped(path, LookLimits.PICTURE_BYTES, "picture")
                            }
                            scope.launch {
                                val picked = rawResult.mapCatching { raw ->
                                    IosLookPictures.fromBytes(raw, allowAnimated = true, allowHeif = true)
                                }
                                deliverPicture(req, picked)
                            }
                        }
                    }
                }
                photoDelegate = delegate
                controller.delegate = delegate
                runCatching { from.presentViewController(controller, animated = true, completion = null) }
                    .onFailure { photoDelegate = null }
            }
            PictureSource.FILES -> {
                RomPicker.pickImage(from) { pickedPath ->
                    if (pickedPath == null) return@pickImage
                    val rawResult = runCatching {
                        IosLookPictures.readFileCapped(pickedPath.toPath(), LookLimits.PICTURE_BYTES, "picture")
                    }
                    scope.launch {
                        val picked = rawResult.mapCatching { raw ->
                            IosLookPictures.fromBytes(raw, allowAnimated = true, allowHeif = true)
                        }
                        deliverPicture(req, picked)
                    }
                }
            }
        }
    }

    override fun pickTheme() {
        val from = host()
        if (from.presentedViewController != null) return
        RomPicker.pickData(from) { pickedPath ->
            if (pickedPath == null) return@pickData
            val rawResult = runCatching {
                IosLookPictures.readFileCapped(pickedPath.toPath(), LookLimits.PACK_BYTES, "theme")
            }
            scope.launch {
                val prepared = rawResult.mapCatching { raw ->
                    val unpacked = ThemePackZip.readBytes(raw)
                    ThemePackZip.prepare(unpacked) { IosLookPictures.fromBytes(it).bytes }
                }
                onMain {
                    prepared.onSuccess { state.onThemeImported(it) }
                        .onFailure { state.onError(tk("NOT A THEME"), it) }
                }
            }
        }
    }

    override fun pickFont(themeId: Int?) {
        val from = host()
        if (from.presentedViewController != null) return
        RomPicker.pickData(from) { pickedPath ->
            if (pickedPath == null) return@pickData
            val path = pickedPath.toPath()
            val name = path.name
            val rawResult = runCatching {
                IosLookPictures.readFileCapped(path, LookLimits.FONT_BYTES, "font")
            }
            onMain {
                rawResult.onSuccess { bytes -> state.onFontImported(name, bytes, themeId) }
                    .onFailure { state.onError(tk("NOT A FONT"), it) }
            }
        }
    }

    override fun exportTheme(themeId: Int, suggestedName: String) {
        val from = host()
        if (from.presentedViewController != null) return
        scope.launch {
            val written = runCatching {
                val files = ThemeFiles.export(themeId)
                val zipBytes = ThemePackZip.zip(files)
                val out = NSTemporaryDirectory().toPath() / suggestedName
                FileSystem.SYSTEM.write(out) { write(zipBytes) }
                out
            }
            onMain {
                written.onFailure { state.onError(tk("NOT SAVED"), it) }
                    .onSuccess { tmpPath ->
                        val presented = RomPicker.exportFile(from, tmpPath.toString()) { ok ->
                            runCatching { FileSystem.SYSTEM.delete(tmpPath, mustExist = false) }
                            if (ok) state.onThemeExported()
                        }
                        if (!presented) {
                            runCatching { FileSystem.SYSTEM.delete(tmpPath, mustExist = false) }
                            state.onError(tk("NOT SAVED"), LookImportError("That file couldn't be written"))
                        }
                    }
            }
        }
    }
}
