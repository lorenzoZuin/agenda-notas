package ar.lorenzo.agenda.texto

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

/** Qué pide una consulta, además de "mostrame lo que hay". */
enum class Intencion {
    /** Mostrar eventos, tareas y notas del rango (lo de siempre). */
    LISTAR,
    /** "qué días tengo libres", "cuándo estoy libre", "qué días están sin actividades". */
    LIBRES,
    /** "qué días tengo algo", "en qué días estoy ocupado". */
    OCUPADOS,
    /** "cuándo es la recibida de Rochi", "cuándo tengo el dentista". */
    CUANDO,
    /** "cuántos eventos tengo esta semana". */
    CONTAR,
    /** "cuál es mi próximo evento", "qué sigue". */
    PROXIMO,
}

/** Qué mostrar para una consulta en lenguaje natural. */
data class Consulta(
    val desde: LocalDate,
    val hasta: LocalDate,
    val eventos: Boolean,
    val tareas: Boolean,
    val notas: Boolean,
    /** true si la persona no nombró ningún día (se muestran los próximos eventos y todas las pendientes). */
    val sinFecha: Boolean,
    val titulo: String,
    val intencion: Intencion = Intencion.LISTAR,
    /** Qué buscar, para [Intencion.CUANDO] ("recibida rochi"). */
    val busqueda: String? = null,
)

object Consultas {
    private val NOTAS = Regex("\\b(nota|notas|anote|anotado|anotaciones|apunte|apuntes)\\b")
    private val TAREAS = Regex("\\b(tarea|tareas|pendiente|pendientes|hacer|quedo|queda)\\b")
    private val EVENTOS = Regex(
        "\\b(evento|eventos|reunion|reuniones|turno|turnos|cita|citas|cumple|cumpleanos|agenda|agendado|planes|" +
            "compromiso|compromisos|ocupado|libre)\\b"
    )

    private val LIBRES = Regex(
        "\\b(libre|libres|desocupad[oa]s?|disponible|disponibles|sin (actividad|actividades|nada|eventos|planes|" +
            "compromisos|cosas)|no tengo nada|no tenga nada|esta vacio|estan vacios)\\b"
    )
    private val OCUPADOS = Regex(
        "\\b(que|cuales|en que) dias? (tengo|hay|estoy|estan|tenga)\\b|\\bocupad[oa]s?\\b"
    )
    private val CUANDO = Regex(
        "^(?:y )?(?:para )?cuando (?:es|era|fue|tengo|tenia|toca|cae|hay|vence|seria|son|me toca|tengo que) (.+)$"
    )
    private val CONTAR = Regex("^(?:y )?cuant[oa]s\\b")
    private val PROXIMO = Regex("\\b(proximo|proxima|que sigue|que me toca|lo que sigue|lo proximo)\\b")

    private val MESES = listOf(
        "enero", "febrero", "marzo", "abril", "mayo", "junio", "julio", "agosto", "septiembre", "octubre",
        "noviembre", "diciembre",
    )
    private val EN_MES = Regex("\\b(?:en|de|durante|para|todo) (?:el mes de )?(enero|febrero|marzo|abril|mayo|junio|julio|agosto|septiembre|setiembre|octubre|noviembre|diciembre)\\b")

