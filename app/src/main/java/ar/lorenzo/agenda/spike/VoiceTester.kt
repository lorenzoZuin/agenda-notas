package ar.lorenzo.agenda.spike

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.speech.RecognitionListener
import android.speech.RecognitionSupport
import android.speech.RecognitionSupportCallback
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.core.content.ContextCompat

/** Prueba del reconocimiento de voz de Android (en el dispositivo y estándar). Usar desde el hilo principal. */
class VoiceTester(private val context: Context) {

    interface Callbacks {
        fun onStatus(text: String)
        fun onPartial(text: String)
        fun onFinal(text: String, latencyMs: Long, totalMs: Long)
        fun onError(text: String)
    }

    private var recognizer: SpeechRecognizer? = null

    val onDeviceAvailable: Boolean
        get() = SpeechRecognizer.isOnDeviceRecognitionAvailable(context)

    val standardAvailable: Boolean
        get() = SpeechRecognizer.isRecognitionAvailable(context)

    private fun intent(lang: String, preferOffline: Boolean) =
        Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, lang)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            if (preferOffline) putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
        }

    /** Consulta qué idiomas hay instalados para reconocimiento sin conexión (Android 13+). */
    fun checkSupport(lang: String, onResult: (String) -> Unit) {
        if (Build.VERSION.SDK_INT < 33) {
            onResult("checkRecognitionSupport requiere Android 13 (este es API ${Build.VERSION.SDK_INT})")
            return
        }
        if (!onDeviceAvailable) {
            onResult("No hay reconocedor en el dispositivo")
            return
        }
        val r = SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
        r.checkRecognitionSupport(
            intent(lang, false),
            ContextCompat.getMainExecutor(context),
            object : RecognitionSupportCallback {
                override fun onSupportResult(s: RecognitionSupport) {
                    onResult(
                        "instalados=${s.installedOnDeviceLanguages} | pendientes=${s.pendingOnDeviceLanguages} | " +
                            "disponibles=${s.supportedOnDeviceLanguages.filter { it.startsWith("es") }} | " +
                            "online=${s.onlineLanguages.filter { it.startsWith("es") }}"
                    )
                    r.destroy()
                }

                override fun onError(error: Int) {
                    onResult("checkRecognitionSupport error ${errorName(error)}")
                    r.destroy()
                }
            },
        )
    }

    /** Pide a Android que descargue el paquete offline del idioma (Android 13+). */
    fun downloadLanguage(lang: String): String {
        if (Build.VERSION.SDK_INT < 33) return "Requiere Android 13"
        if (!onDeviceAvailable) return "No hay reconocedor en el dispositivo"
        val r = SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
        r.triggerModelDownload(intent(lang, false))
        r.destroy()
        return "Descarga de $lang solicitada (puede aparecer una notificación del sistema)"
    }

    fun listen(onDevice: Boolean, lang: String, cb: Callbacks) {
        stop()
        val r = if (onDevice) SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
        else SpeechRecognizer.createSpeechRecognizer(context)
        recognizer = r
        val tStart = SystemClock.elapsedRealtime()
        var tEnd = 0L
        r.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) = cb.onStatus("Escuchando… hablá ahora")
            override fun onBeginningOfSpeech() = cb.onStatus("Detecté voz…")
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {
                tEnd = SystemClock.elapsedRealtime()
                cb.onStatus("Procesando…")
            }

            override fun onError(error: Int) {
                cb.onError(errorName(error))
                stop()
            }

            override fun onResults(results: Bundle?) {
                val now = SystemClock.elapsedRealtime()
                val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull() ?: ""
                cb.onFinal(text, if (tEnd > 0) now - tEnd else -1, now - tStart)
                stop()
            }

            override fun onPartialResults(partialResults: Bundle?) {
                partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                    ?.let { cb.onPartial(it) }
            }

            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        r.startListening(intent(lang, preferOffline = !onDevice))
    }

    fun stop() {
        recognizer?.destroy()
        recognizer = null
    }

    companion object {
        fun errorName(code: Int): String = when (code) {
            SpeechRecognizer.ERROR_AUDIO -> "ERROR_AUDIO"
            SpeechRecognizer.ERROR_CLIENT -> "ERROR_CLIENT"
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "ERROR_INSUFFICIENT_PERMISSIONS"
            SpeechRecognizer.ERROR_NETWORK -> "ERROR_NETWORK"
            SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "ERROR_NETWORK_TIMEOUT"
            SpeechRecognizer.ERROR_NO_MATCH -> "ERROR_NO_MATCH (no se entendió)"
            SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "ERROR_RECOGNIZER_BUSY"
            SpeechRecognizer.ERROR_SERVER -> "ERROR_SERVER"
            SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "ERROR_SPEECH_TIMEOUT (no se detectó voz)"
            SpeechRecognizer.ERROR_TOO_MANY_REQUESTS -> "ERROR_TOO_MANY_REQUESTS"
            SpeechRecognizer.ERROR_SERVER_DISCONNECTED -> "ERROR_SERVER_DISCONNECTED"
            SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED -> "ERROR_LANGUAGE_NOT_SUPPORTED"
            SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> "ERROR_LANGUAGE_UNAVAILABLE (falta el paquete offline)"
            SpeechRecognizer.ERROR_CANNOT_CHECK_SUPPORT -> "ERROR_CANNOT_CHECK_SUPPORT"
            else -> "error $code"
        }
    }
}
