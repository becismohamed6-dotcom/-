package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.SharingRepository
import com.example.model.FileCategory
import com.example.model.ItemSource
import com.example.model.ShareableItem
import com.example.model.buildWifiQrPayload
import com.example.model.formatFileSize
import com.example.model.generateQrCodeBitmap
import com.example.network.HttpFileServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @After
    fun tearDown() {
        SharingRepository.clearItems()
        SharingRepository.resetSession()
    }

    @Test
    fun `app name matches localized Arabic title`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("نقل سريع", context.getString(R.string.app_name))
    }

    @Test
    fun `wifi qr payload and bitmap generation succeed`() {
        val payload = buildWifiQrPayload("QuickShare_AP", "Pass1234!")
        assertEquals("WIFI:T:WPA;S:QuickShare_AP;P:Pass1234!;;", payload)
        val qrBitmap = generateQrCodeBitmap(payload, sizePx = 128)
        assertNotNull(qrBitmap)
        assertEquals("1.0 ك.ب", formatFileSize(1024))
    }

    @Test
    fun `http file server serves portal html and streams local file download`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val tempFile = File.createTempFile("sample_music", ".mp3").apply {
            writeBytes("ID3-MOCK-AUDIO-PAYLOAD-1234567890".toByteArray())
            deleteOnExit()
        }
        val item = ShareableItem(
            id = "test123",
            name = "track.mp3",
            sizeBytes = tempFile.length(),
            mimeType = "audio/mpeg",
            category = FileCategory.AUDIO,
            source = ItemSource.LocalFile(tempFile.absolutePath),
        )

        val downloadLatch = CountDownLatch(1)
        var recordedBytes = 0L
        val server = HttpFileServer(
            context = context,
            filesProvider = { listOf(item) },
            onFileDownloaded = { downloadedItem, _, bytesSent ->
                if (downloadedItem.id == "test123") {
                    recordedBytes = bytesSent
                    downloadLatch.countDown()
                }
            },
        )

        val port = server.start(0)
        try {
            val portalConn = URL("http://127.0.0.1:$port/").openConnection() as HttpURLConnection
            assertEquals(200, portalConn.responseCode)
            val html = portalConn.inputStream.bufferedReader().readText()
            assertTrue(html.contains("track.mp3"))
            assertTrue(html.contains("/download/test123"))

            val dlConn = URL("http://127.0.0.1:$port/download/test123").openConnection() as HttpURLConnection
            assertEquals(200, dlConn.responseCode)
            val downloaded = dlConn.inputStream.readBytes()
            assertEquals(tempFile.readBytes().toList(), downloaded.toList())
            assertTrue(downloadLatch.await(2, TimeUnit.SECONDS))
            assertEquals(tempFile.length(), recordedBytes)
        } finally {
            server.stop()
        }
    }
}
