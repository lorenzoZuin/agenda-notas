package ar.lorenzo.agenda.proc

import android.os.SystemClock
import ar.lorenzo.agenda.data.Campos
import ar.lorenzo.agenda.data.Captura
import ar.lorenzo.agenda.data.Repositorio
import ar.lorenzo.agenda.ia.Motor
import ar.lorenzo.agenda.texto.Cuando
import ar.lorenzo.agenda.texto.DateParser
import ar.lorenzo.agenda.texto.Formato
import ar.lorenzo.agenda.texto.Notas
import ar.lorenzo.agenda.texto.Persona
import ar.lorenzo.agenda.texto.Personas
import ar.lorenzo.agenda.texto.Reglas
import ar.lorenzo.agenda.texto.Tipo
import java.time.LocalDate

/** Resultado de interpretar una frase (todavía sin guardar). */
data class Interpretacion(
    val tipo: Tipo,
    val texto: String,
    val lugar: String?,
    val cuando: Cuando,
    /** Persona que nombra la frase (solo si es evento). */
    val persona: Persona?,
    val conIA: Boolean,
    val avisos: List<String>,
    val ms: Long,
) {
    val campos: Campos
        get() = Campos(
            texto = texto,
            lugar = lugar,
            dia = cuando.fecha?.toEpochDay(),
            horaMin = cuando.horaMin,
            diaFin = cuando.fechaFin?.toEpochDay(),
            horaFinMin = cuando.horaFinMin,
            persona = persona?.id,
        )
}

/** Convierte una captura (texto libre) en una nota, tarea, evento o consulta. */
class Procesador(
    private val repo: Repositorio,
    private val motor: Motor,
    private val personas: () -> List<Persona> = { emptyList() },
) {

    /** IA para tipo/texto/lugar + reglas para fecha/hora. */
    suspend fun interpretar(frase: String, hoy: LocalDate): Interpretacion {
        val t0 = SystemClock.elapsedRealtime()
        val cuando = DateParser.parse(frase, hoy)
        val ia = motor.clasificar(frase)
        val tipo = ia?.tipo?.let { Reglas.ajustar(it, cuando, frase) } ?: Reglas.tipoSinIA(frase, cuando)
        val base = ia?.texto ?: Reglas.quitarPrefijos(frase)
        val lugar = if (ia != null) ia.lugar
        else if (tipo == Tipo.CONSULTA) null
        else Reglas.lugarSinIA(DateParser.limpiarTexto(base, null))
        val texto = when {
            tipo == Tipo.CONSULTA -> frase.trim()
            ia != null -> DateParser.limpiarTexto(base, lugar)
            // Sin IA, los prefijos ("tengo", "voy a tener") pueden quedar al frente recién al sacar la fecha.
            else -> Reglas.quitarPrefijos(DateParser.limpiarTexto(base, lugar))
        }

        val avisos = mutableListOf<String>()
        val f = cuando.fecha
        val dicho = cuando.diaDicho
        if (cuando.conflicto && f != null && dicho != null) {
            avisos += "Ojo: el ${f.dayOfMonth}/${f.monthValue} es ${Formato.nombreDia(f.dayOfWeek)}, " +
                "no ${Formato.nombreDia(dicho)}"
        }
        if (tipo == Tipo.EVENTO && f == null) avisos += "Sin fecha: lo puse para hoy"
        if (ia == null && motor.disponible) avisos += "La IA falló; lo clasifiqué con reglas"
        // Si la frase nombra a alguien de Ajustes > Personas, el evento es de esa persona (va con su color).
        val persona = if (tipo == Tipo.EVENTO) Personas.detectar(frase, personas()) else null
        return Interpretacion(tipo, texto, lugar, cuando, persona, ia != null, avisos, SystemClock.elapsedRealtime() - t0)
    }

    suspend fun procesar(c: Captura) {
        repo.capturas.update(c.copy(estado = Captura.PROCESANDO))
        try {
            val hoy = LocalDate.ofEpochDay(c.diaBase)
            val r = interpretar(c.texto, hoy)
            val id = repo.crear(r.tipo, r.campos, hoy)
            repo.capturas.update(
                c.copy(
                    estado = Captura.LISTA, tipo = r.tipo.clave, refId = id, conIA = r.conIA,
                    // Las notas van como renglón a la General: se guarda cuál, para deshacerlo o convertirlo.
                    renglon = if (r.tipo == Tipo.NOTA) Notas.renglon(r.texto, r.lugar) else null,
                    aviso = r.avisos.joinToString("\n").ifEmpty { null }, ms = r.ms,
                )
            )
        } catch (e: Throwable) {
            repo.capturas.update(c.copy(estado = Captura.ERROR, aviso = e.message ?: e.toString()))
        }
    }
}
