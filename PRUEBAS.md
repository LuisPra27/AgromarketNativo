# Plan de pruebas y entrega

Escrito el 7/11/2026. **Fases 0 y 1 ejecutadas el 8/11/2026; la fase 2 sigue
pendiente.**

| Fase | Qué valida | Estado |
|---|---|---|
| 0 — Backend | Que el backend reconstruido y migrado responde | **Hecha** |
| 1 — Celular físico | Que la migración funciona de punta a punta | **Hecha, 13/13** |
| 2 — APK firmado | Que la app funciona **el día de la entrega** | **Pendiente** |

Las fases 0 y 1 validan la migración y ya está hecho: los 13 casos pasan en
hardware real, y en el camino salieron **seis bugs** que ni compilar ni el
emulador habrían encontrado (§1.4). La fase 2 es la que decide si la app
funciona el día de la entrega, y es la que **no se puede improvisar**, porque
hay que esperar a que Azure propague la huella de firma.

Las fases 0 y 1 se dejan escritas en pasado, con sus resultados, para poder
**repetirlas** cuando el código cambie o haya que demostrarlo ante el tribunal.

---

> **Todos los comandos de este documento son de PowerShell**, no de `cmd`. Abre
> PowerShell en `D:\Agromarket` y lanzalos desde ahi. En `cmd` fallan con
> *"no se reconoce como un comando interno o externo"*, porque `cmd` no sabe
> ejecutar un `.ps1`. Si PowerShell se niega a correr el script:
> `Set-ExecutionPolicy -Scope CurrentUser RemoteSigned`.

## Fase 0 — Backend — **HECHA el 8/11/2026**

Los diez archivos PHP pasaron `php -l` sin errores, la imagen se reconstruyó,
la migración `fcm_token` se aplicó (verificado con `\d usuarios`: la columna se
llama `fcm_token` y no `expo_push_token`) y `GET /api/facultades` devuelve las
seis facultades. Se deja el procedimiento para repetirlo.


El backend **no monta volumen**: los cambios en PHP no existen hasta reconstruir
la imagen. Y cuando hay una migración nueva sin aplicar, esos dos pasos van
juntos y en este orden.

### 0.1 Comprobar la sintaxis antes de reconstruir

Diez archivos PHP cambiaron y ninguno se ha pasado por el intérprete. Esto no
necesita reconstruir nada, usa la imagen que ya existe:

```bash
docker run --rm -v "D:/Agromarket/backend:/app" -w /app --entrypoint php agromarket-backend -l app/Http/Controllers/Api/AuthController.php
```

Repetir con: `app/Http/Controllers/Api/PedidoController.php`,
`app/Http/Controllers/Api/ProductoController.php`,
`app/Models/Usuario.php`, `app/Services/FcmPushService.php`,
`app/Services/PedidoAprobacionService.php`, `app/Events/PedidoListoParaDelivery.php`,
`app/Filament/Resources/UsuarioResource.php`,
`app/Filament/Resources/ProduccionResource.php`, `routes/api.php` y
`database/migrations/2026_11_07_220000_renombrar_expo_push_token_a_fcm_token.php`.

Cada uno tiene que decir `No syntax errors detected`.

### 0.2 Levantar y reconstruir

```bash
.\scripts\docker.ps1 up
```

```bash
.\scripts\backend.ps1 rebuild
```

```bash
.\scripts\backend.ps1 reverb
```

`rebuild` reconstruye la imagen **y** arranca el contenedor. Alternativa más
cómoda: los accesos directos de `D:\Servidores\Agromarket`, que hacen los tres
pasos y abren Docker Desktop si está cerrado.

### 0.3 La migración

```bash
.\scripts\backend.ps1 migrate
```

Renombra `usuarios.expo_push_token` a `fcm_token`. **Sin esto el backend
reconstruido pide una columna que no existe** y cualquier login revienta. No
toca los datos: los tokens guardados ya son de FCM.

Comprobar que de verdad se aplicó:

```bash
docker exec agromarket_db psql -U postgres -d agromarket_fcvt -c "\d usuarios" | findstr token
```

Tiene que salir `fcm_token` y **no** `expo_push_token`.

