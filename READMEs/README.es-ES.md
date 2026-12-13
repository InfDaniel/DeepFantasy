<p align="center"><img src="../docs/assets/icon.png" width="80" alt="DeepFantasy" /></p>
<h1 align="center">DeepFantasy</h1>
<p align="center"><strong>Construye un mundo. Conviértete en alguien dentro de él. Descubre qué sucede después.</strong></p>

<p align="center"><a href="../README.md">English</a> · <a href="README.zh-CN.md">简体中文</a> · <a href="README.zh-TW.md">繁體中文</a> · <a href="README.ja-JP.md">日本語</a> · <a href="README.ko-KR.md">한국어</a> · <a href="README.es-ES.md">Español</a> · <a href="README.tr-TR.md">Türkçe</a> · <a href="README.ru-RU.md">Русский</a> · <a href="README.fr-FR.md">Français</a> · <a href="README.de-DE.md">Deutsch</a></p>

<p align="center"><strong>0.0.1 · Windows x64 · Android 12+ · 10 languages</strong></p>

<p align="center"><strong><a href="../dist/DeepFantasy-0.0.1.msi?raw=true">Descargar para Windows (MSI)</a> · <a href="../dist/DeepFantasy-0.0.1-debug.apk?raw=true">Versión de prueba para Android (APK)</a></strong> · <a href="../dist/SHA256SUMS.txt">SHA-256</a></p>

<p align="center"><a href="../README.md#build-and-verify">Compilar desde el código fuente</a> · <a href="../docs/KNOWN_ISSUES.md">Problemas conocidos</a></p>

<p align="center"><img src="../docs/assets/create.png" alt="DeepFantasy" width="800" /></p>


<p align="center">DeepFantasy es un espacio de ficción interactiva asistida por IA para Windows y Android. Explora relatos cotidianos, aventuras históricas, futuros imaginarios o tus propias ideas. El mundo es compartido y cada jugador crea su personaje por separado.</p>

## Funciones

- Cuatro fuentes en la pantalla inicial: IA, archivos TXT/Markdown, escritura propia y mundos guardados.
- Mundos con vida cotidiana, historia, reglas, intereses y un inicio con acciones concretas. Cada solicitud recibe nuevas ideas. La comparación con los mundos y borradores recientes se realiza solo en el dispositivo.
- Personajes editables con nombre, pasado, motivo de presencia y rasgos, escritos o generados aleatoriamente con IA.
- Juego individual o salas de red local para hasta cuatro personas, perspectivas privadas y confirmación de personajes antes del inicio.
- Historial desplazable, lectura enfocada, tamaño de texto e interlineado, biblioteca y exportación de pasajes autorizados.

## Primeros pasos

1. Descarga el MSI de Windows o el APK de prueba de Android desde los enlaces de arriba. Comprueba la suma SHA-256 y abre el archivo para instalar la aplicación.
2. En Ajustes → Conexiones de modelos, elige proveedor, tipo de API, URL e ID. Añade la clave si corresponde y verifica. La prueba envía una entrada de ejemplo. Se requiere JSON y llamadas a herramientas para conflictos multijugador.
3. Abre Nuevo relato. Elige idioma, fuente del mundo, jugadores y un tiempo de turno opcional.
4. Lee el trasfondo, escribe o genera tu personaje y confírmalo. Invita a amigos en la misma red local. El anfitrión comienza cuando todos los presentes estén listos.
5. Describe una acción o vacila para dejar avanzar la escena. Continúa después desde la biblioteca.

## Mundos, idiomas y datos


La creación y continuación con IA requieren un modelo conectado. La distribución no incluye el generador de respuestas de ejemplo sin conexión. La primera vez se abre una guía de cuatro pasos. Elige, si quieres, un tipo de historia y un tono. Revisa y edita el título, el escenario y el inicio, o vuelve a generar con las mismas preferencias.


El trasfondo generado apunta a 700–1000 palabras, al menos 550, y un inicio separado. El límite del texto es 12 KB UTF-8. Todavía no se importan PDF/EPUB. Los objetivos pertenecen al jugador. La calidad depende del modelo; los errores no se sustituyen por prosa preescrita.


La interfaz y el relato pueden usar idiomas distintos: chino simplificado y tradicional, inglés, japonés, coreano, español, turco, ruso, francés y alemán. Cambiar el idioma no reescribe contenido existente.


Las partidas se guardan localmente. Los modelos en nube reciben el mundo, personajes, acciones e historial permitido necesario. Los invitados revisan ese alcance antes de entrar. Las credenciales usan DPAPI en Windows y Keystore en Android. Cambiar el modelo predeterminado afecta a relatos nuevos.


## Actualización y compilación


Cierra la aplicación, conserva la carpeta de datos e instala el nuevo MSI. La migración mantiene los mundos existentes. Los relatos antiguos con muestras sin conexión siguen siendo legibles; conecta un modelo y crea un relato nuevo en el mundo guardado. No borres partidas para resolver repeticiones.


Necesitas JDK 21, WiX 3 para MSI y Android SDK Platform 35 / Build Tools 35.0.0. Configura JAVA_HOME y ANDROID_HOME; el script usa herramientas preparadas en .tools si existen. Resolver dependencias por primera vez requiere red. El APK debug es de prueba; el release necesita firma del editor. El MSI aún no tiene firma Authenticode.


## Estado del proyecto


El proyecto sigue en desarrollo. Descubrimiento de red, alojamiento Android en segundo plano, cambio de anfitrión, incorporación tardía, jugadores controlados por IA y restauración completa necesitan más trabajo. Las campañas largas multilingües y entre dispositivos requieren más pruebas. Se agradecen contribuciones y revisiones de traducción.


```powershell
.\build.ps1
.\build.ps1 -DesktopOnly
.\verify-build.ps1 -LaunchDesktop
```

[README — build & architecture](../README.md#build-and-verify) · [CONTRIBUTING](../CONTRIBUTING.md) · [CHANGELOG](../CHANGELOG.md)

[World prompts](../domain/src/main/kotlin/story/domain/RandomStories.kt) · [Localized prompts](../domain/src/main/resources/prompts) · [Interface catalogs](../domain/src/main/resources/i18n)
