package com.ntuser.m3ustudio

import android.os.Bundle
import android.net.Uri
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.C
import androidx.media3.ui.PlayerView
import androidx.media3.ui.TrackSelectionDialogBuilder
import kotlinx.coroutines.launch
import java.util.UUID

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            M3UStudioApp()
        }
    }
}

// =========================================================
// SISTEM TEMA
// =========================================================

private val studioThemes = listOf(
    "Ocean Blue",
    "Emerald Green",
    "Royal Purple",
    "Sunset Orange",
    "Rose Pink",
    "Midnight Dark"
)

private fun studioColorScheme(theme: String): ColorScheme {
    return when (theme) {

        "Emerald Green" -> lightColorScheme(
            primary = Color(0xFF087F5B),
            onPrimary = Color.White,
            secondary = Color(0xFF20A779),
            background = Color(0xFFF1FAF5),
            surface = Color.White,
            surfaceVariant = Color(0xFFE0F2E9),
            onBackground = Color(0xFF15372A),
            onSurface = Color(0xFF15372A),
            onSurfaceVariant = Color(0xFF527365),
            outline = Color(0xFFB9D8C8)
        )

        "Royal Purple" -> lightColorScheme(
            primary = Color(0xFF7048B8),
            onPrimary = Color.White,
            secondary = Color(0xFF9B72D0),
            background = Color(0xFFF7F3FC),
            surface = Color.White,
            surfaceVariant = Color(0xFFEDE4F8),
            onBackground = Color(0xFF302044),
            onSurface = Color(0xFF302044),
            onSurfaceVariant = Color(0xFF746384),
            outline = Color(0xFFD6C5E8)
        )

        "Sunset Orange" -> lightColorScheme(
            primary = Color(0xFFD65A1F),
            onPrimary = Color.White,
            secondary = Color(0xFFF09A38),
            background = Color(0xFFFFF6EF),
            surface = Color.White,
            surfaceVariant = Color(0xFFFFE9D8),
            onBackground = Color(0xFF452719),
            onSurface = Color(0xFF452719),
            onSurfaceVariant = Color(0xFF89634F),
            outline = Color(0xFFEBCBB5)
        )

        "Rose Pink" -> lightColorScheme(
            primary = Color(0xFFC04478),
            onPrimary = Color.White,
            secondary = Color(0xFFE477A3),
            background = Color(0xFFFFF3F7),
            surface = Color.White,
            surfaceVariant = Color(0xFFFBE1EB),
            onBackground = Color(0xFF482536),
            onSurface = Color(0xFF482536),
            onSurfaceVariant = Color(0xFF8B6477),
            outline = Color(0xFFEAC3D3)
        )

        "Midnight Dark" -> darkColorScheme(
            primary = Color(0xFF8AB4F8),
            onPrimary = Color(0xFF062E6F),
            secondary = Color(0xFF81C995),
            background = Color(0xFF0B1020),
            surface = Color(0xFF151D30),
            surfaceVariant = Color(0xFF222D43),
            onBackground = Color(0xFFE8EEFA),
            onSurface = Color(0xFFE8EEFA),
            onSurfaceVariant = Color(0xFFA7B5CC),
            outline = Color(0xFF35435C)
        )

        else -> lightColorScheme(
            primary = Color(0xFF1769AA),
            onPrimary = Color.White,
            secondary = Color(0xFF00A6A6),
            background = Color(0xFFF0F7FC),
            surface = Color.White,
            surfaceVariant = Color(0xFFE0EFF8),
            onBackground = Color(0xFF17324D),
            onSurface = Color(0xFF17324D),
            onSurfaceVariant = Color(0xFF607D96),
            outline = Color(0xFFBDD5E6)
        )
    }
}

private fun themeColor(theme: String): Color {
    return when (theme) {
        "Emerald Green" -> Color(0xFF087F5B)
        "Royal Purple" -> Color(0xFF7048B8)
        "Sunset Orange" -> Color(0xFFD65A1F)
        "Rose Pink" -> Color(0xFFC04478)
        "Midnight Dark" -> Color(0xFF8AB4F8)
        else -> Color(0xFF1769AA)
    }
}

// =========================================================
// SAMARKAN URL UNTUK LAPORAN DIAGNOSTIK
// =========================================================

private fun redactStreamUrl(rawUrl: String?): String {
    if (rawUrl.isNullOrBlank()) return "-"

    return try {
        val uri = Uri.parse(rawUrl)

        Uri.Builder()
            .scheme(uri.scheme)
            .encodedAuthority(
                buildString {
                    append(uri.host ?: "")
                    if (uri.port != -1) {
                        append(":")
                        append(uri.port)
                    }
                }
            )
            .encodedPath(uri.encodedPath)
            .build()
            .toString()
    } catch (_: Exception) {
        "[URL disamarkan]"
    }
}

// =========================================================
// PARSE HTTP HEADERS
// =========================================================

private fun parseHeaderText(text: String): Map<String, String> {
    return text.lines()
        .mapNotNull { line ->
            val separator = line.indexOf(":")
            if (separator <= 0) {
                null
            } else {
                val headerName = line.substring(0, separator).trim()
                val headerValue = line.substring(separator + 1).trim()

                if (headerName.isBlank()) null
                else headerName to headerValue
            }
        }
        .toMap()
}

