
package com.ntuser.m3ustudio

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

data class PlaylistChannel(
    val name: String,
    val url: String,
    val category: String
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            M3UStudioApp()
        }
    }
}

@Composable
fun M3UStudioApp() {
    var darkMode by remember { mutableStateOf(true) }
    var search by remember { mutableStateOf("") }
    var showDialog by remember { mutableStateOf(false) }

    var channels by remember {
        mutableStateOf(
            listOf<PlaylistChannel>()
        )
    }

    MaterialTheme(
        colorScheme = if (darkMode)
            darkColorScheme()
        else lightColorScheme()
    ) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text("Nt-User M3U Studio")
                            Text(
                                "Playlist Manager",
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    },
                    actions = {
                        TextButton(
                            onClick = { darkMode = !darkMode }
                        ) {
                            Text(if (darkMode) "☀️" else "🌙")
                        }
                    }
                )
            },
            floatingActionButton = {
                FloatingActionButton(
                    onClick = { showDialog = true }
                ) {
                    Text("+")
                }
            }
        ) { padding ->

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(16.dp)
            ) {

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp)
                    ) {
                        Text(
                            "Selamat Datang!",
                            style = MaterialTheme.typography.headlineSmall
                        )
                        Text("Pengurusan playlist M3U anda.")
                        Spacer(Modifier.height(12.dp))
                        Text(
                            "${channels.size} Saluran",
                            style = MaterialTheme.typography.titleLarge
                        )
                    }
                }

                Spacer(Modifier.height(16.dp))

                Text(
                    "MENU UTAMA",
                    style = MaterialTheme.typography.titleMedium
                )

                Spacer(Modifier.height(10.dp))

                val menu = listOf(
                    "📂 Import Playlist",
                    "🔗 Merge Playlist",
                    "⚙️ Auto Category",
                    "📡 Stream Checker",
                    "📺 EPG Manager",
                    "▶️ Video Player",
                    "💾 Backup & Restore",
                    "📤 Export M3U"
                )

                menu.chunked(2).forEach { pair ->
                    Row(
                        horizontalArrangement =
                            Arrangement.spacedBy(8.dp)
                    ) {
                        pair.forEach { item ->
                            OutlinedCard(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(bottom = 8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(75.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(item)
                                }
                            }
                        }
                        if (pair.size == 1) {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))

                Text(
                    "SENARAI SALURAN",
                    style = MaterialTheme.typography.titleMedium
                )

                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    label = { Text("Cari saluran...") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )

                LazyColumn {
                    items(
                        channels.filter {
                            it.name.contains(search, true)
                        }
                    ) { channel ->
                        ListItem(
                            headlineContent = {
                                Text(channel.name)
                            },
                            supportingContent = {
                                Text(channel.category)
                            }
                        )
                        HorizontalDivider()
                    }
                }
            }
        }

        if (showDialog) {
            var name by remember { mutableStateOf("") }
            var url by remember { mutableStateOf("") }
            var category by remember {
                mutableStateOf("Uncategorized")
            }

            AlertDialog(
                onDismissRequest = { showDialog = false },
                title = { Text("Tambah Saluran") },
                text = {
                    Column {
                        OutlinedTextField(
                            name,
                            { name = it },
                            label = { Text("Nama saluran") }
                        )
                        OutlinedTextField(
                            url,
                            { url = it },
                            label = { Text("URL Stream") }
                        )
                        OutlinedTextField(
                            category,
                            { category = it },
                            label = { Text("Kategori") }
                        )
                    }
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            if (
                                name.isNotBlank() &&
                                (
                                    url.startsWith("https://") ||
                                    url.startsWith("http://")
                                )
                            ) {
                                channels = channels + PlaylistChannel(
                                    name,
                                    url,
                                    category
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
                        onClick = { showDialog = false }
                    ) {
                        Text("Batal")
                    }
                }
            )
        }
    }
}
