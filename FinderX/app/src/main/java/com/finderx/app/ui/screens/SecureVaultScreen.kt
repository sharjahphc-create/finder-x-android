package com.finderx.app.ui.screens

import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.Output
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.finderx.app.data.model.VaultEntry
import com.finderx.app.data.model.formatFileSize
import com.finderx.app.data.tools.SecureVaultEngine
import com.finderx.app.ui.theme.LocalFinderColors
import com.finderx.app.ui.tv.TvFocusArea
import com.finderx.app.ui.tv.tvDialogInitialFocus
import com.finderx.app.ui.tv.tvFocusRing
import kotlinx.coroutines.launch
import java.io.File

@Composable
fun SecureVaultScreen(
    vaultEngine: SecureVaultEngine,
    defaultExportDir: File,
    onPreviewFile: (File) -> Unit,
    onMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val finderColors = LocalFinderColors.current
    val scope = rememberCoroutineScope()
    var isPinConfigured by remember { mutableStateOf(vaultEngine.isPinConfigured()) }
    var unlocked by remember { mutableStateOf(false) }
    var pinInput by remember { mutableStateOf("") }
    var entries by remember { mutableStateOf<List<VaultEntry>>(emptyList()) }
    var showImportDialog by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(8.dp)

    DisposableEffect(Unit) {
        onDispose { vaultEngine.clearPreviewCache() }
    }

    LaunchedEffect(unlocked) {
        if (unlocked) entries = vaultEngine.listEntries()
    }

    val submitPin = {
        if (pinInput.length >= 4) {
            if (!isPinConfigured) {
                vaultEngine.setupPin(pinInput)
                isPinConfigured = true
                unlocked = true
                pinInput = ""
                onMessage("Secure Vault initialized")
            } else if (vaultEngine.verifyPin(pinInput)) {
                unlocked = true
                pinInput = ""
            } else {
                onMessage("Incorrect PIN")
            }
        }
    }

    if (!unlocked) {
        Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(Icons.Outlined.Lock, null, tint = MaterialTheme.colorScheme.primary)
                    Text(if (isPinConfigured) "Unlock Secure Vault" else "Set Up AES-256 Vault PIN", style = MaterialTheme.typography.titleLarge)
                    Text(
                        "Files stored in Secure Vault are encrypted on disk with AES-256-GCM.",
                        style = MaterialTheme.typography.bodySmall,
                        color = finderColors.secondaryText
                    )
                    OutlinedTextField(
                        value = pinInput,
                        onValueChange = { pinInput = it },
                        label = { Text(if (isPinConfigured) "Enter PIN" else "Choose 4+ digit PIN") },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { submitPin() }),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().tvDialogInitialFocus().tvFocusRing(shape, area = TvFocusArea.CONTENT, focusKey = "vault_pin")
                    )
                    Button(
                        enabled = pinInput.length >= 4,
                        onClick = submitPin,
                        modifier = Modifier.fillMaxWidth().tvFocusRing(shape, area = TvFocusArea.CONTENT, focusKey = "vault_unlock")
                    ) { Text(if (isPinConfigured) "Unlock with PIN" else "Create Vault") }

                    val activity = context as? FragmentActivity
                    val canBiometric = remember(context) {
                        BiometricManager.from(context).canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK) == BiometricManager.BIOMETRIC_SUCCESS
                    }
                    if (isPinConfigured && canBiometric && activity != null) {
                        OutlinedButton(
                            onClick = {
                                val prompt = BiometricPrompt(
                                    activity,
                                    ContextCompat.getMainExecutor(context),
                                    object : BiometricPrompt.AuthenticationCallback() {
                                        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                                            unlocked = true
                                        }
                                    }
                                )
                                val info = BiometricPrompt.PromptInfo.Builder()
                                    .setTitle("Unlock FinderX Vault")
                                    .setSubtitle("Authenticate to access encrypted files")
                                    .setNegativeButtonText("Use PIN")
                                    .build()
                                prompt.authenticate(info)
                            },
                            modifier = Modifier.fillMaxWidth().tvFocusRing(shape)
                        ) {
                            Icon(Icons.Outlined.Fingerprint, null)
                            Text("Unlock with Biometrics")
                        }
                    }
                }
            }
        }
        return
    }

    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column {
                Text("Secure Vault", style = MaterialTheme.typography.headlineMedium)
                Text("${entries.size} AES-256-GCM encrypted file(s)", style = MaterialTheme.typography.bodySmall, color = finderColors.secondaryText)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { unlocked = false; vaultEngine.clearPreviewCache() },
                    modifier = Modifier.tvFocusRing(shape, area = TvFocusArea.CONTENT, focusKey = "vault_lock")
                ) {
                    Icon(Icons.Outlined.LockOpen, null)
                    Text("Lock")
                }
                Button(
                    onClick = { showImportDialog = true },
                    modifier = Modifier.tvFocusRing(shape, area = TvFocusArea.CONTENT, focusKey = "vault_import")
                ) {
                    Icon(Icons.Outlined.Add, null)
                    Text("Import")
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        if (entries.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("No files in Vault yet. Choose Import to encrypt a file.", color = finderColors.secondaryText)
            }
        } else {
            LazyColumn(contentPadding = PaddingValues(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(entries, key = { it.id }) { entry ->
                    Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface) {
                        Row(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(entry.originalName, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${formatFileSize(entry.originalSize)} • ${entry.mimeType}", style = MaterialTheme.typography.bodySmall, color = finderColors.secondaryText)
                            }
                            IconButton(
                                onClick = {
                                    scope.launch {
                                        vaultEngine.decryptToTempForPreview(entry).fold(
                                            onSuccess = { onPreviewFile(it) },
                                            onFailure = { onMessage("Decrypt failed: ${it.message}") }
                                        )
                                    }
                                },
                                modifier = Modifier.tvFocusRing(shape)
                            ) { Icon(Icons.Outlined.Visibility, "Preview", tint = MaterialTheme.colorScheme.primary) }
                            IconButton(
                                onClick = {
                                    scope.launch {
                                        vaultEngine.exportEntry(entry, defaultExportDir).fold(
                                            onSuccess = { onMessage("Exported to ${it.absolutePath}") },
                                            onFailure = { onMessage("Export failed: ${it.message}") }
                                        )
                                    }
                                },
                                modifier = Modifier.tvFocusRing(shape)
                            ) { Icon(Icons.Outlined.Output, "Export decrypted") }
                            IconButton(
                                onClick = {
                                    scope.launch {
                                        vaultEngine.deleteEntry(entry)
                                        entries = vaultEngine.listEntries()
                                        onMessage("Removed ${entry.originalName} from Vault")
                                    }
                                },
                                modifier = Modifier.tvFocusRing(shape)
                            ) { Icon(Icons.Outlined.DeleteOutline, "Delete", tint = Color(0xFFFF3B30)) }
                        }
                    }
                }
            }
        }
    }

    if (showImportDialog) {
        var path by remember { mutableStateOf("") }
        var deleteOriginal by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { showImportDialog = false },
            title = { Text("Encrypt File into Vault") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = path,
                        onValueChange = { path = it },
                        label = { Text("Full path to local file") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        modifier = Modifier.fillMaxWidth().tvDialogInitialFocus().tvFocusRing(shape)
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(shape)
                            .tvFocusRing(shape)
                            .clickable { deleteOriginal = !deleteOriginal }
                            .padding(vertical = 4.dp, horizontal = 4.dp)
                    ) {
                        Checkbox(checked = deleteOriginal, onCheckedChange = { deleteOriginal = it })
                        Text("Delete original file after encrypting")
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = path.isNotBlank(),
                    onClick = {
                        val targetPath = path.trim()
                        showImportDialog = false
                        scope.launch {
                            vaultEngine.importFile(File(targetPath), deleteOriginal).fold(
                                onSuccess = {
                                    entries = vaultEngine.listEntries()
                                    onMessage("Encrypted ${it.originalName} into Vault")
                                },
                                onFailure = { onMessage("Import failed: ${it.message}") }
                            )
                        }
                    },
                    modifier = Modifier.tvFocusRing(shape)
                ) { Text("Encrypt") }
            },
            dismissButton = {
                TextButton(onClick = { showImportDialog = false }, modifier = Modifier.tvFocusRing(shape)) { Text("Cancel") }
            }
        )
    }
}
