package ar.lorenzo.agenda.diag

/**
 * Frases de prueba. [tipo] y [lugar] los decide la IA; fecha y hora (inicio/fin), el DateParser.
 * [lugar] es un fragmento que debe aparecer en el lugar detectado (null = sin lugar).
 * Incluye frases dictadas reales (sin signos de pregunta, como las transcribe la voz).
 */
data class Caso(
    val texto: String,
    val tipo: String,
    val clave: String?,
    val hora: String?,
    val claveFin: String? = null,
    val horaFin: String? = null,
    val lugar: String? = null,
)

val CASOS = listOf(
    Caso("Mañana a las 10 tengo turno con el dentista", "evento", "+1", "10:00"),
    Caso("Tengo que llamar al plomero", "tarea", null, null),
    Caso("Hoy terminé el informe y la reunión salió bien", "nota", "+0", null),
    Caso("¿Qué tengo para el jueves?", "consulta", "dow:4", null),
    Caso("Reunión con el equipo el martes a las cuatro de la tarde", "evento", "dow:2", "16:00"),
    Caso("Acordate de comprar pan cuando salgas", "tarea", null, null),
    Caso("qué tareas tengo pendientes", "consulta", null, null),
    Caso("El cumpleaños de Juan es el 3 de diciembre", "evento", "dm:3-12", null),
    Caso("Anotá que la clave del wifi de la oficina la tiene Marta", "nota", null, null),
    Caso("Pasado mañana a las 21:30 cena en lo de mis viejos", "evento", "+2", "21:30", lugar = "mis viejos"),
    Caso("me gustaría saber si el jueves tengo planes", "consulta", "dow:4", null),
    Caso("anota para el martes una reunión a las 10 de la mañana", "evento", "dow:2", "10:00"),
    Caso("el jueves tengo una reunión en el odontólogo de las 10", "evento", "dow:4", "10:00", lugar = "odont"),
    Caso("partido de fútbol el miércoles 12 de noviembre a las 8", "evento", "dm:12-11", "08:00"),
    Caso("que cosas tengo para el martes", "consulta", "dow:2", null),
    Caso("el sábado a las 8 de la noche cumpleaños de Sofi", "evento", "dow:6", "20:00"),
    Caso("pagar la luz antes del 15", "tarea", "d:15", null),
    Caso("decime si tengo algo el fin de semana", "consulta", "finde", null),
    // Dictadas en la segunda prueba
    Caso("agenda una reunión para el martes a las 4 p.m", "evento", "dow:2", "16:00"),
    Caso("tengo un compromiso de 8 a 9 en la Cristo Redentor", "evento", null, "08:00", null, "09:00", "cristo redentor"),
    Caso("a las 8 de la noche de mañana voy a tener una puntada", "evento", "+1", "20:00"),
    Caso("tengo una reunión a las 2 p.m mañana", "evento", "+1", "14:00"),
    Caso("a las 23 horas del sábado que viene voy a tener un evento", "evento", "dow:6", "23:00"),
    // Rangos y lugares
    Caso("reunión el martes de 3 a 5 de la tarde", "evento", "dow:2", "15:00", null, "17:00"),
    Caso("el viernes de 22 a 2 fiesta en lo de Nico", "evento", "dow:5", "22:00", "sig", "02:00", "nico"),
    Caso("mañana desde las 9 hasta las 13 trabajo en la facultad", "evento", "+1", "09:00", null, "13:00", "facultad"),
    Caso("congreso del 3 al 5 de diciembre en el Hotel Quinto Centenario", "evento", "dm:3-12", null, "dm:5-12", null, "quinto centenario"),
    Caso("vacaciones del lunes al viernes", "evento", "dow:1", null, "dow:5", null),
    Caso("turno con la dermatóloga el lunes a las 10 en el Sanatorio Allende", "evento", "dow:1", "10:00", lugar = "allende"),
    // Pedidos de guardar que no son consultas
    Caso("agenda recibida rochi el 18 de diciembre", "evento", "dm:18-12", null),
    Caso("anotá que tengo que llevar el auto al service", "tarea", null, null),
)
