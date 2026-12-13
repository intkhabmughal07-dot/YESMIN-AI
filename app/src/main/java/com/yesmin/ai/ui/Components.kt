
package com.yesmin.ai.ui

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.provider.MediaStore
import android.widget.Toast
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yesmin.ai.data.ChatMessage
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

@Composable
fun AiOrb(status: Status, level: Float, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val t = rememberInfiniteTransition(label = "orb")
    val rot by t.animateFloat(0f, 360f, infiniteRepeatable(tween(9000, easing = LinearEasing)), label = "rot")
    val breathe by t.animateFloat(0.96f, 1.04f, infiniteRepeatable(tween(2200, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "br")
    val fast by t.animateFloat(0f, 1f, infiniteRepeatable(tween(500, easing = LinearEasing), RepeatMode.Reverse), label = "f")
    val target = when (status) {
        Status.LISTENING -> 0.25f + level * 0.75f
        Status.SPEAKING -> 0.45f + fast * 0.4f
        Status.THINKING -> 0.55f
        Status.IDLE -> 0.12f
    }
    val energy by animateFloatAsState(target, tween(150), label = "e")
    val accent = MaterialTheme.colorScheme.primary

    Canvas(
        modifier.size(240.dp).clickable(
            indication = null,
            interactionSource = remember { MutableInteractionSource() }
        ) { onClick() }
    ) {
        val c = center
        val half = size.minDimension / 2
        val r = half * 0.60f * breathe * (1f + energy * 0.14f)
        drawCircle(
            Brush.radialGradient(
                listOf(accent.copy(alpha = 0.55f * (0.4f + energy)), Color.Transparent),
                c, half
            ),
            radius = half
        )
        drawCircle(
            Brush.radialGradient(listOf(NeonBlue.copy(alpha = 0.95f), accent, Color(0xFF12082B)), c, r),
            radius = r
        )
        for (k in 0..2) {
            rotate(rot * (if (k % 2 == 0) 1f else -1.4f) + k * 40f, c) {
                drawCircle(
                    Brush.sweepGradient(
                        listOf(accent, Color.Transparent, NeonBlue, Color.Transparent, accent), c
                    ),
                    radius = r * (1.18f + k * 0.14f + energy * 0.05f),
                    style = Stroke(width = 3f + k * 1.5f)
                )
            }
        }
    }
}

@Composable
fun Waveform(active: Boolean, level: Float, modifier: Modifier = Modifier) {
    val t = rememberInfiniteTransition(label = "w")
    val ph by t.animateFloat(
        0f, (2 * PI).toFloat(),
        infiniteRepeatable(tween(1200, easing = LinearEasing)), label = "p"
    )
    val amp by animateFloatAsState(
        if (active) 0.25f + level * 0.75f else 0.05f, label = "a"
    )
    val c1 = MaterialTheme.colorScheme.primary
    Canvas(modifier.fillMaxWidth().height(48.dp)) {
        val n = 32
        val gap = size.width / n
        for (i in 0 until n) {
            val h = size.height * (0.12f + 0.88f * amp * abs(sin(ph + i * 0.45f)))
            drawRoundRect(
                Brush.verticalGradient(listOf(c1, NeonBlue)),
                Offset(i * gap + gap * 0.2f, (size.height - h) / 2),
                Size(gap * 0.6f, h),
                CornerRadius(gap)
            )
        }
    }
}

// ---------- chat rendering ----------

data class Block(val code: Boolean, val text: String, val lang: String = "")

fun parseBlocks(t: String): List<Block> {
    val out = mutableListOf<Block>()
    var last = 0
    Regex("```([\\w+#-]*)\\n?([\\s\\S]*?)```").findAll(t).forEach { m ->
        if (m.range.first > last) out += Block(false, t.substring(last, m.range.first).trim())
        out += Block(true, m.groupValues[2].trimEnd(), m.groupValues[1])
        last = m.range.last + 1
    }
    if (last < t.length) out += Block(false, t.substring(last).trim())
    return out.filter { it.text.isNotEmpty() }
}

fun md(t: String): AnnotatedString = buildAnnotatedString {
    var last = 0
    Regex("\\*\\*(.+?)\\*\\*").findAll(t).forEach { m ->
        append(t.substring(last, m.range.first))
        pushStyle(SpanStyle(fontWeight = FontWeight.Bold))
        append(m.groupValues[1])
        pop()
        last = m.range.last + 1
    }
    append(t.substring(last))
}

private val KEYWORDS = setOf(
    "fun", "val", "var", "class", "def", "import", "from", "return", "if", "else",
    "for", "while", "public", "private", "static", "void", "int", "String",
    "function", "const", "let", "new", "try", "catch", "when", "object",
    "interface", "package", "in", "is", "null", "true", "false", "None",
    "True", "False", "self", "this", "async", "await", "elif", "with", "as",
    "override", "data", "extends", "final"
)

private val HASH_COMMENT = setOf("python", "py", "bash", "sh", "shell", "yaml", "yml", "ruby")

fun highlight(code: String, lang: String): AnnotatedString = buildAnnotatedString {
    val re = Regex(
        "(//.*|#.*|/\\*[\\s\\S]*?\\*/|<!--[\\s\\S]*?-->)|(\"(?:\\\\.|[^\"\\\\])*\"|'(?:\\\\.|[^'\\\\])*')|(\\b\\d+(?:\\.\\d+)?\\b)|(\\b[A-Za-z_][A-Za-z0-9_]*\\b)"
    )
    var last = 0
    for (m in re.findAll(code)) {
        append(code.substring(last, m.range.first))
        last = m.range.last + 1
        val txt = m.value
        when {
            m.groups[1] != null ->
                if (txt.startsWith("#") && lang.lowercase() !in HASH_COMMENT) append(txt)
                else withStyle(SpanStyle(color = Color(0xFF6B7280))) { append(txt) }
            m.groups[2] != null ->
                withStyle(SpanStyle(color = Color(0xFF86EFAC))) { append(txt) }
            m.groups[3] != null ->
                withStyle(SpanStyle(color = Color(0xFFFBBF24))) { append(txt) }
            txt in KEYWORDS ->
                withStyle(SpanStyle(color = Color(0xFFC4B5FD), fontWeight = FontWeight.Bold)) { append(txt) }
            else -> append(txt)
        }
    }
    append(code.substring(last))
}

fun saveCode(ctx: Context, code: String, lang: String): Boolean = try {
    val ext = when (lang.lowercase()) {
        "kotlin", "kt" -> "kt"
        "java" -> "java"
        "python", "py" -> "py"
        "javascript", "js" -> "js"
        "html" -> "html"
        "css" -> "css"
        "bash", "sh", "shell" -> "sh"
        "xml" -> "xml"
        "json" -> "json"
        else -> "txt"
    }
    val v = ContentValues().apply {
        put(MediaStore.Downloads.DISPLAY_NAME, "yesmin_${System.currentTimeMillis()}.$ext")
        put(MediaStore.Downloads.MIME_TYPE, "text/plain")
        put(MediaStore.Downloads.RELATIVE_PATH, "Download/YESMIN")
    }
    val uri = ctx.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v)!!
    ctx.contentResolver.openOutputStream(uri)!!.use {
        it.write(code.toByteArray())
    }
    true
} catch (e: Exception) {
    false
}

@Composable
fun CodeBlock(lang: String, code: String) {
    val ctx = LocalContext.current
    val clip = LocalClipboardManager.current
    Column(
        Modifier.fillMaxWidth().padding(vertical = 6.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF0A0A12))
            .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(12.dp))
    ) {
        Row(
            Modifier.fillMaxWidth()
                .background(Color.White.copy(alpha = 0.06f))
                .padding(start = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                lang.ifBlank { "code" },
                color = Color(0xFF94A3B8),
                fontSize = 12.sp,
                modifier = Modifier.weight(1f)
            )
            IconButton(
                onClick = {
                    clip.setText(AnnotatedString(code))
                    Toast.makeText(ctx, "Code copied", Toast.LENGTH_SHORT).show()
                },
                Modifier.size(36.dp)
            ) {
                Icon(Icons.Default.ContentCopy, "Copy code", Modifier.size(18.dp))
            }
            IconButton(
                onClick = {
                    Toast.makeText(
                        ctx,
                        if (saveCode(ctx, code, lang)) "Saved to Downloads/YESMIN" else "Couldn't save file",
                        Toast.LENGTH_SHORT
                    ).show()
                },
                Modifier.size(36.dp)
            ) {
                Icon(Icons.Default.Save, "Save code file", Modifier.size(18.dp))
            }
            IconButton(
                onClick = {
                    ctx.startActivity(
                        Intent.createChooser(
                            Intent(Intent.ACTION_SEND).setType("text/plain")
                                .putExtra(Intent.EXTRA_TEXT, code),
                            "Export code"
                        )
                    )
                },
                Modifier.size(36.dp)
            ) {
                Icon(Icons.Default.Share, "Share code", Modifier.size(18.dp))
            }
        }
        SelectionContainer {
            Text(
                highlight(code, lang),
                color = Color(0xFFE5E7EB),
                fontFamily = FontFamily.Monospace,
                fontSize = 12.5.sp,
                lineHeight = 18.sp,
                modifier = Modifier.horizontalScroll(rememberScrollState()).padding(10.dp)
            )
        }
    }
}

