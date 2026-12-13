@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
package com.yesmin.ai.ui

import android.content.Intent
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yesmin.ai.data.CustomCommand
import com.yesmin.ai.data.Note
import com.yesmin.ai.device.Calc
import com.yesmin.ai.device.ReminderScheduler
import com.yesmin.ai.device.Weather
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

private class Tool(val title: String, val desc: String, val icon: ImageVector, val action: String)

private val TOOLS = listOf(
    Tool("Coding Mode", "Generate, explain, debug code", Icons.Default.Code, "mode:coding"),
    Tool("Study Assistant", "Learn step by step", Icons.Default.School, "mode:study"),
    Tool("Translator", "Hindi · English · Hinglish", Icons.Default.Translate, "mode:translate"),
    Tool("Writer", "Emails, essays, captions", Icons.Default.Edit, "mode:write"),
    Tool("Image / PDF / Docs", "Understand files & photos", Icons.Default.Description, "mode:vision"),
    Tool("Web Search", "Gemini + Google Search", Icons.Default.Search, "mode:search"),
    Tool("Daily Planner", "Uses notes & reminders", Icons.Default.EventNote, "mode:planner"),
    Tool("Screen Assistant", "Explain any app's screen", Icons.Default.Visibility, "do:screen"),
    Tool("Screenshot Analyzer", "Analyze what you see", Icons.Default.Screenshot, "do:shot"),
    Tool("Calculator", "Scientific, offline", Icons.Default.Calculate, "route:calc"),
    Tool("Notes", "Save & search notes", Icons.Default.StickyNote2, "route:notes"),
    Tool("Reminders", "Notifications on time", Icons.Default.Alarm, "route:reminders"),
    Tool("Weather", "Free, no key needed", Icons.Default.WbSunny, "route:weather"),
    Tool("App Launcher", "Open any installed app", Icons.Default.Apps, "route:apps"),
    Tool("Music Assistant", "Moods, singers, YouTube", Icons.Default.MusicNote, "route:music"),
    Tool("Voice Commands", "Your own phrases", Icons.Default.RecordVoiceOver, "route:commands")
)

@Composable
fun ToolsScreen(vm: MainViewModel, go: (String) -> Unit) {
    Column(Modifier.fillMaxSize().statusBarsPadding().padding(12.dp)) {
        Text("Tools", fontSize = 26.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(8.dp))
        LazyVerticalGrid(GridCells.Fixed(2), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(TOOLS) { t ->
                Column(Modifier.glass().clickable {
                    val (kind, v) = t.action.split(":")
                    when (kind) {
                        "mode" -> { vm.setMode(v); go("chat") }
                        "route" -> go(v)
                        "do" -> vm.a.appScope.launch {
                            if (v == "screen") vm.a.screenAssist.runDelayed()
                            else vm.a.screenAssist.runDelayed("Analyze this screenshot in detail: what app is it, what is shown, and what is important?")
                        }
                    }
                }.padding(14.dp).heightIn(min = 110.dp)) {
                    Icon(t.icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
                    Spacer(Modifier.height(6.dp)); Text(t.title, fontWeight = FontWeight.SemiBold)
                    Text(t.desc, fontSize = 12.sp, color = Color.White.copy(alpha = 0.6f))
                }
            }
        }
    }
}

@Composable
fun NotesScreen(vm: MainViewModel, back: () -> Unit) {
    val notes by vm.a.db.notes().observe().collectAsState(emptyList())
    val scope = rememberCoroutineScope()
    var title by remember { mutableStateOf("") }; var body by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf<Note?>(null) }
    SubScreen("Notes", back) {
        OutlinedTextField(title, { title = it }, Modifier.fillMaxWidth(), label = { Text("Title") }, singleLine = true)
        OutlinedTextField(body, { body = it }, Modifier.fillMaxWidth(), label = { Text("Note") }, minLines = 2)
        Button(onClick = {
            if (title.isNotBlank() || body.isNotBlank()) scope.launch {
                val e = editing
                if (e == null) vm.a.db.notes().insert(Note(title = title.ifBlank { body.take(30) }, body = body))
                else vm.a.db.notes().update(e.copy(title = title, body = body, time = System.currentTimeMillis()))
                title = ""; body = ""; editing = null
            }
        }) { Text(if (editing == null) "Add note" else "Save changes") }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
            items(notes, key = { it.id }) { n ->
                Row(Modifier.fillMaxWidth().glass().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { Text(n.title, fontWeight = FontWeight.Bold); Text(n.body, fontSize = 13.sp, color = Color.White.copy(alpha = 0.75f)) }
                    IconButton(onClick = { editing = n; title = n.title; body = n.body }) { Icon(Icons.Default.Edit, "Edit") }
                    IconButton(onClick = { scope.launch { vm.a.db.notes().delete(n) } }) { Icon(Icons.Default.Delete, "Delete") }
                }
            }
        }
    }
}

