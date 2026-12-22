package com.bacojaco.galleryscroll

import android.graphics.Bitmap
import android.view.TextureView
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import java.text.DateFormat
import java.util.Date

private const val SCRUBBER_FROM_MS = 30_000L

@Composable
fun FeedScreen(model: FeedModel) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val player = remember { VideoPlayer(context.applicationContext) }
    DisposableEffect(player) { onDispose { player.release() } }

    var menuOpen by remember { mutableStateOf(false) }
    var bare by remember { mutableStateOf(false) }
    var fast by remember { mutableStateOf(false) }
    var touching by remember { mutableStateOf(false) }
    var touches by remember { mutableStateOf(0) }

    val entry = model.queue.firstOrNull()
    val video = entry?.items?.first()?.takeIf { it.kind == Kind.VIDEO }

    LaunchedEffect(video) { player.open(video?.uri) }
    // Listens directly, because Compose stops updating once the app is hidden.
    DisposableEffect(lifecycle, menuOpen) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_START) player.allow(!menuOpen)
            if (event == Lifecycle.Event.ON_STOP) player.allow(false)
        }
        lifecycle.addObserver(observer)
        player.allow(!menuOpen && lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))
        onDispose { lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(model.queue) { model.prepareNext() }

    // Android briefly takes over the screen for a trash request, which would cut off
    // a swipe. Waiting for a pause in touches avoids that.
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        model.onTrashResult(it.resultCode == android.app.Activity.RESULT_OK)
    }
    LaunchedEffect(model.trashVersion, touches, touching) {
        if (touching) return@LaunchedEffect
        // Only while the app is in front, since Android refuses requests from the background.
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            delay(1000)
            model.nextTrashRequest()?.let { launcher.launch(IntentSenderRequest.Builder(it).build()) }
        }
    }

    BackHandler(menuOpen) { menuOpen = false }

    Box(
        Modifier.fillMaxSize().background(Color.Black).pointerInput(Unit) {
            awaitEachGesture {
                try {
                    do {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        touching = event.changes.any { it.pressed }
                    } while (touching)
                } finally {
                    touching = false
                    touches++
                }
            }
        }
    ) {
        when {
            entry != null -> {
                model.queue.getOrNull(1)?.let { next -> key(next.items) { Preview(model, next) } }
                key(entry.items) {
                    SwipeCard(
                        vibrate = model.vibrate,
                        canHold = video != null,
                        onHold = { player.fast(it); fast = it },
                        onTap = { if (!player.resume()) bare = !bare },
                        onSwipe = { direction, kept -> model.decide(entry, direction, kept) },
                    ) { commit ->
                        when {
                            entry.isCluster -> Cluster(model, entry) { kept ->
                                commit(if (kept.isEmpty()) Direction.LEFT else Direction.RIGHT, kept)
                            }
                            video != null -> Video(model, video, player)
                            else -> Picture(model, entry.items.first())
                        }
                    }
                }
            }
            model.loading -> CircularProgressIndicator(Modifier.align(Alignment.Center))
            else -> Done(model)
        }

        AnimatedVisibility(!bare || entry == null, enter = fadeIn(), exit = fadeOut()) {
            Box(Modifier.fillMaxSize()) {
                TopBar(entry) { menuOpen = true }
                Row(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(16.dp),
                    Arrangement.spacedBy(16.dp), Alignment.CenterVertically,
                ) {
                    IconButton(R.drawable.ic_undo, "Undo last swipe", model.canUndo, model::undo)
                    if (video != null && video.duration >= SCRUBBER_FROM_MS) key(video.id) { Scrubber(player) }
                }
            }
        }

        if (fast) Label("2x", Modifier.align(Alignment.TopCenter).padding(top = 100.dp))
        if (!model.swipedOnce && entry != null) {
            // Clusters have their button at the bottom, so the hint goes above.
            val place = if (entry.isCluster) Modifier.align(Alignment.TopCenter).padding(top = 116.dp)
            else Modifier.align(Alignment.BottomCenter).padding(bottom = 92.dp)
            Label("Left removes. Right keeps. Up skips.", place)
        }

        AnimatedVisibility(menuOpen, enter = fadeIn(), exit = fadeOut()) {
            MenuScreen(model) { menuOpen = false }
        }
    }
}

@Composable
private fun TopBar(entry: Entry?, onMenu: () -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .background(Brush.verticalGradient(listOf(Color(0xAA000000), Color.Transparent)))
            .padding(start = 20.dp, top = 28.dp, end = 16.dp, bottom = 16.dp),
        Arrangement.SpaceBetween, Alignment.CenterVertically,
    ) {
        Column {
            if (entry != null) {
                Text(DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(entry.items.first().date)))
                val count = if (entry.isCluster) "${entry.items.size} similar, " else ""
                Text(count + formatSize(entry.size), color = Color(0xFFDDDDDD), fontSize = 14.sp)
            }
        }
        IconButton(R.drawable.ic_menu, "Menu", onClick = onMenu)
    }
}

