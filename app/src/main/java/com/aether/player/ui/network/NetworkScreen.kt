package com.aether.player.ui.network

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Lan
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.VideoFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aether.player.AetherApplication
import com.aether.player.core.model.NetworkEntry
import com.aether.player.core.model.NetworkProtocol
import com.aether.player.core.model.NetworkServer
import com.aether.player.core.util.Formatters
import com.aether.player.data.network.NetworkMediaClient
import com.aether.player.ui.theme.OledBlack
import com.aether.player.ui.theme.OledBorder
import com.aether.player.ui.theme.OledSurfaceContainer
import com.aether.player.ui.theme.OledSurfaceHigh
import kotlinx.coroutines.launch
import java.util.UUID

@Composable
fun NetworkScreen(
    onPlayStream: (uri: String, title: String?) -> Unit,
    onBack: () -> Unit = {},
) {
    val app = LocalContext.current.applicationContext as AetherApplication
    val prefs = app.userPreferences
    val settings by prefs.settings.collectAsStateWithLifecycle(initialValue = com.aether.player.core.model.AppSettings())
    val scope = rememberCoroutineScope()

    var directUrl by remember { mutableStateOf("") }
    var showAddDialog by remember { mutableStateOf(false) }

    // Browser navigation state
    var browsingServer by remember { mutableStateOf<NetworkServer?>(null) }
    var browseStack by remember { mutableStateOf<List<String>>(emptyList()) }
    var entries by remember { mutableStateOf<List<NetworkEntry>>(emptyList()) }
    var isLoading by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    fun loadDirectory(server: NetworkServer, targetUri: String, push: Boolean) {
        isLoading = true
        errorMsg = null
        scope.launch {
            runCatching {
                NetworkMediaClient.listDirectory(server, targetUri)
            }.onSuccess { list ->
                browsingServer = server
                browseStack = if (push) browseStack + targetUri else browseStack
                entries = list
            }.onFailure { err ->
                errorMsg = err.message ?: "Failed to connect to ${server.host}"
            }
            isLoading = false
        }
    }

    BackHandler(enabled = browsingServer != null) {
        if (browseStack.size > 1) {
            val parent = browseStack[browseStack.lastIndex - 1]
            browseStack = browseStack.dropLast(1)
            browsingServer?.let { loadDirectory(it, parent, push = false) }
        } else {
            browsingServer = null
            browseStack = emptyList()
            entries = emptyList()
            errorMsg = null
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 16.dp),
    ) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = {
                    if (browsingServer != null) {
                        if (browseStack.size > 1) {
                            val parent = browseStack[browseStack.lastIndex - 1]
                            browseStack = browseStack.dropLast(1)
                            browsingServer?.let { loadDirectory(it, parent, push = false) }
                        } else {
                            browsingServer = null
                            browseStack = emptyList()
                            entries = emptyList()
                            errorMsg = null
                        }
                    } else {
                        onBack()
                    }
                },
            ) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = MaterialTheme.colorScheme.onBackground)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = browsingServer?.name ?: "Network Streams",
                    style = MaterialTheme.typography.headlineSmall,
                )
                Text(
                    text = browsingServer?.let { "${it.protocol.label} • ${it.host}" }
                        ?: "RAM Cache: ${settings.networkCacheMb} MB • SMB / WebDAV / FTP / HTTP",
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (browsingServer == null) {
                IconButton(onClick = { showAddDialog = true }) {
                    Icon(Icons.Rounded.Add, "Add Server", tint = MaterialTheme.colorScheme.primary)
                }
            }
        }

        if (browsingServer == null) {
            // Direct URL Quick Play
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(OledSurfaceContainer)
                    .border(0.5.dp, OledBorder, RoundedCornerShape(16.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("Play Direct URL", style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(
                    value = directUrl,
                    onValueChange = { directUrl = it },
                    placeholder = { Text("https://, http://, rtsp://, ftp://, smb://") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(
                    onClick = {
                        val trimmed = directUrl.trim()
                        if (trimmed.isNotEmpty()) {
                            onPlayStream(trimmed, trimmed.substringAfterLast('/').substringBefore('?'))
                        }
                    },
                    enabled = directUrl.isNotBlank(),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Rounded.PlayArrow, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Stream Now", fontWeight = FontWeight.SemiBold)
                }
            }

            Spacer(Modifier.height(16.dp))
            Text("Saved Servers", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))

            errorMsg?.let { err ->
                Text(err, color = Color(0xFFFF8A80), style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(8.dp))
            }

            if (isLoading) {
                Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                }
            }

            if (settings.networkServers.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 36.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        "Tap + to add an SMB/LAN share, WebDAV, FTP, or HTTP server.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            } else {
                val serverListState = rememberLazyListState()
                LazyColumn(
                    state = serverListState,
                    reverseLayout = false,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 10.dp),
                ) {
                    items(settings.networkServers, key = { it.id }, contentType = { "network_server" }) { server ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(OledSurfaceContainer)
                                .border(0.5.dp, OledBorder, RoundedCornerShape(14.dp))
                                .clickable {
                                    val rootUri = NetworkMediaClient.buildRootUri(server)
                                    if (server.protocol == NetworkProtocol.HTTP || server.protocol == NetworkProtocol.FTP) {
                                        NetworkMediaClient.cacheCredentials(server)
                                        onPlayStream(rootUri, server.name)
                                    } else {
                                        browseStack = emptyList()
                                        loadDirectory(server, rootUri, push = true)
                                    }
                                }
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(OledSurfaceHigh),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(Icons.Rounded.Lan, null, tint = MaterialTheme.colorScheme.primary)
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(server.name, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                                Text(
                                    "${server.protocol.label} · ${server.host}:${server.port}/${server.shareOrPath.trimStart('/')}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            IconButton(onClick = { scope.launch { prefs.deleteNetworkServer(server.id) } }) {
                                Icon(Icons.Rounded.Delete, "Delete", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        } else {
            // Remote Directory Browser
            if (isLoading) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                }
            } else if (errorMsg != null) {
                Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                    Text(errorMsg.orEmpty(), color = Color(0xFFFF8A80))
                }
            } else if (entries.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("No video files in this folder.", style = MaterialTheme.typography.bodyMedium)
                }
            } else {
                val dirKey = "${browsingServer?.id}:${browseStack.lastOrNull().orEmpty()}"
                val browserListState = key(dirKey) { rememberLazyListState() }
                LaunchedEffect(dirKey) { browserListState.scrollToItem(0) }
                LazyColumn(
                    state = browserListState,
                    reverseLayout = false,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 10.dp),
                ) {
                    items(entries, key = { it.uri }, contentType = { "network_entry" }) { entry ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(OledSurfaceContainer)
                                .border(0.5.dp, OledBorder, RoundedCornerShape(12.dp))
                                .clickable {
                                    if (entry.isDirectory) {
                                        browsingServer?.let { loadDirectory(it, entry.uri, push = true) }
                                    } else {
                                        onPlayStream(entry.uri, entry.name.substringBeforeLast('.'))
                                    }
                                }
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = if (entry.isDirectory) Icons.Rounded.Folder else Icons.Rounded.VideoFile,
                                contentDescription = null,
                                tint = if (entry.isDirectory) MaterialTheme.colorScheme.primary else Color.White,
                                modifier = Modifier.size(24.dp),
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(entry.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (!entry.isDirectory && entry.sizeBytes > 0L) {
                                    val sizeLabel = remember(entry.sizeBytes) { Formatters.formatFileSize(entry.sizeBytes) }
                                    Text(sizeLabel, style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        AddNetworkServerDialog(
            onDismiss = { showAddDialog = false },
            onSave = { server ->
                scope.launch { prefs.upsertNetworkServer(server) }
                showAddDialog = false
            },
        )
    }
}

@Composable
private fun AddNetworkServerDialog(
    onDismiss: () -> Unit,
    onSave: (NetworkServer) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var protocol by remember { mutableStateOf(NetworkProtocol.SMB) }
    var host by remember { mutableStateOf("") }
    var portText by remember { mutableStateOf(protocol.defaultPort.toString()) }
    var share by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = OledSurfaceContainer,
        title = { Text("Add Network Server") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(NetworkProtocol.entries) { p ->
                        FilterChip(
                            selected = protocol == p,
                            onClick = { protocol = p; portText = p.defaultPort.toString() },
                            label = { Text(p.label) },
                        )
                    }
                }
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Display Name") }, singleLine = true)
                OutlinedTextField(value = host, onValueChange = { host = it }, label = { Text("Host / IP (e.g. 192.168.1.10)") }, singleLine = true)
                OutlinedTextField(value = portText, onValueChange = { portText = it }, label = { Text("Port") }, singleLine = true)
                OutlinedTextField(value = share, onValueChange = { share = it }, label = { Text(if (protocol == NetworkProtocol.SMB) "Share / Path (e.g. Media/Movies)" else "Path") }, singleLine = true)
                OutlinedTextField(value = username, onValueChange = { username = it }, label = { Text("Username (optional)") }, singleLine = true)
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Password (optional)") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                )
            }
        },
        confirmButton = {
            Button(
                enabled = host.isNotBlank(),
                onClick = {
                    onSave(
                        NetworkServer(
                            id = UUID.randomUUID().toString(),
                            name = name.ifBlank { host.trim() },
                            protocol = protocol,
                            host = host.trim(),
                            port = portText.toIntOrNull() ?: protocol.defaultPort,
                            shareOrPath = share.trim(),
                            username = username.trim(),
                            password = password,
                        ),
                    )
                },
            ) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}
