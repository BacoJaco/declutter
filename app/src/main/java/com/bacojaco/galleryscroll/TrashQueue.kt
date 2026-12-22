package com.bacojaco.galleryscroll

/** Items to move into the trash, or back out of it. */
data class TrashBatch(val items: List<Media>, val trash: Boolean)

/** Collects trash changes so Android gets one request at a time. */
class TrashQueue {
    private val waiting = LinkedHashMap<Long, Pair<Media, Boolean>>()
    private var active: TrashBatch? = null

    val isEmpty get() = waiting.isEmpty() && active == null

    fun add(item: Media, trash: Boolean) {
        val queued = waiting[item.id]
        when {
            queued == null -> waiting[item.id] = item to trash
            queued.second != trash -> waiting.remove(item.id) // the two cancel out
        }
    }

    operator fun contains(id: Long) = id in waiting || active?.items?.any { it.id == id } == true

    /** Starts the next batch, or returns null if one is running or nothing is waiting. */
    fun start(): TrashBatch? {
        if (active != null) return null
        val trash = waiting.values.firstOrNull()?.second ?: return null
        val items = waiting.values.filter { it.second == trash }.map { it.first }.take(500)
        items.forEach { waiting.remove(it.id) }
        return TrashBatch(items, trash).also { active = it }
    }

    fun finish(): TrashBatch? = active.also { active = null }
}
