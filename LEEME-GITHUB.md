# 📱 Compilar el APK en GitHub (desde el móvil, sin Mac)

GitHub compilará el APK por ti en la nube. Solo tienes que subir estos
archivos una vez. Sigue los pasos con el dedo, no hace falta terminal.

---

## PASO 1 — Crear cuenta en GitHub (si no tienes)

Entra a **github.com** desde el navegador del móvil y regístrate (gratis).

---

## PASO 2 — Crear un repositorio nuevo

1. Toca el **+** arriba a la derecha → **New repository**
2. Nombre: `oswaldobonettitv` (o el que quieras)
3. Déjalo en **Public** (o Private, da igual)
4. NO marques "Add a README"
5. Toca **Create repository**

---

## PASO 3 — Subir los archivos

En la página del repo vacío verás un enlace que dice
**"uploading an existing file"**. Tócalo.

1. Descomprime el ZIP `OswaldoBonettiTv-GITHUB` en tu móvil
   (con cualquier app de archivos, o Files).
2. Selecciona TODO el contenido de la carpeta `SenalPlayer`
   (que se vean las carpetas `app`, `gradle`, `.github`, y los
   archivos `build.gradle`, `settings.gradle`, `gradlew`, etc.)
3. Arrástralos / súbelos a la caja de GitHub.
4. Abajo, toca **Commit changes**.

⚠️ IMPORTANTE: sube el CONTENIDO de la carpeta SenalPlayer,
   NO la carpeta SenalPlayer completa. En la raíz del repo
   deben quedar directamente: app/  gradle/  .github/  build.gradle ...

---

## PASO 4 — GitHub compila solo

Apenas subas los archivos, GitHub empieza a compilar automáticamente.

1. Toca la pestaña **Actions** (arriba)
2. Verás un proceso llamado "Compilar APK" corriendo (círculo amarillo)
3. Espera 3-5 minutos. Cuando el círculo se ponga **verde ✓**, listo.

---

## PASO 5 — Descargar tu APK

1. Toca el proceso verde terminado
2. Baja hasta la sección **Artifacts**
3. Toca **OswaldoBonettiTv-APK** para descargarlo
4. Se baja un .zip que contiene tu **app-debug.apk**
5. Descomprímelo e instálalo en la TV / móvil

---

## Para futuras versiones

Cuando quieras una app nueva, solo reemplaza los archivos en GitHub
(botón editar / subir de nuevo) y GitHub recompila solo. El APK nuevo
aparece en Actions → Artifacts.

Si el botón de "compilar" no arranca solo: pestaña Actions →
"Compilar APK" → botón **Run workflow**.