// =========================================================
// PEMILIH AUDIO DAN SUBTITLE
// =========================================================

private fun showTrackSelection(
    context: android.content.Context,
    trackType: Int,
    title: String
) {
    try {
        val player = M3uPlayer.getPlayer(context)

        val hasTrack = player.currentTracks.groups.any { group ->
            group.type == trackType && group.isSupported
        }

        if (!hasTrack) {
            val message = if (trackType == C.TRACK_TYPE_TEXT) {
                "Stream ini tidak menyediakan subtitle."
            } else {
                "Stream ini tidak menyediakan trek audio."
            }

            Toast.makeText(
                context,
                message,
                Toast.LENGTH_LONG
            ).show()

            return
        }

        TrackSelectionDialogBuilder(
            context,
            title,
            player,
            trackType
        )
            .setShowDisableOption(trackType == C.TRACK_TYPE_TEXT)
            .build()
            .show()

    } catch (e: Exception) {
        Toast.makeText(
            context,
            "Tidak dapat membuka pilihan trek: ${e.message}",
            Toast.LENGTH_LONG
        ).show()
    }
}

// =========================================================
// APLIKASI UTAMA
// =========================================================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun M3UStudioApp() {

    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val scope = rememberCoroutineScope()

    val themePreferences = remember {
        context.getSharedPreferences(
            "m3u_studio_theme",
            android.content.Context.MODE_PRIVATE
        )
    }

    var selectedTheme by remember {
        mutableStateOf(
            themePreferences.getString(
                "selected_theme",
                "Ocean Blue"
            ) ?: "Ocean Blue"
        )
    }

    var selectedTab by remember { mutableIntStateOf(0) }
    var isFullscreen by remember { mutableStateOf(false) }

    LaunchedEffect(selectedTheme) {
        themePreferences.edit()
            .putString("selected_theme", selectedTheme)
            .apply()
    }

    var showAddDialog by remember { mutableStateOf(false) }
    var editingChannel by remember { mutableStateOf<M3uChannel?>(null) }

    val initialChannels = remember {
        M3uStorage.load(context).also {
            M3uStorage.initializeTracking(context, it)
        }
    }

    var channels by remember {
        mutableStateOf(initialChannels)
    }

    var importedPlaylists by remember {
        mutableStateOf(M3uStorage.loadPlaylists(context))
    }

    var playlistToDelete by remember {
        mutableStateOf<M3uImportedPlaylist?>(null)
    }

    var searchQuery by remember { mutableStateOf("") }
    var selectedCategoryFilter by remember { mutableStateOf("Semua") }
    var channelSearch by remember { mutableStateOf("") }
    var categorySearch by remember { mutableStateOf("") }

    var sortMode by remember { mutableStateOf("A-Z") }
    var showSortMenu by remember { mutableStateOf(false) }
    var selectionMode by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf(setOf<String>()) }

    var expandedCategory by remember { mutableStateOf<String?>(null) }

    var streamStatus by remember {
        mutableStateOf<Map<String, String>>(emptyMap())
    }

    var checkingId by remember { mutableStateOf<String?>(null) }
    var isCheckingAll by remember { mutableStateOf(false) }

    var playingChannel by remember { mutableStateOf<M3uChannel?>(null) }
    var showPlaybackError by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        onDispose {
            M3uPlayer.release()
        }
    }

    // SIMPAN SALURAN

    fun saveChannels(updated: List<M3uChannel>) {
        channels = updated
        M3uStorage.save(context, updated)

        val validIds = updated.map { it.id }.toSet()
        selectedIds = selectedIds.intersect(validIds)

        streamStatus = streamStatus.filterKeys {
            it in validIds
        }
    }

    // NAMA FAIL PLAYLIST

    fun getPlaylistFileName(uri: Uri): String {
        var fileName = ""

        context.contentResolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME),
            null,
            null,
            null
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                val index = cursor.getColumnIndex(
                    OpenableColumns.DISPLAY_NAME
                )

                if (index >= 0) {
                    fileName = cursor.getString(index).orEmpty()
                }
            }
        }

        return fileName.ifBlank { "Playlist M3U" }
    }

    // KATEGORI

    val allCategoryNames = remember(channels) {
        listOf("Semua") + channels.map {
            it.category.ifBlank { "Uncategorized" }
        }.distinct().sortedBy { it.lowercase() }
    }

    val filteredChannels = channels.filter { channel ->
        val catName = channel.category.ifBlank {
            "Uncategorized"
        }

        val matchCat =
            selectedCategoryFilter == "Semua" ||
                catName.equals(selectedCategoryFilter, ignoreCase = true)

        val matchQuery =
            searchQuery.isBlank() ||
                channel.name.contains(searchQuery, ignoreCase = true) ||
                catName.contains(searchQuery, ignoreCase = true) ||
                channel.url.contains(searchQuery, ignoreCase = true)

        matchCat && matchQuery
    }

    val sortedChannels = when (sortMode) {
        "Z-A" -> filteredChannels.sortedByDescending {
            it.name.lowercase()
        }

        "Kategori" -> filteredChannels.sortedWith(
            compareBy<M3uChannel> {
                it.category.ifBlank { "Uncategorized" }.lowercase()
            }.thenBy {
                it.name.lowercase()
            }
        )

        else -> filteredChannels.sortedBy {
            it.name.lowercase()
        }
    }

    val categoriesMap = channels.groupBy {
        it.category.ifBlank { "Uncategorized" }
    }

    val filteredCategoryKeys = categoriesMap.keys
        .filter {
            categorySearch.isBlank() ||
                it.contains(categorySearch, ignoreCase = true)
        }
        .sortedBy { it.lowercase() }

    val searchedPlayChannels = channels.filter { channel ->
        channelSearch.isBlank() ||
            channel.name.contains(channelSearch, ignoreCase = true) ||
            channel.category.contains(channelSearch, ignoreCase = true) ||
            channel.url.contains(channelSearch, ignoreCase = true)
    }.sortedBy {
        it.name.lowercase()
    }

    // IMPORT M3U

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            try {
                val fileName = getPlaylistFileName(uri)
                val content = M3uFileManager.readFromUri(context, uri)
                val imported = M3uParser.parse(content)

                val merged = M3uMerger.merge(
                    listOf(channels, imported)
                )

                M3uStorage.registerImportedPlaylist(
                    context = context,
                    name = fileName,
                    importedChannels = imported,
                    mergedChannels = merged
                )

                importedPlaylists = M3uStorage.loadPlaylists(context)
                saveChannels(merged)

                Toast.makeText(
                    context,
                    "${imported.size} saluran berjaya diimport",
                    Toast.LENGTH_LONG
                ).show()

            } catch (e: Exception) {
                Toast.makeText(
                    context,
                    "Gagal membaca fail M3U: ${e.message}",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    // MERGE PLAYLIST

    val mergeLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            try {
                val fileName = getPlaylistFileName(uri)
                val content = M3uFileManager.readFromUri(context, uri)
                val imported = M3uParser.parse(content)
                val oldCount = channels.size

                val merged = M3uMerger.merge(
                    listOf(channels, imported)
                )

                M3uStorage.registerImportedPlaylist(
                    context = context,
                    name = fileName,
                    importedChannels = imported,
                    mergedChannels = merged
                )

                importedPlaylists = M3uStorage.loadPlaylists(context)
                saveChannels(merged)

                Toast.makeText(
                    context,
                    "${merged.size - oldCount} saluran baharu digabungkan",
                    Toast.LENGTH_LONG
                ).show()

            } catch (e: Exception) {
                Toast.makeText(
                    context,
                    "Gagal menggabungkan playlist: ${e.message}",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    // EXPORT M3U

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("audio/x-mpegurl")
    ) { uri ->
        if (uri != null) {
            try {
                val success = M3uFileManager.writeToUri(
                    context,
                    uri,
                    M3uParser.generate(channels)
                )

                Toast.makeText(
                    context,
                    if (success) {
                        "Playlist berjaya dieksport!"
                    } else {
                        "Gagal eksport playlist"
                    },
                    Toast.LENGTH_LONG
                ).show()

            } catch (e: Exception) {
                Toast.makeText(
                    context,
                    "Ralat semasa eksport: ${e.message}",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    // SEMAK SATU STREAM

    fun checkSingleStream(channel: M3uChannel) {
        if (checkingId != null || isCheckingAll) return

        scope.launch {
            checkingId = channel.id

            try {
                val online = M3uStreamChecker.check(channel)

                streamStatus = streamStatus + (
                    channel.id to if (online) "ONLINE" else "OFFLINE"
                )

            } catch (_: Exception) {
                streamStatus = streamStatus + (
                    channel.id to "OFFLINE"
                )

            } finally {
                checkingId = null
            }
        }
    }

    // SEMAK SEMUA STREAM

    fun checkAllStreams() {
        if (
            checkingId != null ||
            isCheckingAll ||
            channels.isEmpty()
        ) return

        scope.launch {
            isCheckingAll = true

            try {
                for (channel in channels) {
                    checkingId = channel.id

                    val online = try {
                        M3uStreamChecker.check(channel)
                    } catch (_: Exception) {
                        false
                    }

                    streamStatus = streamStatus + (
                        channel.id to if (online) "ONLINE" else "OFFLINE"
                    )
                }

                Toast.makeText(
                    context,
                    "Semakan stream selesai",
                    Toast.LENGTH_SHORT
                ).show()

            } finally {
                checkingId = null
                isCheckingAll = false
            }
        }
    }

    MaterialTheme(
        colorScheme = studioColorScheme(selectedTheme)
    ) {

        Scaffold(
            topBar = {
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
                    },
                    actions = {
                        if (selectedTab == 0) {
                            IconButton(
                                onClick = {
                                    showAddDialog = true
                                }
                            ) {
                                Text(
                                    "+",
                                    style = MaterialTheme.typography.headlineSmall
                                )
                            }
                        }

                        TextButton(
                            onClick = {
                                selectedTab = 3
                            }
                        ) {
                            Text("Tema")
                        }
                    }
                )
            },

            bottomBar = {
                NavigationBar(tonalElevation = 0.dp) {

                    NavigationBarItem(
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        icon = { Text("≡") },
                        label = { Text("Playlist") }
                    )

                    NavigationBarItem(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        icon = { Text("▶") },
                        label = { Text("Pemain") }
                    )

                    NavigationBarItem(
                        selected = selectedTab == 2,
                        onClick = { selectedTab = 2 },
                        icon = { Text("◫") },
                        label = { Text("Kategori") }
                    )

                    NavigationBarItem(
                        selected = selectedTab == 3,
                        onClick = { selectedTab = 3 },
                        icon = { Text("⚙") },
                        label = { Text("Tetapan") }
                    )
                }
            }
        ) { padding ->

            // =================================================
            // TAB 1: PEMAIN
            // =================================================

            if (selectedTab == 1) {

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding)
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {

                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(
                            1.dp,
                            MaterialTheme.colorScheme.outline
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {

                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {

                            // PLAYER BIASA
                            // Apabila fullscreen dibuka, PlayerView ini dikeluarkan
                            // daripada komposisi untuk elak satu player melekat
                            // pada dua PlayerView serentak.

                            if (!isFullscreen) {
                                AndroidView(
                                    factory = { playerContext ->
                                        PlayerView(playerContext).apply {
                                            player = M3uPlayer.getPlayer(playerContext)
                                            useController = true
                                            setShowBuffering(
                                                PlayerView.SHOW_BUFFERING_ALWAYS
                                            )
                                        }
                                    },
                                    update = { playerView ->
                                        val currentPlayer =
                                            M3uPlayer.getPlayer(context)

                                        if (playerView.player !== currentPlayer) {
                                            playerView.player = currentPlayer
                                        }
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(145.dp)
                                )
                            }

                            // BUTANG FULLSCREEN, SUBTITLE DAN AUDIO

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {

                                FilledTonalButton(
                                    onClick = {
                                        isFullscreen = true
                                    },
                                    contentPadding = PaddingValues(
                                        horizontal = 12.dp,
                                        vertical = 7.dp
                                    )
                                ) {
                                    Text("⛶ Full Screen")
                                }

                                OutlinedButton(
                                    onClick = {
                                        showTrackSelection(
                                            context,
                                            C.TRACK_TYPE_TEXT,
                                            "Pilih Subtitle"
                                        )
                                    },
                                    contentPadding = PaddingValues(
                                        horizontal = 12.dp,
                                        vertical = 7.dp
                                    )
                                ) {
                                    Text("Subtitle")
                                }

                                OutlinedButton(
                                    onClick = {
                                        showTrackSelection(
                                            context,
                                            C.TRACK_TYPE_AUDIO,
                                            "Pilih Audio"
                                        )
                                    },
                                    contentPadding = PaddingValues(
                                        horizontal = 12.dp,
                                        vertical = 7.dp
                                    )
                                ) {
                                    Text("Audio")
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {

                                Text(
                                    playingChannel?.name
                                        ?: "Tiada saluran dipilih",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )

                                Text(
                                    M3uPlayer.playbackStatus.value,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            if (M3uPlayer.playbackError.value.isNotBlank()) {

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {

                                    TextButton(
                                        onClick = {
                                            showPlaybackError = !showPlaybackError
                                        },
                                        contentPadding = PaddingValues(
                                            horizontal = 4.dp,
                                            vertical = 0.dp
                                        )
                                    ) {
                                        Text(
                                            if (showPlaybackError) {
                                                "Tutup Ralat"
                                            } else {
                                                "Lihat Ralat"
                                            },
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                    }

                                    if (playingChannel != null) {
                                        TextButton(
                                            onClick = {
                                                val report = """
NT-USER M3U STUDIO - LAPORAN DIAGNOSTIK
Saluran: ${playingChannel?.name ?: "-"}
URL: ${redactStreamUrl(playingChannel?.url)}
Status: ${M3uPlayer.playbackStatus.value}
Ralat: ${M3uPlayer.playbackError.value}
Diagnostik: ${M3uPlayer.playbackDiagnostics.value}
                                                """.trimIndent()

                                                clipboardManager.setText(
                                                    AnnotatedString(report)
                                                )

                                                Toast.makeText(
                                                    context,
                                                    "Laporan disalin",
                                                    Toast.LENGTH_SHORT
                                                ).show()
                                            },
                                            contentPadding = PaddingValues(
                                                horizontal = 4.dp,
                                                vertical = 0.dp
                                            )
                                        ) {
                                            Text(
                                                "Salin Log",
                                                style = MaterialTheme.typography.labelSmall
                                            )
                                        }
                                    }
                                }

                                if (showPlaybackError) {
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = MaterialTheme.colorScheme.surfaceVariant,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(max = 68.dp)
                                    ) {
                                        Text(
                                            M3uPlayer.playbackError.value,
                                            color = MaterialTheme.colorScheme.error,
                                            style = MaterialTheme.typography.bodySmall,
                                            modifier = Modifier
                                                .padding(8.dp)
                                                .verticalScroll(rememberScrollState())
                                        )
                                    }
                                }
                            }
                        }
                    }

                    OutlinedTextField(
                        value = channelSearch,
                        onValueChange = { channelSearch = it },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        placeholder = {
                            Text("Cari saluran untuk dimainkan...")
                        },
                        singleLine = true
                    )

                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {

                        if (searchedPlayChannels.isEmpty()) {
                            item {
                                MinimalEmptyState(
                                    message = if (channels.isEmpty()) {
                                        "Belum ada saluran. Pergi ke tab Playlist untuk import M3U."
                                    } else {
                                        "Tiada saluran sepadan dengan carian."
                                    }
                                )
                            }
                        }

                        items(
                            items = searchedPlayChannels,
                            key = { it.id }
                        ) { channel ->

                            val isCurrent =
                                playingChannel?.id == channel.id

                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(
                                    1.dp,
                                    if (isCurrent) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.outline
                                    }
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        showPlaybackError = false
                                        playingChannel = channel
                                        M3uPlayer.play(context, channel)
                                    }
                            ) {

                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(
                                            horizontal = 14.dp,
                                            vertical = 10.dp
                                        ),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {

                                    Column(
                                        modifier = Modifier
                                            .weight(1f)
                                            .padding(end = 8.dp),
                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Text(
                                            channel.name,
                                            style = MaterialTheme.typography.bodyLarge,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )

                                        Text(
                                            channel.category.ifBlank {
                                                "Uncategorized"
                                            },
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }

                                    FilledTonalButton(
                                        onClick = {
                                            showPlaybackError = false
                                            playingChannel = channel
                                            M3uPlayer.play(context, channel)
                                        },
                                        contentPadding = PaddingValues(
                                            horizontal = 14.dp,
                                            vertical = 6.dp
                                        )
                                    ) {
                                        Text(if (isCurrent) "Main" else "▶")
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // =================================================
            // TAB 0: PLAYLIST
            // =================================================

            else if (selectedTab == 0) {

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding)
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {

                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp),
                            placeholder = {
                                Text("Cari nama, kategori, URL...")
                            },
                            singleLine = true
                        )

                        Box {
                            OutlinedButton(
                                onClick = { showSortMenu = true },
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(
                                    horizontal = 12.dp,
                                    vertical = 14.dp
                                )
                            ) {
                                Text(sortMode, maxLines = 1)
                            }

                            DropdownMenu(
                                expanded = showSortMenu,
                                onDismissRequest = { showSortMenu = false }
                            ) {
                                listOf("A-Z", "Z-A", "Kategori").forEach { option ->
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
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {

                        FilledTonalButton(
                            onClick = { showAddDialog = true }
                        ) {
                            Text("+ Tambah")
                        }

                        OutlinedButton(
                            onClick = {
                                importLauncher.launch(arrayOf("*/*"))
                            }
                        ) {
                            Text("Import")
                        }

                        OutlinedButton(
                            onClick = {
                                mergeLauncher.launch(arrayOf("*/*"))
                            }
                        ) {
                            Text("Merge")
                        }

                        OutlinedButton(
                            onClick = {
                                exportLauncher.launch("Nt-User-Playlist.m3u")
                            }
                        ) {
                            Text("Export")
                        }

                        OutlinedButton(
                            onClick = {
                                saveChannels(M3uCategory.organize(channels))

                                Toast.makeText(
                                    context,
                                    "Kategori dikemas kini",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        ) {
                            Text("Auto Kategori")
                        }

                        OutlinedButton(
                            onClick = { checkAllStreams() },
                            enabled = !isCheckingAll &&
                                checkingId == null &&
                                channels.isNotEmpty()
                        ) {
                            Text(
                                if (isCheckingAll) "Menyemak..." else "Semak Semua"
                            )
                        }

                        OutlinedButton(
                            onClick = {
                                selectionMode = !selectionMode
                                selectedIds = emptySet()
                            }
                        ) {
                            Text(if (selectionMode) "Batal" else "Pilih")
                        }
                    }

                    // PLAYLIST DIIMPORT

                    if (importedPlaylists.isNotEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(
                                1.dp,
                                MaterialTheme.colorScheme.outline
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    "Playlist Diimport (${importedPlaylists.size})",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold
                                )

                                importedPlaylists.forEach { playlist ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(
                                            modifier = Modifier
                                                .weight(1f)
                                                .padding(end = 8.dp)
                                        ) {
                                            Text(
                                                playlist.name,
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.Medium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )

                                            Text(
                                                "${playlist.channelCount} saluran",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }

                                        TextButton(
                                            onClick = {
                                                playlistToDelete = playlist
                                            }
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
                    }

                    // PENAPIS KATEGORI

                    if (allCategoryNames.size > 1) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            allCategoryNames.forEach { cat ->
                                FilterChip(
                                    selected = selectedCategoryFilter == cat,
                                    onClick = {
                                        selectedCategoryFilter = cat
                                    },
                                    label = {
                                        Text(cat, maxLines = 1)
                                    }
                                )
                            }
                        }
                    }

                    // MOD PILIH SALURAN

                    if (selectionMode) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "${selectedIds.size} dipilih",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Medium
                                )

                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    TextButton(
                                        onClick = {
                                            selectedIds =
                                                if (selectedIds.size == sortedChannels.size) {
                                                    emptySet()
                                                } else {
                                                    sortedChannels.map { it.id }.toSet()
                                                }
                                        }
                                    ) {
                                        Text(
                                            if (selectedIds.size == sortedChannels.size) {
                                                "Nyahpilih"
                                            } else {
                                                "Semua"
                                            }
                                        )
                                    }

                                    Button(
                                        onClick = {
                                            if (selectedIds.isNotEmpty()) {
                                                saveChannels(
                                                    channels.filter {
                                                        it.id !in selectedIds
                                                    }
                                                )

                                                selectedIds = emptySet()
                                                selectionMode = false

                                                Toast.makeText(
                                                    context,
                                                    "Saluran dipadam",
                                                    Toast.LENGTH_SHORT
                                                ).show()
                                            }
                                        },
                                        enabled = selectedIds.isNotEmpty(),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = MaterialTheme.colorScheme.error
                                        )
                                    ) {
                                        Text("Padam")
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

                    // SENARAI SALURAN

                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {

                        if (sortedChannels.isEmpty()) {
                            item {
                                MinimalEmptyState(
                                    message = if (channels.isEmpty()) {
                                        "Belum ada saluran. Tekan Import atau + Tambah."
                                    } else {
                                        "Tiada saluran ditemui."
                                    }
                                )
                            }
                        }

                        items(
                            items = sortedChannels,
                            key = { it.id }
                        ) { channel ->

                            val status: String? = streamStatus[channel.id]

                            val catDisplay = channel.category.ifBlank {
                                "Uncategorized"
                            }

                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(
                                    1.dp,
                                    MaterialTheme.colorScheme.outline
                                ),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        if (selectionMode) {
                                            Checkbox(
                                                checked = channel.id in selectedIds,
                                                onCheckedChange = { checked ->
                                                    selectedIds =
                                                        if (checked) {
                                                            selectedIds + channel.id
                                                        } else {
                                                            selectedIds - channel.id
                                                        }
                                                },
                                                modifier = Modifier
                                                    .size(32.dp)
                                                    .padding(end = 6.dp)
                                            )
                                        }

                                        Text(
                                            channel.name,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )

                                        if (status != null) {
                                            StatusPill(status = status)
                                        }
                                    }

                                    Text(
                                        catDisplay,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )

                                    Text(
                                        channel.url,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.End,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        TextButton(
                                            onClick = {
                                                playingChannel = channel
                                                M3uPlayer.play(context, channel)
                                                selectedTab = 1
                                            },
                                            contentPadding = PaddingValues(
                                                horizontal = 8.dp,
                                                vertical = 2.dp
                                            )
                                        ) {
                                            Text(
                                                "Play",
                                                style = MaterialTheme.typography.labelLarge
                                            )
                                        }

                                        TextButton(
                                            onClick = {
                                                checkSingleStream(channel)
                                            },
                                            enabled = checkingId == null &&
                                                !isCheckingAll,
                                            contentPadding = PaddingValues(
                                                horizontal = 8.dp,
                                                vertical = 2.dp
                                            )
                                        ) {
                                            Text(
                                                if (checkingId == channel.id) "..." else "Semak",
                                                style = MaterialTheme.typography.labelLarge
                                            )
                                        }

                                        TextButton(
                                            onClick = {
                                                editingChannel = channel
                                            },
                                            contentPadding = PaddingValues(
                                                horizontal = 8.dp,
                                                vertical = 2.dp
                                            )
                                        ) {
                                            Text(
                                                "Edit",
                                                style = MaterialTheme.typography.labelLarge
                                            )
                                        }

                                        TextButton(
                                            onClick = {
                                                saveChannels(
                                                    channels.filter {
                                                        it.id != channel.id
                                                    }
                                                )
                                            },
                                            contentPadding = PaddingValues(
                                                horizontal = 8.dp,
                                                vertical = 2.dp
                                            )
                                        ) {
                                            Text(
                                                "Padam",
                                                color = MaterialTheme.colorScheme.error,
                                                style = MaterialTheme.typography.labelLarge
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // =================================================
            // TAB 2: KATEGORI
            // =================================================

            else if (selectedTab == 2) {

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding)
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "${categoriesMap.size} Kategori",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )

                        OutlinedButton(
                            onClick = {
                                saveChannels(M3uCategory.organize(channels))

                                Toast.makeText(
                                    context,
                                    "Kategori dikemas kini",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        ) {
                            Text("Auto Susun")
                        }
                    }

                    OutlinedTextField(
                        value = categorySearch,
                        onValueChange = { categorySearch = it },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        placeholder = {
                            Text("Cari kategori...")
                        },
                        singleLine = true
                    )

                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {

                        if (filteredCategoryKeys.isEmpty()) {
                            item {
                                MinimalEmptyState("Tiada kategori ditemui.")
                            }
                        }

                        items(filteredCategoryKeys) { category ->

                            val itemsInCat = categoriesMap[category].orEmpty()
                            val isExpanded = expandedCategory == category

                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(
                                    1.dp,
                                    MaterialTheme.colorScheme.outline
                                ),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                expandedCategory =
                                                    if (isExpanded) null else category
                                            }
                                            .padding(
                                                horizontal = 14.dp,
                                                vertical = 12.dp
                                            ),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            category,
                                            style = MaterialTheme.typography.bodyLarge,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )

                                        Text(
                                            "${itemsInCat.size}  ${if (isExpanded) "▲" else "▼"}",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }

                                    if (isExpanded) {
                                        HorizontalDivider(
                                            color = MaterialTheme.colorScheme.outline
                                        )

                                        itemsInCat.forEach { channel ->
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(
                                                        horizontal = 14.dp,
                                                        vertical = 8.dp
                                                    ),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Column(
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .padding(end = 8.dp)
                                                ) {
                                                    Text(
                                                        channel.name,
                                                        style = MaterialTheme.typography.bodyMedium,
                                                        fontWeight = FontWeight.Medium,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )

                                                    Text(
                                                        channel.url,
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }

                                                TextButton(
                                                    onClick = {
                                                        editingChannel = channel
                                                    }
                                                ) {
                                                    Text("Edit")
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
            // TAB 3: TETAPAN DAN TEMA
            // =================================================

            else {

                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding)
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {

                    item {
                        Text(
                            "Pilih Tema Warna",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )

                        Text(
                            "Pilih warna paparan aplikasi kegemaran anda.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    items(studioThemes) { theme ->

                        val isSelected = selectedTheme == theme

                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(
                                if (isSelected) 2.dp else 1.dp,
                                if (isSelected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.outline
                                }
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    selectedTheme = theme
                                }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = themeColor(theme),
                                    modifier = Modifier.size(38.dp)
                                ) {}

                                Column(
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(
                                        theme,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )

                                    Text(
                                        when (theme) {
                                            "Ocean Blue" -> "Biru laut yang segar dan profesional"
                                            "Emerald Green" -> "Hijau zamrud yang tenang"
                                            "Royal Purple" -> "Ungu elegan dan moden"
                                            "Sunset Orange" -> "Oren ceria dan bertenaga"
                                            "Rose Pink" -> "Merah jambu lembut"
                                            else -> "Tema gelap untuk suasana malam"
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }

                                if (isSelected) {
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

                    item {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(
                                1.dp,
                                MaterialTheme.colorScheme.outline
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    "Maklumat Aplikasi",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Medium
                                )

                                Text(
                                    "Nama: Nt-User M3U Studio",
                                    style = MaterialTheme.typography.bodyMedium
                                )

                                Text(
                                    "Versi: 1.0.0",
                                    style = MaterialTheme.typography.bodyMedium
                                )

                                Text(
                                    "Tema aktif: $selectedTheme",
                                    style = MaterialTheme.typography.bodyMedium
                                )

                                Text(
                                    "Jumlah saluran: ${channels.size}",
                                    style = MaterialTheme.typography.bodyMedium
                                )

                                Text(
                                    "Playlist diimport: ${importedPlaylists.size}",
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                        }
                    }

                    item {
                        Text(
                            "Ciri tambahan seperti Cloud Backup dan EPG akan dibangunkan dalam kemas kini seterusnya.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // =====================================================
        // DIALOG FULL SCREEN
        // =====================================================

        if (isFullscreen) {
            Dialog(
                onDismissRequest = {
                    isFullscreen = false
                },
                properties = DialogProperties(
                    usePlatformDefaultWidth = false,
                    decorFitsSystemWindows = false
                )
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(0.dp)
                ) {

                    AndroidView(
                        factory = { playerContext ->
                            PlayerView(playerContext).apply {
                                player = M3uPlayer.getPlayer(playerContext)
                                useController = true
                                setShowBuffering(
                                    PlayerView.SHOW_BUFFERING_ALWAYS
                                )
                            }
                        },
                        update = { playerView ->
                            val currentPlayer =
                                M3uPlayer.getPlayer(context)

                            if (playerView.player !== currentPlayer) {
                                playerView.player = currentPlayer
                            }
                        },
                        modifier = Modifier.fillMaxSize()
                    )

                    Surface(
                        shape = RoundedCornerShape(50),
                        color = Color.Black.copy(alpha = 0.65f),
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(16.dp)
                            .clickable {
                                isFullscreen = false
                            }
                    ) {
                        Text(
                            "✕",
                            color = Color.White,
                            style = MaterialTheme.typography.titleLarge,
                            modifier = Modifier.padding(
                                horizontal = 16.dp,
                                vertical = 8.dp
                            )
                        )
                    }
                }
            }
        }

        // =====================================================
        // DIALOG PADAM PLAYLIST
        // =====================================================

        playlistToDelete?.let { playlist ->
            AlertDialog(
                onDismissRequest = {
                    playlistToDelete = null
                },
                title = {
                    Text("Padam Playlist?")
                },
                text = {
                    Text(
                        "Adakah anda pasti mahu memadam playlist \"${playlist.name}\"?\n\n" +
                            "Saluran yang hanya terdapat dalam playlist ini akan dipadam. " +
                            "Saluran yang turut terdapat dalam playlist lain atau ditambah secara manual akan dikekalkan."
                    )
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            val updatedChannels = M3uStorage.deletePlaylist(
                                context = context,
                                playlistId = playlist.id,
                                currentChannels = channels
                            )

                            saveChannels(updatedChannels)
                            importedPlaylists = M3uStorage.loadPlaylists(context)
                            playlistToDelete = null

                            Toast.makeText(
                                context,
                                "Playlist berjaya dipadam",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    ) {
                        Text(
                            "Ya, Padam",
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                },
                dismissButton = {
                    TextButton(
                        onClick = {
                            playlistToDelete = null
                        }
                    ) {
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
                onDismissRequest = {
                    showAddDialog = false
                },
                title = {
                    Text("Tambah Saluran")
                },
                text = {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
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
                    TextButton(
                        onClick = {
                            val cleanUrl = url.trim()

                            if (
                                name.isNotBlank() &&
                                (
                                    cleanUrl.startsWith("http://") ||
                                        cleanUrl.startsWith("https://")
                                    )
                            ) {
                                val newChannel = M3uChannel(
                                    id = UUID.randomUUID().toString(),
                                    name = name.trim(),
                                    url = cleanUrl,
                                    category = category.trim().ifBlank {
                                        M3uCategory.detect(name)
                                    }
                                )

                                val updatedChannels = M3uMerger.merge(
                                    listOf(
                                        channels,
                                        listOf(newChannel)
                                    )
                                )

                                val savedChannel = updatedChannels.firstOrNull {
                                    it.url.trim() == newChannel.url.trim()
                                }

                                if (savedChannel != null) {
                                    M3uStorage.markManualChannel(
                                        context,
                                        savedChannel.id
                                    )
                                }

                                saveChannels(updatedChannels)
                                showAddDialog = false

                            } else {
                                Toast.makeText(
                                    context,
                                    "Sila masukkan nama dan URL yang sah",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        }
                    ) {
                        Text("Simpan")
                    }
                },
                dismissButton = {
                    TextButton(
                        onClick = {
                            showAddDialog = false
                        }
                    ) {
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
                    onDismissRequest = {
                        editingChannel = null
                    },
                    title = {
                        Text("Edit Saluran")
                    },
                    text = {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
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
                                placeholder = {
                                    Text("Contoh: clearkey atau widevine")
                                },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )

                            OutlinedTextField(
                                value = drmLicenseKey,
                                onValueChange = { drmLicenseKey = it },
                                label = { Text("DRM License Key") },
                                placeholder = {
                                    Text("Masukkan DRM License Key")
                                },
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
                        TextButton(
                            onClick = {
                                val newUrl = url.trim()

                                if (
                                    name.isNotBlank() &&
                                    (
                                        newUrl.startsWith("http://") ||
                                            newUrl.startsWith("https://")
                                        )
                                ) {
                                    val parsedHeaders =
                                        parseHeaderText(customHeadersText)

                                    val parsedDrmHeaders =
                                        parseHeaderText(drmHeadersText)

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
                                        channels.map {
                                            if (it.id == original.id) {
                                                updatedChannel
                                            } else {
                                                it
                                            }
                                        }
                                    )

                                    streamStatus = streamStatus - original.id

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

                                            M3uPlayer.play(
                                                context,
                                                updatedChannel
                                            )
                                        }
                                    }

                                    editingChannel = null

                                    Toast.makeText(
                                        context,
                                        "Maklumat saluran berjaya disimpan",
                                        Toast.LENGTH_SHORT
                                    ).show()

                                } else {
                                    Toast.makeText(
                                        context,
                                        "Sila masukkan nama dan URL yang sah",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            }
                        ) {
                            Text("Simpan")
                        }
                    },
                    dismissButton = {
                        TextButton(
                            onClick = {
                                editingChannel = null
                            }
                        ) {
                            Text("Batal")
                        }
                    }
                )
            }
        }
    }
}

// =========================================================
// STATUS ONLINE / OFFLINE
// =========================================================

@Composable
private fun StatusPill(status: String) {

    val isOnline = status == "ONLINE"

    Surface(
        shape = RoundedCornerShape(999.dp),
        color = if (isOnline) {
            Color(0xFF1E8E3E).copy(alpha = 0.16f)
        } else {
            MaterialTheme.colorScheme.error.copy(alpha = 0.16f)
        }
    ) {
        Text(
            text = status,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = if (isOnline) {
                Color(0xFF34A853)
            } else {
                MaterialTheme.colorScheme.error
            },
            modifier = Modifier.padding(
                horizontal = 8.dp,
                vertical = 3.dp
            )
        )
    }
}

// =========================================================
// EMPTY STATE
// =========================================================

@Composable
private fun MinimalEmptyState(message: String) {

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            1.dp,
            MaterialTheme.colorScheme.outline
        ),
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
