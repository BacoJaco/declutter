package com.bacojaco.galleryscroll

import android.app.Application
import android.content.Context
import android.content.IntentSender
import android.graphics.Bitmap
import android.os.SystemClock
import android.provider.MediaStore
import android.util.LruCache
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.random.Random

enum class Direction { LEFT, RIGHT, UP }

data class Stats(
    val removed: Int,
    val saved: Long,
    val morePhotos: Long,
    val reviewed: Int,
    val left: Int,
    /** Share kept, from 0 to 1. Missing when nothing of that kind was reviewed. */
    val keepRates: Map<Kind, Float>,
    val kept: Int,
)

/** The clearest shot in a cluster, and a small picture of each. */
class ClusterLook(val pictures: Map<Long, Bitmap?>, val best: Long)

private class Swipe(val entry: Entry, val direction: Direction)

private const val NEW_SESSION_AFTER_MS = 30 * 60 * 1000L

class FeedModel(app: Application) : AndroidViewModel(app) {
    private val gallery = Gallery(app)
    private val store = Decisions(app)
    private val prefs = app.getSharedPreferences("settings", Context.MODE_PRIVATE)
    // Outlives the screen, so a save is never cut short. One at a time keeps them in order.
    private val saving = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))

    private var media = emptyList<Media>()
    private var decisions: HashMap<Long, Decision>? = null
    private val history = mutableStateListOf<Swipe>()
    private val skipped = HashSet<Long>()
    private val luck = HashMap<Long, Double>()
    private var stoppedAt = 0L

    var loading by mutableStateOf(true)
        private set
    /** Entries still to show; the first is on screen. */
    var queue by mutableStateOf(emptyList<Entry>())
        private set
    var hasSkipped by mutableStateOf(false)
        private set
    var order by mutableStateOf(Order.entries[prefs.getInt("order", 0)])
        private set
    /** Null shows everything. */
    var filter by mutableStateOf(prefs.getString("filter", null)?.let(Kind::valueOf))
        private set
    var vibrate by mutableStateOf(prefs.getBoolean("vibrate", true))
        private set
    var swipedOnce by mutableStateOf(prefs.getBoolean("swipedOnce", false))
        private set
    val canUndo get() = history.isNotEmpty()

    // Loading

    fun onStart() {
        if (stoppedAt > 0 && SystemClock.elapsedRealtime() - stoppedAt > NEW_SESSION_AFTER_MS) clearSession()
        load()
    }

    fun onStop() {
        stoppedAt = SystemClock.elapsedRealtime()
    }

    private fun clearSession() {
        skipped.clear()
        luck.clear()
        hasSkipped = false
        history.removeAll { it.direction == Direction.UP }
    }

    fun startNewSession() {
        clearSession()
        rebuild()
    }

    private fun load() {
        viewModelScope.launch {
            val trashStep = trashVersion
            val (found, saved) = withContext(Dispatchers.IO) {
                gallery.all() to (if (decisions == null) store.all() else null)
            }
            val known = decisions ?: HashMap(saved.orEmpty()).also { decisions = it }
            media = found
            // Skip the check if the trash changed while reading, since the list may be out of date.
            if (trashStep == trashVersion) checkRemovals(found, known)
            rebuild(keepFirst = !loading)
            loading = false
        }
    }

    /** Handles items marked removed that are still in the gallery. */
    private fun checkRemovals(found: List<Media>, known: Map<Long, Decision>) {
        val restored = HashMap<Long, Decision?>()
        for (item in found) {
            val decision = known[item.id] ?: continue
            if (decision.kept || item.id in trash) continue
            if (decision.trashed) restored[item.id] = null // brought back from the trash by hand
            else trash.add(item, true) // the app closed before this was trashed
        }
        if (restored.isNotEmpty()) save(restored)
        trashVersion++
    }

    private fun rebuild(keepFirst: Boolean = false) {
        val known = decisions ?: return
        val entries = groupEntries(media.filter {
            it.id !in known && it.id !in skipped && (filter == null || it.kind == filter)
        })
        val sorted = orderEntries(entries, order) { luck.getOrPut(it) { Random.nextDouble() } }
        val first = queue.firstOrNull().takeIf { keepFirst }
        queue = if (first != null && first in entries) listOf(first) + (sorted - first) else sorted
    }

    private fun save(changes: Map<Long, Decision?>) {
        val known = decisions ?: return
        for ((id, decision) in changes) if (decision == null) known.remove(id) else known[id] = decision
        saving.launch { store.save(changes) }
    }

    // Swipes

    /** Applies a swipe. For a cluster, [kept] can pick which shots stay. */
    fun decide(entry: Entry, direction: Direction, kept: Set<Long>? = null) {
        if (queue.firstOrNull() != entry) return
        if (direction == Direction.UP) {
            entry.items.forEach { skipped += it.id }
            hasSkipped = true
        } else {
            val changes = entry.items.associate { item ->
                val keep = kept?.contains(item.id) ?: (direction == Direction.RIGHT)
                if (!keep) trash.add(item, true)
                item.id to Decision(keep, item.kind, item.size)
            }
            save(changes)
            trashVersion++
        }
        history += Swipe(entry, direction)
        queue = queue.drop(1)
        if (!swipedOnce) {
            swipedOnce = true
            prefs.edit().putBoolean("swipedOnce", true).apply()
        }
    }

    fun undo() {
        val entry = history.removeLastOrNull()?.entry ?: return
        val ids = entry.items.mapTo(HashSet()) { it.id }
        entry.items.filter { decisions?.get(it.id)?.kept == false }.forEach { trash.add(it, false) }
        save(ids.associateWith { null })
        skipped -= ids
        hasSkipped = skipped.isNotEmpty()
        trashVersion++
        queue = listOf(entry) + queue.filter { other -> other.items.none { it.id in ids } }
    }

    // Trash

    private val trash = TrashQueue()

    /** Changes whenever there may be something new to send to the trash. */
    var trashVersion by mutableIntStateOf(0)
        private set

    /** The next request for Android, or null if there is nothing to do yet. */
    fun nextTrashRequest(): IntentSender? {
        val batch = trash.start() ?: return null
        return runCatching {
            MediaStore.createTrashRequest(
                getApplication<Application>().contentResolver, batch.items.map { it.uri }, batch.trash,
            ).intentSender
        }.getOrElse {
            onTrashResult(false)
            null
        }
    }

    fun onTrashResult(done: Boolean) {
        val batch = trash.finish() ?: return
        val ids = batch.items.mapTo(HashSet()) { it.id }
        when {
            done && batch.trash -> save(batch.items.filter { decisions?.get(it.id)?.kept == false }
                .associate { it.id to Decision(false, it.kind, it.size, trashed = true) })
            done -> Unit
            batch.trash -> {
                // Refused, so these were never removed. Put them back in the feed.
                save(ids.associateWith { null })
                history.removeAll { swipe -> swipe.entry.items.any { it.id in ids } }
            }
            // Couldn't be restored, so they are still in the trash.
            else -> save(batch.items.associate { it.id to Decision(false, it.kind, it.size, trashed = true) })
        }
        trashVersion++
        if (!done) load()
    }

    // Menu

    fun chooseOrder(value: Order) {
        order = value
        prefs.edit().putInt("order", value.ordinal).apply()
        rebuild()
    }

    fun chooseFilter(value: Kind?) {
        filter = value
        prefs.edit().putString("filter", value?.name).apply()
        rebuild()
    }

    fun chooseVibrate(value: Boolean) {
        vibrate = value
        prefs.edit().putBoolean("vibrate", value).apply()
    }

    fun resetKept() {
        save(decisions.orEmpty().filterValues { it.kept }.mapValues { null })
        // Undo can still bring back removals, but no longer reaches plain keeps.
        history.removeAll { swipe ->
            swipe.direction != Direction.UP && swipe.entry.items.none { decisions?.get(it.id)?.kept == false }
        }
        rebuild()
    }

    fun stats(): Stats {
        val known = decisions.orEmpty()
        val (kept, removed) = known.values.partition { it.kept }
        val saved = removed.sumOf { it.size }
        val photos = media.filter { it.kind == Kind.PHOTO }
        val usualPhoto = if (photos.isEmpty()) 4_000_000L else (photos.sumOf { it.size } / photos.size).coerceAtLeast(1)
        return Stats(
            removed = removed.size,
            saved = saved,
            morePhotos = saved / usualPhoto,
            reviewed = known.size,
            left = media.count { it.id !in known },
            keepRates = known.values.groupBy { it.kind }
                .mapValues { (_, list) -> list.count { it.kept } / list.size.toFloat() },
            kept = kept.size,
        )
    }

    // Pictures, loaded ahead of time so swiping doesn't wait

    private val pictures = LruCache<Long, Deferred<Bitmap?>>(10)
    private val clusters = LruCache<List<Long>, Deferred<ClusterLook>>(4)

    fun picture(item: Media): Deferred<Bitmap?> = pictures.get(item.id)
        ?: viewModelScope.async(Dispatchers.IO) { gallery.picture(item) }.also { pictures.put(item.id, it) }

    fun clusterLook(entry: Entry): Deferred<ClusterLook> {
        val ids = entry.items.map { it.id }
        return clusters.get(ids) ?: viewModelScope.async(Dispatchers.Default) {
            val small = entry.items.map { async { it.id to gallery.smallPicture(it) } }.awaitAll()
            val best = small.maxBy { (_, bitmap) -> bitmap?.let(::sharpness) ?: -1.0 }.first
            ClusterLook(small.toMap(), best)
        }.also { clusters.put(ids, it) }
    }

    fun prepareNext() {
        for (entry in queue.take(4)) if (entry.isCluster) clusterLook(entry) else picture(entry.items.first())
    }

    override fun onCleared() = store.let { db -> saving.launch { db.close() }; Unit }
}
