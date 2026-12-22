package com.bacojaco.galleryscroll

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** One permission step, shown before the feed the first time. */
@Composable
fun SetupScreen(title: String, reason: String, action: String, onAction: () -> Unit, onSkip: (() -> Unit)? = null) =
    Column(Modifier.fillMaxSize().padding(32.dp), Arrangement.spacedBy(16.dp, androidx.compose.ui.Alignment.Bottom)) {
        Text(title, fontSize = 32.sp, lineHeight = 38.sp)
        Text(reason, Modifier.padding(bottom = 16.dp), color = Color(0xFFBBBBBB))
        Button(onAction, Modifier.fillMaxWidth().height(52.dp)) { Text(action) }
        if (onSkip != null) TextButton(onSkip, Modifier.fillMaxWidth()) { Text("Not now") }
    }
