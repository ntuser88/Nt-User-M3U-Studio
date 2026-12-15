
package com.ntuser.m3ustudio

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            M3UStudioApp()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun M3UStudioApp() {

    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var darkMode by remember { mutableStateOf(true) }
    var showDialog by remember { mutableStateOf(false) }
    var selectedTab by remember { mutableIntStateOf(0) }
    var expandedCategory by remember {
        mutableStateOf<String?>(null)
    }

    var channels by remember {
        mutableStateOf(M3uStorage.load(context))
    }

    var streamStatus by remember {
        mutableStateOf<Map<String, String>>(emptyMap())
    }

    var checkingUrl by remember {
        mutableStateOf<String?>(null)
    }

    val categories = channels.groupBy {
        it.category.ifBlank { "Uncategorized" }
    }

    // IMPORT M3U
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            try {
                val content = M3uFileManager.readFromUri(context, uri)
                val imported = M3uParser.parse(content)

                channels = M3uMerger.merge(
                    listOf(channels, imported)
                )

                M3uStorage.save(context, channels)

                Toast.makeText(
                    context,
                    "${imported.size} saluran berjaya diimport",
                    Toast.LENGTH_LONG
                ).show()

            } catch (e: Exception) {
                Toast.makeText(
                    context,
                    "Gagal membaca fail M3U",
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

                channels = M3uMerger.merge(
                    listOf(channels, imported)
                )

                M3uStorage.save(context, channels)

                Toast.makeText(
                    context,
                    "${channels.size - oldCount} saluran baharu digabungkan",
                    Toast.LENGTH_LONG
                ).show()

            } catch (e: Exception) {
                Toast.makeText(
                    context,
                    "Gagal menggabungkan playlist",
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
                    if (success)
                        "Playlist berjaya dieksport!"
                    else
                        "Gagal eksport playlist",
                    Toast.LENGTH_LONG
                ).show()

            } catch (e: Exception) {
                Toast.makeText(
                    context,
                    "Ralat semasa eksport",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    // SEMAK SATU STREAM
    fun checkStream(url: String) {
        if (checkingUrl != null) return

        scope.launch {
            checkingUrl = url

            val online = M3uStreamChecker.check(url)

            streamStatus = streamStatus + (
                url to if (online) "ONLINE" else "OFFLINE"
            )

            checkingUrl = null
        }
    }

    // SEMAK SEMUA STREAM SECARA BERURUTAN
    fun checkAllStreams() {
        if (checkingUrl != null) return

        scope.launch {
            for (channel in channels) {
                checkingUrl = channel.url

                val online = M3uStreamChecker.check(
                    channel.url
                )

                streamStatus = streamStatus + (
                    channel.url to if (online) "ONLINE" else "OFFLINE"
                )
            }

            checkingUrl = null

            Toast.makeText(
                context,
                "Semakan semua stream selesai",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    MaterialTheme(
        colorScheme = if (darkMode)
            darkColorScheme()
        else
            lightColorScheme()
    ) {

        Scaffold(

            topBar = {
                TopAppBar(
                    title = {
                        Text("Nt-User M3U Studio")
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
                        icon = { Text("▦") },
                        label = { Text("Kategori") }
                    )

                    NavigationBarItem(
                        selected = selectedTab == 2,
                        onClick = { selectedTab = 2 },
                        icon = { Text("⚙") },
                        label = { Text("Tetapan") }
                    )
                }
            }

        ) { padding ->

            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(16.dp),

                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {

                // TAB 1: PLAYLIST
                if (selectedTab == 0) {

                    item {
                        Text(
                            "Pengurusan Playlist",
                            style = MaterialTheme.typography.headlineSmall
                        )

                        Text("Jumlah saluran: ${channels.size}")
                    }

                    item {
                        Button(
                            onClick = { showDialog = true },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Tambah Saluran")
                        }
                    }

                    item {
                        Text(
                            "Menu Pengurusan",
                            style = MaterialTheme.typography.titleLarge
                        )
                    }

                    item {
                        Button(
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
                                channels = M3uCategory.organize(channels)
                                M3uStorage.save(context, channels)

                                Toast.makeText(
                                    context,
                                    "Kategori dikemas kini",
                                    Toast.LENGTH_SHORT
                                ).show()

                                selectedTab = 1
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Auto Category")
                        }
                    }

                    item {
                        OutlinedButton(
                            onClick = { checkAllStreams() },
                            enabled = checkingUrl == null && channels.isNotEmpty(),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                if (checkingUrl != null)
                                    "Sedang menyemak..."
                                else
                                    "Stream Checker"
                            )
                        }
                    }

                    item {
                        OutlinedButton(
                            onClick = {
                                exportLauncher.launch(
                                    "Nt-User-Playlist.m3u"
                                )
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Export M3U")
                        }
                    }

                    item {
                        OutlinedButton(
                            onClick = {
                                Toast.makeText(
                                    context,
                                    "EPG Manager belum diaktifkan",
                                    Toast.LENGTH_SHORT
                                ).show()
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("EPG Manager")
                        }
                    }

                    item {
                        OutlinedButton(
                            onClick = {
                                Toast.makeText(
                                    context,
                                    "Video Player belum diaktifkan",
                                    Toast.LENGTH_SHORT
                                ).show()
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Video Player")
                        }
                    }

                    item {
                        OutlinedButton(
                            onClick = {
                                Toast.makeText(
                                    context,
                                    "Backup & Restore belum diaktifkan",
                                    Toast.LENGTH_SHORT
                                ).show()
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Backup & Restore")
                        }
                    }

                    item {
                        Text(
                            "Senarai Saluran",
                            style = MaterialTheme.typography.titleLarge
                        )
                    }

                    if (channels.isEmpty()) {
                        item {
                            Text("Belum ada saluran. Import fail M3U dahulu.")
                        }
                    }

                    items(channels) { channel ->

                        Card(
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp)
                            ) {

                                Text(
                                    channel.name,
                                    style = MaterialTheme.typography.titleMedium
                                )

                                Text(channel.category)

                                Text(
                                    channel.url,
                                    style = MaterialTheme.typography.bodySmall
                                )

                                val status = streamStatus[channel.url]

                                if (status != null) {
                                    Text("Status: $status")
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
                                            "Semak Stream"
                                    )
                                }

                                TextButton(
                                    onClick = {
                                        channels = channels.filter {
                                            it.url != channel.url
                                        }

                                        M3uStorage.save(context, channels)

                                        streamStatus =
                                            streamStatus - channel.url
                                    }
                                ) {
                                    Text("Padam")
                                }
                            }
                        }
                    }
                }

                // TAB 2: KATEGORI
                if (selectedTab == 1) {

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
                                channels = M3uCategory.organize(channels)
                                M3uStorage.save(context, channels)
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Kemas Kini Kategori")
                        }
                    }

                    if (categories.isEmpty()) {
                        item {
                            Text("Belum ada kategori. Import playlist dahulu.")
                        }
                    }

                    items(categories.keys.sorted()) { category ->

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
                                        "$category  (${categories[category]?.size ?: 0})"
                                    )
                                }

                                if (expandedCategory == category) {

                                    categories[category].orEmpty().forEach { channel ->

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
                                                    checkStream(channel.url)
                                                },
                                                enabled = checkingUrl == null
                                            ) {
                                                Text(
                                                    if (checkingUrl == channel.url)
                                                        "Menyemak..."
                                                    else
                                                        "Semak Stream"
                                                )
                                            }

                                            val status =
                                                streamStatus[channel.url]

                                            if (status != null) {
                                                Text("Status: $status")
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // TAB 3: TETAPAN
                if (selectedTab == 2) {

                    item {
                        Text(
                            "Tetapan Aplikasi",
                            style = MaterialTheme.typography.headlineSmall
                        )
                    }

                    item {
                        Card(
                            modifier = Modifier.fillMaxWidth()
                        ) {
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
                        Card(
                            modifier = Modifier.fillMaxWidth()
                        ) {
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
                            "Tetapan pemain, cloud backup dan konfigurasi tambahan akan dibangunkan dalam kemas kini seterusnya.",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
        }

        // DIALOG TAMBAH SALURAN
        if (showDialog) {

            var name by remember { mutableStateOf("") }
            var url by remember { mutableStateOf("") }

            AlertDialog(

                onDismissRequest = {
                    showDialog = false
                },

                title = {
                    Text("Tambah Saluran")
                },

                text = {
                    Column {

                        OutlinedTextField(
                            value = name,
                            onValueChange = { name = it },
                            label = { Text("Nama Saluran") }
                        )

                        OutlinedTextField(
                            value = url,
                            onValueChange = { url = it },
                            label = { Text("URL Stream") }
                        )
                    }
                },

                confirmButton = {
                    TextButton(
                        onClick = {

                            if (
                                name.isNotBlank() &&
                                (
                                    url.startsWith("http://") ||
                                    url.startsWith("https://")
                                )
                            ) {

                                val newChannel = M3uChannel(
                                    name = name.trim(),
                                    url = url.trim(),
                                    category = M3uCategory.detect(name)
                                )

                                channels = M3uMerger.merge(
                                    listOf(
                                        channels,
                                        listOf(newChannel)
                                    )
                                )

                                M3uStorage.save(context, channels)

                                showDialog = false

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
                            showDialog = false
                        }
                    ) {
                        Text("Batal")
                    }
                }
            )
        }
    }
}
