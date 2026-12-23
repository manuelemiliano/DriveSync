# DriveSync

Aplicación nativa de Android para sincronizar carpetas locales de tu dispositivo con **Google Drive**, desarrollada en Kotlin y Jetpack Compose.

## Características

- **5 modos de sincronización:**
  - **Bidireccional (`TWO_WAY`):** Mantiene sincronizados los cambios en ambas direcciones.
  - **Espejo local → Drive (`MIRROR_LOCAL_TO_DRIVE`):** Replica exactamente tu carpeta local en Google Drive.
  - **Espejo Drive → local (`MIRROR_DRIVE_TO_LOCAL`):** Replica exactamente la carpeta de Google Drive en tu dispositivo.
  - **Solo subida (`UPLOAD_ONLY`):** Sube archivos nuevos o modificados sin borrar en Drive.
  - **Solo descarga (`DOWNLOAD_ONLY`):** Descarga archivos nuevos o modificados sin borrar localmente.
- **Resolución de conflictos:** Más reciente gana (`NEWEST_WINS`), copia de conflicto renombrada (`RENAME_CONFLICT_COPY`), local gana (`LOCAL_WINS`) o remoto gana (`REMOTE_WINS`).
- **Soporte multicuenta:** Vincula una o más cuentas de Google mediante Credential Manager / OAuth 2.0 y elige el nivel de permisos (`drive` o `drive.file`).
- **Sincronización automática en segundo plano:** Programación con WorkManager (manual, cada 15 min, 1 h, 6 h, 12 h o 24 h) con filtros opcionales de **solo Wi-Fi**, **solo mientras carga** e **inclusión de subcarpetas**.
- **Almacenamiento seguro y registros:** Uso de Storage Access Framework (SAF) para carpetas locales e historial detallado de eventos y progreso en Room.

## Requerimientos

### Para usar la app
- Dispositivo con **Android 7.0 (API 24)** o superior (`targetSdk 37`).
- Una cuenta de Google con acceso a Google Drive.

### Para compilar desde el código fuente
- **Android Studio** (compatible con Kotlin y Jetpack Compose) y **JDK 11** o superior.
- Un **OAuth 2.0 Web Client ID** configurado en Google Cloud Console con la **Google Drive API** habilitada.
- Archivo `.env` en la raíz del proyecto con tu `GOOGLE_WEB_CLIENT_ID` (puedes tomar [`.env.example`](.env.example) como plantilla).

## Disponibilidad

El código fuente de **DriveSync** está disponible públicamente en GitHub:

- Repositorio: https://github.com/manuelemiliano/DriveSync

Cualquier persona puede descargar, compilar, usar, modificar y distribuir esta aplicación libremente bajo los términos de su licencia.

## Privacidad

DriveSync solo sincroniza tus archivos con tu propio Google Drive sin recolectar datos. Consulta [PRIVACY.md](PRIVACY.md) para más detalles.

## Licencia

Este proyecto se distribuye bajo la **Licencia MIT**. Cualquier persona es libre de usarlo, copiarlo, modificarlo, fusionarlo, publicarlo o distribuirlo, con o sin fines comerciales, manteniendo el aviso de copyright y licencia correspondiente.