    fun resolver(texto: String, c: Cuando, hoy: LocalDate): Consulta {
        val t = DateParser.normalizar(texto)
        val pideNotas = NOTAS.containsMatchIn(t)
        val pideTareas = TAREAS.containsMatchIn(t)
        val pideEventos = EVENTOS.containsMatchIn(t)
        val ninguno = !pideNotas && !pideTareas && !pideEventos

        val intencion = when {
            CUANDO.containsMatchIn(t) && c.fecha == null && !LIBRES.containsMatchIn(t) -> Intencion.CUANDO
            LIBRES.containsMatchIn(t) -> Intencion.LIBRES
            CONTAR.containsMatchIn(t) -> Intencion.CONTAR
            OCUPADOS.containsMatchIn(t) -> Intencion.OCUPADOS
            PROXIMO.containsMatchIn(t) && c.fecha == null -> Intencion.PROXIMO
            else -> Intencion.LISTAR
        }

        // Un mes entero: "en diciembre", "este mes", "el mes que viene".
        val mes: Pair<LocalDate, LocalDate>? = if (c.fecha != null || c.clave != null) null else {
            val nombrado = EN_MES.find(t)?.groupValues?.get(1)?.let { if (it == "setiembre") 9 else MESES.indexOf(it) + 1 }
            val inicio = when {
                nombrado != null -> LocalDate.of(hoy.year, nombrado, 1).let { if (it.plusMonths(1).isBefore(hoy.plusDays(1))) it.plusYears(1) else it }
                Regex("\\beste mes\\b").containsMatchIn(t) -> hoy.withDayOfMonth(1)
                Regex("\\b(el mes que viene|el proximo mes|el mes proximo)\\b").containsMatchIn(t) -> hoy.withDayOfMonth(1).plusMonths(1)
                else -> null
            }
            inicio?.let { i -> maxOf(i, hoy) to i.plusMonths(1).minusDays(1) }
        }

        val (desde, hasta, titulo) = when {
            c.clave == "semana" -> {
                val lunes = hoy.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                Triple(hoy, lunes.plusDays(6), "Esta semana")
            }
            c.clave == "semana+1" -> {
                val lunes = hoy.with(TemporalAdjusters.next(DayOfWeek.MONDAY))
                Triple(lunes, lunes.plusDays(6), "La semana que viene")
            }
            c.clave == "finde" && c.fecha != null -> Triple(c.fecha, c.fecha.plusDays(1), "El fin de semana")
            c.fecha != null -> Triple(c.fecha, c.fechaFin ?: c.fecha, null)
            mes != null -> Triple(mes.first, mes.second, null)
            intencion == Intencion.LIBRES || intencion == Intencion.OCUPADOS ->
                Triple(hoy, hoy.plusDays(6), "Próximos 7 días")
            else -> Triple(hoy, hoy.plusDays(30), "Próximos 30 días")
        }
        val busqueda = if (intencion == Intencion.CUANDO) CUANDO.find(t)?.groupValues?.get(1)?.trim() else null
        return Consulta(
            desde = desde,
            hasta = hasta,
            eventos = ninguno || pideEventos,
            tareas = ninguno || pideTareas,
            notas = pideNotas || (ninguno && c.fecha != null && !c.fecha.isAfter(hoy)),
            sinFecha = c.fecha == null && c.clave == null && mes == null,
            titulo = when {
                intencion == Intencion.CUANDO -> "Buscaste «${busqueda.orEmpty()}»"
                intencion == Intencion.PROXIMO -> "Lo próximo"
                else -> titulo ?: Formato.rango(desde, hasta, hoy)
            },
            intencion = intencion,
            busqueda = busqueda,
        )
    }
}

/** Un evento, tarea o nota reducido a lo que necesita [Respondedor] (sin Room, para testear en JVM). */
data class Item(
    val tipo: Tipo,
    val texto: String,
    val dia: LocalDate?,
    val diaFin: LocalDate? = null,
    val horaMin: Int? = null,
    val lugar: String? = null,
)

/**
 * Arma la respuesta en texto de una consulta con reglas: es exacta e instantánea, sin pasar por la IA.
 * Devuelve null cuando alcanza con la lista de siempre.
 */
object Respondedor {

    private val VACIAS = setOf(
        "el", "la", "los", "las", "un", "una", "de", "del", "con", "mi", "mis", "a", "al", "en", "que", "y", "para",
        "por", "lo", "le", "se", "me", "tengo", "es",
    )

    /** Días ocupados por eventos en [desde]..[hasta] (los de varios días ocupan cada uno). */
    fun diasConEventos(eventos: List<Item>, desde: LocalDate, hasta: LocalDate): Map<LocalDate, Int> {
        val m = sortedMapOf<LocalDate, Int>()
        for (e in eventos) {
            val ini = e.dia ?: continue
            var d = maxOf(ini, desde)
            val fin = minOf(e.diaFin ?: ini, hasta)
            while (!d.isAfter(fin)) { m[d] = (m[d] ?: 0) + 1; d = d.plusDays(1) }
        }
        return m
    }

    fun responder(
        q: Consulta,
        eventos: List<Item>,
        tareas: List<Item>,
        notas: List<Item>,
        hoy: LocalDate,
        ahoraMin: Int,
    ): String? = when (q.intencion) {
        Intencion.LIBRES -> libres(q, eventos, hoy)
        Intencion.OCUPADOS -> ocupados(q, eventos, hoy)
        Intencion.CUANDO -> cuando(q.busqueda.orEmpty(), eventos + tareas + notas, hoy)
        Intencion.CONTAR -> contar(q, eventos, tareas, notas, hoy)
        Intencion.PROXIMO -> proximo(eventos, hoy, ahoraMin)
        Intencion.LISTAR -> resumen(q, eventos, tareas, notas)
    }