@Composable
fun RemindersScreen(vm: MainViewModel, back: () -> Unit) {
    val rems by vm.a.db.reminders().observe().collectAsState(emptyList())
    val scope = rememberCoroutineScope(); val ctx = LocalContext.current
    var text by remember { mutableStateOf("") }; var mins by remember { mutableStateOf("15") }
    SubScreen("Reminders", back) {
        OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth(), label = { Text("Remind me to…") }, singleLine = true)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(mins, { mins = it.filter(Char::isDigit) }, Modifier.width(110.dp), label = { Text("Minutes") }, singleLine = true)
            listOf(5, 30, 60, 180).forEach { m -> AssistChip(onClick = { mins = m.toString() }, label = { Text(if (m < 60) "${m}m" else "${m / 60}h") }) }
        }
        Button(onClick = {
            val m = mins.toLongOrNull()
            if (text.isNotBlank() && m != null && m > 0) scope.launch { ReminderScheduler.create(vm.a, text, System.currentTimeMillis() + m * 60_000); text = "" }
        }) { Text("Set reminder") }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
            items(rems, key = { it.id }) { r ->
                Row(Modifier.fillMaxWidth().glass().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(r.text, fontWeight = FontWeight.Bold)
                        Text(DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(r.triggerAt)) + if (r.triggerAt < System.currentTimeMillis()) "  ✓ done" else "", fontSize = 12.sp, color = Color.White.copy(alpha = 0.6f))
                    }
                    IconButton(onClick = { scope.launch { ReminderScheduler.cancel(ctx, r.id); vm.a.db.reminders().delete(r) } }) { Icon(Icons.Default.Delete, "Delete") }
                }
            }
        }
    }
}

@Composable
fun CalcScreen(back: () -> Unit) {
    var expr by remember { mutableStateOf("") }
    val result = Calc.eval(expr)?.let { Calc.fmt(it) } ?: ""
    SubScreen("Calculator", back) {
        Column(Modifier.fillMaxWidth().glass().padding(16.dp), horizontalAlignment = Alignment.End) {
            Text(expr.ifEmpty { "0" }, fontSize = 28.sp); Text(if (result.isNotEmpty() && expr.isNotEmpty()) "= $result" else "", fontSize = 22.sp, color = MaterialTheme.colorScheme.primary)
        }
        val keys = listOf("C", "(", ")", "÷", "7", "8", "9", "×", "4", "5", "6", "-", "1", "2", "3", "+", "0", ".", "^", "⌫", "sqrt(", "sin(", "log(", "π")
        Spacer(Modifier.height(10.dp))
        keys.chunked(4).forEach { row ->
            Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { k ->
                    FilledTonalButton(onClick = {
                        expr = when (k) { "C" -> ""; "⌫" -> expr.dropLast(1); "π" -> expr + "pi"; else -> expr + k }
                    }, Modifier.weight(1f).height(52.dp), contentPadding = PaddingValues(0.dp)) { Text(k, fontSize = 17.sp) }
                }
            }
        }
        Text("Tip: say “calculate 25 times 4” to Yesmin.", fontSize = 12.sp, color = Color.White.copy(alpha = 0.5f), modifier = Modifier.padding(top = 8.dp))
    }
}

