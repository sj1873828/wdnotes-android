# wdnotes

Aplicación Android de notas en Markdown con sincronización WebDAV, almacenamiento local con Room, editor con barra de herramientas Markdown, vista previa HTML/Markdown y notas cifradas con contraseña.

Autor: Ángel

## Versión 1.1 (2026-12-22)

Optimización sin quitar opciones:

- Fuera dependencias y complementos sin uso en el código: Firebase AI, Firebase App Check, Retrofit, Moshi y su conversor, el interceptor de registro de OkHttp, los iconos Compose core duplicados, la vista previa de Compose en producción y los complementos Google Services y Secrets.
- APK de publicación minificada con recorte de recursos y PNG comprimidos, solo `arm64-v8a` y recursos en español e inglés.
- `allowBackup=false`: notas, ajustes e historial no suben a la nube de Google.
- Sin analítica ni informes de fallos; las conexiones que quedan son las que el usuario configura, su servidor WebDAV.
- Firma de depuración automática en GitHub Actions cuando no hay clave de publicación, para poder instalar encima.
- Kotlin incremental y R8 en modo completo, conservando la interfaz JavaScript del WebView de vista previa.
- GitHub Actions genera la APK release en cada cambio en `main` y la publica como descarga pública.

## Compilación

Requiere JDK 17 y el envoltorio de Gradle del repositorio (Gradle 9.3.1):

```bash
bash gradlew --no-daemon assembleRelease
```
