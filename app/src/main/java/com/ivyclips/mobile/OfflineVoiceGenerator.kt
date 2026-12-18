package com.ivyclips.mobile

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import java.io.File
import java.util.Locale
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/**
 * Produces a local voice-over using an installed, explicitly offline Android TTS voice.
 * It refuses network-required voices instead of silently using online speech.
 */
class OfflineVoiceGenerator(private val context: Context) {
    fun synthesizeBritishEnglish(script: String, output: File): File {
        require(script.isNotBlank()) { "Paste your narration first." }
        val ready = CountDownLatch(1)
        val completed = CountDownLatch(1)
        val failure = AtomicReference<String?>(null)
        val engineRef = AtomicReference<TextToSpeech?>(null)
        val initStatus = AtomicReference<Int?>(null)
        val utteranceId = "ivy-" + UUID.randomUUID().toString()

        val engine = TextToSpeech(context) { status ->
            initStatus.set(status)
            ready.countDown()
        }
        engineRef.set(engine)

        try {
            if (!ready.await(30, TimeUnit.SECONDS)) {
                throw IllegalStateException("Android speech engine did not initialize in time.")
            }
            if (initStatus.get() != TextToSpeech.SUCCESS) {
                throw IllegalStateException("Android speech engine initialization failed.")
            }

            val voices = engine.voices ?: emptySet<Voice>()
            val offlineBritish = voices
                .filter { it.locale.language == "en" && it.locale.country.equals("GB", true) }
                .filter { !it.isNetworkConnectionRequired }
                .sortedBy { it.name }
                .firstOrNull()
                ?: throw IllegalStateException(
                    "No offline British-English voice is installed. Install an offline English (UK) voice in Android Text-to-Speech settings, then try again."
                )

            val languageResult = engine.setLanguage(Locale.UK)
            if (languageResult == TextToSpeech.LANG_MISSING_DATA ||
                languageResult == TextToSpeech.LANG_NOT_SUPPORTED) {
                throw IllegalStateException("The installed speech engine does not support English (UK).")
            }
            engine.voice = offlineBritish
            engine.setSpeechRate(1.0f)
            engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(id: String?) {}
                override fun onDone(id: String?) { if (id == utteranceId) completed.countDown() }
                @Deprecated("Deprecated in Java")
                override fun onError(id: String?) {
                    if (id == utteranceId) {
                        failure.set("Android could not synthesize the narration.")
                        completed.countDown()
                    }
                }
                override fun onError(id: String?, errorCode: Int) {
                    if (id == utteranceId) {
                        failure.set("Android speech synthesis failed (code $errorCode).")
                        completed.countDown()
                    }
                }
            })

            output.parentFile?.mkdirs()
            if (output.exists()) output.delete()
            val params = android.os.Bundle()
            params.putString(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID, utteranceId)
            val result = engine.synthesizeToFile(script, params, output, utteranceId)
            if (result != TextToSpeech.SUCCESS) {
                throw IllegalStateException("Android rejected the offline voice-over request.")
            }
            if (!completed.await(5, TimeUnit.MINUTES)) {
                throw IllegalStateException("Voice-over generation timed out.")
            }
            failure.get()?.let { throw IllegalStateException(it) }
            if (!output.exists() || output.length() == 0L) {
                throw IllegalStateException("The speech engine returned an empty audio file.")
            }
            return output
        } finally {
            engineRef.getAndSet(null)?.shutdown()
        }
    }
}
