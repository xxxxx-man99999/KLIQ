package app.kliq.lite.android.fast

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VideoShareTest {

    private val node = "a".repeat(64)
    private val hash = "b".repeat(64)

    @Test
    fun tokenRoundTripsWithCaption() {
        val marker = VideoShare.token(node, hash, 1234)
        val parsed = VideoShare.parse("A video caption\n$marker\nmore text")

        assertEquals(node, parsed?.node)
        assertEquals(hash, parsed?.hash)
        assertEquals(1234L, parsed?.size)
        assertEquals("A video caption\n\nmore text", parsed?.caption)
    }

    @Test
    fun validatesContentAddressBeforeServing() {
        val file = java.io.File.createTempFile("kliq-video-test", ".blob")
        try {
            file.writeBytes("video-bytes".toByteArray())
            val digest = java.security.MessageDigest.getInstance("SHA-256")
                .digest(file.readBytes()).joinToString("") { "%02x".format(it) }
            assertEquals(true, VideoShare.isValidBlob(file, digest))
            assertEquals(false, VideoShare.isValidBlob(file, "0".repeat(64)))
            assertEquals(false, VideoShare.isValidBlob(file, "invalid"))
        } finally {
            file.delete()
        }
    }

    @Test
    fun rejectsZeroSize() {
        assertNull(VideoShare.parse("[kliq-video:$node:$hash:0]"))
    }

    @Test
    fun rejectsMalformedNodeAndHash() {
        assertNull(VideoShare.parse("[kliq-video:short:$hash:10]"))
        assertNull(VideoShare.parse("[kliq-video:$node:BAD:10]"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun tokenRejectsInvalidNode() {
        VideoShare.token("invalid", hash, 10)
    }

    @Test(expected = IllegalArgumentException::class)
    fun tokenRejectsNonPositiveSize() {
        VideoShare.token(node, hash, 0)
    }
}
