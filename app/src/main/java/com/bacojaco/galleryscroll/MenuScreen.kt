package com.bacojaco.galleryscroll

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

private val Quiet = Color(0xFF9A9A9A)
private val Line = Color(0xFF2A2A2A)

@Composable
fun MenuScreen(model: FeedModel, onClose: () -> Unit) {
    // Counts change with the trash and the queue, so either one refreshes them.
    val stats = remember(model.queue, model.trashVersion) { model.stats() }
    Column(
        Modifier.fillMaxSize().background(Color.Black)
            .clickable(interactionSource = null, indication = null) {} // keeps taps from reaching the feed
            .verticalScroll(rememberScrollState())
            .padding(start = 24.dp, top = 28.dp, end = 24.dp, bottom = 40.dp)
    ) {
        Box(Modifier.align(Alignment.End)) { IconButton(R.drawable.ic_close, "Close menu", onClick = onClose) }

        Text(formatSize(stats.saved), fontSize = 56.sp, lineHeight = 64.sp, fontWeight = FontWeight.Light)
        val items = if (stats.removed == 1) "1 item" else "%,d items".format(stats.removed)
        val photos = if (stats.morePhotos == 1L) "1 more photo" else "%,d more photos".format(stats.morePhotos)
        Text(
            when {
                stats.removed == 0 -> "saved so far. Remove something to get started."
                stats.morePhotos == 0L -> "saved by removing $items."
                else -> "saved by removing $items. That's room for about $photos."
            },
            Modifier.padding(bottom = 24.dp), color = Quiet,
        )

        val total = stats.reviewed + stats.left
        val share = if (total == 0) 0f else stats.reviewed / total.toFloat()
        Line("Gallery reviewed", "${(share * 100).toInt()}%, ${"%,d".format(stats.left)} to go")
        Box(Modifier.padding(bottom = 8.dp).fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)).background(Line)) {
            Box(Modifier.fillMaxWidth(share).height(4.dp).background(Color.White))
        }
        for ((kind, label) in listOf(Kind.PHOTO to "Photos kept", Kind.VIDEO to "Videos kept", Kind.SCREENSHOT to "Screenshots kept")) {
            Line(label, stats.keepRates[kind]?.let { "${(it * 100).roundToInt()}%" } ?: "None yet")
        }

        Heading("Order")
        Choices(listOf(Order.SHUFFLE to "Shuffle", Order.BIGGEST to "Biggest first"), model.order, model::chooseOrder)
        Heading("Show")
        Choices(
            listOf(null to "Everything", Kind.PHOTO to "Photos", Kind.VIDEO to "Videos", Kind.SCREENSHOT to "Screenshots"),
            model.filter, model::chooseFilter,
        )
        Heading("Settings")
        Row(
            Modifier.fillMaxWidth().toggleable(model.vibrate, role = Role.Switch, onValueChange = model::chooseVibrate),
            Arrangement.SpaceBetween, Alignment.CenterVertically,
        ) {
            Text("Vibrate on swipe")
            Switch(model.vibrate, null)
        }
        OutlinedButton(model::resetKept, Modifier.fillMaxWidth().padding(top = 16.dp), enabled = stats.kept > 0) {
            Text(if (stats.kept > 0) "Show %,d kept again".format(stats.kept) else "No kept items to reset")
        }
    }
}

@Composable
private fun Line(label: String, value: String) =
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), Arrangement.SpaceBetween) { Text(label); Text(value) }

@Composable
private fun Heading(text: String) =
    Text(text, Modifier.padding(top = 24.dp, bottom = 10.dp), color = Quiet, fontSize = 14.sp, fontWeight = FontWeight.Medium)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> Choices(options: List<Pair<T, String>>, current: T, onChoose: (T) -> Unit) =
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for ((value, label) in options) {
            val on = value == current
            val shape = RoundedCornerShape(24.dp)
            Text(
                label,
                Modifier.clip(shape).border(1.dp, if (on) Color.White else Line, shape)
                    .background(if (on) Color.White else Color.Black)
                    .selectable(on, role = Role.RadioButton) { onChoose(value) }
                    .padding(horizontal = 18.dp, vertical = 12.dp),
                color = if (on) Color.Black else Color.White,
            )
        }
    }
