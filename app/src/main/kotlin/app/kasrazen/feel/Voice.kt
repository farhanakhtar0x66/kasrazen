package app.kasrazen.feel

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import java.util.Locale

/**
 * The voice coach: reads an exercise's form out loud with the phone's own text-to-speech engine
 * (works offline once the system voice is installed). Started on first use, so it costs nothing
 * for people who never tap it.
 */
class Voice(context: Context) {
    private val app = context.applicationContext
    private var tts: TextToSpeech? = null
    private var ready = false
    private var pending: List<String>? = null

    /** Whether new exercises in a session are explained without being asked. */
    var auto by mutableStateOf(false)
    /** Id of what's being read right now (for the speaker button's state), or null. */
    var speaking by mutableStateOf<String?>(null)
        private set
    /** Index of the line being read. */
    var line by mutableStateOf(-1)
        private set
    /** False if the phone has no usable voice. */
    var available by mutableStateOf(true)
        private set

    /** How often starting the voice has failed. Goes up each time, so every failure is noticed. */
    var failures by mutableStateOf(0)
        private set

    private fun engine(): TextToSpeech = tts ?: TextToSpeech(app) { status ->
        ready = status == TextToSpeech.SUCCESS
        // With no speech engine on the phone this comes back at once, before the constructor has returned.
        if (!ready) { available = false; failures++; speaking = null; pending = null; return@TextToSpeech }
        val t = tts ?: return@TextToSpeech
        if (ready) {
            val lang = t.setLanguage(Locale.getDefault()).let { if (it < 0) t.setLanguage(Locale.UK) else it }
            ready = lang >= 0
            t.setSpeechRate(0.95f)
        }
        available = ready
        if (!ready) failures++
        if (!ready) speaking = null
        pending?.let { p -> pending = null; if (ready) queue(p) }
    }.also { t ->
        tts = t
        t.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String) { line = id.substringAfterLast('#').toIntOrNull() ?: -1 }
            override fun onDone(id: String) { if (id.endsWith("#last")) { speaking = null; line = -1 } }
            @Deprecated("old API") override fun onError(id: String) { speaking = null; line = -1 }
        })
    }

    private var key: String? = null

    /** Reads [lines] for [id], replacing whatever was being read. Tapping again for the same id stops. */
    fun toggle(id: String, lines: List<String>) {
        if (speaking == id) { stop(); return }
        say(id, lines)
    }

    fun say(id: String, lines: List<String>) {
        // Failed before: try afresh, a voice may have been installed since.
        if (!available) { tts?.shutdown(); tts = null; ready = false; available = true }
        key = id
        speaking = id
        val t = engine()
        if (!ready) { pending = lines; return }
        queue(lines)
    }

    private fun queue(lines: List<String>) {
        val t = tts ?: return
        val id = key ?: return
        lines.forEachIndexed { i, s ->
            val uid = if (i == lines.lastIndex) "$id#last" else "$id#$i"
            t.speak(s, if (i == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD, null, uid)
            if (i < lines.lastIndex) t.playSilentUtterance(250, TextToSpeech.QUEUE_ADD, "$id#gap$i")
        }
    }

    fun stop() {
        pending = null
        tts?.stop()
        speaking = null
        line = -1
    }
}

val LocalVoice = staticCompositionLocalOf<Voice?> { null }
val voice: Voice? @Composable get() = LocalVoice.current