@Composable
fun MessageBubble(m: ChatMessage, onSpeak: (String) -> Unit) {
    val user = m.role == "user"
    val primary = MaterialTheme.colorScheme.primary
    val shape = RoundedCornerShape(18.dp)
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = if (user) Arrangement.End else Arrangement.Start
    ) {
        Column(
            Modifier.widthIn(max = 330.dp).clip(shape)
                .background(
                    if (user)
                        Brush.linearGradient(listOf(primary.copy(alpha = 0.55f), NeonBlue.copy(alpha = 0.45f)))
                    else
                        Brush.linearGradient(listOf(Color.White.copy(alpha = 0.09f), Color.White.copy(alpha = 0.04f))),
                    shape
                )
                .border(1.dp, Color.White.copy(alpha = 0.12f), shape)
                .padding(12.dp)
        ) {
            parseBlocks(m.text).forEach { b ->
                if (b.code) CodeBlock(b.lang, b.text)
                else SelectionContainer {
                    Text(md(b.text), color = Color.White, fontSize = 15.sp, lineHeight = 21.sp)
                }
            }
            if (!user) {
                IconButton(
                    onClick = { onSpeak(m.text) },
                    Modifier.size(28.dp).align(Alignment.End)
                ) {
                    Icon(
                        Icons.Default.VolumeUp,
                        "Read aloud",
                        Modifier.size(16.dp),
                        tint = Color.White.copy(alpha = 0.6f)
                    )
                }
            }
        }
    }
}

