package com.example.ziya

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.SoundPool
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.security.MessageDigest
import java.util.Locale

enum class VoiceEffect { Correct, CharacterComplete, Treasure }

/** Single-owner offline transport. All state and client callbacks are confined to main. */
class AndroidVoice(context: Context, private val notify: (String) -> Unit) {
    private val appContext = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private val speechAttributes = AudioAttributes.Builder()
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .setUsage(AudioAttributes.USAGE_MEDIA).build()
    private var closed = false
    private var serial = 0L
    private class Request(val id: Long, val text: String, val completion: ((Boolean) -> Unit)?)
    private var request: Request? = null
    private var watchdog: Runnable? = null
    private var media: MediaPlayer? = null
    private var tts: TextToSpeech? = null
    private var ttsState = 0 // 0 uninitialized, 1 initializing, 2 offline Mandarin ready, 3 unavailable
    private var initWatchdog: Runnable? = null
    private var ttsGeneration = 0L
    private var ttsRetryAt = 0L
    private var waitingForTts = false
    private var utterance: String? = null
    private var pool: SoundPool? = null
    private val sounds = mutableMapOf<VoiceEffect, Int>()
    private val loaded = mutableSetOf<Int>()
    private var pendingEffect: Int? = null
    private var effectWatchdog: Runnable? = null
    private var stream = 0