@Composable
fun IconButton(icon: Int, label: String, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        Modifier.size(48.dp).alpha(if (enabled) 1f else 0.35f).clip(CircleShape)
            .background(Color(0x88000000))
            .clickable(enabled, onClickLabel = label, role = Role.Button, onClick = onClick),
        Alignment.Center,
    ) { Image(painterResource(icon), label) }
}

@Composable
private fun Label(text: String, modifier: Modifier) = Text(
    text,
    modifier.background(Color(0xBB000000), RoundedCornerShape(20.dp)).padding(horizontal = 16.dp, vertical = 8.dp),
)

@Composable
private fun Scrubber(player: VideoPlayer) {
    var value by remember { mutableFloatStateOf(0f) }
    var dragging by remember { mutableStateOf(false) }
    LaunchedEffect(player) {
        while (true) {
            if (!dragging && player.duration > 0) value = player.position / player.duration.toFloat()
            delay(100)
        }
    }
    Slider(
        value = value.coerceIn(0f, 1f),
        onValueChange = {
            dragging = true
            value = it
            player.seek((it * player.duration).toLong())
        },
        onValueChangeFinished = { dragging = false },
        modifier = Modifier.semantics { contentDescription = "Video position" },
    )
}

// Card contents

/** The next entry, waiting underneath the current card. */
@Composable
private fun Preview(model: FeedModel, entry: Entry) {
    if (entry.isCluster) Cluster(model, entry) {} else Picture(model, entry.items.first())
}

@OptIn(ExperimentalCoroutinesApi::class)
@Composable
private fun Picture(model: FeedModel, item: Media, modifier: Modifier = Modifier.fillMaxSize()) {
    val loading = remember(item) { model.picture(item) }
    // Starts with the finished picture when there is one, so cards don't flash.
    val ready = remember(loading) { loading.takeIf { it.isCompleted && !it.isCancelled }?.getCompleted() }
    val state by produceState<Pair<Boolean, Bitmap?>>((ready != null) to ready, loading) {
        value = true to loading.await()
    }
    val (done, bitmap) = state
    Box(modifier, Alignment.Center) {
        when {
            bitmap != null -> Image(bitmap.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
            done -> Text("No preview for this file", color = Color.Gray)
        }
    }
}

@Composable
private fun Video(model: FeedModel, item: Media, player: VideoPlayer) {
    Box(Modifier.fillMaxSize(), Alignment.Center) {
        if (!player.visible) Picture(model, item)
        val shape = if (player.ratio > 0) Modifier.aspectRatio(player.ratio) else Modifier.fillMaxSize()
        AndroidView(
            factory = { TextureView(it).also(player::show) },
            onRelease = player::hide,
            modifier = shape.alpha(if (player.visible) 1f else 0f),
        )
    }
}

@Composable
private fun Cluster(model: FeedModel, entry: Entry, onConfirm: (Set<Long>) -> Unit) {
    val look by produceState<ClusterLook?>(null) { value = model.clusterLook(entry).await() }
    var chosen by remember { mutableStateOf<Set<Long>?>(null) }
    var shown by remember { mutableStateOf<Long?>(null) }
    val kept = chosen ?: setOfNotNull(look?.best)
    val front = entry.items.firstOrNull { it.id == (shown ?: look?.best) }

    Column(
        Modifier.fillMaxSize().padding(start = 16.dp, top = 100.dp, end = 16.dp, bottom = 88.dp),
        Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (front != null) key(front.id) { Picture(model, front) }
        }
        for (row in entry.items.chunked(6)) {
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)) {
                for (item in row) {
                    val on = item.id in kept
                    val corner = RoundedCornerShape(6.dp)
                    val number = entry.items.indexOf(item) + 1
                    Box(
                        Modifier.weight(1f, fill = false).widthIn(max = 56.dp).aspectRatio(0.75f).clip(corner)
                            .border(2.dp, if (on) KeepColor else Color.Transparent, corner)
                            .semantics { contentDescription = "Keep shot $number"; selected = on }
                            .clickable(look != null) {
                                chosen = if (on) kept - item.id else kept + item.id
                                shown = item.id
                            }
                    ) {
                        look?.pictures?.get(item.id)?.let {
                            Image(it.asImageBitmap(), null, Modifier.fillMaxSize().alpha(if (on) 1f else 0.45f), contentScale = ContentScale.Crop)
                        }
                    }
                }
            }
        }
        val gone = entry.items.size - kept.size
        Button({ onConfirm(kept) }, Modifier.fillMaxWidth().height(48.dp), enabled = look != null) {
            Text(when {
                look == null -> "Finding the sharpest shot"
                gone == 0 -> "Keep all ${kept.size}"
                kept.isEmpty() -> "Remove all $gone"
                else -> "Keep ${kept.size}, remove $gone"
            })
        }
    }
}

@Composable
private fun Done(model: FeedModel) = Column(
    Modifier.fillMaxSize().padding(32.dp), Arrangement.Center, Alignment.CenterHorizontally,
) {
    if (model.hasSkipped) {
        Text("That's everything except what you skipped.", textAlign = TextAlign.Center)
        Spacer(Modifier.height(16.dp))
        Button(model::startNewSession) { Text("Start a new session") }
    } else {
        Text("Nothing left to review here.", textAlign = TextAlign.Center)
    }
}
