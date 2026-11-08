# Plan de pruebas y entrega

Escrito el 7/11/2026, para ejecutar en la mañana del 8.

Todo el código está escrito y las dos variantes compilan (`assembleDebug` y
`assembleRelease`). Lo que falta **no es código, es ejecución**: el backend sin
reconstruir, las pruebas en celular físico y el APK firmado. Este documento es
el orden en que hay que hacerlo, porque cada fase depende de la anterior.

Las fases 0 y 1 son las que validan la migración. La fase 2 es la que decide si
la app funciona **el día de la entrega**, y es la que no se puede improvisar.

---

> **Todos los comandos de este documento son de PowerShell**, no de `cmd`. Abre
> PowerShell en `D:\Agromarket` y lanzalos desde ahi. En `cmd` fallan con
> *"no se reconoce como un comando interno o externo"*, porque `cmd` no sabe
> ejecutar un `.ps1`. Si PowerShell se niega a correr el script:
> `Set-ExecutionPolicy -Scope CurrentUser RemoteSigned`.

## Fase 0 — Backend (15 min, en la PC)

El backend **no monta volumen**: los cambios en PHP no existen hasta reconstruir
la imagen. Y hay una migración nueva sin aplicar, así que estos dos pasos van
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
.\scriptsackend.ps1 rebuild
```

```bash
.\scriptsackend.ps1 reverb
```

`rebuild` reconstruye la imagen **y** arranca el contenedor. Alternativa más
cómoda: los accesos directos de `D:\Servidores\Agromarket`, que hacen los tres
pasos y abren Docker Desktop si está cerrado.

### 0.3 La migración

```bash
.\scriptsackend.ps1 migrate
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

## Fase 1 — Celular físico (1–2 h)

El emulador **no sirve** para la mitad de esto. El WebSocket no conecta desde
ahí por un problema de IPv6 del propio emulador (`ECONNABORTED ... from /::`),
y no es un bug de la app.

### 1.1 Preparar

1. **IP de la PC en la WiFi**: `ipconfig`, y buscar la IPv4 del adaptador WiFi.
2. En `D:\Agromarket\local.properties`, poner `API_HOST=http://ESA_IP:8000`.
   Va a `BuildConfig`, así que **cambiar esto obliga a recompilar**.
3. **El celular en la misma WiFi.**
4. **Desinstalar del celular `com.example.agromarket`**, la app vieja del
   proyecto base: el sistema la ve como otra app distinta.
5. `.\gradlew installDebug`

> **Trampa que no está en ningún log:** el firewall de Windows bloquea las
> conexiones entrantes por defecto, así que el celular no verá los puertos 8000
> y 8080 aunque todo esté bien en la PC. **Pruébalo antes de culpar a la app**:
> abre `http://ESA_IP:8000/api/facultades` en el navegador *del celular*. Si no
> carga, es el firewall, no el código.

`adb` está en `D:\Android\Sdk\platform-tools` y **no** está en el PATH.

### 1.2 Lo que hay que probar, y qué prueba cada cosa

Antes hace falta una cuenta real `@live.uleam.edu.ec` (el login es solo
Microsoft) y, para el modo repartidor, aprobar su postulación en Filament.

| # | Qué hacer | Qué tiene que pasar | Qué prueba |
|---|---|---|---|
| 1 | Entrar con la cuenta institucional | Entra; si no tiene cédula, cae en Completar perfil | MSAL + la validación de dominio |
| 2 | Catálogo: buscar `platano` | Encuentra **plátano** | `util/Texto.kt` (tildes) |
| 3 | Pedido de **delivery** con comprobante y pin en el mapa | Llega a Filament con su imagen y su pin | multipart + el mapa |
| 4 | Aprobarlo en Filament **sin tocar el celular** | A los ~10 s aparece el QR solo | el polling de Seguimiento |
| 5 | Leer ese QR con un lector externo | Dice `{id}:{hash}` | `util/Qr.kt` |
| 6 | Pedido de **retiro**, y abrir su seguimiento | **NO** sale QR, sale la tarjeta del punto de retiro, y la línea de tiempo tiene **4** pasos | el arreglo del 7/11 |
| 7 | Postular a repartidor y aprobarlo en Filament | El Perfil y el acceso al modo cambian **sin tocar nada** | `private-usuario.{id}` → `refrescarUsuario()` |
| 8 | Con el Tablero abierto, pasar un pedido a `listo_para_delivery` | La lista se recarga sola | `private-repartidores` |
| 9 | Aceptar un viaje y ver el pin del cliente | Se ve el mapa en modo lectura | `MapaCampus` sin `onPinCambiado` |
| 10 | Escanear el QR del cliente | Pasa a entregado y **sube el balance** | el ciclo completo |
| 11 | Repetir el escaneo en **modo avión** | Se guarda; al quitar el modo avión se sincroniza solo | la cola offline (WorkManager) |
| 12 | Aprobar un pedido en Filament con la app **cerrada** | Llega la notificación, y al tocarla abre **ese** pedido | FCM + `DestinoPush` |
| 13 | Atrás desde ahí | Deja en **Mis pedidos**, no en el Catálogo | los dos saltos de navegación |

Los **7, 8 y 11** son los que nunca se han podido probar. Son también los tres
que más fácil se caen en la demostración.

Para ver qué pasa por dentro:

```bash
D:\Android\Sdk\platform-tools\adb logcat -s Realtime:D Push:D
```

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

## Si solo hay tiempo para una cosa

La **fase 0**, porque sin ella no hay backend; y de la fase 1, los casos **7, 8
y 11**, que son los únicos que no se han visto funcionar nunca.

La fase 2 puede esperar un día, pero **no** puede esperar al día de la entrega.