    private fun onMain(action: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) action() else main.post { action() }
    }

    /** Replaces ALL previous audio, even when muted. Canceled requests never complete. */
    fun speak(text: String, enabled: Boolean, onFinished: ((Boolean) -> Unit)? = null) = onMain {
        cancelAudio()
        val next = Request(serial, text, onFinished)
        request = next
        when {
            closed -> finish(next, false)
            !enabled -> finish(next, false, "声音已关闭，点右上角的喇叭可以开启。")
            text.isBlank() -> finish(next, false)
            else -> playBundled(next)
        }
    }

    private fun current(r: Request) = !closed && request === r

    private fun arm(r: Request, delay: Long, action: () -> Unit) {
        clearWatchdog()
        watchdog = Runnable { if (current(r)) action() }.also { main.postDelayed(it, delay) }
    }

    private fun clearWatchdog() {
        watchdog?.let { main.removeCallbacks(it) }
        watchdog = null
    }

    private fun finish(r: Request, played: Boolean, message: String? = null) {
        if (request !== r) return
        val callback = r.completion
        request = null
        clearWatchdog()
        waitingForTts = false
        utterance = null
        releaseMedia()
        runCatching { tts?.stop() }
        // Clear state before invoking user code: callbacks may start a new request.
        if (callback != null) callback(played)
        else if (!played && message != null && !closed) notify(message)
    }

    private fun unavailable(r: Request) = finish(
        r, false, "中文语音暂时不可用，请家长检查系统离线中文语音设置。"
    )

    private fun playBundled(r: Request) {
        if (!current(r)) return
        waitingForTts = false
        utterance = null
        clearWatchdog()
        val digest = MessageDigest.getInstance("SHA-256").digest(r.text.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it.toInt() and 255) }
        val descriptor = runCatching { appContext.assets.openFd("voice/$digest.mp3") }.getOrNull()
        if (descriptor == null) {
            deviceFallback(r)
            return
        }
        try {
            val player = MediaPlayer()
            media = player
            player.setAudioAttributes(speechAttributes)
            descriptor.use { player.setDataSource(it.fileDescriptor, it.startOffset, it.length) }
            player.setOnPreparedListener {
                if (current(r) && media === player) {
                    runCatching {
                        player.start()
                        arm(r, (player.duration.toLong() + 2_000).coerceIn(3_000, 45_000)) {
                            deviceFallback(r)
                        }
                    }.onFailure { deviceFallback(r) }
                }
            }
            player.setOnCompletionListener {
                if (current(r) && media === player) finish(r, true)
            }
            player.setOnErrorListener { _, _, _ ->
                if (current(r) && media === player) deviceFallback(r)
                true
            }
            arm(r, 3_000) { deviceFallback(r) }
            player.prepareAsync()
        } catch (_: Exception) {
            runCatching { descriptor.close() }
            deviceFallback(r)
        }
    }

    private fun deviceFallback(r: Request) {
        if (!current(r)) return
        releaseMedia()
        clearWatchdog()
        waitingForTts = true
        when (ttsState) {
            0 -> initializeTts()
            2 -> speakDevice(r)
            3 -> if (SystemClock.uptimeMillis() >= ttsRetryAt) initializeTts() else unavailable(r)
        }
        // The engine's init watchdog also covers requests joining an in-flight initialization.
    }

    private fun initializeTts() {
        ttsState = 1
        val generation = ++ttsGeneration
        initWatchdog = Runnable { if (ttsState == 1 && ttsGeneration == generation) failTts() }
            .also { main.postDelayed(it, 4_000) }
        try {
            tts = TextToSpeech(appContext) { status ->
                // Always post, including if the constructor calls back synchronously.
                main.post {
                    if (!closed && ttsState == 1 && ttsGeneration == generation) {
                        val ok = runCatching {
                            val engine = tts ?: error("No TTS engine")
                            check(status == TextToSpeech.SUCCESS)
                            val voice = engine.voices.orEmpty().filter {
                                val locale = it.locale
                                locale.language == Locale.CHINESE.language &&
                                    (locale.country in setOf("CN", "SG", "") || locale.script == "Hans") &&
                                    !it.isNetworkConnectionRequired &&
                                    TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in it.features.orEmpty()
                            }.sortedWith(compareByDescending<android.speech.tts.Voice> {
                                it.locale.country == "CN"
                            }.thenByDescending { it.quality }).firstOrNull() ?: error("No offline Mandarin")
                            check(engine.setVoice(voice) == TextToSpeech.SUCCESS)
                            engine.setAudioAttributes(speechAttributes)
                            engine.setSpeechRate(0.9f)
                            engine.setPitch(1f)
                            engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                                override fun onStart(utteranceId: String?) { main.post {
                                    matchingUtterance(utteranceId)?.let { r ->
                                        arm(r, 45_000) { timeoutTts(r) }
                                    }
                                } }
                                override fun onDone(utteranceId: String?) { main.post {
                                    matchingUtterance(utteranceId)?.let { finish(it, true) }
                                } }
                                @Deprecated("Legacy engine callback")
                                override fun onError(utteranceId: String?) { main.post {
                                    matchingUtterance(utteranceId)?.let { failDevice(it) }
                                } }
                                override fun onError(utteranceId: String?, errorCode: Int) = onError(utteranceId)
                                override fun onStop(utteranceId: String?, interrupted: Boolean) { main.post {
                                    matchingUtterance(utteranceId)?.let { failDevice(it) }
                                } }
                            })
                        }.isSuccess
                        initWatchdog?.let { main.removeCallbacks(it) }
                        initWatchdog = null
                        if (ok) {
                            ttsState = 2
                            request?.takeIf { waitingForTts }?.let { speakDevice(it) }
                        } else failTts()
                    }
                }
            }
        } catch (_: Exception) { failTts() }
    }

    private fun matchingUtterance(id: String?): Request? =
        request?.takeIf { current(it) && id != null && id == utterance }

    private fun failTts() {
        val waiting = request?.takeIf { waitingForTts }
        ttsState = 3
        ttsGeneration++ // reject callbacks from a timed-out or failed engine
        ttsRetryAt = SystemClock.uptimeMillis() + 30_000
        initWatchdog?.let { main.removeCallbacks(it) }
        initWatchdog = null
        runCatching { tts?.shutdown() }
        tts = null
        waiting?.let { unavailable(it) }
    }

    private fun timeoutTts(r: Request) {
        failDevice(r)
    }

    private fun failDevice(r: Request) {
        if (!current(r)) return
        ttsState = 3
        ttsGeneration++
        ttsRetryAt = SystemClock.uptimeMillis() + 30_000
        initWatchdog?.let { main.removeCallbacks(it) }
        initWatchdog = null
        waitingForTts = false
        utterance = null
        runCatching { tts?.stop() }
        runCatching { tts?.shutdown() }
        tts = null
        unavailable(r)
    }

    private fun speakDevice(r: Request) {
        if (!current(r)) return
        waitingForTts = false
        val id = "ziya-${r.id}"
        utterance = id
        arm(r, 4_000) { timeoutTts(r) } // engine must actually start, not merely accept a queue item
        val result = runCatching { tts?.speak(r.text, TextToSpeech.QUEUE_FLUSH, null, id) }.getOrNull()
        if (result != TextToSpeech.SUCCESS) failDevice(r)
    }

    /** Warms the shared async sample cache without playing or canceling any audio. */
    fun preloadCharacterComplete() = onMain {
        if (!closed) runCatching { loadEffect(VoiceEffect.CharacterComplete) }
    }

    private fun loadEffect(effect: VoiceEffect): Pair<SoundPool, Int> {
        val soundPool = pool ?: SoundPool.Builder().setMaxStreams(1).setAudioAttributes(
            AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
        ).build().also { created ->
            pool = created
            created.setOnLoadCompleteListener { source, sampleId, status -> main.post {
                if (!closed && pool === source) {
                    if (status == 0) loaded.add(sampleId)
                    else {
                        loaded.remove(sampleId)
                        sounds.entries.removeAll { it.value == sampleId }
                        runCatching { source.unload(sampleId) }
                    }
                    if (pendingEffect == sampleId) {
                        clearPendingEffect()
                        if (status == 0) playEffect(source, sampleId)
                    }
                }
            } }
        }
        val sample = sounds.getOrPut(effect) {
            val name = when (effect) {
                VoiceEffect.Correct -> "correct"
                VoiceEffect.CharacterComplete -> "character_complete"
                VoiceEffect.Treasure -> "treasure"
            }
            appContext.assets.openFd("audio-effects/$name.wav").use { soundPool.load(it, 1) }
        }
        if (sample == 0) sounds.remove(effect)
        return soundPool to sample
    }

    fun chime(enabled: Boolean, effect: VoiceEffect = VoiceEffect.Correct) = onMain {
        cancelAudio()
        if (!enabled || closed) return@onMain
        runCatching {
            val (soundPool, sample) = loadEffect(effect)
            if (sample == 0) return@runCatching
            if (sample in loaded) playEffect(soundPool, sample)
            else {
                pendingEffect = sample
                effectWatchdog = Runnable { clearPendingEffect() }
                    .also { main.postDelayed(it, 2_000) }
            }
        }.onFailure { clearPendingEffect() }
    }

    private fun playEffect(source: SoundPool, sample: Int) {
        stream = source.play(sample, 0.55f, 0.55f, 1, 0, 1f)
    }

    /** Cancels speech without interrupting pending or playing effects. */
    fun stopSpeech() = onMain { cancelSpeech() }

    fun stop() = onMain { cancelAudio() }

    private fun cancelSpeech() {
        serial++
        request = null // invalidate before stop() can deliver engine callbacks
        waitingForTts = false
        utterance = null
        clearWatchdog()
        releaseMedia()
        runCatching { tts?.stop() }
    }

    private fun clearPendingEffect() {
        pendingEffect = null
        effectWatchdog?.let { main.removeCallbacks(it) }
        effectWatchdog = null
    }

    private fun cancelAudio() {
        cancelSpeech()
        clearPendingEffect()
        if (stream != 0) runCatching { pool?.stop(stream) }
        stream = 0
    }

    private fun releaseMedia() {
        val player = media
        media = null
        if (player != null) {
            runCatching {
                player.setOnPreparedListener(null)
                player.setOnCompletionListener(null)
                player.setOnErrorListener(null)
            }
            runCatching { player.release() }
        }
    }

    fun close() = onMain {
        closed = true
        cancelAudio()
        initWatchdog?.let { main.removeCallbacks(it) }
        initWatchdog = null
        ttsState = 3
        runCatching { tts?.shutdown() }
        tts = null
        runCatching { pool?.release() }
        pool = null
        sounds.clear()
        loaded.clear()
    }
}
