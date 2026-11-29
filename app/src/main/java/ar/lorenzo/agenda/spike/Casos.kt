package ar.lorenzo.agenda.spike

/**
 * Frases de prueba. [clave] y [hora] son lo esperado del DateParser; [tipo], lo esperado de la IA.
 * Incluye frases dictadas reales (sin signos de pregunta, como las transcribe la voz).
 */
data class Caso(val texto: String, val tipo: String, val clave: String?, val hora: String?)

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
    Caso("Pasado mañana a las 21:30 cena en lo de mis viejos", "evento", "+2", "21:30"),
    Caso("me gustaría saber si el jueves tengo planes", "consulta", "dow:4", null),
    Caso("anota para el martes una reunión a las 10 de la mañana", "evento", "dow:2", "10:00"),
    Caso("el jueves tengo una reunión en el odontólogo de las 10", "evento", "dow:4", "10:00"),
    Caso("partido de fútbol el miércoles 12 de noviembre a las 8", "evento", "dm:12-11", "08:00"),
    Caso("que cosas tengo para el martes", "consulta", "dow:2", null),
    Caso("el sábado a las 8 de la noche cumpleaños de Sofi", "evento", "dow:6", "20:00"),
    Caso("pagar la luz antes del 15", "tarea", "d:15", null),
    Caso("decime si tengo algo el fin de semana", "consulta", "finde", null),
)
