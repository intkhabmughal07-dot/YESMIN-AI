package com.yesmin.ai.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.datastore.preferences.core.Preferences
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yesmin.ai.data.K
import com.yesmin.ai.data.MemoryItem
import com.yesmin.ai.device.YesminAccessibilityService
import kotlinx.coroutines.launch

@Composable
fun MemoryScreen(vm: MainViewModel) {
    val mems by vm.a.db.memory().observe().collectAsState(emptyList())
    val s by vm.settings.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var edit by remember { mutableStateOf<MemoryItem?>(null) }
    var adding by remember { mutableStateOf(false) }
    var text by remember { mutableStateOf("") }
    var confirmClear by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().statusBarsPadding().padding(16.dp)) {
        Text("Memory", fontSize = 26.sp, fontWeight = FontWeight.Bold)
        Row(Modifier.fillMaxWidth().glass().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Conversation memory", fontWeight = FontWeight.SemiBold)
                Text("Off = Yesmin forgets context and saves no new memories.", fontSize = 12.sp, color = Color.White.copy(alpha = 0.6f))
            }
            Switch(s.memoryEnabled, { vm.set(K.mem, it) })
        }
        Row(Modifier.padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { text = ""; adding = true }) { Icon(Icons.Default.Add, null); Text(" Add") }
            OutlinedButton(onClick = { confirmClear = true }) { Text("Clear all") }
            OutlinedButton(onClick = { vm.clearAllChats() }) { Text("Clear chats") }
        }
        if (mems.isEmpty()) Text("Nothing saved yet. Tell Yesmin things like “my favourite singer is Arijit Singh” and she'll remember.", color = Color.White.copy(alpha = 0.5f))
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(mems, key = { it.id }) { m ->
                Row(Modifier.fillMaxWidth().glass().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(m.text, Modifier.weight(1f))
                    IconButton(onClick = { text = m.text; edit = m }) { Icon(Icons.Default.Edit, "Edit") }
                    IconButton(onClick = { scope.launch { vm.a.db.memory().delete(m) } }) { Icon(Icons.Default.Delete, "Delete") }
                }
            }
        }
    }
    if (adding || edit != null) AlertDialog(
        onDismissRequest = { adding = false; edit = null },
        title = { Text(if (edit == null) "Add memory" else "Edit memory") },
        text = { OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth()) },
        confirmButton = {
            TextButton(onClick = {
                val e = edit
                scope.launch { if (text.isNotBlank()) { if (e == null) vm.a.db.memory().insert(MemoryItem(text = text.trim())) else vm.a.db.memory().update(e.copy(text = text.trim())) } }
                adding = false; edit = null
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = { adding = false; edit = null }) { Text("Cancel") } }
    )
    if (confirmClear) AlertDialog(
        onDismissRequest = { confirmClear = false }, title = { Text("Delete all memories?") }, text = { Text("This can't be undone.") },
        confirmButton = { TextButton(onClick = { scope.launch { vm.a.db.memory().clear() }; confirmClear = false }) { Text("Delete") } },
        dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancel") } }
    )
}

// ---------------- Settings ----------------
@Composable private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp).glass().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary); content()
    }
}
@Composable private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) { Text(label, Modifier.weight(1f)); Switch(checked, onChange) }
}
@Composable private fun SliderRow(label: String, v: Float, range: ClosedFloatingPointRange<Float>, onDone: (Float) -> Unit) {
    var x by remember(v) { mutableStateOf(v) }
    Text("$label: ${"%.2f".format(x)}", fontSize = 13.sp)
    Slider(x, { x = it }, valueRange = range, onValueChangeFinished = { onDone(x) })
}
@Composable private fun DropRow(label: String, value: String, options: List<Pair<String, String>>, onPick: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        Box {
            OutlinedButton(onClick = { open = true }) { Text(options.firstOrNull { it.first == value }?.second ?: value, maxLines = 1) }
            DropdownMenu(open, { open = false }) { options.forEach { (k, v) -> DropdownMenuItem(text = { Text(v) }, onClick = { onPick(k); open = false }) } }
        }
    }
}
@Composable private fun TextSetting(label: String, value: String, key: Preferences.Key<String>, vm: MainViewModel, lines: Int = 1) {
    var t by remember(value) { mutableStateOf(value) }
    OutlinedTextField(t, { t = it; vm.set(key, it) }, Modifier.fillMaxWidth(), label = { Text(label) }, minLines = lines, singleLine = lines == 1)
}

