# Agenda

App Android personal de notas diarias, tareas y eventos, por voz o texto, con IA local.

- **Captura:** dictado (reconocimiento de voz offline de Android) o texto, desde la app o el widget.
- **Interpretación:** Qwen3.5 2B corriendo en el celular con llama.cpp decide tipo, texto y lugar
  (`tipo|texto|lugar`, restringido con GBNF); fecha, hora y rangos los resuelve `DateParser` con reglas.
  Sin modelo descargado, clasifica con reglas.
- **Datos:** Room (notas, tareas, eventos y capturas), todo en el teléfono.
- **Procesamiento:** en un servicio en primer plano, para que Android no frene a la IA.

## Instalar

Cada push a `main` compila el APK en GitHub Actions y lo publica en la release **agenda**.

## Compilar en tu PC

```bash
scripts/fetch-llama.sh     # clona llama.cpp (versión fija)
./gradlew assembleRelease  # o abrir la carpeta en Android Studio
```

La app de prueba de rendimiento quedó en la rama `spike`.
`agenda.keystore` es la llave de firma de esta app personal.
