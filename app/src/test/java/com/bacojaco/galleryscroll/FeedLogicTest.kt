package com.bacojaco.galleryscroll

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneOffset
import kotlin.random.Random

class FeedLogicTest {
    private fun photo(id: Long, date: Long = id * 100_000, size: Long = 4_000_000, folder: String = "DCIM/Camera/") =
        Media(id, Kind.PHOTO, size, date, true, folder)

    @Test fun shotsSecondsApartAreGrouped() {
        val entries = groupEntries(listOf(photo(1, 0), photo(3, 2_000), photo(2, 1_000), photo(4, 60_000)))
        assertEquals(listOf(listOf(1L, 2L, 3L), listOf(4L)), entries.map { e -> e.items.map { it.id } })
    }

    @Test fun onlyCameraPhotosAreGrouped() {
        val screenshots = listOf(1L, 2L).map { photo(it, 0).copy(kind = Kind.SCREENSHOT) }
        val downloads = listOf(3L, 4L).map { photo(it, 0, folder = "Download/") }
        val undated = listOf(5L, 6L).map { photo(it, 0).copy(dateIsExact = false) }
        assertEquals(6, groupEntries(screenshots + downloads + undated).size)
    }

    @Test fun longBurstsAreSplit() {
        assertEquals(listOf(12, 8), groupEntries((1L..20).map { photo(it, it * 200) }).map { it.items.size })
    }

    @Test fun biggestFirstSortsBySize() {
        val entries = listOf(5L, 90L, 20L).map { Entry(listOf(photo(it, size = it * 1_000_000))) }
        assertEquals(listOf(90L, 20L, 5L), orderEntries(entries, Order.BIGGEST) { 0.5 }.map { it.key })
    }

    @Test fun shuffleFavoursLargeFilesWithoutBeingPredictable() {
        val entries = listOf(1L, 100L).map { Entry(listOf(photo(it, size = it * 1_000_000))) }
        val random = Random(1)
        val largeFirst = (1..1000).count {
            orderEntries(entries, Order.SHUFFLE) { random.nextDouble() }.first().key == 100L
        }
        assertTrue("$largeFirst", largeFirst in 850..960)
    }

    @Test fun undoingBeforeTheRequestCancelsIt() {
        val queue = TrashQueue()
        queue.add(photo(1), true)
        queue.add(photo(1), false)
        assertTrue(queue.isEmpty)
        assertNull(queue.start())
    }

    @Test fun undoingDuringTheRequestRestoresAfterwards() {
        val queue = TrashQueue()
        queue.add(photo(1), true)
        assertEquals(TrashBatch(listOf(photo(1)), true), queue.start())
        queue.add(photo(1), false)
        assertNull(queue.start())
        queue.finish()
        assertEquals(TrashBatch(listOf(photo(1)), false), queue.start())
        queue.finish()
        assertFalse(1L in queue)
    }

    @Test fun datesAreReadFromNames() {
        fun read(name: String) = dateFromName(name, ZoneOffset.UTC)?.let { (ms, exact) -> Instant.ofEpochMilli(ms).toString() to exact }
        val full = "2021-03-14T15:30:12Z" to true
        assertEquals(full, read("20210314_153012.jpg"))
        assertEquals(full, read("Screenshot_20210314_153012_Chrome.jpg"))
        assertEquals(full, read("PXL_20210314_153012345.jpg"))
        assertEquals("2021-03-14T12:00:00Z" to false, read("IMG-20210314-WA0001.jpg"))
        assertNull(read("20219914_153012.jpg"))
        assertNull(read("holiday.jpg"))
    }

    @Test fun sizesAreReadable() {
        assertEquals(listOf("0 MB", "40 KB", "3.2 MB", "412 MB", "3.10 GB"),
            listOf(0L, 40_000, 3_200_000, 412_000_000, 3_100_000_000).map(::formatSize))
    }
}
