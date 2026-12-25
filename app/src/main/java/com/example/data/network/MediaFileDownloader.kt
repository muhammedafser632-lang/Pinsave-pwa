package com.example.data.network

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.example.data.model.ResolvedMedia
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

data class SavedMediaResult(
    val contentUri: String,
    val fileName: String,
    val fileSizeBytes: Long,
    val mimeType: String,
)

sealed class FileDownloadResult {
  data class Success(val saved: SavedMediaResult) : FileDownloadResult()
  data class Failure(val title: String, val message: String) : FileDownloadResult()
}

interface MediaFileDownloader {
  suspend fun download(
      media: ResolvedMedia,
      onProgress: (downloadedBytes: Long, totalBytes: Long?) -> Unit,
  ): FileDownloadResult
}

/**
 * Downloads verified public media bytes straight into the Android Downloads/PinSave folder
 * using MediaStore (API 29+) or legacy Downloads folder + MediaScanner (API 24-28).
 * Never reports success unless a non-empty file with an allowed media MIME type was saved.
 */
class MediaStoreDownloader(
    private val context: Context,
    private val httpClient: OkHttpClient,
    private val urlValidator: UrlValidator = UrlValidator,
) : MediaFileDownloader {

  companion object {
    const val SUBFOLDER_NAME = "PinSave"
    private const val MAX_FILE_SIZE_BYTES = 150L * 1024L * 1024L // 150 MB safety limit
    private const val BUFFER_SIZE = 16 * 1024
  }

  override suspend fun download(
      media: ResolvedMedia,
      onProgress: (downloadedBytes: Long, totalBytes: Long?) -> Unit,
  ): FileDownloadResult =
      withContext(Dispatchers.IO) {
        if (!urlValidator.isSafeRedirectTarget(media.mediaUrl)) {
          return@withContext FileDownloadResult.Failure(
              title = "Blocked Unsafe Link",
              message = "The media URL failed security validation and was not downloaded.",
          )
        }

        val request =
            Request.Builder()
                .url(media.mediaUrl)
                .get()
                .header("User-Agent", SafeHttpClientFactory.USER_AGENT)
                .build()

        try {
          httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
              return@withContext FileDownloadResult.Failure(
                  title = "Download Rejected (HTTP ${response.code})",
                  message =
                      if (response.code in listOf(401, 403)) {
                        "Access to this media file requires authorization."
                      } else {
                        "The server could not deliver this file right now."
                      },
              )
            }

            val body =
                response.body
                    ?: return@withContext FileDownloadResult.Failure(
                        title = "Empty Response",
                        message = "No media content was received from the server.",
                    )

            val responseMime =
                urlValidator.normalizeMimeType(response.header("Content-Type"))
                    ?: urlValidator.normalizeMimeType(media.mimeType)

            if (responseMime == null || !urlValidator.isAllowedMimeType(responseMime)) {
              return@withContext FileDownloadResult.Failure(
                  title = "Unsupported File Type",
                  message = "The server returned '${response.header("Content-Type") ?: "unknown"}' instead of a valid image or video.",
              )
            }

            val contentLength =
                response.header("Content-Length")?.toLongOrNull()?.takeIf { it > 0 }
                    ?: media.contentLengthBytes
            if (contentLength != null && contentLength > MAX_FILE_SIZE_BYTES) {
              return@withContext FileDownloadResult.Failure(
                  title = "File Too Large",
                  message = "This media exceeds the 150 MB safety limit.",
              )
            }

            val verifiedExt = urlValidator.extensionForMimeType(responseMime) ?: "jpg"
            val safeFileName =
                urlValidator.sanitizeFileName(
                    rawTitle = media.fileName.substringBeforeLast('.'),
                    extension = verifiedExt,
                )

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
              saveViaMediaStore(
                  input = body.byteStream(),
                  fileName = safeFileName,
                  mimeType = responseMime,
                  totalBytes = contentLength,
                  onProgress = onProgress,
              )
            } else {
              saveViaLegacyDownloads(
                  input = body.byteStream(),
                  fileName = safeFileName,
                  mimeType = responseMime,
                  totalBytes = contentLength,
                  onProgress = onProgress,
              )
            }
          }
        } catch (e: IOException) {
          FileDownloadResult.Failure(
              title = "Download Interrupted",
              message = e.message?.takeIf { it.isNotBlank() }
                  ?: "The connection was interrupted before the file finished saving.",
          )
        } catch (e: SecurityException) {
          FileDownloadResult.Failure(
              title = "Storage Permission Needed",
              message = e.message?.takeIf { it.isNotBlank() }
                  ?: "Android denied access to the Downloads folder.",
          )
        }
      }

  private fun saveViaMediaStore(
      input: java.io.InputStream,
      fileName: String,
      mimeType: String,
      totalBytes: Long?,
      onProgress: (Long, Long?) -> Unit,
  ): FileDownloadResult {
    val resolver = context.contentResolver
    val values =
        ContentValues().apply {
          put(MediaStore.Downloads.DISPLAY_NAME, fileName)
          put(MediaStore.Downloads.MIME_TYPE, mimeType)
          put(
              MediaStore.Downloads.RELATIVE_PATH,
              "${Environment.DIRECTORY_DOWNLOADS}/$SUBFOLDER_NAME",
          )
          put(MediaStore.Downloads.IS_PENDING, 1)
        }

    val uri: Uri =
        resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: return FileDownloadResult.Failure(
                title = "Storage Error",
                message = "Could not create a file entry in Downloads/$SUBFOLDER_NAME.",
            )

    var bytesWritten = 0L
    try {
      resolver.openOutputStream(uri)?.use { output ->
        bytesWritten = streamWithProgress(input, output, totalBytes, onProgress)
      } ?: throw IOException("Unable to open output stream for Downloads entry.")

      if (bytesWritten <= 0L) {
        resolver.delete(uri, null, null)
        return FileDownloadResult.Failure(
            title = "Empty File",
            message = "No media bytes were downloaded, so nothing was saved.",
        )
      }

      val finishValues =
          ContentValues().apply {
            put(MediaStore.Downloads.IS_PENDING, 0)
            put(MediaStore.Downloads.SIZE, bytesWritten)
          }
      resolver.update(uri, finishValues, null, null)

      return FileDownloadResult.Success(
          SavedMediaResult(
              contentUri = uri.toString(),
              fileName = fileName,
              fileSizeBytes = bytesWritten,
              mimeType = mimeType,
          )
      )
    } catch (e: Exception) {
      runCatching { resolver.delete(uri, null, null) }
      return FileDownloadResult.Failure(
          title = "Save Failed",
          message = e.message?.takeIf { it.isNotBlank() }
              ?: "Failed while saving the file to Downloads/$SUBFOLDER_NAME.",
      )
    }
  }

  @Suppress("DEPRECATION")
  private fun saveViaLegacyDownloads(
      input: java.io.InputStream,
      fileName: String,
      mimeType: String,
      totalBytes: Long?,
      onProgress: (Long, Long?) -> Unit,
  ): FileDownloadResult {
    val downloadsDir =
        File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            SUBFOLDER_NAME,
        )
    if (!downloadsDir.exists() && !downloadsDir.mkdirs()) {
      return FileDownloadResult.Failure(
          title = "Folder Error",
          message = "Unable to create Downloads/$SUBFOLDER_NAME.",
      )
    }

    // Avoid overwriting existing file by appending suffix when needed
    val targetFile = resolveUniqueFile(downloadsDir, fileName)
    var bytesWritten = 0L
    return try {
      FileOutputStream(targetFile).use { output ->
        bytesWritten = streamWithProgress(input, output, totalBytes, onProgress)
      }
      if (bytesWritten <= 0L) {
        targetFile.delete()
        return FileDownloadResult.Failure(
            title = "Empty File",
            message = "No media bytes were downloaded, so nothing was saved.",
        )
      }

      MediaScannerConnection.scanFile(
          context,
          arrayOf(targetFile.absolutePath),
          arrayOf(mimeType),
          null,
      )

      val contentUri =
          androidx.core.content.FileProvider.getUriForFile(
              context,
              "${context.packageName}.fileprovider",
              targetFile,
          )

      FileDownloadResult.Success(
          SavedMediaResult(
              contentUri = contentUri.toString(),
              fileName = targetFile.name,
              fileSizeBytes = bytesWritten,
              mimeType = mimeType,
          )
      )
    } catch (e: Exception) {
      runCatching { targetFile.delete() }
      FileDownloadResult.Failure(
          title = "Save Failed",
          message = e.message?.takeIf { it.isNotBlank() }
              ?: "Failed while saving the file to Downloads/$SUBFOLDER_NAME.",
      )
    }
  }

  private fun resolveUniqueFile(dir: File, desiredName: String): File {
    val candidate = File(dir, desiredName)
    if (!candidate.exists()) return candidate
    val base = desiredName.substringBeforeLast('.')
    val ext = desiredName.substringAfterLast('.', "jpg")
    var counter = 1
    while (counter < 1000) {
      val next = File(dir, "${base}_$counter.$ext")
      if (!next.exists()) return next
      counter++
    }
    return File(dir, "${base}_${System.currentTimeMillis()}.$ext")
  }

  private fun streamWithProgress(
      input: java.io.InputStream,
      output: java.io.OutputStream,
      totalBytes: Long?,
      onProgress: (Long, Long?) -> Unit,
  ): Long {
    val buffer = ByteArray(BUFFER_SIZE)
    var totalWritten = 0L
    var lastReport = 0L
    while (true) {
      val read = input.read(buffer)
      if (read == -1) break
      output.write(buffer, 0, read)
      totalWritten += read
      if (totalWritten > MAX_FILE_SIZE_BYTES) {
        throw IOException("Media exceeded maximum allowed download size (150 MB).")
      }
      if (totalWritten - lastReport >= 32 * 1024L || (totalBytes != null && totalWritten >= totalBytes)) {
        lastReport = totalWritten
        onProgress(totalWritten, totalBytes)
      }
    }
    output.flush()
    onProgress(totalWritten, totalBytes)
    return totalWritten
  }
}
