# Agromarket FCVT — cliente Android

Cliente móvil nativo del proyecto Agromarket (ULEAM, FACIVITEC), migrado desde Expo/React Native.
Kotlin + Jetpack Compose + Hilt + Retrofit + kotlinx.serialization, arquitectura MVVM.

Al final, este repositorio se unirá al repositorio principal con
`git subtree add --prefix=android`, conservando el historial.

## Cómo compilar

1. `local.properties` debe tener la IP del backend en la red WiFi, sin `/api` y sin `/` final:

   ```properties
   API_HOST=http://192.168.X.X:8000
   ```

   Si falta, el build falla a propósito. La IP es la IPv4 del adaptador **Wi-Fi** (`ipconfig`), no la
   de un adaptador virtual.

2. Backend levantado. El backend vive en este mismo repo, en `backend/`:

   ```powershell
   ./scripts/docker.ps1 up        # Postgres
   ./scripts/backend.ps1 start    # Laravel en el 8000
   ./scripts/backend.ps1 reverb   # WebSockets en el 8080
   ```

   O más cómodo, el acceso directo **Iniciar Agromarket** de `D:\Servidores\Agromarket`, que
   además abre Docker Desktop si hace falta.

3. Desde Android Studio, o en PowerShell:

   ```powershell
   $env:JAVA_HOME = "D:\Android Studio\jbr"; .\gradlew :app:assembleDebug
   ```

El tráfico http sin cifrar está permitido **solo contra el host de `API_HOST`**, mediante un
`network_security_config.xml` que se genera al compilar; todo lo demás exige TLS. Es una
concesión al backend de desarrollo: cuando este tenga TLS, se borra la tarea `GenerarSeguridadRed`
de `app/build.gradle.kts`.

## Documentación del proyecto

En la raíz se quedan solo dos: `CLAUDE.MD`, que es el contexto, las convenciones, las
decisiones y el estado del avance, y este `README.md`. El resto vive en
[`documentacion/`](documentacion/).

- [`documentacion/ARQUITECTURA.md`](documentacion/ARQUITECTURA.md) — cómo funciona el
  código hoy: qué hace cada pieza, quién la llama y por qué está escrita así. Para
  retomar el proyecto sin releerlo entero.
- [`documentacion/PROBLEMAS.md`](documentacion/PROBLEMAS.md) — los 29 defectos
  encontrados y resueltos, con su causa, por qué no se detectaron antes y cómo se
  verificó el arreglo. Escrito para presentarse.
- [`documentacion/PRUEBAS.md`](documentacion/PRUEBAS.md) — las pruebas. Las fases 0
  (backend), 1 (celular físico, 13/13) y 2 (APK firmado, con R8 probado en ejecución)
  están hechas y escritas en pasado para poder repetirlas.
- [`documentacion/GUION-DEFENSA.md`](documentacion/GUION-DEFENSA.md) — las 16 preguntas
  probables de la defensa, con la respuesta corta y el dato que la respalda.
- [`documentacion/GUIA.md`](documentacion/GUIA.md) — los pasos de la migración por áreas,
  con las trampas de cada uno.
- [`documentacion/APUNTES-FCM-REVERB-AUTH.md`](documentacion/APUNTES-FCM-REVERB-AUTH.md) —
  repaso de FCM, Reverb, los dos tokens y los cuatro estados de sesión, en formato
  «lo que dije / la versión precisa / el dato que lo ancla».

Dentro de esos documentos las referencias cruzadas van por nombre (`ARQUITECTURA.md §21.3`)
y no por ruta, porque todos están en la misma carpeta.

## Seguridad a verificar antes de la entrega

Pendientes conocidos, ninguno bloquea el desarrollo pero muerden al final:

0. ~~**El canal `repartidores` es público.**~~ **Cerrado el 7/11/2026.** En `routes/channels.php`
   estaba declarado con autorización (`estado_repartidor === 'aprobado'`), pero
   `PedidoListoParaDelivery` lo emitía con `Channel(...)`, que en el protocolo de Pusher es un canal
   **público**, y los canales públicos **no se autorizan**: ese callback nunca se ejecutaba, así que
   cualquiera con la clave pública de Reverb podía escuchar los avisos de pedido listo (id, estado,
   método de entrega y total). Ahora el evento usa `PrivateChannel('repartidores')` y el cliente se
   suscribe a `private-repartidores` con `subscribePrivate`.


0.b ~~**`admin.pedidos` es publico y lleva el nombre del cliente dentro.**~~ **Cerrado el 9/11/2026.**
   Era el mismo fallo del punto 0, en el canal de al lado. Los seis eventos de pedido pasan a
   `PrivateChannel` y los listeners de Filament de `echo:` a `echo-private:`. Al cerrarlo salieron dos
   cosas mas: el callback de autorizacion pedia `App\Models\Usuario` cuando el admin del panel entra
   como `App\Models\User` —y `usuarios` no tiene ningun administrador—, asi que no habria autorizado
   ni al admin real; y **nadie escuchaba el canal**, porque no hay ninguna inicializacion de Echo en el
   backend (`resources/js/app.js` contiene `//`). Por eso cerrarlo no rompio nada: los badges del panel
   ya se calculaban solo al cargar la pagina. Detalle en ARQUITECTURA.md §17.6.

