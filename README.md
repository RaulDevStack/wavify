<p align="center">
  <img src="docs/icon.svg" width="120" alt="Icono de Wavify" />
</p>

<h1 align="center">Wavify</h1>

<p align="center">
  <b>Tu música, en tu móvil. Sin cuentas, sin anuncios, sin conexión.</b><br/>
  Reproductor para Android que descarga canciones y listas desde otras plataformas
  y las guarda en tu dispositivo para escucharlas cuando quieras.
</p>

<p align="center">
  <a href="https://github.com/RaulDevStack/wavify/releases/latest"><b>⬇ Descargar la última versión (.apk)</b></a>
</p>

---

## ¿Qué es Wavify?

Wavify es un reproductor de música para Android pensado para usarse con una mano: rápido, minimalista y con animaciones fluidas. Pegas o compartes un enlace de una canción o de una lista, Wavify la descarga al móvil y a partir de ahí suena siempre, con o sin conexión.

Su seña de identidad es la **forma de onda real de cada canción**, que hace de barra de progreso: ves los graves, los silencios y los drops antes de que lleguen, y puedes tocar o arrastrar sobre la onda para saltar a cualquier punto.

## Funciones

### Descargar
- **Canciones y listas enteras desde otras plataformas.** Comparte el enlace con Wavify desde cualquier app, pégalo en la pestaña *Descargar* o cópialo y abre Wavify: te ofrecerá descargarlo.
- **Listas a tu manera.** Al descargar una lista eliges qué canciones quieres y dónde guardarlas: en una lista nueva con su nombre original, en una que ya tengas o sueltas en tu biblioteca. El orden original se respeta.
- **Sin duplicados.** Si ya tienes una canción (aunque llegue desde otro enlace), no se descarga dos veces.
- **Descargas que no se rinden.** Reintentos automáticos ante cortes de red, el motor de descarga se actualiza solo cuando hace falta y las descargas siguen en segundo plano aunque cierres la app.
- **Contenido protegido.** Si una canción está protegida y no se puede descargar, Wavify busca automáticamente la misma canción en una fuente pública disponible.
- **Solo con Wi-Fi** (opcional): con datos móviles, las descargas esperan en cola.

### Buscar y escuchar en línea
- Busca canciones o listas desde la propia app y **escúchalas al momento sin descargarlas**.
- ¿Te gusta? Un toque y se guarda en tu móvil.
- Los primeros resultados y la siguiente canción de la cola se preparan por adelantado para que suenen al instante.

### Reproductor
- **La onda como barra de progreso**, que avanza suave en cada fotograma.
- **Desliza la portada** para pasar de canción, o **arrastra hacia abajo** para cerrar el reproductor.
- Aleatorio, repetir (todo o una), reproducir a continuación y añadir a la cola.
- Sigue sonando con la pantalla apagada, con controles en la notificación, la pantalla de bloqueo, los auriculares y el Bluetooth. Se pausa al desconectar los auriculares o si entra una llamada.
- Saltar silencios (opcional).

### Biblioteca
- **Canciones:** todo lo que tienes, con buscador y reproducción aleatoria.
- **Listas:** crea, renombra, ordena y reproduce tus listas; cada una con su portada en mosaico.
- Mantén pulsada una canción para añadirla a una lista, ponerla a continuación o eliminarla.

### Resumen (estadísticas)
Tus estadísticas de escucha, **siempre al día**, por semana, mes, año o desde siempre:
- Tiempo escuchado y comparación con el periodo anterior.
- Gráfica por días o meses, con tu mejor día.
- Tu canción de la semana, tus más escuchadas y tus artistas favoritos.
- Datos curiosos: racha de días seguidos, canciones nuevas descubiertas, tu hora favorita y más.

Todo se calcula en el móvil: tu historial no sale nunca de él.

### Privacidad
- **Sin cuentas, sin anuncios y sin rastreo.**
- La música, las portadas, las listas y el historial se guardan solo en el almacenamiento privado de la app.

