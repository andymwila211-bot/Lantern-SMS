package com.lantern.sms.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.SoundPool
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import com.lantern.sms.R
import com.lantern.sms.data.local.AppPreferences
import com.lantern.sms.diagnostics.CrashReporter

/**
 * SoundPool + VibrationEffect tactile feedback engine using tiny (<25 KB) real PCM WAV files.
 * Respects system silent/vibrate modes, DND, and owner mute/volume settings.
 * Hardened so missing audio/vibrator services or WAV decode errors never crash launch.
 */
class LanternFeedback(
    private val context: Context,
    private val preferences: AppPreferences
) {
    private val audioManager: AudioManager? = runCatching {
        context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    }.onFailure { err ->
        CrashReporter.recordWarning("Audio", "AudioManager unavailable", err)
    }.getOrNull()

    private val soundPool: SoundPool?
    private val chimeId: Int
    private val tickId: Int
    private val latchId: Int
    private val humId: Int
    private var humStreamId: Int = 0

    init {
        val pool = runCatching {
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            SoundPool.Builder()
                .setMaxStreams(4)
                .setAudioAttributes(attrs)
                .build()
        }.onFailure { err ->
            CrashReporter.recordWarning("Audio", "SoundPool initialization failed; sound disabled", err)
        }.getOrNull()

        soundPool = pool
        chimeId = if (pool != null) runCatching { pool.load(context, R.raw.chime_base, 1) }.getOrDefault(0) else 0
        tickId = if (pool != null) runCatching { pool.load(context, R.raw.tick_settle, 1) }.getOrDefault(0) else 0
        latchId = if (pool != null) runCatching { pool.load(context, R.raw.latch_click, 1) }.getOrDefault(0) else 0
        humId = if (pool != null) runCatching { pool.load(context, R.raw.lamp_hum, 1) }.getOrDefault(0) else 0
    }

    private fun canPlaySound(): Boolean {
        if (soundPool == null) return false
        val prefs = preferences.state.value
        if (!prefs.soundEnabled || prefs.soundVolume <= 0.01f) return false
        val mode = runCatching { audioManager?.ringerMode }.getOrNull()
        return mode == AudioManager.RINGER_MODE_NORMAL
    }

    fun playIncomingChime(lampColorArgb: Int) {
        val pool = soundPool ?: return
        if (!canPlaySound() || chimeId == 0) return
        val vol = preferences.state.value.soundVolume * 0.85f
        val hsv = FloatArray(3)
        android.graphics.Color.colorToHSV(lampColorArgb, hsv)
        val rate = 0.85f + (hsv[0] / 360f) * 0.40f
        runCatching { pool.play(chimeId, vol, vol, 1, 0, rate) }
    }

    fun playBubbleSettle() {
        val pool = soundPool
        if (pool != null && canPlaySound() && tickId != 0) {
            val vol = preferences.state.value.soundVolume * 0.35f
            runCatching { pool.play(tickId, vol, vol, 0, 0, 1f) }
        }
        hapticTick()
    }

    fun playLatchClick(locked: Boolean) {
        val pool = soundPool
        if (pool != null && canPlaySound() && latchId != 0) {
            val vol = preferences.state.value.soundVolume * 0.55f
            val rate = if (locked) 1.0f else 1.18f
            runCatching { pool.play(latchId, vol, vol, 1, 0, rate) }
        }
        hapticTick()
    }

    fun updateDragHum(speedPxPerSec: Float, active: Boolean) {
        val pool = soundPool ?: return
        if (!active || !canPlaySound() || humId == 0) {
            stopDragHum()
            return
        }
        val baseVol = preferences.state.value.soundVolume * 0.18f
        val rate = (0.92f + (speedPxPerSec / 3500f).coerceIn(0f, 0.32f))
        if (humStreamId == 0) {
            humStreamId = runCatching { pool.play(humId, baseVol, baseVol, 0, -1, rate) }
                .getOrDefault(0)
        } else {
            runCatching { pool.setRate(humStreamId, rate) }
        }
    }

    fun stopDragHum() {
        val pool = soundPool ?: return
        if (humStreamId != 0) {
            runCatching { pool.stop(humStreamId) }
            humStreamId = 0
        }
    }

    fun hapticTick() {
        if (!preferences.state.value.hapticsEnabled) return
        val vib = vibrator() ?: return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                vib.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK))
            } else {
                vib.vibrate(VibrationEffect.createOneShot(14L, 90))
            }
        }
    }

    fun hapticSend() {
        if (!preferences.state.value.hapticsEnabled) return
        val vib = vibrator() ?: return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                vib.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK))
            } else {
                vib.vibrate(VibrationEffect.createOneShot(26L, 150))
            }
        }
    }

    fun hapticSnap() {
        if (!preferences.state.value.hapticsEnabled) return
        val vib = vibrator() ?: return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                vib.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_HEAVY_CLICK))
            } else {
                vib.vibrate(VibrationEffect.createOneShot(18L, 120))
            }
        }
    }

    private fun vibrator(): Vibrator? {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                context.getSystemService(VibratorManager::class.java)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
        }.getOrNull()
    }

    fun release() {
        stopDragHum()
        runCatching { soundPool?.release() }
    }
}
