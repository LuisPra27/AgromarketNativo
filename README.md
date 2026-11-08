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

El tráfico http sin cifrar está permitido **solo en debug** (`app/src/debug/AndroidManifest.xml`).

## Documentación del proyecto

- `CLAUDE.md` — contexto, convenciones, decisiones y estado del avance.
- `GUIA.md` — los pasos de la migración por áreas, con las trampas de cada uno.
- `ARQUITECTURA.md` — cómo funciona el código hoy: qué hace cada pieza, quién la
  llama y por qué está escrita así. Para retomar el proyecto sin releerlo entero.

## Seguridad a verificar antes de la entrega

Pendientes conocidos, ninguno bloquea el desarrollo pero muerden al final:

0. **El canal `repartidores` es público.** En `routes/channels.php` está declarado con autorización
   (`estado_repartidor === 'aprobado'`), pero `PedidoListoParaDelivery` lo emite con `Channel(...)`,
   que en el protocolo de Pusher es un canal **público**: los canales públicos no se autorizan, así
   que ese callback **nunca se ejecuta**. Cualquiera que conozca la clave pública de Reverb puede
   escuchar los avisos de pedido listo (id, estado, método de entrega y total). Aceptable en el MVP
   porque no hay datos personales, pero el arreglo es de una línea: cambiarlo a
   `PrivateChannel('repartidores')`, que entonces sí pasa por el callback. El cliente Android
   tendría que suscribirse como `private-repartidores`.


1. **Validación de dominio en el backend.** `AuthController::microsoft` acepta el correo que
   devuelva Microsoft Graph sin comprobar el dominio, así que hoy **cualquier cuenta Microsoft**
   (incluida una personal de Hotmail) puede registrarse como cliente. El login solo con Microsoft se
   eligió justamente para limitar la app a gente de la ULEAM, y ese control tiene que estar en el
   servidor: el endpoint acepta cualquier token de Graph que le manden, venga de la app o de Postman.
   Arreglo: rechazar con 403 si el correo no termina en `@live.uleam.edu.ec` ni `@uleam.edu.ec`.
   Complementario, no sustituto: usar el tenant de la ULEAM en MSAL en vez de `common`.

2. **Huella de firma del APK de entrega en Azure.** El redirect URI de MSAL está atado al paquete
   **y a la huella de firma**. Hoy solo está registrada la del keystore de debug de esta máquina.
   Cuando se firme el APK final habrá que añadir su hash como segundo URI de redirección, o el login
   funcionará en desarrollo y fallará en la entrega.

3. **Reglas de R8 para el build de release.** La optimización está desactivada
   (`optimization { enable = false }`). Al activarla, kotlinx.serialization y Retrofit necesitan sus
   reglas de *keep*, o la app compila y revienta en ejecución al parsear la primera respuesta.

4. **El deep link de Payphone no está registrado**, y así debe seguir mientras el pago con tarjeta
   quede fuera del alcance. Un `intent-filter` para `agromarket://payphone-redirect` es superficie de
   ataque: cualquier app del dispositivo podría lanzar ese enlace contra esta. Solo se añade el día
   que se implemente el flujo.
