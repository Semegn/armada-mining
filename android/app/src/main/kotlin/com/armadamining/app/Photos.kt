package com.armadamining.app

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.annotation.RequiresApi
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

class ChosenPhoto(val uri: Uri, val name: String)

class UnreadablePhoto : Exception("Could not read the photo.")

/** A photo ready to send: at most 1600 px on its long side (about 200–400 KB), and its preview of 240 px. */
class ShrunkPhoto(val photo: ByteArray, val preview: ByteArray)

suspend fun shrinkPhoto(context: Context, uri: Uri): ShrunkPhoto = withContext(Dispatchers.IO) {
    try {
        val resolver = context.contentResolver
        val upright = if (Build.VERSION.SDK_INT >= 28) decode(resolver, uri) else decodeOld(resolver, uri)
        ShrunkPhoto(upright.jpeg(1600, 75), upright.jpeg(240, 70))
    } catch (_: Exception) {
        throw UnreadablePhoto()
    } catch (_: OutOfMemoryError) {
        throw UnreadablePhoto()
    }
}

/** A photo turned upright. `width` and `height` are its own size; the bitmap may already be smaller. */
private class Upright(val bitmap: Bitmap, val width: Int, val height: Int) {
    fun jpeg(maxPx: Int, quality: Int): ByteArray {
        val scale = min(1.0, maxPx.toDouble() / max(width, height))
        val w = (width * scale).roundToInt().coerceAtLeast(1)
        val h = (height * scale).roundToInt().coerceAtLeast(1)
        // Halving step by step keeps a much smaller copy smooth.
        var b = bitmap
        while (b.width >= 2 * w && b.height >= 2 * h) b = Bitmap.createScaledBitmap(b, b.width / 2, b.height / 2, true)
        if (b.width != w || b.height != h) b = Bitmap.createScaledBitmap(b, w, h, true)
        return ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.JPEG, quality, it) }.toByteArray()
    }
}

@RequiresApi(28)
private fun decode(resolver: ContentResolver, uri: Uri): Upright {
    var width = 0
    var height = 0
    val bitmap = ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, uri)) { decoder, info, _ ->
        width = info.size.width
        height = info.size.height
        val scale = min(1.0, 1600.0 / max(width, height))
        decoder.setTargetSize((width * scale).roundToInt().coerceAtLeast(1), (height * scale).roundToInt().coerceAtLeast(1))
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
    }
    return Upright(bitmap, width, height)
}

/** Android 8 doesn't turn photos upright by itself. */
private fun decodeOld(resolver: ContentResolver, uri: Uri): Upright {
    fun open() = resolver.openInputStream(uri) ?: throw IOException()
    val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    open().use { BitmapFactory.decodeStream(it, null, size) }
    val options = BitmapFactory.Options().apply {
        inSampleSize = 1
        while (max(size.outWidth, size.outHeight) / (inSampleSize * 2) >= 1600) inSampleSize *= 2
    }
    val bitmap = open().use { BitmapFactory.decodeStream(it, null, options) } ?: throw IOException()
    val turn = Matrix()
    var sideways = false
    when (open().use { ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1) }) {
        ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> turn.postScale(-1f, 1f)
        ExifInterface.ORIENTATION_ROTATE_180 -> turn.postRotate(180f)
        ExifInterface.ORIENTATION_FLIP_VERTICAL -> turn.postScale(1f, -1f)
        ExifInterface.ORIENTATION_TRANSPOSE -> { turn.postRotate(90f); turn.postScale(-1f, 1f); sideways = true }
        ExifInterface.ORIENTATION_ROTATE_90 -> { turn.postRotate(90f); sideways = true }
        ExifInterface.ORIENTATION_TRANSVERSE -> { turn.postRotate(270f); turn.postScale(-1f, 1f); sideways = true }
        ExifInterface.ORIENTATION_ROTATE_270 -> { turn.postRotate(270f); sideways = true }
    }
    val upright = if (turn.isIdentity) bitmap else Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, turn, true)
    return if (sideways) Upright(upright, size.outHeight, size.outWidth) else Upright(upright, size.outWidth, size.outHeight)
}

// ---- Choosing or taking photos -------------------------------------------------------------------------------

/** Where the camera puts a new photo. */
fun newCameraPhoto(context: Context): Uri {
    val folder = File(context.cacheDir, "photos").apply { mkdirs() }
    return FileProvider.getUriForFile(context, "${context.packageName}.photos", File(folder, "${System.currentTimeMillis()}.jpg"))
}

/** Android's own chooser, with the camera as one of the choices, as a browser offers for a photo field. */
fun choosePhotosIntent(title: String, camera: Uri): Intent {
    val gallery = Intent(Intent.ACTION_GET_CONTENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
    val take = Intent(MediaStore.ACTION_IMAGE_CAPTURE).putExtra(MediaStore.EXTRA_OUTPUT, camera)
        .addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION)
    take.clipData = android.content.ClipData.newRawUri("", camera)
    return Intent.createChooser(gallery, title).putExtra(Intent.EXTRA_INITIAL_INTENTS, arrayOf(take))
}

/** The photos that were chosen; when none came back, the one the camera took. */
fun chosenPhotos(context: Context, result: Intent?, camera: Uri?): List<ChosenPhoto> {
    val several = result?.clipData?.let { c -> List(c.itemCount) { c.getItemAt(it).uri } }.orEmpty().filterNotNull()
    val chosen = several.ifEmpty { listOfNotNull(result?.data) }
    if (chosen.isNotEmpty()) return chosen.map { ChosenPhoto(it, nameOf(context, it)) }
    val taken = camera?.takeIf { sizeOf(context, it) > 0 } ?: return emptyList()
    return listOf(ChosenPhoto(taken, nameOf(context, taken)))
}

/** Removes the camera's own copies once they are sent or no longer wanted. */
fun forgetPhotos(context: Context, photos: List<ChosenPhoto>) =
    photos.filter { it.uri.authority == "${context.packageName}.photos" }.forEach { context.contentResolver.delete(it.uri, null, null) }

private fun nameOf(context: Context, uri: Uri): String = try {
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
} catch (_: Exception) { null } ?: uri.lastPathSegment ?: ""

private fun sizeOf(context: Context, uri: Uri): Long = try {
    context.contentResolver.openFileDescriptor(uri, "r")?.use { it.statSize } ?: 0
} catch (_: Exception) { 0 }
