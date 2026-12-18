package com.ntuser.m3ustudio

import android.app.Activity
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.net.Uri
import android.os.Bundle
import android.os.Build
import android.content.pm.PackageManager
import android.provider.OpenableColumns
import android.view.View
import android.view.KeyEvent
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.animateColorAsState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusable
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.IntOffset
import kotlin.math.roundToInt
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Folder
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import coil.compose.AsyncImage
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.view.WindowInsetsCompat
import androidx.documentfile.provider.DocumentFile
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.C
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import java.util.UUID
import java.net.HttpURLConnection
import java.net.URL


private fun Modifier.searchDpadNavigation(focusManager: FocusManager): Modifier =
    this.onPreviewKeyEvent { event ->
        if (event.type != KeyEventType.KeyDown) false
        else {
            val direction = when (event.key) {
                Key.DirectionUp -> FocusDirection.Up
                Key.DirectionDown -> FocusDirection.Down
                Key.DirectionLeft -> FocusDirection.Left
                Key.DirectionRight -> FocusDirection.Right
                else -> null
            }
            if (direction == null) false
            else {
                val moved = focusManager.moveFocus(direction)
                if (!moved) focusManager.clearFocus(force = true)
                true
            }
        }
    }

private val channelQualityRegex = Regex("""(?i)(?<![A-Z0-9])(4K|8K|UHD|FHD|FULL\s*HD|1080P|1080I|HD|720P|576P|SD|480P|HEVC|H\.?265)(?![A-Z0-9])""")

private fun channelNameParts(rawName: String): Pair<String, String> {
    val match = channelQualityRegex.find(rawName) ?: return rawName.trim() to ""
    val quality = match.value.uppercase().replace(Regex("""\s+"""), " ")
    val clean = (rawName.substring(0, match.range.first) + " " +
        rawName.substring(match.range.last + 1))
        .replace(Regex("""[\[\](){}|•_-]+"""), " ")
        .replace(Regex("""\s{2,}"""), " ")
        .trim(' ', '-', '_', '|', '•')
    return (clean.ifBlank { rawName.trim() }) to quality
}

private fun assignChannelNumbers(input: List<M3uChannel>): List<M3uChannel> {
    // Semua kategori menggunakan penomboran turutan tersendiri bermula 1.
    // Susunan asal senarai dikekalkan; nombor nama saluran dan nombor lama diabaikan.
    val counters = mutableMapOf<String, Int>()
    return input.map { channel ->
        val category = M3uCategory.normalizeCategory(channel.category)
            .ifBlank { "Uncategorized" }
        val number = (counters[category] ?: 0) + 1
        counters[category] = number
        if (channel.channelNumber == number) channel
        else channel.copy(channelNumber = number)
    }
}

class MainActivity : ComponentActivity() {
    var remoteKeyHandler: ((KeyEvent) -> Boolean)? = null
    private var mediaControllerFuture: com.google.common.util.concurrent.ListenableFuture<androidx.media3.session.MediaController>? = null

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (remoteKeyHandler?.invoke(event) == true) return true
        return super.dispatchKeyEvent(event)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Benarkan kandungan landskap menggunakan ruang cutout/notch kamera.
        androidx.core.view.WindowCompat.setDecorFitsSystemWindows(window, false)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode =
                    android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }

        if (
            Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(
                arrayOf(android.Manifest.permission.POST_NOTIFICATIONS),
                1001
            )
        }
        val sessionToken = androidx.media3.session.SessionToken(
            this,
            android.content.ComponentName(this, M3uPlaybackService::class.java)
        )
        val controllerFuture = androidx.media3.session.MediaController.Builder(
            this,
            sessionToken
        ).buildAsync()
        mediaControllerFuture = controllerFuture
        controllerFuture.addListener(
            {
                try {
                    controllerFuture.get()
                } catch (_: Exception) {
                    // Sambungan media akan dicuba semula apabila aplikasi dibuka semula.
                }
            },
            java.util.concurrent.Executor { command -> runOnUiThread(command) }
        )

        setContent { M3UStudioApp() }
    }

    override fun onStop() {
        super.onStop()
        val features = getSharedPreferences("m3u_studio_features", MODE_PRIVATE)
        if (!features.getBoolean("background_player", true)) {
            M3uPlayer.getPlayer(applicationContext).pause()
        }
    }

    override fun onDestroy() {
        mediaControllerFuture?.let {
            androidx.media3.session.MediaController.releaseFuture(it)
        }
        mediaControllerFuture = null
        super.onDestroy()
    }
}

// =========================================================
// TEMA WARNA
// =========================================================

private val studioThemes = listOf(
    "Dark Ocean",
    "Ocean Blue", "Emerald Green", "Royal Purple",
    "Sunset Orange", "Rose Pink", "Midnight Dark",
    "Ocean Neon", "Emerald Glow", "Royal Neon",
    "Sunset Glow", "Rose Neon", "Midnight Gold",
    "Velvet Studio", "Midnight Cyan", "Graphite Emerald"
)

private fun studioColorScheme(theme: String): ColorScheme {
    return when (theme) {
        "Dark Ocean" -> darkColorScheme(
            primary = Color(0xFF4FC3F7),
            onPrimary = Color(0xFF003544),
            secondary = Color(0xFF26C6DA),
            background = Color(0xFF071722),
            surface = Color(0xFF102633),
            surfaceVariant = Color(0xFF193B4D),
            onBackground = Color(0xFFE5F6FC),
            onSurface = Color(0xFFE5F6FC),
            onSurfaceVariant = Color(0xFFA9C8D5),
            outline = Color(0xFF31596B)
        )

        "Emerald Green" -> lightColorScheme(
            primary = Color(0xFF087F5B), onPrimary = Color.White,
            secondary = Color(0xFF20A779), background = Color(0xFFF1F8F4),
            surface = Color.White, surfaceVariant = Color(0xFFE1F1E8),
            onBackground = Color(0xFF14251D), onSurface = Color(0xFF14251D),
            onSurfaceVariant = Color(0xFF52675C), outline = Color(0xFFC5DCCF)
        )

        "Royal Purple" -> lightColorScheme(
            primary = Color(0xFF7048B8), onPrimary = Color.White,
            secondary = Color(0xFF9B75D1), background = Color(0xFFF7F3FC),
            surface = Color.White, surfaceVariant = Color(0xFFECE3F8),
            onBackground = Color(0xFF241936), onSurface = Color(0xFF241936),
            onSurfaceVariant = Color(0xFF675B78), outline = Color(0xFFD9CBEA)
        )

        "Sunset Orange" -> lightColorScheme(
            primary = Color(0xFFE56B25), onPrimary = Color.White,
            secondary = Color(0xFFFFA14A), background = Color(0xFFFFF6EF),
            surface = Color.White, surfaceVariant = Color(0xFFFFE9D7),
            onBackground = Color(0xFF352014), onSurface = Color(0xFF352014),
            onSurfaceVariant = Color(0xFF79604F), outline = Color(0xFFEBD1BE)
        )

        "Rose Pink" -> lightColorScheme(
            primary = Color(0xFFC04478), onPrimary = Color.White,
            secondary = Color(0xFFE879A5), background = Color(0xFFFFF4F8),
            surface = Color.White, surfaceVariant = Color(0xFFF9E1EB),
            onBackground = Color(0xFF351C28), onSurface = Color(0xFF351C28),
            onSurfaceVariant = Color(0xFF795766), outline = Color(0xFFEACBD9)
        )

        "Midnight Dark" -> darkColorScheme(
            primary = Color(0xFF8AB4F8), onPrimary = Color(0xFF062E6F),
            secondary = Color(0xFF81C995), background = Color(0xFF0E1018),
            surface = Color(0xFF171B27), surfaceVariant = Color(0xFF252B3A),
            onBackground = Color(0xFFE8EAED), onSurface = Color(0xFFE8EAED),
            onSurfaceVariant = Color(0xFFABB4C3), outline = Color(0xFF394253)
        )

        "Ocean Neon" -> darkColorScheme(
            primary = Color(0xFF00C8FF), onPrimary = Color(0xFF002B3A),
            secondary = Color(0xFF00E5C0), background = Color(0xFF06131F),
            surface = Color(0xFF0C2030), surfaceVariant = Color(0xFF15364B),
            onBackground = Color(0xFFE2F7FF), onSurface = Color(0xFFE2F7FF),
            onSurfaceVariant = Color(0xFFA5D1E3), outline = Color(0xFF28536B)
        )

        "Emerald Glow" -> darkColorScheme(
            primary = Color(0xFF35E69A), onPrimary = Color(0xFF003B25),
            secondary = Color(0xFFB2FF59), background = Color(0xFF071710),
            surface = Color(0xFF10271B), surfaceVariant = Color(0xFF1B3C2A),
            onBackground = Color(0xFFE3FFEE), onSurface = Color(0xFFE3FFEE),
            onSurfaceVariant = Color(0xFFA9D5BA), outline = Color(0xFF315C42)
        )

        "Royal Neon" -> darkColorScheme(
            primary = Color(0xFFB58AFF), onPrimary = Color(0xFF30105C),
            secondary = Color(0xFFEA80FC), background = Color(0xFF130A20),
            surface = Color(0xFF211333), surfaceVariant = Color(0xFF35204D),
            onBackground = Color(0xFFF5E9FF), onSurface = Color(0xFFF5E9FF),
            onSurfaceVariant = Color(0xFFD0B8E8), outline = Color(0xFF573B70)
        )

        "Sunset Glow" -> darkColorScheme(
            primary = Color(0xFFFF9B54), onPrimary = Color(0xFF542000),
            secondary = Color(0xFFFFD166), background = Color(0xFF1D100B),
            surface = Color(0xFF2B1A12), surfaceVariant = Color(0xFF45291C),
            onBackground = Color(0xFFFFEFE4), onSurface = Color(0xFFFFEFE4),
            onSurfaceVariant = Color(0xFFE2BDA5), outline = Color(0xFF70452F)
        )

        "Rose Neon" -> darkColorScheme(
            primary = Color(0xFFFF70B5), onPrimary = Color(0xFF57002D),
            secondary = Color(0xFFFFA1D0), background = Color(0xFF1D0B17),
            surface = Color(0xFF2B1423), surfaceVariant = Color(0xFF462039),
            onBackground = Color(0xFFFFEAF4), onSurface = Color(0xFFFFEAF4),
            onSurfaceVariant = Color(0xFFE8BBD2), outline = Color(0xFF70405C)
        )

        "Midnight Gold" -> darkColorScheme(
            primary = Color(0xFFFFD166), onPrimary = Color(0xFF493400),
            secondary = Color(0xFFFFA000), background = Color(0xFF12110C),
            surface = Color(0xFF211E15), surfaceVariant = Color(0xFF393222),
            onBackground = Color(0xFFFFF6D9), onSurface = Color(0xFFFFF6D9),
            onSurfaceVariant = Color(0xFFD9C99C), outline = Color(0xFF625333)
        )

        "Velvet Studio" -> darkColorScheme(
            primary = Color(0xFFA855F7), onPrimary = Color(0xFF240B3A),
            primaryContainer = Color(0xFF9333EA), onPrimaryContainer = Color(0xFFE9D5FF),
            secondary = Color(0xFF9333EA), onSecondary = Color(0xFFE9D5FF),
            secondaryContainer = Color(0xFFA855F7), onSecondaryContainer = Color(0xFF1B0B2B),
            background = Color(0xFF0C0814), surface = Color(0xFF171026),
            surfaceVariant = Color(0xFF2B1F42),
            onBackground = Color(0xFFF3E8FF), onSurface = Color(0xFFF3E8FF),
            onSurfaceVariant = Color(0xFFC4B5D8), outline = Color(0xFF2B1F42),
            error = Color(0xFFF87171), onError = Color(0xFF2B0B0B)
        )

        "Midnight Cyan" -> darkColorScheme(
            primary = Color(0xFF22D3EE), onPrimary = Color(0xFF00313A),
            primaryContainer = Color(0xFF06B6D4), onPrimaryContainer = Color(0xFFE0FCFF),
            secondary = Color(0xFF06B6D4), onSecondary = Color(0xFF002F38),
            secondaryContainer = Color(0xFF164E63), onSecondaryContainer = Color(0xFFCFFAFE),
            background = Color(0xFF090D16), surface = Color(0xFF111827),
            surfaceVariant = Color(0xFF1F2937),
            onBackground = Color(0xFFE5F7FA), onSurface = Color(0xFFE5F7FA),
            onSurfaceVariant = Color(0xFFCBD5E1), outline = Color(0xFF1F2937),
            error = Color(0xFFF87171), onError = Color(0xFF3B0A0A)
        )

        "Graphite Emerald" -> darkColorScheme(
            primary = Color(0xFF34D399), onPrimary = Color(0xFF003B2B),
            primaryContainer = Color(0xFF10B981), onPrimaryContainer = Color(0xFFD1FAE5),
            secondary = Color(0xFF10B981), onSecondary = Color(0xFF003B2B),
            secondaryContainer = Color(0xFF064E3B), onSecondaryContainer = Color(0xFFD1FAE5),
            background = Color(0xFF0A0F0D), surface = Color(0xFF121B17),
            surfaceVariant = Color(0xFF21312A),
            onBackground = Color(0xFFE6F5EC), onSurface = Color(0xFFE6F5EC),
            onSurfaceVariant = Color(0xFFB7CFC1), outline = Color(0xFF21312A),
            error = Color(0xFFFB7185), onError = Color(0xFF3B0714)
        )

        else -> lightColorScheme(
            primary = Color(0xFF1769C2), onPrimary = Color.White,
            secondary = Color(0xFF00A6A6), background = Color(0xFFF1F6FC),
            surface = Color.White, surfaceVariant = Color(0xFFE1ECF8),
            onBackground = Color(0xFF172638), onSurface = Color(0xFF172638),
            onSurfaceVariant = Color(0xFF586B80), outline = Color(0xFFC8D8E8)
        )
    }
}

private fun themePreviewColor(theme: String): Color = when (theme) {
    "Dark Ocean" -> Color(0xFF102633)
    "Emerald Green" -> Color(0xFF087F5B)
    "Royal Purple" -> Color(0xFF7048B8)
    "Sunset Orange" -> Color(0xFFE56B25)
    "Rose Pink" -> Color(0xFFC04478)
    "Midnight Dark" -> Color(0xFF252B3A)
    "Ocean Neon" -> Color(0xFF00C8FF)
    "Emerald Glow" -> Color(0xFF35E69A)
    "Royal Neon" -> Color(0xFFB58AFF)
    "Sunset Glow" -> Color(0xFFFF9B54)
    "Rose Neon" -> Color(0xFFFF70B5)
    "Midnight Gold" -> Color(0xFFFFD166)
    "Velvet Studio" -> Color(0xFFA855F7)
    "Midnight Cyan" -> Color(0xFF22D3EE)
    "Graphite Emerald" -> Color(0xFF34D399)
    else -> Color(0xFF1769C2)
}

private fun redactStreamUrl(rawUrl: String?): String {
    if (rawUrl.isNullOrBlank()) return "-"
    return try {
        val uri = Uri.parse(rawUrl)
        Uri.Builder()
            .scheme(uri.scheme)
            .encodedAuthority(buildString {
                append(uri.host ?: "")
                if (uri.port != -1) {
                    append(":")
                    append(uri.port)
                }
            })
            .encodedPath(uri.encodedPath)
            .build()
            .toString()
    } catch (_: Exception) {
        "[URL disamarkan]"
    }
}

private fun parseHeaderText(text: String): Map<String, String> =
    text.lines().mapNotNull { line ->
        val separator = line.indexOf(":")
        if (separator <= 0) null else {
            val name = line.substring(0, separator).trim()
            val value = line.substring(separator + 1).trim()
            if (name.isBlank()) null else name to value
        }
    }.toMap()

