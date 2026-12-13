package com.yesmin.ai.device

import android.content.ContentValues
import android.provider.MediaStore
import com.yesmin.ai.YesminApp
import com.yesmin.ai.ai.toJpeg
import com.yesmin.ai.data.AppSettings
import com.yesmin.ai.data.Note

data class CmdResult(val reply: String, val saved: Boolean = false)

/** Local rule-based commands (Hindi/English/Hinglish). Anything not matched falls through to Gemini. */
class CommandRouter(private val app: YesminApp) {
    private val d get() = app.device

    suspend fun handle(raw: String, s: AppSettings): CmdResult? {
        val nick = s.nickname.ifBlank { "jaan" }
        var t = raw.lowercase().replace(Regex("[,.!?।]"), " ").replace(Regex("\\s+"), " ").trim()
        t = t.replace(Regex("^(hey |hi |ok |okay |hello )?(yesmin|yasmin|yes min|yasmeen)\\b"), "")
            .replace(Regex("\\b(please|plz|zara)\\b"), "").replace(Regex("\\s+"), " ").trim()
        if (t.isEmpty()) return null
        fun ok(r: String) = CmdResult(r)
        val svc = YesminAccessibilityService.instance
        val needA11y = ok("Mujhe pehle Accessibility permission chahiye $nick. Settings → Permissions mein enable kar do.")

        // 0. user-defined voice commands
        app.db.commands().all().firstOrNull { it.phrase.isNotBlank() && t.contains(it.phrase.lowercase().trim()) }?.let { c ->
            return if (d.openTarget(c.target)) ok("Okay $nick, ${c.phrase}, done.") else ok("I couldn't run that custom command ($nick).")
        }
        // 1. reminders
        Regex("^remind me (?:in|after) (\\d+) ?(minutes?|mins?|hours?|hrs?) (?:to |about )?(.+)$").find(t)?.let { m ->
            val n = m.groupValues[1].toLong(); val unit = if (m.groupValues[2].startsWith("h")) 3_600_000L else 60_000L
            ReminderScheduler.create(app, m.groupValues[3], System.currentTimeMillis() + n * unit)
            return ok("Done $nick, I'll remind you in $n ${m.groupValues[2]}: ${m.groupValues[3]}.")
        }
        Regex("^(\\d+) ?(minute|minutes|min|mins|ghanta|ghante|hour|hours) (?:baad|bad|mein|me) (?:mujhe )?yaad (?:dilana|dila do|dilao|dena)(?: ki)? ?(.*)$").find(t)?.let { m ->
            val n = m.groupValues[1].toLong(); val unit = if (m.groupValues[2].startsWith("h") || m.groupValues[2].startsWith("g")) 3_600_000L else 60_000L
            val what = m.groupValues[3].ifBlank { "Reminder" }
            ReminderScheduler.create(app, what, System.currentTimeMillis() + n * unit)
            return ok("Theek hai $nick, main $n ${m.groupValues[2]} baad yaad dila dungi: $what.")
        }
        // 2. notes
        Regex("^(?:take a note|note down|make a note|note|likh lo|likh do|note kar lo)(?: that| ki)? (.+)$").find(t)?.let { m ->
            app.db.notes().insert(Note(title = m.groupValues[1].take(40), body = m.groupValues[1]))
            return ok("Noted, $nick. Saved in your notes.")
        }
        // 3. flashlight
        if (Regex("\\b(flash ?light|torch)\\b").containsMatchIn(t)) {
            val off = Regex("\\b(off|band|bujha|bujhao|stop)\\b").containsMatchIn(t)
            val on = Regex("\\b(on|chalu|jala|jalao|start)\\b").containsMatchIn(t)
            val r = d.flashlight(if (off) false else if (on) true else null)
            return ok(when (r) { true -> "Flashlight on, $nick."; false -> "Flashlight off."; null -> "I couldn't reach the flashlight on this phone." })
        }
        // 4. volume / brightness
        val num = Regex("(\\d{1,3})").find(t)?.groupValues?.get(1)?.toInt()
        val up = Regex("\\b(up|increase|badha|badhao|zyada|louder|raise|brighter)\\b").containsMatchIn(t)
        val down = Regex("\\b(down|decrease|kam|ghata|ghatao|lower|softer|dim)\\b").containsMatchIn(t)
        if (Regex("\\b(volume|awaz|awaaz|sound)\\b").containsMatchIn(t)) {
            val a = when { Regex("\\b(mute|silent)\\b").containsMatchIn(t) -> "mute"; Regex("\\b(max|full)\\b").containsMatchIn(t) -> "max"; up -> "up"; down -> "down"; else -> "" }
            return ok("Volume is now ${d.volume(a, if (a.isEmpty()) num else null)}%, $nick.")
        }
        if (Regex("\\b(brightness|roshni)\\b").containsMatchIn(t)) {
            val a = when { Regex("\\b(max|full)\\b").containsMatchIn(t) -> "max"; up -> "up"; down -> "down"; else -> "" }
            val r = d.brightness(a, if (a.isEmpty()) num else null)
            return ok(if (r == null) "Brightness ke liye 'Modify system settings' allow karna padega. Maine settings khol di hain, $nick." else "Brightness set to $r%.")
        }
        // 5. accessibility navigation
        if (Regex("^(go )?back$|^peeche jao$|^wapas jao$").matches(t)) { val sv = svc ?: return needA11y; sv.back(); return ok("Done, $nick.") }
        if (Regex("^(go )?home$|^home screen( par)?( jao)?$|^ghar jao$").matches(t)) { val sv = svc ?: return needA11y; sv.home(); return ok("Home screen par aa gayi, $nick.") }
        if (Regex("^(recent apps|recents|show recent apps)$").matches(t)) { val sv = svc ?: return needA11y; sv.recents(); return ok("Here are your recent apps.") }
        if (Regex("^scroll (down|neeche)").containsMatchIn(t)) { val sv = svc ?: return needA11y; return ok(if (sv.scroll(true)) "Scrolling down." else "I couldn't find anything to scroll here.") }
        if (Regex("^scroll (up|upar)").containsMatchIn(t)) { val sv = svc ?: return needA11y; return ok(if (sv.scroll(false)) "Scrolling up." else "I couldn't find anything to scroll here.") }
        Regex("^tap (?:at )?(\\d+)[ ,]+(\\d+)$").find(t)?.let { m ->
            val sv = svc ?: return needA11y; sv.tap(m.groupValues[1].toFloat(), m.groupValues[2].toFloat()); return ok("Tapped.")
        }
        Regex("^(?:tap|click|press|dabao) (?:on )?(.+)$").find(t)?.let { m ->
            val sv = svc ?: return needA11y
            return ok(if (sv.clickText(m.groupValues[1])) "Clicked '${m.groupValues[1]}'." else "I couldn't find '${m.groupValues[1]}' on this screen.")
        }
        if (Regex("selected text|selected text padho").containsMatchIn(t)) {
            val sv = svc ?: return needA11y
            return ok(sv.selectedText()?.let { "Selected text: $it" } ?: "I don't see any selected text in the current app.")
        }
        if (Regex("\\bscreenshot\\b").containsMatchIn(t) && Regex("\\b(take|le|lo|lena|capture)\\b|^screenshot$").containsMatchIn(t)) {
            val sv = svc ?: return needA11y
            val bmp = sv.captureClean() ?: return ok("Screenshot failed on this screen.")
            val v = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, "yesmin_${System.currentTimeMillis()}.jpg")
                put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg"); put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/YESMIN")
            }
            val uri = app.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v)
            uri?.let { u -> app.contentResolver.openOutputStream(u)?.use { it.write(bmp.toJpeg(92, 4000)) } }
            return ok(if (uri != null) "Screenshot saved to Pictures/YESMIN, $nick." else "Couldn't save the screenshot.")
        }
        // 6. weather
        if (Regex("\\b(weather|mausam|temperature)\\b").containsMatchIn(t)) {
            val city = Regex("(?:weather|temperature)(?: report| today| now)?(?: in| at| of| for)? ([a-z ]+)$").find(t)?.groupValues?.get(1)
                ?.replace(Regex("\\b(today|now|like|kaisa|hai|tomorrow)\\b"), "")?.trim()
                ?: Regex("^([a-z ]+?) (?:ka|ki) (?:mausam|weather)").find(t)?.groupValues?.get(1)?.trim()
            return ok("Here you go, $nick. " + Weather.report(if (city.isNullOrBlank()) s.city else city))
        }
        // 7. calculator
        Regex("^(?:calculate|calc|compute|what is|what's|kitna hota hai|kitna hai) (.+)$").find(t)?.let { m ->
            val e = m.groupValues[1].replace(" plus ", "+").replace(" minus ", "-").replace(" times ", "*")
                .replace(" multiplied by ", "*").replace(" into ", "*").replace(" divided by ", "/").replace(" x ", "*")
            if (e.any { it.isDigit() }) Calc.eval(e)?.let { return ok("That's ${Calc.fmt(it)}, $nick.") }
        }
        // 8. play music
        val playQ = Regex("^(?:play|chalao|chala do|chala|bajao|baja do|laga do|lagao|sunao|suna do) (.+)$").find(t)?.groupValues?.get(1)
            ?: Regex("^(.+?) (?:play karo|chalao|chala do|bajao|baja do|laga do|lagao|sunao|suna do)$").find(t)?.groupValues?.get(1)
        if (playQ != null) {
            var q = playQ.replace(Regex(" (on youtube|youtube pe|youtube par|on yt)$"), "").trim()
            if (Regex("favou?rite|pasand|mera gana|mere gane|my song").containsMatchIn(q)) {
                if (s.favouriteMusic.isBlank()) return null   // let Gemini ask which singer/song
                q = s.favouriteMusic
            }
            d.youtube(q)
            return ok("Okay $nick, YouTube par '$q' search khol rahi hoon. Wahan se tap karke play kar lo.")
        }
        // 9. open app
        val openQ = Regex("^(?:open|launch|start|kholo|khol do|khol) (.+)$").find(t)?.groupValues?.get(1)
            ?: Regex("^(.+?) (?:kholo|khol do|open karo|open kar do|chalu karo|chalu kar do|kholna)$").find(t)?.groupValues?.get(1)
        if (openQ != null) return ok(if (d.launchApp(openQ)) "Okay $nick, opening $openQ." else "Mujhe '$openQ' app nahi mila, $nick.")
        return null
    }
}