    /** "hoy", "el sábado 12 de diciembre", "del sábado 12 al viernes 18 de diciembre". */
    private fun periodo(q: Consulta, hoy: LocalDate): String = when {
        q.desde == q.hasta -> when (q.desde) {
            hoy -> "hoy"
            hoy.plusDays(1) -> "mañana"
            else -> "el " + diaCorto(q.desde, hoy, conMes = true)
        }
        else -> {
            val ini = diaCorto(q.desde, hoy, conMes = q.desde.monthValue != q.hasta.monthValue)
            (if (ini == "hoy" || ini == "mañana") "de $ini" else "del $ini") + " al ${diaCorto(q.hasta, hoy, conMes = true)}"
        }
    }

    private fun libres(q: Consulta, eventos: List<Item>, hoy: LocalDate): String {
        val ocupados = diasConEventos(eventos, q.desde, q.hasta).keys
        val todos = generateSequence(q.desde) { it.plusDays(1) }.takeWhile { !it.isAfter(q.hasta) }.toList()
        val libres = todos.filter { it !in ocupados }
        val p = periodo(q, hoy).replaceFirstChar { it.uppercase() }
        return when {
            todos.size == 1 -> if (libres.isEmpty()) "$p no estás libre: tenés ${cantidad(eventos.size, "evento", "eventos")}."
            else "$p lo tenés libre, sin eventos."
            libres.isEmpty() -> "$p no tenés ningún día libre: todos tienen al menos un evento."
            libres.size == todos.size -> "$p están todos los días libres, sin eventos."
            else -> "$p tenés ${cantidad(libres.size, "día libre", "días libres")}: ${listaDias(libres, hoy)}."
        }
    }

    private fun ocupados(q: Consulta, eventos: List<Item>, hoy: LocalDate): String {
        val dias = diasConEventos(eventos, q.desde, q.hasta)
        val p = periodo(q, hoy).replaceFirstChar { it.uppercase() }
        if (dias.isEmpty()) return "$p no tenés eventos."
        val lista = dias.keys.toList()
        val partes = lista.mapIndexed { i, d ->
            diaCorto(d, hoy, conMes = mesCierra(lista, i)) + (dias.getValue(d).let { n -> if (n > 1) " ($n eventos)" else "" })
        }
        return "$p tenés algo ${if (dias.size == 1) "un día" else "${dias.size} días"}: ${unir(partes)}."
    }

    private fun contar(q: Consulta, eventos: List<Item>, tareas: List<Item>, notas: List<Item>, hoy: LocalDate): String {
        val partes = buildList {
            if (q.eventos) add(cantidad(eventos.size, "evento", "eventos"))
            if (q.tareas) add(cantidad(tareas.size, "tarea pendiente", "tareas pendientes"))
            if (q.notas) add(cantidad(notas.size, "nota", "notas"))
        }
        return if (q.sinFecha) "Tenés ${unir(partes)}."
        else periodo(q, hoy).replaceFirstChar { it.uppercase() } + " tenés ${unir(partes)}."
    }

    private fun proximo(eventos: List<Item>, hoy: LocalDate, ahoraMin: Int): String {
        val e = eventos.filter { it.dia != null }
            .filter { it.dia!!.isAfter(hoy) || (it.diaFin ?: it.dia).isAfter(hoy) || it.horaMin == null || it.horaMin >= ahoraMin }
            .minWithOrNull(compareBy<Item>({ it.dia }, { it.horaMin ?: -1 }))
            ?: return "No tenés eventos próximos."
        return "Lo próximo es ${e.texto.replaceFirstChar { it.lowercase() }}: ${momento(e, hoy)}" +
            (e.lugar?.let { ", en $it" } ?: "") + "."
    }

    private fun resumen(q: Consulta, eventos: List<Item>, tareas: List<Item>, notas: List<Item>): String? {
        val partes = buildList {
            if (q.eventos && eventos.isNotEmpty()) add(cantidad(eventos.size, "evento", "eventos"))
            if (q.tareas && tareas.isNotEmpty()) add(cantidad(tareas.size, "tarea pendiente", "tareas pendientes"))
            if (q.notas && notas.isNotEmpty()) add(cantidad(notas.size, "nota", "notas"))
        }
        return if (partes.isEmpty()) null else "Tenés ${unir(partes)}."
    }

    /** Busca por palabras: tienen que aparecer todas las palabras con contenido de la búsqueda. */
    fun buscar(busqueda: String, items: List<Item>): List<Item> {
        val palabras = DateParser.normalizar(busqueda).split(' ').filter { it.length > 1 && it !in VACIAS }
        if (palabras.isEmpty()) return emptyList()
        return items.filter { i ->
            val txt = DateParser.normalizar(i.texto + " " + (i.lugar ?: "")).split(' ')
            palabras.all { p -> txt.any { w -> w.startsWith(p) || p.startsWith(w) && w.length >= 4 } }
        }
    }