### 0.4 Que el backend responde

Abrir http://127.0.0.1:8000/admin y entrar a Filament.

```bash
curl http://127.0.0.1:8000/api/facultades
```

Seis facultades en JSON. Si esto va, la red y la base están bien.

> **Si algo falla aquí**, es casi siempre una de dos: la contraseña de Postgres
> viene de un volumen viejo (alinear con `ALTER USER`), o `backend/.env` perdió
> algo. `.env` está en `.gitignore`: lleva `APP_KEY`,
> `FIREBASE_CREDENTIALS_BASE64` y las variables `REVERB_*`.

---

## Fase 1 — Celular físico — **HECHA el 8/11/2026, 13/13**

Ejecutada en un **Infinix X6871** (Android 14, XOS) contra el backend real en la
LAN, con el teléfono y la PC en la misma WiFi. Todos los casos pasan.

El emulador **no servía** para la mitad de esto: el WebSocket no conecta desde
ahí por un problema de IPv6 del propio emulador (`ECONNABORTED ... from /::`),
y quedó confirmado que **no era un bug de la app**.

### 1.1 Preparar (para repetirlo)

1. **IP de la PC en la WiFi**: `ipconfig`. Ojo: si la PC tiene cable **y** WiFi
   hay dos IPv4, y la buena es la del adaptador WiFi. Aquí fueron
   `192.168.100.12` (WiFi) y `.13` (Ethernet).
2. En `D:\Agromarket\local.properties`, `API_HOST=http://ESA_IP:8000`. Va a
   `BuildConfig`, así que **cambiarlo obliga a recompilar**.
3. El celular en la misma WiFi.
4. `.\gradlew installDebug`

> **Trampa que no está en ningún log:** el firewall de Windows bloquea las
> conexiones entrantes por defecto, así que el celular no verá los puertos 8000
> y 8080 aunque todo esté bien en la PC. **Pruébalo antes de culpar a la app**:
> abre `http://ESA_IP:8000/api/facultades` en el navegador *del celular*. Si no
> carga, es el firewall.

`adb` está en `D:\Android\Sdk\platform-tools` y **no** está en el PATH.

### 1.2 Resultado, caso por caso

| # | Qué se probó | Resultado |
|---|---|---|
| 1 | Login con la cuenta institucional | OK. Entra y, sin cédula, cae en Completar perfil |
| 2 | Buscar `plata` en el catálogo | OK. Encuentra "Chifles **plátano** 100g" — las tildes se ignoran |
| 3 | Pedido de **delivery** con comprobante y pin | OK. Llega a Filament con su imagen y su pin |
| 4 | Aprobarlo en Filament **sin tocar el celular** | OK, y el QR apareció **inmediatamente** |
| 5 | Leer ese QR con otro teléfono | OK. Da `13:<hash>` como **texto plano**, que es lo correcto: no es una URL y ningún lector ofrece abrir nada |
| 6 | Pedido de **retiro** y su seguimiento | OK. Sin QR, con la tarjeta del punto de retiro y **4** pasos |
| 7 | Postular a repartidor y aprobarlo | OK. El Perfil y el acceso al modo cambian **sin tocar la app** |
| 8 | Con el Tablero abierto, pasar un pedido a `listo_para_delivery` | OK. La lista se recarga **al instante**, visto en el momento |
| 9 | Aceptar el viaje y ver el pin del cliente | OK. Probado con **varios pines** en sitios distintos: todos caen donde se marcaron |
| 10 | Escanear el QR del cliente | OK. Pasa a `entregado` y el balance sube $0.25 |
| 11 | Escanear en **modo avión** | OK. Se guarda; al reconectar se sincroniza solo y el balance subió a $0.50 |
| 12 | Notificación con la app cerrada | OK. Ver abajo, que tiene matices |
| 13 | Atrás desde la notificación | OK. Deja en **Mis pedidos**, no en el Catálogo |

**Los casos 7, 8 y 11 son los que nunca se habían podido probar**, y son los
tres que más fácil se caen en la demostración. Los tres pasan.

Para ver qué pasa por dentro:

```bash
D:\Android\Sdk\platform-tools\adb logcat -s Realtime:D Push:D
```

