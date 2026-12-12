package com.example.ziya

import android.media.MediaMetadataRetriever
import android.os.Looper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.security.MessageDigest
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Bundled Mandarin playback and request lifecycle checks, not subjective audibility checks. */
@RunWith(AndroidJUnit4::class)
class AndroidVoiceTest {
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private val text = "日"
    private fun main(action: () -> Unit) = instrumentation.runOnMainSync(action)
    private fun field(voice: AndroidVoice, name: String): Any? =
        AndroidVoice::class.java.getDeclaredField(name).apply { isAccessible = true }.get(voice)

    private fun clipDuration(): Long {
        val hash = MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it.toInt() and 255) }
        return context.assets.openFd("voice/$hash.mp3").use { fd ->
            val metadata = MediaMetadataRetriever()
            try {
                metadata.setDataSource(fd.fileDescriptor, fd.startOffset, fd.length)
                val duration = metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)!!.toLong()
                assertTrue("Bundled MP3 must have a real duration", duration > 0)
                duration
            } finally { metadata.release() }
        }
    }

    @Test
    fun bundledMandarinSpeechCompletesSuccessfullyOnMain() {
        clipDuration() // Verify that “日” has a playable bundled recording.
        val done = CountDownLatch(1)
        val results = mutableListOf<Boolean>()
        var callbackOnMain = false
        lateinit var voice: AndroidVoice
        main { voice = AndroidVoice(context) { fail("Unexpected transport notification: $it") } }
        try {
            main {
                assertNull("Initialization must not create device TTS", field(voice, "tts"))
                assertEquals(0, field(voice, "ttsState"))
                voice.speak(text, true) {
                    callbackOnMain = Looper.myLooper() == Looper.getMainLooper()
                    results.add(it)
                    done.countDown()
                }
                assertNotNull("Bundled speech request should remain active", field(voice, "request"))
                assertNotNull("Existing recording must use bundled playback", field(voice, "media"))
                assertNull("Bundled playback must not create device TTS", field(voice, "tts"))
                assertEquals(0, field(voice, "ttsState"))
            }
            assertTrue("Bundled speech timed out", done.await(60, TimeUnit.SECONDS))
            main {
                assertTrue(callbackOnMain)
                assertEquals(listOf(true), results)
                assertNull(field(voice, "tts"))
                assertEquals(0, field(voice, "ttsState"))
                assertNull(field(voice, "media"))
                assertNull(field(voice, "request"))
            }
        } finally { main { voice.close() } }
    }

    @Test
    fun immediateStop_suppressesCompletionDuringBundledSpeech() {
        clipDuration()
        val stale = CountDownLatch(1)
        lateinit var voice: AndroidVoice
        main { voice = AndroidVoice(context) { fail("Unexpected transport notification: $it") } }
        try {
            main {
                voice.speak(text, true) { stale.countDown() }
                assertNotNull(field(voice, "request"))
                voice.stop()
                assertNull(field(voice, "media"))
                assertNull(field(voice, "request"))
            }
            assertFalse("Stopped request delivered stale completion",
                stale.await(8, TimeUnit.SECONDS))
            main {
                assertEquals(1L, stale.count)
                assertNull(field(voice, "media"))
            }
        } finally { main { voice.close() } }
    }

    @Test
    fun mutedBundledSpeech_completesFalse_withoutCreatingAudioOutput() {
        clipDuration() // The input would otherwise select a real, playable packaged MP3.
        val done = CountDownLatch(1)
        val results = mutableListOf<Boolean>()
        var callbackOnMain = false
        lateinit var voice: AndroidVoice
        main { voice = AndroidVoice(context) { fail("Callback request must not notify: $it") } }
        try {
            main {
                voice.speak(text, false) {
                    callbackOnMain = Looper.myLooper() == Looper.getMainLooper()
                    results.add(it)
                    done.countDown()
                }
            }
            assertTrue(done.await(2, TimeUnit.SECONDS))
            main {
                assertTrue(callbackOnMain)
                assertEquals(listOf(false), results)
                // Observe the transport, not emulator speaker loudness or host audio routing.
                listOf("media", "tts", "pool", "request").forEach {
                    assertNull("Muted speech must not create $it", field(voice, it))
                }
            }
        } finally { main { voice.close() } }
    }
}
