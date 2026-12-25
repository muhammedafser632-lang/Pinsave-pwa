package com.example

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.DownloadHistoryRepository
import com.example.data.local.DownloadRecord
import com.example.data.local.PinSaveDatabase
import com.example.data.model.MediaType
import com.example.data.model.ResolutionResult
import com.example.data.network.PinterestMediaResolver
import com.example.data.network.SafeHttpClientFactory
import com.example.util.IntentHelpers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PinSaveRobolectricTest {

  private lateinit var context: Context
  private lateinit var database: PinSaveDatabase
  private lateinit var repository: DownloadHistoryRepository

  @Before
  fun setup() {
    context = ApplicationProvider.getApplicationContext()
    database =
        Room.inMemoryDatabaseBuilder(context, PinSaveDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    repository = DownloadHistoryRepository(database.downloadHistoryDao())
  }

  @After
  fun tearDown() {
    database.close()
  }

  @Test
  fun `manifest registers ACTION_SEND text plain intent filter for share menu`() {
    val sendIntent =
        Intent(Intent.ACTION_SEND).apply {
          type = "text/plain"
          putExtra(Intent.EXTRA_TEXT, "https://pin.it/abc123")
        }
    val matches =
        context.packageManager.queryIntentActivities(sendIntent, PackageManager.MATCH_DEFAULT_ONLY)
    val pinSaveMatch = matches.any { it.activityInfo.packageName == context.packageName }
    assertTrue("Expected PinSave to appear in Android Share menu for text/plain", pinSaveMatch)
  }

  @Test
  fun `manifest registers ACTION_SEND_MULTIPLE text plain intent filter`() {
    val sendMultiple =
        Intent(Intent.ACTION_SEND_MULTIPLE).apply {
          type = "text/plain"
        }
    val matches =
        context.packageManager.queryIntentActivities(sendMultiple, PackageManager.MATCH_DEFAULT_ONLY)
    val pinSaveMatch = matches.any { it.activityInfo.packageName == context.packageName }
    assertTrue("Expected PinSave to handle ACTION_SEND_MULTIPLE text/plain", pinSaveMatch)
  }

  @Test
  fun `extractSharedTextFromIntent reads EXTRA_TEXT and ClipData safely`() {
    val single =
        Intent(Intent.ACTION_SEND).apply {
          type = "text/plain"
          putExtra(Intent.EXTRA_TEXT, "https://pin.it/demo123")
        }
    assertEquals("https://pin.it/demo123", IntentHelpers.extractSharedTextFromIntent(single))

    val clipOnly =
        Intent(Intent.ACTION_SEND).apply {
          type = "text/plain"
          clipData = ClipData.newPlainText("url", "https://www.pinterest.com/pin/555666/")
        }
    assertEquals(
        "https://www.pinterest.com/pin/555666/",
        IntentHelpers.extractSharedTextFromIntent(clipOnly),
    )
  }

  @Test
  fun `Room history supports insert, duplicate detection, filter, delete, and clear`() = runTest {
    val imgRecord =
        DownloadRecord(
            sourceUrl = "https://pin.it/img1",
            mediaUrl = "https://i.pinimg.com/736x/11/22/33/sample.jpg",
            fileName = "PinSave_sample.jpg",
            title = "Minimalist Desk",
            mediaType = MediaType.IMAGE.name,
            mimeType = "image/jpeg",
            qualityLabel = "HD (736px)",
            fileSizeBytes = 245_000L,
            contentUri = "content://media/external/downloads/1",
        )
    val vidRecord =
        DownloadRecord(
            sourceUrl = "https://pin.it/vid1",
            mediaUrl = "https://v1.pinimg.com/videos/mc/720p/aa/bb/clip.mp4",
            fileName = "PinSave_clip.mp4",
            title = "Architecture Reel",
            mediaType = MediaType.VIDEO.name,
            mimeType = "video/mp4",
            qualityLabel = "HD 720p",
            fileSizeBytes = 2_400_000L,
            contentUri = "content://media/external/downloads/2",
        )

    val imgId = repository.recordDownload(imgRecord)
    repository.recordDownload(vidRecord)

    assertEquals(2, repository.allDownloads.first().size)
    assertEquals(1, repository.downloadsByType(MediaType.IMAGE.name).first().size)
    assertEquals(1, repository.downloadsByType(MediaType.VIDEO.name).first().size)

    // Duplicate prevention lookup
    assertNotNull(repository.findDuplicate(imgRecord.mediaUrl, "https://other.link"))
    assertNotNull(repository.findDuplicate("https://other.media", imgRecord.sourceUrl))
    assertNull(repository.findDuplicate("https://none", "https://none"))

    // Delete single
    repository.deleteById(imgId)
    assertEquals(1, repository.allDownloads.first().size)

    // Clear all
    repository.clearAll()
    assertTrue(repository.allDownloads.first().isEmpty())
  }

  @Test
  fun `resolver parses Open Graph image and video tags safely`() {
    val resolver = PinterestMediaResolver(SafeHttpClientFactory.create())
    val htmlWithVideo =
        """
        <html>
          <head>
            <meta property="og:title" content="Nordic Living Room" />
            <meta property="og:image" content="https://i.pinimg.com/736x/aa/bb/room.jpg" />
            <meta property="og:video:secure_url" content="https://v1.pinimg.com/videos/mc/720p/aa/bb/room.mp4" />
          </head>
        </html>
        """.trimIndent()

    val parsed = resolver.parseOpenGraphHtml(htmlWithVideo)
    assertEquals("Nordic Living Room", parsed.title)
    assertEquals("https://i.pinimg.com/736x/aa/bb/room.jpg", parsed.imageUrl)
    assertEquals("https://v1.pinimg.com/videos/mc/720p/aa/bb/room.mp4", parsed.videoUrl)
  }

  @Test
  fun `resolver detects login-protected page cleanly without bypass`() {
    val resolver = PinterestMediaResolver(SafeHttpClientFactory.create())
    val loginHtml = "<html><body><div>Log in to Pinterest to view this board</div></body></html>"
    val parsed = resolver.parseOpenGraphHtml(loginHtml)
    assertNull(parsed.imageUrl)
    assertNull(parsed.videoUrl)
    assertTrue(parsed.looksLoginProtected)
  }

  @Test
  fun `resolver rejects invalid non-pinterest link with clear Error result`() = runTest {
    val resolver = PinterestMediaResolver(SafeHttpClientFactory.create())
    val result = resolver.resolve("javascript:alert(1)")
    assertTrue(result is ResolutionResult.Error)
  }
}