### 1.3 Las cuatro situaciones de una notificación

El caso 12 se partió en cuatro, porque "app cerrada" significa cosas distintas:

| Situación | ¿Llega? | Quién la dibuja |
|---|---|---|
| App en primer plano | Sí | `onMessageReceived` (nuestro código) |
| App en segundo plano | Sí | El SDK de Firebase |
| **Cerrada por el usuario** (deslizada de recientes) | **Sí** | El SDK. El sistema **resucita el proceso** para entregarla |
| **Forzar detención** desde Ajustes | **No** | Nadie, hasta que el usuario abra la app a mano |

La última fila es comportamiento de Android, no un fallo del proyecto: el
paquete queda en *stopped state* y no se le entrega nada. Pasa con cualquier
app y **no se puede evitar desde el código**. No hacía falta provocarlo para
comprobarlo.

### 1.4 Lo que salió mal, y que no se habría visto de otra forma

Seis bugs, tres bloqueantes. Están todos en **`PROBLEMAS.md`** con su causa y
su verificación, pero el que justifica esta fase entera es uno:

> **`repartidor/viaje-actual` devolvía `{}` en vez de nada**, porque
> `JsonResponse` convierte un `null` en objeto vacío. El cliente lo leía como
> un pedido real y creía que **siempre** había un viaje en curso, así que el
> Tablero no pedía nunca los disponibles. **El modo repartidor entero era
> inservible.** Hacen falta tres cosas a la vez para verlo —un repartidor
> aprobado, sin viaje en curso, y alguien mirando— y hasta este día no se
> habían juntado nunca.

Eso no lo detecta compilar, ni un test de DTOs, ni el emulador. Lo detecta
alguien usando la app.

Dos cosas más que conviene recordar al repetir las pruebas:

- **Un repartidor no puede entregarse a sí mismo** (`disponibles`, en
  `PedidoController`, excluye `cliente_id == $usuario->id`). Si el Tablero sale
  vacío con un pedido en `listo_para_delivery`, es esto y no un fallo del
  tiempo real. Hace falta un **segundo** usuario cliente.
- Los `adb` se cortan al desconectar el cable, y un `logcat` en segundo plano
  **no sobrevive**. Para una sesión larga es más fiable `adb logcat -d` a
  demanda que dejar uno grabando.

---

## Fase 2 — APK de entrega — **COMPLETA el 8/11/2026**

Esto es lo que puede dejar la app **inservible el día de la entrega**, y ya
está hecho: keystore, los dos hashes en Azure, el `redirect_uri` por variante,
el `signingConfig` y **el APK firmado instalado y ejercitado en el teléfono**.
Con eso quedó verificado R8 en ejecución, que era lo único que no se podía
afirmar compilando.

### 2.1 Crear el keystore, FUERA del repo — **HECHO el 8/11/2026**

```powershell
& "D:\Android Studio\jbr\bin\keytool.exe" -genkeypair -v -keystore "D:\Servidores\Agromarket\agromarket-release.jks" -alias agromarket -keyalg RSA -keysize 2048 -validity 10000
```

Resultado: RSA 2048, `SHA384withRSA`, válido hasta el **26 de marzo de 2054**,
alias `agromarket`, formato **PKCS12** (el predeterminado desde JDK 9, no el
JKS antiguo) con la clave cifrada en AES-256 y PBKDF2.

**Fuera del repo a propósito.** `.gitignore` no cubre `*.jks` ni
`keystore.properties`, así que un keystore dentro de `D:\Agromarket` se puede
subir por accidente, y eso no se arregla borrándolo: queda en el historial y
hay que generar otro y volver a registrar la huella en Azure. La contraseña va
en `local.properties`, que **sí** está en `.gitignore`.

Guarda el `.jks` y la contraseña en algún sitio del que no dependas tú mañana:
si se pierden, **no se puede volver a firmar la misma app**. Android rechaza
una actualización firmada con otra clave, así que habría que desinstalarla de
cada dispositivo. (Si se pierde la contraseña **antes** de registrar la huella
y de instalar nada, no pasa nada: se borra el `.jks` y se genera otro.)

