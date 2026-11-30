package ar.lorenzo.agenda.voz

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

sealed interface EstadoDictado {
    data object Inactivo : EstadoDictado
    data class Escuchando(val parcial: String, val nivel: Float) : EstadoDictado
    data object Procesando : EstadoDictado
    data class Error(val mensaje: String) : EstadoDictado
}

/** Dictado con el reconocedor de voz de Android, sin conexión cuando está disponible. Usar en el hilo principal. */
class Dictado(private val context: Context) {
    private var rec: SpeechRecognizer? = null
    private val _estado = MutableStateFlow<EstadoDictado>(EstadoDictado.Inactivo)
    val estado: StateFlow<EstadoDictado> = _estado

    val offlineDisponible: Boolean get() = SpeechRecognizer.isOnDeviceRecognitionAvailable(context)

    private fun intent(idioma: String, preferirOffline: Boolean) =
        Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, idioma)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            // Esperar un poco más antes de cortar: al dictar uno piensa entre frase y frase.
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 2000L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 2000L)
            if (preferirOffline) putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
        }

    /**
     * Empieza a escuchar. [alTerminar] recibe el texto final (no se llama si hubo error o silencio).
     * Si el reconocedor offline no tiene el idioma, reintenta con el estándar.
     */
    fun empezar(idioma: String, offline: Boolean, alTerminar: (String) -> Unit) {
        detener()
        val usarOffline = offline && offlineDisponible
        val r = if (usarOffline) SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
        else SpeechRecognizer.createSpeechRecognizer(context)
        rec = r
        var ultimoParcial = ""
        _estado.value = EstadoDictado.Escuchando("", 0f)
        r.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {
                val s = _estado.value
                if (s is EstadoDictado.Escuchando) _estado.value = s.copy(nivel = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f))
            }
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() { _estado.value = EstadoDictado.Procesando }
            override fun onPartialResults(partialResults: Bundle?) {
                val p = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                if (!p.isNullOrBlank()) {
                    ultimoParcial = p
                    _estado.value = EstadoDictado.Escuchando(p, (_estado.value as? EstadoDictado.Escuchando)?.nivel ?: 0f)
                }
            }
            override fun onResults(results: Bundle?) {
                val texto = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                    ?.takeIf { it.isNotBlank() } ?: ultimoParcial
                limpiar()
                _estado.value = EstadoDictado.Inactivo
                if (texto.isNotBlank()) alTerminar(texto)
            }
            override fun onError(error: Int) {
                limpiar()
                val faltaIdioma = error == SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE ||
                    error == SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED
                if (usarOffline && faltaIdioma) {
                    empezar(idioma, offline = false, alTerminar)
                    return
                }
                if (ultimoParcial.isNotBlank() && error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) {
                    _estado.value = EstadoDictado.Inactivo
                    alTerminar(ultimoParcial)
                    return
                }
                _estado.value = when (error) {
                    SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT ->
                        EstadoDictado.Error("No te escuché. Probá de nuevo.")
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> EstadoDictado.Error("Falta permiso de micrófono")
                    SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                        EstadoDictado.Error("Sin conexión: bajá el idioma offline en Ajustes")
                    else -> EstadoDictado.Error("Error de voz ($error)")
                }
            }
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        r.startListening(intent(idioma, preferirOffline = !usarOffline))
    }

    /** Termina de escuchar y procesa lo dicho hasta ahora. */
    fun terminar() { rec?.stopListening() }

    fun detener() {
        limpiar()
        if (_estado.value !is EstadoDictado.Error) _estado.value = EstadoDictado.Inactivo
    }

    fun olvidarError() { if (_estado.value is EstadoDictado.Error) _estado.value = EstadoDictado.Inactivo }

    private fun limpiar() {
        rec?.destroy()
        rec = null
    }

    /** Pide a Android que baje el paquete de voz sin conexión (Android 13+). */
    fun bajarIdioma(idioma: String): String {
        if (Build.VERSION.SDK_INT < 33) return "Requiere Android 13"
        if (!offlineDisponible) return "Este equipo no tiene reconocedor sin conexión"
        val r = SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
        r.triggerModelDownload(intent(idioma, false))
        r.destroy()
        return "Descarga de $idioma solicitada"
    }
}
