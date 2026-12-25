package com.example.data.network

import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.URI
import java.util.Locale

sealed class UrlValidationResult {
  data class ValidPinterest(val normalizedUrl: String, val isShortLink: Boolean) :
      UrlValidationResult()

  data class ValidDirectMedia(val normalizedUrl: String, val isImageHint: Boolean) :
      UrlValidationResult()

  data class Invalid(val reason: String) : UrlValidationResult()
}

object UrlValidator {

  private val URL_EXTRACT_REGEX =
      Regex("""https?://[^\s<>"'\)\]\},;]+""", RegexOption.IGNORE_CASE)

  private val DIRECT_IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp", "gif")
  private val DIRECT_VIDEO_EXTENSIONS = setOf("mp4", "mov", "webm")

  private val PINTEREST_HOST_REGEX =
      Regex(
          """^(?:[a-z0-9-]+\.)?pinterest\.(?:com|co\.uk|ca|de|fr|in|jp|es|it|nl|se|dk|no|fi|pl|pt|at|ch|be|ie|nz|ru|cl|ph|co\.kr|com\.au|com\.br|com\.mx|com\.ar|com\.co|com\.pe|com\.tw|com\.hk)$""",
          RegexOption.IGNORE_CASE,
      )

  private val PINTEREST_SHORT_HOSTS = setOf("pin.it", "www.pin.it")

  private val PINIMG_HOST_REGEX =
      Regex("""^(?:[a-z0-9-]+\.)?pinimg\.com$""", RegexOption.IGNORE_CASE)

  private val UNSAFE_HOSTS = setOf("localhost", "localhost.localdomain", "metadata.google.internal")

  private val ALLOWED_MIME_TYPES =
      mapOf(
          "image/jpeg" to "jpg",
          "image/jpg" to "jpg",
          "image/png" to "png",
          "image/webp" to "webp",
          "image/gif" to "gif",
          "video/mp4" to "mp4",
          "video/webm" to "webm",
          "video/quicktime" to "mov",
      )

  /**
   * Safely extracts one or more HTTP/HTTPS URLs from shared Android Intent text.
   * Strips trailing sentence punctuation while preserving query parameters.
   */
  fun extractUrls(rawText: String?): List<String> {
    if (rawText.isNullOrBlank()) return emptyList()
    return URL_EXTRACT_REGEX.findAll(rawText)
        .map { match -> trimTrailingPunctuation(match.value.trim()) }
        .filter { it.isNotBlank() }
        .distinct()
        .toList()
  }

  private fun trimTrailingPunctuation(url: String): String {
    var result = url
    while (result.isNotEmpty() && result.last() in charArrayOf('.', ',', ';', ':', '!', '?', ')', ']')) {
      result = result.dropLast(1)
    }
    return result
  }

