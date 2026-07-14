# SEÑAL — App nativa Android / Android TV / Fire TV

Plataforma IPTV premium (ExoPlayer/Media3) optimizada para control remoto
(D-pad): Android TV, Google TV, Fire TV Stick, Nvidia Shield, Xiaomi TV Box.
La app solo consume la API REST propia — nunca habla con Xtream ni guarda
usuario/contraseña del proveedor (ver `API_CONTRACT.md`).

## Ventajas
- ExoPlayer: decodificación por hardware, HLS/TS directo
- Control remoto (D-pad) nativo: foco fluido garantizado
- Calidad, audio, subtítulos, relación de aspecto y velocidad configurables
- Catálogo paginado con scroll infinito: no se congela con 50.000+ canales
- Caché de categorías, EPG e imágenes para carga instantánea

## Compilar
    echo "sdk.dir=$ANDROID_HOME" > local.properties
    gradle wrapper --gradle-version 8.2
    ./gradlew assembleDebug

APK: app/build/outputs/apk/debug/app-debug.apk

## Cambiar la URL del servidor
Edita UNA línea en app/src/main/java/io/ganadores/senal/player/ApiClient.java:
    public static final String BASE_URL = "http://185.192.20.245:3000";

## Controles en la TV
- Flechas: moverse entre categorías, canales y secciones (foco morado/turquesa)
- OK: seleccionar / reproducir
- Dentro de TV en vivo: ARRIBA/ABAJO = zapping, ATRÁS = mostrar panel u ocultar
- Dentro del reproductor: OK = controles, botones de Calidad/Audio/Subtítulos/Aspecto/Velocidad