private fun findActivity(context: android.content.Context): Activity? {
    var current = context
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return current as? Activity
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun M3UStudioApp() {
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val searchFocusManager = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    val activity = remember(context) { findActivity(context) }
    val configuration = LocalConfiguration.current
    val isLandscape =
        configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    // Android TV biasanya mempunyai sumber memori dan keupayaan decoder yang lebih terhad.
    val isAndroidTv = remember(context) {
        context.packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
    }

    val themePrefs = remember {
        context.getSharedPreferences(
            "m3u_studio_theme",
            android.content.Context.MODE_PRIVATE
        )
    }

    var selectedTheme by remember {
        mutableStateOf(
            themePrefs.getString("selected_theme", "Dark Ocean") ?: "Dark Ocean"
        )
    }
    val featurePrefs = remember {
        context.getSharedPreferences("m3u_studio_features", android.content.Context.MODE_PRIVATE)
    }
    var showLiveDeadButton by remember { mutableStateOf(featurePrefs.getBoolean("show_live_dead", true)) }
    var showStreamType by remember { mutableStateOf(featurePrefs.getBoolean("show_stream_type", true)) }
    var showCheckButton by remember { mutableStateOf(featurePrefs.getBoolean("show_check", true)) }
    var showEditButton by remember { mutableStateOf(featurePrefs.getBoolean("show_edit", true)) }
    var backgroundPlayerEnabled by remember { mutableStateOf(featurePrefs.getBoolean("background_player", true)) }
    val landscapeModeOptions = listOf(
        "Multi-View", "Rich Center", "Compact Carousel", "Social & Chat Focus", "Stats & Teletext HUD"
    )
    var selectedLandscapeMode by remember {
        mutableStateOf(
            featurePrefs.getString("landscape_mode", "Rich Center")
                ?.takeIf { it in landscapeModeOptions } ?: "Rich Center"
        )
    }
    val landscapeListWeight = when (selectedLandscapeMode) {
        "Cinema Mode" -> 0.22f
        "Dashboard Mode" -> 0.36f
        "Channel Focus" -> 0.58f
        "Minimal Floating" -> 0.20f
        else -> 0.32f
    }

    val categoryPrefs = remember {
        context.getSharedPreferences("m3u_studio_category_order", android.content.Context.MODE_PRIVATE)
    }
    var categoryOrderMode by remember {
        mutableStateOf(categoryPrefs.getString("order_mode", "A-Z") ?: "A-Z")
    }
    var manualCategoryOrder by remember {
        mutableStateOf(categoryPrefs.getString("manual_order", "").orEmpty()
            .split("\n").filter { it.isNotBlank() })
    }
    var showCategoryOrderDialog by remember { mutableStateOf(false) }
    var showCategoryVisibilityDialog by remember { mutableStateOf(false) }
    var hiddenPlayerCategories by remember {
        mutableStateOf(categoryPrefs.getString("hidden_player_categories", "").orEmpty()
            .split("\n").filter { it.isNotBlank() }.toSet())
    }

    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var showLandscapeMenu by rememberSaveable { mutableStateOf(true) }
    var showExitConfirmation by remember { mutableStateOf(false) }
    var showTrackDialog by remember { mutableStateOf(false) }
    var trackDialogType by remember { mutableIntStateOf(C.TRACK_TYPE_TEXT) }
    var trackDialogTitle by remember { mutableStateOf("Pilih Subtitle") }
    var isFullscreen by rememberSaveable { mutableStateOf(false) }
    var previousOrientation by rememberSaveable {
        mutableIntStateOf(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED)
    }
    var previousSystemUi by rememberSaveable { mutableIntStateOf(0) }
    var previousStatusBarColor by rememberSaveable { mutableIntStateOf(android.graphics.Color.BLACK) }

    LaunchedEffect(selectedTheme) {
        themePrefs.edit().putString("selected_theme", selectedTheme).apply()
    }
    LaunchedEffect(showLiveDeadButton, showStreamType, showCheckButton, showEditButton, backgroundPlayerEnabled) {
        featurePrefs.edit()
            .putBoolean("show_live_dead", showLiveDeadButton)
            .putBoolean("show_stream_type", showStreamType)
            .putBoolean("show_check", showCheckButton)
            .putBoolean("show_edit", showEditButton)
            .putBoolean("background_player", backgroundPlayerEnabled)
            .apply()
    }
    LaunchedEffect(selectedLandscapeMode) {
        featurePrefs.edit().putString("landscape_mode", selectedLandscapeMode).apply()
    }

    LaunchedEffect(isFullscreen) {
        val window = activity?.window
        val decor = window?.decorView
        if (isFullscreen) {
            previousOrientation = activity?.requestedOrientation
                ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            previousSystemUi = decor?.systemUiVisibility ?: 0
            previousStatusBarColor = window?.statusBarColor
                ?: android.graphics.Color.BLACK
            window?.statusBarColor = android.graphics.Color.BLACK
            activity?.requestedOrientation =
                ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
            decor?.systemUiVisibility = (
                View.SYSTEM_UI_FLAG_FULLSCREEN or
                    View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                    View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
                    View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                    View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                    View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                )
        } else {
            activity?.requestedOrientation = previousOrientation
            window?.statusBarColor = previousStatusBarColor
            decor?.systemUiVisibility = previousSystemUi
        }
    }

    // STATUS BAR: SEMBUNYI DALAM LANDSKAP SAHAJA
    SideEffect {
        activity?.window?.let { window ->
            val controller = WindowInsetsControllerCompat(
                window,
                window.decorView
            )

            if (isLandscape && !isFullscreen) {
                controller.hide(WindowInsetsCompat.Type.statusBars())
                controller.systemBarsBehavior =
                    WindowInsetsControllerCompat
                        .BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            } else if (!isFullscreen) {
                controller.show(WindowInsetsCompat.Type.statusBars())
            }
        }
    }


    BackHandler(enabled = true) {
        when {
            isFullscreen -> {
                // Back pertama dari fullscreen kembali ke mod paparan saluran.
                isFullscreen = false
                showLandscapeMenu = true
                selectedTab = 0
            }
            isLandscape && selectedTab != 0 -> {
                // Dari Playlist atau Settings, kembali ke paparan Player.
                selectedTab = 0
                showLandscapeMenu = true
            }
            isLandscape -> {
                // Dalam landskap, Back hanya bertukar antara paparan saluran
                // dan fullscreen. Keluar aplikasi melalui butang EXIT sahaja.
                selectedTab = 0
                showLandscapeMenu = true
                isFullscreen = true
            }
            else -> showExitConfirmation = true
        }
    }

    var showAddDialog by remember { mutableStateOf(false) }
    var editingChannel by remember { mutableStateOf<M3uChannel?>(null) }

    var channels by remember {
        mutableStateOf<List<M3uChannel>>(emptyList())
    }
    var importedPlaylists by remember {
        mutableStateOf<List<M3uImportedPlaylist>>(emptyList())
    }
    var isInitialDataLoading by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) {
        val startupData = withContext(Dispatchers.IO) {
            val loadedChannels = M3uStorage.load(context)
            M3uStorage.initializeTracking(context, loadedChannels)
            val loadedPlaylists = M3uStorage.loadPlaylists(context)
            M3uStorage.reconcileManualChannels(context, loadedPlaylists)
            loadedChannels to loadedPlaylists
        }
        val loadedChannels = startupData.first
        val numberedChannels = assignChannelNumbers(loadedChannels)
        channels = numberedChannels
        importedPlaylists = startupData.second
        if (loadedChannels != numberedChannels) {
            withContext(Dispatchers.IO) {
                M3uStorage.save(context, numberedChannels)
            }
        }
        isInitialDataLoading = false
    }
    var isProcessingPlaylist by remember { mutableStateOf(false) }
    var playlistProcessingMessage by remember { mutableStateOf("") }
    var playlistProcessingTitle by remember { mutableStateOf("Sedang Memproses") }
    var isMergingPlaylist by remember { mutableStateOf(false) }

    var showImportSourceDialog by remember { mutableStateOf(false) }
    var importMergeMode by remember { mutableStateOf(false) }
    var importUrl by remember { mutableStateOf("") }
    var driveFolderFiles by remember { mutableStateOf<List<Uri>>(emptyList()) }
    var selectedDriveFiles by remember { mutableStateOf<Set<Uri>>(emptySet()) }

    var selectedPlaylistId by rememberSaveable {
        mutableStateOf<String?>(null)
    }
    var playlistToDelete by remember {
        mutableStateOf<M3uImportedPlaylist?>(null)
    }
    var playlistToRename by remember {
        mutableStateOf<M3uImportedPlaylist?>(null)
    }
    var playlistRenameName by remember { mutableStateOf("") }

    var searchQuery by remember { mutableStateOf("") }
    var debouncedSearchQuery by remember { mutableStateOf("") }
    val navigationPrefs = remember {
        context.getSharedPreferences("m3u_studio_navigation", android.content.Context.MODE_PRIVATE)
    }
    var selectedCategoryFilter by remember {
        mutableStateOf(navigationPrefs.getString("last_selected_category", "Semua") ?: "Semua")
    }
    LaunchedEffect(selectedCategoryFilter) {
        navigationPrefs.edit().putString("last_selected_category", selectedCategoryFilter).apply()
    }
    LaunchedEffect(isInitialDataLoading, channels, selectedCategoryFilter) {
        if (!isInitialDataLoading && selectedCategoryFilter !in listOf("Semua", "Kegemaran", "Terkini")) {
            val categoryStillExists = channels.any { channel ->
                (channel.category.ifBlank { "Uncategorized" })
                    .equals(selectedCategoryFilter, ignoreCase = true)
            }
            if (!categoryStillExists) selectedCategoryFilter = "Semua"
        }
    }
    var channelSearch by remember { mutableStateOf("") }
    var debouncedChannelSearch by remember { mutableStateOf("") }
    var showChannelSearch by remember { mutableStateOf(true) }
    var alternativeMenuChannelId by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(searchQuery) {
        delay(300)
        debouncedSearchQuery = searchQuery.trim()
    }
    LaunchedEffect(channelSearch) {
        delay(300)
        debouncedChannelSearch = channelSearch.trim()
    }
    var showStatusMenu by remember { mutableStateOf(false) }
    var sortMode by remember { mutableStateOf("A-Z") }
    var showSortMenu by remember { mutableStateOf(false) }

    var selectionMode by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf(setOf<String>()) }
    val streamStatusPrefs = remember {
        context.getSharedPreferences("m3u_studio_stream_status", android.content.Context.MODE_PRIVATE)
    }
    var streamStatus by remember {
        mutableStateOf(
            streamStatusPrefs.getStringSet("statuses", emptySet()).orEmpty()
                .mapNotNull { entry ->
                    val parts = entry.split("\t", limit = 2)
                    if (parts.size == 2) parts[0] to parts[1] else null
                }.toMap()
        )
    }
    var showDeadList by remember { mutableStateOf(false) }
    var checkingId by remember { mutableStateOf<String?>(null) }
    var isCheckingAll by remember { mutableStateOf(false) }
    val lastPlayedPrefs = remember {
        context.getSharedPreferences("m3u_studio_playback", android.content.Context.MODE_PRIVATE)
    }
    val favoritePrefs = remember {
        context.getSharedPreferences("m3u_studio_favorites", android.content.Context.MODE_PRIVATE)
    }
    var favoriteChannelIds by remember {
        mutableStateOf(favoritePrefs.getStringSet("channel_ids", emptySet()).orEmpty().toSet())
    }
    var recentChannelIds by remember {
        mutableStateOf(favoritePrefs.getString("recent_ids", "").orEmpty()
            .split("|").filter { it.isNotBlank() }.take(30))
    }
    var playerQuickFilter by remember { mutableStateOf("Semua") }
    var playerSortMode by remember { mutableStateOf("Kategori") }
    fun toggleFavorite(channelId: String) {
        val updated = if (channelId in favoriteChannelIds) favoriteChannelIds - channelId
            else favoriteChannelIds + channelId
        favoriteChannelIds = updated
        favoritePrefs.edit().putStringSet("channel_ids", updated).apply()
        Toast.makeText(context,
            if (channelId in updated) "Ditambah ke Kegemaran" else "Dibuang daripada Kegemaran",
            Toast.LENGTH_SHORT).show()
    }
    var navigationChannelId by remember {
        mutableStateOf(lastPlayedPrefs.getString("last_channel_id", null))
    }
    val playerListState = rememberLazyListState()
    var focusedChannelId by remember { mutableStateOf<String?>(null) }
    val playlistListState = rememberLazyListState()
    var hasRestoredLastChannel by remember { mutableStateOf(false) }
    var playingChannel by remember { mutableStateOf<M3uChannel?>(null) }
    var showPlaylistMiniPlayer by remember { mutableStateOf(false) }
    LaunchedEffect(selectedTab, isLandscape) {
        if (selectedTab != 1) showPlaylistMiniPlayer = false
    }
    var multiViewChannel by remember { mutableStateOf<M3uChannel?>(null) }
    LaunchedEffect(selectedLandscapeMode, selectedTab, isLandscape) {
        if (selectedLandscapeMode != "Multi-View" || selectedTab != 0 || !isLandscape) {
            M3uPlayer.stopMultiView()
            multiViewChannel = null
        }
    }

    // View 2 memainkan saluran selepas saluran utama dalam susunan playlist.
    // Ia bergerak serentak apabila saluran utama bertukar.
    LaunchedEffect(selectedLandscapeMode, selectedTab, isLandscape, playingChannel?.id, channels) {
        if (selectedLandscapeMode == "Multi-View" && selectedTab == 0 && isLandscape) {
            val mainIndex = channels.indexOfFirst { it.id == playingChannel?.id }
            if (mainIndex >= 0 && channels.size > 1) {
                val nextChannel = channels[(mainIndex + 1) % channels.size]
                if (nextChannel.id != multiViewChannel?.id) {
                    multiViewChannel = nextChannel
                    M3uPlayer.playMultiView(context, nextChannel)
                }
            } else if (channels.size <= 1) {
                M3uPlayer.stopMultiView()
                multiViewChannel = null
            }
        }
    }
    var multiViewSearch by remember { mutableStateOf("") }
    var richCenterSearch by remember { mutableStateOf("") }
    var multiViewFilter by remember { mutableStateOf("Semua") }
    var showMultiViewLayoutMenu by remember { mutableStateOf(false) }
    var showPlaybackError by remember { mutableStateOf(false) }
    var showPlayerStatusPopup by remember { mutableStateOf(false) }
    var showPlayerControls by remember { mutableStateOf(true) }
    var showPlayingChannelInfo by remember { mutableStateOf(false) }
    var showLandscapeCategoryMenu by remember { mutableStateOf(false) }
    var playerControlsActivity by remember { mutableIntStateOf(0) }
    var activePlayerView by remember { mutableStateOf<PlayerView?>(null) }
    val fullscreenControlsFocusRequester = remember { FocusRequester() }
    var fullscreenControlsFocused by remember { mutableStateOf(false) }
    var pendingFullscreenFocus by remember { mutableStateOf(false) }
    LaunchedEffect(pendingFullscreenFocus, isFullscreen, showPlayerControls) {
        if (pendingFullscreenFocus && isFullscreen && showPlayerControls) {
            delay(80)
            fullscreenControlsFocusRequester.requestFocus()
            pendingFullscreenFocus = false
        }
    }
    var remoteDigits by remember { mutableStateOf("") }
    var remoteInputVersion by remember { mutableIntStateOf(0) }

    LaunchedEffect(playingChannel?.id) {
        if (playingChannel != null) {
            showPlayerStatusPopup = true
            delay(3500)
            if (M3uPlayer.playbackError.value.isBlank()) {
                showPlayerStatusPopup = false
            }
        } else {
            showPlayerStatusPopup = false
        }
    }

    LaunchedEffect(M3uPlayer.playbackError.value) {
        if (M3uPlayer.playbackError.value.isNotBlank()) {
            showPlayerStatusPopup = true
        }
    }

    DisposableEffect(Unit) {
        onDispose { activePlayerView = null }
    }

    fun updateChannelsState(updated: List<M3uChannel>) {
        val numbered = assignChannelNumbers(updated)
        channels = numbered
        val validIds = numbered.map { it.id }.toSet()
        selectedIds = selectedIds.intersect(validIds)
        streamStatus = streamStatus.filterKeys { it in validIds }
        M3uStorage.save(context, numbered)
    }

    fun saveChannels(updated: List<M3uChannel>) {
        updateChannelsState(updated)
    }

    fun removeLeadingChannelNumbers() {
        val numberPrefix = Regex("""^\s*\d+\s*(?:[-.)|:_]\s*|\s+)""")
        var changedCount = 0
        val updated = channels.map { channel ->
            val cleanedName = channel.name.replaceFirst(numberPrefix, "").trim()
            if (cleanedName != channel.name) {
                changedCount++
                channel.copy(name = cleanedName)
            } else channel
        }
        if (changedCount > 0) {
            updateChannelsState(updated)
            Toast.makeText(
                context,
                "Nombor di hadapan nama dibuang daripada $changedCount saluran",
                Toast.LENGTH_LONG
            ).show()
        } else {
            Toast.makeText(
                context,
                "Tiada nombor di hadapan nama saluran ditemui",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    fun playChannel(channel: M3uChannel) {
        showPlaybackError = false
        showPlayerStatusPopup = true
        playingChannel = channel
        recentChannelIds = (listOf(channel.id) + recentChannelIds.filter { it != channel.id }).take(30)
        favoritePrefs.edit().putString("recent_ids", recentChannelIds.joinToString("|")).apply()
        navigationChannelId = channel.id
        // Kekalkan kedudukan/fokus navigasi pada saluran yang sedang dimainkan
        // dalam semua mod paparan.
        focusedChannelId = channel.id
        lastPlayedPrefs.edit().putString("last_channel_id", channel.id).apply()
        if (backgroundPlayerEnabled) {
            try {
                context.startForegroundService(
                    Intent(context, M3uPlaybackService::class.java)
                )
            } catch (_: Exception) {
                Toast.makeText(context, "Perkhidmatan main latar tidak dapat dimulakan", Toast.LENGTH_SHORT).show()
            }
        }
        M3uPlayer.play(context, channel)

        // Apabila Player 1 memilih saluran dalam Multi-View,
        // terus mulakan View 2 dengan saluran seterusnya dalam playlist.
        if (selectedLandscapeMode == "Multi-View" && selectedTab == 0 && isLandscape) {
            val mainIndex = channels.indexOfFirst { it.id == channel.id }
            if (mainIndex >= 0 && channels.size > 1) {
                val nextChannel = channels[(mainIndex + 1) % channels.size]
                multiViewChannel = nextChannel
                M3uPlayer.playMultiView(context, nextChannel)
            } else {
                M3uPlayer.stopMultiView()
                multiViewChannel = null
            }
        }

        showPlayerControls = true
        playerControlsActivity++
    }

    LaunchedEffect(channels) {
        if (!hasRestoredLastChannel && channels.isNotEmpty()) {
            hasRestoredLastChannel = true
            val lastId = navigationChannelId
            val lastChannel = channels.firstOrNull { it.id == lastId }
            if (lastChannel != null) {
                // Sambung semula saluran terakhir secara automatik pada telefon,
                // termasuk DASH. Android TV kekal menunggu pilihan pengguna.
                if (!isAndroidTv) {
                    playChannel(lastChannel)
                }
            } else if (lastId != null) {
                navigationChannelId = null
                lastPlayedPrefs.edit().remove("last_channel_id").apply()
            }
        }
    }

    LaunchedEffect(playerControlsActivity) {
        showPlayerControls = true
        delay(15_000)
        showPlayerControls = false
    }

    LaunchedEffect(playerControlsActivity, playingChannel?.id) {
        showPlayingChannelInfo = playingChannel != null
        if (playingChannel != null) {
            delay(15_000)
            showPlayingChannelInfo = false
        }
    }

    fun getPlaylistFileName(uri: Uri): String {
        var fileName = ""
        context.contentResolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME),
            null, null, null
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (index >= 0) fileName = cursor.getString(index).orEmpty()
            }
        }
        return fileName.ifBlank { "Playlist M3U" }
    }

    suspend fun processPlaylistContentInternal(
        fileName: String, content: String, mergeMode: Boolean,
        existingChannels: List<M3uChannel>, oldCount: Int
    ) {
        playlistProcessingMessage = "Menganalisis saluran dalam playlist..."
        val imported = withContext(Dispatchers.Default) { M3uParser.parse(content) }
        if (imported.isEmpty()) {
            Toast.makeText(context, "Tiada saluran sah ditemui dalam sumber import", Toast.LENGTH_LONG).show()
            return
        }
        playlistProcessingMessage = "Menyusun dan menggabungkan saluran..."
        val merged = withContext(Dispatchers.Default) {
            M3uMerger.mergeAndOrganize(listOf(existingChannels, imported))
        }
        playlistProcessingMessage = "Menyimpan playlist..."
        val playlists = withContext(Dispatchers.IO) {
            M3uStorage.registerImportedPlaylist(context, fileName, imported, merged)
            M3uStorage.save(context, merged)
            M3uStorage.loadPlaylists(context)
        }
        updateChannelsState(merged)
        importedPlaylists = playlists
        selectedPlaylistId = playlists.lastOrNull()?.id
        selectedCategoryFilter = "Semua"
        searchQuery = ""
        selectionMode = false
        val message = if (mergeMode) "${merged.size - oldCount} saluran baharu berjaya digabungkan"
            else "${imported.size} saluran berjaya diimport"
        Toast.makeText(context, message, Toast.LENGTH_LONG).show()
    }

    fun processPlaylistFiles(uris: List<Uri>, mergeMode: Boolean) {
        if (isProcessingPlaylist || uris.isEmpty()) return
        scope.launch {
            isProcessingPlaylist = true
            isMergingPlaylist = mergeMode
            playlistProcessingTitle = if (mergeMode) "Sedang Merge Playlist" else "Sedang Import Playlist"
            playlistProcessingMessage = "Membaca fail playlist..."
            try {
                val existingChannels = channels.toList()
                val oldCount = existingChannels.size
                val fileDetails = withContext(Dispatchers.IO) {
                    val items = uris.map { uri ->
                        getPlaylistFileName(uri) to M3uFileManager.readFromUri(context, uri)
                    }
                    val label = if (items.size == 1) items.first().first else "Google Drive Folder (${items.size} fail)"
                    label to items.joinToString("\n") { it.second }
                }
                processPlaylistContentInternal(fileDetails.first, fileDetails.second, mergeMode, existingChannels, oldCount)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Toast.makeText(context, "Gagal membaca playlist: ${e.message}", Toast.LENGTH_LONG).show()
            } finally {
                isProcessingPlaylist = false
                playlistProcessingMessage = ""
                playlistProcessingTitle = "Sedang Memproses"
                isMergingPlaylist = false
            }
        }
    }

    fun processPlaylistFile(uri: Uri, mergeMode: Boolean) {
        processPlaylistFiles(listOf(uri), mergeMode)
    }

    fun processPlaylistUrl(rawUrl: String, mergeMode: Boolean) {
        val cleanUrl = rawUrl.trim()
        if (!(cleanUrl.startsWith("https://", true) || cleanUrl.startsWith("http://", true))) {
            Toast.makeText(context, "Sila masukkan URL http:// atau https:// yang sah", Toast.LENGTH_LONG).show()
            return
        }
        if (isProcessingPlaylist) return
        scope.launch {
            isProcessingPlaylist = true
            isMergingPlaylist = mergeMode
            playlistProcessingTitle = if (mergeMode) "Sedang Merge Playlist" else "Sedang Import Playlist"
            playlistProcessingMessage = "Memuat turun playlist daripada URL..."
            try {
                val downloaded = withContext(Dispatchers.IO) {
                    val connection = (URL(cleanUrl).openConnection() as HttpURLConnection).apply {
                        connectTimeout = 15000
                        readTimeout = 30000
                        requestMethod = "GET"
                        setRequestProperty("User-Agent", "NT-User-M3U-Studio/1.0")
                        instanceFollowRedirects = true
                    }
                    try {
                        val code = connection.responseCode
                        if (code !in 200..299) error("HTTP $code")
                        connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                    } finally { connection.disconnect() }
                }
                val existing = channels.toList()
                processPlaylistContentInternal("Playlist URL", downloaded, mergeMode, existing, existing.size)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Toast.makeText(context, "Gagal memuat turun URL: ${e.message}", Toast.LENGTH_LONG).show()
            } finally {
                isProcessingPlaylist = false
                playlistProcessingMessage = ""
                playlistProcessingTitle = "Sedang Memproses"
                isMergingPlaylist = false
            }
        }
    }

    fun findM3uFiles(folder: DocumentFile): List<Uri> {
        val found = mutableListOf<Uri>()
        fun scan(directory: DocumentFile) {
            directory.listFiles().forEach { child ->
                if (child.isDirectory) scan(child)
                else {
                    val name = child.name.orEmpty().lowercase()
                    if (name.endsWith(".m3u") || name.endsWith(".m3u8")) found.add(child.uri)
                }
            }
        }
        scan(folder)
        return found
    }

    fun autoOrganizeCategories() {
        if (isProcessingPlaylist || channels.isEmpty()) return

        scope.launch {
            isProcessingPlaylist = true
            playlistProcessingTitle = "Sedang Auto Category"
            playlistProcessingMessage = "Menganalisis dan mengelaskan saluran..."
            try {
                val currentChannels = channels.toList()
                val result = withContext(Dispatchers.Default) {
                    M3uCategory.organizeWithReport(currentChannels)
                }
                val updated = result.first
                val report = result.second

                withContext(Dispatchers.IO) {
                    M3uStorage.save(context, updated)
                }
                updateChannelsState(updated)

                val message = "Auto Category selesai\n" +
                    "Kategori diubah: ${report.changed}\n" +
                    "Tidak berubah: ${report.unchanged}\n" +
                    "Tidak dikenal pasti (Others): ${report.others}"

                Toast.makeText(
                    context, message, Toast.LENGTH_LONG
                ).show()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Toast.makeText(
                    context, "Gagal mengemas kini kategori: ${e.message}",
                    Toast.LENGTH_LONG
                ).show()
            } finally {
                isProcessingPlaylist = false
                playlistProcessingMessage = ""
                playlistProcessingTitle = "Sedang Memproses"
            }
        }
    }

    val availableCategoryNames = remember(channels) {
        channels.map { it.category.ifBlank { "Uncategorized" } }
            .distinct().sortedBy { it.lowercase() }
    }
    val orderedCategoryNames = remember(
        availableCategoryNames, categoryOrderMode, manualCategoryOrder
    ) {
        if (categoryOrderMode == "A-Z") availableCategoryNames
        else manualCategoryOrder.filter { it in availableCategoryNames } +
            availableCategoryNames.filter { it !in manualCategoryOrder }
    }
    val allCategoryNames = listOf("Semua") + orderedCategoryNames
    val landscapeCategoryNames = listOf("Semua", "Kegemaran", "Terkini") + orderedCategoryNames
    val visiblePlayerCategoryNames = orderedCategoryNames.filterNot { it in hiddenPlayerCategories }

    val selectedPlaylist = importedPlaylists.firstOrNull {
        it.id == selectedPlaylistId
    }

    val playlistBaseChannels = remember(
        channels, importedPlaylists, selectedPlaylistId
    ) {
        if (selectedPlaylistId == null) channels
        else {
            val ids = selectedPlaylist?.channelIds.orEmpty()
            channels.filter { it.id in ids }
        }
    }

    val playlistCategorySet = remember(playlistBaseChannels) {
        playlistBaseChannels.map { it.category.ifBlank { "Uncategorized" } }.toSet()
    }
    val playlistCategoryNames = listOf("Semua") +
        orderedCategoryNames.filter { it in playlistCategorySet }

    // =====================================================
    // PENAPISAN DAN SUSUNAN SALURAN - DIKIRA SEMULA APABILA PERLU
    // =====================================================

    val playlistFilteredChannels = remember(
        playlistBaseChannels,
        selectedCategoryFilter,
        debouncedSearchQuery
    ) {
        playlistBaseChannels.filter { channel ->
            val catName = channel.category.ifBlank { "Uncategorized" }
            val matchCat = selectedCategoryFilter == "Semua" ||
                catName.equals(selectedCategoryFilter, ignoreCase = true)
            val matchQuery = debouncedSearchQuery.isBlank() ||
                channel.channelNumber.toString().contains(debouncedSearchQuery) ||
                channel.name.contains(debouncedSearchQuery, ignoreCase = true) ||
                catName.contains(debouncedSearchQuery, ignoreCase = true) ||
                channel.url.contains(debouncedSearchQuery, ignoreCase = true)
            matchCat && matchQuery
        }
    }

    // Semua paparan menggunakan susunan yang sama:
    // kategori dahulu, kemudian nombor saluran menaik (1, 2, 3...).
    val sortedChannels = remember(playlistFilteredChannels, sortMode) {
        when (sortMode) {
            "No Channel" -> playlistFilteredChannels.sortedBy { it.channelNumber }
            "A-Z" -> playlistFilteredChannels.sortedBy { it.name.lowercase() }
            "Z-A" -> playlistFilteredChannels.sortedByDescending { it.name.lowercase() }
            else -> playlistFilteredChannels.sortedWith(
                compareBy<M3uChannel> { it.category.ifBlank { "Uncategorized" }.lowercase() }
                    .thenBy { it.channelNumber }
            )
        }
    }

    val playerChannels = remember(
        channels, selectedCategoryFilter, debouncedChannelSearch,
        favoriteChannelIds, recentChannelIds, playerQuickFilter, playerSortMode, streamStatus
    ) {
        val filtered = channels.filter { channel ->
            val category = channel.category.ifBlank { "Uncategorized" }
            val matchesCategory = selectedCategoryFilter == "Semua" ||
                selectedCategoryFilter == "Kegemaran" || selectedCategoryFilter == "Terkini" ||
                category.equals(selectedCategoryFilter, ignoreCase = true)
            val matchesMode = when (selectedCategoryFilter) {
                "Kegemaran" -> channel.id in favoriteChannelIds
                "Terkini" -> channel.id in recentChannelIds
                else -> true
            }
            val matchesSearch = debouncedChannelSearch.isBlank() ||
                channel.channelNumber.toString().contains(debouncedChannelSearch) ||
                channel.name.contains(debouncedChannelSearch, ignoreCase = true) ||
                category.contains(debouncedChannelSearch, ignoreCase = true) ||
                channel.url.contains(debouncedChannelSearch, ignoreCase = true)
            val matchesQuick = when (playerQuickFilter) {
                "LIVE" -> streamStatus[channel.id] == "LIVE" || streamStatus[channel.id] == "ONLINE"
                "DEAD" -> streamStatus[channel.id] == "DEAD" || streamStatus[channel.id] == "OFFLINE"
                "HLS" -> channel.streamType == "HLS"
                "DASH" -> channel.streamType == "DASH"
                "TS" -> channel.streamType == "MPEG-TS"
                "RTMP" -> channel.streamType == "RTMP"
                "MP4" -> channel.streamType == "MP4"
                "MKV" -> channel.streamType == "MKV"
                "AUDIO" -> channel.streamType == "AUDIO"
                "OTHER" -> channel.streamType == "OTHER"
                "DRM" -> channel.streamType == "DRM"
                else -> true
            }
            matchesCategory && matchesMode && matchesSearch && matchesQuick
        }
        when (playerSortMode) {
            "Nombor" -> filtered.sortedBy { it.channelNumber }
            "A-Z" -> filtered.sortedBy { it.name.lowercase() }
            "Z-A" -> filtered.sortedByDescending { it.name.lowercase() }
            "Terkini" -> filtered.sortedBy { recentChannelIds.indexOf(it.id).let { i -> if (i < 0) Int.MAX_VALUE else i } }
            else -> filtered.sortedWith(compareBy<M3uChannel> {
                it.category.ifBlank { "Uncategorized" }.lowercase()
            }.thenBy { it.channelNumber })
        }
    }

    LaunchedEffect(remoteDigits, remoteInputVersion) {
        if (remoteDigits.isNotBlank()) {
            delay(1200)
            val number = remoteDigits.toIntOrNull()
            val target = playerChannels.firstOrNull { it.channelNumber == number }
            if (target != null) playChannel(target)
            remoteDigits = ""
        }
    }

    DisposableEffect(activity, selectedTab, playerChannels) {
        val host = activity as? MainActivity
        if (host != null) {
            host.remoteKeyHandler = { event ->
                if (selectedTab != 0 || event.action != KeyEvent.ACTION_DOWN) false
                else {
                    val digit = when {
                        event.keyCode in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 ->
                            event.keyCode - KeyEvent.KEYCODE_0
                        event.keyCode in KeyEvent.KEYCODE_NUMPAD_0..KeyEvent.KEYCODE_NUMPAD_9 ->
                            event.keyCode - KeyEvent.KEYCODE_NUMPAD_0
                        else -> -1
                    }
                    val isFullscreenNavigationKey = event.keyCode in setOf(
                        KeyEvent.KEYCODE_DPAD_UP,
                        KeyEvent.KEYCODE_DPAD_DOWN,
                        KeyEvent.KEYCODE_DPAD_LEFT,
                        KeyEvent.KEYCODE_DPAD_RIGHT,
                        KeyEvent.KEYCODE_DPAD_CENTER,
                        KeyEvent.KEYCODE_ENTER,
                        KeyEvent.KEYCODE_NUMPAD_ENTER
                    )
                    when {
                        event.keyCode == KeyEvent.KEYCODE_BACK && isFullscreen -> {
                            isFullscreen = false
                            showLandscapeMenu = true
                            selectedTab = 0
                            true
                        }
                        isFullscreen && isFullscreenNavigationKey && !showPlayerControls -> {
                            showPlayerControls = true
                            playerControlsActivity++
                            activePlayerView?.showController()
                            pendingFullscreenFocus = true
                            true
                        }
                        isFullscreen && isFullscreenNavigationKey -> {
                            // Serahkan DPAD/OK kepada Compose supaya fokus butang
                            // bergerak dan butang yang difokuskan boleh diaktifkan.
                            // Reset pemasa supaya panel tidak hilang ketika dinavigasi.
                            playerControlsActivity++
                            false
                        }
                        digit >= 0 -> {
                            remoteDigits = (remoteDigits + digit.toString()).takeLast(5)
                            remoteInputVersion++
                            true
                        }
                        event.keyCode == KeyEvent.KEYCODE_CHANNEL_UP -> {
                            val ordered = playerChannels.sortedBy { it.channelNumber }
                            val index = ordered.indexOfFirst { it.id == playingChannel?.id }
                            val target = if (index < 0) ordered.firstOrNull() else ordered.getOrNull(index + 1)
                            if (target != null) playChannel(target)
                            true
                        }
                        event.keyCode == KeyEvent.KEYCODE_CHANNEL_DOWN -> {
                            val ordered = playerChannels.sortedBy { it.channelNumber }
                            val index = ordered.indexOfFirst { it.id == playingChannel?.id }
                            val target = if (index < 0) ordered.lastOrNull() else ordered.getOrNull(index - 1)
                            if (target != null) playChannel(target)
                            true
                        }
                        else -> false
                    }
                }
            }
        }
        onDispose { if (host != null) host.remoteKeyHandler = null }
    }

    val alternativeFeedMap = remember(channels) {
        M3uFeedGroups.groupedAlternatives(channels)
    }

    LaunchedEffect(focusedChannelId, playerChannels) {
        val targetIndex = playerChannels.indexOfFirst { it.id == focusedChannelId }
        if (targetIndex >= 0) {
            playerListState.animateScrollToItem(targetIndex)
        }
    }

    LaunchedEffect(navigationChannelId, sortedChannels) {
        val targetIndex = sortedChannels.indexOfFirst { it.id == navigationChannelId }
        if (targetIndex >= 0) playlistListState.scrollToItem(targetIndex)
    }

    fun deleteChannelsKeepingNavigation(ids: Set<String>) {
        if (ids.isEmpty()) return
        val removesNavigation = navigationChannelId in ids
        val currentIndex = sortedChannels.indexOfFirst { it.id == navigationChannelId }
        val previousChannel = if (removesNavigation) {
            sortedChannels.take(if (currentIndex >= 0) currentIndex else sortedChannels.size)
                .lastOrNull { it.id !in ids }
                ?: sortedChannels.firstOrNull { it.id !in ids }
        } else null
        saveChannels(channels.filter { it.id !in ids })
        val remainingStatuses = streamStatus - ids
        streamStatus = remainingStatuses
        streamStatusPrefs.edit().putStringSet(
            "statuses",
            remainingStatuses.map { (id, value) -> "$id\t$value" }.toSet()
        ).apply()
        if (removesNavigation) {
            if (previousChannel != null) {
                playChannel(previousChannel)
            } else {
                navigationChannelId = null
                lastPlayedPrefs.edit().remove("last_channel_id").apply()
                playingChannel = null
                showPlayerStatusPopup = false
                M3uPlayer.stop()
            }
        }
    }

    val categoriesMap = channels.groupBy {
        it.category.ifBlank { "Uncategorized" }
    }
    val liveCount = streamStatus.values.count {
        it == "LIVE" || it == "ONLINE"
    }
    val deadCount = streamStatus.values.count {
        it == "DEAD" || it == "OFFLINE"
    }
    val checkedCount = liveCount + deadCount
    val deadChannels = channels.filter { streamStatus[it.id] == "DEAD" || streamStatus[it.id] == "OFFLINE" }

    fun updateStreamStatus(channelId: String, status: String?) {
        val updated = if (status == null) streamStatus - channelId
            else streamStatus + (channelId to status)
        streamStatus = updated
        streamStatusPrefs.edit().putStringSet(
            "statuses",
            updated.map { (id, value) -> "$id\t$value" }.toSet()
        ).apply()
    }

    // =====================================================
    // IMPORT M3U
    // =====================================================

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) processPlaylistFile(uri, mergeMode = false)
    }

    // =====================================================
    // MERGE PLAYLIST
    // =====================================================

    val driveFolderLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri != null) {
            try {
                context.contentResolver.takePersistableUriPermission(
                    treeUri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: Exception) { }
            val folder = DocumentFile.fromTreeUri(context, treeUri)
            val files = if (folder != null) findM3uFiles(folder) else emptyList()
            driveFolderFiles = files
            selectedDriveFiles = files.toSet()
            if (files.isEmpty()) Toast.makeText(
                context, "Tiada fail .m3u atau .m3u8 ditemui dalam folder", Toast.LENGTH_LONG
            ).show()
        }
    }

    val mergeLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) processPlaylistFile(uri, mergeMode = true)
    }

    // =====================================================
    // EXPORT M3U
    // =====================================================

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("audio/x-mpegurl")
    ) { uri ->
        if (uri != null) {
            try {
                val success = M3uFileManager.writeToUri(
                    context, uri, M3uParser.generate(channels)
                )
                Toast.makeText(
                    context,
                    if (success) "Playlist berjaya dieksport!"
                    else "Gagal eksport playlist",
                    Toast.LENGTH_LONG
                ).show()
            } catch (e: Exception) {
                Toast.makeText(
                    context, "Ralat semasa eksport: ${e.message}",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    // =====================================================
    // SEMAK STREAM
    // =====================================================

    fun checkSingleStream(channel: M3uChannel) {
        if (checkingId != null || isCheckingAll) return
        scope.launch {
            checkingId = channel.id
            try {
                val result = M3uStreamChecker.check(channel)
                updateStreamStatus(
                    channel.id,
                    when (result) {
                        true -> "LIVE"
                        false -> "DEAD"
                        null -> null
                    }
                )
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                updateStreamStatus(channel.id, null)
            } finally {
                checkingId = null
            }
        }
    }

    fun checkAllStreams() {
        if (checkingId != null || isCheckingAll || channels.isEmpty()) return
        scope.launch {
            isCheckingAll = true
            try {
                // Semak lima saluran serentak supaya proses lebih pantas.
                for (batch in channels.chunked(5)) {
                    val results = coroutineScope {
                        batch.map { channel ->
                            async {
                                val result = try {
                                    M3uStreamChecker.check(channel)
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (_: Exception) {
                                    null
                                }
                                channel.id to result
                            }
                        }.awaitAll()
                    }
                    results.forEach { (channelId, result) ->
                        updateStreamStatus(
                            channelId,
                            when (result) {
                                true -> "LIVE"
                                false -> "DEAD"
                                null -> null
                            }
                        )
                    }
                }
                val finalLive = streamStatus.values.count { it == "LIVE" || it == "ONLINE" }
                val finalDead = streamStatus.values.count { it == "DEAD" || it == "OFFLINE" }
                val unchecked = channels.count { streamStatus[it.id] == null }
                Toast.makeText(
                    context,
                    "Selesai! LIVE: $finalLive | DEAD: $finalDead | Belum pasti: $unchecked",
                    Toast.LENGTH_LONG
                ).show()
            } finally {
                checkingId = null
                isCheckingAll = false
            }
        }
    }

    // =====================================================
    // PILIH AUDIO DAN SUBTITLE
    // =====================================================

    fun showTrackDialog(trackType: Int, title: String) {
        val player = M3uPlayer.getPlayer(context)
        val hasTrack = player.currentTracks.groups.any {
            it.type == trackType && it.isSupported
        }
        if (!hasTrack) {
            Toast.makeText(
                context,
                if (trackType == C.TRACK_TYPE_TEXT)
                    "Tiada subtitle tersedia untuk saluran ini"
                else "Tiada trek audio tersedia",
                Toast.LENGTH_LONG
            ).show()
            return
        }
        trackDialogType = trackType
        trackDialogTitle = title
        showTrackDialog = true
    }

    // =====================================================
    // PEMILIH KATEGORI DALAM PANEL SALURAN LANDSKAP
    // =====================================================

    @Composable
    fun LandscapeCategorySelector() {
        Box {
            Surface(
                modifier = Modifier.clickable {
                    showLandscapeCategoryMenu = true
                }.focusable(),
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.primary,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary)
            ) {
                Icon(
                    imageVector = Icons.Default.Folder,
                    contentDescription = "Pilih kategori",
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.padding(9.dp).size(20.dp)
                )
            }
            DropdownMenu(
                expanded = showLandscapeCategoryMenu,
                onDismissRequest = { showLandscapeCategoryMenu = false }
            ) {
                landscapeCategoryNames.forEach { category ->
                    val categoryLabel = when (category) {
                        "Kegemaran" -> "Fav"
                        "Terkini" -> "Recent"
                        else -> category
                    }
                    DropdownMenuItem(
                        text = {
                            Text(if (selectedCategoryFilter == category) "✓  $categoryLabel" else categoryLabel)
                        },
                        onClick = {
                            selectedCategoryFilter = category
                            showLandscapeCategoryMenu = false
                        }
                    )
                }
            }
        }
    }

    // =====================================================
    // KOMPONEN VIDEO PLAYER
    // =====================================================

    @Composable
    fun VideoPlayerPanel(
        modifier: Modifier = Modifier,
        fullscreen: Boolean = false,
        showStatusOverlay: Boolean = false,
        playerOverride: androidx.media3.exoplayer.ExoPlayer? = null,
        showController: Boolean = true,
        showAuxiliaryOverlays: Boolean = true
    ) {
        Box(modifier = modifier.background(Color.Black)) {
            AndroidView(
                factory = { playerContext ->
                    PlayerView(playerContext).apply {
                        // PlayerView tidak mengambil fokus remote; D-pad kekal untuk navigasi Compose.
                        isFocusable = false
                        isFocusableInTouchMode = false
                        descendantFocusability = android.view.ViewGroup.FOCUS_BLOCK_DESCENDANTS
                        setBackgroundColor(android.graphics.Color.BLACK)
                        setShutterBackgroundColor(android.graphics.Color.BLACK)
                        player = playerOverride ?: M3uPlayer.getPlayer(playerContext)
                        useController = showController
                        setControllerShowTimeoutMs(15_000)
                        setShowBuffering(PlayerView.SHOW_BUFFERING_ALWAYS)
                        if (showController && playerOverride == null) {
                            setControllerVisibilityListener(
                                PlayerView.ControllerVisibilityListener { visibility: Int ->
                                    showPlayerControls = visibility == View.VISIBLE
                                    if (visibility == View.VISIBLE) playerControlsActivity++
                                }
                            )
                            activePlayerView = this
                        }
                    }
                },
                update = { playerView ->
                    val currentPlayer = playerOverride ?: M3uPlayer.getPlayer(context)
                    if (playerView.player !== currentPlayer) playerView.player = currentPlayer
                    playerView.useController = showController
                    playerView.setBackgroundColor(android.graphics.Color.BLACK)
                    playerView.setShutterBackgroundColor(android.graphics.Color.BLACK)
                },
                modifier = Modifier.fillMaxSize().background(Color.Black)
            )


            if (showAuxiliaryOverlays && showPlayingChannelInfo && isLandscape && selectedLandscapeMode != "Rich Center") {
                playingChannel?.let { channel ->
                    Surface(
                        modifier = Modifier
.align(Alignment.TopCenter)
                            .padding(
                                top = if (isLandscape && selectedLandscapeMode == "Channel Focus") 52.dp else 8.dp
                            )
                            .widthIn(max = 280.dp),
                        shape = RoundedCornerShape(50),
                        color = Color(0xD9161D29),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.20f)),
                        shadowElevation = 4.dp
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "CH ${channel.channelNumber}",
                                color = Color(0xFF80CBC4),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                            Box(
                                modifier = Modifier
                                    .padding(horizontal = 7.dp)
                                    .width(1.dp)
                                    .height(14.dp)
                                    .background(Color.White.copy(alpha = 0.30f))
                            )
                            Text(
                                text = channel.name,
                                modifier = Modifier.widthIn(max = 190.dp),
                                color = Color.White,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            if (remoteDigits.isNotBlank()) {
                val typedNumber = remoteDigits.toIntOrNull()
                val remoteTarget = playerChannels.firstOrNull {
                    it.channelNumber == typedNumber
                }
                Surface(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = if (showPlayingChannelInfo) 42.dp else 10.dp)
                        .widthIn(max = 340.dp),
                    shape = RoundedCornerShape(12.dp),
                    color = Color(0xE6192433),
                    border = BorderStroke(1.dp, Color(0xFF80CBC4)),
                    shadowElevation = 6.dp
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "CH $remoteDigits",
                            color = Color(0xFF80CBC4),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = remoteTarget?.name ?: "Saluran tidak ditemui",
                            color = Color.White,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            if (showAuxiliaryOverlays && showPlayerControls) {
                Row(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(3.dp)
                        .focusGroup()
                        .onFocusChanged { fullscreenControlsFocused = it.hasFocus },
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box {
                        FilledTonalButton(
                            onClick = {
                                playerControlsActivity++
                                showTrackDialog(C.TRACK_TYPE_TEXT, "CC")
                            },
                            modifier = Modifier
                                .height(28.dp)
                                .focusRequester(fullscreenControlsFocusRequester),
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                        ) {
                            Text("CC", fontSize = 10.sp, lineHeight = 11.sp)
                        }

                        DropdownMenu(
                            expanded = showTrackDialog && trackDialogType == C.TRACK_TYPE_TEXT,
                            onDismissRequest = { showTrackDialog = false },
                            modifier = Modifier.widthIn(min = 110.dp, max = 190.dp)
                        ) {
                            TrackSelectionOverlayContent(
                                trackType = C.TRACK_TYPE_TEXT,
                                title = "Subtitle",
                                onDismiss = { showTrackDialog = false }
                            )
                        }
                    }

                    Box {
                        FilledTonalButton(
                            onClick = {
                                playerControlsActivity++
                                showTrackDialog(C.TRACK_TYPE_AUDIO, "Audio")
                            },
                            modifier = Modifier.height(28.dp),
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                        ) {
                            Text("🔊", fontSize = 10.sp, lineHeight = 11.sp)
                        }

                        DropdownMenu(
                            expanded = showTrackDialog && trackDialogType == C.TRACK_TYPE_AUDIO,
                            onDismissRequest = { showTrackDialog = false },
                            modifier = Modifier.widthIn(min = 110.dp, max = 190.dp)
                        ) {
                            TrackSelectionOverlayContent(
                                trackType = C.TRACK_TYPE_AUDIO,
                                title = "Audio",
                                onDismiss = { showTrackDialog = false }
                            )
                        }
                    }

                    FilledTonalButton(
                        onClick = {
                            playerControlsActivity++
                            isFullscreen = !isFullscreen
                        },
                        modifier = Modifier.height(28.dp),
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                    ) {
                        Text("⛶", fontSize = 11.sp, lineHeight = 12.sp)
                    }
                }
            }

        }
    }

    MaterialTheme(colorScheme = studioColorScheme(selectedTheme)) {
    if (showExitConfirmation) {
        AlertDialog(
            onDismissRequest = { showExitConfirmation = false },
            title = { Text("Keluar daripada aplikasi?") },
            text = {
                Text("Pilih sama ada mahu menutup aplikasi atau minimize supaya main balik boleh diteruskan di latar belakang.")
            },
            confirmButton = {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = {
                        showExitConfirmation = false
                        activity?.moveTaskToBack(true)
                    }) {
                        Text("Minimize")
                    }
                    TextButton(onClick = {
                        showExitConfirmation = false
                        // Hentikan playback dahulu sebelum menutup aplikasi.
                        M3uPlayer.stop()
                        val playbackServiceRunning = context.stopService(
                            Intent(context, M3uPlaybackService::class.java)
                        )
                        // Jika servis tidak berjalan, lepaskan pemain secara terus.
                        // Jika servis berjalan, onDestroy servis akan melepaskannya.
                        if (!playbackServiceRunning) {
                            M3uPlayer.release()
                        }
                        activity?.finish()
                    }) {
                        Text("Ya, keluar")
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { showExitConfirmation = false }) {
                    Text("Batal")
                }
            },
            containerColor = MaterialTheme.colorScheme.surface,
            titleContentColor = MaterialTheme.colorScheme.onSurface,
            textContentColor = MaterialTheme.colorScheme.onSurface
        )
    }

        val currentDensity = LocalDensity.current
        CompositionLocalProvider(
            LocalDensity provides Density(
                density = currentDensity.density * if (isLandscape) 0.95f else 1f,
                fontScale = currentDensity.fontScale * if (isLandscape) 0.95f else 1f
            )
        ) {
            Scaffold(
                contentWindowInsets = if (isLandscape) {
                    WindowInsets.safeDrawing.exclude(WindowInsets.displayCutout)
                } else {
                    WindowInsets.safeDrawing
                },
                topBar = {
                    if (isLandscape && !isFullscreen) {
                        // Butang EXIT berada di penjuru atas untuk semua paparan landskap.
                        // OutlinedButton boleh difokus dan diaktifkan menggunakan DPAD/OK remote.
                        Row(
                            modifier = Modifier.fillMaxWidth()
                                .height(42.dp)
                                .padding(end = 8.dp, top = 2.dp),
                            horizontalArrangement = Arrangement.End,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedButton(
                                onClick = { showExitConfirmation = true },
                                modifier = Modifier.height(34.dp),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    contentColor = MaterialTheme.colorScheme.error
                                ),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error)
                            ) {
                                Text("EXIT", fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    } else if (!isFullscreen && !isLandscape) {
                        Column {
                            TopAppBar(
                                title = {
                                    Column {
                                        Text(
                                            "M3U Studio",
                                            style = MaterialTheme.typography.titleLarge,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            "${channels.size} saluran • ${categoriesMap.size} kategori",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            )

                            // Status proses dipaparkan di header tanpa menghalang penggunaan aplikasi.
                            if (isProcessingPlaylist) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(MaterialTheme.colorScheme.secondaryContainer)
                                        .padding(horizontal = 16.dp, vertical = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(20.dp),
                                        strokeWidth = 2.dp
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            playlistProcessingTitle,
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSecondaryContainer
                                        )
                                        Text(
                                            playlistProcessingMessage.ifBlank { "Sila tunggu sebentar..." },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSecondaryContainer
                                        )
                                    }
                                }
                            }
                        }
                    }
                },
                bottomBar = {
                    if (!isFullscreen && !isLandscape) {
                        NavigationBar(tonalElevation = 0.dp) {
                            NavigationBarItem(
                                selected = selectedTab == 0,
                                onClick = { selectedTab = 0 },
                                colors = NavigationBarItemDefaults.colors(
                                    indicatorColor = MaterialTheme.colorScheme.secondaryContainer,
                                    selectedIconColor = Color.White,
                                    selectedTextColor = Color.White
                                ),
                                icon = { Text("▶") },
                                label = { Text("Player") }
                            )
                            NavigationBarItem(
                                selected = selectedTab == 1,
                                onClick = { selectedTab = 1 },
                                colors = NavigationBarItemDefaults.colors(
                                    indicatorColor = MaterialTheme.colorScheme.secondaryContainer,
                                    selectedIconColor = Color.White,
                                    selectedTextColor = Color.White
                                ),
                                icon = { Text("≡") },
                                label = { Text("Playlist") }
                            )
                            NavigationBarItem(
                                selected = selectedTab == 2,
                                onClick = { selectedTab = 2 },
                                colors = NavigationBarItemDefaults.colors(
                                    indicatorColor = MaterialTheme.colorScheme.secondaryContainer,
                                    selectedIconColor = Color.White,
                                    selectedTextColor = Color.White
                                ),
                                icon = { Text("⚙") },
                                label = { Text("Settings") }
                            )
                        }
                    }
                },
            ) { padding ->

                // =================================================
                // TAB 1: PLAYER
                // =================================================

                if (selectedTab == 0) {
                    if (isFullscreen) {
                        Box(
                            modifier = Modifier.fillMaxSize()
                                .padding(padding).background(Color.Black)
                        ) {
                            VideoPlayerPanel(
                                modifier = Modifier.fillMaxSize(),
                                fullscreen = true
                            )
                        }
                    } else if (isLandscape && !showLandscapeMenu) {
                        Box(
                            modifier = Modifier.fillMaxSize()
                                .padding(padding).background(Color.Black)
                        ) {
                            VideoPlayerPanel(
                                modifier = Modifier.fillMaxSize(),
                                fullscreen = false
                            )
                        }
                    } else if (isLandscape && showLandscapeMenu) {
                        if (selectedLandscapeMode == "Cinema Mode") {
                            // CINEMA: VIDEO PENUH DENGAN PILIHAN SALURAN MELINTANG DI BAWAH
                            Box(
                                modifier = Modifier.fillMaxSize().padding(padding)
                                    .background(Color.Black)
                            ) {
                                VideoPlayerPanel(
                                    modifier = Modifier.fillMaxSize(),
                                    showStatusOverlay = true
                                )
                                Surface(
                                    modifier = Modifier.align(Alignment.TopStart).padding(12.dp),
                                    shape = RoundedCornerShape(50),
                                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f))
                                ) {
                                    IconButton(
                                        onClick = { selectedTab = 2 },
                                        modifier = Modifier.size(42.dp)
                                    ) {
                                        Text(
                                            "⚙",
                                            style = MaterialTheme.typography.titleLarge,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                                Surface(
                                    modifier = Modifier.align(Alignment.BottomCenter)
                                        .fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                                    shape = RoundedCornerShape(16.dp),
                                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                                ) {
                                    Column(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 7.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text("SALURAN", fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.primary,
                                                style = MaterialTheme.typography.labelLarge)
                                            Spacer(Modifier.weight(1f))
                                            Text(playingChannel?.name ?: "Pilih saluran",
                                                color = MaterialTheme.colorScheme.onSurface,
                                                style = MaterialTheme.typography.labelMedium,
                                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                        LazyRow(
                                            state = playerListState,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            contentPadding = PaddingValues(vertical = 5.dp)
                                        ) {
                                            items(playerChannels, key = { it.id }) { channel ->
                                                var focused by remember(channel.id) { mutableStateOf(false) }
                                                Surface(
                                                    modifier = Modifier.width(176.dp).height(58.dp)
                                                        .onFocusChanged { focused = it.isFocused; if (it.isFocused) focusedChannelId = channel.id }
                                                        .clickable { playChannel(channel) }
                                                        .focusable(),
                                                    shape = RoundedCornerShape(10.dp),
                                                    color = if (focused || playingChannel?.id == channel.id)
                                                        MaterialTheme.colorScheme.secondaryContainer
                                                    else MaterialTheme.colorScheme.surfaceVariant,
                                                    border = BorderStroke(
                                                        if (focused) 2.dp else 1.dp,
                                                        if (focused || playingChannel?.id == channel.id)
                                                            MaterialTheme.colorScheme.primary
                                                        else MaterialTheme.colorScheme.outline
                                                    )
                                                ) {
                                                    Row(
                                                        Modifier.fillMaxSize().padding(horizontal = 8.dp, vertical = 5.dp),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                                                    ) {
                                                        if (channel.logo.isNotBlank()) {
                                                            AsyncImage(
                                                                model = channel.logo,
                                                                contentDescription = "Logo " + channel.name,
                                                                modifier = Modifier.size(34.dp),
                                                                contentScale = ContentScale.Fit
                                                            )
                                                        } else {
                                                            Box(
                                                                modifier = Modifier.size(34.dp)
                                                                    .background(Color(0xFF18212B), RoundedCornerShape(6.dp)),
                                                                contentAlignment = Alignment.Center
                                                            ) {
                                                                Text(channel.name.take(1).uppercase(), color = Color.White,
                                                                    fontWeight = FontWeight.Bold)
                                                            }
                                                        }
                                                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
                                                        Text("${channel.channelNumber}. ${channel.name}",
                                                            fontWeight = FontWeight.SemiBold,
                                                            color = MaterialTheme.colorScheme.onSurface,
                                                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                        Text(channel.category.ifBlank { "Uncategorized" },
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                            maxLines = 1)
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        } else if (selectedLandscapeMode == "Compact Carousel") {
                            // COMPACT CAROUSEL: PLAYER UTAMA + JALUR KAD SALURAN DI BAWAH
                            Column(
                                modifier = Modifier.fillMaxSize().padding(padding)
                                    .background(Color.Black).padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().height(34.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        "COMPACT CAROUSEL",
                                        color = Color(0xFF80CBC4),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Spacer(Modifier.weight(1f))
                                    Text(
                                        playingChannel?.name ?: "Pilih saluran",
                                        modifier = Modifier.weight(1f),
                                        color = Color.White,
                                        style = MaterialTheme.typography.labelMedium,
                                        maxLines = 1,
                                        textAlign = TextAlign.End,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    IconButton(
                                        onClick = { selectedTab = 2 },
                                        modifier = Modifier.size(36.dp)
                                    ) {
                                        Text("⚙", color = Color(0xFF80CBC4))
                                    }
                                }
                                Box(
                                    modifier = Modifier.weight(1f).fillMaxWidth()
                                        .background(Color.Black, RoundedCornerShape(12.dp))
                                ) {
                                    VideoPlayerPanel(
                                        modifier = Modifier.fillMaxSize(),
                                        showStatusOverlay = true
                                    )
                                }
                                Surface(
                                    modifier = Modifier.fillMaxWidth().height(100.dp),
                                    shape = RoundedCornerShape(12.dp),
                                    color = Color(0xFF111A24),
                                    border = BorderStroke(1.dp, Color(0xFF344454))
                                ) {
                                    Column(
                                        modifier = Modifier.fillMaxSize().padding(horizontal = 8.dp, vertical = 5.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                "SALURAN",
                                                color = Color(0xFF80CBC4),
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Bold
                                            )
                                            LandscapeCategorySelector()
                                            Spacer(Modifier.weight(1f))
                                            Text(
                                                "${playerChannels.size} saluran",
                                                color = Color.White.copy(alpha = 0.65f),
                                                style = MaterialTheme.typography.labelSmall
                                            )
                                        }
                                        LazyRow(
                                            state = playerListState,
                                            modifier = Modifier.fillMaxWidth().weight(1f),
                                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                                            contentPadding = PaddingValues(horizontal = 2.dp, vertical = 2.dp)
                                        ) {
                                            items(playerChannels, key = { it.id }) { channel ->
                                                Surface(
                                                    modifier = Modifier.width(154.dp).fillMaxHeight()
                                                        .clickable { playChannel(channel) }
                                                        .focusable(),
                                                    shape = RoundedCornerShape(9.dp),
                                                    color = if (playingChannel?.id == channel.id)
                                                        Color(0xFF174C49) else Color(0xFF202C39),
                                                    border = BorderStroke(
                                                        if (playingChannel?.id == channel.id) 2.dp else 1.dp,
                                                        if (playingChannel?.id == channel.id)
                                                            Color(0xFF80CBC4) else Color(0xFF455565)
                                                    )
                                                ) {
                                                    Row(
                                                        modifier = Modifier.fillMaxSize().padding(horizontal = 7.dp),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                                                    ) {
                                                        if (channel.logo.isNotBlank()) {
                                                            AsyncImage(
                                                                model = channel.logo,
                                                                contentDescription = "Logo " + channel.name,
                                                                modifier = Modifier.size(36.dp),
                                                                contentScale = ContentScale.Fit
                                                            )
                                                        } else {
                                                            Box(
                                                                modifier = Modifier.size(36.dp)
                                                                    .background(Color(0xFF344454), RoundedCornerShape(6.dp)),
                                                                contentAlignment = Alignment.Center
                                                            ) {
                                                                Text(
                                                                    channel.name.take(1).uppercase(),
                                                                    color = Color.White,
                                                                    fontWeight = FontWeight.Bold
                                                                )
                                                            }
                                                        }
                                                        Column(
                                                            modifier = Modifier.weight(1f),
                                                            verticalArrangement = Arrangement.Center
                                                        ) {
                                                            Text(
                                                                channel.name,
                                                                color = Color.White,
                                                                style = MaterialTheme.typography.labelSmall,
                                                                fontWeight = FontWeight.SemiBold,
                                                                maxLines = 2,
                                                                overflow = TextOverflow.Ellipsis
                                                            )
                                                            Text(
                                                                "CH ${channel.channelNumber}",
                                                                color = Color(0xFF80CBC4),
                                                                style = MaterialTheme.typography.labelSmall,
                                                                maxLines = 1
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        } else if (selectedLandscapeMode == "Social & Chat Focus") {
                            // SOCIAL & CHAT FOCUS: PLAYER UTAMA + PANEL HUB SALURAN
                            Row(
                                modifier = Modifier.fillMaxSize().padding(padding)
                                    .background(Color(0xFF080E16)).padding(8.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Column(
                                    modifier = Modifier.weight(0.64f).fillMaxHeight(),
                                    verticalArrangement = Arrangement.spacedBy(7.dp)
                                ) {
                                    Surface(
                                        modifier = Modifier.fillMaxWidth().height(42.dp),
                                        shape = RoundedCornerShape(10.dp),
                                        color = Color(0xFF142331),
                                        border = BorderStroke(1.dp, Color(0xFF2D4659))
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                "CHANNEL HUB",
                                                color = Color(0xFF80CBC4),
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.Bold
                                            )
                                            Spacer(Modifier.weight(1f))
                                            Text(
                                                playingChannel?.name ?: "Belum memilih saluran",
                                                color = Color.White,
                                                style = MaterialTheme.typography.labelMedium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            IconButton(
                                                onClick = { selectedTab = 2 },
                                                modifier = Modifier.size(34.dp)
                                            ) {
                                                Text("⚙", color = Color(0xFF80CBC4))
                                            }
                                        }
                                    }
                                    Box(
                                        modifier = Modifier.weight(1f).fillMaxWidth()
                                            .background(Color.Black, RoundedCornerShape(12.dp))
                                    ) {
                                        VideoPlayerPanel(
                                            modifier = Modifier.fillMaxSize(),
                                            showStatusOverlay = true
                                        )
                                        playingChannel?.let { channel ->
                                            Surface(
                                                modifier = Modifier.align(Alignment.BottomStart)
                                                    .fillMaxWidth().padding(8.dp),
                                                shape = RoundedCornerShape(10.dp),
                                                color = Color(0xD910101A),
                                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.65f))
                                            ) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 9.dp),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Column(Modifier.weight(1f)) {
                                                        Text(channel.name, color = Color.White,
                                                            style = MaterialTheme.typography.titleSmall,
                                                            fontWeight = FontWeight.Bold, maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis)
                                                        Text("CH ${channel.channelNumber}  •  Siaran langsung",
                                                            color = Color(0xFFCBD5E1),
                                                            style = MaterialTheme.typography.labelSmall,
                                                            maxLines = 1)
                                                    }
                                                    Text(
                                                        if (M3uPlayer.playbackError.value.isNotBlank()) "RALAT" else "● LIVE",
                                                        color = if (M3uPlayer.playbackError.value.isNotBlank()) Color(0xFFF87171) else Color(0xFF4ADE80),
                                                        style = MaterialTheme.typography.labelMedium,
                                                        fontWeight = FontWeight.Bold
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    Surface(
                                        modifier = Modifier.fillMaxWidth().height(58.dp),
                                        shape = RoundedCornerShape(10.dp),
                                        color = Color(0xFF142331),
                                        border = BorderStroke(1.dp, Color(0xFF2D4659))
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    "SEDANG DITONTON",
                                                    color = Color(0xFF80CBC4),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.Bold
                                                )
                                                Text(
                                                    playingChannel?.name ?: "Pilih saluran di panel kanan",
                                                    color = Color.White,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    fontWeight = FontWeight.SemiBold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            Surface(
                                                shape = RoundedCornerShape(8.dp),
                                                color = if (M3uPlayer.playbackError.value.isNotBlank())
                                                    Color(0xFF542B32) else Color(0xFF174536)
                                            ) {
                                                Text(
                                                    if (M3uPlayer.playbackError.value.isNotBlank()) "RALAT"
                                                    else M3uPlayer.playbackStatus.value.uppercase().take(18),
                                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                                                    color = Color.White,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    maxLines = 1
                                                )
                                            }
                                        }
                                    }
                                }
                                Surface(
                                    modifier = Modifier.weight(0.36f).fillMaxHeight(),
                                    shape = RoundedCornerShape(12.dp),
                                    color = Color(0xFF111B27),
                                    border = BorderStroke(1.dp, Color(0xFF2D4659))
                                ) {
                                    Column(
                                        modifier = Modifier.fillMaxSize().padding(9.dp),
                                        verticalArrangement = Arrangement.spacedBy(7.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    "SALURAN & KOMUNITI",
                                                    color = Color(0xFF80CBC4),
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = FontWeight.Bold
                                                )
                                                Text(
                                                    "Pilih saluran untuk mula menonton",
                                                    color = Color.White.copy(alpha = 0.6f),
                                                    style = MaterialTheme.typography.labelSmall
                                                )
                                            }
                                            LandscapeCategorySelector()
                                            Surface(
                                                shape = RoundedCornerShape(50),
                                                color = Color(0xFF174536)
                                            ) {
                                                Text(
                                                    "${playerChannels.size}",
                                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                                    color = Color.White,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        }
                                        HorizontalDivider(color = Color(0xFF2D4659))
                                        LazyColumn(
                                            state = playerListState,
                                            modifier = Modifier.weight(1f).fillMaxWidth(),
                                            verticalArrangement = Arrangement.spacedBy(5.dp)
                                        ) {
                                            items(playerChannels, key = { it.id }) { channel ->
                                                Surface(
                                                    modifier = Modifier.fillMaxWidth()
                                                        .heightIn(min = 52.dp)
                                                        .onFocusChanged { if (it.isFocused) focusedChannelId = channel.id }
                                                        .clickable { playChannel(channel) },
                                                    shape = RoundedCornerShape(9.dp),
                                                    color = if (playingChannel?.id == channel.id)
                                                        Color(0xFF174C49) else Color(0xFF1A2836),
                                                    border = BorderStroke(
                                                        if (playingChannel?.id == channel.id) 1.5.dp else 0.5.dp,
                                                        if (playingChannel?.id == channel.id) Color(0xFF80CBC4) else Color(0xFF34495B)
                                                    )
                                                ) {
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth().padding(7.dp),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                    ) {
                                                        if (channel.logo.isNotBlank()) {
                                                            AsyncImage(
                                                                model = channel.logo,
                                                                contentDescription = "Logo " + channel.name,
                                                                modifier = Modifier.size(34.dp),
                                                                contentScale = ContentScale.Fit
                                                            )
                                                        } else {
                                                            Box(
                                                                modifier = Modifier.size(34.dp)
                                                                    .background(Color(0xFF344454), RoundedCornerShape(6.dp)),
                                                                contentAlignment = Alignment.Center
                                                            ) {
                                                                Text(
                                                                    channel.name.take(1).uppercase(),
                                                                    color = Color.White,
                                                                    fontWeight = FontWeight.Bold
                                                                )
                                                            }
                                                        }
                                                        Column(modifier = Modifier.weight(1f)) {
                                                            Text(
                                                                channel.name,
                                                                color = Color.White,
                                                                style = MaterialTheme.typography.labelMedium,
                                                                fontWeight = FontWeight.SemiBold,
                                                                maxLines = 1,
                                                                overflow = TextOverflow.Ellipsis
                                                            )
                                                            Text(
                                                                "${channel.category.ifBlank { "Uncategorized" }} • CH ${channel.channelNumber}",
                                                                color = Color(0xFF9CB0C1),
                                                                style = MaterialTheme.typography.labelSmall,
                                                                maxLines = 1,
                                                                overflow = TextOverflow.Ellipsis
                                                            )
                                                        }
                                                        if (playingChannel?.id == channel.id) {
                                                            Text("▶", color = Color(0xFF80CBC4))
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                        HorizontalDivider(color = Color(0xFF2D4659))
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text("LIVE", color = Color(0xFF80CBC4), style = MaterialTheme.typography.labelSmall)
                                                Text(
                                                    "$liveCount",
                                                    color = Color.White,
                                                    style = MaterialTheme.typography.titleMedium,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text("DEAD", color = Color(0xFFFFA4AA), style = MaterialTheme.typography.labelSmall)
                                                Text(
                                                    "$deadCount",
                                                    color = Color.White,
                                                    style = MaterialTheme.typography.titleMedium,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text("JUMLAH", color = Color(0xFF9CB0C1), style = MaterialTheme.typography.labelSmall)
                                                Text(
                                                    "${playerChannels.size}",
                                                    color = Color.White,
                                                    style = MaterialTheme.typography.titleMedium,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        } else if (selectedLandscapeMode == "Stats & Teletext HUD") {
                            // STATS & TELETEXT HUD: PAPARAN SIARAN BERGAYA TELEVISYEN
                            Row(
                                modifier = Modifier.fillMaxSize().padding(padding)
                                    .background(Color(0xFF050B12)).padding(9.dp),
                                horizontalArrangement = Arrangement.spacedBy(9.dp)
                            ) {
                                Column(
                                    modifier = Modifier.weight(0.68f).fillMaxHeight(),
                                    verticalArrangement = Arrangement.spacedBy(7.dp)
                                ) {
                                    Surface(
                                        modifier = Modifier.fillMaxWidth().height(40.dp),
                                        shape = RoundedCornerShape(7.dp),
                                        color = Color(0xFF10283A),
                                        border = BorderStroke(1.dp, Color(0xFF1D7890))
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                "NT-USER  •  BROADCAST SYSTEM",
                                                color = Color(0xFF54D8F2),
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.Black
                                            )
                                            Spacer(Modifier.weight(1f))
                                            Text(
                                                "TELETEXT / 100",
                                                color = Color(0xFFFFD166),
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Bold
                                            )
                                            IconButton(
                                                onClick = { selectedTab = 2 },
                                                modifier = Modifier.size(34.dp)
                                            ) {
                                                Text("⚙", color = Color(0xFF54D8F2))
                                            }
                                        }
                                    }
                                    Box(
                                        modifier = Modifier.weight(1f).fillMaxWidth()
                                            .background(Color.Black, RoundedCornerShape(8.dp))
                                    ) {
                                        VideoPlayerPanel(
                                            modifier = Modifier.fillMaxSize(),
                                            showStatusOverlay = true
                                        )
                                    }
                                    Surface(
                                        modifier = Modifier.fillMaxWidth().height(66.dp),
                                        shape = RoundedCornerShape(7.dp),
                                        color = Color(0xFF10202C),
                                        border = BorderStroke(1.dp, Color(0xFF1D7890))
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 7.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    "NOW TRANSMITTING",
                                                    color = Color(0xFF54D8F2),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.Bold
                                                )
                                                Text(
                                                    playingChannel?.let { "CH ${it.channelNumber}  •  ${it.name}" }
                                                        ?: "TIADA SALURAN DIPILIH",
                                                    color = Color.White,
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            Column(horizontalAlignment = Alignment.End) {
                                                Text("PLAYER STATUS", color = Color(0xFF8AA8B8), style = MaterialTheme.typography.labelSmall)
                                                Text(
                                                    if (M3uPlayer.playbackError.value.isNotBlank()) "ERROR"
                                                    else M3uPlayer.playbackStatus.value.uppercase().take(16),
                                                    color = if (M3uPlayer.playbackError.value.isNotBlank()) Color(0xFFFF7078) else Color(0xFF70E6A1),
                                                    style = MaterialTheme.typography.labelMedium,
                                                    fontWeight = FontWeight.Black
                                                )
                                            }
                                        }
                                    }
                                    Surface(
                                        modifier = Modifier.fillMaxWidth().height(28.dp),
                                        shape = RoundedCornerShape(5.dp),
                                        color = Color(0xFF063B50)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                "INFO  •  ${playingChannel?.name ?: "Sila pilih saluran"}   |   LIVE: $liveCount   |   DEAD: $deadCount   |   JUMLAH: ${playerChannels.size}",
                                                color = Color(0xFFB9F4FF),
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                                Surface(
                                    modifier = Modifier.weight(0.32f).fillMaxHeight(),
                                    shape = RoundedCornerShape(8.dp),
                                    color = Color(0xFF0B1824),
                                    border = BorderStroke(1.dp, Color(0xFF1D7890))
                                ) {
                                    Column(
                                        modifier = Modifier.fillMaxSize().padding(9.dp),
                                        verticalArrangement = Arrangement.spacedBy(7.dp)
                                    ) {
                                        Text(
                                            "BROADCAST DATA",
                                            color = Color(0xFF54D8F2),
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Black
                                        )
                                        HorizontalDivider(color = Color(0xFF1D7890))
                                        Surface(
                                            modifier = Modifier.fillMaxWidth(),
                                            shape = RoundedCornerShape(6.dp),
                                            color = Color(0xFF12364A)
                                        ) {
                                            Column(modifier = Modifier.padding(9.dp)) {
                                                Text("SALURAN AKTIF", color = Color(0xFF8AA8B8), style = MaterialTheme.typography.labelSmall)
                                                Text(
                                                    playingChannel?.name ?: "Belum dipilih",
                                                    color = Color.White,
                                                    style = MaterialTheme.typography.titleMedium,
                                                    fontWeight = FontWeight.Bold,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    playingChannel?.let { "CHANNEL NO. ${it.channelNumber}" } ?: "CHANNEL NO. --",
                                                    color = Color(0xFFFFD166),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        }
                                        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                            Column(
                                                modifier = Modifier.weight(1f).background(Color(0xFF123D32), RoundedCornerShape(6.dp)).padding(7.dp)
                                            ) {
                                                Text("LIVE", color = Color(0xFF70E6A1), style = MaterialTheme.typography.labelSmall)
                                                Text("$liveCount", color = Color.White, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black)
                                            }
                                            Column(
                                                modifier = Modifier.weight(1f).background(Color(0xFF45252B), RoundedCornerShape(6.dp)).padding(7.dp)
                                            ) {
                                                Text("DEAD", color = Color(0xFFFF929A), style = MaterialTheme.typography.labelSmall)
                                                Text("$deadCount", color = Color.White, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black)
                                            }
                                            Column(
                                                modifier = Modifier.weight(1f).background(Color(0xFF18354A), RoundedCornerShape(6.dp)).padding(7.dp)
                                            ) {
                                                Text("TOTAL", color = Color(0xFF8EDFFF), style = MaterialTheme.typography.labelSmall)
                                                Text("${playerChannels.size}", color = Color.White, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black)
                                            }
                                        }
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                "CHANNEL DIRECTORY",
                                                modifier = Modifier.weight(1f),
                                                color = Color(0xFFFFD166),
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.Bold
                                            )
                                            LandscapeCategorySelector()
                                        }
                                        HorizontalDivider(color = Color(0xFF1D7890))
                                        LazyColumn(
                                            state = playerListState,
                                            modifier = Modifier.weight(1f).fillMaxWidth(),
                                            verticalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            items(playerChannels, key = { it.id }) { channel ->
                                                Surface(
                                                    modifier = Modifier.fillMaxWidth().heightIn(min = 43.dp)
                                                        .onFocusChanged { if (it.isFocused) focusedChannelId = channel.id }
                                                        .clickable { playChannel(channel) },
                                                    shape = RoundedCornerShape(5.dp),
                                                    color = if (playingChannel?.id == channel.id) Color(0xFF164D59) else Color(0xFF122433),
                                                    border = BorderStroke(
                                                        if (playingChannel?.id == channel.id) 1.3.dp else 0.5.dp,
                                                        if (playingChannel?.id == channel.id) Color(0xFF54D8F2) else Color(0xFF29495B)
                                                    )
                                                ) {
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 5.dp),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                    ) {
                                                        if (channel.logo.isNotBlank()) {
                                                            AsyncImage(
                                                                model = channel.logo,
                                                                contentDescription = "Logo " + channel.name,
                                                                modifier = Modifier.size(27.dp),
                                                                contentScale = ContentScale.Fit
                                                            )
                                                        } else {
                                                            Box(
                                                                modifier = Modifier.size(27.dp).background(Color(0xFF29495B), RoundedCornerShape(4.dp)),
                                                                contentAlignment = Alignment.Center
                                                            ) {
                                                                Text(channel.name.take(1).uppercase(), color = Color.White, fontWeight = FontWeight.Bold)
                                                            }
                                                        }
                                                        Column(modifier = Modifier.weight(1f)) {
                                                            Text(
                                                                "CH ${channel.channelNumber}",
                                                                color = Color(0xFFFFD166),
                                                                style = MaterialTheme.typography.labelSmall,
                                                                fontWeight = FontWeight.Black
                                                            )
                                                            Text(
                                                                channel.name,
                                                                color = Color.White,
                                                                style = MaterialTheme.typography.labelSmall,
                                                                maxLines = 1,
                                                                overflow = TextOverflow.Ellipsis
                                                            )
                                                        }
                                                        if (playingChannel?.id == channel.id) {
                                                            Text("▶", color = Color(0xFF70E6A1))
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                        Text(
                                            "PAGE 100 / ${playerChannels.size} CHANNELS",
                                            color = Color(0xFF8AA8B8),
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        } else if (selectedLandscapeMode == "Multi-View") {
                            // MULTI-VIEW: DUA PEMAIN DI KIRI, CARIAN DAN GRID SALURAN DI KANAN.
                            val multiViewChannels = playerChannels.filter { channel ->
                                val queryMatch = multiViewSearch.isBlank() ||
                                    channel.name.contains(multiViewSearch, true) ||
                                    channel.channelNumber.toString().contains(multiViewSearch) ||
                                    channel.category.contains(multiViewSearch, true)
                                val filterMatch = when (multiViewFilter) {
                                    "Fav" -> channel.id in favoriteChannelIds
                                    "LIVE" -> streamStatus[channel.id]?.contains("LIVE", true) == true
                                    else -> true
                                }
                                queryMatch && filterMatch
                            }
                            Column(
                                modifier = Modifier.fillMaxSize().padding(padding)
                                    .background(MaterialTheme.colorScheme.background)
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalArrangement = Arrangement.spacedBy(7.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().height(38.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        "▣  M3U Studio",
                                        color = MaterialTheme.colorScheme.primary,
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.Black
                                    )
                                    Spacer(Modifier.width(12.dp))
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = MaterialTheme.colorScheme.surfaceVariant
                                    ) {
                                        Text(
                                            "MULTI-VIEW • 2-VIEW",
                                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                    Spacer(Modifier.weight(1f))
                                    OutlinedButton(
                                        onClick = { showExitConfirmation = true },
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 3.dp)
                                    ) { Text("EXIT") }
                                    Box {
                                        OutlinedButton(
                                            onClick = { showMultiViewLayoutMenu = true },
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 3.dp)
                                        ) { Text("▦  Layout") }
                                        DropdownMenu(
                                            expanded = showMultiViewLayoutMenu,
                                            onDismissRequest = { showMultiViewLayoutMenu = false }
                                        ) {
                                            landscapeModeOptions.forEach { mode ->
                                                DropdownMenuItem(
                                                    text = { Text(mode) },
                                                    onClick = {
                                                        selectedLandscapeMode = mode
                                                        showMultiViewLayoutMenu = false
                                                    }
                                                )
                                            }
                                        }
                                    }
                                    IconButton(onClick = { selectedTab = 2 }) {
                                        Text("⚙", color = MaterialTheme.colorScheme.primary,
                                            style = MaterialTheme.typography.titleLarge)
                                    }
                                }
                                Row(
                                    modifier = Modifier.fillMaxSize(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Column(
                                        modifier = Modifier.weight(0.66f).fillMaxHeight(),
                                        verticalArrangement = Arrangement.spacedBy(7.dp)
                                    ) {
                                        Surface(
                                            modifier = Modifier.weight(1f).fillMaxWidth(),
                                            shape = RoundedCornerShape(13.dp),
                                            color = Color.Black,
                                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                                        ) {
                                            VideoPlayerPanel(
                                                modifier = Modifier.fillMaxSize(),
                                                showStatusOverlay = true
                                            )
                                        }
                                        Row(
                                            modifier = Modifier.fillMaxWidth().height(104.dp),
                                            horizontalArrangement = Arrangement.spacedBy(9.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Surface(
                                                modifier = Modifier.width(235.dp).fillMaxHeight(),
                                                shape = RoundedCornerShape(10.dp),
                                                color = Color.Black,
                                                border = BorderStroke(
                                                    1.dp,
                                                    if (multiViewChannel != null) MaterialTheme.colorScheme.primary
                                                    else MaterialTheme.colorScheme.outline
                                                )
                                            ) {
                                                Box {
                                                    if (multiViewChannel != null) {
                                                        VideoPlayerPanel(
                                                            modifier = Modifier.fillMaxSize(),
                                                            playerOverride = M3uPlayer.getMultiViewPlayer(context),
                                                            showController = false,
                                                            showAuxiliaryOverlays = false
                                                        )
                                                    } else {
                                                        Box(
                                                            Modifier.fillMaxSize().background(Color(0xFF101522)),
                                                            contentAlignment = Alignment.Center
                                                        ) {
                                                            Text(
                                                                "Pemain kedua\nTekan lama kad saluran",
                                                                color = Color.White.copy(alpha = 0.75f),
                                                                textAlign = TextAlign.Center,
                                                                style = MaterialTheme.typography.labelMedium
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                            Column(
                                                modifier = Modifier.weight(1f),
                                                verticalArrangement = Arrangement.Center
                                            ) {
                                                Text(
                                                    "VIEW 2",
                                                    color = MaterialTheme.colorScheme.primary,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.Bold
                                                )
                                                Text(
                                                    multiViewChannel?.let { "CH ${it.channelNumber} • ${it.name}" }
                                                        ?: "Belum dipilih",
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    fontWeight = FontWeight.SemiBold,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    "Tekan lama kad untuk tukar",
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    style = MaterialTheme.typography.labelSmall
                                                )
                                            }
                                        }
                                    }
                                    Surface(
                                        modifier = Modifier.weight(0.34f).fillMaxHeight(),
                                        shape = RoundedCornerShape(14.dp),
                                        color = MaterialTheme.colorScheme.surface,
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                                    ) {
                                        Column(
                                            modifier = Modifier.fillMaxSize().padding(9.dp),
                                            verticalArrangement = Arrangement.spacedBy(7.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                OutlinedTextField(
                                                    value = multiViewSearch,
                                                    onValueChange = { multiViewSearch = it },
                                                    modifier = Modifier.weight(1f).height(45.dp),
                                                    placeholder = { Text("Cari saluran...", style = MaterialTheme.typography.labelMedium) },
                                                    leadingIcon = { Text("⌕") },
                                                    singleLine = true,
                                                    textStyle = MaterialTheme.typography.bodySmall,
                                                    shape = RoundedCornerShape(9.dp)
                                                )
                                                Spacer(Modifier.width(6.dp))
                                                LandscapeCategorySelector()
                                            }
                                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                listOf("Semua", "Fav", "LIVE").forEach { filter ->
                                                    FilterChip(
                                                        selected = multiViewFilter == filter,
                                                        onClick = { multiViewFilter = filter },
                                                        label = { Text(filter, style = MaterialTheme.typography.labelSmall) }
                                                    )
                                                }
                                            }
                                            LazyVerticalGrid(
                                                columns = GridCells.Fixed(2),
                                                modifier = Modifier.weight(1f).fillMaxWidth(),
                                                contentPadding = PaddingValues(bottom = 5.dp),
                                                horizontalArrangement = Arrangement.spacedBy(7.dp),
                                                verticalArrangement = Arrangement.spacedBy(7.dp)
                                            ) {
                                                items(multiViewChannels, key = { it.id }) { channel ->
                                                    val isMain = playingChannel?.id == channel.id
                                                    val isSecond = multiViewChannel?.id == channel.id
                                                    Surface(
                                                        modifier = Modifier.fillMaxWidth()
                                                            .height(105.dp)
                                                            .combinedClickable(
                                                                onClick = { playChannel(channel) },
                                                                onLongClick = {
                                                                    multiViewChannel = channel
                                                                    M3uPlayer.playMultiView(context, channel)
                                                                }
                                                            ),
                                                        shape = RoundedCornerShape(10.dp),
                                                        color = if (isMain) MaterialTheme.colorScheme.secondaryContainer
                                                            else MaterialTheme.colorScheme.surfaceVariant,
                                                        border = BorderStroke(
                                                            if (isMain || isSecond) 2.dp else 1.dp,
                                                            if (isMain || isSecond) MaterialTheme.colorScheme.primary
                                                            else MaterialTheme.colorScheme.outline
                                                        )
                                                    ) {
                                                        Box(Modifier.fillMaxSize()) {
                                                            Column(Modifier.fillMaxSize()) {
                                                                Box(
                                                                    modifier = Modifier.weight(1f).fillMaxWidth()
                                                                        .background(MaterialTheme.colorScheme.background),
                                                                    contentAlignment = Alignment.Center
                                                                ) {
                                                                    if (channel.logo.isNotBlank()) {
                                                                        AsyncImage(
                                                                            model = channel.logo,
                                                                            contentDescription = "Logo " + channel.name,
                                                                            modifier = Modifier.fillMaxSize().padding(8.dp),
                                                                            contentScale = ContentScale.Fit
                                                                        )
                                                                    } else {
                                                                        Text(
                                                                            channel.name.take(2).uppercase(),
                                                                            color = MaterialTheme.colorScheme.onSurface,
                                                                            style = MaterialTheme.typography.headlineSmall,
                                                                            fontWeight = FontWeight.Bold
                                                                        )
                                                                    }
                                                                }
                                                                Text(
                                                                    "CH ${channel.channelNumber} • ${channel.name}",
                                                                    modifier = Modifier.fillMaxWidth().padding(5.dp),
                                                                    color = MaterialTheme.colorScheme.onSurface,
                                                                    style = MaterialTheme.typography.labelSmall,
                                                                    fontWeight = FontWeight.SemiBold,
                                                                    maxLines = 1,
                                                                    overflow = TextOverflow.Ellipsis
                                                                )
                                                            }
                                                            if (isMain || isSecond) {
                                                                Surface(
                                                                    modifier = Modifier.align(Alignment.TopEnd).padding(4.dp),
                                                                    color = Color(0xFF16834B),
                                                                    shape = RoundedCornerShape(4.dp)
                                                                ) {
                                                                    Text(
                                                                        if (isMain) "MAIN" else "VIEW 2",
                                                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                                                                        color = Color.White,
                                                                        style = MaterialTheme.typography.labelSmall,
                                                                        fontWeight = FontWeight.Bold
                                                                    )
                                                                }
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                            Text(
                                                "Saluran: ${multiViewChannels.size}  •  Klik: utama  |  Tekan lama: View 2",
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                style = MaterialTheme.typography.labelSmall,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        } else if (selectedLandscapeMode == "Rich Center") {
                            // RICH CENTER: SENARAI SALURAN KIRI, PLAYER TENGAH, PANEL INFO KANAN
                            Row(
                                modifier = Modifier.fillMaxSize().padding(padding)
                                    .background(Color.Black).padding(6.dp),
                                horizontalArrangement = Arrangement.spacedBy(7.dp)
                            ) {
                                LandscapeNavRail(
                                    selectedTab = selectedTab,
                                    onTabSelected = { selectedTab = it },
                                    onFullscreen = {
                                        selectedTab = 0
                                        isFullscreen = true
                                    },
                                    compact = true,
                                    layoutOptions = landscapeModeOptions,
                                    selectedLayoutMode = selectedLandscapeMode,
                                    showLayoutMenu = showMultiViewLayoutMenu,
                                    onLayoutMenuToggle = { showMultiViewLayoutMenu = true },
                                    onLayoutMenuDismiss = { showMultiViewLayoutMenu = false },
                                    onLayoutSelected = { mode ->
                                        selectedLandscapeMode = mode
                                        showMultiViewLayoutMenu = false
                                    }
                                )
                                Surface(
                                    modifier = Modifier.weight(0.20f).fillMaxHeight(),
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                                ) {
                                    Column(Modifier.fillMaxSize().padding(7.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text("SALURAN",
                                                    color = MaterialTheme.colorScheme.primary,
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = FontWeight.Bold)
                                                Text("${playerChannels.size} tersedia",
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    style = MaterialTheme.typography.labelSmall)
                                            }
                                            LandscapeCategorySelector()
                                        }
                                        OutlinedTextField(
                                            value = richCenterSearch,
                                            onValueChange = { richCenterSearch = it },
                                            modifier = Modifier.fillMaxWidth().height(48.dp),
                                            placeholder = { Text("Cari saluran...", style = MaterialTheme.typography.labelSmall) },
                                            singleLine = true,
                                            textStyle = MaterialTheme.typography.labelSmall,
                                            shape = RoundedCornerShape(9.dp)
                                        )
                                        Spacer(Modifier.height(5.dp))
                                        val richCenterChannels = playerChannels.filter {
                                            richCenterSearch.isBlank() || it.name.contains(richCenterSearch, ignoreCase = true) ||
                                                it.channelNumber.toString().contains(richCenterSearch)
                                        }
                                        LazyColumn(
                                            state = playerListState,
                                            modifier = Modifier.weight(1f).fillMaxWidth(),
                                            verticalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            items(richCenterChannels, key = { it.id }) { channel ->
                                                Surface(
                                                    modifier = Modifier.fillMaxWidth()
                                                        .heightIn(min = 48.dp)
                                                        .onFocusChanged { if (it.isFocused) focusedChannelId = channel.id }
                                                        .clickable { playChannel(channel) },
                                                    shape = RoundedCornerShape(8.dp),
                                                    color = if (playingChannel?.id == channel.id)
                                                        MaterialTheme.colorScheme.secondaryContainer
                                                    else MaterialTheme.colorScheme.surfaceVariant,
                                                    border = BorderStroke(
                                                        if (playingChannel?.id == channel.id) 1.5.dp else 0.5.dp,
                                                        if (playingChannel?.id == channel.id) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.outline
                                                    )
                                                ) {
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth().padding(6.dp),
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        if (channel.logo.isNotBlank()) {
                                                            AsyncImage(
                                                                model = channel.logo,
                                                                contentDescription = "Logo " + channel.name,
                                                                modifier = Modifier.size(30.dp)
                                                                    .background(Color.White.copy(alpha = 0.045f), RoundedCornerShape(6.dp))
                                                                    .padding(2.dp),
                                                                contentScale = ContentScale.Fit
                                                            )
                                                        } else {
                                                            Box(
                                                                modifier = Modifier.size(30.dp)
                                                                    .background(Color(0xFF18212B), RoundedCornerShape(6.dp)),
                                                                contentAlignment = Alignment.Center
                                                            ) {
                                                                Text(channel.name.take(1).uppercase(),
                                                                    color = Color.White,
                                                                    fontWeight = FontWeight.Bold)
                                                            }
                                                        }
                                                        Spacer(Modifier.width(6.dp))
                                                        Column(modifier = Modifier.weight(1f)) {
                                                            Text(
                                                                channel.name,
                                                                color = MaterialTheme.colorScheme.onSurface,
                                                                style = MaterialTheme.typography.labelSmall,
                                                                fontWeight = FontWeight.SemiBold,
                                                                maxLines = 2,
                                                                overflow = TextOverflow.Ellipsis
                                                            )
                                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                                Text(
                                                                    "${channel.channelNumber}",
                                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                                    style = MaterialTheme.typography.labelSmall
                                                                )
                                                                if (playingChannel?.id == channel.id) {
                                                                    Text("  •  PLAYING", color = Color(0xFF22C55E),
                                                                        style = MaterialTheme.typography.labelSmall,
                                                                        fontWeight = FontWeight.Bold)
                                                                }
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                                Column(
                                    modifier = Modifier.weight(0.57f).fillMaxHeight()
                                        .background(Color.Black, RoundedCornerShape(12.dp))
                                ) {
                                    Box(
                                        modifier = Modifier.weight(1f).fillMaxWidth()
                                            .background(Color.Black, RoundedCornerShape(12.dp))
                                    ) {
                                        VideoPlayerPanel(
                                            modifier = Modifier.fillMaxSize(),
                                            showStatusOverlay = true
                                        )
                                    }
                                }
                                Surface(
                                    modifier = Modifier.weight(0.23f).fillMaxHeight(),
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                                ) {
                                    Column(
                                        modifier = Modifier.fillMaxSize().padding(9.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text("INFO & STATUS",
                                                modifier = Modifier.weight(1f),
                                                color = MaterialTheme.colorScheme.primary,
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.Bold)
                                            IconButton(
                                                onClick = { selectedTab = 2 },
                                                modifier = Modifier.size(34.dp)
                                            ) {
                                                Text("⚙", color = MaterialTheme.colorScheme.primary)
                                            }
                                        }
                                        Text("STATISTIK SALURAN",
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold)
                                        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                            Surface(
                                                modifier = Modifier.weight(1f),
                                                shape = RoundedCornerShape(8.dp),
                                                color = Color(0xFF123B2A)
                                            ) {
                                                Column(Modifier.padding(7.dp)) {
                                                    Text("LIVE", color = Color(0xFF9CF2B9),
                                                        style = MaterialTheme.typography.labelSmall)
                                                    Text("$liveCount", color = Color.White,
                                                        style = MaterialTheme.typography.titleMedium,
                                                        fontWeight = FontWeight.Bold)
                                                }
                                            }
                                            Surface(
                                                modifier = Modifier.weight(1f),
                                                shape = RoundedCornerShape(8.dp),
                                                color = Color(0xFF48252B)
                                            ) {
                                                Column(Modifier.padding(7.dp)) {
                                                    Text("DEAD", color = Color(0xFFFFB6BC),
                                                        style = MaterialTheme.typography.labelSmall)
                                                    Text("$deadCount", color = Color.White,
                                                        style = MaterialTheme.typography.titleMedium,
                                                        fontWeight = FontWeight.Bold)
                                                }
                                            }
                                        }
                                        Surface(
                                            modifier = Modifier.fillMaxWidth(),
                                            shape = RoundedCornerShape(8.dp),
                                            color = MaterialTheme.colorScheme.surfaceVariant
                                        ) {
                                            Column(Modifier.padding(9.dp)) {
                                                Text("JUMLAH SALURAN",
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    style = MaterialTheme.typography.labelSmall)
                                                Text("${channels.size}",
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                    style = MaterialTheme.typography.headlineSmall,
                                                    fontWeight = FontWeight.Bold)
                                            }
                                        }
                                        HorizontalDivider()
                                        Text("SEDANG DIMAINKAN",
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold)
                                        Text(
                                            playingChannel?.name ?: "Belum memilih saluran",
                                            color = MaterialTheme.colorScheme.onSurface,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 3,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            if (M3uPlayer.playbackError.value.isNotBlank())
                                                M3uPlayer.playbackError.value
                                            else M3uPlayer.playbackStatus.value,
                                            color = if (M3uPlayer.playbackError.value.isNotBlank())
                                                MaterialTheme.colorScheme.error
                                            else MaterialTheme.colorScheme.onSurfaceVariant,
                                            style = MaterialTheme.typography.labelSmall,
                                            maxLines = 4,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Spacer(Modifier.weight(1f))
                                        HorizontalDivider()
                                        Text("STATUS PEMAIN", color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                                        Text(
                                            if (M3uPlayer.playbackError.value.isNotBlank()) M3uPlayer.playbackError.value
                                            else M3uPlayer.playbackStatus.value,
                                            color = if (M3uPlayer.playbackError.value.isNotBlank()) MaterialTheme.colorScheme.error
                                                else MaterialTheme.colorScheme.onSurface,
                                            style = MaterialTheme.typography.labelSmall,
                                            maxLines = 3,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text("EPG tidak tersedia daripada playlist ini.",
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                        } else if (selectedLandscapeMode == "Minimal Floating") {
                            // MINIMAL FLOATING: PLAYER PENUH DENGAN PANEL SALURAN TERAPUNG DI SISI
                            Box(
                                modifier = Modifier.fillMaxSize().padding(padding)
                                    .background(Color.Black)
                            ) {
                                VideoPlayerPanel(
                                    modifier = Modifier.fillMaxSize(),
                                    showStatusOverlay = true
                                )
                                Surface(
                                    modifier = Modifier.align(Alignment.CenterStart)
                                        .padding(start = 14.dp).width(270.dp).fillMaxHeight(0.82f),
                                    shape = RoundedCornerShape(18.dp),
                                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                                ) {
                                    Column(
                                        Modifier.fillMaxSize().padding(10.dp),
                                        verticalArrangement = Arrangement.spacedBy(7.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text("PILIH SALURAN",
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.primary)
                                            IconButton(
                                                onClick = { selectedTab = 2 },
                                                modifier = Modifier.size(36.dp)
                                            ) {
                                                Text(
                                                    "⚙",
                                                    style = MaterialTheme.typography.titleLarge,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                            }
                                        }
                                        Text("${playerChannels.size} saluran tersedia",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        LazyColumn(
                                            state = playerListState,
                                            modifier = Modifier.fillMaxSize(),
                                            verticalArrangement = Arrangement.spacedBy(5.dp)
                                        ) {
                                            items(playerChannels, key = { it.id }) { channel ->
                                                var focused by remember(channel.id) { mutableStateOf(false) }
                                                Surface(
                                                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
                                                        .onFocusChanged { focused = it.isFocused }
                                                        .clickable { playChannel(channel) }
                                                        .focusable(),
                                                    shape = RoundedCornerShape(9.dp),
                                                    color = if (focused || playingChannel?.id == channel.id)
                                                        MaterialTheme.colorScheme.secondaryContainer
                                                    else MaterialTheme.colorScheme.surfaceVariant,
                                                    border = BorderStroke(
                                                        if (playingChannel?.id == channel.id) 1.dp else 0.7.dp,
                                                        if (playingChannel?.id == channel.id) MaterialTheme.colorScheme.primary
                                                        else MaterialTheme.colorScheme.outline
                                                    )
                                                ) {
                                                    Row(
                                                        Modifier.fillMaxWidth().padding(horizontal = 9.dp, vertical = 7.dp),
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        if (channel.logo.isNotBlank()) {
                                                            AsyncImage(
                                                                model = channel.logo,
                                                                contentDescription = "Logo " + channel.name,
                                                                modifier = Modifier.size(34.dp),
                                                                contentScale = ContentScale.Fit
                                                            )
                                                        } else {
                                                            Box(
                                                                modifier = Modifier.size(34.dp)
                                                                    .background(Color(0xFF18212B), RoundedCornerShape(6.dp)),
                                                                contentAlignment = Alignment.Center
                                                            ) {
                                                                Text(channel.name.take(1).uppercase(), color = Color.White,
                                                                    fontWeight = FontWeight.Bold)
                                                            }
                                                        }
                                                        Column(modifier = Modifier.weight(1f)) {
                                                            Text("${channel.channelNumber}",
                                                                color = MaterialTheme.colorScheme.primary,
                                                                fontWeight = FontWeight.Bold)
                                                            Text(channel.name,
                                                                color = MaterialTheme.colorScheme.onSurface,
                                                                fontWeight = FontWeight.Medium,
                                                                maxLines = 2, overflow = TextOverflow.Ellipsis)
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        } else {
                        Row(
                            modifier = Modifier.fillMaxSize()
                                .padding(padding).padding(4.dp),
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            if (selectedLandscapeMode != "Cinema Mode") {
                                LandscapeNavRail(
                                    selectedTab = selectedTab,
                                    onTabSelected = { selectedTab = it },
                                    onFullscreen = {
                                        selectedTab = 0
                                        isFullscreen = true
                                    },
                                    compact = selectedLandscapeMode == "Minimal Floating",
                                    layoutOptions = landscapeModeOptions,
                                    selectedLayoutMode = selectedLandscapeMode,
                                    showLayoutMenu = showMultiViewLayoutMenu,
                                    onLayoutMenuToggle = { showMultiViewLayoutMenu = true },
                                    onLayoutMenuDismiss = { showMultiViewLayoutMenu = false },
                                    onLayoutSelected = { mode ->
                                        selectedLandscapeMode = mode
                                        showMultiViewLayoutMenu = false
                                    }
                                )
                            }
                            if (selectedLandscapeMode == "Dashboard Mode") {
                                // DASHBOARD: PLAYER UTAMA DI TENGAH, PANEL STATISTIK/SALURAN DI KANAN
                            // PANEL KANAN: VIDEO PLAYER - 60%
                            Box(
                                modifier = Modifier.weight(1f - landscapeListWeight).fillMaxHeight()
                                    .background(Color.Black)
                            ) {
                                VideoPlayerPanel(
                                    modifier = Modifier.fillMaxSize(),
                                    showStatusOverlay = true
                                )
                                Surface(
                                    modifier = Modifier.align(Alignment.TopStart).padding(8.dp),
                                    shape = RoundedCornerShape(50),
                                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f))
                                ) {
                                    IconButton(
                                        onClick = { selectedTab = 2 },
                                        modifier = Modifier.size(38.dp)
                                    ) {
                                        Text(
                                            "⚙",
                                            style = MaterialTheme.typography.titleMedium,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                            }
                            // PANEL KIRI: MENU SALURAN
                            Column(
                                modifier = Modifier.weight(landscapeListWeight).fillMaxHeight(),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                if (selectedLandscapeMode == "Dashboard Mode") {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        Surface(
                                            modifier = Modifier.weight(1f),
                                            shape = RoundedCornerShape(8.dp),
                                            color = Color(0xFF123B2A)
                                        ) {
                                            Column(Modifier.padding(horizontal = 8.dp, vertical = 5.dp)) {
                                                Text("LIVE", style = MaterialTheme.typography.labelSmall, color = Color(0xFF9CF2B9))
                                                Text("$liveCount", style = MaterialTheme.typography.titleMedium,
                                                    fontWeight = FontWeight.Bold, color = Color.White)
                                            }
                                        }
                                        Surface(
                                            modifier = Modifier.weight(1f),
                                            shape = RoundedCornerShape(8.dp),
                                            color = Color(0xFF48252B)
                                        ) {
                                            Column(Modifier.padding(horizontal = 8.dp, vertical = 5.dp)) {
                                                Text("DEAD", style = MaterialTheme.typography.labelSmall, color = Color(0xFFFFB6BC))
                                                Text("$deadCount", style = MaterialTheme.typography.titleMedium,
                                                    fontWeight = FontWeight.Bold, color = Color.White)
                                            }
                                        }
                                        Surface(
                                            modifier = Modifier.weight(1f),
                                            shape = RoundedCornerShape(8.dp),
                                            color = MaterialTheme.colorScheme.surfaceVariant
                                        ) {
                                            Column(Modifier.padding(horizontal = 8.dp, vertical = 5.dp)) {
                                                Text("SALURAN", style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                Text("${channels.size}", style = MaterialTheme.typography.titleMedium,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.onSurface)
                                            }
                                        }
                                    }
                                }
                                if (selectedLandscapeMode == "Channel Focus") {
                                    Text(
                                        "PILIH SALURAN",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(start = 4.dp, top = 2.dp)
                                    )
                                }
                                // BAR LANDSКAP: CARIAN 50% + MAKLUMAT SALURAN 50%
                                Row(
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 38.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        modifier = Modifier.weight(1f).fillMaxWidth()
                                            .padding(end = 5.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            "⌕",
                                            style = MaterialTheme.typography.titleLarge,
                                            color = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.padding(horizontal = 5.dp)
                                        )
                                        BasicTextField(
                                            value = channelSearch,
                                            onValueChange = { channelSearch = it },
                                            modifier = Modifier.weight(1f).fillMaxWidth()
                                                .padding(vertical = 8.dp)
                                                .searchDpadNavigation(searchFocusManager),
                                            singleLine = true,
                                            textStyle = MaterialTheme.typography.labelSmall.copy(
                                                color = MaterialTheme.colorScheme.onSurface
                                            ),
                                            decorationBox = { innerTextField ->
                                                Box {
                                                    if (channelSearch.isEmpty()) {
                                                        Text(
                                                            "Cari saluran...",
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                                        )
                                                    }
                                                    innerTextField()
                                                }
                                            }
                                        )
                                        if (channelSearch.isNotEmpty()) {
                                            IconButton(
                                                onClick = { channelSearch = "" },
                                                modifier = Modifier.size(28.dp)
                                            ) {
                                                Text("✕", style = MaterialTheme.typography.labelSmall)
                                            }
                                        }
                                    }

                                    Row(
                                        modifier = Modifier.weight(1f).fillMaxWidth()
                                            .padding(start = 5.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                                            Column(
                                                modifier = Modifier.fillMaxWidth()
                                                    .clickable { showStatusMenu = true }
                                                    .padding(vertical = 2.dp)
                                            ) {
                                                Text(
                                                    playingChannel?.name ?: "Tiada saluran dimainkan",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    if (M3uPlayer.playbackError.value.isNotBlank())
                                                        M3uPlayer.playbackError.value
                                                    else M3uPlayer.playbackStatus.value,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = if (M3uPlayer.playbackError.value.isNotBlank())
                                                        MaterialTheme.colorScheme.error
                                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            DropdownMenu(
                                                expanded = showStatusMenu,
                                                onDismissRequest = { showStatusMenu = false }
                                            ) {
                                                DropdownMenuItem(
                                                    text = {
                                                        Column {
                                                            Text(
                                                                playingChannel?.name ?: "Tiada saluran dipilih",
                                                                fontWeight = FontWeight.Bold,
                                                                maxLines = 1,
                                                                overflow = TextOverflow.Ellipsis
                                                            )
                                                            Text(
                                                                M3uPlayer.playbackStatus.value,
                                                                style = MaterialTheme.typography.bodySmall,
                                                                color = MaterialTheme.colorScheme.primary
                                                            )
                                                        }
                                                    },
                                                    onClick = { showStatusMenu = false }
                                                )
                                                if (M3uPlayer.playbackError.value.isNotBlank()) {
                                                    DropdownMenuItem(
                                                        text = {
                                                            Text(
                                                                M3uPlayer.playbackError.value,
                                                                color = MaterialTheme.colorScheme.error,
                                                                maxLines = 4,
                                                                overflow = TextOverflow.Ellipsis
                                                            )
                                                        },
                                                        onClick = {
                                                            showPlaybackError = !showPlaybackError
                                                            showStatusMenu = false
                                                        }
                                                    )
                                                    DropdownMenuItem(
                                                        text = { Text("Salin Log Diagnostik") },
                                                        onClick = {
                                                            val report = """
NT-USER M3U STUDIO - LAPORAN DIAGNOSTIK
Saluran: ${playingChannel?.name ?: "-"}
URL: ${redactStreamUrl(playingChannel?.url)}
Status: ${M3uPlayer.playbackStatus.value}
Ralat: ${M3uPlayer.playbackError.value}
Diagnostik: ${M3uPlayer.playbackDiagnostics.value}
""".trimIndent()
                                                            clipboardManager.setText(AnnotatedString(report))
                                                            Toast.makeText(context, "Laporan disalin", Toast.LENGTH_SHORT).show()
                                                            showStatusMenu = false
                                                        }
                                                    )
                                                } else {
                                                    DropdownMenuItem(
                                                        text = { Text("Tiada mesej ralat") },
                                                        onClick = { showStatusMenu = false }
                                                    )
                                                }
                                            }
                                        }

                                        Box {
                                            IconButton(
                                                onClick = { showSortMenu = true },
                                                modifier = Modifier.size(30.dp)
                                            ) {
                                                Text("⇅", style = MaterialTheme.typography.titleMedium)
                                            }
                                            DropdownMenu(
                                                expanded = showSortMenu,
                                                onDismissRequest = { showSortMenu = false }
                                            ) {
                                                listOf("No Channel", "A-Z", "Z-A", "Kategori").forEach { option ->
                                                    DropdownMenuItem(
                                                        text = { Text(option) },
                                                        onClick = {
                                                            sortMode = option
                                                            showSortMenu = false
                                                        }
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }

                                if (selectedLandscapeMode != "Minimal Floating") {
                                    // KATEGORI
                                    Row(
                                        modifier = Modifier.fillMaxWidth()
                                            .horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        visiblePlayerCategoryNames.forEach { category ->
                                            FilterChip(
                                                selected = selectedCategoryFilter == category,
                                                onClick = { selectedCategoryFilter = category },
                                                modifier = Modifier.heightIn(min = 27.dp),
                                                label = {
                                                    Text(
                                                        category,
                                                        maxLines = 1,
                                                        style = MaterialTheme.typography.labelSmall
                                                    )
                                                }
                                            )
                                        }
                                    }
                                    TextButton(
                                        onClick = { showCategoryVisibilityDialog = true },
                                        contentPadding = PaddingValues(horizontal = 5.dp)
                                    ) { Text("👁") }
                                }

                                Text(
                                    "${playerChannels.size} saluran",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )

                                LazyColumn(
                                    state = playerListState,
                                    modifier = Modifier.fillMaxWidth().weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(1.dp)
                                ) {
                                    if (playerChannels.isEmpty()) {
                                        item {
                                            MinimalEmptyState(
                                                if (channels.isEmpty())
                                                    "Belum ada saluran. Import M3U melalui Playlist."
                                                else "Tiada saluran ditemui."
                                            )
                                        }
                                    }

                                    items(playerChannels, key = { it.id }) { channel ->
                                        val isCurrent = playingChannel?.id == channel.id
                                        val status = streamStatus[channel.id]
                                        var hasTvFocus by remember(channel.id) { mutableStateOf(false) }

                                        SwipeToRevealDelete(
                                            onDelete = {
                                                deleteChannelsKeepingNavigation(setOf(channel.id))
                                                Toast.makeText(context, "Saluran dipadam", Toast.LENGTH_SHORT).show()
                                            }
                                        ) {
                                        Surface(
                                            shape = RoundedCornerShape(
                                                if (selectedLandscapeMode == "Channel Focus") 10.dp else 7.dp
                                            ),
                                            color = if (hasTvFocus)
                                                MaterialTheme.colorScheme.primaryContainer
                                            else if (isCurrent)
                                                MaterialTheme.colorScheme.surfaceVariant
                                            else MaterialTheme.colorScheme.surface,
                                            border = BorderStroke(
                                                if (isCurrent) 1.3.dp else 0.5.dp,
                                                if (isCurrent) MaterialTheme.colorScheme.secondary
                                                else MaterialTheme.colorScheme.outline
                                            ),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth()
                                                    .padding(
                                                        horizontal = if (selectedLandscapeMode == "Channel Focus") 8.dp else 4.dp,
                                                        vertical = if (selectedLandscapeMode == "Channel Focus") 5.dp else 2.dp
                                                    ),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                if (channel.logo.isNotBlank()) {
                                                    AsyncImage(
                                                        model = channel.logo,
                                                        contentDescription = "Logo " + channel.name,
                                                        modifier = Modifier.size(30.dp),
                                                        contentScale = ContentScale.Fit
                                                    )
                                                } else {
                                                    Box(
                                                        modifier = Modifier.size(30.dp)
                                                            .background(Color(0xFF18212B), RoundedCornerShape(6.dp)),
                                                        contentAlignment = Alignment.Center
                                                    ) {
                                                        Text(channel.name.take(1).uppercase(), color = Color.White,
                                                            fontWeight = FontWeight.Bold)
                                                    }
                                                }
                                                Column(
                                                    modifier = Modifier.weight(1f)
                                                        .clickable { playChannel(channel) }
                                                        .onFocusChanged { hasTvFocus = it.isFocused; if (it.isFocused) focusedChannelId = channel.id }
                                                        .focusable()
                                                        .padding(horizontal = 2.dp, vertical = 1.dp)
                                                ) {
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                                                    ) {
                                                        Text(
                                                            "${channel.channelNumber}",
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = MaterialTheme.colorScheme.primary
                                                        )
                                                        val (cleanChannelName, qualityTag) = remember(channel.name) {
                                                            channelNameParts(channel.name)
                                                        }
                                                        Text(
                                                            cleanChannelName,
                                                            modifier = Modifier.weight(1f, fill = qualityTag.isBlank()),
                                                            style = MaterialTheme.typography.bodySmall,
                                                            fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                                                            color = if (isCurrent) MaterialTheme.colorScheme.primary
                                                            else MaterialTheme.colorScheme.onSurface,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                        if (isCurrent) {
                                                            Text("●", color = MaterialTheme.colorScheme.primary,
                                                                style = MaterialTheme.typography.labelSmall)
                                                        }
                                                    }
                                                    Text(
                                                        channel.category.ifBlank { "Uncategorized" },
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }

                                            }
                                        }
                                        }
                                    }
                                }
                            }

                            } else {
                            // PANEL KIRI: MENU SALURAN
                            Column(
                                modifier = Modifier.weight(landscapeListWeight).fillMaxHeight(),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                if (selectedLandscapeMode == "Dashboard Mode") {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        Surface(
                                            modifier = Modifier.weight(1f),
                                            shape = RoundedCornerShape(8.dp),
                                            color = Color(0xFF123B2A)
                                        ) {
                                            Column(Modifier.padding(horizontal = 8.dp, vertical = 5.dp)) {
                                                Text("LIVE", style = MaterialTheme.typography.labelSmall, color = Color(0xFF9CF2B9))
                                                Text("$liveCount", style = MaterialTheme.typography.titleMedium,
                                                    fontWeight = FontWeight.Bold, color = Color.White)
                                            }
                                        }
                                        Surface(
                                            modifier = Modifier.weight(1f),
                                            shape = RoundedCornerShape(8.dp),
                                            color = Color(0xFF48252B)
                                        ) {
                                            Column(Modifier.padding(horizontal = 8.dp, vertical = 5.dp)) {
                                                Text("DEAD", style = MaterialTheme.typography.labelSmall, color = Color(0xFFFFB6BC))
                                                Text("$deadCount", style = MaterialTheme.typography.titleMedium,
                                                    fontWeight = FontWeight.Bold, color = Color.White)
                                            }
                                        }
                                        Surface(
                                            modifier = Modifier.weight(1f),
                                            shape = RoundedCornerShape(8.dp),
                                            color = MaterialTheme.colorScheme.surfaceVariant
                                        ) {
                                            Column(Modifier.padding(horizontal = 8.dp, vertical = 5.dp)) {
                                                Text("SALURAN", style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                Text("${channels.size}", style = MaterialTheme.typography.titleMedium,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.onSurface)
                                            }
                                        }
                                    }
                                }
                                if (selectedLandscapeMode == "Channel Focus") {
                                    Text(
                                        "PILIH SALURAN",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(start = 4.dp, top = 2.dp)
                                    )
                                }
                                // BAR LANDSКAP: CARIAN 50% + MAKLUMAT SALURAN 50%
                                Row(
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 38.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        modifier = Modifier.weight(1f).fillMaxWidth()
                                            .padding(end = 5.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            "⌕",
                                            style = MaterialTheme.typography.titleLarge,
                                            color = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.padding(horizontal = 5.dp)
                                        )
                                        BasicTextField(
                                            value = channelSearch,
                                            onValueChange = { channelSearch = it },
                                            modifier = Modifier.weight(1f).fillMaxWidth()
                                                .padding(vertical = 8.dp)
                                                .searchDpadNavigation(searchFocusManager),
                                            singleLine = true,
                                            textStyle = MaterialTheme.typography.labelSmall.copy(
                                                color = MaterialTheme.colorScheme.onSurface
                                            ),
                                            decorationBox = { innerTextField ->
                                                Box {
                                                    if (channelSearch.isEmpty()) {
                                                        Text(
                                                            "Cari saluran...",
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                                        )
                                                    }
                                                    innerTextField()
                                                }
                                            }
                                        )
                                        if (channelSearch.isNotEmpty()) {
                                            IconButton(
                                                onClick = { channelSearch = "" },
                                                modifier = Modifier.size(28.dp)
                                            ) {
                                                Text("✕", style = MaterialTheme.typography.labelSmall)
                                            }
                                        }
                                    }

                                    Row(
                                        modifier = Modifier.weight(1f).fillMaxWidth()
                                            .padding(start = 5.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                                            Column(
                                                modifier = Modifier.fillMaxWidth()
                                                    .clickable { showStatusMenu = true }
                                                    .padding(vertical = 2.dp)
                                            ) {
                                                Text(
                                                    playingChannel?.name ?: "Tiada saluran dimainkan",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    if (M3uPlayer.playbackError.value.isNotBlank())
                                                        M3uPlayer.playbackError.value
                                                    else M3uPlayer.playbackStatus.value,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = if (M3uPlayer.playbackError.value.isNotBlank())
                                                        MaterialTheme.colorScheme.error
                                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            DropdownMenu(
                                                expanded = showStatusMenu,
                                                onDismissRequest = { showStatusMenu = false }
                                            ) {
                                                DropdownMenuItem(
                                                    text = {
                                                        Column {
                                                            Text(
                                                                playingChannel?.name ?: "Tiada saluran dipilih",
                                                                fontWeight = FontWeight.Bold,
                                                                maxLines = 1,
                                                                overflow = TextOverflow.Ellipsis
                                                            )
                                                            Text(
                                                                M3uPlayer.playbackStatus.value,
                                                                style = MaterialTheme.typography.bodySmall,
                                                                color = MaterialTheme.colorScheme.primary
                                                            )
                                                        }
                                                    },
                                                    onClick = { showStatusMenu = false }
                                                )
                                                if (M3uPlayer.playbackError.value.isNotBlank()) {
                                                    DropdownMenuItem(
                                                        text = {
                                                            Text(
                                                                M3uPlayer.playbackError.value,
                                                                color = MaterialTheme.colorScheme.error,
                                                                maxLines = 4,
                                                                overflow = TextOverflow.Ellipsis
                                                            )
                                                        },
                                                        onClick = {
                                                            showPlaybackError = !showPlaybackError
                                                            showStatusMenu = false
                                                        }
                                                    )
                                                    DropdownMenuItem(
                                                        text = { Text("Salin Log Diagnostik") },
                                                        onClick = {
                                                            val report = """
NT-USER M3U STUDIO - LAPORAN DIAGNOSTIK
Saluran: ${playingChannel?.name ?: "-"}
URL: ${redactStreamUrl(playingChannel?.url)}
Status: ${M3uPlayer.playbackStatus.value}
Ralat: ${M3uPlayer.playbackError.value}
Diagnostik: ${M3uPlayer.playbackDiagnostics.value}
""".trimIndent()
                                                            clipboardManager.setText(AnnotatedString(report))
                                                            Toast.makeText(context, "Laporan disalin", Toast.LENGTH_SHORT).show()
                                                            showStatusMenu = false
                                                        }
                                                    )
                                                } else {
                                                    DropdownMenuItem(
                                                        text = { Text("Tiada mesej ralat") },
                                                        onClick = { showStatusMenu = false }
                                                    )
                                                }
                                            }
                                        }

                                        Box {
                                            IconButton(
                                                onClick = { showSortMenu = true },
                                                modifier = Modifier.size(30.dp)
                                            ) {
                                                Text("⇅", style = MaterialTheme.typography.titleMedium)
                                            }
                                            DropdownMenu(
                                                expanded = showSortMenu,
                                                onDismissRequest = { showSortMenu = false }
                                            ) {
                                                listOf("No Channel", "A-Z", "Z-A", "Kategori").forEach { option ->
                                                    DropdownMenuItem(
                                                        text = { Text(option) },
                                                        onClick = {
                                                            sortMode = option
                                                            showSortMenu = false
                                                        }
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }

                                if (selectedLandscapeMode != "Minimal Floating") {
                                    // KATEGORI
                                    Row(
                                        modifier = Modifier.fillMaxWidth()
                                            .horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        allCategoryNames.forEach { category ->
                                            FilterChip(
                                                selected = selectedCategoryFilter == category,
                                                onClick = { selectedCategoryFilter = category },
                                                modifier = Modifier.heightIn(min = 27.dp),
                                                label = {
                                                    Text(
                                                        category,
                                                        maxLines = 1,
                                                        style = MaterialTheme.typography.labelSmall
                                                    )
                                                }
                                            )
                                        }
                                    }
                                }

                                Text(
                                    "${playerChannels.size} saluran",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )

                                LazyColumn(
                                    state = playerListState,
                                    modifier = Modifier.fillMaxWidth().weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(1.dp)
                                ) {
                                    if (playerChannels.isEmpty()) {
                                        item {
                                            MinimalEmptyState(
                                                if (channels.isEmpty())
                                                    "Belum ada saluran. Import M3U melalui Playlist."
                                                else "Tiada saluran ditemui."
                                            )
                                        }
                                    }

                                    items(playerChannels, key = { it.id }) { channel ->
                                        val isCurrent = playingChannel?.id == channel.id
                                        val status = streamStatus[channel.id]
                                        var hasTvFocus by remember(channel.id) { mutableStateOf(false) }

                                        SwipeToRevealDelete(
                                            onDelete = {
                                                deleteChannelsKeepingNavigation(setOf(channel.id))
                                                Toast.makeText(context, "Saluran dipadam", Toast.LENGTH_SHORT).show()
                                            }
                                        ) {
                                        Surface(
                                            shape = RoundedCornerShape(
                                                if (selectedLandscapeMode == "Channel Focus") 10.dp else 7.dp
                                            ),
                                            color = if (hasTvFocus)
                                                MaterialTheme.colorScheme.primaryContainer
                                            else if (isCurrent)
                                                MaterialTheme.colorScheme.surfaceVariant
                                            else MaterialTheme.colorScheme.surface,
                                            border = BorderStroke(
                                                if (isCurrent) 1.3.dp else 0.5.dp,
                                                if (isCurrent) MaterialTheme.colorScheme.secondary
                                                else MaterialTheme.colorScheme.outline
                                            ),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth()
                                                    .padding(
                                                        horizontal = if (selectedLandscapeMode == "Channel Focus") 8.dp else 4.dp,
                                                        vertical = if (selectedLandscapeMode == "Channel Focus") 5.dp else 2.dp
                                                    ),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                if (channel.logo.isNotBlank()) {
                                                    AsyncImage(
                                                        model = channel.logo,
                                                        contentDescription = "Logo " + channel.name,
                                                        modifier = Modifier.size(30.dp),
                                                        contentScale = ContentScale.Fit
                                                    )
                                                } else {
                                                    Box(
                                                        modifier = Modifier.size(30.dp)
                                                            .background(Color(0xFF18212B), RoundedCornerShape(6.dp)),
                                                        contentAlignment = Alignment.Center
                                                    ) {
                                                        Text(channel.name.take(1).uppercase(), color = Color.White,
                                                            fontWeight = FontWeight.Bold)
                                                    }
                                                }
                                                Column(
                                                    modifier = Modifier.weight(1f)
                                                        .clickable { playChannel(channel) }
                                                        .onFocusChanged { hasTvFocus = it.isFocused }
                                                        .focusable()
                                                        .padding(horizontal = 2.dp, vertical = 1.dp)
                                                ) {
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                                                    ) {
                                                        Text(
                                                            "${channel.channelNumber}",
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = MaterialTheme.colorScheme.primary
                                                        )
                                                        val (cleanChannelName, qualityTag) = remember(channel.name) {
                                                            channelNameParts(channel.name)
                                                        }
                                                        Text(
                                                            cleanChannelName,
                                                            modifier = Modifier.weight(1f, fill = qualityTag.isBlank()),
                                                            style = MaterialTheme.typography.bodySmall,
                                                            fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                                                            color = if (isCurrent) MaterialTheme.colorScheme.primary
                                                            else MaterialTheme.colorScheme.onSurface,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                        if (isCurrent) {
                                                            Text("●", color = MaterialTheme.colorScheme.primary,
                                                                style = MaterialTheme.typography.labelSmall)
                                                        }
                                                    }
                                                    Text(
                                                        channel.category.ifBlank { "Uncategorized" },
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }

                                            }
                                        }
                                        }
                                    }
                                }
                            }

                            // PANEL KANAN: VIDEO PLAYER - 60%
                            Box(
                                modifier = Modifier.weight(1f - landscapeListWeight).fillMaxHeight()
                                    .background(Color.Black)
                            ) {
                                VideoPlayerPanel(
                                    modifier = Modifier.fillMaxSize(),
                                    showStatusOverlay = true
                                )
                                Surface(
                                    modifier = Modifier.align(Alignment.TopStart).padding(8.dp),
                                    shape = RoundedCornerShape(50),
                                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f))
                                ) {
                                    IconButton(
                                        onClick = { selectedTab = 2 },
                                        modifier = Modifier.size(38.dp)
                                    ) {
                                        Text(
                                            "⚙",
                                            style = MaterialTheme.typography.titleMedium,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                            }
                            }
                        }
                        }
                    } else {
                        // PORTRAIT: SUSUN ATUR ASAL
                        Column(
                            modifier = Modifier.fillMaxSize().padding(padding)
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            VideoPlayerPanel(
                                modifier = Modifier.fillMaxWidth().height(205.dp)
                            )
                            Surface(
                                shape = RoundedCornerShape(9.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    val currentPlayerIndex = playerChannels.indexOfFirst {
                                        it.id == playingChannel?.id
                                    }
                                    val nextPlayerChannel = when {
                                        playerChannels.isEmpty() -> null
                                        currentPlayerIndex >= 0 && currentPlayerIndex < playerChannels.lastIndex ->
                                            playerChannels[currentPlayerIndex + 1]
                                        currentPlayerIndex == playerChannels.lastIndex -> playerChannels.first()
                                        else -> playerChannels.first()
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            playingChannel?.name ?: "Tiada saluran dipilih",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Surface(
                                            shape = RoundedCornerShape(999.dp),
                                            color = Color(0xFF1E8E3E).copy(alpha = 0.16f)
                                        ) {
                                            Text(
                                                "LIVE",
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = Color(0xFF34A853)
                                            )
                                        }
                                        Text(
                                            M3uPlayer.playbackStatus.value,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1
                                        )
                                        IconButton(
                                            onClick = { nextPlayerChannel?.let { playChannel(it) } },
                                            enabled = nextPlayerChannel != null,
                                            modifier = Modifier.size(30.dp)
                                        ) {
                                            Text("⏭", style = MaterialTheme.typography.titleSmall,
                                                color = if (nextPlayerChannel != null) MaterialTheme.colorScheme.primary
                                                else MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                    if (M3uPlayer.playbackError.value.isNotBlank()) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            TextButton(
                                                onClick = { showPlaybackError = !showPlaybackError }
                                            ) {
                                                Text(
                                                    if (showPlaybackError) "Tutup Ralat"
                                                    else "Lihat Ralat"
                                                )
                                            }
                                            if (playingChannel != null) {
                                                TextButton(onClick = {
                                                    val report = """
NT-USER M3U STUDIO - LAPORAN DIAGNOSTIK
Saluran: ${playingChannel?.name ?: "-"}
URL: ${redactStreamUrl(playingChannel?.url)}
Status: ${M3uPlayer.playbackStatus.value}
Ralat: ${M3uPlayer.playbackError.value}
Diagnostik: ${M3uPlayer.playbackDiagnostics.value}
""".trimIndent()
                                                    clipboardManager.setText(AnnotatedString(report))
                                                    Toast.makeText(
                                                        context, "Laporan disalin",
                                                        Toast.LENGTH_SHORT
                                                    ).show()
                                                }) { Text("Salin Log") }
                                            }
                                        }
                                    }
                                    if (
                                        showPlaybackError &&
                                        M3uPlayer.playbackError.value.isNotBlank()
                                    ) {
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = MaterialTheme.colorScheme.surfaceVariant,
                                            modifier = Modifier.fillMaxWidth().heightIn(max = 68.dp)
                                        ) {
                                            Text(
                                                M3uPlayer.playbackError.value,
                                                color = MaterialTheme.colorScheme.error,
                                                style = MaterialTheme.typography.bodySmall,
                                                modifier = Modifier.padding(8.dp)
                                                    .verticalScroll(rememberScrollState())
                                            )
                                        }
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                FilterChip(
                                    selected = selectedCategoryFilter == "Semua",
                                    onClick = { selectedCategoryFilter = "Semua" },
                                    label = { Text("Semua") }
                                )
                                FilterChip(
                                    selected = selectedCategoryFilter == "Kegemaran",
                                    onClick = { selectedCategoryFilter = "Kegemaran" },
                                    label = { Text("Fav") }
                                )
                                FilterChip(
                                    selected = selectedCategoryFilter == "Terkini",
                                    onClick = { selectedCategoryFilter = "Terkini" },
                                    label = { Text("Recent") }
                                )
                                visiblePlayerCategoryNames.forEach { category ->
                                    FilterChip(
                                        selected = selectedCategoryFilter == category,
                                        onClick = { selectedCategoryFilter = category },
                                        modifier = Modifier.combinedClickable(
                                            onClick = { selectedCategoryFilter = category },
                                            onLongClick = { showCategoryOrderDialog = true }
                                        ),
                                        label = { Text(category, maxLines = 1) }
                                    )
                                }
                                TextButton(
                                    onClick = { showCategoryVisibilityDialog = true },
                                    contentPadding = PaddingValues(horizontal = 5.dp)
                                ) { Text("👁") }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    modifier = Modifier.width(154.dp).height(40.dp)
                                        .searchDpadNavigation(searchFocusManager),
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxSize().padding(horizontal = 9.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text("⌕", style = MaterialTheme.typography.titleMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Spacer(Modifier.width(6.dp))
                                        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                                            BasicTextField(
                                                value = channelSearch,
                                                onValueChange = { channelSearch = it },
                                                singleLine = true,
                                                textStyle = MaterialTheme.typography.bodySmall.copy(
                                                    color = MaterialTheme.colorScheme.onSurface
                                                ),
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                            if (channelSearch.isEmpty()) {
                                                Text("Cari saluran", style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            }
                                        }
                                        if (channelSearch.isNotEmpty()) {
                                            IconButton(onClick = { channelSearch = "" },
                                                modifier = Modifier.size(24.dp)) {
                                                Text("×", style = MaterialTheme.typography.titleSmall)
                                            }
                                        }
                                    }
                                }
                                listOf("AUDIO", "DASH", "DEAD", "DRM", "HLS", "LIVE", "MKV", "MP4", "RTMP", "TS", "OTHER").forEach { filter ->
                                    FilterChip(
                                        selected = playerQuickFilter == filter,
                                        onClick = { playerQuickFilter = if (playerQuickFilter == filter) "Semua" else filter },
                                        label = { Text(filter) }
                                    )
                                }
                                var showPlayerAdvancedMenu by remember { mutableStateOf(false) }
                                Box {
                                    FilterChip(
                                        selected = showPlayerAdvancedMenu || playerQuickFilter == "Semua" && playerSortMode != "Kategori",
                                        onClick = { showPlayerAdvancedMenu = true },
                                        label = { Text("Penapis Lanjutan") }
                                    )
                                    DropdownMenu(
                                        expanded = showPlayerAdvancedMenu,
                                        onDismissRequest = { showPlayerAdvancedMenu = false }
                                    ) {
                                        DropdownMenuItem(
                                            text = { Text("Semua penapis") },
                                            onClick = {
                                                playerQuickFilter = "Semua"
                                                playerSortMode = "Kategori"
                                                showPlayerAdvancedMenu = false
                                            }
                                        )
                                        listOf("Kategori", "Nombor", "A-Z", "Z-A", "Terkini").forEach { mode ->
                                            DropdownMenuItem(
                                                text = { Text("Susun $mode") },
                                                onClick = {
                                                    playerSortMode = mode
                                                    showPlayerAdvancedMenu = false
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                            LazyColumn(
                                            state = playerListState,
                                modifier = Modifier.fillMaxWidth().weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                if (playerChannels.isEmpty()) {
                                    item {
                                        MinimalEmptyState(
                                            if (channels.isEmpty())
                                                "Belum ada saluran. Pergi ke tab Playlist untuk import M3U."
                                            else "Tiada saluran sepadan dengan carian atau kategori."
                                        )
                                    }
                                }
                                items(playerChannels, key = { it.id }) { channel ->
                                    val isCurrent = playingChannel?.id == channel.id
                                    val status = streamStatus[channel.id]
                                    var hasTvFocus by remember(channel.id) { mutableStateOf(false) }
                                    val alternativeFeeds = alternativeFeedMap[channel.id].orEmpty()
                                    SwipeToRevealDelete(
                                        onDelete = {
                                            deleteChannelsKeepingNavigation(setOf(channel.id))
                                            Toast.makeText(context, "Saluran dipadam", Toast.LENGTH_SHORT).show()
                                        }
                                    ) {
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = if (hasTvFocus)
                                            MaterialTheme.colorScheme.primaryContainer
                                        else if (isCurrent)
                                            MaterialTheme.colorScheme.surfaceVariant
                                        else MaterialTheme.colorScheme.surface,
                                        border = BorderStroke(
                                            if (isCurrent) 1.5.dp else 1.dp,
                                            if (isCurrent) MaterialTheme.colorScheme.secondary
                                            else MaterialTheme.colorScheme.outline
                                        ),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth()
                                                .padding(horizontal = 5.dp, vertical = 1.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            if (channel.logo.isNotBlank()) {
                                                AsyncImage(
                                                    model = channel.logo,
                                                    contentDescription = "Logo " + channel.name,
                                                    modifier = Modifier.size(32.dp),
                                                    contentScale = ContentScale.Fit
                                                )
                                            } else {
                                                Box(
                                                    modifier = Modifier.size(32.dp)
                                                        .background(Color(0xFF18212B), RoundedCornerShape(6.dp)),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Text(channel.name.take(1).uppercase(), color = Color.White,
                                                        fontWeight = FontWeight.Bold)
                                                }
                                            }
                                            Column(
                                                modifier = Modifier.weight(1f)
                                                    .combinedClickable(
                                                        onClick = { playChannel(channel) },
                                                        onLongClick = { toggleFavorite(channel.id) }
                                                    )
                                                    .onFocusChanged { hasTvFocus = it.isFocused }
                                                    .focusable()
                                                    .padding(horizontal = 3.dp, vertical = 2.dp)
                                            ) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                ) {
                                                    Text(
                                                        "${channel.channelNumber}",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.primary
                                                    )
                                                    Text(
                                                        channel.name,
                                                        style = MaterialTheme.typography.bodySmall,
                                                        fontWeight = if (isCurrent)
                                                            FontWeight.Bold
                                                        else FontWeight.Medium,
                                                        color = if (isCurrent)
                                                            MaterialTheme.colorScheme.primary
                                                        else MaterialTheme.colorScheme.onSurface,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                ) {
                                                    Text(
                                                        channel.category.ifBlank { "Uncategorized" },
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                                                                        if (showLiveDeadButton) {
                                                        TextButton(
                                                            onClick = { updateStreamStatus(channel.id, if (status == "LIVE" || status == "ONLINE") "DEAD" else "LIVE") },
                                                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)
                                                        ) {
                                                            Text(status?.let { if (it == "ONLINE") "LIVE" else it } ?: "—",
                                                                color = if (status == "LIVE" || status == "ONLINE") Color(0xFF35C76F)
                                                                else if (status == "DEAD" || status == "OFFLINE") MaterialTheme.colorScheme.error
                                                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                                                style = MaterialTheme.typography.labelSmall)
                                                        }
                                                    }
                                                    if (showStreamType) {
                                                        Text(
                                                            channel.streamType,
                                                            modifier = Modifier
                                                                .background(MaterialTheme.colorScheme.secondaryContainer, RoundedCornerShape(5.dp))
                                                                .padding(horizontal = 5.dp, vertical = 3.dp),
                                                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                                                            style = MaterialTheme.typography.labelSmall,
                                                            maxLines = 1
                                                        )
                                                    }
                                                    if (isCurrent) {
                                                        Text(
                                                            "● MAIN",
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = MaterialTheme.colorScheme.primary,
                                                            fontWeight = FontWeight.Bold
                                                        )
                                                    }
                                                    if (alternativeFeeds.isNotEmpty()) {
                                                        Box {
                                                            TextButton(
                                                                onClick = { alternativeMenuChannelId = channel.id },
                                                                contentPadding = PaddingValues(horizontal = 3.dp, vertical = 0.dp)
                                                            ) {
                                                                Text(
                                                                    "ALT ${alternativeFeeds.size}",
                                                                    style = MaterialTheme.typography.labelSmall,
                                                                    color = MaterialTheme.colorScheme.tertiary
                                                                )
                                                            }
                                                            DropdownMenu(
                                                                expanded = alternativeMenuChannelId == channel.id,
                                                                onDismissRequest = { alternativeMenuChannelId = null }
                                                            ) {
                                                                DropdownMenuItem(
                                                                    text = {
                                                                        Text(
                                                                            "Sumber alternatif (${alternativeFeeds.size})",
                                                                            fontWeight = FontWeight.Bold
                                                                        )
                                                                    },
                                                                    onClick = { alternativeMenuChannelId = null },
                                                                    enabled = false
                                                                )
                                                                alternativeFeeds.forEach { alternative ->
                                                                    DropdownMenuItem(
                                                                        text = {
                                                                            Column {
                                                                                Text("${alternative.channelNumber}. ${alternative.name}")
                                                                                Text(
                                                                                    alternative.streamType + " • " +
                                                                                        alternative.category.ifBlank { "Uncategorized" },
                                                                                    style = MaterialTheme.typography.labelSmall,
                                                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                                                )
                                                                            }
                                                                        },
                                                                        onClick = {
                                                                            alternativeMenuChannelId = null
                                                                            playChannel(alternative)
                                                                        }
                                                                    )
                                                                }
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                            if (showCheckButton) {
                                                IconButton(
                                                    onClick = { checkSingleStream(channel) },
                                                    enabled = checkingId == null && !isCheckingAll,
                                                    modifier = Modifier.size(34.dp)
                                                ) {
                                                    Text("✓", color = MaterialTheme.colorScheme.secondary)
                                                }
                                            }
                                            if (showEditButton) {
                                                IconButton(onClick = { editingChannel = channel }, modifier = Modifier.size(34.dp)) {
                                                    Text("✎", color = MaterialTheme.colorScheme.primary)
                                                }
                                            }

                                        }
                                    }
                                    }
                                }
                            }
                        }
                    }
                }

                                // =================================================
                // TAB 2: PLAYLIST
                // =================================================

                else if (selectedTab == 1) {
                    if (isLandscape) {
                        Row(
                            modifier = Modifier.fillMaxSize().padding(padding),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            LandscapeNavRail(
                                selectedTab = selectedTab,
                                onTabSelected = { selectedTab = it }
                            )
                            Row(
                                modifier = Modifier.weight(1f).fillMaxHeight()
                                    .padding(6.dp),
                                horizontalArrangement = Arrangement.spacedBy(7.dp)
                            ) {
                                Column(
                                    modifier = Modifier.weight(0.85f).fillMaxHeight()
                                        .verticalScroll(rememberScrollState()),
                                    verticalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Text(
                                        "Pengurusan Playlist",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold
                                    )

                                    FilledTonalButton(
                                        onClick = { showAddDialog = true },
                                        modifier = Modifier.fillMaxWidth(),
                                        contentPadding = PaddingValues(6.dp)
                                    ) { Text("+ Tambah Saluran") }

                                    OutlinedButton(
                                        onClick = { importMergeMode = false; showImportSourceDialog = true },
                                        modifier = Modifier.fillMaxWidth(),
                                        contentPadding = PaddingValues(6.dp)
                                    ) { Text("Import M3U") }

                                    OutlinedButton(
                                        onClick = { importMergeMode = true; showImportSourceDialog = true },
                                        modifier = Modifier.fillMaxWidth(),
                                        contentPadding = PaddingValues(6.dp)
                                    ) { Text("Merge Playlist") }

                                    OutlinedButton(
                                        onClick = {
                                            exportLauncher.launch("Nt-User-Playlist.m3u")
                                        },
                                        modifier = Modifier.fillMaxWidth(),
                                        contentPadding = PaddingValues(6.dp)
                                    ) { Text("Export M3U") }

                                    OutlinedButton(
                                        onClick = { removeLeadingChannelNumbers() },
                                        enabled = !isProcessingPlaylist && channels.isNotEmpty(),
                                        modifier = Modifier.fillMaxWidth(),
                                        contentPadding = PaddingValues(6.dp)
                                    ) { Text("Buang Nombor Awalan") }

                                    OutlinedButton(
                                        onClick = { autoOrganizeCategories() },
                                        enabled = !isProcessingPlaylist && channels.isNotEmpty(),
                                        modifier = Modifier.fillMaxWidth(),
                                        contentPadding = PaddingValues(6.dp)
                                    ) { Text("Auto Category") }

                                    OutlinedButton(
                                        onClick = {
                                            updateChannelsState(channels)
                                            Toast.makeText(context, "Nombor saluran disusun 1, 2, 3 mengikut kategori", Toast.LENGTH_SHORT).show()
                                        },
                                        enabled = !isProcessingPlaylist && channels.isNotEmpty(),
                                        modifier = Modifier.fillMaxWidth(),
                                        contentPadding = PaddingValues(6.dp)
                                    ) { Text("Susun Semula Nombor") }

                                    OutlinedButton(
                                        onClick = { checkAllStreams() },
                                        enabled = !isCheckingAll &&
                                            checkingId == null && channels.isNotEmpty(),
                                        modifier = Modifier.fillMaxWidth(),
                                        contentPadding = PaddingValues(6.dp)
                                    ) {
                                        Text(
                                            if (isCheckingAll)
                                                "Menyemak $checkedCount/${channels.size}"
                                            else "Semak Semua Saluran"
                                        )
                                    }

                                    Text(
                                        "LIVE: $liveCount | DEAD: $deadCount",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                    TextButton(onClick = { showDeadList = !showDeadList }) {
                                        Text(if (showDeadList) "Tutup Senarai DEAD" else "Senarai DEAD ($deadCount)")
                                    }
                                    if (showDeadList) {
                                        DeadChannelsPanel(
                                            channels = deadChannels,
                                            onMarkLive = { channel -> updateStreamStatus(channel.id, "LIVE") },
                                            onPlay = { channel ->
                                                playChannel(channel)
                                                showPlaylistMiniPlayer = true
                                            },
                                            showPlayButton = true,
                                            onDelete = { channel -> deleteChannelsKeepingNavigation(setOf(channel.id)) },
                                            onDeleteAll = { deleteChannelsKeepingNavigation(deadChannels.map { it.id }.toSet()) }
                                        )
                                    }

                                    OutlinedButton(
                                        onClick = {
                                            selectionMode = !selectionMode
                                            selectedIds = emptySet()
                                        },
                                        modifier = Modifier.fillMaxWidth(),
                                        contentPadding = PaddingValues(6.dp)
                                    ) {
                                        Text(
                                            if (selectionMode) "Batal Pilihan"
                                            else "Pilih Saluran"
                                        )
                                    }

                                    HorizontalDivider()

                                    Text(
                                        "Playlist (${importedPlaylists.size})",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold
                                    )

                                    FilterChip(
                                        selected = selectedPlaylistId == null,
                                        onClick = {
                                            selectedPlaylistId = null
                                            selectedCategoryFilter = "Semua"
                                        },
                                        label = { Text("Semua Playlist") }
                                    )

                                    importedPlaylists.forEach { playlist ->
                                        FilterChip(
                                            selected = selectedPlaylistId == playlist.id,
                                            onClick = {
                                                selectedPlaylistId = playlist.id
                                                selectedCategoryFilter = "Semua"
                                            },
                                            label = {
                                                Text(
                                                    "${playlist.name} (${playlist.channelCount})",
                                                    maxLines = 1
                                                )
                                            }
                                        )
                                    }

                                    if (selectedPlaylist != null) {
                                        HorizontalDivider()
                                        Text(
                                            selectedPlaylist.name,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        OutlinedButton(
                                            onClick = {
                                                playlistRenameName = selectedPlaylist.name
                                                playlistToRename = selectedPlaylist
                                            },
                                            modifier = Modifier.fillMaxWidth(),
                                            contentPadding = PaddingValues(6.dp)
                                        ) { Text("Edit Nama Playlist") }

                                        OutlinedButton(
                                            onClick = {
                                                playlistToDelete = selectedPlaylist
                                            },
                                            modifier = Modifier.fillMaxWidth(),
                                            contentPadding = PaddingValues(6.dp)
                                        ) {
                                            Text(
                                                "Padam Playlist",
                                                color = MaterialTheme.colorScheme.error
                                            )
                                        }
                                    }

                                    HorizontalDivider()
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            "Kategori",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }

                                    playlistCategoryNames.forEach { category ->
                                        FilterChip(
                                            selected = selectedCategoryFilter == category,
                                            onClick = { selectedCategoryFilter = category },
                                            label = { Text(category, maxLines = 1) }
                                        )
                                    }
                                }

                                Column(
                                    modifier = Modifier.weight(1.15f).fillMaxHeight(),
                                    verticalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        OutlinedTextField(
                                            value = searchQuery,
                                            onValueChange = { searchQuery = it },
                                            modifier = Modifier.weight(1f)
                                                .heightIn(min = 52.dp)
                                                .searchDpadNavigation(searchFocusManager),
                                            shape = RoundedCornerShape(8.dp),
                                            placeholder = {
                                                 Text(
                                                     "⌕ Cari nombor, nama atau kategori...",
                                                     style = MaterialTheme.typography.bodySmall
                                                 )
                                             },
                                             textStyle = MaterialTheme.typography.bodySmall,
                                             singleLine = true,
                                             trailingIcon = {
                                                 if (searchQuery.isNotEmpty()) {
                                                     IconButton(
                                                         onClick = { searchQuery = "" },
                                                         modifier = Modifier.size(30.dp)
                                                     ) { Text("✕", style = MaterialTheme.typography.labelSmall) }
                                                 }
                                             }
                                        )

                                        Box {
                                            OutlinedButton(
                                                onClick = { showSortMenu = true },
                                                contentPadding = PaddingValues(
                                                    horizontal = 8.dp, vertical = 3.dp
                                                )
                                            ) {
                                                Text(
                                                    sortMode,
                                                    style = MaterialTheme.typography.labelSmall
                                                )
                                            }
                                            DropdownMenu(
                                                expanded = showSortMenu,
                                                onDismissRequest = { showSortMenu = false }
                                            ) {
                                                listOf("No Channel", "A-Z", "Z-A", "Kategori").forEach { option ->
                                                    DropdownMenuItem(
                                                        text = { Text(option) },
                                                        onClick = {
                                                            sortMode = option
                                                            showSortMenu = false
                                                        }
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    if (selectionMode) {
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = MaterialTheme.colorScheme.surfaceVariant,
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth()
                                                    .padding(horizontal = 6.dp),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    "${selectedIds.size} dipilih",
                                                    fontWeight = FontWeight.Medium
                                                )
                                                Row {
                                                    TextButton(onClick = {
                                                        selectedIds =
                                                            if (
                                                                selectedIds.size == sortedChannels.size &&
                                                                sortedChannels.isNotEmpty()
                                                            ) emptySet()
                                                            else sortedChannels.map { it.id }.toSet()
                                                    }) { Text("Semua") }

                                                    TextButton(
                                                        onClick = {
                                                            if (selectedIds.isNotEmpty()) {
                                                                deleteChannelsKeepingNavigation(selectedIds)
                                                                selectedIds = emptySet()
                                                                selectionMode = false
                                                            }
                                                        },
                                                        enabled = selectedIds.isNotEmpty()
                                                    ) {
                                                        Text(
                                                            "Padam",
                                                            color = MaterialTheme.colorScheme.error
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    if (showPlaylistMiniPlayer && isLandscape && playingChannel != null) {
                                        Surface(
                                            modifier = Modifier.fillMaxWidth(),
                                            shape = RoundedCornerShape(9.dp),
                                            color = MaterialTheme.colorScheme.surfaceVariant,
                                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f))
                                        ) {
                                            Column(modifier = Modifier.padding(5.dp)) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Text(
                                                        "▶  ${playingChannel?.name ?: "Mini Player"}",
                                                        modifier = Modifier.weight(1f),
                                                        style = MaterialTheme.typography.labelMedium,
                                                        fontWeight = FontWeight.SemiBold,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    Text(
                                                        M3uPlayer.playbackStatus.value,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        maxLines = 1
                                                    )
                                                }
                                                VideoPlayerPanel(
                                                    modifier = Modifier.fillMaxWidth().height(118.dp),
                                                    showController = false,
                                                    showAuxiliaryOverlays = false
                                                )
                                                if (M3uPlayer.playbackError.value.isNotBlank()) {
                                                    Text(
                                                        M3uPlayer.playbackError.value,
                                                        color = MaterialTheme.colorScheme.error,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        maxLines = 2,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    Text(
                                        "Dipaparkan: ${sortedChannels.size} saluran",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )

                                    LazyColumn(
                                        state = playlistListState,
                                        modifier = Modifier.fillMaxWidth().weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        if (sortedChannels.isEmpty()) {
                                            item {
                                                MinimalEmptyState(
                                                    if (channels.isEmpty())
                                                        "Belum ada saluran. Tekan Import atau Tambah."
                                                    else "Tiada saluran ditemui."
                                                )
                                            }
                                        }

                                        items(sortedChannels, key = { it.id }) { channel ->
                                            PlaylistChannelRow(
                                                channel = channel,
                                                selectionMode = selectionMode,
                                                selected = channel.id in selectedIds,
                                                checking = checkingId == channel.id,
                                                status = streamStatus[channel.id],
                                                onToggleStatus = { updateStreamStatus(channel.id, if (streamStatus[channel.id] == "LIVE" || streamStatus[channel.id] == "ONLINE") "DEAD" else "LIVE") },
                                                showLiveDeadButton = showLiveDeadButton,
                                                showStreamType = showStreamType,
                                                showCheckButton = showCheckButton,
                                                showEditButton = showEditButton,
                                                onSelectionChange = { checked ->
                                                    selectedIds =
                                                        if (checked) selectedIds + channel.id
                                                        else selectedIds - channel.id
                                                },
                                                onPlay = {
                                                    playChannel(channel)
                                                    if (isLandscape) showPlaylistMiniPlayer = true
                                                    else selectedTab = 0
                                                },
                                                onCheck = { checkSingleStream(channel) },
                                                onEdit = { editingChannel = channel },
                                                onDelete = {

                                                    deleteChannelsKeepingNavigation(setOf(channel.id))

                                                    Toast.makeText(

                                                        context, "Saluran dipadam",

                                                        Toast.LENGTH_SHORT

                                                    ).show()

                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        // PORTRAIT: REKA BENTUK PLAYLIST DIKEMASKINI
                        Column(
                            modifier = Modifier.fillMaxSize().padding(padding)
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        "Pengurusan Playlist",
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        "${channels.size} saluran • ${importedPlaylists.size} playlist",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                TextButton(onClick = {
                                    selectionMode = !selectionMode
                                    selectedIds = emptySet()
                                }) {
                                    Text(if (selectionMode) "Batal" else "Pilih")
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                FilledTonalButton(onClick = { showAddDialog = true }) {
                                    Text("+ Tambah")
                                }
                                OutlinedButton(
                                    onClick = { importMergeMode = false; showImportSourceDialog = true }
                                ) { Text("Import") }
                                OutlinedButton(
                                    onClick = { importMergeMode = true; showImportSourceDialog = true }
                                ) { Text("Merge") }
                                OutlinedButton(
                                    onClick = {
                                        exportLauncher.launch("Nt-User-Playlist.m3u")
                                    }
                                ) { Text("Export") }
                                OutlinedButton(
                                    onClick = { removeLeadingChannelNumbers() },
                                    enabled = !isProcessingPlaylist && channels.isNotEmpty()
                                ) { Text("Buang No.") }
                                OutlinedButton(
                                    onClick = { autoOrganizeCategories() },
                                    enabled = !isProcessingPlaylist && channels.isNotEmpty()
                                ) { Text(if (isProcessingPlaylist) "Memproses..." else "Auto Category") }
                                OutlinedButton(
                                    onClick = {
                                        updateChannelsState(channels)
                                        Toast.makeText(context, "Nombor saluran disusun 1, 2, 3 mengikut kategori", Toast.LENGTH_SHORT).show()
                                    },
                                    enabled = !isProcessingPlaylist && channels.isNotEmpty()
                                ) { Text("Susun Nombor") }
                                OutlinedButton(
                                    onClick = { checkAllStreams() },
                                    enabled = !isCheckingAll &&
                                        checkingId == null && channels.isNotEmpty()
                                ) {
                                    Text(
                                        if (isCheckingAll)
                                            "Menyemak $checkedCount/${channels.size}"
                                        else "Semak Semua"
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(7.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    modifier = Modifier.weight(1f).height(46.dp)
                                        .searchDpadNavigation(searchFocusManager),
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxSize().padding(horizontal = 11.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text("⌕", style = MaterialTheme.typography.titleLarge,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Spacer(Modifier.width(8.dp))
                                        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                                            BasicTextField(
                                                value = searchQuery,
                                                onValueChange = { searchQuery = it },
                                                singleLine = true,
                                                textStyle = MaterialTheme.typography.bodyMedium.copy(
                                                    color = MaterialTheme.colorScheme.onSurface
                                                ),
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                            if (searchQuery.isEmpty()) {
                                                Text("Cari nombor, nama atau kategori...",
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            }
                                        }
                                        if (searchQuery.isNotEmpty()) {
                                            IconButton(onClick = { searchQuery = "" },
                                                modifier = Modifier.size(30.dp)) {
                                                Text("×", style = MaterialTheme.typography.titleMedium)
                                            }
                                        }
                                    }
                                }
                                Box {
                                    OutlinedButton(
                                        onClick = { showSortMenu = true },
                                        contentPadding = PaddingValues(horizontal = 9.dp, vertical = 5.dp),
                                        modifier = Modifier.height(42.dp)
                                    ) {
                                        Text("☷  A-Z", maxLines = 1)
                                    }
                                    DropdownMenu(
                                        expanded = showSortMenu,
                                        onDismissRequest = { showSortMenu = false }
                                    ) {
                                        listOf("No Channel", "A-Z", "Z-A", "Kategori").forEach { option ->
                                            DropdownMenuItem(
                                                text = { Text(option) },
                                                onClick = {
                                                    sortMode = option
                                                    showSortMenu = false
                                                }
                                            )
                                        }
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "Playlist:",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Spacer(Modifier.width(8.dp))
                                var playlistMenuExpanded by remember { mutableStateOf(false) }
                                Box {
                                    OutlinedButton(
                                        onClick = { playlistMenuExpanded = true },
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 5.dp)
                                    ) {
                                        Text(
                                            selectedPlaylist?.name ?: "Semua Playlist",
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text("  ▾")
                                    }
                                    DropdownMenu(
                                        expanded = playlistMenuExpanded,
                                        onDismissRequest = { playlistMenuExpanded = false }
                                    ) {
                                        DropdownMenuItem(
                                            text = { Text("Semua Playlist (${channels.size})") },
                                            onClick = {
                                                selectedPlaylistId = null
                                                selectedCategoryFilter = "Semua"
                                                playlistMenuExpanded = false
                                            }
                                        )
                                        importedPlaylists.forEach { playlist ->
                                            DropdownMenuItem(
                                                text = { Text("${playlist.name} (${playlist.channelCount})") },
                                                onClick = {
                                                    selectedPlaylistId = playlist.id
                                                    selectedCategoryFilter = "Semua"
                                                    playlistMenuExpanded = false
                                                }
                                            )
                                        }
                                    }
                                }
                            }

                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                                ) {
                                    Text("LIVE  $liveCount",
                                        color = Color(0xFF27AE60),
                                        fontWeight = FontWeight.Bold,
                                        style = MaterialTheme.typography.labelMedium)
                                    if (deadCount > 0) {
                                        Text(
                                            "DEAD  $deadCount",
                                            modifier = Modifier.clickable { showDeadList = !showDeadList },
                                            color = MaterialTheme.colorScheme.error,
                                            fontWeight = FontWeight.Bold,
                                            style = MaterialTheme.typography.labelMedium
                                        )
                                    }
                                }
                            }
                            if (showDeadList) {
                                DeadChannelsPanel(
                                    channels = deadChannels,
                                    onMarkLive = { channel -> updateStreamStatus(channel.id, "LIVE") },
                                    onPlay = { channel ->
                                        playChannel(channel)
                                        showPlaylistMiniPlayer = true
                                    },
                                    showPlayButton = true,
                                    onDelete = { channel -> deleteChannelsKeepingNavigation(setOf(channel.id)) },
                                    onDeleteAll = { deleteChannelsKeepingNavigation(deadChannels.map { it.id }.toSet()) }
                                )
                            }

                            if (showPlaylistMiniPlayer && !isLandscape && playingChannel != null) {
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f))
                                ) {
                                    Column(modifier = Modifier.padding(7.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                "▶  ${playingChannel?.name ?: "Mini Player"}",
                                                modifier = Modifier.weight(1f),
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                M3uPlayer.playbackStatus.value,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1
                                            )
                                            TextButton(onClick = { showPlaylistMiniPlayer = false }) {
                                                Text("Tutup")
                                            }
                                        }
                                        VideoPlayerPanel(
                                            modifier = Modifier.fillMaxWidth().height(170.dp),
                                            showController = false,
                                            showAuxiliaryOverlays = false
                                        )
                                        if (M3uPlayer.playbackError.value.isNotBlank()) {
                                            Text(
                                                M3uPlayer.playbackError.value,
                                                color = MaterialTheme.colorScheme.error,
                                                style = MaterialTheme.typography.labelSmall,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }

                            if (selectedPlaylist != null) {
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth()
                                            .padding(horizontal = 10.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            selectedPlaylist.name,
                                            modifier = Modifier.weight(1f),
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        TextButton(onClick = {
                                            playlistRenameName = selectedPlaylist.name
                                            playlistToRename = selectedPlaylist
                                        }) { Text("Edit Nama") }
                                        TextButton(
                                            onClick = { playlistToDelete = selectedPlaylist }
                                        ) {
                                            Text(
                                                "Padam",
                                                color = MaterialTheme.colorScheme.error
                                            )
                                        }
                                    }
                                }
                            }

                            if (playlistCategoryNames.isNotEmpty()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        "Kategori",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.weight(1f)
                                    )
                                    TextButton(onClick = { showCategoryOrderDialog = true }) {
                                        Text("Susun")
                                    }
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    playlistCategoryNames.forEach { category ->
                                        FilterChip(
                                            selected = selectedCategoryFilter == category,
                                            onClick = {
                                                selectedCategoryFilter = category
                                            },
                                            label = { Text(category, maxLines = 1) }
                                        )
                                    }
                                }
                            }

                            if (selectionMode) {
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth()
                                            .padding(horizontal = 10.dp, vertical = 4.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            "${selectedIds.size} dipilih",
                                            fontWeight = FontWeight.Medium
                                        )
                                        Row {
                                            TextButton(onClick = {
                                                selectedIds =
                                                    if (
                                                        selectedIds.size == sortedChannels.size &&
                                                        sortedChannels.isNotEmpty()
                                                    ) emptySet()
                                                    else sortedChannels.map { it.id }.toSet()
                                            }) {
                                                Text(
                                                    if (
                                                        selectedIds.size == sortedChannels.size &&
                                                        sortedChannels.isNotEmpty()
                                                    ) "Nyahpilih" else "Pilih Semua"
                                                )
                                            }
                                            TextButton(
                                                onClick = {
                                                    if (selectedIds.isNotEmpty()) {
                                                        deleteChannelsKeepingNavigation(selectedIds)
                                                        selectedIds = emptySet()
                                                        selectionMode = false
                                                        Toast.makeText(
                                                            context, "Saluran dipadam",
                                                            Toast.LENGTH_SHORT
                                                        ).show()
                                                    }
                                                },
                                                enabled = selectedIds.isNotEmpty()
                                            ) {
                                                Text(
                                                    "Padam",
                                                    color = MaterialTheme.colorScheme.error
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            Text(
                                "Dipaparkan: ${sortedChannels.size} saluran",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            LazyColumn(
                                state = playlistListState,
                                modifier = Modifier.fillMaxWidth().weight(1f),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                if (sortedChannels.isEmpty()) {
                                    item {
                                        MinimalEmptyState(
                                            if (channels.isEmpty())
                                                "Belum ada saluran. Tekan Import atau Tambah."
                                            else "Tiada saluran ditemui."
                                        )
                                    }
                                }
                                items(sortedChannels, key = { it.id }) { channel ->
                                    PlaylistChannelRow(
                                        channel = channel,
                                        selectionMode = selectionMode,
                                        selected = channel.id in selectedIds,
                                        checking = checkingId == channel.id,
                                        status = streamStatus[channel.id],
                                        onToggleStatus = { updateStreamStatus(channel.id, if (streamStatus[channel.id] == "LIVE" || streamStatus[channel.id] == "ONLINE") "DEAD" else "LIVE") },
                                                showLiveDeadButton = showLiveDeadButton,
                                                showStreamType = showStreamType,
                                                showCheckButton = showCheckButton,
                                                showEditButton = showEditButton,
                                        onSelectionChange = { checked ->
                                            selectedIds =
                                                if (checked) selectedIds + channel.id
                                                else selectedIds - channel.id
                                        },
                                        onPlay = {
                                            playChannel(channel)
                                            showPlaylistMiniPlayer = true
                                        },
                                        onCheck = { checkSingleStream(channel) },
                                        onEdit = { editingChannel = channel },
                                        onDelete = {

                                            deleteChannelsKeepingNavigation(setOf(channel.id))

                                            Toast.makeText(

                                                context, "Saluran dipadam",

                                                Toast.LENGTH_SHORT

                                            ).show()

                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                // =================================================
                // TAB 3: SETTINGS
                // =================================================

                else {
                    if (isLandscape) {
                        Row(
                            modifier = Modifier.fillMaxSize().padding(padding),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            LandscapeNavRail(
                                selectedTab = selectedTab,
                                onTabSelected = { selectedTab = it }
                            )
                            Row(
                                modifier = Modifier.weight(1f).fillMaxHeight()
                                    .padding(8.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f).fillMaxHeight()
                                        .verticalScroll(rememberScrollState()),
                                    verticalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Text(
                                        "Pilih Tema Warna",
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        "Pilih tema paparan aplikasi.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Spacer(modifier = Modifier.height(5.dp))
                                    LazyColumn(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        items(studioThemes.take(6)) { theme ->
                                            ThemeOption(
                                                theme = theme,
                                                selected = selectedTheme == theme,
                                                onClick = { selectedTheme = theme }
                                            )
                                        }
                                    }
                                }

                                Column(
                                    modifier = Modifier.weight(1f).fillMaxHeight()
                                        .verticalScroll(rememberScrollState()),
                                    verticalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Text("Mod Paparan Landskap", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                    Text("Pilih susun atur apabila telefon dalam keadaan landskap.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    landscapeModeOptions.forEach { mode ->
                                        LandscapeModeOption(
                                            title = mode,
                                            selected = selectedLandscapeMode == mode,
                                            onClick = {
                                                selectedLandscapeMode = mode
                                                selectedTab = 0
                                                showLandscapeMenu = true
                                            }
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text("Kawalan Paparan", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                    FeatureToggleRow("Butang LIVE/DEAD", "Papar kawalan status saluran", showLiveDeadButton) { showLiveDeadButton = it }
                                    FeatureToggleRow("Jenis saluran", "Papar HLS, DASH, MP4 dan lain-lain", showStreamType) { showStreamType = it }
                                    FeatureToggleRow("Butang Semak", "Papar fungsi semak saluran", showCheckButton) { showCheckButton = it }
                                    FeatureToggleRow("Butang Edit", "Papar fungsi edit saluran", showEditButton) { showEditButton = it }
                                    FeatureToggleRow("Background Player", "Teruskan audio apabila aplikasi diminimumkan", backgroundPlayerEnabled) { backgroundPlayerEnabled = it }
                                    Spacer(modifier = Modifier.height(5.dp))
                                    Text("Tema Tambahan", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                    studioThemes.drop(6).forEach { theme ->
                                        ThemeOption(
                                            theme = theme,
                                            selected = selectedTheme == theme,
                                            onClick = { selectedTheme = theme }
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(5.dp))
                                    AppInfoCard(
                                        channelCount = channels.size,
                                        playlistCount = importedPlaylists.size
                                    )
                                }
                            }
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize().padding(padding)
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            item {
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        "Pilih Tema & Tetapan",
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        "Ubahsuai paparan dan pilihan aplikasi anda",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                            item {
                                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text(
                                        "Mod Paparan Landskap",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        "Pilih susun atur apabila telefon dalam keadaan landskap.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            items(landscapeModeOptions.chunked(2)) { modes ->
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    modes.forEach { mode ->
                                        SettingsModeCard(
                                            title = mode,
                                            selected = selectedLandscapeMode == mode,
                                            modifier = Modifier.weight(1f),
                                            onClick = {
                                                selectedLandscapeMode = mode
                                                selectedTab = 0
                                                showLandscapeMenu = true
                                            }
                                        )
                                    }
                                    if (modes.size == 1) Spacer(Modifier.weight(1f))
                                }
                            }

                            item {
                                Text(
                                    "Kawalan Paparan",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            item {
                                Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                    FeatureToggleRow("Butang LIVE/DEAD", "Papar kawalan status saluran", showLiveDeadButton) { showLiveDeadButton = it }
                                    FeatureToggleRow("Jenis Saluran", "Papar HLS, DASH, MP4 dan lain-lain", showStreamType) { showStreamType = it }
                                    FeatureToggleRow("Butang Semak", "Papar fungsi semak saluran", showCheckButton) { showCheckButton = it }
                                    FeatureToggleRow("Butang Edit", "Papar fungsi edit saluran", showEditButton) { showEditButton = it }
                                    FeatureToggleRow("Background Player", "Teruskan audio apabila aplikasi diminimumkan", backgroundPlayerEnabled) { backgroundPlayerEnabled = it }
                                }
                            }

                            item {
                                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text(
                                        "Pilihan Tema Warna",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        "Tukar warna paparan aplikasi mengikut pilihan anda.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            items(studioThemes.chunked(2)) { themes ->
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    themes.forEach { theme ->
                                        Box(Modifier.weight(1f)) {
                                            ThemeOption(
                                                theme = theme,
                                                selected = selectedTheme == theme,
                                                onClick = { selectedTheme = theme }
                                            )
                                        }
                                    }
                                    if (themes.size == 1) Spacer(Modifier.weight(1f))
                                }
                            }
                            item {
                                AppInfoCard(
                                    channelCount = channels.size,
                                    playlistCount = importedPlaylists.size
                                )
                            }
                        }
                    }
                }
            }

            // =====================================================
            // DIALOG RENAME PLAYLIST
            // =====================================================

            playlistToRename?.let { playlist ->
                AlertDialog(
                    onDismissRequest = { playlistToRename = null },
                    title = { Text("Edit Nama Playlist") },
                    text = {
                        OutlinedTextField(
                            value = playlistRenameName,
                            onValueChange = { playlistRenameName = it },
                            label = { Text("Nama Playlist") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    },
                    confirmButton = {
                        TextButton(onClick = {
                            val success = M3uStorage.renamePlaylist(
                                context, playlist.id, playlistRenameName
                            )
                            if (success) {
                                importedPlaylists = M3uStorage.loadPlaylists(context)
                                Toast.makeText(
                                    context, "Nama playlist berjaya dikemas kini",
                                    Toast.LENGTH_SHORT
                                ).show()
                                playlistToRename = null
                            } else {
                                Toast.makeText(
                                    context, "Nama playlist tidak sah",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        }) { Text("Simpan") }
                    },
                    dismissButton = {
                        TextButton(onClick = { playlistToRename = null }) {
                            Text("Batal")
                        }
                    }
                )
            }

            // =====================================================
            // DIALOG PADAM PLAYLIST
            // =====================================================

            playlistToDelete?.let { playlist ->
                AlertDialog(
                    onDismissRequest = { playlistToDelete = null },
                    title = { Text("Padam Playlist?") },
                    text = {
                        Text(
                            "Adakah anda pasti mahu memadam playlist \"${playlist.name}\"?\n\n" +
                                "Saluran yang hanya terdapat dalam playlist ini akan dipadam. " +
                                "Saluran yang turut terdapat dalam playlist lain atau ditambah secara manual akan dikekalkan."
                        )
                    },
                    confirmButton = {
                        TextButton(onClick = {
                            val updatedChannels = M3uStorage.deletePlaylist(
                                context, playlist.id, channels
                            )
                            saveChannels(updatedChannels)
                            importedPlaylists = M3uStorage.loadPlaylists(context)
                            if (selectedPlaylistId == playlist.id) {
                                selectedPlaylistId = null
                                selectedCategoryFilter = "Semua"
                            }
                            playlistToDelete = null
                            Toast.makeText(
                                context, "Playlist berjaya dipadam",
                                Toast.LENGTH_LONG
                            ).show()
                        }) {
                            Text(
                                "Ya, Padam",
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { playlistToDelete = null }) {
                            Text("Batal")
                        }
                    }
                )
            }

            // =====================================================
            // DIALOG TAMBAH SALURAN
            // =====================================================

            if (showAddDialog) {
                var name by remember { mutableStateOf("") }
                var url by remember { mutableStateOf("") }
                var category by remember { mutableStateOf("") }

                AlertDialog(
                    onDismissRequest = { showAddDialog = false },
                    title = { Text("Tambah Saluran") },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = name,
                                onValueChange = { name = it },
                                label = { Text("Nama Saluran") },
                                singleLine = true
                            )
                            OutlinedTextField(
                                value = url,
                                onValueChange = { url = it },
                                label = { Text("URL Stream") },
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Uri
                                ),
                                singleLine = true
                            )
                            OutlinedTextField(
                                value = category,
                                onValueChange = { category = it },
                                label = { Text("Kategori") },
                                singleLine = true
                            )
                        }
                    },
                    confirmButton = {
                        TextButton(onClick = {
                            val cleanUrl = url.trim()
                            if (
                                name.isNotBlank() &&
                                (cleanUrl.startsWith("http://") ||
                                    cleanUrl.startsWith("https://"))
                            ) {
                                val newChannel = M3uChannel(
                                    id = UUID.randomUUID().toString(),
                                    name = name.trim(),
                                    url = cleanUrl,
                                    category = category.trim().ifBlank {
                                        M3uCategory.detect(name)
                                    }
                                )

                                // MERGE DAN SUSUN KATEGORI SECARA AUTOMATIK
                                val updatedChannels = M3uMerger.mergeAndOrganize(
                                    listOf(channels, listOf(newChannel))
                                )

                                val savedChannel = updatedChannels.firstOrNull {
                                    it.url.trim() == newChannel.url.trim()
                                }
                                if (savedChannel != null) {
                                    M3uStorage.markManualChannel(
                                        context, savedChannel.id
                                    )
                                }
                                saveChannels(updatedChannels)
                                showAddDialog = false
                            } else {
                                Toast.makeText(
                                    context, "Sila masukkan nama dan URL yang sah",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        }) { Text("Simpan") }
                    },
                    dismissButton = {
                        TextButton(onClick = { showAddDialog = false }) {
                            Text("Batal")
                        }
                    }
                )
            }

            // =====================================================
            // DIALOG EDIT SALURAN - TERMASUK DRM
            // =====================================================

            editingChannel?.let { original ->
                key(original.id) {
                    var name by remember { mutableStateOf(original.name) }
                    var url by remember { mutableStateOf(original.url) }
                    var category by remember { mutableStateOf(original.category) }
                    var userAgent by remember { mutableStateOf(original.userAgent) }
                    var referer by remember { mutableStateOf(original.referer) }
                    var customHeadersText by remember {
                        mutableStateOf(
                            original.customHeaders.entries.joinToString("\n") {
                                "${it.key}: ${it.value}"
                            }
                        )
                    }
                    var drmLicenseType by remember {
                        mutableStateOf(original.drmLicenseType)
                    }
                    var drmLicenseKey by remember {
                        mutableStateOf(original.drmLicenseKey)
                    }
                    var drmHeadersText by remember {
                        mutableStateOf(
                            original.drmHeaders.entries.joinToString("\n") {
                                "${it.key}: ${it.value}"
                            }
                        )
                    }

                    AlertDialog(
                        onDismissRequest = { editingChannel = null },
                        title = { Text("Edit Saluran") },
                        text = {
                            Column(
                                modifier = Modifier.fillMaxWidth()
                                    .heightIn(max = 520.dp)
                                    .verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedTextField(
                                    value = name,
                                    onValueChange = { name = it },
                                    label = { Text("Nama Saluran") },
                                    modifier = Modifier.fillMaxWidth()
                                )
                                OutlinedTextField(
                                    value = url,
                                    onValueChange = { url = it },
                                    label = { Text("URL Stream") },
                                    keyboardOptions = KeyboardOptions(
                                        keyboardType = KeyboardType.Uri
                                    ),
                                    modifier = Modifier.fillMaxWidth()
                                )
                                OutlinedTextField(
                                    value = category,
                                    onValueChange = { category = it },
                                    label = { Text("Kategori") },
                                    modifier = Modifier.fillMaxWidth()
                                )

                                HorizontalDivider()
                                Text(
                                    "Tetapan HTTP Stream",
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Text(
                                    "Isi maklumat ini hanya jika diperlukan oleh pelayan stream.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                OutlinedTextField(
                                    value = userAgent,
                                    onValueChange = { userAgent = it },
                                    label = { Text("User-Agent") },
                                    modifier = Modifier.fillMaxWidth()
                                )
                                OutlinedTextField(
                                    value = referer,
                                    onValueChange = { referer = it },
                                    label = { Text("Referer") },
                                    modifier = Modifier.fillMaxWidth()
                                )
                                OutlinedTextField(
                                    value = customHeadersText,
                                    onValueChange = { customHeadersText = it },
                                    label = { Text("Custom HTTP Headers") },
                                    placeholder = {
                                        Text("Authorization: Bearer TOKEN\nCookie: nilai")
                                    },
                                    minLines = 3,
                                    modifier = Modifier.fillMaxWidth()
                                )

                                HorizontalDivider()
                                Text(
                                    "Tetapan DRM",
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Text(
                                    "Isi tetapan ini hanya jika stream menggunakan DRM.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                OutlinedTextField(
                                    value = drmLicenseType,
                                    onValueChange = { drmLicenseType = it },
                                    label = { Text("DRM License Type") },
                                    placeholder = { Text("Contoh: clearkey atau widevine") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                OutlinedTextField(
                                    value = drmLicenseKey,
                                    onValueChange = { drmLicenseKey = it },
                                    label = { Text("DRM License Key") },
                                    placeholder = { Text("Masukkan DRM License Key") },
                                    minLines = 2,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                OutlinedTextField(
                                    value = drmHeadersText,
                                    onValueChange = { drmHeadersText = it },
                                    label = { Text("DRM HTTP Headers") },
                                    placeholder = {
                                        Text("Authorization: Bearer TOKEN\nCookie: nilai")
                                    },
                                    minLines = 3,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        },
                        confirmButton = {
                            TextButton(onClick = {
                                val newUrl = url.trim()
                                if (
                                    name.isNotBlank() &&
                                    (newUrl.startsWith("http://") ||
                                        newUrl.startsWith("https://"))
                                ) {
                                    val parsedHeaders = parseHeaderText(customHeadersText)
                                    val parsedDrmHeaders = parseHeaderText(drmHeadersText)
                                    val updatedChannel = original.copy(
                                        name = name.trim(),
                                        url = newUrl,
                                        category = category.trim().ifBlank {
                                            M3uCategory.detect(name)
                                        },
                                        userAgent = userAgent.trim(),
                                        referer = referer.trim(),
                                        customHeaders = parsedHeaders,
                                        drmLicenseType = drmLicenseType.trim(),
                                        drmLicenseKey = drmLicenseKey.trim(),
                                        drmHeaders = parsedDrmHeaders
                                    )

                                    saveChannels(
                                        channels.map { channel ->
                                            when {
                                                channel.id == original.id -> updatedChannel
                                                else -> channel
                                            }
                                        }
                                    )
                                    val remainingStatuses = streamStatus - original.id
                                    streamStatus = remainingStatuses
                                    streamStatusPrefs.edit().putStringSet(
                                        "statuses",
                                        remainingStatuses.map { (id, value) -> "$id\t$value" }.toSet()
                                    ).apply()

                                    if (playingChannel?.id == original.id) {
                                        playingChannel = updatedChannel
                                        val playbackSettingsChanged =
                                            original.url != updatedChannel.url ||
                                                original.userAgent != updatedChannel.userAgent ||
                                                original.referer != updatedChannel.referer ||
                                                original.customHeaders != updatedChannel.customHeaders ||
                                                original.drmLicenseType != updatedChannel.drmLicenseType ||
                                                original.drmLicenseKey != updatedChannel.drmLicenseKey ||
                                                original.drmHeaders != updatedChannel.drmHeaders

                                        if (playbackSettingsChanged) {
                                            showPlaybackError = false
                                            showPlayerStatusPopup = true
                                            M3uPlayer.play(context, updatedChannel)
                                        }
                                    }
                                    editingChannel = null
                                    Toast.makeText(
                                        context, "Maklumat saluran berjaya disimpan",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                } else {
                                    Toast.makeText(
                                        context, "Pastikan nama, URL dan nombor saluran sah.",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            }) { Text("Simpan") }
                        },
                        dismissButton = {
                            TextButton(onClick = { editingChannel = null }) {
                                Text("Batal")
                            }
                        }
                    )
                }
            }
        }
    }
    MaterialTheme(colorScheme = studioColorScheme(selectedTheme)) {
    if (showCategoryOrderDialog) {
        CategoryOrderDialog(
            categories = orderedCategoryNames,
            orderMode = categoryOrderMode,
            onModeChange = { mode ->
                categoryOrderMode = mode
                categoryPrefs.edit().putString("order_mode", mode).apply()
            },
            onMove = { from, to ->
                val current = orderedCategoryNames.toMutableList()
                if (from in current.indices && to in current.indices) {
                    val item = current.removeAt(from)
                    current.add(to, item)
                    manualCategoryOrder = current
                    categoryPrefs.edit()
                        .putString("manual_order", current.joinToString("\n"))
                        .putString("order_mode", "Manual").apply()
                    categoryOrderMode = "Manual"
                }
            },
            onReset = {
                manualCategoryOrder = emptyList()
                categoryOrderMode = "A-Z"
                categoryPrefs.edit().remove("manual_order")
                    .putString("order_mode", "A-Z").apply()
            },
            onCancel = { original, originalMode ->
                manualCategoryOrder = original
                categoryOrderMode = originalMode
                categoryPrefs.edit()
                    .putString("manual_order", original.joinToString("\n"))
                    .putString("order_mode", originalMode).apply()
                showCategoryOrderDialog = false
            },
            onDismiss = { showCategoryOrderDialog = false }
        )
    }

    if (showCategoryVisibilityDialog) {
        AlertDialog(
            onDismissRequest = { showCategoryVisibilityDialog = false },
            title = { Text("Papar / Sembunyi Kategori") },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        "Tandakan kategori yang mahu dipaparkan. Kategori dan saluran tidak dipadam.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    orderedCategoryNames.forEach { category ->
                        val isVisible = category !in hiddenPlayerCategories
                        Row(
                            modifier = Modifier.fillMaxWidth().clickable {
                                val updated = hiddenPlayerCategories.toMutableSet()
                                if (isVisible) updated.add(category) else updated.remove(category)
                                hiddenPlayerCategories = updated
                                categoryPrefs.edit().putString("hidden_player_categories", updated.joinToString("\n")).apply()
                                if (!isVisible && selectedCategoryFilter == category) selectedCategoryFilter = "Semua"
                            }.padding(vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = isVisible,
                                onCheckedChange = { checked ->
                                    val updated = hiddenPlayerCategories.toMutableSet()
                                    if (checked) updated.remove(category) else updated.add(category)
                                    hiddenPlayerCategories = updated
                                    categoryPrefs.edit().putString("hidden_player_categories", updated.joinToString("\n")).apply()
                                    if (!checked && selectedCategoryFilter == category) selectedCategoryFilter = "Semua"
                                }
                            )
                            Text(category, modifier = Modifier.weight(1f))
                            Text(if (isVisible) "Papar" else "Sembunyi",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showCategoryVisibilityDialog = false }) { Text("Selesai") }
            },
            dismissButton = {
                TextButton(onClick = {
                    hiddenPlayerCategories = emptySet()
                    categoryPrefs.edit().remove("hidden_player_categories").apply()
                    selectedCategoryFilter = "Semua"
                }) { Text("Papar Semua") }
            }
        )
    }

    if (showImportSourceDialog) {
        AlertDialog(
            onDismissRequest = { showImportSourceDialog = false },
            title = { Text(if (importMergeMode) "Pilih Sumber Merge" else "Pilih Sumber Import") },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 440.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(9.dp)                ) {
                    OutlinedButton(onClick = {
                        showImportSourceDialog = false
                        importLauncher.launch(arrayOf("*/*"))
                    }, modifier = Modifier.fillMaxWidth()) { Text("Storage Telefon") }
                    OutlinedButton(onClick = {
                        showImportSourceDialog = false
                        driveFolderLauncher.launch(null)
                    }, modifier = Modifier.fillMaxWidth()) { Text("Google Drive Folder") }
                    OutlinedButton(onClick = {
                        showImportSourceDialog = false
                        importLauncher.launch(arrayOf("*/*"))
                    }, modifier = Modifier.fillMaxWidth()) { Text("Google Drive – Pilih Fail") }
                    HorizontalDivider()
                    Text("Import melalui URL", style = MaterialTheme.typography.titleSmall)
                    OutlinedTextField(
                        value = importUrl, onValueChange = { importUrl = it },
                        label = { Text("URL M3U / M3U8") },
                        placeholder = { Text("https://contoh.com/playlist.m3u") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                        singleLine = true, modifier = Modifier.fillMaxWidth()
                    )
                    Button(onClick = {
                        val url = importUrl
                        showImportSourceDialog = false
                        processPlaylistUrl(url, importMergeMode)
                    }, enabled = importUrl.isNotBlank(), modifier = Modifier.fillMaxWidth()) {
                        Text(if (importMergeMode) "Muat Turun & Merge URL" else "Muat Turun & Import URL")
                    }
                    Text(
                        "Google Drive dibuka melalui pemilih dokumen Android. Pilih akaun Drive apabila diminta.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = { TextButton(onClick = { showImportSourceDialog = false }) { Text("Tutup") } }
        )
    }

    if (driveFolderFiles.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = { driveFolderFiles = emptyList(); selectedDriveFiles = emptySet() },
            title = { Text("Fail Playlist Dalam Folder") },
            text = {
                Column(modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Pilih fail untuk diproses", modifier = Modifier.weight(1f))
                        TextButton(onClick = {
                            selectedDriveFiles = if (selectedDriveFiles.size == driveFolderFiles.size)
                                emptySet() else driveFolderFiles.toSet()
                        }) { Text(if (selectedDriveFiles.size == driveFolderFiles.size) "Nyahpilih" else "Pilih Semua") }
                    }
                    LazyColumn {
                        items(driveFolderFiles) { fileUri ->
                            val fileName = getPlaylistFileName(fileUri)
                            Row(
                                modifier = Modifier.fillMaxWidth().clickable {
                                    selectedDriveFiles = if (fileUri in selectedDriveFiles)
                                        selectedDriveFiles - fileUri else selectedDriveFiles + fileUri
                                }.padding(vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = fileUri in selectedDriveFiles,
                                    onCheckedChange = { checked ->
                                        selectedDriveFiles = if (checked) selectedDriveFiles + fileUri
                                            else selectedDriveFiles - fileUri
                                    }
                                )
                                Text(fileName, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(enabled = selectedDriveFiles.isNotEmpty(), onClick = {
                    val chosen = selectedDriveFiles.toList()
                    driveFolderFiles = emptyList()
                    selectedDriveFiles = emptySet()
                    processPlaylistFiles(chosen, importMergeMode)
                }) { Text("Import ${selectedDriveFiles.size} Fail") }
            },
            dismissButton = {
                TextButton(onClick = { driveFolderFiles = emptyList(); selectedDriveFiles = emptySet() }) { Text("Batal") }
            }
        )
    }

    }

}

// =====================================================
// SENARAI SALURAN DEAD
// =====================================================

@Composable
private fun DeadChannelsPanel(
    channels: List<M3uChannel>,
    onMarkLive: (M3uChannel) -> Unit,
    onPlay: (M3uChannel) -> Unit,
    showPlayButton: Boolean,
    onDelete: (M3uChannel) -> Unit,
    onDeleteAll: () -> Unit
) {
    var showDeleteAllConfirmation by remember { mutableStateOf(false) }

    if (showDeleteAllConfirmation) {
        AlertDialog(
            onDismissRequest = { showDeleteAllConfirmation = false },
            title = { Text("Padam semua saluran DEAD?") },
            text = { Text("Sebanyak ${channels.size} saluran DEAD akan dipadam daripada playlist. Tindakan ini tidak boleh dibatalkan.") },
            confirmButton = {
                TextButton(onClick = {
                    showDeleteAllConfirmation = false
                    onDeleteAll()
                }) {
                    Text("Padam Semua", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteAllConfirmation = false }) {
                    Text("Batal")
                }
            }
        )
    }

    Surface(
        shape = RoundedCornerShape(9.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Saluran tidak aktif (${channels.size})",
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.error
                )
                if (channels.isNotEmpty()) {
                    TextButton(
                        onClick = { showDeleteAllConfirmation = true },
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text("Padam Semua", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
            if (channels.isEmpty()) {
                Text(
                    "Tiada saluran DEAD.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 5.dp)
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 150.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    items(channels, key = { it.id }) { channel ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(start = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "${channel.channelNumber}. ${channel.name}",
                                modifier = Modifier.weight(1f),
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (showPlayButton) {
                                IconButton(
                                    onClick = { onPlay(channel) },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Text("▶", color = MaterialTheme.colorScheme.primary,
                                        style = MaterialTheme.typography.labelMedium)
                                }
                            }
                            TextButton(
                                onClick = { onMarkLive(channel) },
                                contentPadding = PaddingValues(horizontal = 5.dp, vertical = 0.dp)
                            ) {
                                Text("DEAD", color = MaterialTheme.colorScheme.error,
                                    style = MaterialTheme.typography.labelSmall)
                            }
                            IconButton(
                                onClick = { onDelete(channel) },
                                modifier = Modifier.size(34.dp)
                            ) {
                                Text("⌫", color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }
        }
    }
}

// =====================================================
// SWIPE KE KIRI UNTUK PAPAR BUTANG PADAM
// =====================================================

@Composable
private fun SwipeToRevealDelete(
    onDelete: () -> Unit,
    content: @Composable () -> Unit
) {
    val density = androidx.compose.ui.platform.LocalDensity.current
    val deleteWidth = 76.dp
    val deleteWidthPx = with(density) { deleteWidth.toPx() }
    var offsetX by remember { mutableFloatStateOf(0f) }

    Box(
        modifier = Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(9.dp))
    ) {
        Surface(
            modifier = Modifier.matchParentSize(),
            color = MaterialTheme.colorScheme.error,
            shape = RoundedCornerShape(9.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxSize().padding(end = 6.dp),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    onClick = {
                        offsetX = 0f
                        onDelete()
                    },
                    contentPadding = PaddingValues(horizontal = 8.dp)
                ) {
                    Text("Padam", color = MaterialTheme.colorScheme.onError)
                }
            }
        }

        Box(
            modifier = Modifier.fillMaxWidth()
                .offset { IntOffset(offsetX.roundToInt(), 0) }
                .pointerInput(deleteWidthPx) {
                    detectHorizontalDragGestures(
                        onHorizontalDrag = { change, dragAmount ->
                            change.consume()
                            offsetX = (offsetX + dragAmount)
                                .coerceIn(-deleteWidthPx, 0f)
                        },
                        onDragEnd = {
                            offsetX = if (offsetX <= -deleteWidthPx * 0.35f)
                                -deleteWidthPx else 0f
                        },
                        onDragCancel = {
                            offsetX = if (offsetX <= -deleteWidthPx * 0.35f)
                                -deleteWidthPx else 0f
                        }
                    )
                }
        ) {
            content()
        }
    }
}

// =====================================================
// ROW SALURAN PLAYLIST
// =====================================================

@Composable
private fun PlaylistChannelRow(
    channel: M3uChannel,
    selectionMode: Boolean,
    selected: Boolean,
    checking: Boolean,
    status: String?,
    onToggleStatus: () -> Unit,
    showLiveDeadButton: Boolean,
    showStreamType: Boolean,
    showCheckButton: Boolean,
    showEditButton: Boolean,
    onSelectionChange: (Boolean) -> Unit,
    onPlay: () -> Unit,
    onCheck: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    SwipeToRevealDelete(onDelete = onDelete) {
    Surface(
        shape = RoundedCornerShape(9.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.fillMaxWidth()
                .padding(horizontal = 5.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (selectionMode) {
                Checkbox(
                    checked = selected,
                    onCheckedChange = onSelectionChange
                )
            }
            Text(
                "${channel.channelNumber}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                channel.name,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).clickable(onClick = onPlay)
                    .focusable().padding(horizontal = 4.dp, vertical = 10.dp)
            )
                        if (showLiveDeadButton) {
                TextButton(
                    onClick = onToggleStatus,
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)
                ) {
                    Text(
                        status?.let { if (it == "ONLINE") "LIVE" else it } ?: "—",
                        color = if (status == "LIVE" || status == "ONLINE") Color(0xFF35C76F)
                        else if (status == "DEAD" || status == "OFFLINE") MaterialTheme.colorScheme.error
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            }
            if (showStreamType) {
                Text(
                    channel.streamType,
                    modifier = Modifier
                        .background(MaterialTheme.colorScheme.secondaryContainer, RoundedCornerShape(5.dp))
                        .padding(horizontal = 5.dp, vertical = 3.dp),
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1
                )
            }
            IconButton(onClick = onPlay, modifier = Modifier.size(44.dp)) {
                Text("▶", color = MaterialTheme.colorScheme.primary)
            }
            if (showCheckButton) {
                IconButton(
                    onClick = onCheck,
                    enabled = !checking,
                    modifier = Modifier.size(44.dp)
                ) {
                    Text(
                        if (checking) "…" else "✓",
                        color = MaterialTheme.colorScheme.secondary
                    )
                }
            }
            if (showEditButton) {
                IconButton(onClick = onEdit, modifier = Modifier.size(44.dp)) {
                    Text("✎", color = MaterialTheme.colorScheme.primary)
                }
            }

        }
    }
    }
}


@Composable
private fun LandscapeNavRail(
    selectedTab: Int,
    onTabSelected: (Int) -> Unit,
    onFullscreen: (() -> Unit)? = null,
    compact: Boolean = false,
    layoutOptions: List<String> = emptyList(),
    selectedLayoutMode: String = "",
    showLayoutMenu: Boolean = false,
    onLayoutMenuToggle: () -> Unit = {},
    onLayoutMenuDismiss: () -> Unit = {},
    onLayoutSelected: (String) -> Unit = {}
) {
    Surface(
        modifier = Modifier.width(if (compact) 52.dp else 68.dp).fillMaxHeight(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Text("M3U", color = MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold)
            listOf(Triple(0, "▶", "Player"), Triple(1, "≡", "Playlist"), Triple(2, "⚙", "Setting"))
                .forEach { item ->
                    val selected = selectedTab == item.first
                    var navFocused by remember(item.first) { mutableStateOf(false) }
                    Surface(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 5.dp)
                            .onFocusChanged { navFocused = it.isFocused }
                            .clickable { onTabSelected(item.first) }
                            .focusable(),
                        shape = RoundedCornerShape(10.dp),
                        color = when {
                            navFocused -> Color(0xFF006B80)
                            selected -> MaterialTheme.colorScheme.secondaryContainer
                            else -> Color.Transparent
                        },
                        border = if (selected) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary) else null
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp, horizontal = 2.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Text(item.second,
                                color = if (navFocused) Color.White
                                else if (selected) MaterialTheme.colorScheme.onSecondaryContainer
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.titleMedium)
                            Text(item.third,
                                color = if (navFocused) Color.White
                                else if (selected) MaterialTheme.colorScheme.onSecondaryContainer
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.labelSmall, maxLines = 1)
                        }
                    }
                }
            Box {
                var layoutFocused by remember { mutableStateOf(false) }
                Surface(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 5.dp)
                        .onFocusChanged { layoutFocused = it.isFocused }
                        .clickable(onClick = onLayoutMenuToggle)
                        .focusable(),
                    shape = RoundedCornerShape(10.dp),
                    color = if (layoutFocused || showLayoutMenu) Color(0xFF006B80)
                        else Color.Transparent
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp, horizontal = 2.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Text("▦", color = if (layoutFocused || showLayoutMenu) Color.White
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.titleMedium)
                    }
                }
                DropdownMenu(
                    expanded = showLayoutMenu,
                    onDismissRequest = onLayoutMenuDismiss
                ) {
                    layoutOptions.forEach { mode ->
                        DropdownMenuItem(
                            text = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(mode, modifier = Modifier.weight(1f))
                                    if (mode == selectedLayoutMode) {
                                        Text("✓", color = MaterialTheme.colorScheme.primary,
                                            fontWeight = FontWeight.Bold)
                                    }
                                }
                            },
                            onClick = { onLayoutSelected(mode) }
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.weight(1f))
            if (onFullscreen != null) {
                var fullscreenNavFocused by remember { mutableStateOf(false) }
                Surface(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 5.dp)
                        .onFocusChanged { fullscreenNavFocused = it.isFocused }
                        .clickable(onClick = onFullscreen)
                        .focusable(),
                    shape = RoundedCornerShape(10.dp),
                    color = if (fullscreenNavFocused) Color(0xFF006B80)
                        else MaterialTheme.colorScheme.surfaceVariant,
                    border = null
                ) {
                    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 7.dp),
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("⛶", color = if (fullscreenNavFocused) Color.White else MaterialTheme.colorScheme.primary,
                            style = MaterialTheme.typography.titleMedium)
                        Text("Full", color = if (fullscreenNavFocused) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsModeCard(
    title: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val preview = when (title) {
        "Multi-View" -> "▦   ▣   ▦"
        "Rich Center" -> "▣   ▰   ▣"
        "Compact Carousel" -> "▣   ▣   ▣"
        "Social & Chat Focus" -> "☷   ▣   ☷"
        else -> "▥   ◷   ▤"
    }
    Surface(
        modifier = modifier.height(94.dp).clickable(onClick = onClick).focusable(),
        shape = RoundedCornerShape(11.dp),
        color = if (selected) MaterialTheme.colorScheme.secondaryContainer
            else MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            if (selected) 1.8.dp else 1.dp,
            if (selected) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.outline
        )
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(horizontal = 7.dp, vertical = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                RadioButton(
                    selected = selected,
                    onClick = onClick,
                    modifier = Modifier.size(25.dp)
                )
                Spacer(Modifier.weight(1f))
                if (selected) {
                    Surface(
                        color = MaterialTheme.colorScheme.primary,
                        shape = RoundedCornerShape(50)
                    ) {
                        Text(
                            "AKTIF",
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                            color = MaterialTheme.colorScheme.onPrimary,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
            Text(
                preview,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold
            )
            Text(
                title,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun LandscapeModeOption(
    title: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).focusable(),
        shape = RoundedCornerShape(8.dp),
        color = if (selected) MaterialTheme.colorScheme.secondaryContainer
            else MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            if (selected) 1.5.dp else 0.7.dp,
            if (selected) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.outline
        )
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 1.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            RadioButton(selected = selected, onClick = onClick)
            Text(
                title,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodySmall,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
            )
            if (selected) {
                Text("AKTIF", color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun FeatureToggleRow(
    title: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(9.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                Text(description, style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(checked = checked, onCheckedChange = onCheckedChange)
        }
    }
}

// =====================================================
// KAD PILIHAN TEMA
// =====================================================

@Composable
private fun ThemeOption(
    theme: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            if (selected) 2.dp else 1.dp,
            if (selected) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.outline
        ),
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).focusable()
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(7.dp),
                color = themePreviewColor(theme),
                modifier = Modifier.size(28.dp)
            ) {}
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    theme,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
                Text(
                    if (selected) "Digunakan" else "Pilih tema",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (selected) {
                Text(
                    "✓",
                    color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

// =====================================================
// MAKLUMAT APLIKASI
// =====================================================

@Composable
private fun AppInfoCard(
    channelCount: Int,
    playlistCount: Int
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Text(
                "Maklumat Aplikasi",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Medium
            )
            Text("Nama: Nt-User M3U Studio")
            Text("Versi: 1.0.0")
            Text("Jumlah saluran: $channelCount")
            Text("Playlist diimport: $playlistCount")
            Text(
                "Ciri tambahan seperti Cloud Backup dan EPG akan dibangunkan dalam kemas kini seterusnya.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

// =====================================================
// STATUS LIVE / DEAD
// =====================================================

@Composable
private fun StatusPill(status: String) {
    val isOnline = status == "LIVE" || status == "ONLINE"
    val displayStatus = if (isOnline) "LIVE" else "DEAD"

    Surface(
        shape = RoundedCornerShape(999.dp),
        color = if (isOnline) Color(0xFF1E8E3E).copy(alpha = 0.16f)
        else MaterialTheme.colorScheme.error.copy(alpha = 0.16f)
    ) {
        Text(
            text = displayStatus,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = if (isOnline) Color(0xFF34A853)
            else MaterialTheme.colorScheme.error,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}

// =====================================================
// EMPTY STATE
// =====================================================

@Composable
private fun MinimalEmptyState(message: String) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(16.dp)
        )
    }
}


// =====================================================
// DIALOG SUSUNAN KATEGORI
// =====================================================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CategoryOrderDialog(
    categories: List<String>,
    orderMode: String,
    onModeChange: (String) -> Unit,
    onMove: (Int, Int) -> Unit,
    onReset: () -> Unit,
    onCancel: (List<String>, String) -> Unit,
    onDismiss: () -> Unit
) {
    val originalCategories = remember { categories.toList() }
    val originalMode = remember { orderMode }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = { onCancel(originalCategories, originalMode) },
        sheetState = sheetState,
        scrimColor = Color.Black.copy(alpha = 0.78f),
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().heightIn(max = 620.dp)
                .padding(horizontal = 16.dp).navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Susun Kategori", modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                TextButton(onClick = { onCancel(originalCategories, originalMode) }) { Text("Batal") }
            }
            Text("Pilih susunan kategori:", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = orderMode == "A-Z",
                    onClick = { onModeChange("A-Z") }, label = { Text("Abjad A-Z") })
                FilterChip(selected = orderMode == "Manual",
                    onClick = { onModeChange("Manual") }, label = { Text("Manual") })
            }
            Text(
                if (orderMode == "Manual") "Tekan lama pemegang ≡ dan heret kategori, atau gunakan anak panah."
                else "Pilih Manual untuk mengubah turutan kategori.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            HorizontalDivider()
            Column(
                modifier = Modifier.fillMaxWidth().weight(1f, fill = false)
                    .heightIn(max = 390.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                categories.forEachIndexed { index, category ->
                    var dragDistance by remember(index, category) { mutableFloatStateOf(0f) }
                    Row(
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                RoundedCornerShape(9.dp))
                            .padding(start = 10.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("${index + 1}. $category", modifier = Modifier.weight(1f),
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (orderMode == "Manual") {
                            Box(
                                modifier = Modifier.size(width = 34.dp, height = 42.dp)
                                    .pointerInput(index, categories.size) {
                                        detectDragGesturesAfterLongPress(
                                            onDragStart = { dragDistance = 0f },
                                            onDrag = { change, amount ->
                                                change.consume()
                                                dragDistance += amount.y
                                            },
                                            onDragEnd = {
                                                val target = (index + (dragDistance / 50.dp.toPx()).roundToInt())
                                                    .coerceIn(categories.indices)
                                                if (target != index) onMove(index, target)
                                                dragDistance = 0f
                                            },
                                            onDragCancel = { dragDistance = 0f }
                                        )
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Text("≡", color = MaterialTheme.colorScheme.primary,
                                    style = MaterialTheme.typography.titleLarge)
                            }
                            TextButton(enabled = index > 0,
                                onClick = { onMove(index, index - 1) },
                                contentPadding = PaddingValues(horizontal = 5.dp)) {
                                Text("▲", color = if (index > 0) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.25f))
                            }
                            TextButton(enabled = index < categories.lastIndex,
                                onClick = { onMove(index, index + 1) },
                                contentPadding = PaddingValues(horizontal = 5.dp)) {
                                Text("▼", color = if (index < categories.lastIndex)
                                    MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.25f))
                            }
                        }
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 3.dp, bottom = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = onReset, enabled = orderMode == "Manual") { Text("Reset") }
                Button(onClick = onDismiss) { Text("Selesai") }
            }
        }
    }
}

@Composable
private fun TrackSelectionOverlayContent(
    trackType: Int,
    title: String,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val player = remember(context) { M3uPlayer.getPlayer(context) }
    val groups = player.currentTracks.groups.filter {
        it.type == trackType && it.isSupported
    }

        Surface(
            modifier = Modifier.widthIn(min = 110.dp, max = 190.dp)
                .heightIn(max = 260.dp),
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.68f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)),
            tonalElevation = 0.dp,
            shadowElevation = 8.dp
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 5.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.65f))
                Column(
                    modifier = Modifier.weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (trackType == C.TRACK_TYPE_TEXT) {
                        val disabled = trackType in player.trackSelectionParameters.disabledTrackTypes
                        Surface(
                            modifier = Modifier.fillMaxWidth().clickable {
                                player.trackSelectionParameters =
                                    player.trackSelectionParameters.buildUpon()
                                        .setTrackTypeDisabled(trackType, !disabled)
                                        .build()
                            },
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                val switchProgress by animateFloatAsState(
                                    targetValue = if (disabled) 0f else 1f,
                                    animationSpec = androidx.compose.animation.core.tween(durationMillis = 180),
                                    label = "subtitleSwitchPosition"
                                )
                                val switchColor by animateColorAsState(
                                    targetValue = if (disabled) Color(0xFFE53935) else Color(0xFF2E7D32),
                                    animationSpec = androidx.compose.animation.core.tween(durationMillis = 180),
                                    label = "subtitleSwitchColor"
                                )
                                Canvas(modifier = Modifier.size(width = 32.dp, height = 18.dp)) {
                                    drawRoundRect(
                                        color = switchColor,
                                        cornerRadius = CornerRadius(size.height / 2f)
                                    )
                                    drawCircle(
                                        color = Color.White,
                                        radius = size.height * 0.38f,
                                        center = Offset(
                                            x = size.height / 2f +
                                                (size.width - size.height) * switchProgress,
                                            y = size.height / 2f
                                        )
                                    )
                                }
                                Spacer(modifier = Modifier.width(7.dp))
                                Text(
                                    text = if (disabled) "OFF" else "ON",
                                    color = if (disabled) Color(0xFFE53935) else Color(0xFF2E7D32),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }

                    groups.forEachIndexed { groupIndex, group ->
                        for (trackIndex in 0 until group.length) {
                            val format = group.getTrackFormat(trackIndex)
                            val label = format.label?.takeIf { it.isNotBlank() }
                                ?: format.language?.takeIf { it.isNotBlank() && it != "und" }
                                ?: format.id?.takeIf { it.isNotBlank() }
                                ?: "Trek ${trackIndex + 1}"
                            val selected = group.isTrackSelected(trackIndex)
                            Surface(
                                modifier = Modifier.fillMaxWidth().clickable {
                                    player.trackSelectionParameters =
                                        player.trackSelectionParameters.buildUpon()
                                            .setTrackTypeDisabled(trackType, false)
                                            .clearOverridesOfType(trackType)
                                            .addOverride(
                                                androidx.media3.common.TrackSelectionOverride(
                                                    group.mediaTrackGroup,
                                                    listOf(trackIndex)
                                                )
                                            )
                                            .build()
                                    onDismiss()
                                },
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        label,
                                        modifier = Modifier.weight(1f),
                                        color = MaterialTheme.colorScheme.onSurface,
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                    if (selected) {
                                        Text("✓", color = MaterialTheme.colorScheme.primary,
                                            fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
}