> **`keytool` no está en el PATH.** Ni él ni `openssl`, y el `java` de Oracle
> que sí está en el PATH no trae `keytool` al lado. El que sirve es el del JDK
> de Android Studio, en `D:\Android Studio\jbr\bin\keytool.exe`. Como la ruta
> lleva espacios, en PowerShell hay que invocarlo con `&`.

> **La contraseña, interactiva y nunca en el comando.** Nada de `-storepass`:
> PowerShell guarda el historial en `ConsoleHost_history.txt`, así que quedaría
> escrita en claro en el disco.

> **Formato PKCS12: una sola contraseña.** No admite contraseñas distintas para
> el almacén y para la clave. Cuando pregunte por la de la clave, Intro para
> reutilizar la del almacén.

### 2.2 La huella de firma, en Azure — **HECHO el 8/11/2026**

```powershell
& "D:\Android Studio\jbr\bin\keytool.exe" "-J-Duser.language=en" "-J-Duser.country=US" -list -v -alias agromarket -keystore "D:\Servidores\Agromarket\agromarket-release.jks"
```

De ahí sale la línea `SHA1:` en hexadecimal, y **MSAL la quiere en base64**.
El hash obtenido fue:

| Variante | SHA-1 en base64 |
|---|---|
| debug (`~/.android/debug.keystore`) | `GXvuMlu8mqj/7/LN2H3wXRHRfOU=` |
| release (`agromarket-release.jks`) | `lGIhdAgB/j5Y0RvWE3N7O1lMdMo=` |

En Azure, registro **Agromarket FCVT** → *Autenticación* → *Agregar URI de
redireccionamiento* → plataforma **Android**, paquete
`ec.uleam.fcvt.agromarket` y ese hash. Queda así:

```
msauth://ec.uleam.fcvt.agromarket/lGIhdAgB%2Fj5Y0RvWE3N7O1lMdMo%3D
```

**Añadir, no reemplazar.** Los dos hacen falta: sin el de debug no se puede
desarrollar, sin el de release el APK de entrega no puede iniciar sesión.

Tres trampas de este paso, que es donde se fue el tiempo:

1. **El comando con tuberías de la versión anterior de este documento estaba
   mal**, y era el peor tipo de error porque **no falla, da un hash
   equivocado**. Era
   `keytool -exportcert | openssl sha1 -binary | openssl base64`, y en
   PowerShell las **tuberías son de objetos, no de bytes**: el SHA-1 binario se
   reinterpreta como texto antes de llegar al `base64`. Un hash equivocado en
   Azure significa que el login funciona en debug y falla en la entrega, que es
   justo lo que este paso existe para evitar. Por eso ahora se lee el hex con
   `-list -v` y la conversión a base64 se hace aparte.
2. **`keytool -list -v` revienta en español**, con
   `MissingFormatArgumentException: Format specifier '%2$s'` dentro de
   `withWeakConstraint`: el mensaje traducido de aviso de algoritmo débil tiene
   dos huecos y el código solo pasa uno. Es un bug de localización del JDK, no
   del keystore — llega a leerlo entero y muere al imprimirlo. De ahí los
   `-J-Duser.language=en`, que fuerzan el idioma del JVM.
3. **Esos `-J` hay que ponerlos entre comillas en PowerShell.** Sin comillas,
   PowerShell parte el argumento en dos y `keytool` responde
   *"Opción no permitida: .language=en"*. Con comillas pasa literal.

> Sin la contraseña se puede leer el alias y la fecha de creación, pero sale
> `Certificate chain length: 0`: el **certificado** es la parte cifrada, y es
> justo la que lleva la huella.

### 2.2b La app tiene que mandar el URI correcto

Registrar los dos hashes en Azure **no basta**: Azure los acepta, pero la app
solo manda uno. Hasta el 8/11/2026 el `redirect_uri` estaba escrito a mano en
`src/main`, o sea compartido por las dos variantes, así que un APK de release
habría mandado el URI de **debug** y el login se habría quedado colgado sin
error claro.

