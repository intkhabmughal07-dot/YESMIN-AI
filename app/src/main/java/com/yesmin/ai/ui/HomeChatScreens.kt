package com.yesmin.ai.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yesmin.ai.ai.Attach
import com.yesmin.ai.ai.Attachment
import com.yesmin.ai.device.YesminAccessibilityService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun HomeScreen(vm: MainViewModel) {
    val status by vm.status.collectAsStateWithLifecycle()
    val level by vm.level.collectAsStateWithLifecycle()
    val partial by vm.partial.collectAsStateWithLifecycle()
    val cont by vm.continuous.collectAsStateWithLifecycle()
    val recent by vm.recent.collectAsStateWithLifecycle()
    val s by vm.settings.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.setMode("companion") }
    var a11y by remember { mutableStateOf(YesminAccessibilityService.instance != null) }
    LaunchedEffect(Unit) { while (true) { a11y = YesminAccessibilityService.instance != null; delay(1500) } }
    var input by remember { mutableStateOf("") }
    val primary = MaterialTheme.colorScheme.primary

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("YESMIN AI", style = TextStyle(brush = Brush.horizontalGradient(listOf(primary, NeonBlue)), fontSize = 30.sp, fontWeight = FontWeight.Black, letterSpacing = 6.sp))
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill(status.label)
            Pill(if (a11y) "Screen access: ACTIVE" else "Screen access: off", if (a11y) Color(0xFFEF4444) else Color.Gray)
        }
        Spacer(Modifier.height(8.dp))
        AiOrb(status, level) { vm.orbTap() }
        Waveform(active = status == Status.LISTENING || status == Status.SPEAKING, level = if (status == Status.SPEAKING) 0.6f else level)
        if (partial.isNotBlank()) Text("“$partial”", color = Color.White.copy(alpha = 0.8f), modifier = Modifier.padding(top = 6.dp))
        if (!vm.hasKey()) Text("Add your Gemini API key in Settings to wake me up 💜", color = Color(0xFFFBBF24), fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            FilledIconButton(onClick = { vm.orbTap() }, Modifier.size(64.dp)) { Icon(if (status == Status.LISTENING) Icons.Default.Stop else Icons.Default.Mic, "Voice", Modifier.size(30.dp)) }
            if (status == Status.SPEAKING) OutlinedButton(onClick = { vm.interrupt() }) { Text("Stop speaking") }
            Column { Text("Continuous talk", fontSize = 12.sp); Switch(cont, { vm.toggleContinuous() }) }
        }
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth().glass(28.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            TextField(input, { input = it }, Modifier.weight(1f), placeholder = { Text("Talk to Yesmin…") }, singleLine = true,
                colors = TextFieldDefaults.colors(focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent, focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent))
            IconButton(onClick = { vm.send(input); input = "" }) { Icon(Icons.Default.Send, "Send") }
        }
        Spacer(Modifier.height(10.dp))
        val quick = listOf("YouTube" to "open youtube", "WhatsApp" to "open whatsapp", "Instagram" to "open instagram", "Chrome" to "open chrome",
            "Settings" to "open settings", "Flashlight" to "flashlight", "Weather" to "weather", "Music" to "play my favourite song")
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { items(quick) { (l, c) -> AssistChip(onClick = { vm.send(c) }, label = { Text(l) }) } }
        Spacer(Modifier.height(12.dp))
        if (recent.isNotEmpty()) Column(Modifier.fillMaxWidth().glass().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Recent conversation", fontSize = 12.sp, color = Color.White.copy(alpha = 0.6f))
            recent.takeLast(4).forEach { m ->
                Text((if (m.role == "user") "You: " else "Yesmin: ") + m.text.replace(Regex("```[\\s\\S]*?```"), "[code]").take(160), fontSize = 14.sp)
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

val MODES = listOf("companion" to "Companion", "coding" to "Coding", "study" to "Study", "translate" to "Translate", "write" to "Writer",
    "search" to "Web Search", "vision" to "Image/PDF", "planner" to "Planner", "music" to "Music", "screen" to "Screen")
private val HINTS = mapOf("companion" to "Message Yesmin…", "coding" to "Describe the code, paste an error…", "study" to "Ask a study question…",
    "translate" to "Text to translate (e.g. 'to Hindi: …')", "write" to "What should I write?", "search" to "Search the web with Gemini…",
    "vision" to "Attach an image/PDF/text file, then ask…", "planner" to "Tell me your goals for today…", "music" to "Your mood or favourite singer…",
    "screen" to "Ask a follow-up about your screen…")

@Composable
fun ChatScreen(vm: MainViewModel) {
    val mode by vm.mode.collectAsStateWithLifecycle()
    val msgs by vm.messages.collectAsStateWithLifecycle()
    val status by vm.status.collectAsStateWithLifecycle()
    val ctx = LocalContext.current; val scope = rememberCoroutineScope()
    var input by remember { mutableStateOf("") }
    var att by remember { mutableStateOf<Pair<String, Attachment>?>(null) }
    val list = rememberLazyListState()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) scope.launch {
            val r = withContext(Dispatchers.IO) { Attach.read(ctx, uri) }
            if (r == null) vm.events.tryEmit("Couldn't read that file (max ~12 MB; images, PDF and text are supported)") else att = r
        }
    }
    LaunchedEffect(msgs.size, status) { if (msgs.isNotEmpty()) list.animateScrollToItem(msgs.size) }

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        LazyRow(Modifier.padding(vertical = 8.dp), contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(MODES) { (id, label) -> FilterChip(selected = mode == id, onClick = { vm.setMode(id) }, label = { Text(label) }) }
        }
        LazyColumn(Modifier.weight(1f), state = list, contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (msgs.isEmpty()) item { Text("Mode: ${MODES.first { it.first == mode }.second}. " + (HINTS[mode] ?: ""), color = Color.White.copy(alpha = 0.5f), modifier = Modifier.padding(8.dp)) }
            items(msgs, key = { it.id }) { m -> MessageBubble(m) { vm.speakText(it) } }
            if (status == Status.THINKING) item { Text("Yesmin is thinking…", color = Color.White.copy(alpha = 0.6f), modifier = Modifier.padding(8.dp)) }
        }
        att?.let { (n, _) -> InputChip(true, { att = null }, { Text("📎 $n  ✕") }, Modifier.padding(horizontal = 12.dp)) }
        Row(Modifier.fillMaxWidth().padding(8.dp).glass(28.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { picker.launch(arrayOf("image/*", "application/pdf", "text/plain")) }) { Icon(Icons.Default.AttachFile, "Attach") }
            TextField(input, { input = it }, Modifier.weight(1f), placeholder = { Text(HINTS[mode] ?: "Message…", maxLines = 1) }, maxLines = 4,
                colors = TextFieldDefaults.colors(focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent, focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent))
            IconButton(onClick = { vm.orbTap() }) { Icon(if (status == Status.LISTENING) Icons.Default.Stop else Icons.Default.Mic, "Voice") }
            IconButton(onClick = { vm.send(input, att = att?.second, attName = att?.first); input = ""; att = null }) { Icon(Icons.Default.Send, "Send") }
        }
        TextButton(onClick = { vm.clearModeChat() }, Modifier.align(Alignment.CenterHorizontally)) { Text("Clear this chat", fontSize = 11.sp, color = Color.White.copy(alpha = 0.4f)) }
    }
}