@Composable
fun SettingsScreen(vm: MainViewModel) {
    val s by vm.settings.collectAsStateWithLifecycle()
    val models by vm.models.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    var key by remember { mutableStateOf("") }
    var hint by remember { mutableStateOf(vm.keyHint()) }
    var confirmWipe by remember { mutableStateOf(false) }
    val micOk = ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    val a11yOn = YesminAccessibilityService.instance != null
    val writeOk = android.provider.Settings.System.canWrite(ctx)

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().padding(16.dp)) {
        Text("Settings", fontSize = 26.sp, fontWeight = FontWeight.Bold)

        Section("AI Brain") {
            DropRow("Provider", s.provider, com.yesmin.ai.ai.Providers.all.map { it.id to it.name }) { vm.set(K.provider, it) }
            Text("More providers can be added by implementing AiProvider.", fontSize = 11.sp, color = Color.White.copy(alpha = 0.5f))
            OutlinedTextField(key, { key = it }, Modifier.fillMaxWidth(), label = { Text(if (hint.isNotEmpty()) "API key saved ($hint) — paste to replace" else "Gemini API key") },
                singleLine = true, visualTransformation = PasswordVisualTransformation())
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { if (key.isNotBlank()) { vm.saveKey(key); key = ""; hint = vm.keyHint() } }) { Text("Save key") }
                OutlinedButton(onClick = { vm.testConnection() }) { Text("Test connection") }
            }
            Text("Get a free key at aistudio.google.com/apikey. It is stored encrypted (Android Keystore) and only sent to Google.", fontSize = 11.sp, color = Color.White.copy(alpha = 0.5f))
            val opts = (models + s.model + listOf("gemini-2.5-flash", "gemini-2.5-pro", "gemini-2.0-flash")).distinct().map { it to it }
            DropRow("Model", s.model, opts) { vm.set(K.model, it) }
            OutlinedButton(onClick = { vm.refreshModels() }) { Text("Refresh model list from API") }
            SliderRow("Temperature (creativity)", s.temperature, 0f..2f) { vm.set(K.temp, it) }
            DropRow("Response length", s.responseLength.toString(), listOf("0" to "Short", "1" to "Medium", "2" to "Long", "3" to "Max")) { vm.set(K.len, it.toInt()) }
            SwitchRow("Conversation memory", s.memoryEnabled) { vm.set(K.mem, it) }
        }

        Section("Personality") {
            TextSetting("Your name", s.userName, K.userName, vm)
            TextSetting("Nickname Yesmin calls you", s.nickname, K.nick, vm)
            SliderRow("Romantic", s.romantic, 0f..1f) { vm.set(K.romantic, it) }
            SliderRow("Playful / funny", s.playful, 0f..1f) { vm.set(K.playful, it) }
            SliderRow("Serious / mature", s.serious, 0f..1f) { vm.set(K.serious, it) }
            TextSetting("Custom instructions", s.customInstructions, K.custom, vm, 3)
            DropRow("Reply language", s.language, listOf("auto" to "Auto (match me)", "hinglish" to "Hinglish", "hi" to "हिन्दी", "en" to "English")) { vm.set(K.lang, it) }
        }

        Section("Voice") {
            val voices = remember { vm.a.voice.voices() }
            DropRow("Voice", s.voiceName, listOf("" to "System default") + voices.map { it.name to "${it.locale.displayName} · ${it.name}" }) { vm.set(K.voice, it) }
            SliderRow("Speech speed", s.speechRate, 0.5f..2f) { vm.set(K.rate, it) }
            SliderRow("Pitch", s.pitch, 0.5f..2f) { vm.set(K.pitch, it) }
            SwitchRow("Speak replies automatically", s.autoSpeak) { vm.set(K.autoSpeak, it) }
            SwitchRow("Wake word in continuous mode (say “Yesmin…”, app must be open)", s.wakeWord) { vm.set(K.wake, it) }
            OutlinedButton(onClick = { vm.a.voice.speak("Hi, I'm Yesmin. Kaisi ho aap?", s) }) { Text("Test voice") }
            Text("Install more voices: Android Settings → System → Languages → Text-to-speech.", fontSize = 11.sp, color = Color.White.copy(alpha = 0.5f))
        }

        Section("Defaults") {
            TextSetting("Default city (weather)", s.city, K.city, vm)
            TextSetting("Favourite singer / song (for “play my favourite song”)", s.favouriteMusic, K.music, vm)
        }

        Section("Permissions & screen access") {
            PermRow("Microphone", micOk) { ctx.startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}"))) }
            PermRow("Accessibility service (screen assistant, back/home/scroll/tap, screenshots)", a11yOn) { ctx.startActivity(Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
            PermRow("Modify system settings (brightness)", writeOk) { ctx.startActivity(Intent(android.provider.Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:${ctx.packageName}"))) }
            SwitchRow("Floating “Y” screen-assistant button", s.bubble) { vm.setBubble(it) }
            Text("While screen access is on, a notification and the Home status pill show it. Passwords are never read. Nothing is captured unless you tap the button or give a command.", fontSize = 11.sp, color = Color.White.copy(alpha = 0.5f))
        }

        Section("Theme") {
            DropRow("Accent colour", s.accent.toString(), NeonNames.mapIndexed { i, n -> i.toString() to n }) { vm.set(K.accent, it.toInt()) }
        }

        Section("Privacy") {
            Text("Chats, memories, notes and reminders are stored only on this phone (app-private storage, backups disabled). Text/images you send are processed by Google Gemini under your API key.", fontSize = 12.sp)
            OutlinedButton(onClick = { vm.clearAllChats() }) { Text("Clear all conversation history") }
            OutlinedButton(onClick = { vm.deleteKey(); hint = "" }) { Text("Delete saved API key") }
            OutlinedButton(onClick = { confirmWipe = true }) { Text("Delete memories") }
        }

        Section("About YESMIN") { Text("YESMIN AI 1.0 · Kotlin · Jetpack Compose · Room · DataStore · Gemini.\nYESMIN is an AI companion, not a human.", fontSize = 13.sp) }
        Spacer(Modifier.height(20.dp))
    }
    if (confirmWipe) AlertDialog(onDismissRequest = { confirmWipe = false }, title = { Text("Delete all memories?" ) },
        confirmButton = { TextButton(onClick = { vm.a.appScope.launch { vm.a.db.memory().clear() }; confirmWipe = false }) { Text("Delete") } },
        dismissButton = { TextButton(onClick = { confirmWipe = false }) { Text("Cancel") } })
}

@Composable private fun PermRow(label: String, granted: Boolean, onClick: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), fontSize = 14.sp)
        if (granted) Pill("ON", Color(0xFF22C55E)) else OutlinedButton(onClick = onClick) { Text("Enable") }
    }
}
