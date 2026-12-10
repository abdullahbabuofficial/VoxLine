package com.voxline.app.data.local

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.util.Base64
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.min

object AvatarImageProcessor {
  private const val TARGET_SIZE_PX = 192
  private const val MAX_DATA_URI_CHARS = 120_000

  fun createTempCameraUri(context: Context): Uri {
    val avatarDir = File(context.cacheDir, "avatars").apply { mkdirs() }
    val photoFile = File(avatarDir, "capture_${System.currentTimeMillis()}.jpg")
    return FileProvider.getUriForFile(
      context,
      "${context.packageName}.fileprovider",
      photoFile,
    )
  }

  suspend fun processUriToDataUri(context: Context, uri: Uri): String? = withContext(Dispatchers.IO) {
    try {
      val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
      context.contentResolver.openInputStream(uri)?.use { stream ->
        BitmapFactory.decodeStream(stream, null, bounds)
      }
      if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@withContext null

      var sampleSize = 1
      val minSide = min(bounds.outWidth, bounds.outHeight)
      while (minSide / (sampleSize * 2) >= TARGET_SIZE_PX) {
        sampleSize *= 2
      }

      val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
      val rawBitmap =
        context.contentResolver.openInputStream(uri)?.use { stream ->
          BitmapFactory.decodeStream(stream, null, decodeOpts)
        } ?: return@withContext null

      val orientation =
        try {
          context.contentResolver.openInputStream(uri)?.use { stream ->
            ExifInterface(stream).getAttributeInt(
              ExifInterface.TAG_ORIENTATION,
              ExifInterface.ORIENTATION_NORMAL,
            )
          } ?: ExifInterface.ORIENTATION_NORMAL
        } catch (_: Exception) {
          ExifInterface.ORIENTATION_NORMAL
        }

      val rotated = applyExifOrientation(rawBitmap, orientation)
      if (rotated !== rawBitmap) rawBitmap.recycle()

      val cropped = centerCropAndScale(rotated, TARGET_SIZE_PX)
      if (cropped !== rotated) rotated.recycle()

      val dataUri = compressBitmapToDataUri(cropped)
      cropped.recycle()
      dataUri
    } catch (_: Exception) {
      null
    }
  }

  private fun applyExifOrientation(bitmap: Bitmap, orientation: Int): Bitmap {
    val matrix = Matrix()
    when (orientation) {
      ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
      ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
      ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
      ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
      ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
      else -> return bitmap
    }
    return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
  }

  private fun centerCropAndScale(bitmap: Bitmap, size: Int): Bitmap {
    val side = min(bitmap.width, bitmap.height)
    val xOffset = (bitmap.width - side) / 2
    val yOffset = (bitmap.height - side) / 2
    val square = Bitmap.createBitmap(bitmap, xOffset, yOffset, side, side)
    val scaled = Bitmap.createScaledBitmap(square, size, size, true)
    if (scaled !== square) square.recycle()
    return scaled
  }

  private fun compressBitmapToDataUri(bitmap: Bitmap): String? {
    var quality = 82
    val stream = ByteArrayOutputStream()
    while (quality >= 40) {
      stream.reset()
      bitmap.compress(Bitmap.CompressFormat.JPEG, quality, stream)
      val base64 = Base64.encodeToString(stream.toByteArray(), Base64.NO_WRAP)
      val dataUri = "data:image/jpeg;base64,$base64"
      if (dataUri.length <= MAX_DATA_URI_CHARS) {
        return dataUri
      }
      quality -= 12
    }
    return null
  }
}
