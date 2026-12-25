package com.example

import com.example.data.network.UrlValidationResult
import com.example.data.network.UrlValidator
import java.net.InetAddress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UrlValidatorTest {

  @Test
  fun `extractUrls finds single pinterest short link inside shared text`() {
    val raw = "Check out this design idea! https://pin.it/abc123XYZ. Amazing layout!"
    val urls = UrlValidator.extractUrls(raw)
    assertEquals(listOf("https://pin.it/abc123XYZ"), urls)
  }

  @Test
  fun `extractUrls finds multiple unique links safely`() {
    val raw =
        "https://pin.it/first1 and https://www.pinterest.com/pin/123456789/ plus https://pin.it/first1"
    val urls = UrlValidator.extractUrls(raw)
    assertEquals(
        listOf("https://pin.it/first1", "https://www.pinterest.com/pin/123456789/"),
        urls,
    )
  }

  @Test
  fun `validate accepts pinterest domains and pin short links`() {
    val shortResult = UrlValidator.validate("https://pin.it/4aBcDe")
    assertTrue(shortResult is UrlValidationResult.ValidPinterest)
    assertTrue((shortResult as UrlValidationResult.ValidPinterest).isShortLink)

    val comResult = UrlValidator.validate("http://www.pinterest.com/pin/987654321/")
    assertTrue(comResult is UrlValidationResult.ValidPinterest)
    assertTrue((comResult as UrlValidationResult.ValidPinterest).normalizedUrl.startsWith("https://"))

    val ukResult = UrlValidator.validate("https://www.pinterest.co.uk/pin/112233/")
    assertTrue(ukResult is UrlValidationResult.ValidPinterest)
  }

  @Test
  fun `validate accepts pinimg CDN and direct public media URLs`() {
    val img = UrlValidator.validate("https://i.pinimg.com/736x/aa/bb/cc/sample.jpg")
    assertTrue(img is UrlValidationResult.ValidDirectMedia)
    assertTrue((img as UrlValidationResult.ValidDirectMedia).isImageHint)

    val vid = UrlValidator.validate("https://v1.pinimg.com/videos/mc/720p/aa/bb/sample.mp4")
    assertTrue(vid is UrlValidationResult.ValidDirectMedia)
    assertFalse((vid as UrlValidationResult.ValidDirectMedia).isImageHint)
  }

  @Test
  fun `validate blocks unsafe schemes, credentials, localhost, and raw IPs`() {
    val badUrls =
        listOf(
            "javascript:alert(1)",
            "file:///etc/passwd",
            "data:text/html,<script>alert(1)</script>",
            "https://user:pass@www.pinterest.com/pin/1/",
            "https://localhost/image.jpg",
            "http://127.0.0.1/photo.png",
            "http://169.254.169.254/latest/meta-data/",
            "http://10.0.0.1/video.mp4",
            "https://192.168.1.5/pic.webp",
            "https://example.com/not-a-media-page",
        )
    badUrls.forEach { bad ->
      val result = UrlValidator.validate(bad)
      assertTrue("Expected invalid for $bad but got $result", result is UrlValidationResult.Invalid)
    }
  }

  @Test
  fun `isPublicAddress blocks private, loopback, and link-local addresses`() {
    assertFalse(UrlValidator.isPublicAddress(InetAddress.getByName("127.0.0.1")))
    assertFalse(UrlValidator.isPublicAddress(InetAddress.getByName("10.1.2.3")))
    assertFalse(UrlValidator.isPublicAddress(InetAddress.getByName("172.16.0.10")))
    assertFalse(UrlValidator.isPublicAddress(InetAddress.getByName("192.168.0.1")))
    assertFalse(UrlValidator.isPublicAddress(InetAddress.getByName("169.254.169.254")))
    assertTrue(UrlValidator.isPublicAddress(InetAddress.getByName("93.184.216.34")))
  }

  @Test
  fun `sanitizeFileName strips path traversal and unsafe characters`() {
    val safe = UrlValidator.sanitizeFileName("../../evil:pin*name?", "JPG")
    assertFalse(safe.contains(".."))
    assertFalse(safe.contains("/"))
    assertFalse(safe.contains(":"))
    assertTrue(safe.startsWith("PinSave_"))
    assertTrue(safe.endsWith(".jpg"))
  }

  @Test
  fun `MIME type allowlist rejects HTML and scripts`() {
    assertTrue(UrlValidator.isAllowedMimeType("image/jpeg; charset=utf-8"))
    assertTrue(UrlValidator.isAllowedMimeType("video/mp4"))
    assertFalse(UrlValidator.isAllowedMimeType("text/html"))
    assertFalse(UrlValidator.isAllowedMimeType("application/javascript"))
    assertFalse(UrlValidator.isAllowedMimeType("application/octet-stream"))
  }
}
