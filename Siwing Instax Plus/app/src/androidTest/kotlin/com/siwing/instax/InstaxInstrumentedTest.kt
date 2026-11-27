package com.siwing.instax

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.siwing.instax.data.InstaxBodyColor
import com.siwing.instax.data.InstaxFormat
import com.siwing.instax.data.InstaxPhotoRepository
import com.siwing.instax.data.InstaxPreferences
import com.siwing.instax.feedback.InstaxFeedbackController
import com.siwing.instax.feedback.WavPcmLoader
import com.siwing.instax.imaging.InstaxCardGeometry
import com.siwing.instax.imaging.InstaxImageProcessor
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class InstaxInstrumentedTest {

    @Test
    fun preferences_persistFormatBodyColorAndCameraControls() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val prefs1 = InstaxPreferences(context)
        prefs1.isFlashEnabled = true
        prefs1.isClassic35mmCrop = false
        prefs1.useFrontCamera = true
        prefs1.filmFormat = InstaxFormat.SQUARE
        prefs1.bodyColor = InstaxBodyColor.SAGE_OLIVE

        val prefs2 = InstaxPreferences(context)
        assertTrue(prefs2.isFlashEnabled)
        assertFalse(prefs2.isClassic35mmCrop)
        assertTrue(prefs2.useFrontCamera)
        assertEquals(InstaxFormat.SQUARE, prefs2.filmFormat)
        assertEquals(InstaxBodyColor.SAGE_OLIVE, prefs2.bodyColor)

        prefs2.filmFormat = InstaxFormat.WIDE
        assertEquals(InstaxFormat.WIDE, InstaxPreferences(context).filmFormat)

        prefs2.isFlashEnabled = false
        prefs2.isClassic35mmCrop = true
        prefs2.useFrontCamera = false
        prefs2.filmFormat = InstaxFormat.MINI
        prefs2.bodyColor = InstaxBodyColor.CREAM_WHITE
    }

    @Test
    fun imageProcessor_generates2MpMiniSquareAndWideInstaxCardsWithCoolMattePaper() {
        val src = Bitmap.createBitmap(2400, 1800, Bitmap.Config.ARGB_8888)
        Canvas(src).drawColor(Color.rgb(72, 138, 108))

        val baos = ByteArrayOutputStream()
        src.compress(Bitmap.CompressFormat.JPEG, 92, baos)
        src.recycle()
        val bytes = baos.toByteArray()

        // 1. Mini (~2.02 MP photo 1230x1640 -> card 1450x2310)
        val miniCard = InstaxImageProcessor.processJpegToInstaxCard(
            jpegBytes = bytes,
            rotationDegrees = 90,
            cropFactor = 24f / 35f,
            flashUsed = true,
            filmFormat = InstaxFormat.MINI
        )
        assertEquals(InstaxCardGeometry.MINI.cardWidth, miniCard.width)
        assertEquals(InstaxCardGeometry.MINI.cardHeight, miniCard.height)
        assertTrue(InstaxCardGeometry.MINI.imageWidth * InstaxCardGeometry.MINI.imageHeight >= 2_000_000)
        val miniChinPx = miniCard.getPixel(725, 2080)
        assertTrue("Paper border should be cool dimmer white: R=${Color.red(miniChinPx)}, B=${Color.blue(miniChinPx)}",
            Color.red(miniChinPx) in 220..242 && Color.blue(miniChinPx) >= Color.red(miniChinPx))
        assertEquals(InstaxFormat.MINI, InstaxCardGeometry.forBitmapSize(miniCard.width, miniCard.height).format)
        miniCard.recycle()

        // 2. SQUARE (~2.02 MP square 1420x1420 -> card 1650x1970)
        val sqCard = InstaxImageProcessor.processJpegToInstaxCard(
            jpegBytes = bytes,
            rotationDegrees = 90,
            cropFactor = 24f / 35f,
            flashUsed = false,
            filmFormat = InstaxFormat.SQUARE
        )
        assertEquals(InstaxCardGeometry.SQUARE.cardWidth, sqCard.width)
        assertEquals(InstaxCardGeometry.SQUARE.cardHeight, sqCard.height)
        assertEquals(InstaxCardGeometry.SQUARE.imageWidth, InstaxCardGeometry.SQUARE.imageHeight)
        assertTrue(InstaxCardGeometry.SQUARE.imageWidth * InstaxCardGeometry.SQUARE.imageHeight >= 2_000_000)
        assertEquals(InstaxFormat.SQUARE, InstaxCardGeometry.forBitmapSize(sqCard.width, sqCard.height).format)
        sqCard.recycle()

        // 3. Wide (~2.01 MP 1792x1120 -> card 1956x1558)
        val wideCard = InstaxImageProcessor.processJpegToInstaxCard(
            jpegBytes = bytes,
            rotationDegrees = 0,
            cropFactor = 24f / 35f,
            flashUsed = false,
            filmFormat = InstaxFormat.WIDE
        )
        assertEquals(InstaxCardGeometry.WIDE.cardWidth, wideCard.width)
        assertEquals(InstaxCardGeometry.WIDE.cardHeight, wideCard.height)
        assertTrue(InstaxCardGeometry.WIDE.imageWidth * InstaxCardGeometry.WIDE.imageHeight >= 2_000_000)
        val wideChinPx = wideCard.getPixel(980, 1420)
        assertTrue(Color.red(wideChinPx) in 220..242 && Color.blue(wideChinPx) >= Color.red(wideChinPx))
        assertEquals(InstaxFormat.WIDE, InstaxCardGeometry.forBitmapSize(wideCard.width, wideCard.height).format)
        wideCard.recycle()
    }

    @Test
    fun repository_savesSyncsExternalDeleteDownloadsAndDeletesInstaxPhoto() = runTest {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val repo = InstaxPhotoRepository(context)
        val card = Bitmap.createBitmap(165, 197, Bitmap.Config.ARGB_8888)
        card.eraseColor(Color.WHITE)

        val saved = repo.writeLocalPreviewCopy(card, timestampMillis = 1700000000000L)
        card.recycle()
        assertTrue(saved.file.exists())

        val galleryUri = repo.exportToSystemGallery(saved)
        assertTrue("Expected MediaStore gallery export URI on API 29+", galleryUri != null)

        val downloadedUri = repo.downloadToSystemGallery(saved.copy(mediaStoreUri = galleryUri))
        assertTrue("Expected explicit download to succeed", downloadedUri != null)
        downloadedUri?.let { uri ->
            if (uri.scheme == "content") context.contentResolver.delete(uri, null, null)
        }

        assertTrue(repo.loadSavedPhotos().any { it.id == saved.id })

        if (galleryUri != null && galleryUri.scheme == "content") {
            context.contentResolver.delete(galleryUri, null, null)
        }

        val afterExternalDelete = repo.loadSavedPhotos()
        assertFalse("Expected deleted system photo to be pruned from in-app gallery", afterExternalDelete.any { it.id == saved.id })
        assertFalse(saved.file.exists())
    }

    @Test
    fun feedbackController_parsesWavResourcesAndPlaysOnMediaAudioTrack() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val shutter = context.resources.openRawResource(R.raw.shutter_click).use { WavPcmLoader.parse(it) }
        val motor = context.resources.openRawResource(R.raw.motor_eject).use { WavPcmLoader.parse(it) }
        assertEquals(44100, shutter.sampleRate)
        assertTrue(shutter.pcmBytes.size > 4000)
        assertEquals(44100, motor.sampleRate)
        assertTrue(motor.pcmBytes.size > 80000)

        val controller = InstaxFeedbackController(context)
        assertTrue("Expected shutter AudioTrack to initialize and play", controller.playPcmBlockingForTest(isMotor = false))
        assertTrue("Expected motor AudioTrack to initialize and play", controller.playPcmBlockingForTest(isMotor = true))
        controller.release()
    }
}