Arreglado con un `msal_config.json` **por variante** más un
`manifestPlaceholder` por buildType. El detalle y el porqué están en
ARQUITECTURA.md §7.2; aquí basta con saber que **si alguna vez cambia el
keystore, hay que tocar tres sitios**: Azure, el JSON de esa variante y el
placeholder de `app/build.gradle.kts`.

Verificado el 8/11/2026 sin firmar nada: el APK de release contiene el
`redirect_uri` de release (dentro del APK el archivo aparece como
`res/Fp.json`, porque en release AAPT2 acorta las rutas de recursos) y su
manifest fusionado lleva el `android:path` que le corresponde.

### 2.3 Firmar, instalar y repetir lo esencial — **HECHO el 8/11/2026**

El `signingConfig` ya está en `app/build.gradle.kts` (8/11/2026, ver
ARQUITECTURA.md §4.1b). Lee el keystore y la contraseña de
`local.properties`, y **`assembleRelease` ahora falla con un mensaje claro si
falta alguno** en vez de dejar un APK sin firmar que no se puede instalar.

Lo único que hay que tener en `local.properties`:

```properties
KEYSTORE_FILE=D:/Servidores/Agromarket/agromarket-release.jks
KEYSTORE_PASSWORD=...
```

**Con barras normales**, no invertidas: un `.properties` trata la barra
invertida como carácter de escape y la ruta se corrompe en silencio.

Con eso:

```bash
.\gradlew :app:assembleRelease
```

**Antes de instalar hay que DESINSTALAR la app de debug.** Android se niega a
actualizar un APK con una firma distinta (`INSTALL_FAILED_UPDATE_INCOMPATIBLE`),
y debug y release estan firmados con claves diferentes a proposito. El `-r` de
`adb install` **no** sirve para esto: reinstala, pero no cambia de firma.

```bash
D:\Android\Sdk\platform-tools\adb uninstall ec.uleam.fcvt.agromarket
```

```bash
D:\Android\Sdk\platform-tools\adb install app/build/outputs/apk/release/app-release.apk
```

Desinstalar **borra la sesion, el carrito y la cola de escaneos**, y eso aqui
viene bien: las pruebas empiezan por el login, y de paso se vuelve a registrar
el token de FCM desde cero, que es justo lo que interesa comprobar.

Para volver a debug despues hay que hacer lo mismo al reves: desinstalar el
release primero.

Verificar que el APK quedo bien firmado, antes de tocar el telefono:

```bash
D:\Android\Sdk\build-tools\36.0.0\apksigner.bat verify --print-certs app/build/outputs/apk/release/app-release.apk
```

El `SHA-1 digest` que imprima tiene que ser el del keystore de release
(`946221740801fe3e58d11bd613737b3b594c74ca`), que en base64 es el hash
registrado en Azure. Si no coincide, el login fallara y no sera culpa de R8.

Y volver a pasar los casos **1, 3, 7, 10 y 12** de la fase 1.

> Si **todas** las llamadas de red fallan en release y ninguna en debug, no es
> R8: mira que el `network_security_config.xml` generado lleve el host de
> `API_HOST` (§4.1c de ARQUITECTURA.md). Hasta el 8/11/2026 el permiso de http
> vivia solo en el manifest de debug y el APK de release no podia hablar con el
> backend.

**Esto es lo que verifica R8, y es la mitad que falta.** Que
`assembleRelease` compile solo prueba que R8 no *aborta*. Lo que R8 rompe —un
DTO que deja de deserializar, una clase que se instancia por reflexión y ya no
está— se ve **al ejecutar**. Si algo falla solo en release y no en debug, es R8:
mira `app/build/outputs/mapping/release/` y añade el `-keep` en
`app/src/release/keepRules/msal-tink.keep`.

Los sospechosos eran los DTO de kotlinx.serialization, MSAL y
`pusher-java-client`. **Las tres traian sus propias reglas y no hizo falta
tocar nada**, pero eso es exactamente lo que no se podia afirmar sin
ejecutarlo.

#### Resultado del 8/11/2026

