# Agromarket FCVT — cómo funciona el código

Documento de referencia para retomar el proyecto sin releerlo entero. Describe
**qué hace cada pieza, quién la llama y por qué está escrita así**.

- `CLAUDE.md` → contexto, decisiones y bitácora de avance.
- `GUIA.md` → los pasos de la migración, en orden, con sus trampas.
- `PROBLEMAS.md` → lo que estaba mal y como se arreglo.
- **Este archivo** → el código tal como está hoy, por capas.

Última revisión: 8 de noviembre de 2026, leyendo el repo completo
(78 archivos Kotlin / 6.726 líneas, más el backend Laravel).

Ese día se probó la app entera en celular físico y salieron **seis bugs
reales**, tres de ellos bloqueantes; están en §21.3 con enlace a la sección que
los explica. Lo que falta para la entrega es la **fase 2** de `PRUEBAS.md`
(§21.5).

---

## Índice

1. [Mapa de un minuto](#1-mapa-de-un-minuto)
2. [Las tres piezas y cómo se hablan](#2-las-tres-piezas-y-cómo-se-hablan)
3. [Arranque: qué corre primero](#3-arranque-qué-corre-primero)
4. [Capa de red](#4-capa-de-red)
5. [DTOs y serialización](#5-dtos-y-serialización)
6. [Sesión: el corazón de la app](#6-sesión-el-corazón-de-la-app)
7. [Login con Microsoft](#7-login-con-microsoft)
8. [Navegación: dos modos, dos NavHost](#8-navegación-dos-modos-dos-navhost)
9. [Catálogo y carrito](#9-catálogo-y-carrito)
10. [Checkout](#10-checkout)
11. [Mis pedidos y seguimiento](#11-mis-pedidos-y-seguimiento)
12. [Perfil y postulación](#12-perfil-y-postulación)
13. [Modo repartidor](#13-modo-repartidor)
14. [Notificaciones push (FCM)](#14-notificaciones-push-fcm)
15. [Tiempo real (Reverb)](#15-tiempo-real-reverb)
16. [Utilidades y componentes compartidos](#16-utilidades-y-componentes-compartidos)
17. [El backend](#17-el-backend)
18. [Ciclo de vida completo de un pedido](#18-ciclo-de-vida-completo-de-un-pedido)
19. [Entorno de desarrollo](#19-entorno-de-desarrollo)
20. [Mapa de archivos](#20-mapa-de-archivos)
21. [Decisiones y deuda](#21-decisiones-y-deuda)
22. [Escalabilidad: hasta dónde aguanta](#22-escalabilidad-hasta-dónde-aguanta)

---

## 1. Mapa de un minuto

Si solo lees una sección, que sea esta.

**La app tiene un único punto de decisión**: `MainActivity.Raiz()` mira
`EstadoSesion` y dibuja una de cuatro cosas: rueda de carga, login, completar
perfil, o la app entera. No hay rutas de login en el NavHost; el estado de
sesión *es* el enrutador de ese primer nivel.

**El modo repartidor no es un destino, es un modo.** Hay dos NavHost
independientes (`NavegacionCliente` y `NavegacionRepartidor`), cada uno con su
propia pila, y `MainActivity` alterna entre ellos con un booleano.

**Todo lo compartido vive en `data/` como `@Singleton` de Hilt** y se expone con
`StateFlow`: la sesión, el carrito, el cliente de WebSocket, el token de push.
Las pantallas nunca hablan entre ellas; hablan con esos repositorios.

**Ningún ViewModel guarda estado que otro necesite.** El balance del repartidor,
por ejemplo, se *deriva* de la sesión en dos sitios (Perfil y Billetera), así
que no pueden mostrar números distintos.

**El backend es la autoridad.** La app replica reglas (stock, quién puede
postular) solo para no ofrecer botones que fallarían; la validación de verdad
está siempre en Laravel.

---

## 2. Las tres piezas y cómo se hablan

```
┌─────────────────────────┐
│   App Android (Kotlin)  │
│  Compose + Hilt + MVVM  │
└───┬──────────┬──────┬───┘
    │ HTTPS    │ WS   │ FCM (entrante)
    │ /api/    │ 8080 │
┌───▼──────────▼───┐  │   ┌──────────────────┐
│  Laravel 13      │  │   │ Firebase Cloud   │
│  Sanctum         │  └───│   Messaging      │
│  + Filament      │──────▶ (saliente)      │
└───┬──────────────┘      └──────────────────┘
    │                 ┌──────────────┐
    ├─────────────────│ Reverb (WS)  │
    │                 └──────────────┘
┌───▼───────────┐
│  PostgreSQL   │  puerto 5433 en el host
└───────────────┘
```

Cuatro canales de comunicación, y conviene no confundirlos porque **cada uno
transporta cosas distintas**:

| Canal | Dirección | Qué lleva | Si se cae |
|---|---|---|---|
| **HTTP `/api/`** | app → backend | Todo lo que la app pide o envía | La app no funciona |
| **Reverb (WebSocket)** | backend → app | "Mira otra vez", sin datos útiles | Nada se rompe; la app usa polling |
| **FCM** | backend → app | Avisos cuando la app está cerrada | No hay notificaciones |
| **Filament (web)** | navegador del admin | Aprobar pedidos y postulaciones | No se puede administrar |

El dato importante: **el tiempo real y el push son opcionales**. Si los dos
fallan, la app sigue siendo usable porque cada pantalla que necesita datos
frescos los pide por HTTP en un bucle. Eso fue deliberado.

---

## 3. Arranque: qué corre primero

El orden importa y no es obvio, porque hay tres inicializadores que no se ven
en el código de la app.

### 3.1 `AgromarketApp` — `AgromarketApp.kt`

Anotada con `@HiltAndroidApp` y registrada en el manifest con `android:name`.
Sin eso, Hilt no genera nada y la app revienta al primer `@Inject`.

Hace dos cosas:

1. **Crea el canal de notificaciones** `"pedidos"` en `onCreate`. Desde API 26
   toda notificación pertenece a un canal, y **si el canal no existe la
   notificación se descarta en silencio** — sin error, sin log. Crearlo es
   idempotente, así que se ejecuta en cada arranque sin problema.
   > Trampa: la importancia de un canal **solo se puede bajar** una vez creado
   > en el dispositivo. Si subes `IMPORTANCE_HIGH` a algo mayor, el sistema
   > ignora el cambio hasta que el usuario desinstale la app.

2. **Implementa `Configuration.Provider`** y entrega una `HiltWorkerFactory`.
   Esto es lo que permite que `SincronizarEscaneosWorker` reciba dependencias
   inyectadas. Va emparejado con una línea del manifest que **quita el
   inicializador automático de WorkManager**; si falta una de las dos cosas, la
   app compila y falla en ejecución.

### 3.2 Los inicializadores invisibles

- **`FirebaseInitProvider`** — lo mete el SDK de Firebase por manifest merger.
  Arranca Firebase antes que tu `Application`. Es independiente del
  `InitializationProvider` de androidx.startup, y por eso quitar solo el nodo
  de WorkManager no rompe FCM. Quitar el provider entero **sí dejaría FCM
  muerto sin un solo error**.
- **`installSplashScreen()`** — en `MainActivity.onCreate`, **antes** de
  `super.onCreate()`. Tiene que engancharse al arranque de la ventana.

### 3.3 `MainActivity` — `MainActivity.kt`

`@AndroidEntryPoint`, `launchMode="singleTop"`. Una sola Activity para toda la
app; Compose hace el resto.

`Raiz()` es el único `when` sobre `EstadoSesion`:

| Estado | Qué dibuja |
|---|---|
| `Cargando` | `PantallaCargando()` — rueda, mientras DataStore se lee |
| `SinSesion` | `LoginScreen()` |
| `PerfilIncompleto` | `CompletarPerfilScreen()` — entró con Microsoft pero no tiene cédula |
| `Activa` | Pide permiso de notificaciones y dibuja uno de los dos NavHost |

En la rama `Activa` viven tres piezas de estado:

```kotlin
var enModoRepartidor by rememberSaveable { mutableStateOf(false) }
val esRepartidor = actual.usuario.estadoRepartidor == EstadoRepartidor.APROBADO
var destinoPush by rememberDestinoPush()
```

`rememberSaveable` sobrevive a la rotación; `esRepartidor` es la guarda (sin
ella, cualquiera entraría al modo repartidor).

### 3.4 `rememberDestinoPush()` — el detalle fino

Vigila el `Intent` de la Activity por **dos caminos**, porque son dos
situaciones distintas:

- **App cerrada** → el Intent llega en `actividad.intent` al construirse.
- **App viva** → llega por `onNewIntent`, escuchado con `addOnNewIntentListener`
  dentro de un `DisposableEffect`.

Y **vacía los extras** con `replaceExtras(null)` justo después de leerlos. Sin
eso, una rotación o una recreación del proceso volvería a abrir el mismo
pedido, porque el Intent original sigue ahí.

El patrón: **`MainActivity` solo decide el modo**; el NavHost correspondiente
navega y avisa con `onDestinoConsumido()`, que pone el estado en `null`. Sin ese
`null`, el `LaunchedEffect` volvería a disparar.

---

## 4. Capa de red

### 4.1 De dónde sale la URL — `app/build.gradle.kts`

No hay ninguna URL escrita en el código Kotlin. Todo sale de
`local.properties` → `BuildConfig` en tiempo de compilación:

```properties
API_HOST=http://192.168.X.X:8000     # celular físico: la IP de la PC en la WiFi
API_HOST=http://10.0.2.2:8000        # emulador: 10.0.2.2 es "el host" desde el emulador
```

**Si `API_HOST` falta, el build falla a propósito.** El Expo tenía IPs de
respaldo escritas en `api.ts` y eso hacía que la app se conectara a una IP
vieja de otra persona sin avisar.

Y el detalle que evita un bug entero: **`WS_HOST` se *deriva* de `API_HOST`**,
no es otra propiedad.

```kotlin
import java.net.URI
val wsHost: String = URI(apiHost).host ?: error("API_HOST no tiene un host válido")
```

En el Expo eran dos variables independientes (`EXPO_PUBLIC_API_URL` y
`EXPO_PUBLIC_WS_HOST`) y se desincronizaban: el HTTP funcionaba y el tiempo real
apuntaba a una IP muerta, fallando en silencio. Derivándolo, es imposible.

> Trampa de Gradle: en el Kotlin DSL no se puede escribir `java.net.URI`
> inline, porque `java` resuelve a la extensión del plugin Java y no al
> paquete. Hace falta el `import java.net.URI`.

`WS_PORT` (8080) y `WS_KEY` (`agromarket-key`) tienen valor por defecto y se
pueden sobreescribir desde `local.properties`.

### 4.1b La firma del APK de release — `app/build.gradle.kts`

El mismo patrón que `API_HOST`: nada secreto en el repo, todo en
`local.properties`, que está en `.gitignore`.

```kotlin
val keystoreArchivo = localProps.getProperty("KEYSTORE_FILE")?.let { file(it) }
val keystoreClave: String? = localProps.getProperty("KEYSTORE_PASSWORD")
val keystoreAlias: String = localProps.getProperty("KEYSTORE_ALIAS") ?: "agromarket"
val sePuedeFirmar = keystoreArchivo?.exists() == true && !keystoreClave.isNullOrBlank()
```

**El keystore vive fuera del repo**, en `D:\Servidores\Agromarket\`, porque
`.gitignore` no cubre `*.jks` ni `keystore.properties`. Y un keystore subido
por accidente no se arregla borrándolo: queda en el historial, y hay que
generar otro y volver a registrar la huella en Azure.

Cuatro decisiones en estas cuatro líneas:

- **La ausencia NO rompe el build**, a diferencia de `API_HOST`. Un clon del
  repo sin keystore tiene que poder compilar debug; lo que no puede es
  producir un release silenciosamente inservible (ver abajo).
- **`signingConfigs` crea la configuración solo si hay con qué**, y el
  buildType la toma con `findByName("release")`, que devuelve `null` cuando no
  existe. `getByName` lanzaría y volveríamos a romper el build de debug.
- **`keyPassword` es la misma que `storePassword`** a propósito: el keystore
  es **PKCS12** (el formato por defecto desde JDK 9) y PKCS12 **no admite**
  contraseñas distintas para el almacén y para la clave.
- **`assembleRelease` falla si no se puede firmar.** Antes terminaba con éxito
  y dejaba un `app-release-unsigned.apk` que no se puede instalar: un fallo en
  silencio, justo lo que este proyecto evita en todas partes.

```kotlin
tasks.matching { it.name == "assembleRelease" }.configureEach {
    val puedeFirmar = sePuedeFirmar     // leido al CONFIGURAR
    doFirst {
        if (!puedeFirmar) error("...")
    }
}
```

> **Trampa de la caché de configuración**, y cuesta un rato entenderla. La
> primera versión leía `sePuedeFirmar` **dentro** del `doFirst`, y Gradle 9
> falló con *"cannot serialize Gradle script object references"*. El motivo:
> una lambda del script que referencia una propiedad del script captura **el
> objeto del script entero**, que la caché de configuración no sabe serializar.
> Al copiarlo a un `val` local dentro del `configureEach`, la lambda captura
> solo un `Boolean` y el problema desaparece. El síntoma es confuso porque el
> build muestra **dos** fallos: el mensaje propio y el de la caché.

> **Trampa de `.properties`, que ya mordió dos veces este mismo día.** Un
> archivo `.properties` trata la barra invertida como **carácter de escape**,
> así que `KEYSTORE_FILE=D:\Servidores\Agromarket\agromarket-release.jks` se
> lee como `D:ServidoresAgromarketagromarket-release.jks` — y `\a` se convierte
> además en un carácter de campana (0x07) invisible. Hay que escribir la ruta
> **con barras normales** (`D:/Servidores/...`, que Java entiende en Windows) o
> escapar cada una, como hace Android Studio con `sdk.dir=D\:\\Android\\Sdk`.
> Mismo origen que el `.\scripts\backend.ps1` que apareció roto en PRUEBAS.md.

Las tres propiedades que hay que añadir a `local.properties`:

```properties
KEYSTORE_FILE=D:/Servidores/Agromarket/agromarket-release.jks
KEYSTORE_PASSWORD=...
KEYSTORE_ALIAS=agromarket     # opcional, es el valor por defecto
```

### 4.1c El http en claro, permitido solo contra el backend

El backend de desarrollo habla **http**, y desde API 28 Android lo bloquea por
defecto. Hasta el 8/11/2026 el permiso vivía en
`app/src/debug/AndroidManifest.xml`, o sea **solo en debug**.

Eso era una bomba de relojería para la entrega: **el APK de release no podía
hablar con el backend**, y como el manifest de release compila igual de bien,
el fallo solo aparece al ejecutar. Los cinco casos de prueba habrían fallado y
el sospechoso natural habría sido R8, que no tenía nada que ver.

Ahora el permiso es un `network_security_config.xml` **generado en tiempo de
compilación** a partir de `API_HOST`:

```xml
<network-security-config>
    <base-config cleartextTrafficPermitted="false" />
    <domain-config cleartextTrafficPermitted="true">
        <domain includeSubdomains="false">192.168.100.12</domain>
    </domain-config>
</network-security-config>
```

- **Generado y no escrito a mano**, por lo mismo que `WS_HOST` se deriva de
  `API_HOST`: una IP escrita en un recurso sería una segunda copia que se
  desincroniza. Al salir de `API_HOST` vale igual para la IP de la WiFi que
  para el `10.0.2.2` del emulador, sin tocar nada.
- **El permiso es para un host, no global.** `usesCleartextTraffic="true"`
  habría abierto el http contra cualquier servidor; aquí todo lo demás sigue
  exigiendo TLS.
- Cubre también el WebSocket de Reverb: `ws://` contra ese mismo host, porque
  la configuración va por dominio y el puerto no entra en la comparación.
- `src/debug/AndroidManifest.xml` **se borró**. Con un `networkSecurityConfig`
  presente, `usesCleartextTraffic` se ignora en API 24+, así que dejarlo solo
  habría despistado.

> **Esto es una concesión al entorno de desarrollo**, no una decisión de
> arquitectura. El día que el backend esté hospedado con TLS, lo correcto es
> **borrar la tarea entera** y dejar que `base-config` exija https. Está en
> §21.2 como deuda, no en §21.1.

> **Trampa de AGP 9.** La primera versión registraba la carpeta generada con
> `sourceSets["main"].res.srcDir(tarea)`, y AGP la rechaza: *"You cannot add
> Provider instances to the Android SourceSet API"*. Obliga a la **Variant
> API**, que es la que sabe distinguir una carpeta generada de una estática y
> arrastra la dependencia de tarea sola:
>
> ```kotlin
> androidComponents {
>     onVariants { variant ->
>         val tarea = tasks.register<GenerarSeguridadRed>("generarSeguridadRed$sufijo") { ... }
>         variant.sources.res?.addGeneratedSourceDirectory(tarea, GenerarSeguridadRed::salida)
>     }
> }
> ```
>
> `addGeneratedSourceDirectory` fija además el directorio de salida, así que la
> tarea no tiene que saber dónde escribe. Y la tarea necesita ser una **clase
> con tipo** (`@get:Input`, `@get:OutputDirectory`), no un `tasks.register {}`
> anónimo.

### 4.2 `NetworkModule` — `di/NetworkModule.kt`

Módulo de Hilt en `SingletonComponent`. Provee cinco cosas:

| Provee | Configuración relevante |
|---|---|
| `Json` | `ignoreUnknownKeys = true`, `coerceInputValues = true` |
| `OkHttpClient` | timeouts de 10 s, `AuthInterceptor`, logging **solo en debug** |
| `Retrofit` | base `{API_HOST}/api/` + convertidor de kotlinx.serialization |
| `AuthApi`, `CatalogoApi`, `PedidoApi`, `RepartidorApi` | `retrofit.create(...)` |

Dos reglas que hay que respetar al añadir endpoints:

- **La base termina en `/`** y las rutas de `@GET`/`@POST` **no llevan `/`
  inicial**. Una ruta con barra inicial descartaría el `/api/` entero.
- `ignoreUnknownKeys` significa que el backend puede añadir campos sin romper
  la app. `coerceInputValues` hace que un `null` inesperado caiga al valor por
  defecto en vez de lanzar excepción.

### 4.3 El token: `TokenHolder` + `AuthInterceptor`

```
DataStore "sesion" ──(al arrancar)──▶ TokenHolder (@Volatile, en memoria)
                                            │
                                            ▼
                               AuthInterceptor lee en cada petición
```

¿Por qué una copia en memoria y no leer DataStore? Porque **el interceptor es
síncrono** y DataStore es `suspend`. `TokenHolder` es un `@Singleton` con un
solo campo `@Volatile` (visible entre hilos sin sincronización extra).

`AuthInterceptor` hace tres cosas por petición:
1. Añade `Accept: application/json` — sin esto Laravel devuelve HTML en los
   errores y el parseo falla.
2. Añade `Authorization: Bearer ...` si hay token.
3. **Si la respuesta es 401, llama a `sessionEvents.notificarSesionExpirada()`.**

### 4.4 `SessionEvents` — el 401 que cierra la sesión de verdad

Un `@Singleton` con un `SharedFlow<Unit>`. Existe para romper una dependencia
circular: el interceptor no puede depender de `SessionRepository`, porque el
repositorio depende de `AuthApi`, que depende del cliente HTTP, que depende del
interceptor.

El flujo: interceptor emite → `SessionRepository.init` lo recoge → llama a
`limpiarLocal()` → el estado pasa a `SinSesion` → `MainActivity` dibuja el login.

> Esto arregla un fallo del Expo: allí el 401 borraba el almacenamiento pero
> dejaba la UI con sesión, así que el usuario seguía viendo pantallas que ya
> no cargaban nada.

### 4.5 Los cuatro contratos de API

**`AuthApi`** — sesión, perfil y postulación.

| Método | Ruta | Nota |
|---|---|---|
| `microsoft` | `POST auth/microsoft` | El login real, y el único |
| `me` | `GET auth/me` | Devuelve el usuario **sin envoltorio** |
| `logout` | `POST auth/logout` | |
| `completarPerfil` | `POST auth/completar-perfil` | Devuelve el usuario **sin envoltorio** |
| `facultades` | `GET facultades` | Público |
| `postularRepartidor` | `POST auth/postular-repartidor` | Devuelve el usuario **sin envoltorio** |
| `registrarPushToken` | `POST auth/push-token` | Clave `fcm_token`, **nullable**: se manda `null` para soltar el dispositivo |

> Los tres endpoints que devuelven un usuario lo devuelven **pelado**. Hasta el
> 7/11/2026 `completar-perfil` y `postular-repartidor` lo envolvían en
> `{usuario}` y `me` no, así que el cliente arrastraba un `UsuarioResponse`
> extra para el mismo objeto. Se uniformó en el backend, que es donde estaba el
> problema, y ese DTO desapareció.

**`CatalogoApi`** — `GET productos` (con `categoria_id` y `buscar` opcionales,
que Retrofit omite si son `null`) y `GET categorias`.

> Los dos `@Query` **ya no se usan**: el filtrado pasó a ser local (§9). Se
> dejaron porque harán falta si el catálogo crece a miles de productos.

**`PedidoApi`** — `pedidos`, `pedidos/{id}`, `configuraciones/publicas`, y el
`crearPedido` multipart (§10).

**`RepartidorApi`** — `disponibles`, `viajeActual`, `misLiquidaciones`,
`aceptar`, `completar`.

> `viajeActual()` devuelve `PedidoDto?` **nullable**, porque el backend manda
> `null` literal cuando no hay viaje, no un 404.

---

## 5. DTOs y serialización

Tres problemas reales y cómo se resuelven.

### 5.1 Los montos llegan como texto

Laravel serializa `decimal` como **string**: el total viene como `"12.50"`, no
como número. Un `BigDecimal` normal no lo parsea.

`FlexibleBigDecimalSerializer` (`dto/FlexibleBigDecimalSerializer.kt`) lee el
elemento JSON crudo y toma su `.content`, así que acepta las dos formas. Hay dos
versiones:

- `FlexibleBigDecimalSerializer` → para montos que siempre vienen (`total`,
  `precio`, `balance`, `subtotal`).
- `FlexibleBigDecimalNullableSerializer` → para los que pueden faltar
  (`pin_x`, `pin_y`, `costo_delivery`, `incentivo_repartidor`).

**Por qué `BigDecimal` y no `Double`:** son dinero. La suma de decimales en
coma flotante arrastra error, y un total mal redondeado en una tesis sobre
comercio es un problema que se ve en la defensa.

### 5.2 Los enums no pueden romperse

`dto/Enums.kt` — los tres enums tienen un valor **`DESCONOCIDO` al final**:

```kotlin
@Serializable
enum class EstadoPedido {
    @SerialName("pendiente_pago") PENDIENTE_PAGO,
    // ...
    DESCONOCIDO
}
```

Combinado con `coerceInputValues = true`, **un estado nuevo en el backend no
revienta la lista de pedidos**: cae en `DESCONOCIDO` y se muestra como "Estado
no reconocido". Sin esto, añadir un estado en Laravel rompería la app ya
instalada en los teléfonos.

> `pendiente_pago` y `cancelado` existen en la base de datos y por eso
> están en el enum, aunque **ningún flujo del sistema los genera**. Si un
> pedido antiguo los trae, la lista tiene que poder pintarlo igual.

### 5.3 Casi todo puede ser null

| Campo | Por qué puede faltar |
|---|---|
| `cedula`, `telefono` | Entró con Microsoft y no completó perfil |
| `facultad` | No ha postulado a repartidor |
| `imagen_url` | Producto sin foto |
| `codigo_qr_hash` | El pedido no está aprobado todavía |
| `punto_encuentro`, `pin_x`, `pin_y` | Es un pedido de retiro |
| `motivo_cancelacion` | No está cancelado |
| `cliente`, `repartidor`, `detalles` | Según lo que el endpoint haga `load()` |

`cedula == null` es la que decide `PerfilIncompleto` vs `Activa`, así que no es
un detalle cosmético: es el enrutador del arranque.

### 5.4 `UsuarioDto` es el modelo, no hay capa de dominio

Decisión consciente: `UsuarioDto` se usa directamente en `EstadoSesion` y en la
UI, sin un `Usuario` de dominio aparte. Para un proyecto de este tamaño, esa
capa extra sería ceremonia sin beneficio. Si el backend cambiara mucho, aquí es
donde se sentiría.

---

## 6. Sesión: el corazón de la app

`data/session/SessionRepository.kt` — 150 líneas, pero es el archivo más
importante del proyecto. Si entiendes esto, entiendes la app.

### 6.1 Qué es

Un `@Singleton` que guarda la sesión en DataStore (`"sesion"`) y expone un
`StateFlow<EstadoSesion>`. Nadie más decide si hay sesión.

```kotlin
sealed interface EstadoSesion {
    data object Cargando                                  // leyendo DataStore
    data object SinSesion                                 // mostrar login
    data class PerfilIncompleto(val usuario: UsuarioDto)  // falta cédula
    data class Activa(val usuario: UsuarioDto)            // todo listo
}
```

Que sea `sealed` obliga al `when` de `MainActivity` a ser exhaustivo: añadir un
estado nuevo **no compila** hasta que se decide qué dibujar.

### 6.2 Los cuatro colectores de `init`

Aquí está casi toda la coordinación de la app:

```kotlin
init {
    alcance.launch { cargarSesion() }                         // (1)
    alcance.launch { sessionEvents.sesionExpirada.collect {} } // (2)
    alcance.launch { /* id de usuario → push + realtime */ }   // (3)
    alcance.launch { /* eventos repartidor → refrescarUsuario */ } // (4)
}
```

**(1) `cargarSesion()`** — lee token y usuario de DataStore. Si falta uno de los
dos, `SinSesion`. Si el JSON guardado no se puede parsear, `limpiarLocal()`.
Si está bien, **rellena el `TokenHolder`** y publica el estado.

**(2) Sesión expirada** — el 401 del interceptor (§4.4) llama a `limpiarLocal()`.

**(3) El disparador de push y WebSocket:**

```kotlin
estado.map { (it as? EstadoSesion.Activa)?.usuario?.id }
    .distinctUntilChanged()
    .collect { id ->
        if (id != null) {
            pushTokenRepository.registrar(id)
            realtimeClient.conectar(id)
        } else realtimeClient.desconectar()
    }
```

Tres decisiones metidas en seis líneas:
- **Vive aquí y no en la UI**, así que también se ejecuta cuando la app arranca
  con una sesión ya guardada, sin que ninguna pantalla intervenga.
- `map` al **id** + `distinctUntilChanged` evita remandar el token en cada
  `actualizarUsuario()` (refrescar perfil, postular...).
- Los usuarios en `PerfilIncompleto` **no** registran token ni conectan: no
  pueden pedir nada todavía.

**(4) Eventos de repartidor → `refrescarUsuario()`.** Cuando el admin aprueba
la postulación, el usuario en memoria se queda viejo, y su `estado_repartidor`
es justo lo que decide si existe el modo repartidor. Refrescarlo hace que el
Perfil y el acceso al modo **cambien sin que el usuario toque nada**.

### 6.3 El orden al cerrar sesión

```kotlin
suspend fun cerrarSesion() {
    pushTokenRepository.limpiarEnServidor()   // 1. Bearer todavía válido
    runCatching { authApi.logout() }          // 2. cerrar en el servidor
    limpiarLocal()                            // 3. borrar aquí
}
```

**Este orden es el que el Expo hacía mal.** Primero se suelta el token de push,
con el Bearer aún válido. Al revés, el servidor seguiría mandando avisos de ese
usuario a ese teléfono para siempre.

`limpiarLocal()` es aparte porque **también se ejecuta cuando la sesión caduca
por un 401**, y ahí el Bearer ya no sirve: solo llama a `olvidarLocal()` (sin
red), vacía el carrito, limpia el `TokenHolder` y DataStore.

> `olvidarLocal()` **no borra el token de FCM**, que sigue siendo válido: solo
> olvida a qué usuario estaba asociado.

### 6.4 `SesionViewModel` — `ui/SesionViewModel.kt`

Mínimo: reexpone `sessionRepository.estado` y ofrece `cerrarSesion()`, que
además llama a `microsoftAuthClient.cerrarSesionMicrosoft()` para que MSAL
suelte la cuenta cacheada.

---

## 7. Login con Microsoft

**Decisión de diseño:** solo Microsoft, no correo y clave. Motivo: estudiantes,
docentes y personal ya tienen cuenta institucional, y delegar la identidad en
Azure limita la app a gente de la ULEAM. `POST auth/login` sigue existiendo en
el backend y sirve como prueba de red, pero no está en la UI.

### 7.1 `MicrosoftAuthClient` — `data/auth/MicrosoftAuthClient.kt`

Envuelve MSAL, que es una librería de callbacks, en funciones `suspend`:

```kotlin
suspend fun iniciarSesion(activity: Activity): String =
    suspendCancellableCoroutine { continuacion -> /* AuthenticationCallback */ }
```

- **`Mutex`** para crear la `PublicClientApplication` una sola vez. Crearla dos
  veces en paralelo lanza excepción.
- **Tres salidas**: `onSuccess` → accessToken, `onError` → excepción de MSAL,
  `onCancel` → `MicrosoftCancelado`, una excepción propia para distinguir el
  arrepentimiento del usuario de un fallo real. El ViewModel la trata sin
  mostrar error.
- Scope `User.Read`, el mínimo para leer el perfil con Graph.

### 7.2 `msal_config.json` — **uno por variante**

El archivo **no está en `src/main`**. Hay dos, y es a propósito:

```
app/src/debug/res/raw/msal_config.json     -> hash del keystore de debug
app/src/release/res/raw/msal_config.json   -> hash del keystore de release
```

- El `redirect_uri` está atado **al paquete y a la huella de firma**, porque el
  hash SHA-1 del certificado va dentro del propio URI:

  ```
  msauth://ec.uleam.fcvt.agromarket/GXvuMlu8mqj%2F7%2FLN2H3wXRHRfOU%3D   <- debug
  msauth://ec.uleam.fcvt.agromarket/lGIhdAgB%2Fj5Y0RvWE3N7O1lMdMo%3D     <- release
  ```

  Azure mantiene una **lista blanca** de URIs y rechaza la petición si el que
  manda la app no está en ella. Meter la huella dentro hace que esa lista no
  diga "esta app por nombre" —el nombre del paquete lo copia cualquiera— sino
  "esta app firmada con esta clave". Los **dos** están registrados en el
  registro "Agromarket FCVT": quitar el de debug impediría desarrollar, y no
  tener el de release haría que el APK de entrega no pudiera iniciar sesión.

- **Por qué dos archivos y no uno parametrizado:** MSAL 8.5.0 solo sabe leer su
  configuración de un JSON, por id de recurso o por `java.io.File`
  (`createSingleAccountPublicClientApplication(Context, int | File)`,
  comprobado en el `.jar`). No hay builder donde inyectar el `redirect_uri`, así
  que la única forma sin código nuevo en la ruta del login es el *source set*
  por variante: AGP fusiona `src/main` con la del buildType activo, y cada
  variante aporta el suyo. **El precio es que el JSON está duplicado**: si
  cambia el `client_id` o el `tenant_id`, hay que tocar los dos.

- El `android:path` del `BrowserTabActivity`, que tiene que coincidir con ese
  `redirect_uri`, sale de un **`manifestPlaceholder`** declarado una vez por
  buildType en `app/build.gradle.kts`:

  ```kotlin
  debug   { manifestPlaceholders["msalPath"] = "/GXvuMlu8mqj/7/LN2H3wXRHRfOU=" }
  release { manifestPlaceholders["msalPath"] = "/lGIhdAgB/j5Y0RvWE3N7O1lMdMo=" }
  ```

  **Ojo con las dos codificaciones**, que es la trampa de esta parte: en el JSON
  el hash va **codificado para URL** (`%2F`, `%3D`) y en el manifest va
  **literal** (`/`, `=`). Si no cuadran, Android no entrega la respuesta de
  Microsoft a la app y el login se queda colgado sin error claro.

- El `tenant_id` es el de la ULEAM, `31a17900-7589-4cfc-b11a-f4e83c27b8ed` —
  verificado: `uleam.edu.ec` y `live.uleam.edu.ec` resuelven al **mismo**
  tenant. Antes era `common`, que acepta cuentas personales de Hotmail.
- El registro de Azure vive en el directorio **personal** del autor
  (`55d0d777-...`) y es multiinquilino. No es un error que no coincida con el
  `tenant_id`: uno es **dónde se administra** la app, el otro **dónde inician
  sesión** los usuarios. Es el montaje correcto cuando no hay afiliación
  oficial con la universidad, porque no requiere permisos de la ULEAM: el
  permiso que pide la app es `User.Read`, delegado y de bajo privilegio, que
  cada usuario consiente por sí mismo. El control de verdad —que el correo sea
  institucional— lo hace el backend (§17.2).
- El `tenant_id` es el de la ULEAM, `31a17900-7589-4cfc-b11a-f4e83c27b8ed` —
  verificado: `uleam.edu.ec` y `live.uleam.edu.ec` resuelven al **mismo**
  tenant. Antes era `common`, que acepta cuentas personales de Hotmail.
- `account_mode: SINGLE` cachea una sola cuenta, y eso tiene una consecuencia
  (§7.3).

### 7.3 `LoginViewModel` — `ui/auth/LoginViewModel.kt`

```
iniciarSesionConMicrosoft(activity)
  └─ microsoftAuthClient.iniciarSesion()   → accessToken de Graph
  └─ authApi.microsoft(accessToken)        → {token, usuario} de Laravel
  └─ sessionRepository.iniciarSesion(...)  → el estado cambia y la UI salta sola
```

Nadie navega: cambiar `EstadoSesion` basta.

En el `catch` hay una línea que parece de más y no lo es:

```kotlin
microsoftAuthClient.cerrarSesionMicrosoft()
```

Si el backend rechaza la cuenta con un 403 (no es de la ULEAM), **hay que
soltarla en MSAL**. Con `account_mode SINGLE` queda cacheada y el siguiente
intento reutilizaría la misma cuenta sin dejar elegir otra: el usuario se
quedaría encerrado viendo el mismo error para siempre.

### 7.4 `CompletarPerfilViewModel` + pantalla

Si `cedula == null`, el usuario cae aquí. Pide cédula y teléfono:

- Los dos campos se **filtran a dígitos** en el ViewModel
  (`valor.filter(Char::isDigit)`), no en la UI.
- `puedeContinuar` es **derivado**, no un campo guardado:
  `cedula.length == 10 && telefono.isNotBlank() && !cargando`.
- Al guardar, `authApi.completarPerfil(...)` devuelve el `UsuarioDto` y
  `sessionRepository.actualizarUsuario()` hace que el estado pase a `Activa`.

---

## 8. Navegación: dos modos, dos NavHost

### 8.1 Rutas type-safe — `ui/navigation/Rutas.kt`

Diez rutas, cada una un `@Serializable data object` (o `data class` si lleva
argumentos):

```kotlin
@Serializable data object Catalogo
@Serializable data class SeguimientoPedido(val pedidoId: Int)
```

Esto es navigation-compose 2.8+: se navega con **objetos**, no con strings.
`navController.navigate(SeguimientoPedido(3))` en vez de
`navigate("seguimiento/3")`. El compilador verifica el tipo del argumento y se
lee de vuelta con `entrada.toRoute<SeguimientoPedido>()`.

Las cuatro primeras (`Catalogo`, `Carrito`, `MisPedidos`, `Perfil`) son
pestañas del cliente; `Checkout` y `SeguimientoPedido` se apilan encima; las
cuatro últimas son del modo repartidor.

### 8.2 `NavegacionCliente` — `ui/navigation/NavegacionCliente.kt`

`Scaffold` con `NavigationBar` de 4 pestañas + `NavHost` que arranca en
`Catalogo`.

**El patrón de navegación entre pestañas** aparece repetido y conviene
entenderlo una vez:

```kotlin
navController.navigate(pestania.ruta) {
    popUpTo(navController.graph.findStartDestination().id) { saveState = true }
    launchSingleTop = true
    restoreState = true
}
```

- `popUpTo(start) { saveState = true }` → no apila pestañas infinitamente, pero
  **guarda** el estado de la que dejas (posición del scroll, texto del buscador).
- `launchSingleTop` → tocar dos veces la misma pestaña no la duplica.
- `restoreState` → al volver, recupera lo guardado.

Sin los tres juntos, el botón Atrás recorrería todas las pestañas visitadas y
el buscador se vaciaría al cambiar de pestaña.

> **`saveState` guarda la pila entera, no la pantalla** — y eso causó un bug
> real, encontrado el 8/11/2026 probando en el celular. Síntoma: *entrar al
> carrito mandaba directamente a Mis pedidos*, sin pasar por el Checkout.
>
> La causa estaba en otra parte. Al crear un pedido se navegaba a `MisPedidos`
> con `popUpTo(start) { saveState = true }`, y en ese momento la pila era
> `Catalogo → Carrito → Checkout`: `saveState` la guardó **completa, con el
> Checkout dentro**. Después, al tocar la pestaña Carrito —que navega con
> `restoreState = true`— Navigation restauraba esa pila guardada y volvía a
> poner el **Checkout encima**, con el carrito ya vacío.
>
> Arreglo: ese `navigate` concreto va **sin `saveState`**. El de las pestañas sí
> lo lleva, que es para lo que está. La lección es que `saveState` y
> `restoreState` son un par: cualquier `navigate` que guarde estado le está
> dejando algo a cualquier `navigate` que lo restaure, aunque estén en archivos
> distintos y escritos con meses de diferencia.

**La cabecera por pestaña** (9/11/2026). El `Scaffold` pone un
`CenterAlignedTopAppBar` con el nombre de la pestaña activa, **pero solo si
estamos en una pestaña**:

```kotlin
val pestaniaActual = pestanias.firstOrNull { pestania ->
    destinoActual?.hierarchy?.any { it.hasRoute(pestania.clase) } == true
}
// topBar = { pestaniaActual?.let { CenterAlignedTopAppBar(...) } }
```

Ese `null` es lo importante: en **Checkout** y en **Seguimiento** no hay
pestaña activa, y esas dos pantallas **ya traen su propia cabecera** con
flecha de volver. Sin la condición saldrían dos apiladas.

Antes no había ninguna, y las cuatro pantallas empezaban con el contenido
pegado a la barra de estado, con pinta de estar a medio hacer. El modo
repartidor **sí** tenía título por pestaña desde el principio, así que además
era una incoherencia entre los dos modos.

De paso,  sustituye al cálculo que la barra inferior hacía por
su cuenta para saber qué pestaña resaltar: era la misma expresión escrita dos
veces.

**El badge del carrito** se obtiene con un `CarritoViewModel` creado a nivel de
la navegación (no de la pantalla), porque el número tiene que verse desde
cualquier pestaña:

```kotlin
val cantidadCarrito by carritoViewModel.cantidadTotal.collectAsStateWithLifecycle()
// ...
BadgedBox(badge = { Badge { Text("$cantidadCarrito") } }) { Icon(...) }
```

**El salto doble del push.** Cuando llega un `DestinoPush.Pedido`:

```kotlin
navController.navigate(MisPedidos) { /* ...pestaña... */ }
navController.navigate(SeguimientoPedido(destinoPush.pedidoId))
```

Dos saltos a propósito: así el botón Atrás deja al usuario **en su lista de
pedidos**, no en el Catálogo. Verificado en emulador y, el 8/11/2026, en celular
físico con una notificación real de FCM.

### 8.3 `NavegacionRepartidor` — `ui/courier/NavegacionRepartidor.kt`

Misma estructura, cuatro pestañas (`Viajes`, `En curso`, `Escanear`,
`Billetera`) y arranca en `ViajesDisponibles`. Dos diferencias:

- **`CenterAlignedTopAppBar` naranja** (`colorScheme.secondary`) con flecha de
  salida. El color es la señal visual de que estás en el otro modo, y el título
  cambia según la pestaña activa.
- **Iconos propios**: `ic_qr.xml` e `ic_billetera.xml` son vectores dibujados a
  mano, porque `material-icons-core` no los trae y meter `extended` arrastraría
  el set completo. Ahora que R8 está activo lo podaría, pero el vector dibujado
  a mano no depende de que la minificación siga encendida.

### 8.4 Por qué dos NavHost y no uno

El modo repartidor es **un modo, no un destino** (patrón Uber). Si fuera una
ruta más del NavHost del cliente, la pila se mezclaría: el botón Atrás desde
Billetera podría llevarte al Carrito.

Con dos NavHost independientes:
- Cada modo tiene su propia pila y la conserva al volver.
- `BackHandler { enModoRepartidor = false }` hace que Atrás **salga del modo**,
  no de la app.
- La guarda `estado_repartidor == APROBADO` está en un solo sitio.

---

## 9. Catálogo y carrito

### 9.1 `CatalogoViewModel` — el filtrado es local

La decisión importante: **se carga el catálogo una vez y se filtra en memoria**.

```kotlin
private var todos: List<ProductoDto> = emptyList()   // lo que vino del servidor

private fun aplicarFiltros() {
    val buscado = texto.sinTildes()          // se normaliza UNA vez, fuera del bucle
    val filtrados = todos.filter { producto ->
        (categoriaSeleccionada == null || producto.categoriaId == categoriaSeleccionada) &&
        (buscado.isBlank() || producto.nombre.sinTildes().contains(buscado, ignoreCase = true))
    }
    _estado.update { it.copy(productos = filtrados) }
}
```

Antes había un `flatMapLatest` con `debounce(300)` y `distinctUntilChanged` que
pedía al servidor en cada tecla. Para un catálogo de decenas de productos eso
era latencia y batería a cambio de nada.

> **Las tildes se ignoran** (`util/Texto.kt`): "platano" encuentra "plátano".
> `contains(ignoreCase = true)` **no** hace esto —solo iguala mayúsculas—, así
> que hay que descomponer a NFD y quitar los diacríticos en los **dos** lados.
> El texto buscado se normaliza una sola vez, fuera del `filter`.

**Tres estados de carga separados**, y la distinción es deliberada:

| Estado | Qué se ve |
|---|---|
| `cargandoInicial` | Rueda a pantalla completa |
| filtro o búsqueda | **Nada**: la lista vieja se queda mientras se recalcula |
| `refrescando` | El indicador de pull-to-refresh |

`idsEnCarrito` se deriva del carrito con `map` + `stateIn` y sirve para que el
botón diga "✓ Agregado" en vez de "Agregar".

### 9.2 `CarritoRepository` — `data/carrito/CarritoRepository.kt`

`@Singleton` en memoria (no se persiste: un carrito a medias entre sesiones
genera más confusión que valor). Expone:

- `items: StateFlow<List<ItemCarrito>>`
- `cantidadTotal: Flow<Int>` — para el badge
- `total: Flow<BigDecimal>` — con `fold` sobre los subtotales

**El tope de stock se aplica en los dos sitios**, no solo al agregar:

```kotlin
fun agregar(producto: ProductoDto) {
    if (producto.stock <= 0) return
    // ... (it.cantidad + 1).coerceAtMost(producto.stock)
}

fun cambiarCantidad(productoId: Int, cantidad: Int) {
    // ... cantidad.coerceIn(1, it.producto.stock)
}
```

**Decisión propia, distinta del Expo:** `cambiarCantidad` **nunca elimina**. El
Expo borraba el ítem al bajar de 1, lo que hacía desaparecer productos por un
toque de más. Aquí la cantidad se limita a `[1, stock]` y para eliminar está
`quitar()`. En la UI, el botón `−` se desactiva en 1 y el `+` al llegar al stock.

`vaciar()` lo llama `SessionRepository.limpiarLocal()`, así que **el carrito
muere tanto al cerrar sesión como en un 401**. En el Expo sobrevivía al logout.

### 9.3 `CarritoScreen`

Filas con `±` y `X`, pie con el total y dos botones (`Seguir comprando`,
`Ir a pagar`), y un `AlertDialog` de confirmación al vaciar.

---

## 10. Checkout

`ui/client/CheckoutScreen.kt` + `CheckoutViewModel.kt`. La pantalla con más
piezas móviles.

### 10.1 El total se calcula con `combine`

```kotlin
val total: StateFlow<BigDecimal> =
    combine(carritoRepository.total, _estado) { subtotal, actual ->
        if (actual.esDelivery) subtotal + (actual.configuraciones?.costoDelivery ?: ZERO)
        else subtotal
    }.stateIn(...)
```

Dos fuentes que cambian por separado (el carrito y el método de entrega
elegido) producen un solo número. `costo_delivery` viene de
`GET configuraciones/publicas`; si la llamada falla, se suma cero en vez de
reventar.

> El Expo imprimía `"+ $${...}"` y `"Delivery ${...}"`, con el doble `$`
> visible. Aquí **solo `util/Moneda.kt` pone el símbolo** (§16).

### 10.2 `puedeEnviar` es derivado

```kotlin
val puedeEnviar: Boolean
    get() = comprobante != null &&
            (!esDelivery || (puntoEncuentro.isNotBlank() && pinX != null && pinY != null)) &&
            !enviando
```

No es un campo que haya que recordar actualizar: se recalcula solo. El botón
está deshabilitado hasta que se cumple.

> **El pin es obligatorio en delivery** (8/11/2026), y lo es en los dos lados:
> aquí y en el servidor con `required_if:metodo_entrega,delivery`. Antes el pin
> era opcional, y un pedido sin pin deja al repartidor **sin sitio al que ir**:
> `ViajeActualScreen` dibuja el mapa a partir de `pin_x`/`pin_y`, así que sin
> ellos solo le queda el texto libre del punto de encuentro. El texto no basta:
> "afuera del bloque de Ingeniería" tiene cuatro lados.
>
> En retiro siguen siendo nulos a propósito: no hay a dónde ir.

### 10.3 El multipart, que es lo delicado

Laravel espera `items[0][producto_id]`, `items[0][cantidad]`,
`items[1][producto_id]`... Retrofit no genera esas claves solo, así que se
construyen a mano y se pasan con `@PartMap`:

```kotlin
@Multipart
@POST("pedidos")
suspend fun crearPedido(
    @Part("metodo_entrega") metodoEntrega: RequestBody,
    @Part comprobante: MultipartBody.Part,
    @PartMap items: Map<String, @JvmSuppressWildcards RequestBody>,
    @Part("punto_encuentro") puntoEncuentro: RequestBody? = null,
    @Part("pin_x") pinX: RequestBody? = null,
    @Part("pin_y") pinY: RequestBody? = null
): CrearPedidoResponse
```

- **`@JvmSuppressWildcards` es obligatorio.** Sin él, Kotlin genera
  `Map<String, ? extends RequestBody>` y Retrofit rechaza el tipo en tiempo de
  ejecución, no de compilación.
- Los tres últimos son `null` cuando es retiro, y Retrofit omite las partes
  nulas.
- El comprobante se envía con `context.comoParteDeArchivo(uri, "comprobante")`,
  que **copia el `content://` Uri a un archivo temporal en `cacheDir`** porque
  OkHttp necesita un `File` real.

Todo el bloque va en `withContext(Dispatchers.IO)`: copiar un archivo de varios
MB no puede bloquear el hilo principal.

### 10.4 El selector de imagen

`rememberLauncherForActivityResult(PickVisualMedia())` — el **Photo Picker** de
Android, que **no requiere permisos de galería**. El usuario elige una sola
imagen y el sistema concede acceso solo a esa.

### 10.5 El mapa

Si es delivery, aparece `MapaCampus` (§16.5) para poner el pin, y un campo de
texto para el punto de encuentro. El pin se guarda como **porcentajes**
(`pin_x`, `pin_y`), no píxeles, para que no dependa del tamaño de pantalla.

Mientras falte el pin, el texto de ayuda sale **en rojo** (`colorScheme.error`)
y dice qué hacer; cuando ya hay pin, cambia a "toca otra vez para mover el
punto" en gris. El motivo no es estético: el botón de confirmar está
deshabilitado por esa causa, y un botón apagado sin explicación es un callejón
sin salida.

### 10.6 Al terminar

`crearPedido()` vacía el carrito y pone `pedidoCreadoId`. La pantalla observa
ese campo:

```kotlin
LaunchedEffect(estado.pedidoCreadoId) {
    if (estado.pedidoCreadoId != null) {
        onPedidoCreado()
        viewModel.navegacionConsumida()   // vuelve a null
    }
}
```

y `NavegacionCliente` navega a `MisPedidos`. El ViewModel no conoce el
`NavController`.

> **`navegacionConsumida()` no es decorativo** (8/11/2026). `pedidoCreadoId` es
> un **evento**, no un estado: si se queda puesto, cualquier recomposición que
> vuelva a evaluar el `LaunchedEffect` navega otra vez. Consumirlo poniéndolo a
> `null` es lo que lo convierte en "una sola vez".
>
> Y el `navigate` de `NavegacionCliente` va **sin `saveState`**, que es la mitad
> del arreglo. Está explicado en §8.2, porque el síntoma aparecía en otra
> pantalla.

---

## 11. Mis pedidos y seguimiento

### 11.1 `MisPedidosScreen`

Lista de tarjetas con el **número de orden por cliente**
(`numero_orden_cliente`, no el id global: el cliente ve "Pedido #3", no
"#147"), badge de estado, pull-to-refresh y estado vacío.

```kotlin
LaunchedEffect(Unit) { viewModel.cargar() }
```

Recarga al volver a la pestaña. Es el equivalente del `useFocusEffect` del Expo.

#### Cómo se identifica un pedido (9/11/2026)

**Ya no se muestra ningún "#N" al cliente**; cada tarjeta se encabeza con su
**fecha y hora**. El número anterior venía de `numero_orden_cliente` y tenía
tres problemas, y solo el primero era estético:

1. **Saltaba números.** Sale de un `max()+1` por cliente, así que al borrar un
   pedido ese número no se reutiliza nunca. En pruebas se vio `1, 2, 5, 6`.
2. **No coincidía con el del administrador.** Filament muestra el `id` con la
   etiqueta "# Pedido". El mismo pedido era **#5** para el cliente y **#13**
   para el admin, así que un cliente que dijera "mi pedido #5" mandaba al
   administrador al pedido **de otra persona**. Un identificador que no sirve
   para comunicarse no tiene razón de existir.
3. **El repartidor veía el del cliente.** `TableroScreen` y `ViajeActualScreen`
   usaban el mismo `numeroOrden ?: id`, o sea el número *del cliente*, que
   tampoco cuadra con el panel.

Ahora:

| Quién | Qué ve |
|---|---|
| Cliente | La **fecha**: `8 nov 2026, 18:16` |
| Repartidor | El **`id` real**, el mismo que el admin |
| Admin (Filament) | El **`id`** |

La fecha es además como la gente se refiere a un pedido de verdad ("el de
ayer por la tarde"), y `util/Fechas.kt` tiene para eso un formato aparte,
`fechaComoTitulo()`, con el mes en letra: tiene que leerse como un **título**,
no como un dato que haya que descifrar.

> `numero_orden_cliente` **se queda en la base de datos** y se sigue
> calculando, con su `lockForUpdate` contra la carrera (§17.3). Simplemente ha
> dejado de mostrarse. Borrarlo exigiría una migración y perdería un dato que
> el administrador podría querer más adelante; el coste de dejarlo es cero.

### 11.2 `SeguimientoPedidoScreen` — la pantalla más densa

Cinco bloques: cabecera, QR, avisos de rechazo/cancelación, línea de tiempo de
5 pasos, y lista de productos.

**El polling que se apaga solo:**

```kotlin
LaunchedEffect(pedidoId, estado.esEstadoFinal) {
    if (estado.esEstadoFinal) return@LaunchedEffect
    while (true) {
        viewModel.cargar(pedidoId)
        delay(INTERVALO_REFRESCO)
    }
}
```

La clave del efecto incluye `esEstadoFinal`. Cuando el pedido llega a
`entregado`, `rechazado` o `cancelado`, **Compose cancela el efecto y deja de
preguntar**. El Expo preguntaba para siempre.

`esEstadoFinal` es una propiedad derivada del `UiState`, no un campo.

**El QR:**

```kotlin
val qr = remember(pedidoId, hash) { generarQr("$pedidoId:$hash") }
```

- Formato `"{pedidoId}:{hash}"`, que es lo que el escáner del repartidor espera.
- Se muestra **solo si el método es `delivery`**, hay hash, y el estado es
  `preparando`, `listo_para_delivery` o `en_camino`.
- `remember(pedidoId, hash)` lo memoiza: sin eso se regeneraría la matriz del
  QR en cada refresco de 10 segundos.

**Por qué el método de entrega entra en la condición** (arreglado el
7/11/2026): en un pedido de **retiro** nadie acepta el viaje, así que
`repartidor_id` queda `null`, y `repartidor/{id}/complete` exige que quien
escanea sea el repartidor asignado. El QR que se mostraba en retiro no era un
detalle cosmético: era un **código imposible de usar**, y cualquier escaneo
habría devuelto 403. En su lugar, el retiro en `listo_para_delivery` muestra
una tarjeta en verde de marca que dice dónde recogerlo.

El mismo estado del backend se lee distinto según el método: la etiqueta
(§16.3) dice "Listo para retirar", y la línea de tiempo **omite el paso
"En camino"**, que en retiro nunca ocurre.

---

## 12. Perfil y postulación

`ui/client/PerfilScreen.kt` (348 líneas, la más larga) + `PerfilViewModel.kt`.

**El usuario es derivado, no copiado:**

```kotlin
val usuario: StateFlow<UsuarioDto?> = sessionRepository.estado
    .map { sesion -> when (sesion) {
        is EstadoSesion.Activa -> sesion.usuario
        is EstadoSesion.PerfilIncompleto -> sesion.usuario
        else -> null } }
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
```

Así el Perfil nunca muestra datos distintos de los que tiene la sesión. Es el
mismo patrón que usa la Billetera para el balance (§13.4).

**Las facultades, con doble red:**

```kotlin
val facultades = runCatching { authApi.facultades() }
    .getOrNull()
    ?.takeIf { it.isNotEmpty() }
    ?: FACULTADES_RESPALDO
```

Si la llamada falla **o devuelve lista vacía**, cae a `util/Facultades.kt`. Así
nadie se queda sin poder postular por un fallo de red. La fuente de verdad es
`AuthController::FACULTADES` en el backend; la copia local es solo respaldo.

**Qué muestra:** avatar con inicial, datos (nombre, correo, cédula, teléfono,
balance), estado de repartidor con su etiqueta y color (§16.3), y según el
estado: botón de postular (con selector de facultad en `AlertDialog` +
`LazyColumn`) o botón de entrar al modo repartidor.

Tres `AlertDialog`: elegir facultad, confirmar postulación, confirmar cierre de
sesión.

> No incluye el texto `"Backend: API_URL"` que el Expo mostraba en esta
> pantalla.

---

## 13. Modo repartidor

Se entra desde Perfil, y solo existe si `estado_repartidor == aprobado`.

### 13.1 `TableroScreen` + `TableroViewModel` — viajes disponibles

**La lógica de carga pide dos cosas en orden:**

```kotlin
val viaje = repartidorApi.viajeActualONulo()
val disponibles = if (viaje == null) repartidorApi.disponibles() else emptyList()
```

Si ya hay un viaje en curso, no se piden los disponibles: el backend no dejaría
aceptar otro. La pantalla muestra entonces una tarjeta "Ya tienes un viaje en
curso" con botón para ir a él.

> **`viajeActualONulo()` y no `viajeActual()` directamente**, y detrás de ese
> detalle está el bug más grave que ha tenido el proyecto (8/11/2026).
>
> El backend hacía `response()->json(null)` cuando no había viaje, que parece lo
> correcto y **no lo es**: `Illuminate\Http\JsonResponse::__construct` hace
> `setData($data ?? new ArrayObject())`, así que un `null` se serializa como
> `{}`. El cliente recibía un objeto vacío, lo deserializaba como un `PedidoDto`
> con todo a cero y concluía que **sí** había un viaje en curso. Resultado: el
> Tablero no pedía nunca los disponibles y mostraba la tarjeta "ya tienes un
> viaje" permanentemente. **El modo repartidor entero era inservible** para
> cualquier repartidor que no tuviera ya un viaje aceptado, o sea para todos al
> empezar.
>
> Por qué no se detectó antes: hacen falta tres cosas a la vez —un repartidor
> aprobado, sin viaje en curso, y alguien mirando el Tablero— y hasta este día
> no se habían juntado nunca. Es el ejemplo de por qué la fase 1 de `PRUEBAS.md`
> no se podía sustituir por "compila y los DTO cuadran".
>
> Ahora el backend responde **204 sin cuerpo**. Y el cliente lo recibe como
> `Response<PedidoDto>` en vez de `PedidoDto?` porque **Retrofit no sabe leer la
> nulabilidad de Kotlin en una función `suspend`**: con `PedidoDto?` veía el
> cuerpo vacío del 204 y lanzaba igual, aunque el tipo admitiera nulos. Con
> `Response<T>` la ausencia de cuerpo es un **dato**, no una excepción. El
> precio es que `Response` tampoco lanza en los errores HTTP de verdad, así que
> hay que mirar `isSuccessful` a mano; eso está centralizado en la extensión
> `viajeActualONulo()` de `RepartidorApi.kt`, para que ninguna pantalla tenga
> que saber de códigos HTTP.

**Aceptar un viaje:** `aceptandoId` guarda **qué** pedido se está aceptando (no
un booleano), así solo gira la rueda de esa tarjeta. Si falla —típicamente un
**409**, otro repartidor se adelantó— se muestra el mensaje **y se recarga la
lista**, porque lo que el repartidor está viendo ya no es la realidad.

> Sin el parche de "viaje válido" que el Expo tenía aquí: eso tapaba un bug del
> backend en vez de arreglarlo.

**Refresco cada 10 s** mientras la pantalla esté visible, más el evento de
tiempo real (§15.4).

**Los estados excluyentes** (arreglado el 29/10/2026): la pantalla distingue
"no hay viajes" de "no se pudieron cargar" con el campo `cargaFallida`, que
—a diferencia de `error`— no se vacía cuando el snackbar se muestra. Y el
`catch` solo manda el error al snackbar **si ya hay algo en pantalla**; si no,
lo cuenta la pantalla entera, para no repetir el mismo aviso cada 10 segundos.

### 13.2 `ViajeActualScreen` + ViewModel

Muestra a quién entregar: cliente, punto de encuentro, el pin en el mapa en
**modo solo lectura**, productos, total e incentivo. Refresco cada
`INTERVALO_REFRESCO` (§16.2).

**Si falla la red NO se borra el pedido en pantalla:**

```kotlin
} catch (e: Exception) {
    // No borramos el pedido que ya se mostraba: si falla la red,
    // el repartidor sigue viendo a quién tiene que entregar.
    _estado.update { it.copy(..., error = ...) }   // no toca `pedido`
}
```

El Expo lo vaciaba, dejando al repartidor en la calle sin saber la dirección.

### 13.3 `EscanerQrScreen` + `EscanerQrViewModel` — con cola offline

**La cámara:** CameraX (`ProcessCameraProvider.awaitInstance`) + ML Kit
`BarcodeScanning` en su **variante empaquetada**, que funciona sin Play Services
y sin internet. Se descartó Google Code Scanner justamente por depender de
Play Services.

**El parseo:**

```kotlin
val partes = texto.split(":")
val pedidoId = partes.firstOrNull()?.trim()?.toIntOrNull()
val codigo = partes.drop(1).joinToString(":").trim()
```

El `drop(1).joinToString(":")` es por si el hash llegara a contener dos puntos.

**Los tres resultados** (`sealed interface ResultadoEscaneo`):

| Resultado | Cuándo |
|---|---|
| `Entregado` | El servidor confirmó; muestra el incentivo acreditado |
| `GuardadoSinRed` | `IOException` → a la cola, WorkManager reintentará |
| `Error` | Cualquier otro fallo (QR incorrecto, ya entregado...) |

**La cola offline, que es lo bueno de esta pantalla:**

```
IOException ──▶ EscaneosPendientesRepository.agregar()   (DataStore propio)
           └──▶ SincronizacionEscaneos.programar()
                    └─ WorkManager, NetworkType.CONNECTED
                         └─ SincronizarEscaneosWorker.doWork()
```

- `SincronizacionEscaneos` encola un `OneTimeWorkRequest` con
  `ExistingWorkPolicy.KEEP` (no duplica) y backoff exponencial de 30 s.
- La restricción `NetworkType.CONNECTED` hace que Android lo ejecute al volver
  la red **aunque la app esté cerrada**. El Expo solo reintentaba al abrir la
  pantalla.
- El Worker **descarta los 4xx** de la cola (QR incorrecto, pedido ya
  entregado, token vencido: razones que no van a cambiar) y solo devuelve
  `Result.retry()` para fallos de red.
- `@HiltWorker` + `HiltWorkerFactory` en `AgromarketApp` + quitar el
  `WorkManagerInitializer` del manifest: **las tres cosas son necesarias**; si
  falta una, compila y revienta en ejecución.

### 13.4 `BilleteraScreen` + ViewModel

Tres bloques, y cada uno viene de una fuente distinta a propósito:

| Bloque | De dónde sale |
|---|---|
| **Balance acumulado** | De la **sesión**, no de una llamada propia: la misma fuente que lee el Perfil, así que nunca muestran números distintos |
| **Viajes realizados / Viajes cobrados** | `GET repartidor/mis-viajes` |
| **Historial de pagos** | `GET repartidor/mis-viajes
repartidor/mis-liquidaciones` |

Las tres cargas van en el mismo `cargar()` pero **con su propio `try`**: si una
falla, las otras siguen sirviendo. Un repartidor sin pagos todavía no puede
quedarse sin ver sus viajes.

**Sin bucle de refresco.** El balance solo cambia cuando *este* repartidor
completa una entrega, y al volver del escáner la pantalla se recompone y
recarga. El Expo pedía `GET auth/me` cada 15 s para leer un campo que no se
mueve.

#### Las dos listas de viajes (9/11/2026)

`liquidacion_id` es lo que las separa, y **el reparto se hace en el
ViewModel**, no en la pantalla:

```kotlin
viajesPendientes = viajes.filter { it.liquidacionId == null },
viajesCobrados   = viajes.filter { it.liquidacionId != null },
```

Así la UI no tiene que saber qué significa un `liquidacion_id` nulo; solo
pinta dos listas.

Las dos cabeceras se pliegan, con el estado en `rememberSaveable` para que
sobreviva a un giro de pantalla o a un cambio de pestaña. **Los pendientes
empiezan desplegados** porque son los que explican el balance de arriba; los
cobrados son historial y, con el tiempo, estorban.

> **Por qué no se llaman "viajes cancelados"**, que es como se pidieron: en
> Ecuador *cancelar* significa pagar, pero **dentro de esta app `cancelado` ya
> es un estado de pedido** (`EstadoPedido.CANCELADO`, un pedido anulado, en
> rojo en Mis Pedidos). La misma palabra con dos sentidos opuestos en la misma
> interfaz es una trampa, así que se dice **"cobrados"**.

#### El modelo de datos que lo hace posible

Hasta el 9/11/2026 **no se podía saber qué viajes cubría un pago**.
`liquidaciones` guardaba a quién, cuánto y cuándo; el balance se acumulaba al
entregar y se reseteaba a cero al liquidar, sin dejar correspondencia.

Se añadió `pedidos.liquidacion_id` (nullable), que el administrador sella al
pulsar **Pagar balance** en Filament:

```php
DB::transaction(function () {
    $liquidacion = Liquidacion::create([...]);

    Pedido::where('repartidor_id', $record->id)
        ->where('estado', 'entregado')
        ->whereNull('liquidacion_id')
        ->update(['liquidacion_id' => $liquidacion->id]);

    $record->update(['balance' => 0]);
});
```

- **En una transacción**: no puede quedar una liquidación cobrada sin viajes,
  ni un balance en cero sin liquidación.
- **`nullOnDelete`**: si se borra una liquidación, los pedidos **no** se
  borran; vuelven a quedar pendientes de cobro, que es el estado honesto.
- La alternativa era **deducirlo por fechas** (entregado antes del último pago
  = cobrado), que funciona porque cada pago salda el balance entero. Se
  descartó: se apoya en `updated_at`, que se mueve si un admin edita el pedido
  después, y entonces un viaje ya cobrado reaparecería como pendiente.

#### El diálogo del escáner

El mismo botón servía para los tres desenlaces y decía siempre **"Escanear
otro"**. Tras una entrega correcta eso no significa nada: el repartidor acaba
de terminar su viaje y no tiene otro QR delante. Ahora depende del resultado:

| Resultado | Botón |
|---|---|
| Entregado | **Ir a mi billetera** — donde se ve el incentivo recién acreditado |
| Guardado sin red | **Entendido** |
| Error | **Escanear otro** — el único caso en que hay algo que repetir |

## 14. Notificaciones push (FCM)

Lo esencial: **hay dos caminos distintos según si la app está en primer plano o
no**, y los dos tienen que dejar el mismo Intent.

```
                    Backend (FcmPushService)
                              │
                              ▼
                    Firebase Cloud Messaging
                              │
          ┌───────────────────┴───────────────────┐
          ▼                                       ▼
   App en PRIMER PLANO                   App cerrada / en 2.º plano
AgromarketMessagingService               El SDK dibuja la notificación
  .onMessageReceived()                   con los meta-data del manifest
          │                                       │
   NotificationCompat                      (no pasa por nuestro código)
          └───────────────┬───────────────────────┘
                          ▼
            Intent con extras tipo + pedido_id (STRING)
                          ▼
         MainActivity (singleTop) → destinoDesdeIntent()
```

### 14.1 Los tres meta-data del manifest

```xml
<meta-data android:name="com.google.firebase.messaging.default_notification_icon"
           android:resource="@drawable/ic_notificacion" />
<meta-data android:name="com.google.firebase.messaging.default_notification_color"
           android:resource="@color/verde_agromarket" />
<meta-data android:name="com.google.firebase.messaging.default_notification_channel_id"
           android:value="@string/canal_pedidos_id" />
```

Son **lo único** que el SDK puede leer para dibujar la notificación cuando la
app no está en primer plano. El id del canal va en recursos porque el manifest
no puede leer una constante de Kotlin.

`ic_notificacion.xml` es una hoja simple, no el logo: **el sistema enmascara el
icono de notificación y se queda con la silueta**, así que el logo a color
saldría como un cuadrado blanco. Es el mismo motivo por el que se descartó la
capa monochrome del icono adaptativo.

### 14.2 `PushTokenRepository` — `data/push/PushTokenRepository.kt`

DataStore propio (`"push"`) con tres claves: `token_fcm`, `token_enviado`,
`usuario_enviado`.

| Método | Qué hace | Quién lo llama |
|---|---|---|
| `guardarTokenLocal` | Guarda el token nuevo | `onNewToken` del servicio |
| `tokenActual` | Lee el local; si no hay, lo **pide** a Firebase | `registrar` |
| `registrar(usuarioId)` | Intenta, y si fue un fallo de red **encola el reintento** | `SessionRepository.init` |
| `intentarRegistrar(usuarioId)` | El intento en sí → `OK` / `REINTENTAR` / `DESCARTAR` | `registrar`, el Worker |
| `limpiarEnServidor` | Manda `null` y olvida local | `cerrarSesion` |
| `olvidarLocal` | Borra las marcas y **cancela el reintento**, sin red | `limpiarLocal` (401) |

**Por qué el intento está partido del reintento:** `intentarRegistrar` devuelve
un `ResultadoRegistro` en vez de tragarse el fallo, y quien decide qué hacer con
él es el llamante. Así el Worker puede traducirlo a `Result.retry()` y el camino
normal a "encola y sigue", sin duplicar la lógica de red. Un `4xx` es
`DESCARTAR`: reintentar un token que el servidor rechaza no lo va a arreglar.

**Y `olvidarLocal` cancela el trabajo encolado** (`cancelUniqueWork`). Sin eso,
un reintento pendiente al cerrar sesión se ejecutaría al volver la red y
volvería a atar ese teléfono al usuario que acaba de salir. La política es
`REPLACE`, no `KEEP` como en `escaneos`: allí cada escaneo pendiente es un dato
distinto que hay que conservar, aquí solo importa el último usuario que falta
por registrar.

**La memoria de "ya enviado" incluye el usuario:**

```kotlin
val yaEnviado = preferencias[claveEnviado] == token &&
                preferencias[claveUsuarioEnviado] == usuarioId
if (yaEnviado) return
```

El usuario entra en la comparación porque **el token es del dispositivo**: si
sale A y entra B en el mismo teléfono, hay que remandarlo aunque el token no
haya cambiado.

**Trampa al probar:** `onNewToken` **solo se dispara cuando el token se crea o
cambia**, no en cada arranque. El SDK guarda el suyo en
`shared_prefs/com.google.android.gms.appid.xml`. Para forzar uno nuevo:

```bash
adb shell run-as ec.uleam.fcvt.agromarket rm shared_prefs/com.google.android.gms.appid.xml
```

Por eso leer el token vía `onNewToken` es frágil, y lo correcto es pedirlo con
`tokenActual()`.

**Sobre la API deprecada:** `getToken()` / `onNewToken()` están deprecados desde
messaging 25.1.0 en favor de `register()` / `onRegistered()` con el Firebase
Installation ID. **Los dos modelos son excluyentes** (con el meta-data
`firebase_messaging_installation_id_enabled=true`, `getToken()` lanza
`IllegalStateException`; sin él, `register()` también), así que app y backend
tendrían que migrar a la vez. Se decidió quedarse: `message.token` sigue vivo en
HTTP v1 y no hay fecha de apagado anunciada. Los `@Suppress` documentan esto.

> El `@Suppress` correcto para `onNewToken` es **`OVERRIDE_DEPRECATION`**, no
> `DEPRECATION` — ese no silencia el aviso de sobrescribir un miembro deprecado.

### 14.3 `AgromarketMessagingService`

`@AndroidEntryPoint` para poder inyectar el repositorio. Declarado en el
manifest con el intent-filter `MESSAGING_EVENT`; en el merged manifest el
servicio del SDK queda con `android:priority="-500"`, así que **gana el
nuestro**.

`onMessageReceived` solo se llama en **primer plano**. Antes de dibujar:

```kotlin
if (!NotificationManagerCompat.from(this).areNotificationsEnabled()) return
```

`areNotificationsEnabled()` cubre las dos cosas: el permiso de API 33+ y que el
usuario no haya silenciado la app a mano. **`checkSelfPermission` no sirve
aquí**: en API 26-32 `POST_NOTIFICATIONS` no existe y devolvería denegado,
dejando la app muda en esos dispositivos.

**El bug latente que se arregló aquí:** los extras van como **String** por los
dos caminos.

```kotlin
putExtra(EXTRA_TIPO, datos["tipo"])
putExtra(EXTRA_PEDIDO_ID, datos["pedido_id"])   // String, no Int
```

El payload de FCM es un mapa de strings, así que la notificación que dibuja el
SDK en segundo plano pasa todo como String. Si aquí se guardara un `Int`, el
mismo dato llegaría con dos tipos según el camino y `getIntExtra` devolvería el
valor por defecto justo en el caso que menos se prueba.

**Las dos claves de identidad** (arregladas el 8/11/2026). Antes, dos avisos de
pedidos **distintos** se pisaban entre sí:

```kotlin
PendingIntent.getActivity(
    this,
    "${datos["tipo"]}:$pedidoId".hashCode(),   // requestCode, no 0
    intent,
    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
)
// ...
notificationManager.notify(datos["tipo"], pedidoId ?: ID_GENERICO, notificacion)
```

Dos mecanismos independientes, y los dos estaban mal:

- **El `PendingIntent`.** Android considera que dos PendingIntent son *el
  mismo* si coinciden requestCode, acción y datos — y **los extras no cuentan**
  para esa comparación. Con el requestCode fijo, `FLAG_UPDATE_CURRENT`
  sobrescribía los extras del aviso anterior, así que tocar la notificación del
  pedido 8 abría el 13. Ahora el requestCode sale de `tipo:pedido_id`.
- **El id de la notificación.** `notify(id)` reemplaza por id; con un id fijo,
  el aviso de un pedido borraba el del otro de la bandeja. `notify(tag, id)`
  usa **las dos cosas** como clave, con el `tipo` de tag: así "aprobado" y
  "en camino" del mismo pedido conviven, y dos pedidos distintos también.

Verificado en celular el 8/11/2026 con una notificación real.

### 14.4 `DestinoPush` — `data/push/DestinoPush.kt`

Traduce los `tipo` del backend a destinos, con la propiedad `esDeRepartidor`
que le dice a `MainActivity` si hay que cambiar de modo antes de navegar.

| `tipo` del backend | Destino | Modo | Trae |
|---|---|---|---|
| `pedido_aprobado` | Seguimiento | cliente | `pedido_id` |
| `pedido_en_camino` | Seguimiento | cliente | `pedido_id` |
| `pedido_entregado` | Seguimiento | cliente | `pedido_id` |
| `repartidor_aprobado` | Perfil | cliente | `usuario_id` |
| `repartidor_rechazado` | Perfil | cliente | `usuario_id` |
| `nuevo_pedido` | Tablero | **repartidor** | `pedido_id` |
| `incentivo_acreditado` | Billetera | **repartidor** | `pedido_id` |
| cualquier otro | `null` | — | — |

El `else -> null` es deliberado: esos `tipo` son claves libres del payload, no
un campo tipado del API. Un tipo nuevo o desconocido hace que la notificación se
vea igual y el toque simplemente abra la app donde estaba.

### 14.5 `PedirPermisoNotificaciones` — `ui/components/PermisoNotificaciones.kt`

Composable sin UI: solo provoca el diálogo del sistema una vez. Hace
`return` temprano por debajo de API 33, donde el permiso no existe. Se invoca
desde la rama `Activa` de `MainActivity`, con sesión ya iniciada, para que el
diálogo tenga sentido para el usuario.

Conceda o no, la app funciona igual: sin permiso no se dibujan avisos, pero **el
token se registra de todas formas** porque pedirlo no depende de este permiso.

---

## 15. Tiempo real (Reverb)

Reverb habla el **protocolo de Pusher**, así que se usa la librería oficial
`pusher-java-client` apuntada a nuestro host.

### 15.1 `EventoRealtime` — la frontera

```kotlin
sealed interface EventoRealtime {
    data class PedidoListoParaDelivery(val pedidoId: Int) : EventoRealtime
    data object RepartidorAprobado : EventoRealtime
    data object RepartidorRechazado : EventoRealtime
}
```

Ni el nombre del canal ni el JSON crudo salen del paquete `data/realtime`.

### 15.2 `AutorizadorCanal` — por qué no se usa el de la librería

Los canales privados necesitan una **firma calculada con el secreto de Reverb**,
que solo tiene el servidor. Hay que pedírsela.

`AutorizadorCanal` implementa `ChannelAuthorizer` **reutilizando nuestro
`OkHttpClient`**, para que el `Bearer` salga del `TokenHolder` **en el momento
de la llamada**. El `HttpChannelAuthorizer` que trae la librería obliga a fijar
las cabeceras una sola vez, y se quedaría con un token viejo al reloguear.

Apunta a `{API_HOST}/api/broadcasting/auth`, **no** al `/broadcasting/auth` que
Laravel registra por su cuenta: ese va con middleware `web` (sesión de
navegador) y a un cliente con token Bearer le responde 403.

Se usa `execute()` y no `enqueue()` porque pusher-java llama a este método de
forma **síncrona** en un hilo propio.

### 15.3 `RealtimeClient`

`@Singleton` con `conectar(usuarioId)` / `desconectar()`, llamados desde
`SessionRepository` (§6.2). Los eventos salen por un `SharedFlow` **sin replay**:
un evento perdido no se reentrega, y está bien, porque el evento solo dice
"mira otra vez" y quien lo recibe recarga desde la API.

Se suscribe a dos canales:

| Canal | Tipo | Eventos |
|---|---|---|
| `private-repartidores` | privado (firmado) | `pedido.listo_para_delivery` |
| `private-usuario.{id}` | privado (firmado) | `repartidor.aprobado`, `repartidor.rechazado` |

**Los nombres son los REALES del backend.** El Expo escuchaba
`.pedido.listo`, que no existe: el evento se llama
`pedido.listo_para_delivery` desde siempre. Era una de las cuatro razones por
las que el tiempo real nunca funcionó.

**El prefijo `private-` es parte del NOMBRE del canal**, no un detalle de la
librería: es lo que hace que el cliente pida la firma a `/broadcasting/auth`.
Laravel lo añade solo cuando el evento usa `PrivateChannel`, así que el nombre
que escribe el servidor y el que escribe el cliente tienen que coincidir
**incluido el prefijo**. Los dos canales se suscriben con `subscribePrivate` y
un `PrivateChannelEventListener`, cuyo `onAuthenticationFailure` **no es un
error**: el backend responde 403 a `private-repartidores` cuando
`estado_repartidor` no es `aprobado`, que es lo normal para un cliente que no
es repartidor. Se registra y se sigue.

`onError` registra la excepción completa; sin ella, el mensaje de la librería
("An exception was thrown by the websocket") no dice nada.

### 15.4 Quién escucha qué

- **`SessionRepository`** → `RepartidorAprobado` / `RepartidorRechazado` →
  `refrescarUsuario()`. Eso es lo que hace aparecer el modo repartidor sin que
  el usuario toque nada.
- **`TableroViewModel`** → `PedidoListoParaDelivery` → `cargar()`, **salvo si ya
  hay un viaje en curso** (el backend no dejaría aceptar otro).

### 15.5 Las cuatro razones por las que no funcionaba

Vale la pena recordarlas, porque eran independientes:

1. `BROADCAST_CONNECTION=log` en `.env` → los eventos se escribían en el log y
   nunca salían a Reverb.
2. **Ningún evento emitía en el canal `repartidores`**: los siete eventos de
   pedido iban a `admin.pedidos` (badges de Filament).
3. El nombre del evento que escuchaba el Expo no existía.
4. No había endpoint de autorización usable desde el móvil.

### 15.6 Limitación del emulador

El WebSocket **no funciona en el emulador**:

```
java.net.ConnectException: failed to connect to /192.168.100.13 (port 8080)
from /:: (port 34860): ECONNABORTED
```

El `from /::` es la causa: `java-websocket` usa un `java.net.Socket` normal, que
prefiere IPv6, y el emulador se inventa direcciones IPv6 site-local `fec0::/10`
(rango obsoleto, RFC 3879) que no llevan a ningún sitio. OkHttp no sufre esto
porque hace fallback a IPv4, y por eso **todo el HTTP funciona mientras el WS
no**. No hay arreglo por código: Android ignora `java.net.preferIPv4Stack` y
pusher-java no deja inyectar un socket factory. `adb reverse` tampoco sirve.

**En celular físico funciona.** Probado el 8/11/2026: conexión estable y los
dos canales privados recibiendo eventos (§21.5). O sea que esto es, en efecto,
una limitación del emulador y no un problema del cliente — algo que durante
días no se pudo afirmar.

---

## 16. Utilidades y componentes compartidos

### 16.1 `util/ErroresApi.kt` — un solo traductor de errores

```kotlin
fun Throwable.mensajeApi(json: Json, porDefecto: String): String
```

Prioridad: `errors[campo][0]` → `message` → `porDefecto`. Y `IOException` →
`"Sin conexión con el servidor."`

El orden importa: en un 422 de Laravel, `errors` tiene el mensaje útil
("La cédula ya está registrada") mientras `message` es genérico
("The given data was invalid"). **Lo usan los nueve ViewModels**, así que los
mensajes de error son consistentes en toda la app.

### 16.2 Las utilidades de una línea

| Archivo | Qué hace | Por qué existe |
|---|---|---|
| `util/Moneda.kt` | `BigDecimal.aDinero()` → `"$12.50"` | **Único sitio** que pone el `$`. El Expo tenía dobles `$$` |
| `util/Imagenes.kt` | `urlArchivo(nombre)` → `{host}/archivos/{nombre}` | Las imágenes se sirven **fuera** de `/api` |
| `util/Multipart.kt` | `String.comoParte()`, `Float.comoPorcentaje()` | Un campo de texto en multipart; y los pines del mapa redondeados a 2 decimales |
| `util/Refresco.kt` | `INTERVALO_REFRESCO` = 10 s | Un solo valor para las pantallas que esperan un cambio **de otra persona** |
| `util/Archivos.kt` | `Context.comoParteDeArchivo(uri, campo)` | Copia el `content://` a `cacheDir` |
| `util/Fechas.kt` | `formatearFecha(iso)` | `java.time` directo, sin desugaring (minSdk 26) |
| `util/Facultades.kt` | `FACULTADES_RESPALDO` | Respaldo, **no** fuente de verdad |
| `util/Qr.kt` | `generarQr(contenido)` → `ImageBitmap?` | zxing-core, solo la matriz |
| `util/Texto.kt` | `String.sinTildes()` | NFD + `\p{Mn}`: en Ecuador se busca sin tildes, y `contains(ignoreCase)` no ayuda con eso |
| `util/ErroresApi.kt` | `Throwable.mensajeApi` | **Único sitio** que traduce un fallo a texto: prioriza `errors[campo][0]` sobre `message` |

**`util/Qr.kt`** tiene dos decisiones no obvias:
- `ErrorCorrectionLevel.M` → el código se recupera de un 15% dañado (pantalla
  rayada, poco brillo).
- `MARGIN = 1` → sin "zona tranquila" alrededor, muchos escáneres no detectan
  el código.
- **Negro y blanco puros**: el Expo lo pintaba verde, y eso baja el contraste y
  cuesta más escanear.

### 16.3 `EstadoPedidoUi.kt` y `EstadoRepartidorUi.kt`

Extensiones sobre los enums, con `when` **exhaustivo**:

```kotlin
fun EstadoPedido.etiqueta(metodo: MetodoEntrega): String = when (this) { ... }
val EstadoPedido.color: Color get() = when (this) { ... }
```

El Expo duplicaba un `ESTADO_CONFIG` en dos pantallas y se desincronizaban.
Aquí hay un solo sitio, y **añadir un estado al enum no compila** hasta que se
decide su etiqueta y su color.

`etiqueta` es una **función con parámetro**, no una propiedad, y eso es
deliberado: `listo_para_delivery` tiene que leerse "Listo para retirar" cuando
no hay delivery, y con un parámetro obligatorio **ningún sitio puede
olvidarse** de pasar el método. Como propiedad, olvidarlo compilaba.

`EstadoRepartidor.puedePostular` replica la regla del backend solo para no
ofrecer un botón que fallaría.

### 16.4 `ImagenProducto.kt`

Marcador único para productos sin foto **o con foto rota** (vía `onError` de
Coil). El logo de respaldo se pide a Coil con `size(240)` para no decodificar
una imagen de 4,6 MB en cada hueco de la lista.

### 16.5 `MapaCampus.kt` — el componente propio

144 líneas, sin librerías de mapas. Un `Image` con zoom y arrastre:

- `detectTransformGestures` → zoom y desplazamiento.
- `graphicsLayer` → aplica la transformación al dibujar.
- `detectTapGestures` → pone el pin tocando, **solo si `onPinCambiado != null`**.

**El cálculo del porcentaje** invierte la transformación:

```
(punto - centro - desplazamiento) / escala + centro
```

**El Expo no dividía por el zoom**, y por eso allí el pin se descuadraba al
acercar.

El pin se dibuja **fuera** de la capa escalada, para que no crezca con el zoom.

**Un componente para dos usos:** `onPinCambiado` nullable significa modo solo
lectura. El Expo tenía dos componentes (`MapaCampus` y `MapaCampusPreview`).

> El asset `mapa_campus.webp` (3778×3191, lossy) se carga con una
> `ImageRequest` de Coil a 2400 px y `RGB_565` (~9,7 MB) para que el zoom no se
> vea borroso.
>
> **Es provisional.** Al cambiarlo hay que actualizar `RELACION_MAPA`, y tener
> en cuenta que los pines guardados son porcentajes de **esa** imagen: si cambia
> el encuadre, los pines viejos apuntan a otro sitio.

### 16.6 Tema — `ui/theme/`

`Color.kt` tiene la paleta del logo (verde `#1A5C1A`, naranja `#E87722`) más
neutros y colores de estado. `Theme.kt` define **solo esquema claro**, sin color
dinámico de Material You: es una app de marca, y el verde y el naranja son del
logo.

---

## 17. El backend

Laravel 13 + Sanctum + PostgreSQL + Filament, en Docker. Vive en `backend/` de
este mismo repo (entró con `git subtree`, conservando sus 44 commits).

### 17.1 Rutas — `routes/api.php`

**Públicas** (sin token):

| Ruta | Qué devuelve |
|---|---|
| `GET configuraciones/publicas` | Mapa plano: datos de la cuenta bancaria, `costo_delivery`, `incentivo_repartidor` |
| `GET facultades` | `AuthController::FACULTADES`. Pública a propósito: no es sensible y así el selector funciona aunque el token haya expirado |
| `POST auth/login` | Correo y clave. **No se usa en la app** |
| `POST auth/register` | **No se usa en la app** |
| `POST auth/microsoft` | El login real |

**Protegidas** con `auth:usuario` — **ojo, el guard es `auth:usuario`, no
`auth:sanctum`**, que es el detalle que hace tropezar al añadir rutas:

```
auth/logout · auth/me · auth/push-token · auth/postular-repartidor
auth/completar-perfil · broadcasting/auth
productos · categorias
pedidos (GET, POST) · pedidos/{pedido}
repartidor/disponibles · repartidor/viaje-actual
repartidor/{pedido}/accept · repartidor/{pedido}/complete
repartidor/mis-liquidaciones
```

### 17.2 `AuthController`

| Método | Nota |
|---|---|
| `microsoft` | Valida el token consultando `graph.microsoft.com/v1.0/me`, así no hay que verificar la firma del JWT. **Valida el dominio** contra `DOMINIOS_INSTITUCIONALES` → 403 |
| `completarPerfil` | Devuelve el usuario pelado, igual que `me` |
| `postularRepartidor` | Valida la facultad con `Rule::in(self::FACULTADES)` |
| `me`, `logout`, `updatePushToken`, `misLiquidaciones` | |
| `login`, `register` | Existen en el backend, **ningún cliente los llama** |

**Las dos constantes públicas:**

```php
public const DOMINIOS_INSTITUCIONALES = ['uleam.edu.ec', 'live.uleam.edu.ec'];
public const FACULTADES = [ /* 6 facultades del campus de Manta */ ];
```

`FACULTADES` se expone en `GET /api/facultades` — fuente única, el móvil ya no
mantiene su propia copia. **Decidido:** las facultades siguen siendo constante
en código, sin tabla ni CRUD en Filament (cambian cada varios años, y
`usuarios.facultad` guarda el texto, así que un renombrado exigiría migrar
datos).

`esCorreoInstitucional()` parte el correo por la arroba y compara el **dominio
completo** contra la lista. Con `str_ends_with` pasaría algo como
`atacante@uleam.edu.ec.otrodominio.com`.

### 17.3 `PedidoController`

| Método | Qué hace |
|---|---|
| `index` | Pedidos del cliente autenticado, más recientes primero |
| `store` | **El pedido nace en `pendiente_validacion`** |
| `show` | 403 si el pedido no es del cliente |
| `accept` | Asigna repartidor, pasa a `en_camino` |
| `complete` | Valida el QR, pasa a `entregado`, acredita el incentivo |
| `disponibles` | `listo_para_delivery` + `delivery` + sin repartidor |
| `viajeActual` | El viaje `en_camino` del repartidor, o `null` |
| `misViajes` | Los pedidos **entregados** por ese repartidor, con su `liquidacion_id`: lo que parte la Billetera en dos listas (§13.4) |

**`store`** exige cédula antes que nada (`PROBLEMAS.md` 2.4), calcula el total
en el servidor (nunca confía en el cliente), valida el stock, suma
`costo_delivery` si aplica, sube el comprobante a
`storage/app/public/comprobantes`, y calcula `numero_orden_cliente` como
`max(...) + 1` por cliente.

> **El orden importa y no es el intuitivo.** El comprobante se escribe en
> **disco antes** de abrir la transacción, porque la ruta tiene que entrar en la
> fila. Si la transacción hace *rollback* —falta de stock, que lanza una
> `ValidationException` desde dentro y sale como **422**— la fila desaparece y el
> archivo se queda. Mover la escritura **dentro** de la transacción no arregla
> nada: `DB::transaction` revierte **filas, no ficheros**. De ahí el
> `try/catch (\Throwable)` que borra el comprobante y **vuelve a lanzar**
> (`PROBLEMAS.md` 5.5).

**`accept`** es la parte mejor escrita del backend. Cuatro validaciones previas
y luego una transacción con **`lockForUpdate()`** y doble comprobación dentro:

```php
$pedidoFresh = Pedido::where('id', $pedido->id)
    ->where('estado', 'listo_para_delivery')
    ->whereNull('repartidor_id')
    ->lockForUpdate()
    ->first();
if (!$pedidoFresh) return null;   // otro se adelantó
```

Si la transacción devuelve `null`, responde **409**, que es lo que el Tablero
traduce a "este viaje ya fue aceptado por otro repartidor".

**`complete`** valida en orden: que seas el repartidor asignado (403), que el
estado lo permita (422), que el `codigo_qr` coincida con `codigo_qr_hash` (422).
Luego, en transacción, pasa a `entregado` e **incrementa el balance** con el
`incentivo_repartidor` de la tabla `configuraciones`. Manda **dos** push: al
cliente (`pedido_entregado`) y al repartidor (`incentivo_acreditado`).

### 17.4 `PedidoAprobacionService` — la bisagra del flujo

```php
public static function aprobar(Pedido $pedido): Pedido
```

En una transacción: **baja el stock** de cada detalle y **genera el
`codigo_qr_hash`** (un UUID). Si falta stock, lanza excepción sin tocar nada.
Luego emite `PedidoAprobado` y manda el push `pedido_aprobado`.

Se llama desde **dos** sitios: la aprobación manual en Filament
(`PedidoResource`).

**Esto es lo que hace aparecer el QR en la app del cliente**, sin que toque
nada: su pantalla de seguimiento está preguntando cada 10 segundos.

### 17.5 `FcmPushService` — FCM HTTP v1 a mano

Sustituyó a `ExpoPushService` (borrado). Habla FCM HTTP v1 **sin
`kreait/firebase-php` ni `google/apiclient`**: firma un JWT RS256 con la clave
privada de la cuenta de servicio (`openssl_sign`), lo cambia por un access token
en `oauth2.googleapis.com` y manda a `messages:send`. Guzzle y openssl ya
estaban, así que no hizo falta tocar `composer.json`.

```php
public static function enviar(array $tokens, string $titulo, string $cuerpo, array $data = []): void
```

Detalles que no son obvios:

- **Todos los valores de `data` se castean a string**: FCM responde
  400 `INVALID_ARGUMENT` si no (`pedido_id` es int en PHP, y el cliente lo lee
  con `getStringExtra`).
- `android.notification.channel_id = "pedidos"` **tiene que coincidir** con el
  canal que crea `AgromarketApp.onCreate`.
- HTTP v1 **no manda a varios tokens en una llamada** (eso era la API legacy),
  así que hay un bucle.
- `UNREGISTERED` y `NOT_FOUND` **borran** el token del usuario (app
  desinstalada o token caducado). `INVALID_ARGUMENT` **no**, porque casi
  siempre es un payload mal construido y borrarlo taparía el bug.
- El access token se cachea con **`Cache::put` y no `Cache::remember`**: con
  `remember`, un fallo que devuelve `null` se guardaría y la app se quedaría
  muda una hora.
- Manda `notification` **y** `data`: así el SDK dibuja en segundo plano y
  nosotros en primer plano. Solo-data llegaría siempre a `onMessageReceived`
  pero lo puede retrasar el modo Doze.

**Dónde está la clave:** `FIREBASE_CREDENTIALS_BASE64` en `backend/.env`, el
JSON entero en base64 en una sola línea. Motivos: `.env` está en
`.dockerignore`, así que la clave privada **no entra en la imagen** (un archivo
en `storage/app/` sí quedaría cocido dentro, porque el Dockerfile hace
`COPY . .`); y el `--env-file` de Docker no interpreta comillas ni escapes, así
que un PEM multilínea se leería mal.

> **Es un secreto de servidor**, a diferencia del `google-services.json` del
> cliente. Si se filtra hay que **revocar la clave** en la consola de Firebase.

### 17.6 Eventos y canales

`routes/channels.php` declara tres canales:

```php
Broadcast::channel('repartidores', fn (Usuario $u) => $u->estado_repartidor === 'aprobado');
Broadcast::channel('usuario.{usuarioId}', fn (Usuario $u, int $id) => $u->id === $id);
Broadcast::channel('admin.pedidos', fn (Usuario $u) => $u->rol === 'administrador');
```

Los **nueve** eventos de `app/Events/` implementan `ShouldBroadcastNow`
(**síncrono**, sin worker de colas). Quién dispara cada uno:

| Evento | Lo dispara | Canales |
|---|---|---|
| `PedidoCreado` | `PedidoController::store` | `admin.pedidos` |
| `PedidoAprobado` | `PedidoAprobacionService::aprobar` | `admin.pedidos` |
| `PedidoRechazado` | `PedidoResource` (Filament) | `admin.pedidos` |
| `PedidoListoParaDelivery` | `ProduccionResource` (Filament) | `admin.pedidos` **y `private-repartidores`** |
| `PedidoAceptadoRepartidor` | `PedidoController::accept` | `admin.pedidos` |
| `PedidoEntregado` | `PedidoController::complete` | `admin.pedidos` |
| `RepartidorAprobado` | `UsuarioResource` (Filament) | `private-usuario.{id}` |
| `RepartidorRechazado` | `UsuarioResource` (Filament) | `private-usuario.{id}` |
| `BalanceActualizado` | `PedidoController::complete` y `LiquidacionResource` | `private-usuario.{id}` |

(`PedidoAsignadoDelivery` existió y **no lo disparaba nadie**; se borró el
7/11/2026, junto con su listener en `NavigationBadges`.)

Los tres que llegan al móvil se emiten con `Eventos::emitirAOtros()`, que por
debajo hace `broadcast(new ...)->toOthers()`. `toOthers()` excluye la conexión
que lo origina (la del navegador del admin), identificada por la cabecera
`X-Socket-ID`; el móvil es otra conexión, así que lo recibe.

> `PedidoListoParaDelivery::broadcastAs()` sigue llamándose
> `pedido.listo_para_delivery`. **No se renombró** porque `admin.pedidos` ya lo
> consume en Filament y cambiarlo rompería los badges del admin.

#### `App\Support\Eventos` — por qué los eventos no se emiten directamente

Ningún sitio llama ya a `event()` ni a `broadcast()` a pelo. Todos pasan por:

```php
Eventos::emitir($evento);        // event($evento)
Eventos::emitirAOtros($evento);  // broadcast($evento)->toOthers()
```

Las dos envuelven la llamada en un `try/catch` que registra un `Log::warning`
y **sigue**. Esto arregla un fallo serio encontrado el 8/11/2026:

Los ocho eventos son `ShouldBroadcastNow`, o sea que se publican en Reverb de
forma **síncrona, dentro de la misma petición HTTP**. Si Reverb está caído, el
cliente de Pusher lanza una excepción, y esa excepción sube por toda la pila.
Cuando el `event()` iba **dentro de un `DB::transaction`** —que es el caso de
`PedidoController::store`— hacía **rollback**: se perdía el pedido entero, con
su comprobante ya subido al disco, solo porque el WebSocket no estaba
levantado. Y levantar Reverb es un paso aparte (`backend.ps1 reverb`), así que
olvidarlo es lo normal, no lo excepcional.

El criterio es el que manda aquí: **el tiempo real es una comodidad**. Que el
Tablero no se recargue solo es un inconveniente; que un pedido no se guarde es
una venta perdida. Así que el fallo se registra y la operación continúa.

Complemento en `config/broadcasting.php`: `connect_timeout => 1` y
`timeout => 2` en los `client_options` de Reverb. Sin ellos, un Reverb que
**no responde** (distinto de uno que rechaza la conexión) colgaba la petición
hasta el timeout por defecto de Guzzle, y el cliente se quedaba esperando.

> **Por qué no se usa la cola** (`ShouldBroadcast` en vez de
> `ShouldBroadcastNow`), que sería la solución de libro: `QUEUE_CONNECTION` es
> `database` pero **nadie ejecuta `queue:work`** (ver `scripts/backend.ps1`).
> Los eventos se acumularían en la tabla `jobs` y el tiempo real dejaría de
> funcionar **sin un solo error**, que es peor que esto. El día que haya un
> worker, el camino correcto es `ShouldBroadcast` y quitar este envoltorio.

#### `admin.pedidos` dejó de ser público (9/11/2026)

Los seis eventos de pedido emitían con `new Channel('admin.pedidos')`, o sea
**canal público**, y su `broadcastWith()` incluye `'cliente' =>
nombre_completo`: el **nombre de la persona que compra**, además de id,
estado, método y total. Cualquiera con la clave pública de Reverb y acceso al
puerto 8080 podía escucharlo.

Es el mismo fallo que se cerró en `repartidores` el 7/11, en el canal de al
lado, y se pasó por alto entonces.

Al cerrarlo salieron **dos cosas más**, y las dos llevaban ahí desde siempre:

1. **El callback de autorización pedía el modelo equivocado.** Decía
   `function (Usuario $usuario) { return $usuario->rol === 'administrador'; }`,
   pero el administrador entra al panel como **`App\Models\User`** (tabla
   `users`, guard `web`), no como `Usuario`, que es el modelo del móvil. Y
   `usuarios` no tiene **ningún** administrador. O sea que ni siquiera habría
   autorizado al admin real. Nunca se notó porque en un canal público el
   callback **no llega a ejecutarse**.

   Ahora el parámetro va **sin tipo** a propósito: a este canal pueden llegar
   peticiones desde los **dos** endpoints de autorización —el
   `/broadcasting/auth` web del panel y el `/api/broadcasting/auth` del
   móvil—, y con un tipo fijo el del otro modelo reventaría con un
   `TypeError` (500) en vez de recibir un 403 limpio.

2. **Nadie escuchaba ese canal.** No hay ninguna inicialización de Echo en el
   backend: `resources/js/app.js` contiene literalmente `//` y no existe
   ningún `new Echo` en el proyecto. Los `echo:` de `NavigationBadges` nunca
   se disparan porque `window.Echo` no existe en el navegador del admin.

   Por eso cerrar el canal **no rompe nada**: los badges del panel ya se
   calculaban solo en `mount()`, al cargar la página. Los listeners se pasaron
   igualmente a `echo-private:` para que, el día que se conecte Echo, el canal
   esté bien desde el primer momento.

> **Lo que falta para que los badges sean de verdad en vivo** es inicializar
> Echo en el panel apuntando a Reverb. No se hizo aquí porque es trabajo del
> lado admin y no afecta a la app, que es el objeto de la tesis.

#### El balance en tiempo real — `BalanceActualizado`

El balance del repartidor cambia por **dos** motivos, y solo uno se veía:

| Motivo | Antes | Ahora |
|---|---|---|
| Entrega (lo hace el propio repartidor) | Se veía: al volver del escáner la pantalla recarga | Igual, más el evento |
| **Pago del admin** (ocurre en Filament, en otro dispositivo) | **No se veía** hasta arrastrar para refrescar | Llega al instante |

El evento viaja por `private-usuario.{id}`, el **mismo canal** que ya usan
`repartidor.aprobado` y `repartidor.rechazado`, así que no hubo que suscribir
nada nuevo: ese canal está conectado desde que hay sesión.

En el cliente, `SessionRepository` lo traduce a `refrescarUsuario()`. Como el
balance **se deriva de la sesión** (§13.4), con eso se actualizan a la vez el
Perfil y la Billetera sin que ninguna pantalla pida nada.

`BilleteraViewModel` escucha además el mismo evento, pero **solo recarga
cuando `motivo == "liquidacion"`**: tras un pago los viajes saltan de
"realizados" a "cobrados", y ese cambio solo lo sabe el servidor. Tras una
entrega no hace falta, porque la pantalla ya recarga al volver del escáner.

> El payload lleva el balance, pero **el cliente no lo usa**: pide `auth/me` y
> deja que el número siga saliendo de una sola fuente. Si lo tomara del
> evento, Perfil y Billetera podrían acabar mostrando cifras distintas.

### 17.7 Filament — el panel del admin

En `http://127.0.0.1:8000/admin`. Los Resources que importan para el flujo:

| Resource | Para qué |
|---|---|
| `PedidoResource` | **Aprobar** (llama a `PedidoAprobacionService`) y **rechazar** con motivo |
| `ProduccionResource` | Marcar **"Listo para entrega"** → emite el evento y manda push a los repartidores aprobados |
| `UsuarioResource` | **Aprobar / rechazar postulaciones** de repartidor |
| `ConfiguracionResource` | `costo_delivery`, `incentivo_repartidor`, datos de la cuenta |
| `ProductoResource`, `CategoriaResource` | Catálogo y stock |
| `LiquidacionResource`, `HistorialLiquidacionResource` | Pagos a repartidores |
| `DeliveryResource`, `HistorialPedidoResource` | Consulta |

Más tres widgets de dashboard (`DashboardStats`, `PedidosDiariosChart`,
`TopProductosChart`).

> **Detalle de `ProduccionResource`:** el evento de WebSocket se emite para
> **retiro y delivery**, pero el push `nuevo_pedido` **solo si es delivery**.
> Consecuencia menor: un pedido de retiro hace que el Tablero recargue sin
> necesidad (la lista vuelve igual, porque `disponibles` filtra por delivery).

### 17.8 Modelos

| Modelo | Tabla | Notas |
|---|---|---|
| `Usuario` | `usuarios` | **El del móvil.** `Authenticatable`, guard `usuario`. Relaciones: `pedidosComoCliente`, `pedidosComoRepartidor`, `liquidaciones` |
| `User` | `users` | El de Filament (admin). **Son dos tablas distintas** |
| `Pedido` | `pedidos` | `cliente()`, `repartidor()`, `detalles()` |
| `DetallePedido` | `detalle_pedido` | |
| `Producto`, `Categoria` | | |
| `Configuracion` | `configuraciones` | `Configuracion::get('clave', $default)` — clave/valor |
| `Liquidacion` | `liquidaciones` | |

La separación `Usuario` / `User` es la que explica por qué el guard es
`auth:usuario`.

### 17.9 Las 22 migraciones

El orden cuenta la historia del proyecto: tablas base → campos de repartidor →
configuraciones y liquidaciones → `expo_push_token` → estado `cancelado` →
`numero_orden_cliente` → `cedula`/`clave` nullable + `microsoft_id` (el cambio
a login con Microsoft) → `telefono` → el renombrado de
`expo_push_token` a `fcm_token`, que cierra el paso por Expo → `liquidacion_id`
en pedidos (§13.4) → los índices.

### 17.10 Índices

Hasta el 9/11/2026 las tablas del negocio tenían **solo su clave primaria** y
tres `unique` sueltos. **Ninguna clave foránea estaba indexada.**

> En MySQL eso no pasa, porque crea el índice de la foránea automáticamente.
> **PostgreSQL no lo hace**, y Laravel tampoco lo añade: `foreignId()` crea la
> columna y la restricción, nada más. Es el despiste clásico al pasar de uno a
> otro, y no da ningún síntoma hasta que hay datos.

Los que hay ahora, y qué consulta sostiene cada uno:

| Índice | Para qué |
|---|---|
| `pedidos (cliente_id, created_at)` | "Mis pedidos": filtra por cliente y ordena por fecha |
| `pedidos (repartidor_id, estado)` | `viaje-actual` y `mis-viajes` |
| `pedidos (estado)` | Los tres contadores de los badges del admin, en cada carga del panel |
| `pedidos (liquidacion_id)` | Foránea: borrar una liquidación |
| `detalle_pedido (pedido_id)` | El eager load de `detalles.producto`, en **todos** los listados |
| `detalle_pedido (producto_id)` | Foránea: borrar o cambiar un producto |
| `productos (categoria_id)` | Foránea, y el filtrado si alguna vez vuelve al servidor |
| `liquidaciones (usuario_id)` | `mis-liquidaciones`, y la foránea hacia usuarios |

Dos cosas que conviene entender de ellos:

- **El compuesto va "primero lo que filtra, después lo que ordena".** Y no hace
  falta declararlo `DESC`: un btree se recorre en los dos sentidos, y el plan
  lo confirma con un `Index Scan Backward`.
- **El de `estado` da un `Index Only Scan`** en los contadores: la cuenta se
  resuelve sin tocar la tabla, solo con el índice.

> **Con los datos de hoy el planificador los ignora, y hace bien**: recorrer
> 15 filas es más rápido que leer un índice. Se comprobó que son los correctos
> forzando el plan con `SET enable_seqscan = off`, y los cuatro casos eligen
> el índice esperado. El beneficio real llega con volumen — `detalle_pedido`
> es la que más crece, varias filas por pedido— y **ya mismo en los borrados**:
> sin índice en la columna que apunta, comprobar una foránea al borrar un
> usuario o un producto es un recorrido completo de la tabla hija, con más
> bloqueos de los necesarios.

**No hay índice para el buscador** (`productos.nombre`) a propósito: el
filtrado es **local** en el cliente, que se descarga el catálogo una vez
(§9.1), así que no existe ninguna consulta que lo use. El día que el catálogo
crezca y la búsqueda vuelva al servidor hará falta algo más que un btree,
porque busca por substring e ignorando tildes: ahí tocan trigramas (`pg_trgm`)
o `tsvector`.

---

## 18. Ciclo de vida completo de un pedido

La sección para recordar cómo encaja todo. Cada paso dice **quién actúa** y
**qué archivo**.

### Paso 1 — El cliente arma el pedido

```
CatalogoScreen           → CarritoRepository.agregar()
CarritoScreen            → cambiarCantidad / quitar
CheckoutScreen           → elige retiro o delivery, pin en el mapa,
                           sube el comprobante con el Photo Picker
CheckoutViewModel        → POST /api/pedidos (multipart)
PedidoController::store  → valida stock, calcula total EN EL SERVIDOR,
                           crea el pedido en `pendiente_validacion`
                           y emite PedidoCreado → badge en Filament
```

El carrito se vacía y la app navega a Mis pedidos.

### Paso 2 — El admin valida el pago

```
Filament → PedidoResource → acción "Aprobar"
  └─ PedidoAprobacionService::aprobar()
       ├─ baja el stock de cada producto
       ├─ genera codigo_qr_hash (UUID)
       ├─ estado → `preparando`
       ├─ event(PedidoAprobado)              → badge admin
       └─ FcmPushService: tipo `pedido_aprobado`
```

En el móvil: la notificación llega, **y aunque el usuario no la toque**, la
pantalla de seguimiento está preguntando cada 10 s y el QR aparece solo —
**solo si el pedido es de delivery** (§11). Si la toca, `destinoDesdeIntent` →
`DestinoPush.Pedido` → dos saltos → Seguimiento.

### Paso 3 — El admin marca que está físicamente listo

```
Filament → ProduccionResource → acción "Listo para entrega"
  ├─ estado → `listo_para_delivery`
  ├─ broadcast(PedidoListoParaDelivery)->toOthers()
  │     └─ canal `repartidores` → RealtimeClient → TableroViewModel.cargar()
  └─ si es delivery: push `nuevo_pedido` a TODOS los repartidores aprobados
```

El Tablero de cada repartidor se recarga solo.

### Paso 4 — Un repartidor acepta

```
TableroScreen → diálogo de confirmación → TableroViewModel.aceptar()
  └─ POST /api/repartidor/{id}/accept
       ├─ 4 validaciones + transacción con lockForUpdate()
       ├─ repartidor_id = yo, estado → `en_camino`
       ├─ event(PedidoAceptadoRepartidor)
       └─ push al cliente: tipo `pedido_en_camino`
```

Si otro se adelantó: **409**, mensaje y recarga de la lista.

### Paso 5 — La entrega

```
Cliente:     SeguimientoPedidoScreen muestra el QR "{pedidoId}:{hash}"
Repartidor:  EscanerQrScreen (CameraX + ML Kit) lo lee
             └─ EscanerQrViewModel.procesarCodigo() parte por ":"
                  └─ POST /api/repartidor/{id}/complete {codigo_qr}
```

`PedidoController::complete`: valida repartidor (403), estado (422) y hash
(422). En transacción: estado → `entregado` y `balance += incentivo`. Emite
`PedidoEntregado` y manda **dos** push: `pedido_entregado` al cliente e
`incentivo_acreditado` al repartidor.

**Si no hay red:** el escaneo va a la cola (`EscaneosPendientesRepository`) y
WorkManager lo reintenta al volver la conexión, aunque la app esté cerrada.

### Paso 6 — Cierre

El cliente ve `entregado` y **el polling se apaga** (`esEstadoFinal`). El
repartidor ve el balance nuevo en la Billetera, derivado de la sesión. Si toca
la notificación de incentivo: `incentivo_acreditado` → cambio a modo repartidor
→ Billetera.

---

## 19. Entorno de desarrollo

### Arrancar todo

```powershell
./scripts/docker.ps1 up        # PostgreSQL (puerto 5433 en el host)
./scripts/backend.ps1 start    # Laravel en el 8000
./scripts/backend.ps1 reverb   # WebSockets en el 8080
```

Más cómodo: los accesos directos de `D:\Servidores\Agromarket` (Iniciar /
Detener / Reconstruir), que hacen los tres pasos y abren Docker Desktop si está
cerrado. Cada uno tiene una sola línea `set "AGRO=..."`, lo único que hay que
cambiar si el repo se mueve.

Para apagar: `./scripts/backend.ps1 stop` y `./scripts/docker.ps1 down`.

### La regla que más tiempo hace perder

**El backend NO monta volumen.** Cualquier cambio en código PHP o en
`backend/.env` exige:

```powershell
./scripts/backend.ps1 rebuild   # reconstruye la imagen
./scripts/backend.ps1 start     # y arrancar de nuevo
```

Cambios en **datos** (migraciones, seeds) no lo requieren.

### Compilar la app

```powershell
$env:JAVA_HOME = "D:\Android Studio\jbr"; .\gradlew :app:assembleDebug
```

`adb` está en `D:\Android\Sdk\platform-tools` y **no** está en el PATH.

### Emulador vs celular físico

| | `API_HOST` | WebSocket |
|---|---|---|
| **Emulador** | `http://10.0.2.2:8000` | **No funciona** (§15.6) |
| **Celular físico** | la IP de la PC en la WiFi | Funciona |

Cambiar `local.properties` **obliga a recompilar**, porque va a `BuildConfig`.

El tráfico http sin cifrar está permitido **solo en debug**, vía
un `network_security_config.xml` **generado** desde `API_HOST` (§4.1c), que
permite http en claro solo contra ese host.

### Si se clona el repo en limpio

El backend **no arranca** hasta recrear `backend/.env` a mano: está en
`.gitignore` y lleva `APP_KEY`, `FIREBASE_CREDENTIALS_BASE64` y las variables
`REVERB_*`. `.env.example` documenta todas. Tampoco vienen las imágenes ya
subidas de `backend/storage/app/public`.

### Datos de prueba

Usuario cliente creado en Filament: `e1234567890@live.uleam.edu.ec`.

---

## 20. Mapa de archivos

78 archivos Kotlin. Esta tabla es para buscar: **"¿dónde estaba X?"**

### Raíz

| Archivo | Qué es |
|---|---|
| `AgromarketApp.kt` | `@HiltAndroidApp`, canal de notificaciones, fábrica de Workers |
| `MainActivity.kt` | Única Activity. `Raiz()` decide por `EstadoSesion`; `rememberDestinoPush()` |

### `data/` — todo lo compartido, todo `@Singleton`

| Archivo | Qué hace | Lo usan |
|---|---|---|
| `auth/MicrosoftAuthClient.kt` | MSAL envuelto en `suspend` | `LoginViewModel`, `SesionViewModel` |
| `carrito/CarritoRepository.kt` | Carrito en memoria, tope de stock | Catálogo, Carrito, Checkout, `SessionRepository` |
| `configuraciones/ConfiguracionesRepository.kt` | Caché de `configuraciones/publicas` con `Mutex` | Checkout, Tablero, ViajeActual, Escáner |
| `escaneos/EscaneoPendiente.kt` | DTO de la cola | repositorio y worker |
| `escaneos/EscaneosPendientesRepository.kt` | DataStore `"escaneos_pendientes"` | `EscanerQrViewModel`, worker |
| `escaneos/SincronizacionEscaneos.kt` | Encola el trabajo en WorkManager | `EscanerQrViewModel` |
| `escaneos/SincronizarEscaneosWorker.kt` | Reintenta; descarta los 4xx | WorkManager |
| `push/PushTokenRepository.kt` | Token de FCM y su registro | `SessionRepository`, servicio |
| `push/AgromarketMessagingService.kt` | Recibe push en primer plano | el SDK de Firebase |
| `push/DestinoPush.kt` | Traduce `tipo` → destino | `MainActivity`, los dos NavHost |
| `push/RegistrarPushTokenWorker.kt` | Reintenta el registro cuando vuelve la red | WorkManager |
| `realtime/EventoRealtime.kt` | Los tres eventos, ya traducidos | `SessionRepository`, `TableroViewModel` |
| `realtime/AutorizadorCanal.kt` | Firma los canales privados | `RealtimeClient` |
| `realtime/RealtimeClient.kt` | Pusher/Reverb, eventos en `SharedFlow` | `SessionRepository`, `TableroViewModel` |
| `remote/AuthApi.kt` | 7 endpoints de sesión y perfil | muchos |
| `remote/AuthInterceptor.kt` | `Accept`, `Bearer`, detección del 401 | OkHttp |
| `remote/CatalogoApi.kt` | `productos`, `categorias` | `CatalogoViewModel` |
| `remote/PedidoApi.kt` | pedidos, configuraciones, multipart | Checkout, MisPedidos, Seguimiento, Tablero, ViajeActual, Escáner |
| `remote/RepartidorApi.kt` | 5 endpoints del repartidor | los 4 ViewModels del modo + worker |
| `remote/dto/*` | 6 archivos de DTOs y serializadores | toda la app |
| `session/EstadoSesion.kt` | La `sealed interface` de 4 estados | `MainActivity`, Perfil, Billetera |
| `session/SessionEvents.kt` | `SharedFlow` del 401 | interceptor → `SessionRepository` |
| `session/SessionRepository.kt` | **El centro de la app** | casi todo |
| `session/TokenHolder.kt` | El token en memoria, `@Volatile` | interceptor, `AutorizadorCanal` |

### `di/`

| Archivo | Qué hace |
|---|---|
| `NetworkModule.kt` | `Json`, `OkHttpClient`, `Retrofit` y las 4 APIs |

### `ui/` — una pantalla, un ViewModel

| Pantalla | ViewModel | Qué hace |
|---|---|---|
| `auth/LoginScreen` | `LoginViewModel` | Botón de Microsoft, snackbar |
| `auth/CompletarPerfilScreen` | `CompletarPerfilViewModel` | Cédula y teléfono |
| `client/CatalogoScreen` | `CatalogoViewModel` | Buscador, chips, lista, filtrado local |
| `client/CarritoScreen` | `CarritoViewModel` | Filas ±, total, vaciar |
| `client/CheckoutScreen` | `CheckoutViewModel` | Método, mapa, comprobante, multipart |
| `client/MisPedidosScreen` | `MisPedidosViewModel` | Lista de pedidos del cliente |
| `client/SeguimientoPedidoScreen` | `SeguimientoPedidoViewModel` | QR, línea de tiempo, polling que se apaga |
| `client/PerfilScreen` | `PerfilViewModel` | Datos, postular, cerrar sesión |
| `courier/TableroScreen` | `TableroViewModel` | Viajes disponibles, aceptar |
| `courier/ViajeActualScreen` | `ViajeActualViewModel` | A quién entregar, pin solo lectura |
| `courier/EscanerQrScreen` | `EscanerQrViewModel` | Cámara, cola offline |
| `courier/BilleteraScreen` | `BilleteraViewModel` | Balance y liquidaciones |
| — | `ui/SesionViewModel` | Reexpone la sesión; `cerrarSesion()` |

| Navegación y tema | Qué hace |
|---|---|
| `navigation/Rutas.kt` | Las 10 rutas type-safe |
| `navigation/NavegacionCliente.kt` | Scaffold + 4 pestañas + NavHost |
| `courier/NavegacionRepartidor.kt` | Idem, cabecera naranja, 4 pestañas |
| `theme/Color.kt`, `Theme.kt`, `Type.kt` | Paleta del logo, solo esquema claro |

| Componentes | Qué hace |
|---|---|
| `components/MapaCampus.kt` | Zoom, arrastre y pin. Selección o solo lectura |
| `components/ImagenProducto.kt` | Imagen con marcador para foto ausente o rota |
| `components/EstadoPedidoUi.kt` | `etiqueta(metodo)` y `color` de `EstadoPedido` |
| `components/EstadoRepartidorUi.kt` | Idem + `puedePostular` |
| `components/PermisoNotificaciones.kt` | Diálogo de `POST_NOTIFICATIONS` |

### `util/` — diez archivos, ninguno de más de 40 líneas

Ver §16.2 para la tabla completa.

### Recursos que importan

| Recurso | Para qué |
|---|---|
| `res/raw/msal_config.json` | Configuración de MSAL (client_id, tenant, redirect) |
| `app/google-services.json` | Configuración de Firebase. **Del cliente, no es secreto** |
| `res/drawable/ic_notificacion.xml` | Hoja simple: el sistema enmascara el icono |
| `res/drawable/ic_qr.xml`, `ic_billetera.xml` | Vectores propios del modo repartidor |
| `res/values/strings.xml` | `canal_pedidos_id` = `"pedidos"` |
| `res/mipmap-*/ic_launcher_frente.png` | Icono adaptativo con el logo al 66% sobre blanco |
| `assets/mapa_campus.webp` | 3778×3191. Provisional |
| `app/build/generated/res/generarSeguridadRed*/` | `network_security_config.xml` generado desde `API_HOST` (§4.1c) |

---

## 21. Decisiones y deuda

Esta sección estaba antes en una sola lista, y eso era un error de forma con
consecuencias: mezclar "esto está así porque lo decidí" con "esto está así
porque no lo he arreglado" **invita a justificar lo segundo como si fuera lo
primero**. Son dos cosas distintas y se leen distinto.

- **§21.1 Decisiones**: hay un motivo y la alternativa es peor. Si te molesta,
  discute el motivo.
- **§21.2 Deuda**: está mal, o está a medias, y lo sé. No hay motivo que lo
  defienda, solo un coste de arreglarlo que todavía no he pagado.

Si una entrada de §21.1 ya no te convence, baja a §21.2. Lo que **no** vale es
dejarla arriba con un párrafo más largo.

Estado al 7 de noviembre de 2026.

---

### 21.1 Decisiones (hay un motivo)

**El Expo ya no es el plan B, y por eso dejó de ser una restricción.** Durante
la migración se conservaron piezas solo para no romper la app vieja: endpoints
que nadie llamaba, el nombre `expo_push_token`, un envoltorio inconsistente. Ese
argumento **no se sostenía**: el Expo declara el mismo `applicationId`
(`ec.uleam.fcvt.agromarket`), así que las dos apps **no pueden convivir en un
teléfono**, y el backend es `APP_ENV=local`, así que no hay usuarios reales a
los que proteger. El plan B real es el APK anterior, no un backend compartido.
Todo eso se limpió el 7/11/2026 (§21.3). Lo que **sí** se conserva son los
comentarios comparativos del tipo *"el Expo hacía X mal"*: no son nostalgia,
explican por qué el código de al lado es como es.

**Nos quedamos en la API deprecada `getToken()`/`onNewToken()`** en vez de
`register()`/`onRegistered()` con Firebase Installation ID. Los dos modelos son
**excluyentes**: con el meta-data `firebase_messaging_installation_id_enabled`
activo, `getToken()` lanza `IllegalStateException`, y sin él `register()`
también. O sea que app y backend tendrían que migrar **a la vez** (el servidor
pasa de `message.token` a `message.fid`). Deprecado no es removido, no hay fecha
de apagado anunciada, y la documentación oficial de la migración va por detrás
del SDK. **Revisar si Google anuncia fecha.**

**El QR solo existe en delivery.** No es una limitación: en retiro nadie acepta
el viaje, `repartidor_id` queda `null`, y `complete` exige que quien escanea sea
el repartidor asignado. Un QR en retiro sería un código que devuelve 403 siempre.
Lo que el cliente ve en retiro es dónde recogerlo.

**`UsuarioDto` se usa como modelo de dominio**, sin una capa `domain/` aparte.
En una app de este tamaño, un `Usuario` idéntico al DTO más su mapeador son dos
archivos que no añaden nada. Si algún día el backend y la UI divergen, se
introduce ahí y no antes.

---

### 21.2 Deuda (está mal y lo sé)

**La mezcla de español e inglés en los nombres.** Los paquetes son mayoría
inglés (`session`, `push`, `realtime`, `remote`, `client`, `courier`) con dos en
español (`carrito`, `escaneos`); las clases van al revés (`EstadoSesion` al lado
de `SessionRepository`). No hay regla. Cualquier regla coherente toca ~20
archivos y todos sus imports, con cero ganancia funcional, así que **no se toca
a mitad de tesis** — pero que el coste sea alto no lo convierte en una decisión
de diseño. Está sin decidir, y la dirección es cuestión de gusto: hay que
elegirla y aplicarla de una pasada.

**Las imágenes de producto se vuelven a descargar cada vez.** La ruta
`/archivos/{path}` responde con `Cache-Control: no-cache, private` y sin
`ETag`, así que Coil no puede revalidar y baja el archivo entero en cada carga
del catálogo. Además la ruta vive en `web.php`, con el grupo de middleware
completo, así que **crea una sesión por imagen**. Esto no es deuda de
escalabilidad: afecta ya, y más con datos móviles. Detalle y arreglo en §22.2.

**El mapa del campus es provisional.** `assets/mapa_campus.webp` (3778×3191) es
**lossy**, y para texto y líneas finas conviene lossless. Y lo importante: los
pines guardados son **porcentajes de ESA imagen**. Si cambia el encuadre, los
pines viejos apuntan a otro sitio y hay que actualizar `RELACION_MAPA`.

**El http en claro sigue permitido contra el backend.** El
`network_security_config.xml` generado (§4.1c) lo limita al host de
`API_HOST` y todo lo demás exige TLS, que es lo correcto **mientras el backend
no tenga TLS**. Pero sigue siendo tráfico sin cifrar: el token Bearer y el
comprobante de pago viajan en claro por la WiFi. En la LAN de pruebas da
igual; el día que esto se hospede, lo que toca es **borrar la tarea
`GenerarSeguridadRed`** y dejar que `base-config` exija https, no ampliar la
excepción al nuevo dominio.

**El http en claro sigue permitido contra el backend.** El
`network_security_config.xml` generado (§4.1c) lo limita al host de
`API_HOST` y todo lo demás exige TLS, que es lo correcto **mientras el backend
no tenga TLS**. Pero sigue siendo tráfico sin cifrar: el token Bearer y el
comprobante de pago viajan en claro por la WiFi. En la LAN de pruebas da
igual; el día que esto se hospede, lo que toca es **borrar la tarea
`GenerarSeguridadRed`** y dejar que `base-config` exija https, no ampliar la
excepción al nuevo dominio.

**`admin.pedidos` sigue siendo un canal PÚBLICO con datos personales dentro**
(encontrado el 8/11/2026, **sin arreglar**). Es exactamente el mismo fallo que
se corrigió en `repartidores`, en el canal de al lado, y se pasó por alto:

- `routes/channels.php` lo declara con autorización (`rol === 'administrador'`).
- Pero los seis eventos que emiten ahí usan `new Channel('admin.pedidos')`, no
  `PrivateChannel`, y **en el protocolo de Pusher los canales públicos no se
  autorizan**: ese callback nunca se ejecuta.
- El `broadcastWith()` de `PedidoCreado` incluye `'cliente' => nombre_completo`,
  además de id, estado, método y total. O sea: **el nombre de la persona que
  compra**, no solo metadatos.

Quien conozca la clave pública de Reverb (`agromarket-key`, que viaja en claro
en el handshake y está en `local.properties` y en el `.env`) y alcance el puerto
8080 puede suscribirse y leer eso en vivo. Hoy el riesgo real es bajo porque
todo corre en la LAN con `APP_ENV=local`, pero **en un VPS con el puerto
expuesto deja de serlo**, y el hosting es justo el siguiente paso del proyecto.

El arreglo son dos partes y no es gratis: `PrivateChannel('admin.pedidos')` en
los seis eventos, y en Filament los listeners pasan de `echo:` a
`echo-private:`, lo que obliga a que Echo en el navegador del admin autorice por
la ruta `/broadcasting/auth` con **sesión web** (no la del móvil, que va con
Bearer y guard `auth:usuario`). Hay que probar que los badges siguen
funcionando; por eso no se toca a mitad de las pruebas de campo.

---

### El panel administrativo tiene el tiempo real construido y desconectado

**Qué pasa.** Los contadores del menú lateral —Caja/Validación, Producción y
Delivery— y los seis recuadros del panel de inicio **solo se calculan al cargar
la página**. Si alguien aprueba un pedido desde otro dispositivo, los números no
se mueven hasta recargar.

**Por qué, exactamente.** No es que falte implementarlo: está implementado y sin
enchufar. El componente `NavigationBadges` declara en `getListeners()` seis
escuchadores de la forma `echo-private:admin.pedidos,pedido.aprobado`, y su
vista trae el JavaScript que actualizaría cada contador al recibirlos. Lo que no
existe es **Echo en el navegador**: `resources/js/app.js` contiene literalmente
`//`, no hay ninguna llamada a `new Echo` en todo el proyecto, y sin
`window.Echo` esos escuchadores no se registran. El servidor sí emite: los seis
eventos de pedido viajan a `admin.pedidos` en cada cambio de estado. Nadie los
recoge.

Hay además un archivo huérfano, `resources/views/filament/hooks/navigation-refresh.blade.php`,
con un `wire:poll.5000ms` que **no está registrado en el panel**. Es un intento
anterior por la vía del sondeo, abandonado.

**Lo que sí se refresca.** Las tablas de Caja/Validación, Delivery y —desde el
17-nov— Producción sondean cada 10 s con `->poll('10s')`. O sea que las filas se
actualizan solas; lo que no se mueve son los contadores y los recuadros.

**Qué costaría arreglarlo.** Inicializar Echo en el panel apuntando a Reverb:
instalar `laravel-echo` y `pusher-js`, escribir la inicialización en
`resources/js/app.js` con las variables `VITE_REVERB_*`, y compilar los assets
con `npm run build`. El backend no cambia: los eventos ya se emiten, los canales
ya son privados y la autorización del panel ya existe por el `/broadcasting/auth`
web.

**Por qué no está hecho.** Exige tocar la cadena de compilación de assets, que
hoy no se usa para nada en este proyecto, y el beneficio es que unos contadores
se actualicen sin recargar. Es comodidad, no corrección: ningún dato es erróneo,
solo puede estar desactualizado hasta la siguiente carga.

### 21.3 Lo que ya se arregló (para no volver a listarlo)

> El catálogo completo de defectos, con su causa y cómo se verificó cada
> arreglo, está en **`PROBLEMAS.md`**. Esta tabla es solo el índice.

Esta sección existe porque la versión anterior de §21 describía código muerto
que ya no existe y bugs ya corregidos, y una lista de deuda que miente es peor
que no tenerla.

| Qué | Cuándo |
|---|---|
| Tras cerrar sesion, el boton de login quedaba **deshabilitado** con una rueda girando: el `LoginViewModel` cuelga de la Activity y no soltaba `cargando` en el camino bueno (`PROBLEMAS.md` 1.5) | 22/12/2026 |
| `auth/microsoft` confiando en el **dominio del correo**, que un directorio ajeno puede falsificar (nOAuth); ahora se exige el inquilino de la ULEAM (`PROBLEMAS.md` 2.8) | 22/12/2026 |
| Las siete rutas `repartidor/*` **sin comprobar que el repartidor esté aprobado**, y `disponibles` enviando cédula, teléfono y correo del cliente (`EsRepartidorAprobado`, `PROBLEMAS.md` 2.7) | 22/12/2026 |
| `complete()` acreditando el incentivo **dos veces** con dos escaneos simultáneos (`lockForUpdate`, `PROBLEMAS.md` 3.5) | 22/12/2026 |
| `auth/register` creando cuentas **sin validar el dominio institucional** (`PROBLEMAS.md` 2.6) | 21/12/2026 |
| `repartidor/viaje-actual` devolviendo `{}` en vez de nada — **el modo repartidor entero era inservible** (§13.1) | 8/11/2026 |
| Un Reverb caído haciendo **rollback del pedido** (`App\Support\Eventos`, §17.6) | 8/11/2026 |
| Reverb que no responde colgando la petición (timeouts de 1 y 2 s en `broadcasting.php`) | 8/11/2026 |
| Dos notificaciones de pedidos distintos pisándose (`notify(tag, id)` + requestCode por `tipo:pedido_id`, §14.3) | 8/11/2026 |
| Entrar al carrito saltando al Checkout por el `saveState` de otro `navigate` (§8.2) | 8/11/2026 |
| El pin del mapa opcional en delivery, en cliente y servidor (§10.2) | 8/11/2026 |
| El APK de **release** sin permiso de http: no podia hablar con el backend, y el fallo habria parecido de R8 (§4.1c) | 8/11/2026 |
| `assembleRelease` dejando un APK **sin firmar** en silencio (§4.1b) | 8/11/2026 |
| El `redirect_uri` de MSAL compartido por las dos variantes (§7.2) | 8/11/2026 |
| **R8 verificado EN EJECUCION** con el APK firmado: ninguna regla propia hizo falta mas alla de los `-dontwarn` de Tink (§21.5) | 8/11/2026 |
| `Provisional()` y los dos `EnConstruccion()` | 7/11/2026 |
| `AuthApi.login()` + `LoginRequest` (cero llamadas) | 7/11/2026 |
| `PedidoAsignadoDelivery` (evento que nadie disparaba) | 7/11/2026 |
| Carpeta vacía `data/repository/` | 7/11/2026 |
| El comentario de `PushTokenRepository` que describía una validación ya relajada | 7/11/2026 |
| El QR en pedidos de retiro, su etiqueta y su línea de tiempo | 7/11/2026 |
| La carrera de `numero_orden_cliente` (`lockForUpdate` sobre la fila del cliente) | 7/11/2026 |
| Cuatro ViewModels pidiendo `configuraciones/publicas` por separado | 7/11/2026 |
| La Billetera pidiendo `GET auth/me` cada 15 s | 7/11/2026 |
| Los intervalos de refresco 10/10/15/15 escritos a mano | 7/11/2026 |
| Los pines del mapa enviados con el ruido del `Float` | 7/11/2026 |
| Los estados que se solapaban en el Tablero (`cargaFallida`) | 7/11/2026 |
| El 500 por falta de stock, ahora `ValidationException` -> 422 | 7/11/2026 |
| El buscador ignorando tildes (`util/Texto.kt`, NFD + `\p{Mn}`) | 7/11/2026 |
| El reintento del token de push (WorkManager + `NetworkType.CONNECTED`) | 7/11/2026 |
| Los `@Query` muertos de `CatalogoApi` | 7/11/2026 |
| El envoltorio `{usuario}`: los tres endpoints devuelven el usuario pelado | 7/11/2026 |
| `expo_push_token` -> `fcm_token` (migración que solo renombra) | 7/11/2026 |
| `GET productos/{producto}` (ruta muerta) | 7/11/2026 |
| El historial de viajes en la Billetera, con `GET repartidor/mis-viajes` recuperado de git y `pedidos.liquidacion_id` (§13.4) | 9/11/2026 |
| El dialogo del escaner diciendo "Escanear otro" tras una entrega correcta (§13.4) | 9/11/2026 |
| `admin.pedidos` publico con el nombre del cliente en el payload, y su callback de autorizacion pidiendo el modelo equivocado (§17.6) | 9/11/2026 |
| El balance del repartidor, que solo se actualizaba arrastrando para refrescar (§17.6) | 9/11/2026 |
| El "Pedido #N" del cliente: saltaba numeros y NO coincidia con el que ve el admin (§11.1) | 9/11/2026 |
| Ninguna clave foranea indexada: en PostgreSQL no se crean solas (§17.10) | 9/11/2026 |
| Se podian crear pedidos **sin cedula** con un POST directo: la garantia de `PerfilIncompleto` era solo del cliente (`PROBLEMAS.md` 2.4) | 10/11/2026 |
| `PedidoRechazado` emitiendo con `emitir()` en vez de `emitirAOtros()` en un canal donde el propio admin esta suscrito | 10/11/2026 |
| Un pedido fallido dejaba el **comprobante tirado en el disco**: `DB::transaction` revierte filas, no ficheros (`PROBLEMAS.md` 5.5) | 15/11/2026 |
| El canal `repartidores` público -> `PrivateChannel` | 7/11/2026 |
| `kotlinx-serialization-json` a la estable `1.12.0` | 7/11/2026 |
| R8 activado en release (a nivel de build; ver §21.2) | 7/11/2026 |
| Validación del dominio institucional en `auth/microsoft` | 29/10/2026 |

Una nota sobre el reintento del token de push: `olvidarLocal()` tiene que
**cancelar el trabajo encolado** (`cancelUniqueWork`). Sin eso, un reintento
pendiente al cerrar sesión se ejecutaría al volver la red y volvería a atar ese
teléfono al usuario que acaba de salir. Y la política es `REPLACE`, no `KEEP`
como en `escaneos`: allí cada escaneo pendiente es un dato distinto que hay que
conservar, aquí solo importa el último usuario que falta por registrar.

Dos notas sobre el arreglo de la carrera, porque lo intuitivo no funciona:
**PostgreSQL no admite `FOR UPDATE` junto a una función de agregado**, así que
no se puede bloquear el propio `max()`; se bloquea la fila del cliente al entrar
en la transacción, que serializa solo sus pedidos y no la tabla entera.

---

### 21.4 Seguridad antes de la entrega

Están en `README.md` con más detalle.

| # | Qué | Estado |
|---|---|---|
| 0 | Canal `repartidores` público | **Cerrado** el 7/11/2026 (`PrivateChannel`) |
| 1 | Validación de dominio en `auth/microsoft` | **Hecho** el 29/10/2026, y reforzado el 22/12/2026 con la verificación del inquilino (el dominio solo no bastaba) |
| 2 | Huella de firma del APK de entrega en Azure | **Cerrado** el 8/11/2026 (los dos hashes, debug y release) |
| 3 | Reglas de R8 para release | **Cerrado** el 8/11/2026, verificado **en ejecución** con el APK firmado |
| 4 | `auth/register` sin validar el dominio | **Cerrado** el 21/12/2026 (ruta y método borrados) |
| 5 | Rutas `repartidor/*` sin exigir repartidor aprobado | **Cerrado** el 22/12/2026 (middleware en el grupo) |

Los cinco están cerrados. El 2 era el que podía dejar la app inservible el día
de la entrega: sin la huella, el login de Microsoft falla en el APK firmado
aunque funcione en debug. El 3 dejó de ser media tarea cuando el APK firmado se
ejercitó entero contra el backend real: ninguna regla propia hizo falta más allá
de los cinco `-dontwarn` de Tink.

**Lo que queda abierto no es código de la aplicación, es despliegue**, y está
escrito como recomendación en el Capítulo VI: el modelo `User` no implementa
`FilamentUser`, así que en un entorno que no sea `local` el panel responde 403 a
todos; `.env.example` trae `APP_ENV=local` y `APP_DEBUG=true`; el `Dockerfile`
no tiene `CMD`, instala dependencias de desarrollo y usa `php-cli` en vez de
`php-fpm` detrás de un servidor web; las credenciales sembradas por `UserSeeder`
son públicas; `/archivos` no pide sesión (el nombre es un ULID, así que no se
adivina, pero es ocultamiento, no control); `auth/login` no limita intentos; y
los tokens de Sanctum no caducan (`'expiration' => null`).

Las reglas propias viven en `app/src/release/keepRules/msal-tink.keep`, y son
solo cinco `-dontwarn` de `com.google.crypto.tink`, que `nimbus-jose-jwt`
(dependencia de MSAL) referencia para Ed25519 y XChaCha20 sin que estén en el
classpath, porque el login de Microsoft firma con **RSA**. Todo lo demás lo
aportan las librerías en su `META-INF/proguard`: de las 100 secciones de
`configuration.txt`, 99 no son nuestras. `pusher-java-client` incluida, con los
`-keep` de las clases que deserializa con Gson.

Tres trampas del DSL de AGP 9.3.3, porque ahí se fue el tiempo:
`optimization.keepRules { file("...") }` **no añade reglas propias** (la
interfaz `KeepRules` no tiene ningún `file()`: eso resolvía al `Project.file()`
de Gradle y el bloque descartaba el resultado, compilando sin avisar); el sitio
correcto es la **carpeta** `app/src/release/keepRules/`; y dentro, la extensión
tiene que ser **`.keep`**, no `.pro`. Para escribir reglas, el método es
activar sin ninguna, compilar, y leer el `missing_rules.txt` que genera AGP.

---

### 21.5 Las pruebas en celular físico — hechas el 8/11/2026

**Los 13 casos de la fase 1 de `PRUEBAS.md` pasan**, en un Infinix X6871 contra
el backend real en la LAN. El detalle de cada caso está en `PRUEBAS.md`; aquí
solo lo que cambia la lectura de este documento:

1. **El WebSocket funciona en celular** (§15.6). Lo que fallaba era el
   emulador, con `ECONNABORTED ... from /::`: `java-websocket` usa un `Socket`
   normal, que prefiere IPv6, y el emulador se inventa direcciones `fec0::/10`
   que no llevan a ningún sitio. Nunca fue un bug de la app. En el teléfono los
   **dos canales privados** quedaron probados: aprobar una postulación hizo
   cambiar el Perfil y aparecer el modo repartidor **sin tocar la app**
   (`private-usuario.{id}` → `refrescarUsuario()`), y pasar un pedido a
   `listo_para_delivery` con el Tablero abierto recargó la lista al instante
   (`private-repartidores`). También quedó probada la autorización: con el
   usuario **sin aprobar**, `/api/broadcasting/auth` responde **403** y la
   suscripción no se produce, que es el arreglo de seguridad del canal.
2. **FCM entrega de verdad**, y en las tres situaciones: app en primer plano
   (la dibuja `onMessageReceived`), en segundo plano (la dibuja el SDK) y
   **cerrada por el usuario** —deslizada de recientes—, donde el sistema
   **resucita el proceso** para entregarla. El toque abre el seguimiento del
   pedido correcto, y Atrás deja en Mis pedidos.
3. **El flujo del repartidor, completo**: aceptar el viaje, ver el pin del
   cliente en el mapa en modo lectura, escanear el QR, el pedido a `entregado`
   y el balance subiendo $0.25. Y la cola offline en **modo avión**: el escaneo
   se guarda, y al recuperar la red `WorkManager` lo sincroniza solo.
4. **El pedido de retiro** se comporta como debe: no sale QR, sale la tarjeta
   del punto de retiro y la línea de tiempo tiene cuatro pasos.
5. **El QR generado por la app es legible por un lector ajeno**, y da
   `{id}:{hash}` como texto plano.

> El punto 3 **era el tercer objetivo específico de la tesis**: "realizar pruebas
> end-to-end del flujo completo, desde la creación del pedido hasta la entrega
> validada y el registro del incentivo al repartidor". Queda cumplido y
> verificado en hardware real.

**Una limitación que es de Android, no del código:** si el usuario entra en
Ajustes y pulsa **Forzar detención**, el paquete queda en *stopped state* y el
sistema **no entrega ninguna notificación** hasta que alguien abra la app a
mano. Pasa con cualquier app y no se puede evitar desde el código. Distinto de
cerrarla deslizándola, que sí entrega (punto 2).

**La fase 2 tambien quedo cerrada el 8/11/2026.** El APK firmado, instalado y
ejercitado en el mismo telefono:

- **El login funciona con la firma de release**, o sea que la huella registrada
  en Azure y el `redirect_uri` por variante (§7.2) son correctos.
- **R8 no rompio nada.** Las cinco librerias que podian caerse por reflexion
  quedaron ejercitadas: MSAL en el login, Retrofit y kotlinx.serialization en
  el catalogo, Coil en las imagenes, `pusher-java-client` en los dos canales
  privados, y CameraX + ML Kit en el escaneo del QR, que acabo con el pedido en
  `entregado` y el balance subiendo. **Ninguna regla propia hizo falta** mas
  alla de los cinco `-dontwarn` de Tink.
- Se confirmo tambien en release el arreglo del **204** (§13.1): el Tablero
  pidio `viaje-actual` y, al no haber viaje, pidio `disponibles`.

> **Como se diagnostica el release, porque no es con logcat.** Los `Log.d` del
> proyecto van dentro de `if (BuildConfig.DEBUG)`, asi que R8 elimina la rama
> entera y en release no hay ni una linea propia en logcat. La evidencia se
> lee en el **log de peticiones del backend** (`docker logs
> agromarket-backend-dev`), que para esto es mejor: muestra exactamente que
> llama la app y en que orden.

### 21.6 El login tras el cambio de tenant

La sesión cacheada contra `common` ya no cuadra con la authority nueva
(29/10/2026), así que hay que esperar tener que iniciar sesión otra vez. Si se
atasca: `adb shell pm clear ec.uleam.fcvt.agromarket`, que borra también la
sesión y el registro del token de FCM.

### 21.7 Decisiones planteadas y sin resolver

Salieron probando en el celular el 8/11/2026. **Ninguna está implementada**, y
las tres son opcionales: nada de lo documentado las exige.

| Idea | Coste | A favor / en contra |
|---|---|---|
| **Prefijo en el QR** (`AGROMKT:13:<hash>` en vez de `13:<hash>`) | 2 líneas, solo Android | A favor: un código ajeno con forma `12:34` dejaría de llegar al servidor. En contra: hay pedidos ya emitidos con el formato viejo, así que el escáner tendría que aceptar los dos. **No usar algo con forma de URI** (`agromarket://`) mientras no haya deep links registrados |
| **Mostrar el QR sin internet** | Caché en `SeguimientoPedidoViewModel` | A favor: el QR es un dato que ya no cambia, y el cliente puede no tener datos en el punto de entrega. Hoy sin red la pantalla no lo puede dibujar. Es robustez de una regla ya documentada, no función nueva |
| ~~**Historial de viajes en la Billetera**~~ | — | **Hecho el 9/11/2026** (§13.4). El endpoint se recupero de git: borrarlo el 7/11 por "codigo muerto" fue un error de lectura, porque *nadie lo llamaba* significaba "la pantalla nunca se hizo", no "no hace falta" |

Hay además tres cosas menores anotadas y **no arregladas**, todas de bajo
impacto:

- Un código con forma `12:34` pasa el filtro local del escáner y provoca una
  petición inútil. Peor: **sin red se encola** con el mensaje "Guardado sin
  red", y el usuario cree que se registró algo que el servidor va a rechazar.
- Los mensajes de validación 422 de Laravel llegan **en inglés** y
  `mensajeApi` los muestra tal cual en la UI.
- `APP_URL=localhost:8000` hace que Filament solo funcione bien desde la PC;
  para administrar desde otro dispositivo hay que poner la IP.

---

## 22. Escalabilidad: hasta dónde aguanta

Escrito el 9/11/2026, verificando cada punto contra el código y el servidor,
no estimando.

**La pregunta no es "¿escala?" sino "¿escala para qué?".** Este sistema
digitaliza el canal de pedidos de **un emprendimiento universitario** que hoy
opera por WhatsApp: decenas de pedidos al día, un puñado de repartidores, un
administrador. Para eso está sobrado. Lo que sigue dice qué se rompe primero
si eso cambia, y a partir de cuándo.

Que las limitaciones estén identificadas es distinto de que no existan, y es
lo que permite responder a la pregunta en una defensa.

### 22.1 Lo que sí aguanta

- **El modelo de datos y sus índices** (§17.10). Las consultas del API están
  cubiertas y no hay ninguna que recorra tablas enteras por falta de índice.
- **No hay N+1.** Todos los listados hacen eager loading explícito
  (`with(['cliente', 'detalles.producto'])`), así que el número de consultas
  no crece con el número de filas.
- **El filtrado del catálogo es local** (§9.1): buscar y cambiar de categoría
  no genera ni una petición.
- **El token de acceso de FCM se cachea** una hora (`Cache::put`), así que no
  se pide uno nuevo en cada notificación.
- **El diseño del tiempo real.** Canales privados, uno por usuario más uno
  para repartidores; cada evento llega solo a quien le incumbe.

### 22.2 Lo que se rompe, por orden

#### 1. El servidor web — es el de desarrollo

```
artisan serve --host=0.0.0.0 --port=8000 -e PHP_CLI_SERVER_WORKERS=4
```

`artisan serve` es **el servidor embebido de PHP**, pensado para desarrollo.
Con `PHP_CLI_SERVER_WORKERS=4` atiende cuatro peticiones a la vez y las demás
esperan. No tiene *keep-alive* decente, ni límites de petición, ni nada que se
le parezca a producción.

**Es lo primero que cae, y cae pronto**: una decena de usuarios concurrentes
basta. Producción necesita **php-fpm + nginx**, que es otra imagen y otro
`docker-compose`, no un ajuste de parámetros.

#### 2. El polling multiplica la carga por el número de usuarios

Tres pantallas preguntan cada `INTERVALO_REFRESCO` = **10 s** mientras están
visibles: `SeguimientoPedidoScreen`, `TableroScreen` y `ViajeActualScreen`.

| Usuarios con la pantalla abierta | Peticiones/min | Por segundo |
|---|---|---|
| 10 | 60 | 1 |
| 100 | 600 | 10 |
| 500 | 3.000 | **50** |

Y no son peticiones baratas: `GET pedidos/{id}` carga el pedido con sus
detalles y los productos de cada uno.

> **Lo irónico es que la solución ya está construida.** Reverb funciona, los
> canales privados están probados en celular, y desde el 9/11/2026 el balance
> del repartidor se actualiza **por evento, sin preguntar nada** (§17.6). El
> polling es deuda anterior a tener tiempo real. Sustituirlo es, sobre todo,
> emitir los eventos que faltan y borrar tres bucles.

#### 3. Ningún endpoint pagina

Verificado: **no hay un solo `paginate()`** en el API.

| Endpoint | Devuelve |
|---|---|
| `GET pedidos` | **Todos** los pedidos del cliente, con detalles y productos |
| `GET repartidor/mis-viajes` | **Todos** los viajes entregados |
| `GET repartidor/disponibles` | **Todos** los disponibles |
| `GET productos` | El catálogo entero (esto sí es a propósito, §9.1) |

El payload crece **sin límite** con la antigüedad del usuario: un cliente con
300 pedidos se descarga los 300 cada vez que abre la pestaña. Una fila de
`pedidos` ocupa ~1,8 KB en la base, y en JSON con sus detalles bastante más.

#### 4. Las notificaciones se envían dentro de la petición

`FcmPushService::enviar` **recorre los tokens en un bucle** y hace una llamada
HTTP a Google por cada uno, de forma síncrona. HTTP v1 no admite varios
destinatarios en una llamada, así que el bucle es inevitable; lo que no es
inevitable es que ocurra **dentro de la petición del administrador**.

Aprobar un pedido en Filament espera a Google. Con un destinatario son
milisegundos; con un aviso a todos los repartidores, se nota.

Lo correcto es una cola, y ahí está el nudo: `QUEUE_CONNECTION=database` pero
**nadie ejecuta `queue:work`** (§17.6). Mientras no haya un worker, mandarlo a
la cola sería peor: los avisos se acumularían sin enviarse.

#### 5. Las imágenes pasan por PHP, y no se cachean

`routes/web.php` sirve cada foto con
`Storage::disk('public')->get($path)`, o sea **cargando el archivo entero en
memoria de PHP** y devolviéndolo como cadena. Sin streaming, sin
*range requests*, sin `ETag`.

Y la respuesta real es esta:

```
Cache-Control: no-cache, private
Set-Cookie: laravel-session=...
```

Dos problemas, **y el primero afecta hoy, no a futuro**:

- **`no-cache` sin validador obliga a volver a descargar.** Coil usa su caché
  por defecto y respeta la cabecera; como no hay `ETag` ni `Last-Modified`, no
  puede revalidar: **se baja la imagen entera otra vez en cada carga del
  catálogo**. En una WiFi no se nota; con datos móviles, sí.
- **Crea una sesión por imagen**, porque la ruta está en `web.php` y le aplica
  el grupo `web` completo (sesión y cookie CSRF). Cada foto escribe en la
  tabla `sessions`.

### 22.3 Qué costaría arreglarlo

Por relación entre lo que gana y lo que cuesta:

| Arreglo | Esfuerzo | Gana |
|---|---|---|
| **Cabeceras de caché en las imágenes** y sacar la ruta de `web` | **Bajo** | Mejora **hoy**: deja de rebajarse el catálogo entero |
| **Paginar** los tres listados | Bajo | El payload deja de crecer sin límite |
| **Quitar el polling** y emitir los eventos que faltan | Medio | Lo más grande, y la mitad ya está hecha |
| **php-fpm + nginx** | Medio | Imprescindible para hospedar de verdad |
| FCM a una cola **+ un worker** | Medio | Quita a Google de la ruta del administrador |
| Imágenes por nginx o CDN | Bajo | Solo importa con tráfico real |

### 22.4 Lo que NO hay que tocar todavía

Para que la lista anterior no se lea como "hay que reescribirlo todo":

- **PostgreSQL va sobrado.** `max_connections` es 100 y el cuello de botella
  está muy por delante, en PHP.
- **Reverb en un solo proceso** aguanta de sobra los usuarios de este
  proyecto. Escalarlo a varios nodos exige Redis, y hoy no hace falta.
- **No hace falta caché de aplicación** (Redis, etc.). Las consultas están
  indexadas y los datos son pocos; meter caché añadiría invalidación, que es
  un problema peor que el que resolvería.
- **El catálogo completo al cliente es una decisión**, no un descuido (§9.1).
  Deja de serlo cuando haya cientos de productos, y entonces lo que toca es
  paginar **y** devolver el buscador al servidor, con `pg_trgm` o `tsvector`
  porque busca por substring e ignorando tildes (§17.10).
