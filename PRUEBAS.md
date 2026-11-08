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

Seis bugs, tres bloqueantes. Están arreglados y explicados en
`ARQUITECTURA.md` §21.3, pero el que justifica esta fase entera es uno:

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

## Fase 2 — APK de entrega (1 h)

Esto es lo que puede dejar la app **inservible el día de la entrega**, y lo que
no se puede hacer a última hora, porque hay que esperar a que Azure propague.

### 2.1 Crear el keystore, FUERA del repo

```bash
keytool -genkeypair -v -keystore D:/Servidores/Agromarket/agromarket-release.jks -alias agromarket -keyalg RSA -keysize 2048 -validity 10000
```

**Fuera del repo a propósito.** `.gitignore` no cubre `*.jks` ni
`keystore.properties`, así que un keystore dentro de `D:\Agromarket` se puede
subir por accidente, y eso no se arregla borrándolo: hay que generar otro y
volver a registrar la huella en Azure. La contraseña va en `local.properties`,
que **sí** está en `.gitignore`.

Guarda el `.jks` y la contraseña en algún sitio del que no dependas tú mañana:
si se pierden, no se puede volver a firmar la misma app.

### 2.2 La huella de firma, en Azure

```bash
keytool -exportcert -alias agromarket -keystore D:/Servidores/Agromarket/agromarket-release.jks | openssl sha1 -binary | openssl base64
```

Eso da el hash que MSAL usa en el redirect URI. En el registro de Azure
"Agromarket FCVT", plataforma Android, añadir un **segundo** URI con el paquete
`ec.uleam.fcvt.agromarket` y ese hash (hoy solo está registrada la huella del
keystore de **debug** de esta máquina).

Hay que añadirlo, no reemplazarlo: si quitas el de debug, dejas de poder
desarrollar.

### 2.3 Firmar, instalar y repetir lo esencial

Con `signingConfig` apuntando al keystore y la contraseña leída de
`local.properties`:

```bash
.\gradlew :app:assembleRelease
```

```bash
D:\Android\Sdk\platform-tools\adb install -r app/build/outputs/apk/release/app-release.apk
```

Y volver a pasar los casos **1, 3, 7, 10 y 12** de la fase 1.

**Esto es lo que verifica R8, y es la mitad que falta.** Que
`assembleRelease` compile solo prueba que R8 no *aborta*. Lo que R8 rompe —un
DTO que deja de deserializar, una clase que se instancia por reflexión y ya no
está— se ve **al ejecutar**. Si algo falla solo en release y no en debug, es R8:
mira `app/build/outputs/mapping/release/` y añade el `-keep` en
`app/src/release/keepRules/msal-tink.keep`.

Los sospechosos, por orden: los DTO de kotlinx.serialization, MSAL y
`pusher-java-client`. Las tres traen sus propias reglas, así que lo más probable
es que no haya nada que hacer, pero es exactamente lo que no se puede afirmar
sin ejecutarlo.

---

## Lo único que queda

La **fase 2**, y dentro de ella lo que de verdad importa es que **R8 no se ha
verificado nunca en ejecución**. Que `assembleRelease` compile solo prueba que
R8 no aborta; lo que R8 rompe —un DTO que deja de deserializar, una clase que
se instancia por reflexión y ya no está— se ve con el APK instalado y
corriendo.

Orden sugerido, porque hay una espera en medio:

1. Crear el keystore (2.1) y sacar la huella (2.2).
2. **Registrarla en Azure y esperar** a que propague. Esto es lo que no se
   puede hacer a última hora.
3. Firmar, instalar y repasar los casos 1, 3, 7, 10 y 12 (2.3).

Si el login falla solo en release, es la huella de Azure. Si falla otra cosa
solo en release, es R8.