    private fun cuando(busqueda: String, items: List<Item>, hoy: LocalDate): String {
        val hallados = buscar(busqueda, items)
        if (hallados.isEmpty()) return "No encontré nada sobre «$busqueda»."
        // Primero lo que viene (lo más cercano); si no hay nada a futuro, lo último que pasó.
        val futuros = hallados.filter { it.dia == null || !(it.diaFin ?: it.dia).isBefore(hoy) }
            .sortedWith(compareBy<Item>({ it.dia == null }, { it.dia }, { it.horaMin ?: -1 }))
        val i = futuros.firstOrNull() ?: hallados.filter { it.dia != null }.maxByOrNull { it.dia!! }!!
        val que = i.texto.replaceFirstChar { it.uppercase() }
        val base = when {
            i.dia == null && i.tipo == Tipo.TAREA -> "$que es una tarea pendiente, sin fecha."
            i.dia == null -> "$que no tiene fecha."
            i.tipo == Tipo.TAREA -> "$que vence ${momento(i, hoy)}."
            i.tipo == Tipo.NOTA -> "$que lo anotaste ${momento(i, hoy)}."
            (i.diaFin ?: i.dia).isBefore(hoy) -> "$que fue ${momento(i, hoy)}" + (i.lugar?.let { ", en $it" } ?: "") + "."
            else -> "$que es ${momento(i, hoy)}" + (i.lugar?.let { ", en $it" } ?: "") + "."
        }
        val otros = futuros.size - 1
        return if (otros > 0) "$base Hay ${cantidad(otros, "otro resultado", "otros resultados")} más adelante." else base
    }

    /** "el jueves 18 de diciembre a las 10:00", "mañana", "del lunes 14 al viernes 18". */
    private fun momento(i: Item, hoy: LocalDate): String {
        val d = i.dia!!
        val fin = i.diaFin
        val hora = i.horaMin?.let { " a las ${Formato.hora(it)}" } ?: ""
        if (fin != null && fin != d) {
            return "del ${diaCorto(d, hoy, conMes = d.monthValue != fin.monthValue)} al ${diaCorto(fin, hoy, conMes = true)}"
        }
        return when (d) {
            hoy -> "hoy$hora"
            hoy.plusDays(1) -> "mañana$hora"
            hoy.minusDays(1) -> "ayer$hora"
            else -> "el ${Formato.diaLargo(d, hoy).replaceFirstChar { it.lowercase() }}$hora"
        }
    }

    /** "hoy", "mañana", "lunes 14" o, con [conMes], "lunes 14 de diciembre". */
    private fun diaCorto(d: LocalDate, hoy: LocalDate, conMes: Boolean = false): String = when (d) {
        hoy -> "hoy"
        hoy.plusDays(1) -> "mañana"
        else -> {
            val largo = Formato.diaLargo(d, hoy).replaceFirstChar { it.lowercase() }
            val base = if (conMes) largo else largo.substringBefore(" de ")
            if (conMes && d.year != hoy.year) "$base de ${d.year}" else base
        }
    }

    /** true si el día [i] es el último de su mes en la lista (ahí se nombra el mes). */
    private fun mesCierra(dias: List<LocalDate>, i: Int) =
        i == dias.lastIndex || dias[i + 1].monthValue != dias[i].monthValue

    /** Agrupa días seguidos: "lunes 14, del miércoles 16 al viernes 18 y domingo 20 de diciembre". */
    private fun listaDias(dias: List<LocalDate>, hoy: LocalDate): String {
        val tramos = mutableListOf<MutableList<LocalDate>>()
        for (d in dias) {
            val ult = tramos.lastOrNull()
            if (ult != null && ult.last().plusDays(1) == d) ult += d else tramos += mutableListOf(d)
        }
        val partes = tramos.flatMap { tr ->
            if (tr.size >= 3) {
                val i = dias.indexOf(tr.last())
                listOf("del ${diaCorto(tr.first(), hoy, tr.first().monthValue != tr.last().monthValue)} al ${diaCorto(tr.last(), hoy, mesCierra(dias, i))}")
            } else tr.map { diaCorto(it, hoy, mesCierra(dias, dias.indexOf(it))) }
        }
        return unir(partes)
    }

