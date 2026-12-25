package com.example.data.network

import com.example.data.model.MediaType
import com.example.data.model.ResolutionResult
import com.example.data.model.ResolvedMedia
import java.io.IOException
import java.net.URI
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

/**
 * Contract for legitimately resolving Pinterest or direct public media URLs.
 * Implementations must only use authorized APIs or publicly accessible metadata/URLs.
 */
interface MediaResolutionService {
  suspend fun resolve(rawUrl: String): ResolutionResult
}

class PinterestMediaResolver(
    private val httpClient: OkHttpClient,
    private val urlValidator: UrlValidator = UrlValidator,
) : MediaResolutionService {

  companion object {
    private const val MAX_REDIRECTS = 5
    private const val MAX_HTML_BYTES = 2 * 1024 * 1024 // 2 MB cap
    private const val MAX_OEMBED_BYTES = 256 * 1024 // 256 KB cap

    private val OG_VIDEO_SECURE_REGEX =
        Regex(
            """<meta[^>]+(?:property|name)=["']og:video:secure_url["'][^>]+content=["']([^"']+)["']""",
            RegexOption.IGNORE_CASE,
        )
    private val OG_VIDEO_REGEX =
        Regex(
            """<meta[^>]+(?:property|name)=["']og:video(?::url)?["'][^>]+content=["']([^"']+)["']""",
            RegexOption.IGNORE_CASE,
        )
    private val OG_IMAGE_REGEX =
        Regex(
            """<meta[^>]+(?:property|name)=["'](?:og:image:secure_url|og:image|twitter:image:src|twitter:image)["'][^>]+content=["']([^"']+)["']""",
            RegexOption.IGNORE_CASE,
        )
    private val OG_TITLE_REGEX =
        Regex(
            """<meta[^>]+(?:property|name)=["'](?:og:title|twitter:title)["'][^>]+content=["']([^"']+)["']""",
            RegexOption.IGNORE_CASE,
        )
    private val HTML_TITLE_REGEX = Regex("""<title[^>]*>([^<]+)</title>""", RegexOption.IGNORE_CASE)
    private val JSON_CONTENT_URL_REGEX =
        Regex("""["']contentUrl["']\s*:\s*["'](https://[^"']+\.(?:mp4|webm|mov|jpg|jpeg|png|webp)[^"']*)["']""", RegexOption.IGNORE_CASE)
    private val DIRECT_PINIMG_VIDEO_REGEX =
        Regex("""https://v\d*\.pinimg\.com/videos/[^"'\\\s<>]+\.mp4(?:\?[^"'\\\s<>]*)?""", RegexOption.IGNORE_CASE)
    private val CONTENT_URL_FIRST_META_REGEX =
        Regex(
            """<meta[^>]+content=["']([^"']+)["'][^>]+(?:property|name)=["']([^"']+)["']""",
            RegexOption.IGNORE_CASE,
        )
  }

  override suspend fun resolve(rawUrl: String): ResolutionResult =
      withContext(Dispatchers.IO) {
        when (val validation = urlValidator.validate(rawUrl)) {
          is UrlValidationResult.Invalid -> {
            ResolutionResult.Error(
                originalUrl = rawUrl.trim(),
                title = "Invalid Link",
                message = validation.reason,
                canOpenInPinterest = false,
            )
          }

          is UrlValidationResult.ValidDirectMedia -> {
            probeDirectMedia(
                sourceUrl = rawUrl.trim(),
                mediaUrl = validation.normalizedUrl,
                canonicalUrl = validation.normalizedUrl,
                titleHint = extractTitleFromUrl(validation.normalizedUrl),
                isDirectSource = true,
            )
          }

          is UrlValidationResult.ValidPinterest -> {
            resolvePinterestUrl(rawUrl.trim(), validation.normalizedUrl, validation.isShortLink)
          }
        }
      }

  private fun resolvePinterestUrl(
      originalUrl: String,
      normalizedUrl: String,
      isShortLink: Boolean,
  ): ResolutionResult {
    return try {
      val canonicalUrl =
          if (isShortLink) {
            followSafeRedirects(normalizedUrl)
          } else {
            normalizedUrl
          }

      if (urlValidator.isPinImgHost(canonicalUrl)) {
        return probeDirectMedia(
            sourceUrl = originalUrl,
            mediaUrl = canonicalUrl,
            canonicalUrl = canonicalUrl,
            titleHint = extractTitleFromUrl(canonicalUrl),
            isDirectSource = true,
        )
      }

      // 1) Try Pinterest's official public oEmbed endpoint first (no API key required)
      val oEmbed = fetchPublicOEmbed(canonicalUrl)
      if (oEmbed != null && !oEmbed.thumbnailUrl.isNullOrBlank()) {
        val candidateImage = oEmbed.thumbnailUrl
        val candidateUrl =
            if (urlValidator.isSafeRedirectTarget(candidateImage)) {
              upgradePinImgResolutionIfAvailable(candidateImage)
            } else {
              null
            }

        // Also check public Open Graph metadata on the pin page for video streams or higher-res image
        val ogMetadata = fetchPublicOpenGraphMetadata(canonicalUrl)
        val bestMediaUrl = ogMetadata?.videoUrl ?: ogMetadata?.imageUrl ?: candidateUrl
        val title =
            ogMetadata?.title?.takeIf { it.isNotBlank() && !isGenericPinterestTitle(it) }
                ?: oEmbed.title?.takeIf { it.isNotBlank() }
                ?: extractPinIdLabel(canonicalUrl)

        if (!bestMediaUrl.isNullOrBlank() && urlValidator.isSafeRedirectTarget(bestMediaUrl)) {
          val note =
              if (ogMetadata?.videoUrl != null) {
                "Public video stream detected."
              } else {
                "Publicly accessible media found via Pinterest oEmbed / metadata."
              }
          return probeDirectMedia(
              sourceUrl = originalUrl,
              mediaUrl = bestMediaUrl,
              canonicalUrl = canonicalUrl,
              titleHint = title,
              isDirectSource = false,
              previewFallback = candidateUrl ?: bestMediaUrl,
              note = note,
          )
        }
      }

      // 2) Fallback: check public Open Graph metadata directly (unauthenticated, no bypass)
      val ogMetadata = fetchPublicOpenGraphMetadata(canonicalUrl)
      if (ogMetadata != null) {
        val mediaUrl = ogMetadata.videoUrl ?: ogMetadata.imageUrl
        if (!mediaUrl.isNullOrBlank() && urlValidator.isSafeRedirectTarget(mediaUrl)) {
          val upgradedUrl =
              if (ogMetadata.videoUrl == null) {
                upgradePinImgResolutionIfAvailable(mediaUrl)
              } else {
                mediaUrl
              }
          return probeDirectMedia(
              sourceUrl = originalUrl,
              mediaUrl = upgradedUrl,
              canonicalUrl = canonicalUrl,
              titleHint = ogMetadata.title?.takeIf { !isGenericPinterestTitle(it) }
                  ?: extractPinIdLabel(canonicalUrl),
              isDirectSource = false,
              previewFallback = ogMetadata.imageUrl ?: upgradedUrl,
              note = if (ogMetadata.videoUrl != null) "Public video metadata detected." else null,
          )
        }

        if (ogMetadata.looksLoginProtected) {
          return ResolutionResult.Unavailable(
              originalUrl = originalUrl,
              canonicalUrl = canonicalUrl,
              reasonTitle = "Login or Authorization Required",
              reasonMessage =
                  "Pinterest requires sign-in or an authorized API provider to access this Pin. PinSave never bypasses login walls or private boards.",
              requiresAuthorizedProvider = true,
              canOpenInPinterest = true,
          )
        }
      }

      ResolutionResult.Unavailable(
          originalUrl = originalUrl,
          canonicalUrl = canonicalUrl,
          reasonTitle = "Public Media Not Available",
          reasonMessage =
              "No direct public image or video metadata was returned for this link. You can open it in Pinterest or paste a direct public media URL.",
          requiresAuthorizedProvider = true,
          canOpenInPinterest = true,
      )
    } catch (e: IOException) {
      ResolutionResult.Error(
          originalUrl = originalUrl,
          title = "Connection Issue",
          message = e.message?.takeIf { it.isNotBlank() }
              ?: "Could not reach Pinterest. Check your internet connection and try again.",
          canOpenInPinterest = urlValidator.isSafeExternalHttpsUrl(normalizedUrl),
      )
    } catch (_: SecurityException) {
      ResolutionResult.Error(
          originalUrl = originalUrl,
          title = "Unsafe Redirect Blocked",
          message = "This link redirected to an unverified or restricted address and was blocked for your safety.",
          canOpenInPinterest = urlValidator.isSafeExternalHttpsUrl(normalizedUrl),
      )
    }
  }

  private fun followSafeRedirects(startUrl: String): String {
    var currentUrl = startUrl
    repeat(MAX_REDIRECTS) {
      if (!urlValidator.isSafeRedirectTarget(currentUrl)) {
        throw SecurityException("Blocked redirect destination.")
      }
      val request =
          Request.Builder()
              .url(currentUrl)
              .head()
              .header("User-Agent", SafeHttpClientFactory.USER_AGENT)
              .build()
      val nextLocation =
          httpClient.newCall(request).execute().use { response ->
            if (response.code in listOf(301, 302, 303, 307, 308)) {
              response.header("Location")
            } else if (response.code == 405) {
              // Retry redirect check with GET if HEAD isn't supported
              val getReq =
                  Request.Builder()
                      .url(currentUrl)
                      .get()
                      .header("User-Agent", SafeHttpClientFactory.USER_AGENT)
                      .build()
              httpClient.newCall(getReq).execute().use { getResp ->
                if (getResp.code in listOf(301, 302, 303, 307, 308)) {
                  getResp.header("Location")
                } else {
                  null
                }
              }
            } else {
              null
            }
          } ?: return currentUrl

      val resolved =
          try {
            URI(currentUrl).resolve(nextLocation).toString()
          } catch (_: Exception) {
            throw SecurityException("Malformed redirect URL.")
          }

      if (!urlValidator.isSafeRedirectTarget(resolved)) {
        throw SecurityException("Redirect points to an unsupported or unsafe domain.")
      }
      currentUrl = resolved
    }
    return currentUrl
  }

  private data class OEmbedInfo(val title: String?, val thumbnailUrl: String?)

  private fun fetchPublicOEmbed(canonicalUrl: String): OEmbedInfo? {
    return try {
      val encoded = URLEncoder.encode(canonicalUrl, StandardCharsets.UTF_8.name())
      val endpoint = "https://www.pinterest.com/oembed.json?url=$encoded"
      val request =
          Request.Builder()
              .url(endpoint)
              .get()
              .header("Accept", "application/json")
              .header("User-Agent", SafeHttpClientFactory.USER_AGENT)
              .build()
      httpClient.newCall(request).execute().use { response ->
        if (!response.isSuccessful) return null
        val body = response.body ?: return null
        val text = readBoundedUtf8(body.byteStream(), MAX_OEMBED_BYTES)
        val json = JSONObject(text)
        val title = json.optString("title", "").trim().ifBlank { null }
        val thumb = json.optString("thumbnail_url", "").trim().ifBlank { null }
        OEmbedInfo(title = title, thumbnailUrl = thumb)
      }
    } catch (_: Exception) {
      null
    }
  }

  internal data class PublicOgMetadata(
      val title: String?,
      val imageUrl: String?,
      val videoUrl: String?,
      val looksLoginProtected: Boolean,
  )

  private fun fetchPublicOpenGraphMetadata(canonicalUrl: String): PublicOgMetadata? {
    return try {
      val request =
          Request.Builder()
              .url(canonicalUrl)
              .get()
              .header("Accept", "text/html,application/xhtml+xml")
              .header("User-Agent", SafeHttpClientFactory.USER_AGENT)
              .build()
      httpClient.newCall(request).execute().use { response ->
        if (response.code == 401 || response.code == 403) {
          return PublicOgMetadata(null, null, null, looksLoginProtected = true)
        }
        if (response.code in listOf(301, 302, 303, 307, 308)) {
          val location = response.header("Location") ?: ""
          if (location.contains("login", ignoreCase = true)) {
            return PublicOgMetadata(null, null, null, looksLoginProtected = true)
          }
          val next = runCatching { URI(canonicalUrl).resolve(location).toString() }.getOrNull()
          if (next != null && urlValidator.isSafeRedirectTarget(next)) {
            return fetchPublicOpenGraphMetadataOnce(next)
          }
          return null
        }
        if (!response.isSuccessful) return null
        val contentType = response.header("Content-Type").orEmpty()
        if (!contentType.contains("html", ignoreCase = true)) return null
        val body = response.body ?: return null
        val html = readBoundedUtf8(body.byteStream(), MAX_HTML_BYTES)
        parseOpenGraphHtml(html)
      }
    } catch (_: Exception) {
      null
    }
  }

  private fun fetchPublicOpenGraphMetadataOnce(url: String): PublicOgMetadata? {
    return try {
      val request =
          Request.Builder()
              .url(url)
              .get()
              .header("Accept", "text/html,application/xhtml+xml")
              .header("User-Agent", SafeHttpClientFactory.USER_AGENT)
              .build()
      httpClient.newCall(request).execute().use { response ->
        if (!response.isSuccessful) return null
        val body = response.body ?: return null
        val html = readBoundedUtf8(body.byteStream(), MAX_HTML_BYTES)
        parseOpenGraphHtml(html)
      }
    } catch (_: Exception) {
      null
    }
  }

  internal fun parseOpenGraphHtml(html: String): PublicOgMetadata {
    val reverseMap = mutableMapOf<String, String>()
    CONTENT_URL_FIRST_META_REGEX.findAll(html).forEach { match ->
      val content = decodeHtmlEntities(match.groupValues[1].trim())
      val key = match.groupValues[2].lowercase(Locale.ROOT)
      if (!reverseMap.containsKey(key) && content.isNotBlank()) {
        reverseMap[key] = content
      }
    }

    val rawVideo =
        OG_VIDEO_SECURE_REGEX.find(html)?.groupValues?.getOrNull(1)
            ?: OG_VIDEO_REGEX.find(html)?.groupValues?.getOrNull(1)
            ?: reverseMap["og:video:secure_url"]
            ?: reverseMap["og:video:url"]
            ?: reverseMap["og:video"]
            ?: DIRECT_PINIMG_VIDEO_REGEX.find(html)?.value
            ?: JSON_CONTENT_URL_REGEX.find(html)?.groupValues?.getOrNull(1)?.takeIf {
              it.contains(".mp4", true) || it.contains(".webm", true) || it.contains(".mov", true)
            }

    val rawImage =
        OG_IMAGE_REGEX.find(html)?.groupValues?.getOrNull(1)
            ?: reverseMap["og:image:secure_url"]
            ?: reverseMap["og:image"]
            ?: reverseMap["twitter:image:src"]
            ?: reverseMap["twitter:image"]
            ?: JSON_CONTENT_URL_REGEX.find(html)?.groupValues?.getOrNull(1)?.takeIf {
              it.contains(".jpg", true) || it.contains(".jpeg", true) || it.contains(".png", true) || it.contains(".webp", true)
            }

    val rawTitle =
        OG_TITLE_REGEX.find(html)?.groupValues?.getOrNull(1)
            ?: reverseMap["og:title"]
            ?: reverseMap["twitter:title"]
            ?: HTML_TITLE_REGEX.find(html)?.groupValues?.getOrNull(1)

    val cleanVideo = rawVideo?.let { decodeHtmlEntities(it.trim()) }?.takeIf { urlValidator.isSafeRedirectTarget(it) && !it.endsWith(".m3u8", true) }
    val cleanImage = rawImage?.let { decodeHtmlEntities(it.trim()) }?.takeIf { urlValidator.isSafeRedirectTarget(it) }
    val cleanTitle = rawTitle?.let { decodeHtmlEntities(it.trim()) }?.takeIf { it.isNotBlank() }

    val looksLogin =
        cleanVideo == null &&
            cleanImage == null &&
            (html.contains("login-required", ignoreCase = true) ||
                html.contains("Log in to Pinterest", ignoreCase = true))

    return PublicOgMetadata(
        title = cleanTitle,
        imageUrl = cleanImage,
        videoUrl = cleanVideo,
        looksLoginProtected = looksLogin,
    )
  }

  private fun upgradePinImgResolutionIfAvailable(imageUrl: String): String {
    if (!urlValidator.isPinImgHost(imageUrl)) return imageUrl
    val sizePattern = Regex("""/(?:236x|474x|564x|600x)/""")
    if (!sizePattern.containsMatchIn(imageUrl)) return imageUrl
    val candidates =
        listOf(
            imageUrl.replace(sizePattern, "/originals/"),
            imageUrl.replace(sizePattern, "/736x/"),
        )
    for (candidate in candidates) {
      if (candidate == imageUrl) continue
      if (isUrlAccessibleMedia(candidate)) {
        return candidate
      }
    }
    return imageUrl
  }

  private fun isUrlAccessibleMedia(url: String): Boolean {
    return try {
      val request =
          Request.Builder()
              .url(url)
              .head()
              .header("User-Agent", SafeHttpClientFactory.USER_AGENT)
              .build()
      httpClient.newCall(request).execute().use { response ->
        response.isSuccessful && urlValidator.isAllowedMimeType(response.header("Content-Type"))
      }
    } catch (_: Exception) {
      false
    }
  }

  private fun probeDirectMedia(
      sourceUrl: String,
      mediaUrl: String,
      canonicalUrl: String,
      titleHint: String,
      isDirectSource: Boolean,
      previewFallback: String? = null,
      note: String? = null,
  ): ResolutionResult {
    return try {
      val probe = executeMediaProbe(mediaUrl)
      if (!probe.isSuccess) {
        return ResolutionResult.Unavailable(
            originalUrl = sourceUrl,
            canonicalUrl = canonicalUrl,
            reasonTitle = if (probe.statusCode in listOf(401, 403)) "Access Restricted" else "Media Not Accessible",
            reasonMessage =
                if (probe.statusCode in listOf(401, 403)) {
                  "The host denied unauthenticated access to this media (HTTP ${probe.statusCode})."
                } else {
                  "The remote server returned HTTP ${probe.statusCode} when checking this media."
                },
            requiresAuthorizedProvider = probe.statusCode in listOf(401, 403),
            canOpenInPinterest = urlValidator.isPinterestHost(canonicalUrl),
        )
      }

      val normalizedMime =
          urlValidator.normalizeMimeType(probe.contentType)
              ?: inferMimeFromUrlExtension(mediaUrl)

      if (normalizedMime == null || !urlValidator.isAllowedMimeType(normalizedMime)) {
        return ResolutionResult.Unavailable(
            originalUrl = sourceUrl,
            canonicalUrl = canonicalUrl,
            reasonTitle = "Unsupported Media Format",
            reasonMessage =
                "The link returned '${probe.contentType ?: "unknown"}' instead of a downloadable image or video file.",
            requiresAuthorizedProvider = false,
            canOpenInPinterest = urlValidator.isPinterestHost(canonicalUrl),
        )
      }

      val mediaType =
          if (normalizedMime.startsWith("video/")) MediaType.VIDEO else MediaType.IMAGE
      val ext = urlValidator.extensionForMimeType(normalizedMime) ?: if (mediaType == MediaType.VIDEO) "mp4" else "jpg"
      val fileName = urlValidator.sanitizeFileName(titleHint, ext)
      val qualityLabel = deriveQualityLabel(mediaUrl, mediaType, probe.contentLength)

      ResolutionResult.Success(
          ResolvedMedia(
              sourceUrl = sourceUrl,
              canonicalUrl = canonicalUrl,
              mediaUrl = mediaUrl,
              previewUrl = if (mediaType == MediaType.IMAGE) mediaUrl else previewFallback,
              title = titleHint.ifBlank { fileName },
              fileName = fileName,
              mediaType = mediaType,
              mimeType = normalizedMime,
              qualityLabel = qualityLabel,
              contentLengthBytes = probe.contentLength,
              isDirectMedia = isDirectSource,
              note = note,
          )
      )
    } catch (e: IOException) {
      ResolutionResult.Error(
          originalUrl = sourceUrl,
          title = "Network Error",
          message = e.message?.takeIf { it.isNotBlank() }
              ?: "Unable to verify this media file. Check your connection and retry.",
          canOpenInPinterest = urlValidator.isPinterestHost(canonicalUrl),
      )
    }
  }

  private data class ProbeResponse(
      val isSuccess: Boolean,
      val statusCode: Int,
      val contentType: String?,
      val contentLength: Long?,
  )

  private fun executeMediaProbe(url: String): ProbeResponse {
    val headRequest =
        Request.Builder()
            .url(url)
            .head()
            .header("User-Agent", SafeHttpClientFactory.USER_AGENT)
            .build()
    httpClient.newCall(headRequest).execute().use { response ->
      if (response.isSuccessful) {
        val len = response.header("Content-Length")?.toLongOrNull()?.takeIf { it > 0 }
        return ProbeResponse(true, response.code, response.header("Content-Type"), len)
      }
      if (response.code != 405 && response.code != 403 && response.code != 400) {
        return ProbeResponse(false, response.code, response.header("Content-Type"), null)
      }
    }

    // Fallback: range GET of 1 byte to inspect headers without downloading full file
    val rangeRequest =
        Request.Builder()
            .url(url)
            .get()
            .header("Range", "bytes=0-0")
            .header("User-Agent", SafeHttpClientFactory.USER_AGENT)
            .build()
    return httpClient.newCall(rangeRequest).execute().use { response ->
      val contentRangeTotal =
          response.header("Content-Range")?.substringAfterLast('/')?.toLongOrNull()?.takeIf { it > 0 }
      val contentLen =
          contentRangeTotal ?: response.header("Content-Length")?.toLongOrNull()?.takeIf { it > 0 }
      ProbeResponse(
          isSuccess = response.isSuccessful || response.code == 206,
          statusCode = response.code,
          contentType = response.header("Content-Type"),
          contentLength = contentLen,
      )
    }
  }

  private fun inferMimeFromUrlExtension(url: String): String? {
    val path = runCatching { URI(url).rawPath }.getOrNull() ?: return null
    return when (urlValidator.extractExtensionFromPath(path)) {
      "jpg", "jpeg" -> "image/jpeg"
      "png" -> "image/png"
      "webp" -> "image/webp"
      "gif" -> "image/gif"
      "mp4" -> "video/mp4"
      "webm" -> "video/webm"
      "mov" -> "video/quicktime"
      else -> null
    }
  }

  private fun deriveQualityLabel(mediaUrl: String, mediaType: MediaType, bytes: Long?): String {
    val base =
        when {
          mediaUrl.contains("/originals/", ignoreCase = true) -> "Original"
          mediaUrl.contains("/736x/", ignoreCase = true) -> "HD (736px)"
          mediaUrl.contains("/564x/", ignoreCase = true) -> "Standard (564px)"
          mediaUrl.contains("/474x/", ignoreCase = true) -> "Medium (474px)"
          mediaUrl.contains("/720p/", ignoreCase = true) -> "HD 720p"
          mediaUrl.contains("/1080p/", ignoreCase = true) -> "Full HD 1080p"
          mediaType == MediaType.VIDEO -> "MP4 Video"
          else -> "Public Image"
        }
    return if (bytes != null && bytes > 0) {
      "$base · ${formatBytes(bytes)}"
    } else {
      base
    }
  }

  private fun formatBytes(bytes: Long): String {
    return when {
      bytes >= 1_048_576 -> String.format(Locale.US, "%.1f MB", bytes / 1_048_576.0)
      bytes >= 1024 -> String.format(Locale.US, "%.0f KB", bytes / 1024.0)
      else -> "$bytes B"
    }
  }

  private fun extractTitleFromUrl(url: String): String {
    val path = runCatching { URI(url).rawPath }.getOrNull().orEmpty()
    val segment = path.substringAfterLast('/').substringBeforeLast('.')
    return segment.takeIf { it.isNotBlank() } ?: "media"
  }

  private fun extractPinIdLabel(url: String): String {
    val match = Regex("""/pin/(\d+)""").find(url)
    return if (match != null) "pin_${match.groupValues[1]}" else "pinterest_media"
  }

  private fun isGenericPinterestTitle(title: String): Boolean {
    val lower = title.lowercase(Locale.ROOT).trim()
    return lower == "pinterest" || lower == "pin" || lower == "discover ideas"
  }

  private fun readBoundedUtf8(input: java.io.InputStream, maxBytes: Int): String {
    val buffer = ByteArray(8192)
    val out = java.io.ByteArrayOutputStream()
    var total = 0
    while (total < maxBytes) {
      val read = input.read(buffer, 0, minOf(buffer.size, maxBytes - total))
      if (read == -1) break
      out.write(buffer, 0, read)
      total += read
    }
    return out.toString(StandardCharsets.UTF_8.name())
  }

  private fun decodeHtmlEntities(input: String): String {
    return input
        .replace("&amp;", "&")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&apos;", "'")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&#x2F;", "/")
        .replace("\\u002F", "/")
        .replace("\\/", "/")
  }
}