1. ~~**Validacion de dominio en el backend.**~~ **Cerrado.** `AuthController` tiene
   `DOMINIOS_INSTITUCIONALES` (`uleam.edu.ec`, `live.uleam.edu.ec`) y `esCorreoInstitucional()`
   compara el dominio **completo** partiendo por la arroba, no con `str_ends_with`, que dejaria
   pasar `atacante@uleam.edu.ec.otrodominio.com`. Devuelve **403** —la cuenta de Microsoft es
   valida, lo que no vale es que no sea de la ULEAM— y es el control real, porque el endpoint
   acepta cualquier token de Graph, venga de la app o de Postman. Complementariamente,
   `msal_config.json` ya no usa `common`: apunta al inquilino de la ULEAM
   (`31a17900-7589-4cfc-b11a-f4e83c27b8ed`, verificado contra el endpoint publico de
   descubrimiento de Microsoft).

2. **Huella de firma del APK de entrega en Azure.** **Hecho el 8/11/2026.** El keystore de
   release vive **fuera del repo**, en `D:\Servidores\Agromarket\agromarket-release.jks`, porque
   `.gitignore` no cubre `*.jks` ni `keystore.properties` y un keystore subido por accidente no se
   arregla borrandolo: hay que generar otro y volver a registrar la huella.

   En Azure hay ahora **dos** URI de redireccion de Android, y los dos hacen falta: el hash va
   dentro del URI, y debug y release se firman con claves distintas.

   | Variante | Hash SHA-1 en base64 |
   |---|---|
   | debug (`~/.android/debug.keystore`) | `GXvuMlu8mqj/7/LN2H3wXRHRfOU=` |
   | release (`agromarket-release.jks`) | `lGIhdAgB/j5Y0RvWE3N7O1lMdMo=` |

   La app manda el que toca gracias al `msal_config.json` por variante y al `manifestPlaceholder`
   de `build.gradle.kts` (ver ARQUITECTURA.md §7.2). Verificado: el APK de release contiene el
   `redirect_uri` de release y su manifest fusionado el `android:path` que le corresponde.

   **Queda una cosa por hacer aqui:** firmar de verdad el APK. Hace falta un `signingConfig` que
   lea la contrasena de `local.properties` (que **si** esta en `.gitignore`), porque hoy
   `assembleRelease` produce `app-release-unsigned.apk`.

   Pendiente tambien, y ajeno a la firma: el aviso de Azure *"End users cannot grant consent to
   newly registered multitenant apps without verified publishers"*. Las cuentas que ya entraron
   consintieron en su dia —incluso desde el Expo, porque es el **mismo** `client_id`—, asi que no
   prueban nada. **Hay que probar con una cuenta de la ULEAM que nunca haya usado la app**; si le
   sale la pantalla de consentimiento y puede aceptar, el tema esta cerrado.

3. ~~**Reglas de R8 para el build de release.**~~ **Cerrado el 8/11/2026**, verificado EN EJECUCION con el APK firmado: login, catalogo, pedido con comprobante, escaneo del QR y los dos canales privados funcionan bajo R8, y no hizo falta ninguna regla propia mas alla de los -dontwarn de Tink. Lo que sigue abajo se deja por las trampas del DSL. Hecho a nivel de build el 7/11/2026:
   `optimization { enable = true }` y `assembleRelease` compila, con `missing_rules.txt` vacío. Las
   únicas reglas propias son cinco `-dontwarn` de `com.google.crypto.tink`, en
   `app/src/release/keepRules/msal-tink.keep`; kotlinx.serialization, Retrofit, Hilt, MSAL y
   pusher-java traen las suyas en su `META-INF/proguard`. **Lo que falta es verificarlo en
   ejecución**: lo que R8 rompe se ve con el APK de release instalado, no al compilar, así que esto
   va junto con la firma del punto 2.

   Tres trampas del DSL de AGP 9.3.3, por si hay que volver: `optimization.keepRules { file("...") }`
   **no añade reglas propias** (la interfaz `KeepRules` no tiene ningún `file()`, así que eso
   resuelve al `Project.file()` de Gradle y el bloque descarta el resultado, compilando sin avisar);
   el sitio correcto es la **carpeta** `app/src/release/keepRules/`; y dentro, la extensión tiene que
   ser **`.keep`**, no `.pro`. Para escribir reglas: activar sin ninguna, compilar, y leer el
   `app/build/outputs/mapping/release/missing_rules.txt` que genera AGP.
