package app.kasrazen.feel

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import app.kasrazen.R

/**
 * Game feel: haptics and sound, in one place so every component sounds and feels the same.
 * Haptics lead: each cue's buzz is traced from its sound (see [Scores]). Sounds play only when the
 * phone can't vibrate or haptics are off.
 */
class Feel(context: Context) {
    var hapticsOn = true
    var soundOn = true

    private val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= 31) {
        (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
    } else {
        @Suppress("DEPRECATION") context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }

    private val pool = SoundPool.Builder()
        .setMaxStreams(3)
        .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
        .build()
    private val ids = mapOf(
        Sound.TICK to pool.load(context, R.raw.kz_tick, 1),
        Sound.PRESS to pool.load(context, R.raw.kz_press, 1),
        Sound.CONFIRM to pool.load(context, R.raw.kz_confirm, 1),
        Sound.LEVEL_UP to pool.load(context, R.raw.kz_levelup, 1),
        Sound.REST_DONE to pool.load(context, R.raw.kz_rest_done, 1),
        Sound.GO to pool.load(context, R.raw.kz_go, 1),
    )

    enum class Sound { TICK, PRESS, CONFIRM, LEVEL_UP, REST_DONE, GO }

    /** True when the hand will feel it; sounds are only the fallback for phones that can't vibrate. */
    private val canBuzz: Boolean get() = hapticsOn && vibrator?.hasVibrator() == true

    fun play(s: Sound, volume: Float = 0.6f) {
        if (soundOn) ids[s]?.let { pool.play(it, volume, volume, 1, 0, 1f) }
    }

    /** Keycap down: a crisp click. */
    fun press() { if (canBuzz) crisp(PRIM_TICK, 0.7f, 12, 90) else play(Sound.PRESS, 0.45f) }

    /** Small step, e.g. stepper +1 or a hold tick. [intensity] 0..1. */
    fun tick(intensity: Float = 0.5f) { if (canBuzz) crisp(PRIM_LOW_TICK, intensity, 6, (40 + 160 * intensity).toInt()) }

    /** Countdown beat (3, 2, 1): firmer than a tick. */
    fun beat() { if (canBuzz) perform(Scores.press, 1f) else play(Sound.TICK, 0.7f) }

    /** Hold-to-confirm finished, set logged, target reached. */
    fun confirm() = cue(Scores.confirm, Sound.CONFIRM, 0.8f)

    /** Timer starts now. */
    fun go() = cue(Scores.go, Sound.GO, 0.9f)

    fun levelUp() = cue(Scores.levelup, Sound.LEVEL_UP, 0.8f)

    fun restDone() = cue(Scores.restDone, Sound.REST_DONE, 0.9f)

    fun release() = pool.release()

    // ---------------------------------------------------------------- internals

    private fun cue(score: Score, sound: Sound, volume: Float) {
        if (canBuzz) perform(score) else play(sound, volume)
    }

    /**
     * Plays a [Score] (the sound's loudness and pitch over time) on the motor. API 36 phones with
     * envelope support get intensity and sharpness; others an amplitude waveform; old motors on/off.
     */
    private fun perform(score: Score, gain: Float = 1f) {
        val v = vibrator ?: return
        val n = score.intensity.size
        if (n == 0) return
        if (Build.VERSION.SDK_INT >= 36 && v.areEnvelopeEffectsSupported()) {
            val info = v.envelopeEffectInfo
            val minMs = maxOf(score.frameMs.toLong(), info.minControlPointDurationMillis)
            val step = maxOf(1, (n + info.maxSize - 2) / (info.maxSize - 1)) // stay under the point limit
            val b = VibrationEffect.BasicEnvelopeBuilder().setInitialSharpness(score.sharpness[0])
            var i = 0
            while (i < n) {
                b.addControlPoint((score.intensity[i] * gain).coerceIn(0f, 1f), score.sharpness[i].coerceIn(0f, 1f), minMs * step)
                i += step
            }
            b.addControlPoint(0f, score.sharpness[n - 1], minMs)
            runCatching { v.vibrate(b.build()); return }
        }
        val timings = LongArray(n) { score.frameMs.toLong() }
        if (v.hasAmplitudeControl()) {
            val amps = IntArray(n) { (score.intensity[it] * gain * 255).toInt().coerceIn(0, 255) }
            v.vibrate(VibrationEffect.createWaveform(timings, amps, -1))
        } else {
            val amps = IntArray(n) { if (score.intensity[it] * gain > 0.35f) 255 else 0 }
            v.vibrate(VibrationEffect.createWaveform(timings, amps, -1))
        }
    }

    private fun crisp(prim: Int, scale: Float, fallbackMs: Long, fallbackAmp: Int) {
        val v = vibrator ?: return
        if (Build.VERSION.SDK_INT >= 31 && v.areAllPrimitivesSupported(prim)) {
            v.vibrate(VibrationEffect.startComposition().addPrimitive(prim, scale.coerceIn(0f, 1f)).compose())
        } else {
            v.vibrate(VibrationEffect.createOneShot(fallbackMs, fallbackAmp.coerceIn(1, 255)))
        }
    }

    private companion object {
        // Compile-time constants (inlined), so referencing them is safe on API 26.
        const val PRIM_TICK = VibrationEffect.Composition.PRIMITIVE_TICK
        const val PRIM_LOW_TICK = VibrationEffect.Composition.PRIMITIVE_LOW_TICK
    }
}

val LocalFeel = staticCompositionLocalOf<Feel?> { null }

/** The app's Feel, or null in previews. */
val feel: Feel? @Composable get() = LocalFeel.current
