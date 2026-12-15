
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

    var darkMode by remember { mutableStateOf(true) }
    var showDialog by remember { mutableStateOf(false) }

    var channels by remember {
        mutableStateOf(M3uStorage.load(context))
    }

    // IMPORT M3U
    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->

        if (uri != null) {
            try {
                val content = M3uFileManager.readFromUri(
                    context, uri
                )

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

    // IMPORT PLAYLIST KEDUA UNTUK MERGE
    val mergeLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->

        if (uri != null) {
            try {
                val content = M3uFileManager.readFromUri(
                    context, uri
                )

                val imported = M3uParser.parse(content)

                val oldCount = channels.size

                channels = M3uMerger.merge(
                    listOf(channels, imported)
                )

                val added = channels.size - oldCount

                M3uStorage.save(context, channels)

                Toast.makeText(
                    context,
                    "$added saluran baharu berjaya digabungkan",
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
        contract = ActivityResultContracts.CreateDocument(
            "audio/x-mpegurl"
        )
    ) { uri ->

        if (uri != null) {
            try {
                val content = M3uParser.generate(channels)

                val success = M3uFileManager.writeToUri(
                    context, uri, content
                )

                Toast.makeText(
                    context,
                    if (success) {
                        "Playlist berjaya dieksport!"
                    } else {
                        "Gagal mengeksport playlist"
                    },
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

    MaterialTheme(
        colorScheme = if (darkMode) {
            darkColorScheme()
        } else {
            lightColorScheme()
        }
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
                            Text(
                                if (darkMode) "Light" else "Dark"
                            )
                        }
                    }
                )
            }
        ) { padding ->

            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {

                item {
                    Text(
                        "M3U Playlist Manager",
                        style = MaterialTheme.typography.headlineSmall
                    )

                    Text("Jumlah saluran: ${channels.size}")
                }

                item {
                    Button(
                        onClick = {
                            showDialog = true
                        },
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

                val menu = listOf(
                    "Import M3U",
                    "Merge Playlist",
                    "Auto Category",
                    "Stream Checker",
                    "EPG Manager",
                    "Video Player",
                    "Backup & Restore",
                    "Export M3U"
                )

                items(menu) { name ->

                    OutlinedButton(
                        onClick = {

                            when (name) {

                                "Import M3U" -> {
                                    importLauncher.launch(
                                        arrayOf("*/*")
                                    )
                                }

                                "Merge Playlist" -> {
                                    mergeLauncher.launch(
                                        arrayOf("*/*")
                                    )
                                }

                                "Auto Category" -> {

                                    channels = M3uCategory.organize(
                                        channels
                                    )

                                    M3uStorage.save(
                                        context, channels
                                    )

                                    Toast.makeText(
                                        context,
                                        "Kategori berjaya dikemas kini!",
                                        Toast.LENGTH_LONG
                                    ).show()
                                }

                                "Export M3U" -> {
                                    exportLauncher.launch(
                                        "Nt-User-Playlist.m3u"
                                    )
                                }

                                else -> {
                                    Toast.makeText(
                                        context,
                                        "$name belum diaktifkan",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(name)
                    }
                }

                item {
                    Text(
                        "Senarai Saluran",
                        style = MaterialTheme.typography.titleLarge
                    )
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

                            TextButton(
                                onClick = {

                                    channels = channels.filter {
                                        it.url != channel.url
                                    }

                                    M3uStorage.save(
                                        context, channels
                                    )
                                }
                            ) {
                                Text("Padam")
                            }
                        }
                    }
                }
            }
        }

        if (showDialog) {

            var name by remember {
                mutableStateOf("")
            }

            var url by remember {
                mutableStateOf("")
            }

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
                            onValueChange = {
                                name = it
                            },
                            label = {
                                Text("Nama Saluran")
                            }
                        )

                        OutlinedTextField(
                            value = url,
                            onValueChange = {
                                url = it
                            },
                            label = {
                                Text("URL Stream")
                            }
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

                                channels = channels + newChannel

                                M3uStorage.save(
                                    context, channels
                                )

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
