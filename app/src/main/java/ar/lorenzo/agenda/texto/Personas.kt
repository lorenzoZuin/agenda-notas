package ar.lorenzo.agenda.texto

/**
 * Color de los eventos de una persona. Cada uno trae sus tonos para los dos temas (ARGB) y el color
 * de Google Calendar que más se le parece (las claves son las de la paleta de eventos de Google).
 *  - [fuerteCoral]/[fuerteNoche]: bloques de la franja, la semana y el mes, y la barrita de las filas.
 *  - [suaveCoral]/[suaveNoche]: fondo suave (eventos de todo el día en la semana).
 *  - [tintaNoche]: texto sobre el fuerte en Noche (en Coral va la tinta de siempre, oscura).
 */
enum class ColorPersona(
    val clave: String,
    val nombre: String,
    val fuerteCoral: Long,
    val suaveCoral: Long,
    val fuerteNoche: Long,
    val suaveNoche: Long,
    val google: String,
    val googleArgb: Long,
) {
    SALVIA("salvia", "Salvia", 0xFF7DC49A, 0xFFD6EEDF, 0xFF2E8257, 0xFF1C3529, "2", 0xFF33B679),
    MAR("mar", "Mar", 0xFF79AEDD, 0xFFD5E6F5, 0xFF2F6FAE, 0xFF1A2E45, "7", 0xFF039BE5),
    UVA("uva", "Uva", 0xFFB394E2, 0xFFE6DCF6, 0xFF8452C4, 0xFF33244A, "3", 0xFF8E24AA),
    MOSTAZA("mostaza", "Mostaza", 0xFFE6BC3E, 0xFFF6E7B0, 0xFF86650C, 0xFF3A3115, "5", 0xFFF6BF26),
    GRAFITO("grafito", "Grafito", 0xFFA9A19C, 0xFFE6E2DF, 0xFF5D5C6C, 0xFF26262E, "8", 0xFF616161);

    val tintaNoche: Long get() = 0xFFFFFFFF

    companion object {
        fun de(clave: String?) = entries.firstOrNull { it.clave == clave } ?: SALVIA
    }
}

/**
 * Alguien cuyos eventos querés recordar (tu novia, tu hermano). [apodos] son otras formas de nombrarla
 * en la frase ("cata", "catalina", "mi novia"). [id] no cambia al renombrarla: es lo que guarda el evento.
 */
data class Persona(
    val id: Long,
    val nombre: String,
    val apodos: List<String> = emptyList(),
    val color: ColorPersona = ColorPersona.SALVIA,
) {
    /** Todas las formas de nombrarla, normalizadas y sin repetir. */
    val formas: List<String>
        get() = (listOf(nombre) + apodos).map { DateParser.normalizar(it) }.filter { it.isNotBlank() }.distinct()
}

object Personas {
    /**
     * Persona que nombra la frase, o null. Busca palabras enteras sin importar tildes ni mayúsculas
     * ("Cata", "cata", "catá"); si nombra a más de una, gana la forma más larga ("mi novia" antes que "novia")
     * y, a igual largo, la que aparece primero.
     */
    fun detectar(frase: String, personas: List<Persona>): Persona? {
        if (personas.isEmpty()) return null
        val t = " " + DateParser.normalizar(frase).replace(Regex("[.:()\"'«»]"), " ").replace(Regex("\\s+"), " ") + " "
        var mejor: Persona? = null
        var largo = 0
        var pos = Int.MAX_VALUE
        for (p in personas) for (f in p.formas) {
            val i = Regex("(?<=\\s)${Regex.escape(f)}(?=\\s)").find(t)?.range?.first ?: continue
            if (f.length > largo || (f.length == largo && i < pos)) {
                mejor = p; largo = f.length; pos = i
            }
        }
        return mejor
    }

    /** Apodos escritos con comas ("cata, catalina, mi novia") a lista. */
    fun apodosDe(texto: String): List<String> =
        texto.split(',', ';', '\n').map { it.trim() }.filter { it.isNotEmpty() }.distinctBy { DateParser.normalizar(it) }

    // Se guardan en las preferencias, una por línea: id<TAB>nombre<TAB>apodos separados por coma<TAB>color.
    fun serializar(lista: List<Persona>): String = lista.joinToString("\n") { p ->
        listOf(p.id.toString(), limpio(p.nombre), p.apodos.joinToString(",") { limpio(it).replace(",", " ") }, p.color.clave)
            .joinToString("\t")
    }

    fun leer(texto: String?): List<Persona> = texto.orEmpty().lines().mapNotNull { linea ->
        val c = linea.split('\t')
        val id = c.getOrNull(0)?.toLongOrNull() ?: return@mapNotNull null
        val nombre = c.getOrNull(1)?.trim().orEmpty().ifEmpty { return@mapNotNull null }
        Persona(id, nombre, apodosDe(c.getOrNull(2).orEmpty()), ColorPersona.de(c.getOrNull(3)))
    }

    /** Color libre para la próxima persona (el primero que nadie usa, o se repite en ronda). */
    fun colorLibre(lista: List<Persona>): ColorPersona =
        ColorPersona.entries.firstOrNull { c -> lista.none { it.color == c } }
            ?: ColorPersona.entries[lista.size % ColorPersona.entries.size]

    private fun limpio(s: String) = s.replace('\t', ' ').replace('\n', ' ').trim()
}
