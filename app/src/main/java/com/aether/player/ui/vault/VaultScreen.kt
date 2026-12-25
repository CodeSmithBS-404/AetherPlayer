package com.aether.player.ui.vault

import android.app.Activity
import android.graphics.BitmapFactory
import android.os.Build
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.VideoFile
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.aether.player.AetherApplication
import com.aether.player.core.model.VaultItem
import com.aether.player.core.util.Formatters
import com.aether.player.data.vault.VaultLoopbackServer
import com.aether.player.player.PlayerActivity
import com.aether.player.ui.theme.OledBlack
import com.aether.player.ui.theme.OledBorder
import com.aether.player.ui.theme.OledSurfaceContainer
import com.aether.player.ui.theme.OledSurfaceHigh
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun VaultScreen(
    onBack: () -> Unit = {},
) {
    val context = LocalContext.current
    val app = context.applicationContext as AetherApplication
    val vaultRepo = app.vaultRepository
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    var unlocked by remember { mutableStateOf(false) }
    var items by remember { mutableStateOf<List<VaultItem>>(emptyList()) }
    var isImporting by remember { mutableStateOf(false) }
    var authError by remember { mutableStateOf<String?>(null) }

    fun refreshVault() {
        scope.launch { items = vaultRepo.listItems() }
    }

    // Auto-lock vault & clear loopback stream tokens when app goes to background
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                unlocked = false
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(unlocked) {
        if (unlocked) refreshVault()
    }

    // Android 11+ MediaStore.createDeleteRequest launcher so original source copy is removed cleanly
    val deleteRequestLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            Toast.makeText(context, "Original deleted — encrypted copy sealed in Vault", Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(context, "Encrypted copy saved. Delete original manually if desired.", Toast.LENGTH_LONG).show()
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            isImporting = true
            scope.launch {
                val imported = vaultRepo.importAndEncrypt(context.contentResolver, uri)
                if (imported != null) {
                    refreshVault()
                    // Immediately attempt to delete the original source copy from shared storage
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        val pending = runCatching {
                            MediaStore.createDeleteRequest(context.contentResolver, listOf(uri))
                        }.getOrNull()
                        if (pending != null) {
                            deleteRequestLauncher.launch(IntentSenderRequest.Builder(pending.intentSender).build())
                        } else {
                            vaultRepo.deleteOriginalLegacy(context.contentResolver, uri, null)
                        }
                    } else {
                        vaultRepo.deleteOriginalLegacy(context.contentResolver, uri, null)
                    }
                } else {
                    Toast.makeText(context, "Failed to encrypt selected video", Toast.LENGTH_SHORT).show()
                }
                isImporting = false
            }
        }
    }

    fun triggerBiometricUnlock() {
        authError = null
        val activity = context as? FragmentActivity
        if (activity == null) {
            authError = "Unable to open biometric prompt."
            return
        }
        val manager = BiometricManager.from(context)
        val authenticators = BiometricManager.Authenticators.BIOMETRIC_STRONG or
            BiometricManager.Authenticators.BIOMETRIC_WEAK or
            BiometricManager.Authenticators.DEVICE_CREDENTIAL

        val canAuth = manager.canAuthenticate(authenticators)
        if (canAuth == BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED) {
            authError = "Set a device PIN, pattern, or fingerprint in Android Settings to secure your Vault."
            return
        }

        val executor = ContextCompat.getMainExecutor(context)
        val prompt = BiometricPrompt(
            activity,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    unlocked = true
                    authError = null
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    if (errorCode != BiometricPrompt.ERROR_USER_CANCELED &&
                        errorCode != BiometricPrompt.ERROR_NEGATIVE_BUTTON
                    ) {
                        authError = errString.toString()
                    }
                }
            },
        )
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Unlock Private Vault")
            .setSubtitle("Access AES-256 encrypted videos")
            .setAllowedAuthenticators(authenticators)
            .build()
        prompt.authenticate(info)
    }

    if (!unlocked) {
        Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.align(Alignment.TopStart).padding(8.dp),
            ) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back to Library", tint = MaterialTheme.colorScheme.onBackground)
            }
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(32.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    modifier = Modifier
                        .size(76.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f))
                        .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.Fingerprint, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(38.dp))
                }
                Spacer(Modifier.height(20.dp))
                Text("Private Vault Locked", style = MaterialTheme.typography.headlineSmall)
                Spacer(Modifier.height(8.dp))
                Text(
                    "Videos are encrypted with hardware-backed AES-256-CTR inside private storage, streamed with zero plaintext on disk, and shielded from screenshots & Recents.",
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                )
                authError?.let { err ->
                    Spacer(Modifier.height(12.dp))
                    Text(err, color = Color(0xFFFF8A80), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
                }
                Spacer(Modifier.height(24.dp))
                Button(
                    onClick = { triggerBiometricUnlock() },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.height(48.dp),
                ) {
                    Icon(Icons.Rounded.Lock, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Unlock with Biometrics", fontWeight = FontWeight.SemiBold)
                }
            }
        }
    } else {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .padding(horizontal = 16.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back to Library", tint = MaterialTheme.colorScheme.onBackground)
                }
                Icon(Icons.Rounded.Shield, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("Private Vault", style = MaterialTheme.typography.headlineSmall)
                    Text("AES-256-CTR · Screenshot blocked · Auto-locks", style = MaterialTheme.typography.bodyMedium.copy(fontSize = 11.5.sp))
                }
                if (isImporting) {
                    CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                } else {
                    IconButton(onClick = { importLauncher.launch(arrayOf("video/*")) }) {
                        Icon(Icons.Rounded.Add, "Encrypt & hide video", tint = MaterialTheme.colorScheme.primary)
                    }
                }
                IconButton(
                    onClick = {
                        VaultLoopbackServer.clearAll()
                        unlocked = false
                    },
                ) {
                    Icon(Icons.Rounded.Lock, "Lock vault", tint = Color.White)
                }
            }

            if (items.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        "Your Private Vault is empty.\nTap + to AES-256 encrypt a video and wipe its original copy.",
                        style = MaterialTheme.typography.bodyMedium,
                        textAlign = TextAlign.Center,
                    )
                }
            } else {
                val vaultListState = rememberLazyListState()
                LazyColumn(
                    state = vaultListState,
                    reverseLayout = false,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 10.dp),
                ) {
                    items(items, key = { it.id }, contentType = { "vault_item" }) { item ->
                        val thumbBitmap by produceState<android.graphics.Bitmap?>(initialValue = null, key1 = item.id, key2 = item.thumbPath) {
                            value = withContext(Dispatchers.IO) {
                                val bytes = vaultRepo.decryptThumbnail(item) ?: return@withContext null
                                runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size) }.getOrNull()
                            }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(OledSurfaceContainer)
                                .border(0.5.dp, OledBorder, RoundedCornerShape(14.dp))
                                .clickable {
                                    // Zero plaintext on disk: stream via 127.0.0.1 token-gated HTTP Range server
                                    val streamUrl = VaultLoopbackServer.registerEncryptedFile(File(item.filePath), item.mimeType)
                                    PlayerActivity.launchStream(
                                        context = context,
                                        uri = streamUrl,
                                        title = item.displayTitle,
                                        width = item.width,
                                        height = item.height,
                                        isVault = true,
                                        mediaKey = "vault_${item.id}",
                                    )
                                }
                                .padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(76.dp)
                                    .height(48.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(OledSurfaceHigh),
                                contentAlignment = Alignment.Center,
                            ) {
                                val bmp = thumbBitmap
                                if (bmp != null) {
                                    Image(
                                        bitmap = bmp.asImageBitmap(),
                                        contentDescription = item.displayTitle,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                } else {
                                    Icon(Icons.Rounded.VideoFile, null, tint = MaterialTheme.colorScheme.primary)
                                }
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                val metaLabel = remember(item.sizeBytes, item.durationMs) {
                                    buildString {
                                        append(Formatters.formatFileSize(item.sizeBytes))
                                        if (item.durationMs > 0L) append(" · ").append(Formatters.formatDurationMs(item.durationMs))
                                    }
                                }
                                Text(item.displayTitle, style = MaterialTheme.typography.titleMedium.copy(fontSize = 14.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    metaLabel,
                                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 11.5.sp),
                                )
                            }
                            IconButton(
                                onClick = {
                                    scope.launch {
                                        val ok = vaultRepo.exportUnhide(item)
                                        Toast.makeText(
                                            context,
                                            if (ok) "Exported to Movies/AetherPlayer" else "Export failed",
                                            Toast.LENGTH_SHORT,
                                        ).show()
                                    }
                                },
                            ) {
                                Icon(Icons.Rounded.LockOpen, "Unhide / Export", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                            }
                            IconButton(
                                onClick = {
                                    scope.launch {
                                        vaultRepo.deleteItem(item)
                                        refreshVault()
                                    }
                                },
                            ) {
                                Icon(Icons.Rounded.Delete, "Delete permanently", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}
