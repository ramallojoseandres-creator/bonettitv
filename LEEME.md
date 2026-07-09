# Señal Player — App nativa Android / Android TV

Reproductor IPTV NATIVO (ExoPlayer) conectado a tu backend Señal.
Las fuentes las controlas desde tu panel web — la app solo consume.

## Ventajas vs el APK WebView anterior
- ExoPlayer: decodificación por hardware, reproduce .ts y .m3u8 directo
- Control remoto (D-pad) nativo del sistema: foco fluido garantizado
- Sin CORS, sin problemas de proxy
- Zapping con flechas ARRIBA/ABAJO dentro del reproductor
- Respeta tus usuarios, sesiones simultáneas y expiración de cuentas

## Compilar (mismo entorno que ya tienes en la Mac)
    cd SenalPlayer
    echo "sdk.dir=$ANDROID_HOME" > local.properties
    gradle wrapper --gradle-version 8.2
    ./gradlew assembleDebug

APK: app/build/outputs/apk/debug/app-debug.apk

## Cambiar la URL del servidor
Edita UNA línea en app/src/main/java/io/ganadores/senal/player/ApiClient.java:
    public static final String BASE_URL = "http://87.121.52.23:3000";

## Controles en la TV
- Flechas: moverse entre categorías y canales (foco naranja)
- OK sobre un canal: reproducir
- Dentro del player: ARRIBA/ABAJO = cambiar canal, OK = controles, ATRÁS = volver
