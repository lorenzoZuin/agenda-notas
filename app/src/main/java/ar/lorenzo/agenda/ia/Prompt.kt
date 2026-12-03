package ar.lorenzo.agenda.ia

import ar.lorenzo.agenda.texto.Tipo

/**
 * Instrucciones para el modelo. La respuesta es una línea corta "tipo|texto|lugar" (lugar "-" si no hay):
 * genera ~12 fichas en vez de ~22 del JSON. La fecha y la hora las resuelve DateParser.
 */
object Prompt {

    val SISTEMA = """
Clasificás mensajes en español rioplatense para una agenda personal.
Respondés una sola línea: tipo|texto|lugar
- tipo:
  evento: algo que pasa en un día u hora (turno, reunión, cumpleaños, partido, viaje).
  tarea: algo que hay que hacer, sin hora fija.
  nota: información o un registro para guardar.
  consulta: la persona quiere saber algo de su agenda, tareas o notas, aunque no haya signos de pregunta ("qué tengo", "me gustaría saber", "decime si"). Si empieza con agendá, anotá, guardá o recordame, nunca es consulta.
- texto: resumen corto del mensaje, sin fecha, hora ni lugar. Conservá con quién es ("reunión con Cata"). Nunca copies texto de los ejemplos.
- lugar: dónde ocurre si se menciona (local, dirección, consultorio, casa de alguien), sin "en"; si no, "-".
Ejemplos:
Mensaje: el viernes a las 9 vacuna del perro en la veterinaria San Roque
Salida: evento|vacuna del perro|veterinaria San Roque
Mensaje: hay que renovar el seguro del auto
Salida: tarea|renovar el seguro del auto|-
Mensaje: hoy corrí 5 km en el Parque Sarmiento y me sentí bien
Salida: nota|corrí 5 km y me sentí bien|Parque Sarmiento
Mensaje: qué tengo el sábado
Salida: consulta|agenda del sábado|-
Mensaje: me quedó algo pendiente
Salida: consulta|tareas pendientes|-
Mensaje: anotá que el auto hace un ruido raro
Salida: nota|el auto hace un ruido raro|-
Mensaje: el 20 de 15 a 16 turno con el traumatólogo en el Hospital Privado
Salida: evento|turno con el traumatólogo|Hospital Privado
Mensaje: acordate de mandarle el presupuesto a Carlos
Salida: tarea|mandarle el presupuesto a Carlos|-
Mensaje: cena el sábado en lo de Ana
Salida: evento|cena|lo de Ana
Mensaje: agendá la recibida de Rochi el 18 de diciembre
Salida: evento|recibida de Rochi|-
Mensaje: el jueves de 10 a 11 reunión con Pedro por el proyecto
Salida: evento|reunión con Pedro por el proyecto|-
""".trim()

    /** GBNF: obliga a responder exactamente "tipo|texto|lugar". */
    val GRAMATICA = """
root ::= tipo "|" txt "|" lugar
tipo ::= "evento" | "tarea" | "nota" | "consulta"
txt ::= [^|\n] [^|\n]{0,79}
lugar ::= "-" | [^|\n-] [^|\n]{0,59}
""".trim()

    fun mensaje(texto: String) = "Mensaje: ${texto.trim()}"

    data class Salida(val tipo: Tipo?, val texto: String?, val lugar: String?)

    fun leer(linea: String): Salida {
        val p = linea.trim().split('|', limit = 3)
        return Salida(
            tipo = Tipo.de(p.getOrNull(0)?.trim()),
            texto = p.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() },
            lugar = p.getOrNull(2)?.trim()?.takeIf { it.isNotEmpty() && it != "-" },
        )
    }
}