| Caso | Evidencia | Que prueba bajo R8 |
|---|---|---|
| 1 Login | `POST /api/auth/microsoft` | MSAL + la huella de release en Azure |
| — | `POST /api/auth/push-token` | WorkManager, token nuevo tras reinstalar |
| — | `categorias`, `productos`, imagenes | Retrofit, kotlinx.serialization, Coil |
| 3 Pedido | Pedido 15, delivery, con pin y comprobante | Multipart, Photo Picker, mapa |
| 7/9 | `viaje-actual` y luego `disponibles` | El arreglo del 204, tambien en release |
| 10 Escaneo | `repartidor/11/complete`, pedido a `entregado` | **CameraX + ML Kit** |
| — | Balance del repartidor a 1.50 | El incentivo se acredita |
| Tiempo real | Cuatro `broadcasting/auth` | pusher-java-client, los dos canales privados |
| 12 Push | Sin errores de FCM en `laravel.log` | FcmPushService |

> **En release no hay logs de la app.** Los `Log.d` van dentro de
> `if (BuildConfig.DEBUG)` y R8 elimina la rama entera, asi que logcat no
> sirve para diagnosticar. Se mira
> `docker logs agromarket-backend-dev`, que ademas es mejor evidencia: dice
> exactamente que llamo la app y en que orden.

---

## Fase 3 — La demostracion al tutor

El backend corre en el laptop, no en internet, asi que el telefono tiene que
poder verlo. Y hay dos cosas distintas que aqui se llaman "internet":

| Que hace falta | Para que | Se puede evitar |
|---|---|---|
| Internet de verdad | Login de Microsoft y entrega de FCM | El login si, ver abajo. FCM no |
| Red local telefono <-> laptop | Catalogo, pedidos, QR, Reverb | No |

### 3.1 El montaje recomendado: ZeroTier

Hay ZeroTier instalado en el laptop y en el telefono, y es **mejor que el
hotspot** para esto por un motivo concreto: **la IP del laptop en la red
virtual no cambia**.

```
Red ZeroTier : 2873fd00f2e9f0d9
IP del laptop: 10.160.207.179/24
```

Esa IP es la misma en casa, en la universidad o en cualquier sitio, asi que
`API_HOST` se configura **una vez** y el APK se compila **una vez**. Con el
hotspot hay que reconstruir cada vez que la IP cambie, que es justo lo que no
se quiere estar haciendo delante del tutor.

**Lo que hay que hacer una sola vez:**

1. **Poner la interfaz de ZeroTier como red PRIVADA en Windows.** Viene como
   publica, y en ese perfil el firewall bloquea las conexiones entrantes: el
   telefono no veria los puertos 8000 ni 8080. En PowerShell **como
   administrador**:

   ```powershell
   Set-NetConnectionProfile -InterfaceAlias "ZeroTier One [2873fd00f2e9f0d9]" -NetworkCategory Private
   ```

2. En `local.properties`: `API_HOST=http://10.160.207.179:8000`. De ahi salen
   solos `WS_HOST` y el `network_security_config.xml`, asi que no hay nada mas
   que tocar.

3. Reconstruir e instalar: `.\gradlew :app:assembleRelease` y
   `adb install -r app/build/outputs/apk/release/app-release.apk`.

**El dia de la demostracion**, solo hay que comprobar que ZeroTier esta
conectado en los dos lados y que los contenedores estan arriba.

**Lo que ZeroTier NO resuelve:** necesita internet en **los dos** extremos. Si
no hay internet, no hay red virtual y no hay nada. Para ese caso esta el
hotspot (3.2), que funciona sin internet salvo para el login y FCM.

En Android ZeroTier corre como VPN, pero **solo enruta la subred de la red
virtual**, asi que el login de Microsoft y las notificaciones de FCM siguen
saliendo por la conexion normal del telefono.

### 3.2 Plan B: hotspot DEL TELEFONO

**El laptop se conecta al movil, no al reves.** Asi:

- El telefono tiene internet por datos moviles -> MSAL y FCM funcionan.
- El laptop tiene internet **a traves del telefono** -> el backend puede llamar
  a FCM para mandar las notificaciones.
- Los dos estan en la misma red -> el telefono alcanza el backend.

Y, sobre todo, **no se depende del WiFi del sitio**, que es lo que arruina
estas demostraciones: muchas redes institucionales tienen aislamiento de
clientes (AP isolation) y el telefono no ve al laptop aunque los dos esten
conectados. Tampoco hay portal cautivo que estorbe.

