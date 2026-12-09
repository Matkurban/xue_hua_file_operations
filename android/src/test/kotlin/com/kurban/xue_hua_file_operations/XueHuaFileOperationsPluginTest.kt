package com.kurban.xue_hua_file_operations

import com.kurban.xue_hua_file_operations.camera.CaptureImageResizer
import com.kurban.xue_hua_file_operations.gallery.GallerySaver
import com.kurban.xue_hua_file_operations.handlers.DocumentPickerHandler
import io.flutter.plugin.common.MethodCall
import io.flutter.plugin.common.MethodChannel
import org.mockito.Mockito
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

internal class XueHuaFileOperationsPluginTest {
    @Test
    fun onMethodCall_unknownMethod_returnsNotImplemented() {
        val plugin = XueHuaFileOperationsPlugin()

        val call = MethodCall("unknownMethod", null)
        val mockResult: MethodChannel.Result = Mockito.mock(MethodChannel.Result::class.java)
        plugin.onMethodCall(call, mockResult)

        Mockito.verify(mockResult).notImplemented()
    }

    @Test
    fun onMethodCall_saveToGallery_missingSource_returnsInvalidArgs() {
        val plugin = XueHuaFileOperationsPlugin()
        val call = MethodCall(
            "saveToGallery",
            mapOf("fileName" to "a.jpg", "type" to "image"),
        )
        val mockResult: MethodChannel.Result = Mockito.mock(MethodChannel.Result::class.java)
        plugin.onMethodCall(call, mockResult)
        Mockito.verify(mockResult).error(
            Mockito.eq("invalid_args"),
            Mockito.anyString(),
            Mockito.isNull(),
        )
    }

    @Test
    fun onMethodCall_galleryPermissionStatus_returnsWireName() {
        val plugin = XueHuaFileOperationsPlugin()
        val call = MethodCall("galleryPermissionStatus", mapOf("forAlbum" to false))
        val mockResult: MethodChannel.Result = Mockito.mock(MethodChannel.Result::class.java)
        plugin.onMethodCall(call, mockResult)
        Mockito.verify(mockResult).success(Mockito.anyString())
    }

    @Test
    fun captureImageResizer_handlesZeroNaNAndSubPixelLimits() {
        assertEquals(
            CaptureImageResizer.calculateTargetSize(4000.0, 3000.0, 0.0, 0.0),
            4000 to 3000
        )
        assertEquals(
            CaptureImageResizer.calculateTargetSize(
                4000.0,
                3000.0,
                Double.NaN,
                Double.POSITIVE_INFINITY
            ),
            4000 to 3000,
        )
        assertEquals(CaptureImageResizer.calculateTargetSize(4000.0, 3000.0, 0.4, null), 1 to 1)
        assertEquals(
            CaptureImageResizer.calculateTargetSize(4000.0, 3000.0, 1000.0, null),
            1000 to 750
        )
        assertEquals(1, CaptureImageResizer.calculateSampleSize(4000, 3000, 0, 0))
        assertEquals(4, CaptureImageResizer.calculateSampleSize(4000, 3000, 1000, 750))
    }

    @Test
    fun documentPickerHandler_lowercasesExtensionsAndSkipsBlanks() {
        val handler = DocumentPickerHandler()
        val fakeMimeMap = mapOf("pdf" to "application/pdf", "png" to "image/png")
        val mimes = handler.mimeTypesFromLists(
            allowedMimeTypes = listOf(" ", ""),
            allowedExtensions = listOf(" PDF ", ".PNG", "."),
            type = "any",
            extensionToMime = { ext -> fakeMimeMap[ext] },
        )
        assertContentEquals(arrayOf("application/pdf", "image/png"), mimes)
    }

    @Test
    fun gallerySaver_sanitizesFileNameAndAlbumName() {
        assertEquals("photo.jpg", GallerySaver.sanitizeFileName(" photo.jpg "))
        assertFailsWith<IllegalArgumentException> { GallerySaver.sanitizeFileName("") }
        assertFailsWith<IllegalArgumentException> { GallerySaver.sanitizeFileName("..") }
        assertFailsWith<IllegalArgumentException> { GallerySaver.sanitizeFileName("../a.jpg") }
        assertFailsWith<IllegalArgumentException> { GallerySaver.sanitizeFileName("sub/a.jpg") }
        assertNull(GallerySaver.sanitizeAlbumName(".."))
        assertNull(GallerySaver.sanitizeAlbumName("."))
        assertNull(GallerySaver.sanitizeAlbumName("   "))
        assertEquals("My_Album", GallerySaver.sanitizeAlbumName("My/Album"))
    }
}
