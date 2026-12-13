package com.yesmin.ai.ai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import com.yesmin.ai.YesminApp
import com.yesmin.ai.data.ChatMessage
import com.yesmin.ai.data.MemoryItem
import kotlinx.coroutines.flow.first
import java.io.ByteArrayOutputStream
import java.text.DateFormat
import java.util.Date

/** One place that builds the prompt (persona + memory + history), calls the provider, stores results. */
class Engine(private val app: YesminApp) {

    suspend fun chat(mode: String, text: String, attachments: List<Attachment> = emptyList(), display: String = text): String {
        val s = app.settingsRepo.flow.first()
        val provider = Providers.get(s.provider)
        val key = app.keys.get(provider.id)
        if (key.isBlank()) throw AiException("Add your ${provider.name} API key first: Settings → AI Brain.")

        val chat = app.db.chat()
        chat.insert(ChatMessage(mode = mode, role = "user", text = display))
        val mems = if (s.memoryEnabled) app.db.memory().all().map { it.text } else emptyList()
        // Memory OFF = stateless: only the current message is sent to the model.
        var hist = (if (s.memoryEnabled) chat.last(mode, 20).reversed() else chat.last(mode, 1)).dropWhile { it.role != "user" }

        var full = text
        if (mode == "planner") {
            val notes = app.db.notes().all().take(10).joinToString("\n") { "- ${it.title}: ${it.body.take(120)}" }
            val rem = app.db.reminders().upcoming(System.currentTimeMillis()).joinToString("\n") {
                "- ${DateFormat.getDateTimeInstance().format(Date(it.triggerAt))}: ${it.text}" }
            full += "\n\n[My notes]\n$notes\n[My upcoming reminders]\n$rem"
        }
        val turns = hist.mapIndexed { i, m -> AiTurn(m.role, if (i == hist.lastIndex) full else m.text) }
        val raw = provider.generate(key, s.model, AiRequest(Persona.system(mode, s, mems), turns, attachments, s.temperature, s.maxTokens, mode == "search"))

        val (clean, facts) = Persona.extractMemories(raw)
        if (s.memoryEnabled && facts.isNotEmpty()) {
            val existing = app.db.memory().all()
            facts.forEach { f -> if (existing.none { it.text.equals(f, true) }) app.db.memory().insert(MemoryItem(text = f)) }
        }
        val reply = clean.ifBlank { "Hmm, I couldn't come up with an answer. Try again or raise the response length in Settings." }
        chat.insert(ChatMessage(mode = mode, role = "model", text = reply))
        return reply
    }

    suspend fun saveLocal(mode: String, user: String, reply: String) {
        app.db.chat().insert(ChatMessage(mode = mode, role = "user", text = user))
        app.db.chat().insert(ChatMessage(mode = mode, role = "model", text = reply))
    }
}

object Attach {
    fun read(ctx: Context, uri: Uri): Pair<String, Attachment>? {
        val cr = ctx.contentResolver
        val mime = cr.getType(uri) ?: return null
        val name = cr.query(uri, null, null, null, null)?.use { c ->
            val i = c.getColumnIndex(OpenableColumns.DISPLAY_NAME); if (c.moveToFirst() && i >= 0) c.getString(i) else null
        } ?: "file"
        if (mime.startsWith("image/")) {
            val bmp = cr.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) } ?: return null
            return name to Attachment("image/jpeg", bmp.toJpeg())
        }
        val bytes = cr.openInputStream(uri)?.use { it.readBytes() } ?: return null
        if (bytes.size > 12_000_000) return null
        return name to Attachment(mime, bytes)
    }
}

fun Bitmap.toJpeg(quality: Int = 85, maxDim: Int = 1600): ByteArray {
    val scale = maxDim.toFloat() / maxOf(width, height)
    val b = if (scale < 1f) Bitmap.createScaledBitmap(this, (width * scale).toInt(), (height * scale).toInt(), true) else this
    return ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.JPEG, quality, it) }.toByteArray()
}
