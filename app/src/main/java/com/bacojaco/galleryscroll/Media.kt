package com.bacojaco.galleryscroll

import java.time.DateTimeException
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Locale
import kotlin.math.pow
import kotlin.math.sqrt

enum class Kind { PHOTO, VIDEO, SCREENSHOT }
enum class Order { SHUFFLE, BIGGEST }

data class Media(
    val id: Long,
    val kind: Kind,
    val size: Long,
    /** Milliseconds since 1970. */
    val date: Long,
    /** False when the file has no real capture time, only a modified time. */
    val dateIsExact: Boolean,
    val folder: String,
    val duration: Long = 0,
)

/** One screen of the feed: a single item, or a cluster of shots taken together. */
data class Entry(val items: List<Media>) {
    val key get() = items.first().id
    val size get() = items.sumOf { it.size }
    val isCluster get() = items.size > 1
}

private val DATE_IN_NAME = Regex("""(?<!\d)(20\d\d)(\d\d)(\d\d)(?:[_-]?(\d\d)(\d\d)(\d\d))?""")

/**
 * Reads the date from names like 20210314_153012.jpg. Android has no capture date
 * for photos that don't record a time zone. The flag is false when there is no time.
 */
fun dateFromName(name: String, zone: ZoneId = ZoneId.systemDefault()): Pair<Long, Boolean>? {
    val parts = DATE_IN_NAME.find(name)?.groupValues?.drop(1)?.map { it.toIntOrNull() } ?: return null
    val hasTime = parts[3] != null
    return try {
        val date = LocalDateTime.of(parts[0]!!, parts[1]!!, parts[2]!!, parts[3] ?: 12, parts[4] ?: 0, parts[5] ?: 0)
        date.atZone(zone).toInstant().toEpochMilli() to hasTime
    } catch (_: DateTimeException) {
        null
    }
}

private const val CLUSTER_GAP_MS = 3_000L
private const val CLUSTER_LIMIT = 12

/** Groups camera photos taken within seconds of each other. */
fun groupEntries(media: List<Media>): List<Entry> {
    val (camera, others) = media.partition {
        it.kind == Kind.PHOTO && it.dateIsExact && it.folder.startsWith("DCIM/")
    }
    val entries = others.mapTo(mutableListOf()) { Entry(listOf(it)) }
    for (shots in camera.groupBy { it.folder }.values) {
        var cluster = mutableListOf<Media>()
        for (shot in shots.sortedWith(compareBy({ it.date }, { it.id }))) {
            val last = cluster.lastOrNull()
            if (last != null && (shot.date - last.date > CLUSTER_GAP_MS || cluster.size == CLUSTER_LIMIT)) {
                entries += Entry(cluster)
                cluster = mutableListOf()
            }
            cluster += shot
        }
        if (cluster.isNotEmpty()) entries += Entry(cluster)
    }
    return entries
}

/**
 * Sorts entries for the feed. Shuffle is weighted, so larger files tend to come
 * earlier. [luck] gives each entry a number from 0 to 1; the same luck gives the
 * same order.
 */
fun orderEntries(entries: List<Entry>, order: Order, luck: (Long) -> Double): List<Entry> {
    val ranks = entries.associateWith { entry ->
        val megabytes = (entry.size / 1e6).coerceAtLeast(0.01)
        if (order == Order.BIGGEST) megabytes else luck(entry.key).pow(1 / sqrt(megabytes))
    }
    return entries.sortedByDescending { ranks.getValue(it) }
}

fun formatSize(bytes: Long): String {
    val mb = bytes / 1e6
    return when {
        mb >= 1000 -> String.format(Locale.US, "%.2f GB", mb / 1000)
        mb >= 10 || bytes == 0L -> String.format(Locale.US, "%.0f MB", mb)
        mb >= 0.1 -> String.format(Locale.US, "%.1f MB", mb)
        else -> String.format(Locale.US, "%.0f KB", (bytes / 1e3).coerceAtLeast(1.0))
    }
}
