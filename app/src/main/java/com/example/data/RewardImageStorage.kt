package com.example.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Log
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object RewardImageStorage {
  private const val TAG = "RewardImageStorage"
  private const val DIR_NAME = "reward_images"
  private const val MAX_DIM_PX = 512

  suspend fun savePickedImageToInternalStorage(
    context: Context,
    sourceUri: Uri,
    keyHint: String,
  ): String? =
    withContext(Dispatchers.IO) {
      val appCtx = context.applicationContext
      val dir = File(appCtx.filesDir, DIR_NAME).apply { mkdirs() }
      val safeHint = keyHint.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(24).ifEmpty { "reward" }
      val targetFile = File(dir, "${safeHint}_${System.currentTimeMillis()}.jpg")

      try {
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        appCtx.contentResolver.openInputStream(sourceUri)?.use { stream ->
          BitmapFactory.decodeStream(stream, null, boundsOpts)
        }

        if (boundsOpts.outWidth > 0 && boundsOpts.outHeight > 0) {
          var sampleSize = 1
          val maxSide = maxOf(boundsOpts.outWidth, boundsOpts.outHeight)
          while (maxSide / sampleSize > MAX_DIM_PX * 2) {
            sampleSize *= 2
          }
          val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
          val decoded =
            appCtx.contentResolver.openInputStream(sourceUri)?.use { stream ->
              BitmapFactory.decodeStream(stream, null, decodeOpts)
            }
          if (decoded != null) {
            val scaled = scaleDownIfNeeded(decoded, MAX_DIM_PX)
            try {
              FileOutputStream(targetFile).use { out ->
                scaled.compress(Bitmap.CompressFormat.JPEG, 88, out)
              }
            } finally {
              if (scaled !== decoded) decoded.recycle()
              scaled.recycle()
            }
            if (targetFile.exists() && targetFile.length() > 0L) {
              return@withContext targetFile.absolutePath
            }
          }
        }

        // Fallback byte copy (e.g., if decoder cannot inspect bounds on OEM stream)
        val rawFallback = File(dir, "${safeHint}_${System.currentTimeMillis()}.img")
        appCtx.contentResolver.openInputStream(sourceUri)?.use { input ->
          FileOutputStream(rawFallback).use { output ->
            val buf = ByteArray(8192)
            var total = 0L
            while (true) {
              val read = input.read(buf)
              if (read <= 0) break
              total += read
              if (total > 10L * 1024L * 1024L) {
                rawFallback.delete()
                return@withContext null
              }
              output.write(buf, 0, read)
            }
          }
        } ?: return@withContext null

        if (rawFallback.exists() && rawFallback.length() > 0L) {
          rawFallback.absolutePath
        } else {
          rawFallback.delete()
          null
        }
      } catch (e: Exception) {
        Log.e(TAG, "Failed saving custom reward image", e)
        targetFile.delete()
        null
      }
    }

  fun deleteImageFile(path: String?) {
    if (path.isNullOrBlank()) return
    runCatching {
      val file = File(path)
      if (file.exists()) {
        file.delete()
      }
    }
  }

  private fun scaleDownIfNeeded(bitmap: Bitmap, maxDim: Int): Bitmap {
    val w = bitmap.width
    val h = bitmap.height
    if (w <= maxDim && h <= maxDim) return bitmap
    val ratio = maxDim.toFloat() / maxOf(w, h).toFloat()
    val newW = (w * ratio).toInt().coerceAtLeast(1)
    val newH = (h * ratio).toInt().coerceAtLeast(1)
    return Bitmap.createScaledBitmap(bitmap, newW, newH, true)
  }
}