  /**
   * Validates a URL string for scheme safety, allowed host rules, and anti-SSRF host checks.
   * Upgrades plain http:// on known Pinterest domains to https://.
   */
  fun validate(rawUrl: String): UrlValidationResult {
    val trimmed = rawUrl.trim()
    if (trimmed.isEmpty()) {
      return UrlValidationResult.Invalid("Please enter or share a Pinterest URL.")
    }

    val uri =
        try {
          URI(trimmed)
        } catch (_: Exception) {
          return UrlValidationResult.Invalid("This link format is not valid.")
        }

    val scheme = uri.scheme?.lowercase(Locale.ROOT)
    if (scheme != "https" && scheme != "http") {
      return UrlValidationResult.Invalid("Only secure HTTP/HTTPS links are supported.")
    }

    if (!uri.userInfo.isNullOrEmpty()) {
      return UrlValidationResult.Invalid("Links containing credentials are not allowed.")
    }

    val host =
        uri.host?.lowercase(Locale.ROOT)?.trimEnd('.')
            ?: return UrlValidationResult.Invalid("This link is missing a valid domain name.")

    if (isObviouslyUnsafeHost(host)) {
      return UrlValidationResult.Invalid("Local, private, and internal addresses are blocked.")
    }

    // Normalize HTTP -> HTTPS for safety
    val normalizedUrl =
        try {
          URI("https", null, host, if (uri.port == 80 || uri.port == 443) -1 else uri.port, uri.rawPath, uri.rawQuery, null)
              .toString()
        } catch (_: Exception) {
          return UrlValidationResult.Invalid("Unable to normalize this link safely.")
        }

    if (host in PINTEREST_SHORT_HOSTS) {
      if (uri.rawPath.isNullOrBlank() || uri.rawPath == "/") {
        return UrlValidationResult.Invalid("This pin.it link is incomplete.")
      }
      return UrlValidationResult.ValidPinterest(normalizedUrl, isShortLink = true)
    }

    if (PINTEREST_HOST_REGEX.matches(host)) {
      return UrlValidationResult.ValidPinterest(normalizedUrl, isShortLink = false)
    }

    if (PINIMG_HOST_REGEX.matches(host)) {
      val ext = extractExtensionFromPath(uri.rawPath)
      val isImage = ext !in DIRECT_VIDEO_EXTENSIONS
      return UrlValidationResult.ValidDirectMedia(normalizedUrl, isImageHint = isImage)
    }

    val ext = extractExtensionFromPath(uri.rawPath)
    if (ext in DIRECT_IMAGE_EXTENSIONS || ext in DIRECT_VIDEO_EXTENSIONS) {
      if (uri.port != -1 && uri.port != 443 && uri.port != 80) {
        return UrlValidationResult.Invalid("Non-standard ports are not allowed for media links.")
      }
      return UrlValidationResult.ValidDirectMedia(
          normalizedUrl = normalizedUrl,
          isImageHint = ext in DIRECT_IMAGE_EXTENSIONS,
      )
    }

    return UrlValidationResult.Invalid(
        "Unsupported domain. Paste a pinterest.com link, a pin.it short link, or a direct public image/video URL."
    )
  }

  /**
   * Validates that a redirect target URL is safe to follow (HTTPS, allowlisted host or public media host, non-private).
   */
  fun isSafeRedirectTarget(url: String): Boolean {
    return when (validate(url)) {
      is UrlValidationResult.ValidPinterest,
      is UrlValidationResult.ValidDirectMedia -> true
      is UrlValidationResult.Invalid -> false
    }
  }

  /**
   * Checks whether a resolved host is a Pinterest web page (for "Open in Pinterest" safety checks).
   */
  fun isSafeExternalHttpsUrl(url: String): Boolean {
    val uri = runCatching { URI(url.trim()) }.getOrNull() ?: return false
    val scheme = uri.scheme?.lowercase(Locale.ROOT)
    val host = uri.host?.lowercase(Locale.ROOT)?.trimEnd('.') ?: return false
    return scheme == "https" && !isObviouslyUnsafeHost(host) && uri.userInfo.isNullOrEmpty()
  }

  fun isPinterestHost(url: String): Boolean {
    val host = runCatching { URI(url.trim()).host?.lowercase(Locale.ROOT)?.trimEnd('.') }.getOrNull()
        ?: return false
    return host in PINTEREST_SHORT_HOSTS || PINTEREST_HOST_REGEX.matches(host)
  }

  fun isPinImgHost(url: String): Boolean {
    val host = runCatching { URI(url.trim()).host?.lowercase(Locale.ROOT)?.trimEnd('.') }.getOrNull()
        ?: return false
    return PINIMG_HOST_REGEX.matches(host)
  }

  fun isAllowedMimeType(mimeType: String?): Boolean {
    if (mimeType.isNullOrBlank()) return false
    val clean = mimeType.substringBefore(';').trim().lowercase(Locale.ROOT)
    return clean in ALLOWED_MIME_TYPES
  }

  fun extensionForMimeType(mimeType: String?): String? {
    if (mimeType.isNullOrBlank()) return null
    val clean = mimeType.substringBefore(';').trim().lowercase(Locale.ROOT)
    return ALLOWED_MIME_TYPES[clean]
  }