@Composable
fun Pill(text: String, color: Color = MaterialTheme.colorScheme.primary) {
    Text(
        text,
        color = Color.White,
        fontSize = 12.sp,
        modifier = Modifier.clip(RoundedCornerShape(50))
            .background(color.copy(alpha = 0.30f))
            .border(1.dp, color.copy(alpha = 0.6f), RoundedCornerShape(50))
            .padding(horizontal = 12.dp, vertical = 5.dp)
    )
}

@Composable
fun SubScreen(
    title: String,
    onBack: () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(Modifier.fillMaxSize().statusBarsPadding().padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.Default.ArrowBack, "Back")
            }
            Text(title, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(8.dp))
        content()
    }
}
package com.yesmin.ai.ui

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.provider.MediaStore
import android.widget.Toast
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yesmin.ai.data.ChatMessage
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

@Composable
fun AiOrb(status: Status, level: Float, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val t = rememberInfiniteTransition(label = "orb")
    val rot by t.animateFloat(0f, 360f, infiniteRepeatable(tween(9000, easing = LinearEasing)), label = "rot")
    val breathe by t.animateFloat(0.96f, 1.04f, infiniteRepeatable(tween(2200, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "br")
    val fast by t.animateFloat(0f, 1f, infiniteRepeatable(tween(500, easing = LinearEasing), RepeatMode.Reverse), label = "f")
    val target = when (status) {
        Status.LISTENING -> 0.25f + level * 0.75f
        Status.SPEAKING -> 0.45f + fast * 0.4f
        Status.THINKING -> 0.55f
        Status.IDLE -> 0.12f
    }
    val energy by animateFloatAsState(target, tween(150), label = "e")
    val accent = MaterialTheme.colorScheme.primary

    Canvas(
        modifier.size(240.dp).clickable(
            indication = null,
            interactionSource = remember { MutableInteractionSource() }
        ) { onClick() }
    ) {
        val c = center
        val half = size.minDimension / 2
        val r = half * 0.60f * breathe * (1f + energy * 0.14f)
        drawCircle(
            Brush.radialGradient(
                listOf(accent.copy(alpha = 0.55f * (0.4f + energy)), Color.Transparent),
                c, half
            ),
            radius = half
        )
        drawCircle(
            Brush.radialGradient(listOf(NeonBlue.copy(alpha = 0.95f), accent, Color(0xFF12082B)), c, r),
            radius = r
        )
        for (k in 0..2) {
            rotate(rot * (if (k % 2 == 0) 1f else -1.4f) + k * 40f, c) {
                drawCircle(
                    Brush.sweepGradient(
                        listOf(accent, Color.Transparent, NeonBlue, Color.Transparent, accent), c
                    ),
                    radius = r * (1.18f + k * 0.14f + energy * 0.05f),
                    style = Stroke(width = 3f + k * 1.5f)
                )
            }
        }
    }
}

@Composable
fun Waveform(active: Boolean, level: Float, modifier: Modifier = Modifier) {
    val t = rememberInfiniteTransition(label = "w")
    val ph by t.animateFloat(
        0f, (2 * PI).toFloat(),
        infiniteRepeatable(tween(1200, easing = LinearEasing)), label = "p"
    )
    val amp by animateFloatAsState(
        if (active) 0.25f + level * 0.75f else 0.05f, label = "a"
    )
    val c1 = MaterialTheme.colorScheme.primary
    Canvas(modifier.fillMaxWidth().height(48.dp)) {
        val n = 32
        val gap = size.width / n
        for (i in 0 until n) {
            val h = size.height * (0.12f + 0.88f * amp * abs(sin(ph + i * 0.45f)))
            drawRoundRect(
                Brush.verticalGradient(listOf(c1, NeonBlue)),
                Offset(i * gap + gap * 0.2f, (size.height - h) / 2),
                Size(gap * 0.6f, h),
                CornerRadius(gap)
            )
        }
    }
}

// ---------- chat rendering ----------

data class Block(val code: Boolean, val text: String, val lang: String = "")

fun parseBlocks(t: String): List<Block> {
    val out = mutableListOf<Block>()
    var last = 0
    Regex("```([\\w+#-]*)\\n?([\\s\\S]*?)```").findAll(t).forEach { m ->
        if (m.range.first > last) out += Block(false, t.substring(last, m.range.first).trim())
        out += Block(true, m.groupValues[2].trimEnd(), m.groupValues[1])
        last = m.range.last + 1
    }
    if (last < t.length) out += Block(false, t.substring(last).trim())
    return out.filter { it.text.isNotEmpty() }
}

fun md(t: String): AnnotatedString = buildAnnotatedString {
    var last = 0
    Regex("\\*\\*(.+?)\\*\\*").findAll(t).forEach { m ->
        append(t.substring(last, m.range.first))
        pushStyle(SpanStyle(fontWeight = FontWeight.Bold))
        append(m.groupValues[1])
        pop()
        last = m.range.last + 1
    }
    append(t.substring(last))
}

private val KEYWORDS = setOf(
    "fun", "val", "var", "class", "def", "import", "from", "return", "if", "else",
    "for", "while", "public", "private", "static", "void", "int", "String",
    "function", "const", "let", "new", "try", "catch", "when", "object",
    "interface", "package", "in", "is", "null", "true", "false", "None",
    "True", "False", "self", "this", "async", "await", "elif", "with", "as",
    "override", "data", "extends", "final"
)

private val HASH_COMMENT = setOf("python", "py", "bash", "sh", "shell", "yaml", "yml", "ruby")

fun highlight(code: String, lang: String): AnnotatedString = buildAnnotatedString {
    val re = Regex(
        "(//.*|#.*|/\\*[\\s\\S]*?\\*/|<!--[\\s\\S]*?-->)|(\"(?:\\\\.|[^\"\\\\])*\"|'(?:\\\\.|[^'\\\\])*')|(\\b\\d+(?:\\.\\d+)?\\b)|(\\b[A-Za-z_][A-Za-z0-9_]*\\b)"
    )
    var last = 0
    for (m in re.findAll(code)) {
        append(code.substring(last, m.range.first))
        last = m.range.last + 1
        val txt = m.value
        when {
            m.groups[1] != null ->
                if (txt.startsWith("#") && lang.lowercase() !in HASH_COMMENT) append(txt)
                else withStyle(SpanStyle(color = Color(0xFF6B7280))) { append(txt) }
            m.groups[2] != null ->
                withStyle(SpanStyle(color = Color(0xFF86EFAC))) { append(txt) }
            m.groups[3] != null ->
                withStyle(SpanStyle(color = Color(0xFFFBBF24))) { append(txt) }
            txt in KEYWORDS ->
                withStyle(SpanStyle(color = Color(0xFFC4B5FD), fontWeight = FontWeight.Bold)) { append(txt) }
            else -> append(txt)
        }
    }
    append(code.substring(last))
}

fun saveCode(ctx: Context, code: String, lang: String): Boolean = try {
    val ext = when (lang.lowercase()) {
        "kotlin", "kt" -> "kt"
        "java" -> "java"
        "python", "py" -> "py"
        "javascript", "js" -> "js"
        "html" -> "html"
        "css" -> "css"
        "bash", "sh", "shell" -> "sh"
        "xml" -> "xml"
        "json" -> "json"
        else -> "txt"
    }
    val v = ContentValues().apply {
        put(MediaStore.Downloads.DISPLAY_NAME, "yesmin_${System.currentTimeMillis()}.$ext")
        put(MediaStore.Downloads.MIME_TYPE, "text/plain")
        put(MediaStore.Downloads.RELATIVE_PATH, "Download/YESMIN")
    }
    val uri = ctx.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v)!!
    ctx.contentResolver.openOutputStream(uri)!!.use {
        it.write(code.toByteArray())
    }
    true
} catch (e: Exception) {
    false
}

@Composable
fun CodeBlock(lang: String, code: String) {
    val ctx = LocalContext.current
    val clip = LocalClipboardManager.current
    Column(
        Modifier.fillMaxWidth().padding(vertical = 6.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF0A0A12))
            .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(12.dp))
    ) {
        Row(
            Modifier.fillMaxWidth()
                .background(Color.White.copy(alpha = 0.06f))
                .padding(start = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                lang.ifBlank { "code" },
                color = Color(0xFF94A3B8),
                fontSize = 12.sp,
                modifier = Modifier.weight(1f)
            )
            IconButton(
                onClick = {
                    clip.setText(AnnotatedString(code))
                    Toast.makeText(ctx, "Code copied", Toast.LENGTH_SHORT).show()
                },
                Modifier.size(36.dp)
            ) {
                Icon(Icons.Default.ContentCopy, "Copy code", Modifier.size(18.dp))
            }
            IconButton(
                onClick = {
                    Toast.makeText(
                        ctx,
                        if (saveCode(ctx, code, lang)) "Saved to Downloads/YESMIN" else "Couldn't save file",
                        Toast.LENGTH_SHORT
                    ).show()
                },
                Modifier.size(36.dp)
            ) {
                Icon(Icons.Default.Save, "Save code file", Modifier.size(18.dp))
            }
            IconButton(
                onClick = {
                    ctx.startActivity(
                        Intent.createChooser(
                            Intent(Intent.ACTION_SEND).setType("text/plain")
                                .putExtra(Intent.EXTRA_TEXT, code),
                            "Export code"
                        )
                    )
                },
                Modifier.size(36.dp)
            ) {
                Icon(Icons.Default.Share, "Share code", Modifier.size(18.dp))
            }
        }
        SelectionContainer {
            Text(
                highlight(code, lang),
                color = Color(0xFFE5E7EB),
                fontFamily = FontFamily.Monospace,
                fontSize = 12.5.sp,
                lineHeight = 18.sp,
                modifier = Modifier.horizontalScroll(rememberScrollState()).padding(10.dp)
            )
        }
    }
}

