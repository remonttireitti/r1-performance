package fi.remonttireitti.r1.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class UpdateChecksumTest {
    // sha256("abc")
    private val abc = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"

    private fun file(text: String): File = File.createTempFile("r1-update", ".apk").apply {
        writeText(text)
        deleteOnExit()
    }

    @Test
    fun matchingChecksumIsAcceptedCaseInsensitively() {
        val f = file("abc")
        assertEquals(abc, UpdateChecksum.sha256Hex(f))
        assertTrue(UpdateChecksum.matches(f, abc))
        assertTrue(UpdateChecksum.matches(f, " " + abc.uppercase() + " "))
    }

    @Test
    fun mismatchOrMissingChecksumIsRejected() {
        val f = file("abd")
        assertFalse(UpdateChecksum.matches(f, abc))
        assertFalse(UpdateChecksum.matches(f, null))
        assertFalse(UpdateChecksum.matches(f, ""))
        assertFalse(UpdateChecksum.matches(f, "abc"))
        assertFalse(UpdateChecksum.matches(File("/nonexistent/r1.apk"), abc))
    }

    @Test
    fun manifestSha256IsParsed() {
        val info = AppUpdateClient.parse("""{"versionName":"1.0.54","apkUrl":"/r1-mittari/app-1.0.54.apk","sizeBytes":1,"sha256":"$abc"}""")
        assertEquals(abc, info?.sha256)
        assertEquals(null, AppUpdateClient.parse("""{"versionName":"1.0.54","apkUrl":"x"}""")?.sha256)
    }
}
