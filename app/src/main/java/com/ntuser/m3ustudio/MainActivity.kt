package com.ntuser.m3ustudio

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            M3UStudioApp()
        }
    }
}

@OptIn(
    ExperimentalMaterial3Api::class,
    UnstableApi::class
)
@Composable
fun M3UStudioApp() {

    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val scope = rememberCoroutineScope()

    var darkMode by remember { mutableStateOf(true) }
    var selectedTab by remember { mutableStateOf(0) }

    var showAddDialog by remember { mutableStateOf(false) }
    var editingChannel by remember {
        mutableStateOf<M3uChannel?>(null)
    }

    var channels by remember {
        mutableStateOf(M3uStorage.load(context))
    }

    var searchQuery by remember { mutableStateOf("") }
    var channelSearch by remember { mutableStateOf("") }

    var sortMode by remember { mutableStateOf("A-Z") }
    var showSortMenu by remember { mutableStateOf(false) }
    var selectionMode by remember { mutableStateOf(false) }

    var selectedUrls by remember {
        mutableStateOf(setOf<String>())
    }

    var expandedCategory by remember {
        mutableStateOf<String?>(null)
    }

    var streamStatus by remember {
        mutableStateOf>(emptyMap())
    }

    var checkingUrl by remember {
        mutableStateOf<String?>(null)
    }

    var playingChannel by remember {
        mutableStateOf<M3uChannel?>(null)
    }

    DisposableEffect(Unit) {
        onDispose {
            M3uPlayer.release()
        }
    }

    fun saveChannels(updated: List<M3uChannel>) {
        channels = updated
        M3uStorage.save(context, updated)

        selectedUrls = selectedUrls.intersect(
            updated.map { it.url }.toSet()
        )
    }

    val filteredChannels = channels.filter { channel ->
        channel.name.contains(searchQuery, ignoreCase = true) ||
        channel.category.contains(searchQuery, ignoreCase = true) ||
        channel.url.contains(searchQuery, ignoreCase = true)
    }

    val sortedChannels = when (sortMode) {
        "Z-A" -> filteredChannels.sortedByDescending {
            it.name.lowercase()
        }

        "Kategori" -> filteredChannels.sortedWith(
            compareBy<M3uChannel> {
                it.category.lowercase()
            }.thenBy {
                it.name.lowercase()
            }
        )

        else -> filteredChannels.sortedBy {
            it.name.lowercase()
        }
    }

    val categories = channels.groupBy {
        it.category.ifBlank { "Uncategorized" }
    }

    val searchedChannels = channels.filter { channel ->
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
                val content = M3uFileManager.readFromUri(context, uri)
                val imported = M3uParser.parse(content)

                saveChannels(
                    M3uMerger.merge(listOf(channels, imported))
                )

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
                val content = M3uFileManager.readFromUri(context, uri)
                val imported = M3uParser.parse(content)
                val oldCount = channels.size

                val merged = M3uMerger.merge(
                    listOf(channels, imported)
                )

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
                    if (success) "Playlist berjaya dieksport!"
                    else "Gagal eksport playlist",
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

    // SEMAK STREAM
    fun checkStream(url: String) {
        if (checkingUrl != null) return

        scope.launch {
            checkingUrl = url

            try {
                val online = M3uStreamChecker.check(url)

                streamStatus = streamStatus + (
                    url to if (online) "ONLINE" else "OFFLINE"
                )
            } catch (e: Exception) {
                streamStatus = streamStatus + (url to "OFFLINE")
            } finally {
                checkingUrl = null
            }
        }
    }

    // SEMAK SEMUA STREAM
    fun checkAllStreams() {
        if (checkingUrl != null) return

        scope.launch {
            try {
                for (channel in channels) {
                    checkingUrl = channel.url

                    val online = try {
                        M3uStreamChecker.check(channel.url)
                    } catch (e: Exception) {
                        false
                    }

                    streamStatus = streamStatus + (
                        channel.url to if (online) "ONLINE" else "OFFLINE"
                    )
                }

                Toast.makeText(
                    context,
                    "Semakan stream selesai",
                    Toast.LENGTH_LONG
                ).show()

            } finally {
                checkingUrl = null
            }
        }
    }

    MaterialTheme(
        colorScheme = if (darkMode) darkColorScheme()
        else lightColorScheme()
    ) {

        Scaffold(

            topBar = {
                TopAppBar(
                    title = {
                        Text("Nt-User M3U Studio")
                    },
                    actions = {
                        TextButton(
                            onClick = {
                                darkMode = !darkMode
                            }
                        ) {
                            Text(if (darkMode) "Light" else "Dark")
                        }
                    }
                )
            },

            bottomBar = {
                NavigationBar {

                    NavigationBarItem(
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        icon = { Text("▤") },
                        label = { Text("Playlist") }
                    )

                    NavigationBarItem(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        icon = { Text("▶") },
                        label = { Text("Senarai Saluran") }
                    )

                    NavigationBarItem(
                        selected = selectedTab == 2,
                        onClick = { selectedTab = 2 },
                        icon = { Text("▦") },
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

            // =====================================================
            // TAB SENARAI SALURAN
            // PLAYER DAN SENARAI DIASINGKAN SEPENUHNYA
            // =====================================================

            if (selectedTab == 1) {

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding)
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                ) {

                    // PLAYER TETAP DI ATAS
                    if (playingChannel != null) {

                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement =
                                    Arrangement.spacedBy(6.dp)
                            ) {

                                Text(
                                    "SEDANG DIMAINKAN",
                                    style = MaterialTheme.typography.labelLarge
                                )

                                Text(
                                    playingChannel!!.name,
                                    style = MaterialTheme.typography.titleMedium
                                )

                                key(playingChannel!!.url) {

                                    AndroidView(
                                        factory = { playerContext ->
                                            PlayerView(playerContext).apply {
                                                player = M3uPlayer.getPlayer(
                                                    playerContext
                                                )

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
                                            .height(180.dp)
                                    )
                                }

                                Text(
                                    M3uPlayer.playbackStatus.value,
                                    style = MaterialTheme.typography.bodySmall
                                )

                                // RUANG RALAT TERHAD
                                if (M3uPlayer.playbackError.value.isNotBlank()) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(max = 55.dp)
                                            .verticalScroll(
                                                rememberScrollState()
                                            )
                                    ) {
                                        Text(
                                            M3uPlayer.playbackError.value,
                                            color = MaterialTheme.colorScheme.error,
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                    }
                                }

                                // DIAGNOSTIK TERHAD
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(max = 75.dp)
                                        .verticalScroll(
                                            rememberScrollState()
                                        )
                                ) {
                                    Text(
                                        M3uPlayer.playbackDiagnostics.value,
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }

                                // SALIN LAPORAN
                                OutlinedButton(
                                    onClick = {
                                        val report = """
NT-USER M3U STUDIO
LAPORAN DIAGNOSTIK STREAM

Nama saluran:
${playingChannel?.name ?: "Tidak diketahui"}

URL:
${playingChannel?.url ?: "Tidak diketahui"}

Status:
${M3uPlayer.playbackStatus.value}

Ralat:
${M3uPlayer.playbackError.value.ifBlank { "Tiada ralat dilaporkan" }}

Diagnostik:
${M3uPlayer.playbackDiagnostics.value}
                                        """.trimIndent()

                                        clipboardManager.setText(
                                            AnnotatedString(report)
                                        )

                                        Toast.makeText(
                                            context,
                                            "Laporan berjaya disalin!",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("📋 SALIN LAPORAN DIAGNOSTIK")
                                }

                                // KAWALAN PLAYER
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement =
                                        Arrangement.spacedBy(8.dp)
                                ) {

                                    OutlinedButton(
                                        onClick = {
                                            M3uPlayer.pause()
                                        },
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text("Pause")
                                    }

                                    OutlinedButton(
                                        onClick = {
                                            M3uPlayer.stop()
                                            playingChannel = null
                                        },
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text("Stop")
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(8.dp))
                    }

                    // TAJUK DAN CARIAN SENARAI
                    Text(
                        "Senarai Saluran (${searchedChannels.size})",
                        style = MaterialTheme.typography.titleLarge
                    )

                    OutlinedTextField(
                        value = channelSearch,
                        onValueChange = {
                            channelSearch = it
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp, bottom = 8.dp),
                        label = {
                            Text("Search nama, kategori atau URL...")
                        },
                        singleLine = true
                    )

                    // HANYA BAHAGIAN INI BOLEH SCROLL
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        verticalArrangement =
                            Arrangement.spacedBy(8.dp)
                    ) {

                        if (searchedChannels.isEmpty()) {
                            item {
                                Text(
                                    if (channels.isEmpty())
                                        "Belum ada saluran. Import playlist dahulu."
                                    else
                                        "Tiada saluran dijumpai."
                                )
                            }
                        }

                        itemsIndexed(
                            items = searchedChannels,
                            key = { index, channel -> "${index}_${channel.url}_${channel.name}" }
                        ) { _, channel ->

                            Card(
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement =
                                        Arrangement.spacedBy(6.dp)
                                ) {

                                    Text(
                                        channel.name,
                                        style = MaterialTheme.typography.titleMedium
                                    )

                                    Text(
                                        "Kategori: ${channel.category}",
                                        style = MaterialTheme.typography.bodyMedium
                                    )

                                    Text(
                                        channel.url,
                                        style = MaterialTheme.typography.bodySmall
                                    )

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement =
                                            Arrangement.spacedBy(8.dp)
                                    ) {

                                        Button(
                                            onClick = {
                                                playingChannel = channel
                                                M3uPlayer.play(context, channel)
                                            },
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Text("▶ Play")
                                        }

                                        OutlinedButton(
                                            onClick = {
                                                editingChannel = channel
                                            },
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Text("Edit")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

            } else {

                // =================================================
                // TAB LAIN: PLAYLIST, KATEGORI DAN TETAPAN
                // =================================================

                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding)
                        .padding(16.dp),
                    verticalArrangement =
                        Arrangement.spacedBy(12.dp)
                ) {

                    // TAB PLAYLIST
                    if (selectedTab == 0) {

                        item {
                            Text(
                                "Playlist Manager 2.0",
                                style = MaterialTheme.typography.headlineSmall
                            )

                            Text("Jumlah saluran: ${channels.size}")
                        }

                        item {
                            OutlinedTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                modifier = Modifier.fillMaxWidth(),
                                label = { Text("Cari saluran...") },
                                singleLine = true
                            )
                        }

                        item {
                            Box {
                                OutlinedButton(
                                    onClick = { showSortMenu = true },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("Susun: $sortMode")
                                }

                                DropdownMenu(
                                    expanded = showSortMenu,
                                    onDismissRequest = {
                                        showSortMenu = false
                                    }
                                ) {
                                    listOf("A-Z", "Z-A", "Kategori").forEach {
                                        option ->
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

                        item {
                            Button(
                                onClick = { showAddDialog = true },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Tambah Saluran")
                            }
                        }

                        item {
                            OutlinedButton(
                                onClick = {
                                    importLauncher.launch(arrayOf("*/*"))
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Import M3U")
                            }
                        }

                        item {
                            OutlinedButton(
                                onClick = {
                                    mergeLauncher.launch(arrayOf("*/*"))
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Merge Playlist")
                            }
                        }

                        item {
                            OutlinedButton(
                                onClick = {
                                    saveChannels(M3uCategory.organize(channels))
                                    selectedTab = 2

                                    Toast.makeText(
                                        context,
                                        "Kategori dikemas kini",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Auto Category")
                            }
                        }

                        item {
                            OutlinedButton(
                                onClick = {
                                    exportLauncher.launch("Nt-User-Playlist.m3u")
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Export M3U")
                            }
                        }

                        item {
                            OutlinedButton(
                                onClick = { checkAllStreams() },
                                enabled = checkingUrl == null &&
                                    channels.isNotEmpty(),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    if (checkingUrl != null)
                                        "Sedang menyemak..."
                                    else
                                        "Semak Semua Stream"
                                )
                            }
                        }

                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement =
                                    Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        selectionMode = !selectionMode
                                        selectedUrls = emptySet()
                                    },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(
                                        if (selectionMode)
                                            "Batal Pilihan"
                                        else
                                            "Pilih Banyak"
                                    )
                                }

                                if (selectionMode) {
                                    OutlinedButton(
                                        onClick = {
                                            selectedUrls =
                                                if (selectedUrls.size == sortedChannels.size)
                                                    emptySet()
                                                else
                                                    sortedChannels.map { it.url }.toSet()
                                        },
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text("Pilih Semua")
                                    }
                                }
                            }
                        }

                        if (selectionMode) {
                            item {
                                Text(
                                    "${selectedUrls.size} saluran dipilih",
                                    style = MaterialTheme.typography.titleMedium
                                )

                                Button(
                                    onClick = {
                                        if (selectedUrls.isNotEmpty()) {
                                            val remaining = channels.filter {
                                                it.url !in selectedUrls
                                            }

                                            saveChannels(remaining)

                                            streamStatus = streamStatus.filterKeys {
                                                it !in selectedUrls
                                            }

                                            selectedUrls = emptySet()
                                            selectionMode = false

                                            Toast.makeText(
                                                context,
                                                "Saluran berjaya dipadam",
                                                Toast.LENGTH_SHORT
                                            ).show()
                                        }
                                    },
                                    enabled = selectedUrls.isNotEmpty(),
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.error
                                    )
                                ) {
                                    Text("Padam ${selectedUrls.size} Saluran")
                                }
                            }
                        }

                        item {
                            Text(
                                "Senarai Saluran (${sortedChannels.size})",
                                style = MaterialTheme.typography.titleLarge
                            )
                        }

                        if (sortedChannels.isEmpty()) {
                            item {
                                Text(
                                    if (channels.isEmpty())
                                        "Belum ada saluran. Import playlist dahulu."
                                    else
                                        "Tiada saluran ditemui."
                                )
                            }
                        }

                        itemsIndexed(
                            items = sortedChannels,
                            key = { index, channel -> "${index}_${channel.url}_${channel.name}" }
                        ) { _, channel ->

                            Card(
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp)
                                ) {

                                    if (selectionMode) {
                                        Row(
                                            horizontalArrangement =
                                                Arrangement.SpaceBetween
                                        ) {
                                            Text(
                                                "Pilih saluran",
                                                modifier = Modifier.weight(1f)
                                            )

                                            Checkbox(
                                                checked = channel.url in selectedUrls,
                                                onCheckedChange = { checked ->
                                                    selectedUrls =
                                                        if (checked)
                                                            selectedUrls + channel.url
                                                        else
                                                            selectedUrls - channel.url
                                                }
                                            )
                                        }
                                    }

                                    Text(
                                        channel.name,
                                        style = MaterialTheme.typography.titleMedium
                                    )

                                    Text("Kategori: ${channel.category}")

                                    Text(
                                        channel.url,
                                        style = MaterialTheme.typography.bodySmall
                                    )

                                    val status = streamStatus[channel.url]

                                    if (status != null) {
                                        Text("Status: $status")
                                    }

                                    Row(
                                        horizontalArrangement =
                                            Arrangement.spacedBy(4.dp)
                                    ) {

                                        TextButton(
                                            onClick = {
                                                editingChannel = channel
                                            }
                                        ) {
                                            Text("Edit")
                                        }

                                        TextButton(
                                            onClick = {
                                                checkStream(channel.url)
                                            },
                                            enabled = checkingUrl == null
                                        ) {
                                            Text(
                                                if (checkingUrl == channel.url)
                                                    "Menyemak..."
                                                else
                                                    "Semak"
                                            )
                                        }

                                        TextButton(
                                            onClick = {
                                                saveChannels(
                                                    channels.filter {
                                                        it.url != channel.url
                                                    }
                                                )

                                                streamStatus =
                                                    streamStatus - channel.url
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

                    // TAB KATEGORI
                    if (selectedTab == 2) {

                        item {
                            Text(
                                "Kategori Saluran",
                                style = MaterialTheme.typography.headlineSmall
                            )

                            Text("Jumlah kategori: ${categories.size}")
                        }

                        item {
                            OutlinedButton(
                                onClick = {
                                    saveChannels(M3uCategory.organize(channels))
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Kemas Kini Kategori")
                            }
                        }

                        if (categories.isEmpty()) {
                            item {
                                Text("Belum ada kategori.")
                            }
                        }

                        itemsIndexed(
                            items = categories.keys.sorted(),
                            key = { index, category -> "${index}_$category" }
                        ) { _, category ->

                            Card(
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp)
                                ) {

                                    TextButton(
                                        onClick = {
                                            expandedCategory =
                                                if (expandedCategory == category)
                                                    null
                                                else
                                                    category
                                        },
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            "$category (${categories[category]?.size ?: 0})"
                                        )
                                    }

                                    if (expandedCategory == category) {

                                        categories[category].orEmpty().forEach {
                                            channel ->

                                            HorizontalDivider()

                                            Column(
                                                modifier = Modifier.padding(8.dp)
                                            ) {
                                                Text(
                                                    channel.name,
                                                    style = MaterialTheme.typography.titleMedium
                                                )

                                                Text(
                                                    channel.url,
                                                    style = MaterialTheme.typography.bodySmall
                                                )

                                                TextButton(
                                                    onClick = {
                                                        editingChannel = channel
                                                    }
                                                ) {
                                                    Text("Edit Saluran")
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // TAB TETAPAN
                    if (selectedTab == 3) {

                        item {
                            Text(
                                "Tetapan Aplikasi",
                                style = MaterialTheme.typography.headlineSmall
                            )
                        }

                        item {
                            Card {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(16.dp),
                                    horizontalArrangement =
                                        Arrangement.SpaceBetween
                                ) {
                                    Column {
                                        Text(
                                            "Dark / Light Mode",
                                            style = MaterialTheme.typography.titleMedium
                                        )

                                        Text(
                                            if (darkMode)
                                                "Mod gelap aktif"
                                            else
                                                "Mod cerah aktif"
                                        )
                                    }

                                    Switch(
                                        checked = darkMode,
                                        onCheckedChange = {
                                            darkMode = it
                                        }
                                    )
                                }
                            }
                        }

                        item {
                            Card {
                                Column(
                                    modifier = Modifier.padding(16.dp)
                                ) {
                                    Text(
                                        "Maklumat Aplikasi",
                                        style = MaterialTheme.typography.titleMedium
                                    )

                                    Text("Nama: Nt-User M3U Studio")
                                    Text("Versi: 1.0.0")
                                    Text("Jumlah saluran: ${channels.size}")
                                }
                            }
                        }

                        item {
                            Text(
                                "Ciri tambahan seperti Cloud Backup dan EPG akan dibangunkan dalam kemas kini seterusnya.",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }
            }
        }

        // DIALOG TAMBAH SALURAN
        if (showAddDialog) {

            var name by remember { mutableStateOf("") }
            var url by remember { mutableStateOf("") }
            var category by remember { mutableStateOf("") }
            var drmLicenseType by remember { mutableStateOf("") }
            var drmLicenseKey by remember { mutableStateOf("") }

            AlertDialog(
                onDismissRequest = {
                    showAddDialog = false
                },

                title = {
                    Text("Tambah Saluran")
                },

                text = {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 450.dp)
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
                            "Tetapan DRM (Pilihan)",
                            style = MaterialTheme.typography.titleMedium
                        )

                        OutlinedTextField(
                            value = drmLicenseType,
                            onValueChange = { drmLicenseType = it },
                            label = { Text("Jenis Lesen DRM (cth: org.w3.clearkey)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )

                        OutlinedTextField(
                            value = drmLicenseKey,
                            onValueChange = { drmLicenseKey = it },
                            label = { Text("Kunci / URL Lesen DRM (kid:key atau URL)") },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                },

                confirmButton = {
                    TextButton(
                        onClick = {
                            if (
                                name.isNotBlank() &&
                                (
                                    url.trim().startsWith("http://") ||
                                    url.trim().startsWith("https://")
                                )
                            ) {
                                val newChannel = M3uChannel(
                                    name = name.trim(),
                                    url = url.trim(),
                                    category = category.trim().ifBlank {
                                        M3uCategory.detect(name)
                                    },
                                    drmLicenseType = drmLicenseType.trim(),
                                    drmLicenseKey = drmLicenseKey.trim()
                                )

                                saveChannels(
                                    M3uMerger.merge(
                                        listOf(channels, listOf(newChannel))
                                    )
                                )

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

        // DIALOG EDIT SALURAN
        editingChannel?.let { original ->

            key(original.url) {

                var name by remember {
                    mutableStateOf(original.name)
                }

                var url by remember {
                    mutableStateOf(original.url)
                }

                var category by remember {
                    mutableStateOf(original.category)
                }

                var userAgent by remember {
                    mutableStateOf(original.userAgent)
                }

                var referer by remember {
                    mutableStateOf(original.referer)
                }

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
                                .heightIn(max = 450.dp)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement =
                                Arrangement.spacedBy(8.dp)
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
                                style = MaterialTheme.typography.bodySmall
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
                                onValueChange = {
                                    customHeadersText = it
                                },
                                label = {
                                    Text("Custom HTTP Headers")
                                },
                                placeholder = {
                                    Text(
                                        "Authorization: Bearer TOKEN\nCookie: nilai"
                                    )
                                },
                                minLines = 3,
                                modifier = Modifier.fillMaxWidth()
                            )

                            HorizontalDivider()

                            Text(
                                "Tetapan DRM",
                                style = MaterialTheme.typography.titleMedium
                            )

                            OutlinedTextField(
                                value = drmLicenseType,
                                onValueChange = { drmLicenseType = it },
                                label = { Text("Jenis Lesen DRM (cth: org.w3.clearkey)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )

                            OutlinedTextField(
                                value = drmLicenseKey,
                                onValueChange = { drmLicenseKey = it },
                                label = { Text("Kunci / URL Lesen DRM (kid:key atau URL)") },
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

                                    val parsedHeaders = customHeadersText
                                        .lines()
                                        .mapNotNull { line ->
                                            val separator = line.indexOf(":")

                                            if (separator <= 0) {
                                                null
                                            } else {
                                                val headerName = line
                                                    .substring(0, separator)
                                                    .trim()

                                                val headerValue = line
                                                    .substring(separator + 1)
                                                    .trim()

                                                if (headerName.isBlank()) {
                                                    null
                                                } else {
                                                    headerName to headerValue
                                                }
                                            }
                                        }
                                        .toMap()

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
                                        drmLicenseKey = drmLicenseKey.trim()
                                    )

                                    val updated = channels.map {
                                        if (it.url == original.url)
                                            updatedChannel
                                        else
                                            it
                                    }

                                    val duplicateExists = updated
                                        .groupBy { it.url }
                                        .any { it.value.size > 1 }

                                    if (duplicateExists) {
                                        Toast.makeText(
                                            context,
                                            "URL tersebut sudah digunakan saluran lain",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    } else {
                                        saveChannels(updated)

                                        streamStatus =
                                            streamStatus - original.url

                                        if (playingChannel?.url == original.url) {
                                            playingChannel = updatedChannel

                                            if (
                                                original.url != updatedChannel.url ||
                                                original.userAgent != updatedChannel.userAgent ||
                                                original.referer != updatedChannel.referer ||
                                                original.customHeaders != updatedChannel.customHeaders ||
                                                original.drmLicenseType != updatedChannel.drmLicenseType ||
                                                original.drmLicenseKey != updatedChannel.drmLicenseKey
                                            ) {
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
                                    }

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
