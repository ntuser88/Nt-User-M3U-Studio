
package com.ntuser.m3ustudio

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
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
                            // Fungsi akan disambungkan
                            // secara berperingkat.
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
                                    M3uStorage.save(context, channels)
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
                                (url.startsWith("http://") ||
                                 url.startsWith("https://"))
                            ) {
                                val newChannel = M3uChannel(
                                    name = name.trim(),
                                    url = url.trim(),
                                    category = M3uCategory.detect(name)
                                )

                                channels = channels + newChannel

                                M3uStorage.save(
                                    context,
                                    channels
                                )

                                showDialog = false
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
