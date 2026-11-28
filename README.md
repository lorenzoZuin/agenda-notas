# Agenda local · App de prueba

App Android (Kotlin + Compose) para medir en el celular, antes de construir la agenda:

1. **Voz:** reconocimiento de voz de Android en el dispositivo (offline) vs. estándar.
2. **IA local:** llama.cpp en CPU con modelos GGUF chicos, que convierten una frase en JSON
   (`tipo`, `texto`, `fecha`, `hora`) usando una gramática GBNF.
3. **Reporte:** botón para copiar todas las métricas.

## Instalar

Cada push a `main` compila el APK en GitHub Actions y lo publica en la release **prueba**.
Desde el celular: Releases → `prueba` → `agenda-prueba.apk`.

## Compilar en tu PC

```bash
scripts/fetch-llama.sh     # clona llama.cpp (versión fija)
./gradlew assembleRelease  # o abrir la carpeta en Android Studio
```

`spike.keystore` es una llave de firma solo para esta app de prueba (permite actualizar
sin desinstalar y sin perder los modelos descargados). No usarla para la app final.