@Composable
fun MessageBubble(m: ChatMessage, onSpeak: (String) -> Unit) {
    val user = m.role == "user"
    val primary = MaterialTheme.colorScheme.primary
    val shape = RoundedCornerShape(18.dp)
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = if (user) Arrangement.End else Arrangement.Start
    ) {
        Column(
            Modifier.widthIn(max = 330.dp).clip(shape)
                .background(
                    if (user)
                        Brush.linearGradient(listOf(primary.copy(alpha = 0.55f), NeonBlue.copy(alpha = 0.45f)))
                    else
                        Brush.linearGradient(listOf(Color.White.copy(alpha = 0.09f), Color.White.copy(alpha = 0.04f))),
                    shape
                )
                .border(1.dp, Color.White.copy(alpha = 0.12f), shape)
                .padding(12.dp)
        ) {
            parseBlocks(m.text).forEach { b ->
                if (b.code) CodeBlock(b.lang, b.text)
                else SelectionContainer {
                    Text(md(b.text), color = Color.White, fontSize = 15.sp, lineHeight = 21.sp)
                }
            }
            if (!user) {
                IconButton(
                    onClick = { onSpeak(m.text) },
                    Modifier.size(28.dp).align(Alignment.End)
                ) {
                    Icon(
                        Icons.Default.VolumeUp,
                        "Read aloud",
                        Modifier.size(16.dp),
                        tint = Color.White.copy(alpha = 0.6f)
                    )
                }
            }
        }
    }
}

@Composable
fun Pill(text: String, color: Color = MaterialTheme.colorScheme.primary) {
    Text(
        text,
        color = Color.White,
        fontSize = 12.sp,
        modifier = Modifier.clip(RoundedCornerShape(50))
            .background(color.copy(alpha = 0.30f))
            .border(1.dp, color.copy(alpha = 0.6f), RoundedCornerShape(50))
            .padding(horizontal = 12.dp, vertical = 5.dp)
    )
}

@Composable
fun SubScreen(
    title: String,
    onBack: () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(Modifier.fillMaxSize().statusBarsPadding().padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.Default.ArrowBack, "Back")
            }
            Text(title, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(8.dp))
        content()
    }
}