  fun normalizeMimeType(mimeType: String?): String? {
    if (mimeType.isNullOrBlank()) return null
    val clean = mimeType.substringBefore(';').trim().lowercase(Locale.ROOT)
    return if (clean == "image/jpg") "image/jpeg" else if (clean in ALLOWED_MIME_TYPES) clean else null
  }

  fun extractExtensionFromPath(path: String?): String {
    if (path.isNullOrBlank()) return ""
    val lastSegment = path.substringAfterLast('/')
    val dot = lastSegment.lastIndexOf('.')
    if (dot < 0 || dot == lastSegment.lastIndex) return ""
    return lastSegment.substring(dot + 1).lowercase(Locale.ROOT)
  }

  /**
   * Blocks loopback, private RFC1918, link-local, metadata, and raw numeric IP hostnames.
   */
  fun isObviouslyUnsafeHost(host: String): Boolean {
    val lower = host.lowercase(Locale.ROOT).trim('[', ']', '.')
    if (lower in UNSAFE_HOSTS || lower.endsWith(".local") || lower.endsWith(".internal")) {
      return true
    }
    // Block raw IPv4 / IPv6 literals directly in URLs
    if (isRawIpLiteral(lower)) {
      return true
    }
    return false
  }

  private fun isRawIpLiteral(host: String): Boolean {
    if (host.contains(':')) return true // IPv6 literal
    if (Regex("""^\d{1,3}(?:\.\d{1,3}){3}$""").matches(host)) return true // IPv4 literal
    if (Regex("""^0x[0-9a-f]+$""", RegexOption.IGNORE_CASE).matches(host)) return true // Hex IP
    if (Regex("""^\d+$""").matches(host)) return true // Decimal integer IP
    return false
  }

  /**
   * Verifies every DNS-resolved IP address for a host is globally routable (not loopback/private/link-local).
   */
  fun isPublicAddress(address: InetAddress): Boolean {
    if (address.isAnyLocalAddress ||
        address.isLoopbackAddress ||
        address.isLinkLocalAddress ||
        address.isSiteLocalAddress ||
        address.isMulticastAddress) {
      return false
    }
    if (address is Inet4Address) {
      val bytes = address.address
      val b0 = bytes[0].toInt() and 0xFF
      val b1 = bytes[1].toInt() and 0xFF
      // 0.0.0.0/8, 100.64.0.0/10 (CGNAT), 169.254.0.0/16, 192.0.0.0/24, 198.18.0.0/15
      if (b0 == 0) return false
      if (b0 == 100 && b1 in 64..127) return false
      if (b0 == 169 && b1 == 254) return false
      if (b0 == 192 && b1 == 0) return false
      if (b0 == 198 && (b1 == 18 || b1 == 19)) return false
    } else if (address is Inet6Address) {
      val bytes = address.address
      val b0 = bytes[0].toInt() and 0xFF
      // Unique local fc00::/7
      if ((b0 and 0xFE) == 0xFC) return false
    }
    return true
  }

  /**
   * Sanitizes a display title into a safe local filename with no path traversal characters.
   */
  fun sanitizeFileName(rawTitle: String?, extension: String, fallbackPrefix: String = "PinSave"): String {
    val safeExt = extension.lowercase(Locale.ROOT).filter { it.isLetterOrDigit() }.ifBlank { "jpg" }
    val cleaned =
        (rawTitle ?: "")
            .replace(Regex("""[\\/:*?"<>|\r\n\t]+"""), " ")
            .replace("..", "")
            .trim()
            .replace(Regex("""\s+"""), "_")
            .replace(Regex("""[^A-Za-z0-9_-]"""), "")
            .trim('_', '-')
            .take(48)

    val baseName = if (cleaned.isNotBlank()) cleaned else "${fallbackPrefix}_${System.currentTimeMillis() / 1000}"
    return if (baseName.startsWith("PinSave", ignoreCase = true)) {
      "$baseName.$safeExt"
    } else {
      "PinSave_$baseName.$safeExt"
    }
  }
}