## Instalación

1. Descarga el archivo **`Wavify-1.0.0-arm64-v8a.apk`** desde la [última versión](https://github.com/RaulDevStack/wavify/releases/latest).
2. Ábrelo en el móvil. Si Android lo pide, permite *instalar apps de origen desconocido* para tu navegador o gestor de archivos.
3. Abre Wavify y acepta las notificaciones (sirven para ver el progreso de las descargas y controlar la música).

**Requisitos:** Android 8.0 o superior. El APK `arm64-v8a` sirve para casi todos los móviles actuales; el `x86_64` es para emuladores en el PC.

> **¿Por qué ocupa unos 70 MB?** Wavify lleva dentro su propio motor de descargas y conversión de audio, para no depender de servicios externos ni de ninguna cuenta.

## Preguntas frecuentes

**¿Por qué no está en Google Play?**
Google Play no admite apps de este tipo. Wavify se instala directamente desde su APK.

**¿Dónde se guarda mi música?**
En el almacenamiento privado de Wavify, en tu móvil. Si desinstalas la app, se borra con ella.

**Una descarga ha fallado, ¿qué hago?**
Pulsa el botón de reintentar en la pestaña *Descargar*. Si la plataforma de origen ha cambiado algo, Wavify actualiza su motor y lo vuelve a intentar. También puedes forzarlo en *Ajustes → Actualizar el descargador*.

## Compilar desde el código

Wavify está hecho con **Kotlin** y **Jetpack Compose**, con **Media3/ExoPlayer** para la reproducción.

```powershell
git clone https://github.com/RaulDevStack/wavify.git
cd wavify
.\gradlew.bat assembleDebug     # APKs en app\build\outputs\apk\debug\
```

Necesitas un JDK 17 o 21 y el SDK de Android (con la ruta en `local.properties`). Para compilar una versión firmada, crea un `keystore.properties` (no se sube al repositorio) con `storeFile`, `storePassword`, `keyAlias` y `keyPassword`; sin él, la versión *release* se firma con la clave de depuración.

<details>
<summary>Estructura del proyecto</summary>

```
app/src/main/java/app/wavify/
  WavifyApp.kt            Arranque: biblioteca, historial, descargas, búsqueda y reproductor
  data/                   Canciones, listas, ajustes, forma de onda, historial y estadísticas
  download/               Cola de descargas, listas, búsqueda en línea y servicio en segundo plano
  playback/               Servicio de reproducción, conexión con la interfaz y reproducción en línea
  ui/                     Pantallas (Inicio, Biblioteca, Buscar, Descargar, Resumen, Ajustes…),
                          reproductor, gestos, animaciones y tema
```
</details>

## Aviso legal

Wavify es una herramienta para **uso personal**. Descarga únicamente lo que cada usuario elige, desde fuentes accesibles públicamente, al dispositivo del propio usuario.

- **No elude ninguna protección anticopia (DRM).** El contenido protegido no se toca: en su lugar se busca una versión pública disponible.
- **No aloja ni distribuye música.** Este repositorio no contiene audio ni material con derechos de autor.
- Respeta los derechos de autor y las condiciones de uso de cada plataforma. Eres responsable del uso que hagas de la app.
- Wavify no está afiliado, patrocinado ni respaldado por ninguna plataforma de música o vídeo.

## Licencia

Wavify es software libre, publicado bajo la licencia **[GPL-3.0](LICENSE)**. Puedes usarlo, estudiarlo y modificarlo; si distribuyes una versión modificada, debe seguir siendo GPL-3.0 y publicar su código.

Wavify incluye [youtubedl-android](https://github.com/JunkFood02/youtubedl-android) (GPL-3.0), [yt-dlp](https://github.com/yt-dlp/yt-dlp) (Unlicense), FFmpeg, AndroidX Media3, Jetpack Compose y Coil (Apache 2.0).

© 2026 RaulDevStack
