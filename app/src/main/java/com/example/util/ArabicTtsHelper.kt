package com.example.util

import android.content.Context
import android.speech.tts.TextToSpeech
import java.util.Locale

/**
 * Safe Egyptian Arabic Text-to-Speech helper with graceful fallback toast callback
 * when the device has no Arabic voice or TTS engine available.
 */
class ArabicTtsHelper(context: Context) : TextToSpeech.OnInitListener {

    private var tts: TextToSpeech? = null
    private var isReady: Boolean = false
    private var arabicSupported: Boolean = false

    init {
        try {
            tts = TextToSpeech(context.applicationContext, this)
        } catch (_: Exception) {
            isReady = false
        }
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            val engine = tts ?: return
            val egLocale = Locale.Builder().setLanguage("ar").setRegion("EG").build()
            val egResult = engine.setLanguage(egLocale)
            if (egResult != TextToSpeech.LANG_MISSING_DATA && egResult != TextToSpeech.LANG_NOT_SUPPORTED) {
                arabicSupported = true
                isReady = true
                engine.setSpeechRate(0.95f)
                return
            }

            val arLocale = Locale.Builder().setLanguage("ar").build()
            val arResult = engine.setLanguage(arLocale)
            if (arResult != TextToSpeech.LANG_MISSING_DATA && arResult != TextToSpeech.LANG_NOT_SUPPORTED) {
                arabicSupported = true
                isReady = true
                engine.setSpeechRate(0.95f)
                return
            }

            arabicSupported = false
            isReady = false
        } else {
            isReady = false
            arabicSupported = false
        }
    }

    fun speak(text: String, onUnavailable: (String) -> Unit) {
        val engine = tts
        if (!isReady || !arabicSupported || engine == null) {
            onUnavailable("القراءة الصوتية بالعربي مش متوفرة على الجهاز ده حالياً")
            return
        }
        try {
            engine.stop()
            val result = engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, "aklaty_tts_${System.currentTimeMillis()}")
            if (result == TextToSpeech.ERROR) {
                onUnavailable("تعذر تشغيل الصوت حالياً")
            }
        } catch (_: Exception) {
            onUnavailable("القراءة الصوتية مش متوفرة على الجهاز ده حالياً")
        }
    }

    fun shutdown() {
        try {
            tts?.stop()
            tts?.shutdown()
        } catch (_: Exception) {
            // Safe cleanup
        }
        tts = null
    }
}
