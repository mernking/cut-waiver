package com.example

import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.example.ui.navigation.GradenNavHost
import com.example.ui.theme.GradenTheme
import java.io.File

data class SharedMediaRequest(
    val id: Long,
    val uris: List<Uri>
)

class MainActivity : ComponentActivity() {
    private var pendingSharedMedia by mutableStateOf<SharedMediaRequest?>(null)
    private var nextShareRequestId by mutableLongStateOf(1L)

    @OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        com.example.engine.SrtParserAndFontEngine.init(this)
        handleIncomingMediaIntent(intent)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                } else {
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                }
            }
        }
        WindowCompat.getInsetsController(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.statusBars())
        }
        setContent {
            val windowSizeClass = calculateWindowSizeClass(this)
            GradenTheme {
                GradenNavHost(
                    widthSizeClass = windowSizeClass.widthSizeClass,
                    sharedMediaRequest = pendingSharedMedia,
                    onConsumeSharedMedia = { pendingSharedMedia = null }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingMediaIntent(intent)
    }

    private fun handleIncomingMediaIntent(incoming: Intent?) {
        val uris = extractSharedMediaUris(incoming)
        if (uris.isEmpty()) return
        pendingSharedMedia = SharedMediaRequest(
            id = nextShareRequestId++,
            uris = uris
        )
        // Clear the consumed action/data so rotation or activity recreation won't re-import.
        incoming?.let {
            it.action = Intent.ACTION_MAIN
            it.data = null
            it.clipData = null
            it.removeExtra(Intent.EXTRA_STREAM)
        }
    }

    private fun extractSharedMediaUris(incoming: Intent?): List<Uri> {
        if (incoming == null) return emptyList()
        val action = incoming.action ?: return emptyList()
        if (action != Intent.ACTION_SEND &&
            action != Intent.ACTION_SEND_MULTIPLE &&
            action != Intent.ACTION_VIEW
        ) {
            return emptyList()
        }
        val candidates = LinkedHashSet<Uri>()
        when (action) {
            Intent.ACTION_SEND -> {
                val streamUri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    incoming.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    incoming.getParcelableExtra(Intent.EXTRA_STREAM)
                }
                if (streamUri != null) candidates.add(streamUri)
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                val streams = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    incoming.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    incoming.getParcelableArrayListExtra(Intent.EXTRA_STREAM)
                }
                streams?.forEach { if (it != null) candidates.add(it) }
            }
            Intent.ACTION_VIEW -> {
                incoming.data?.let { candidates.add(it) }
            }
        }
        incoming.clipData?.let { clip ->
            for (i in 0 until clip.itemCount) {
                clip.getItemAt(i)?.uri?.let { candidates.add(it) }
            }
        }
        val privateDirs = listOfNotNull(
            filesDir,
            cacheDir,
            applicationInfo.dataDir?.let { File(it) }
        )
        return candidates.filter { uri ->
            isSafeExternalMediaUri(uri, privateDirs) && hasAllowedMediaMimeOrExtension(uri, incoming.type)
        }
    }

    private fun hasAllowedMediaMimeOrExtension(uri: Uri, intentMime: String?): Boolean {
        val resolvedMime = runCatching { contentResolver.getType(uri) }.getOrNull() ?: intentMime
        if (!resolvedMime.isNullOrBlank() && resolvedMime != "*/*") {
            val lower = resolvedMime.lowercase()
            return lower.startsWith("image/") || lower.startsWith("video/") || lower.startsWith("audio/")
        }
        val ext = uri.lastPathSegment?.substringAfterLast('.', "")?.lowercase().orEmpty()
        return ext in ALLOWED_MEDIA_EXTENSIONS
    }

    companion object {
        private val ALLOWED_MEDIA_EXTENSIONS = setOf(
            "jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "heif",
            "mp4", "mov", "mkv", "webm", "3gp", "avi", "m4v",
            "mp3", "m4a", "wav", "aac", "ogg", "flac", "opus"
        )

        /**
         * Rejects non-file/content schemes and any file:// URI pointing inside Cweaver's own
         * private app directories so untrusted intents cannot read internal app data.
         */
        internal fun isSafeExternalMediaUri(uri: Uri, privateDirs: List<File>): Boolean {
            val scheme = uri.scheme?.lowercase() ?: return false
            return when (scheme) {
                "content" -> true
                "file" -> {
                    val path = uri.path ?: return false
                    val target = runCatching { File(path).canonicalPath }.getOrNull() ?: return false
                    privateDirs.none { dir ->
                        val canonicalDir = runCatching { dir.canonicalPath }.getOrNull() ?: return@none false
                        target == canonicalDir || target.startsWith(canonicalDir + File.separator)
                    }
                }
                else -> false
            }
        }
    }
}
