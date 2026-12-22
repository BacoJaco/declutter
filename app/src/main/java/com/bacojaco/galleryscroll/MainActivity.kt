package com.bacojaco.galleryscroll

import android.Manifest.permission.READ_MEDIA_IMAGES
import android.Manifest.permission.READ_MEDIA_VIDEO
import android.content.Intent
import android.content.pm.PackageManager.PERMISSION_GRANTED
import android.media.AudioManager
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions
import androidx.activity.viewModels
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

class MainActivity : ComponentActivity() {
    private val model: FeedModel by viewModels()
    private var canRead by mutableStateOf(false)
    private var canManage by mutableStateOf(false)
    private var skippedManage by mutableStateOf(false)
    private var inFront by mutableStateOf(false)

    private val askToRead = registerForActivityResult(RequestMultiplePermissions()) {
        checkAccess()
        // Android stops showing its question after two refusals, so go to settings instead.
        if (!canRead && !shouldShowRequestPermissionRationale(READ_MEDIA_IMAGES)) {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, appUri))
        }
    }

    private val appUri get() = Uri.fromParts("package", packageName, null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(SystemBarStyle.dark(0), SystemBarStyle.dark(0))
        WindowCompat.getInsetsController(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
        volumeControlStream = AudioManager.STREAM_MUSIC
        skippedManage = getPreferences(MODE_PRIVATE).getBoolean("skippedManage", false)

        setContent {
            MaterialTheme(darkColorScheme(
                primary = Color.White, onPrimary = Color.Black,
                background = Color.Black, surface = Color.Black, onSurface = Color.White,
            )) {
                Surface {
                    when {
                        !canRead -> SetupScreen(
                            "Let's see your gallery",
                            "Choose \"Allow all\" so every photo and video can show up. Nothing leaves your phone.",
                            "Allow access",
                            { askToRead.launch(arrayOf(READ_MEDIA_IMAGES, READ_MEDIA_VIDEO)) },
                        )
                        !canManage && !skippedManage -> SetupScreen(
                            "Skip the popups",
                            "Turn on media management so a left swipe goes straight to the trash. " +
                                "Without it, Android asks you to confirm removals.",
                            "Open settings",
                            { startActivity(Intent(Settings.ACTION_REQUEST_MANAGE_MEDIA, appUri)) },
                            {
                                skippedManage = true
                                getPreferences(MODE_PRIVATE).edit().putBoolean("skippedManage", true).apply()
                            },
                        )
                        else -> FeedScreen(model, inFront)
                    }
                }
            }
        }
    }

    private fun checkAccess() {
        val couldRead = canRead
        canRead = listOf(READ_MEDIA_IMAGES, READ_MEDIA_VIDEO).all { checkSelfPermission(it) == PERMISSION_GRANTED }
        canManage = MediaStore.canManageMedia(this)
        if (canRead && !couldRead) model.onStart()
    }

    override fun onStart() {
        super.onStart()
        val couldRead = canRead
        checkAccess()
        if (couldRead && canRead) model.onStart()
        inFront = true
    }

    override fun onStop() {
        super.onStop()
        inFront = false
        model.onStop()
    }
}