@Composable
fun WeatherScreen(vm: MainViewModel, back: () -> Unit) {
    var city by remember { mutableStateOf(vm.settings.value.city) }; var out by remember { mutableStateOf("") }; var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    SubScreen("Weather", back) {
        OutlinedTextField(city, { city = it }, Modifier.fillMaxWidth(), label = { Text("City") }, singleLine = true)
        Button(onClick = { busy = true; scope.launch { out = Weather.report(city); busy = false } }) { Text(if (busy) "Fetching…" else "Get weather") }
        if (out.isNotEmpty()) Text(out, Modifier.padding(top = 12.dp).fillMaxWidth().glass().padding(14.dp))
    }
}

@Composable
fun AppsScreen(vm: MainViewModel, back: () -> Unit) {
    val ctx = LocalContext.current; var q by remember { mutableStateOf("") }
    val apps by produceState(emptyList<Pair<String, String>>()) { value = withContext(Dispatchers.IO) { vm.a.device.installedApps() } }
    SubScreen("App Launcher", back) {
        OutlinedTextField(q, { q = it }, Modifier.fillMaxWidth(), label = { Text("Search apps") }, singleLine = true)
        LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            items(apps.filter { it.first.contains(q, true) }, key = { it.second }) { (label, pkg) ->
                Text(label, Modifier.fillMaxWidth().clickable { ctx.packageManager.getLaunchIntentForPackage(pkg)?.let { ctx.startActivity(it) } }.padding(12.dp), fontSize = 16.sp)
            }
        }
    }
}

@Composable
fun MusicScreen(vm: MainViewModel, back: () -> Unit, openChat: () -> Unit) {
    var q by remember { mutableStateOf("") }
    val moods = listOf("Happy" to "happy upbeat hindi songs", "Sad" to "sad hindi songs", "Romantic" to "romantic hindi songs", "Workout" to "workout gym songs",
        "Focus" to "lofi focus study music", "Party" to "bollywood party songs", "Relax" to "relaxing calm music")
    SubScreen("Music Assistant", back) {
        OutlinedTextField(q, { q = it }, Modifier.fillMaxWidth(), label = { Text("Singer or song (e.g. Arijit Singh)") }, singleLine = true)
        Button(onClick = { if (q.isNotBlank()) vm.a.device.youtube(q) }) { Text("Search on YouTube") }
        Text("By mood", Modifier.padding(top = 14.dp, bottom = 6.dp), fontWeight = FontWeight.SemiBold)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { moods.forEach { (l, s) -> AssistChip(onClick = { vm.a.device.youtube(s) }, label = { Text(l) }) } }
        OutlinedButton(onClick = { vm.setMode("music"); openChat() }, Modifier.padding(top = 14.dp)) { Text("Ask Yesmin for song picks") }
        Text("Opens YouTube search results; playback, ads and subscriptions stay in YouTube's control.", fontSize = 12.sp, color = Color.White.copy(alpha = 0.5f), modifier = Modifier.padding(top = 10.dp))
    }
}

@Composable
fun CommandsScreen(vm: MainViewModel, back: () -> Unit) {
    val cmds by vm.a.db.commands().observe().collectAsState(emptyList()); val scope = rememberCoroutineScope()
    var phrase by remember { mutableStateOf("") }; var target by remember { mutableStateOf("") }
    SubScreen("Custom Voice Commands", back) {
        Text("When you say the phrase (in chat or voice), Yesmin opens the app or link.", fontSize = 13.sp, color = Color.White.copy(alpha = 0.6f))
        OutlinedTextField(phrase, { phrase = it }, Modifier.fillMaxWidth(), label = { Text("Phrase, e.g. “study time”") }, singleLine = true)
        OutlinedTextField(target, { target = it }, Modifier.fillMaxWidth(), label = { Text("App name or https:// link") }, singleLine = true)
        Button(onClick = { if (phrase.isNotBlank() && target.isNotBlank()) scope.launch { vm.a.db.commands().insert(CustomCommand(phrase = phrase.trim(), target = target.trim())); phrase = ""; target = "" } }) { Text("Add command") }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
            items(cmds, key = { it.id }) { c ->
                Row(Modifier.fillMaxWidth().glass().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("“${c.phrase}” → ${c.target}", Modifier.weight(1f))
                    IconButton(onClick = { scope.launch { vm.a.db.commands().delete(c) } }) { Icon(Icons.Default.Delete, "Delete") }
                }
            }
        }
    }
}