Pasos:

1. Activar el **hotspot** en el telefono y conectar el laptop a el.
2. **Windows preguntara si la red es publica o privada: elegir PRIVADA.** Si
   se queda en publica, el firewall bloquea los puertos 8000 y 8080 y el
   telefono no vera nada, aunque todo lo demas este bien. Es el fallo mas
   probable de todo este montaje.
3. `ipconfig` en el laptop y apuntar la **IPv4 del adaptador WiFi**, que ahora
   es la del hotspot (suele ser `192.168.x.x`).
4. Poner esa IP en `API_HOST` de `local.properties`. **Esto obliga a
   reconstruir el APK**, y es la desventaja frente a ZeroTier (3.1).
5. Levantar el backend: `.\scripts\docker.ps1 up`, `.\scripts\backend.ps1 start`
   y `.\scripts\backend.ps1 reverb`. Los dos escuchan en `0.0.0.0`, asi que son
   alcanzables desde la red.
6. Reconstruir e instalar el APK:
   `.\gradlew :app:assembleRelease` y
   `adb install -r app/build/outputs/apk/release/app-release.apk`.
   El `-r` **si** vale aqui, porque release sobre release comparte firma; lo
   que exige desinstalar es pasar de debug a release o al reves.
7. **Comprobar desde el navegador DEL TELEFONO**: `http://ESA_IP:8000/api/facultades`.
   Si no carga, es la red o el firewall, no la app. Comprobarlo antes ahorra
   media hora de buscar en el sitio equivocado.

### 3.3 Si no hay datos moviles

El **login de Microsoft solo necesita internet la primera vez**. La sesion se
guarda en DataStore y no caduca sola, asi que:

> Inicia sesion en casa, con internet, y **no cierres sesion**. En la
> demostracion la app arranca directamente en `Activa` y no vuelve a hablar
> con Microsoft.

Lo que **no** tiene sustituto es FCM: sin internet en el telefono no llega
ninguna notificacion. Si eso pasa, la parte de push se enseña explicando que
el aviso existe y mostrando el `storage/logs/laravel.log` del backend, donde
`FcmPushService` deja constancia del envio. Todo lo demas —pedido, aprobacion,
QR, escaneo, incentivo, tiempo real— funciona sin internet, porque Reverb es
local.

### 3.4 Ensayo general

**Hacer el montaje entero en casa el dia antes**, con el hotspot, no con el
WiFi de casa: es una red distinta, con otra IP y otro perfil de firewall. Un
montaje que funciona en el WiFi de casa **no demuestra** que funcione con el
hotspot.

Apuntar la IP que da el hotspot. Suele repetirse para el mismo laptop, pero si
cambia hay que volver al paso 4, asi que conviene llevar el laptop con todo
listo para reconstruir en cinco minutos.

---

## Lo que queda

Las tres fases estan hechas. Lo que sigue **no es prueba, es trabajo**:

1. **Probar el consentimiento con una cuenta de la ULEAM que nunca haya usado
   la app** (README, punto 2). Las que ya entraron consintieron en su dia,
   asi que no prueban nada. Es lo unico con riesgo real todavia abierto.
2. **Pulsar "Pagar balance" en Filament** con la Billetera abierta en el
   telefono: el balance debe caer a cero y los viajes saltar a "Viajes
   cobrados" solos. Es lo ultimo del flujo de incentivos que no se ha
   ejercitado nunca, porque la tabla `liquidaciones` estaba vacia.
3. Antes de **hospedar**, lo de ARQUITECTURA.md §22: php-fpm con nginx en
   lugar del servidor de desarrollo, y quitar el sondeo.

> **Payphone no esta en esta lista.** Esta **fuera de alcance** porque el tutor
> y los duenos no llegaron a un acuerdo, no es una tarea pendiente. Ver
> ARQUITECTURA.md §21.1.

> El canal `admin.pedidos`, que aparecia aqui como pendiente, **se cerro el
> 9/11/2026** (§17.6).

Y para la demostracion, la fase 3.
