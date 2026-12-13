package com.yesmin.ai

import android.Manifest
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.yesmin.ai.ui.*

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val s by vm.settings.collectAsStateWithLifecycle()
            YesminTheme(s.accent) { YesminRoot(vm) }
        }
    }
    override fun onStop() { super.onStop(); if (isFinishing) vm.a.voice.stop() }
}

@Composable
fun YesminRoot(vm: MainViewModel) {
    val nav = rememberNavController(); val ctx = LocalContext.current
    val mic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) vm.startListening() else Toast.makeText(ctx, "Microphone permission is needed for voice", Toast.LENGTH_LONG).show()
    }
    val notif = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(Unit) { if (Build.VERSION.SDK_INT >= 33) notif.launch(Manifest.permission.POST_NOTIFICATIONS) }
    LaunchedEffect(Unit) {
        vm.events.collect { if (it == "mic") mic.launch(Manifest.permission.RECORD_AUDIO) else Toast.makeText(ctx, it, Toast.LENGTH_LONG).show() }
    }
    val items = listOf(
        Triple("home", "Home", Icons.Default.Home), Triple("chat", "Chat", Icons.Default.Chat), Triple("tools", "Tools", Icons.Default.Build),
        Triple("memory", "Memory", Icons.Default.Psychology), Triple("settings", "Settings", Icons.Default.Settings)
    )
    fun top(route: String) = nav.navigate(route) { popUpTo("home") { saveState = true }; launchSingleTop = true; restoreState = true }
    val route = nav.currentBackStackEntryAsState().value?.destination?.route

    Box(Modifier.fillMaxSize().background(Color.Black)
        .background(Brush.radialGradient(listOf(MaterialTheme.colorScheme.primary.copy(alpha = 0.22f), Color.Transparent), Offset(500f, 0f), 1600f))) {
        Scaffold(containerColor = Color.Transparent, bottomBar = {
            NavigationBar(containerColor = Color(0xCC05050A)) {
                items.forEach { (r, label, icon) -> NavigationBarItem(selected = route == r, onClick = { top(r) }, icon = { Icon(icon, label) }, label = { Text(label) }) }
            }
        }) { pad ->
            NavHost(nav, "home", Modifier.padding(pad)) {
                composable("home") { HomeScreen(vm) }
                composable("chat") { ChatScreen(vm) }
                composable("tools") { ToolsScreen(vm) { r -> if (r == "chat") top("chat") else nav.navigate(r) } }
                composable("memory") { MemoryScreen(vm) }
                composable("settings") { SettingsScreen(vm) }
                composable("notes") { NotesScreen(vm) { nav.popBackStack() } }
                composable("reminders") { RemindersScreen(vm) { nav.popBackStack() } }
                composable("calc") { CalcScreen { nav.popBackStack() } }
                composable("weather") { WeatherScreen(vm) { nav.popBackStack() } }
                composable("apps") { AppsScreen(vm) { nav.popBackStack() } }
                composable("music") { MusicScreen(vm, { nav.popBackStack() }) { top("chat") } }
                composable("commands") { CommandsScreen(vm) { nav.popBackStack() } }
            }
        }
    }
}