    /** "un evento", "una tarea pendiente", "ningún evento", "3 notas". */
    private fun cantidad(n: Int, uno: String, varios: String): String {
        val femenino = uno.startsWith("tarea") || uno.startsWith("nota")
        return when (n) {
            0 -> (if (femenino) "ninguna " else "ningún ") + uno
            1 -> (if (femenino) "una " else "un ") + uno
            else -> "$n $varios"
        }
    }

    private fun unir(p: List<String>) = when (p.size) {
        0 -> ""
        1 -> p[0]
        else -> p.dropLast(1).joinToString(", ") + " y " + p.last()
    }
}

/** Formatos de fecha y hora en castellano. */
object Formato {
    private val DIAS = listOf("lunes", "martes", "miércoles", "jueves", "viernes", "sábado", "domingo")
    private val MESES = listOf("ene", "feb", "mar", "abr", "may", "jun", "jul", "ago", "sep", "oct", "nov", "dic")

    /**
     * Texto de una tarea. Las tareas no tienen fecha: si la frase traía una ("pagar la luz antes del 15"),
     * se escribe al final con la fecha completa, así no se pierde y no depende de cuándo se lea
     * ("pagar la luz (para el lunes 15 dic)"). Sin fecha, el texto queda igual.
     */
    fun textoTarea(texto: String, fecha: LocalDate?, hoy: LocalDate): String {
        if (fecha == null) return texto
        val base = "${DIAS[fecha.dayOfWeek.value - 1]} ${fecha.dayOfMonth} ${MESES[fecha.monthValue - 1]}"
        val dia = if (fecha.year != hoy.year) "$base ${fecha.year}" else base
        return "$texto (para el $dia)"
    }

    fun dia(d: LocalDate, hoy: LocalDate = LocalDate.now()): String = when (d) {
        hoy -> "Hoy"
        hoy.plusDays(1) -> "Mañana"
        hoy.minusDays(1) -> "Ayer"
        else -> {
            val base = "${DIAS[d.dayOfWeek.value - 1].replaceFirstChar { it.uppercase() }} ${d.dayOfMonth} ${MESES[d.monthValue - 1]}"
            if (d.year != hoy.year) "$base ${d.year}" else base
        }
    }

    fun diaLargo(d: LocalDate, hoy: LocalDate = LocalDate.now()): String {
        val nombre = "${DIAS[d.dayOfWeek.value - 1]} ${d.dayOfMonth} de ${mesLargo(d.monthValue)}"
        return when (d) {
            hoy -> "Hoy, $nombre"
            hoy.plusDays(1) -> "Mañana, $nombre"
            hoy.minusDays(1) -> "Ayer, $nombre"
            else -> nombre.replaceFirstChar { it.uppercase() }
        }
    }

    fun nombreDia(d: DayOfWeek) = DIAS[d.value - 1]

    fun rango(desde: LocalDate, hasta: LocalDate, hoy: LocalDate) =
        if (desde == hasta) dia(desde, hoy) else "${dia(desde, hoy)} al ${dia(hasta, hoy)}"

    /**
     * Texto editable que DateParser vuelve a leer igual: "1/12/2026 de 10:00 a 11:00",
     * "desde el 3/12/2026 hasta el 5/12/2026", "1/12/2026 10:00".
     */
    fun cuandoTexto(dia: LocalDate?, horaMin: Int?, diaFin: LocalDate?, horaFinMin: Int?): String {
        fun f(d: LocalDate) = "${d.dayOfMonth}/${d.monthValue}/${d.year}"
        if (dia == null) return horaMin?.let { "a las ${hora(it)}" } ?: ""
        val variosDias = diaFin != null && diaFin != dia && !(horaFinMin != null && horaMin != null &&
            diaFin == dia.plusDays(1) && horaFinMin < horaMin)
        return when {
            variosDias -> "desde el ${f(dia)}${horaMin?.let { " " + hora(it) } ?: ""} hasta el ${f(diaFin!!)}" +
                (horaFinMin?.let { " " + hora(it) } ?: "")
            horaMin != null && horaFinMin != null -> "${f(dia)} de ${hora(horaMin)} a ${hora(horaFinMin)}"
            horaMin != null -> "${f(dia)} ${hora(horaMin)}"
            else -> f(dia)
        }
    }

    fun hora(min: Int?) = min?.let { String.format(java.util.Locale.US, "%02d:%02d", it / 60, it % 60) }

    private fun mesLargo(m: Int) = listOf(
        "enero", "febrero", "marzo", "abril", "mayo", "junio", "julio", "agosto", "septiembre", "octubre",
        "noviembre", "diciembre",
    )[m - 1]
}
