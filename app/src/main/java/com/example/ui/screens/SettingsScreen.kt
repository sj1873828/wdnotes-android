package com.example.ui.screens

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Article
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.CreateNewFolder
import com.example.util.AppLogger
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.Notebook
import com.example.model.WebDavConfig
import com.example.ui.viewmodel.NotesViewModel
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: NotesViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val coroutineScope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val savedConfig by viewModel.preferencesManager.configFlow.collectAsState()
    val isDarkTheme by viewModel.preferencesManager.isDarkThemeFlow.collectAsState()
    val isTesting by viewModel.isTestingConnection.collectAsState()
    val testResult by viewModel.testConnectionResult.collectAsState()
    val uiMessage by viewModel.uiMessage.collectAsState()

    val localFolderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            viewModel.addLocalFolder(uri, switchImmediately = false)
        }
    }

    LaunchedEffect(uiMessage) {
        val msg = uiMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearUiMessage()
        }
    }

    var serverUrl by remember(savedConfig) { mutableStateOf(savedConfig.serverUrl) }
    var username by remember(savedConfig) { mutableStateOf(savedConfig.username) }
    var password by remember(savedConfig) { mutableStateOf(savedConfig.password) }
    var activeNotebookPath by remember(savedConfig) { mutableStateOf(savedConfig.activeNotebookPath) }
    var autoSyncOnOpen by remember(savedConfig) { mutableStateOf(savedConfig.autoSyncOnOpen) }
    var defaultNoteFormat by remember(savedConfig) { mutableStateOf(savedConfig.defaultNoteFormat) }
    var notebooksList by remember(savedConfig) { mutableStateOf(savedConfig.notebooks) }

    var newNbName by remember { mutableStateOf("") }
    var newNbPath by remember { mutableStateOf("") }

    var passwordVisible by remember { mutableStateOf(false) }

    val clipboardManager = LocalClipboardManager.current
    var showImportDialog by remember { mutableStateOf(false) }
    var importJsonText by remember { mutableStateOf("") }
    var importErrorMessage by remember { mutableStateOf<String?>(null) }
    var showExportDialog by remember { mutableStateOf(false) }
    var exportedJsonText by remember { mutableStateOf("") }

    val isLoggingEnabled by viewModel.preferencesManager.isLoggingEnabledFlow.collectAsState()
    var showDeleteLogsDialog by remember { mutableStateOf(false) }
    var showViewLogsDialog by remember { mutableStateOf(false) }
    var logRefreshKey by remember { mutableStateOf(0) }
    val currentLogSize = remember(isLoggingEnabled, logRefreshKey) { AppLogger.getLogFileSize() }
    val currentLineCount = remember(isLoggingEnabled, logRefreshKey) { AppLogger.getLogLineCount() }

    val dateFormat = remember { SimpleDateFormat("dd/MM/yyyy HH:mm:ss", Locale.getDefault()) }
    val lastSyncStr = remember(savedConfig.lastSyncTime) {
        if (savedConfig.lastSyncTime > 0) dateFormat.format(Date(savedConfig.lastSyncTime)) else "Nunca"
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text("Ajustes de Sincronización") },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("settings_back_button")) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "Volver")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // WebDAV Server card
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.Dns,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(24.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Servidor WebDAV",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                        )
                    }

                    Text(
                        text = "Configura tu servidor WebDAV (Nextcloud, ownCloud, Apache, Synology o servidor local).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    OutlinedTextField(
                        value = serverUrl,
                        onValueChange = { serverUrl = it },
                        label = { Text("URL del Servidor") },
                        placeholder = { Text("https://servidor.com/remote.php/dav/files/usuario/") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("server_url_input")
                    )

                    OutlinedTextField(
                        value = username,
                        onValueChange = { username = it },
                        label = { Text("Usuario WebDAV") },
                        leadingIcon = { Icon(Icons.Default.Person, contentDescription = null) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("username_input")
                    )

                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text("Contraseña o Token de Aplicación") },
                        leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null) },
                        trailingIcon = {
                            IconButton(onClick = { passwordVisible = !passwordVisible }) {
                                Icon(
                                    imageVector = if (passwordVisible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                    contentDescription = if (passwordVisible) "Ocultar" else "Mostrar"
                                )
                            }
                        },
                        visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("password_input")
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Sincronizar automáticamente al abrir",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Switch(
                            checked = autoSyncOnOpen,
                            onCheckedChange = { autoSyncOnOpen = it }
                        )
                    }

                    // Test connection feedback banner
                    if (testResult != null) {
                        val isSuccess = testResult!!.isSuccess
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(
                                containerColor = if (isSuccess) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.errorContainer
                            ),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = if (isSuccess) Icons.Default.CheckCircle else Icons.Default.Error,
                                    contentDescription = null,
                                    tint = if (isSuccess) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = if (isSuccess) testResult!!.getOrNull() ?: "Conectado" else testResult!!.exceptionOrNull()?.message ?: "Error desconocido",
                                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                    color = if (isSuccess) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onErrorContainer
                                )
                            }
                        }
                    }

                    // Test connection & Save buttons
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                val currentConfig = WebDavConfig(
                                    serverUrl = serverUrl,
                                    username = username,
                                    password = password,
                                    activeNotebookPath = activeNotebookPath,
                                    notebooks = notebooksList,
                                    localFolders = savedConfig.localFolders,
                                    autoSyncOnOpen = autoSyncOnOpen,
                                    defaultNoteFormat = defaultNoteFormat
                                )
                                viewModel.testWebDavConnection(currentConfig)
                            },
                            enabled = !isTesting,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("test_connection_button")
                        ) {
                            if (isTesting) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Default.Dns, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Probar Conexión", fontSize = 12.sp)
                            }
                        }

                        Button(
                            onClick = {
                                val newConfig = WebDavConfig(
                                    serverUrl = serverUrl,
                                    username = username,
                                    password = password,
                                    activeNotebookPath = activeNotebookPath,
                                    notebooks = notebooksList,
                                    localFolders = savedConfig.localFolders,
                                    autoSyncOnOpen = autoSyncOnOpen,
                                    lastSyncTime = savedConfig.lastSyncTime,
                                    defaultNoteFormat = defaultNoteFormat
                                )
                                viewModel.saveWebDavConfig(newConfig)
                                coroutineScope.launch {
                                    snackbarHostState.showSnackbar("Ajustes guardados correctamente")
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("save_settings_button")
                        ) {
                            Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Guardar", fontSize = 12.sp)
                        }
                    }
                }
            }

            // Notebooks / Cuadernos & wdnotes.conf
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Folder, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Cuadernos / Directorios",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                            )
                        }

                        OutlinedButton(
                            onClick = {
                                val currentCfg = WebDavConfig(
                                    serverUrl = serverUrl,
                                    username = username,
                                    password = password,
                                    activeNotebookPath = activeNotebookPath,
                                    notebooks = notebooksList,
                                    localFolders = savedConfig.localFolders,
                                    autoSyncOnOpen = autoSyncOnOpen,
                                    defaultNoteFormat = defaultNoteFormat
                                )
                                viewModel.loadWdNotesConfFromServer(currentCfg) { res ->
                                    coroutineScope.launch {
                                        if (res.isSuccess) {
                                            val list = res.getOrNull() ?: emptyList()
                                            notebooksList = list
                                            snackbarHostState.showSnackbar("¡wdnotes.conf cargado con éxito! (${list.size} cuadernos)")
                                        } else {
                                            val err = res.exceptionOrNull()?.message ?: "Error al descargar wdnotes.conf"
                                            snackbarHostState.showSnackbar("Error: $err")
                                        }
                                    }
                                }
                            }
                        ) {
                            Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("wdnotes.conf", fontSize = 11.sp)
                        }
                    }

                    Text(
                        text = "Configura las rutas de tus cuadernos en el servidor (o deja que se descarguen automáticamente desde 'wdnotes.conf'):",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    notebooksList.forEach { nb ->
                        val isActive = nb.path == activeNotebookPath
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (isActive) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = nb.name,
                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold)
                                    )
                                    Text(
                                        text = nb.path,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (notebooksList.size > 1) {
                                    IconButton(
                                        onClick = {
                                            val updated = notebooksList.filter { it.path != nb.path }
                                            notebooksList = updated
                                            viewModel.preferencesManager.updateNotebooks(updated)
                                        },
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(Icons.Default.Delete, contentDescription = "Eliminar", modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                        }
                    }

                    // Add custom notebook row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = newNbName,
                            onValueChange = { newNbName = it },
                            placeholder = { Text("Nombre") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = newNbPath,
                            onValueChange = { newNbPath = it },
                            placeholder = { Text("/ruta/notas/") },
                            singleLine = true,
                            modifier = Modifier.weight(1.5f)
                        )
                        IconButton(
                            onClick = {
                                if (newNbName.isNotBlank() && newNbPath.isNotBlank()) {
                                    val cleanPath = if (newNbPath.endsWith("/")) newNbPath else "$newNbPath/"
                                    val updated = notebooksList + Notebook(newNbName.trim(), cleanPath.trim())
                                    notebooksList = updated
                                    viewModel.preferencesManager.updateNotebooks(updated)
                                    newNbName = ""
                                    newNbPath = ""
                                }
                            }
                        ) {
                            Icon(Icons.Default.Add, contentDescription = "Añadir cuaderno", tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }

            // Local device folders card (SAF)
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Default.CreateNewFolder,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Carpetas locales del móvil",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                            )
                        }
                    }

                    Text(
                        text = "Selecciona una o varias carpetas del almacenamiento de tu dispositivo para abrir, crear y editar notas locales (.md y .html) sin servidor.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    if (savedConfig.localFolders.isEmpty()) {
                        Text(
                            text = "No hay carpetas locales configuradas.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        savedConfig.localFolders.forEach { folder ->
                            val isActive = folder.path == activeNotebookPath
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (isActive) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = folder.name,
                                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold)
                                        )
                                        Text(
                                            text = "Almacenamiento local",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        TextButton(
                                            onClick = {
                                                viewModel.switchNotebook(folder)
                                                onBack()
                                            }
                                        ) {
                                            Text(if (isActive) "Activa" else "Abrir", fontSize = 12.sp)
                                        }
                                        IconButton(
                                            onClick = { viewModel.removeLocalFolder(folder) },
                                            modifier = Modifier.testTag("remove_local_folder_btn")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Delete,
                                                contentDescription = "Quitar carpeta local",
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Button(
                        onClick = { localFolderPicker.launch(null) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("add_local_folder_button")
                    ) {
                        Icon(Icons.Default.CreateNewFolder, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Seleccionar carpeta local")
                    }
                }
            }

            // Sync status
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Última sincronización: $lastSyncStr",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Button(
                        onClick = { viewModel.triggerSync() },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("sync_now_settings_button"),
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary)
                    ) {
                        Icon(Icons.Default.CloudDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Sincronizar ahora con WebDAV")
                    }
                }
            }

            // Theme switch
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.DarkMode, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text("Tema Oscuro", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                            Text("Estilo slate y azul exacto a la SPA", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Switch(
                        checked = isDarkTheme,
                        onCheckedChange = { viewModel.preferencesManager.setDarkTheme(it) }
                    )
                }
            }

            // Default note creation format card
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Article, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = "Formato por defecto de nuevas notas",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                            )
                            Text(
                                text = "Por defecto Markdown (.md). Se reconocen y editan tanto archivos .md como .html.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val isMdDefault = defaultNoteFormat.equals("md", ignoreCase = true)
                        if (isMdDefault) {
                            Button(
                                onClick = {
                                    defaultNoteFormat = "md"
                                    viewModel.setDefaultNoteFormat("md")
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("settings_format_md_btn")
                            ) {
                                Text("Markdown (.md)", fontSize = 12.sp)
                            }
                            OutlinedButton(
                                onClick = {
                                    defaultNoteFormat = "html"
                                    viewModel.setDefaultNoteFormat("html")
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("settings_format_html_btn")
                            ) {
                                Text("HTML (.html)", fontSize = 12.sp)
                            }
                        } else {
                            OutlinedButton(
                                onClick = {
                                    defaultNoteFormat = "md"
                                    viewModel.setDefaultNoteFormat("md")
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("settings_format_md_btn")
                            ) {
                                Text("Markdown (.md)", fontSize = 12.sp)
                            }
                            Button(
                                onClick = {
                                    defaultNoteFormat = "html"
                                    viewModel.setDefaultNoteFormat("html")
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("settings_format_html_btn")
                            ) {
                                Text("HTML (.html)", fontSize = 12.sp)
                            }
                        }
                    }
                }
            }

            // Application Parameters JSON management card
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.Code,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(24.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Parámetros de la Aplicación (JSON)",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                        )
                    }

                    Text(
                        text = "Exporta o importa todos los parámetros configurados (servidor, credenciales, cuadernos, selectores e historial) en formato .json. Los tipos de datos se conservan íntegramente.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                val json = viewModel.exportParameters()
                                clipboardManager.setText(AnnotatedString(json))
                                exportedJsonText = json
                                showExportDialog = true
                                coroutineScope.launch {
                                    snackbarHostState.showSnackbar("Parámetros exportados y copiados al portapapeles")
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("export_json_button")
                        ) {
                            Icon(Icons.Default.FileDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Exportar JSON", fontSize = 12.sp)
                        }

                        OutlinedButton(
                            onClick = {
                                importJsonText = ""
                                importErrorMessage = null
                                showImportDialog = true
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("import_json_button")
                        ) {
                            Icon(Icons.Default.FileUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Importar JSON", fontSize = 12.sp)
                        }
                    }
                }
            }

            // Diagnostic logging card
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.BugReport,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(24.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Registro de Diagnóstico",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                            )
                        }

                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (isLoggingEnabled) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest
                        ) {
                            Text(
                                text = if (isLoggingEnabled) "Habilitado" else "Desactivado",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = if (isLoggingEnabled) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Habilitar logs",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
                            )
                            Text(
                                text = "Desactivado por defecto. Guarda en un archivo local privado errores capturados, excepciones no controladas, stack traces y eventos de la app. No se registran contraseñas ni datos sensibles.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Switch(
                            checked = isLoggingEnabled,
                            onCheckedChange = { enabled ->
                                viewModel.preferencesManager.setLoggingEnabled(enabled)
                                logRefreshKey++
                            },
                            modifier = Modifier.testTag("enable_logs_switch")
                        )
                    }

                    HorizontalDivider()

                    Text(
                        text = if (isLoggingEnabled) {
                            "El registro continuará acumulando eventos en el archivo local privado con marcas de sesión. Para evitar que el archivo crezca indefinidamente, se limita a 256 KB conservando los registros más recientes."
                        } else {
                            "Los registros están actualmente detenidos (no se escribe ningún dato). Al volver a habilitarlos, continuará registrando con una marca de nueva sesión en el archivo privado."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    // File info summary
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Archivo: diagnostic_logs.txt",
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = if (currentLogSize > 0) "${AppLogger.formatFileSize(currentLogSize)} ($currentLineCount líneas)" else "0 B (Sin registros)",
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.primary
                        )
                    }

                    // Action buttons: Copiar logs, Borrar logs
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                val logs = AppLogger.getLogs()
                                if (logs.isBlank()) {
                                    coroutineScope.launch {
                                        snackbarHostState.showSnackbar("No hay logs registrados para copiar")
                                    }
                                } else {
                                    clipboardManager.setText(AnnotatedString(logs))
                                    coroutineScope.launch {
                                        snackbarHostState.showSnackbar("Registros copiados al portapapeles (${AppLogger.formatFileSize(logs.length.toLong())})")
                                    }
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("copy_logs_button")
                        ) {
                            Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Copiar logs", fontSize = 12.sp)
                        }

                        OutlinedButton(
                            onClick = {
                                showDeleteLogsDialog = true
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("delete_logs_button"),
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = MaterialTheme.colorScheme.error
                            )
                        ) {
                            Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Borrar logs", fontSize = 12.sp)
                        }
                    }

                    // View logs preview button
                    OutlinedButton(
                        onClick = {
                            logRefreshKey++
                            showViewLogsDialog = true
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("view_logs_button")
                    ) {
                        Icon(Icons.Default.Article, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Ver contenido del archivo de logs", fontSize = 12.sp)
                    }
                }
            }
        }
    }

    // Export JSON Dialog
    if (showExportDialog) {
        AlertDialog(
            onDismissRequest = { showExportDialog = false },
            title = { Text("Parámetros Exportados (.json)") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "El contenido JSON ha sido copiado automáticamente al portapapeles:",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = exportedJsonText,
                        onValueChange = {},
                        readOnly = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(220.dp),
                        textStyle = androidx.compose.ui.text.TextStyle(
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp
                        )
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        clipboardManager.setText(AnnotatedString(exportedJsonText))
                        showExportDialog = false
                    }
                ) {
                    Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Copiar y Cerrar")
                }
            },
            dismissButton = {
                TextButton(onClick = { showExportDialog = false }) {
                    Text("Cerrar")
                }
            }
        )
    }

    // Import JSON Dialog
    if (showImportDialog) {
        AlertDialog(
            onDismissRequest = { showImportDialog = false },
            title = { Text("Importar Parámetros JSON") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Pega a continuación el texto en formato .json con los parámetros a restaurar:",
                        style = MaterialTheme.typography.bodySmall
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        TextButton(
                            onClick = {
                                val clip = clipboardManager.getText()?.text
                                if (!clip.isNullOrBlank()) {
                                    importJsonText = clip
                                    importErrorMessage = null
                                }
                            }
                        ) {
                            Icon(Icons.Default.ContentPaste, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Pegar del portapapeles", fontSize = 11.sp)
                        }
                    }

                    OutlinedTextField(
                        value = importJsonText,
                        onValueChange = {
                            importJsonText = it
                            importErrorMessage = null
                        },
                        placeholder = { Text("{\n  \"parameters\": { ... }\n}") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(200.dp)
                            .testTag("import_json_input"),
                        textStyle = androidx.compose.ui.text.TextStyle(
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp
                        )
                    )

                    if (importErrorMessage != null) {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Default.Error,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = importErrorMessage!!,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val result = viewModel.importParameters(importJsonText)
                        if (result.isSuccess) {
                            showImportDialog = false
                            importErrorMessage = null
                            importJsonText = ""
                            coroutineScope.launch {
                                snackbarHostState.showSnackbar(result.getOrNull() ?: "Parámetros importados correctamente")
                            }
                        } else {
                            importErrorMessage = result.exceptionOrNull()?.message ?: "Error al validar JSON"
                        }
                    },
                    modifier = Modifier.testTag("confirm_import_json_button")
                ) {
                    Text("Importar")
                }
            },
            dismissButton = {
                TextButton(onClick = { showImportDialog = false }) {
                    Text("Cancelar")
                }
            }
        )
    }

    // Delete Logs Confirmation Dialog
    if (showDeleteLogsDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteLogsDialog = false },
            title = { Text("Borrar registros de diagnóstico") },
            text = {
                Text(
                    text = "¿Confirmas que deseas eliminar permanentemente todos los registros guardados? Esta acción vaciará el archivo local de diagnóstico y comenzará desde cero.",
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val deleted = AppLogger.clearLogs()
                        showDeleteLogsDialog = false
                        logRefreshKey++
                        coroutineScope.launch {
                            snackbarHostState.showSnackbar(
                                if (deleted) "Registros de diagnóstico borrados correctamente"
                                else "No se pudo borrar el archivo de registros"
                            )
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.testTag("confirm_delete_logs_button")
                ) {
                    Text("Borrar logs")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteLogsDialog = false }) {
                    Text("Cancelar")
                }
            }
        )
    }

    // View Logs Dialog
    if (showViewLogsDialog) {
        val logsContent = remember(logRefreshKey) { AppLogger.getLogs() }
        AlertDialog(
            onDismissRequest = { showViewLogsDialog = false },
            title = { Text("Registros de Diagnóstico") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = if (logsContent.isBlank()) "No hay registros guardados actualmente." else "Archivo privado local (diagnostic_logs.txt):",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = if (logsContent.isBlank()) "(Archivo de registros vacío o logs deshabilitados)" else logsContent,
                        onValueChange = {},
                        readOnly = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(280.dp),
                        textStyle = androidx.compose.ui.text.TextStyle(
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp
                        )
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (logsContent.isNotBlank()) {
                            clipboardManager.setText(AnnotatedString(logsContent))
                            coroutineScope.launch {
                                snackbarHostState.showSnackbar("Registros copiados al portapapeles")
                            }
                        }
                        showViewLogsDialog = false
                    }
                ) {
                    Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Copiar y Cerrar")
                }
            },
            dismissButton = {
                TextButton(onClick = { showViewLogsDialog = false }) {
                    Text("Cerrar")
                }
            }
        )
    }
}
