package fi.remonttireitti.r1.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/**
 * Offline-lähetysjonon testit.
 *
 * Jonka tehtävä on säilyttää näytteet, kun pilvi ei ole tavoitettavissa, ja
 * vapauttaa ne vasta lähetyksen jälkeen.
 */
class OfflineReadingQueueTest {

    private fun queue(): OfflineReadingQueue {
        val dir = Files.createTempDirectory("r1-queue").toFile()
        dir.deleteOnExit()
        return OfflineReadingQueue(File(dir, OfflineReadingQueue.FILE_NAME))
    }

    private fun reading(id: String) = R1Reading(
        sampleId = id,
        recordedAt = "2026-11-11T12:00:00Z",
        payload = mapOf("p_low_barg" to 7.1),
    )

    @Test
    fun `empty queue has no readings`() {
        val queue = queue()

        assertEquals(0, queue.count())
        assertTrue(queue.take(10).isEmpty())
    }

    @Test
    fun `readings are kept in the order they were added`() {
        val queue = queue()

        queue.append(reading("a"))
        queue.append(reading("b"))

        assertEquals(2, queue.count())
        assertEquals(listOf("a", "b"), queue.take(10).map { it.sampleId })
    }

    @Test
    fun `sent readings leave the queue`() {
        val queue = queue()

        queue.append(reading("a"))
        queue.append(reading("b"))
        queue.append(reading("c"))

        val batch = queue.take(2)
        assertEquals(2, batch.size)
        queue.remove(batch.size)

        assertEquals(1, queue.count())
        assertEquals("c", queue.take(10).first().sampleId)
    }

    @Test
    fun `queue survives a new instance like a restart`() {
        val dir = Files.createTempDirectory("r1-queue").toFile()
        val file = File(dir, OfflineReadingQueue.FILE_NAME)

        OfflineReadingQueue(file).apply {
            append(reading("a"))
            append(reading("b"))
        }

        // Sama tiedosto uudelleen: jono on tallessa levyllä.
        val reopened = OfflineReadingQueue(file)
        assertEquals(2, reopened.count())
        assertEquals("a", reopened.take(10).first().sampleId)
    }

    @Test
    fun `batch limit is respected`() {
        val queue = queue()
        repeat(5) { index -> queue.append(reading("s$index")) }

        assertEquals(2, queue.take(2).size)
        assertEquals(5, queue.count())
    }

    @Test
    fun `clearing removes everything`() {
        val queue = queue()
        queue.append(reading("a"))

        queue.clear()

        assertEquals(0, queue.count())
    }
}
