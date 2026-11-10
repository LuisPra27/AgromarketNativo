# Guía de migración a Android

Pasos de la migración del cliente Expo a Android nativo, por áreas.
Escribe tú el código; aquí están las rutas, el contenido y cómo verificar cada paso.

El estado general del proyecto está en `CLAUDE.MD`, sección "Progreso". Esta guía es el detalle.

**Índice**

- [0. Comandos útiles](#0-comandos-útiles)
- [1. Red](#1-red) — HECHO
- [2. Sesión](#2-sesión) — HECHO
- [3. Tema y navegación](#3-tema-y-navegación) — HECHO
- [4. Catálogo y carrito](#4-catálogo-y-carrito) — HECHO
- [5. Checkout, MisPedidos y Seguimiento](#5-checkout-mispedidos-y-seguimiento) — HECHO
- [6. Perfil](#6-perfil) — pendiente
- [7. Modo repartidor](#7-modo-repartidor) — pendiente
- [8. FCM y tiempo real](#8-fcm-y-tiempo-real) — pendiente

---

## 0. Comandos útiles

Compilar sin Android Studio, desde `D:\Agromarket` en PowerShell:

```powershell
$env:JAVA_HOME = "D:\Android Studio\jbr"; .\gradlew :app:assembleDebug
```

Levantar el backend, que vive en `backend/` de este mismo repo:

```powershell
./scripts/docker.ps1 up        # Postgres
./scripts/backend.ps1 start    # Laravel en el 8000
./scripts/backend.ps1 reverb   # WebSockets en el 8080
```

O el acceso directo **Iniciar Agromarket** de `D:\Servidores\Agromarket`, que hace los tres
pasos y abre Docker Desktop si está cerrado.

Consultar la versión de una librería, sin inventarla:

- `androidx`: `https://dl.google.com/dl/android/maven2/<grupo/con/barras>/<artefacto>/maven-metadata.xml`
- terceros: `https://repo1.maven.org/maven2/<grupo/con/barras>/<artefacto>/maven-metadata.xml`

Descarta las versiones `-alpha`, `-beta` y `-RC` salvo que haya un motivo.

---

## 1. Red

Equivalente Android de `services/api.ts` del Expo. **Terminado y probado contra el backend real.**

### Qué conservar del Expo

- Base `{host}/api`; el host sin `/api` se usa para las imágenes (`{host}/archivos/...`).
- Timeout de 10 s.
- `Accept: application/json`: sin este header Laravel responde 302 con HTML en vez de 422 en JSON.
- `Authorization: Bearer {token}` cuando hay token.
- Un 401 significa sesión inválida.

### Qué NO replicar

- `FALLBACK_API_URL` y su `console.warn`: si falta la URL, el build debe fallar.
- El 401 que borra el almacenamiento pero deja la UI con sesión: aquí se emite un evento.
- Leer el almacenamiento en cada petición: se usa una copia del token en memoria.
- `Content-Type: application/json` fijo para todo: rompería el multipart de `POST pedidos`. Cada converter de Retrofit pone el suyo.
- Mostrar la URL del backend en la pantalla de Perfil.

### 1.1 URL del backend en `BuildConfig` — HECHO

#### `D:\Agromarket\local.properties`

```properties
API_HOST=http://192.168.X.X:8000
```

Sin `/api` y sin `/` final. La IP es la IPv4 del adaptador **Wi-Fi** (`ipconfig`), no la de un
adaptador virtual como `192.168.56.1`. Este archivo no se versiona: es el equivalente de tu `.env`.

#### `D:\Agromarket\app\build.gradle.kts`

Arriba del todo, antes de `plugins { }` (en un `.kts` los imports van primero):

```kotlin
import java.util.Properties

val localProps = Properties().apply {
    val archivo = rootProject.file("local.properties")
    if (archivo.exists()) archivo.inputStream().use { load(it) }
}
val apiHost: String = localProps.getProperty("API_HOST")?.trimEnd('/')
    ?: error("Falta API_HOST en local.properties (ej: API_HOST=http://192.168.1.50:8000)")
```

Dentro de `defaultConfig`:

```kotlin
buildConfigField("String", "API_HOST", "\"$apiHost\"")
```

Dentro de `buildFeatures`:

```kotlin
buildConfig = true
```

**Conceptos**
- `?: error(...)`: el Elvis (`??` de JS) más una excepción, así el sync falla con un mensaje claro.
- `buildConfigField`: genera una constante en la clase `BuildConfig`, como `EXPO_PUBLIC_*`, incrustada
  al compilar. El tercer argumento es código fuente literal: por eso lleva comillas escapadas.
- `buildConfig = true`: desde AGP 8 la clase no se genera por defecto.

**Verificar:** `app\build\generated\source\buildConfig\debug\ec\uleam\fcvt\agromarket\BuildConfig.java`
contiene `public static final String API_HOST = "http://...";`.

### 1.2 http solo en debug — HECHO, y **sustituido el 8/11/2026**

> **Este paso ya no es asi.** Se deja porque explica de donde viene el
> problema, pero `app/src/debug/AndroidManifest.xml` **se borro**: permitir el
> http solo en debug dejaba al APK de **release** sin poder hablar con el
> backend, y eso solo se nota al ejecutar, asi que el fallo habria parecido de
> R8. Ahora es un `network_security_config.xml` generado desde `API_HOST`, que
> permite http **solo contra ese host** en las dos variantes. Ver
> ARQUITECTURA.md §4.1c.


#### `D:\Agromarket\app\src\debug\AndroidManifest.xml` (archivo nuevo)

```xml
<?xml version="1.0" encoding="utf-8"?>
<manifest xmlns:android="http://schemas.android.com/apk/res/android">

    <application android:usesCleartextTraffic="true" />

</manifest>
```

Desde Android 9 el http sin cifrar está bloqueado. El Expo lo permitía también en release
(`usesCleartextTraffic` en `app.json`); aquí solo vive en el build de debug.

**Conceptos**
- *Source sets*: `src/debug/` solo entra en ese build type, como un `.env.development` pero con archivos.
- *Manifest merger*: Gradle fusiona este manifest con el de `main`, así que solo se declara el atributo
  nuevo; no se repiten actividad ni permisos.

**Verificar:** pestaña *Merged Manifest* en Android Studio, o
`app\build\intermediates\merged_manifest\debug\processDebugMainManifest\AndroidManifest.xml`.

### 1.3 Token en memoria y evento de sesión expirada — HECHO

El token vive también en DataStore (sección 2), pero el interceptor no puede esperar a una lectura
asíncrona en cada petición, así que mantiene una copia en memoria.

#### `D:\Agromarket\app\src\main\java\ec\uleam\fcvt\agromarket\data\session\TokenHolder.kt`

```kotlin
package ec.uleam.fcvt.agromarket.data.session

import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class TokenHolder @Inject constructor() {

    @Volatile
    private var token: String? = null

    fun obtener(): String? = token

    fun actualizar(nuevo: String?) {
        token = nuevo
    }
}
```

#### `D:\Agromarket\app\src\main\java\ec\uleam\fcvt\agromarket\data\session\SessionEvents.kt`

```kotlin
package ec.uleam.fcvt.agromarket.data.session

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SessionEvents @Inject constructor() {

    private val _sesionExpirada = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val sesionExpirada: SharedFlow<Unit> = _sesionExpirada.asSharedFlow()

    fun notificarSesionExpirada() {
        _sesionExpirada.tryEmit(Unit)
    }
}
```

**Conceptos**
- `@Singleton` + `@Inject constructor()`: Hilt sabe construir la clase y reparte siempre la misma
  instancia. Es como un contexto de React, pero sin árbol de componentes.
- `@Volatile`: el interceptor corre en hilos de OkHttp, no en el principal. Garantiza que todos los
  hilos vean el último valor escrito.
- `MutableSharedFlow`: un bus de eventos, parecido a un `EventEmitter`. `extraBufferCapacity = 1`
  permite que `tryEmit` funcione sin suspender, que es lo que necesita el interceptor.
- `asSharedFlow()`: expone la versión de solo lectura, para que nadie más emita.

### 1.4 OkHttp explícito — HECHO

Sin esta entrada, OkHttp llega de forma indirecta: Retrofit trae una versión y `logging-interceptor`
otra más nueva, y Gradle se queda con la mayor.

#### `D:\Agromarket\gradle\libs.versions.toml`

En `[libraries]`:

```toml
okhttp = { group = "com.squareup.okhttp3", name = "okhttp", version.ref = "okhttp" }
```

#### `D:\Agromarket\app\build.gradle.kts`

En el bloque `// Red` de `dependencies`:

```kotlin
implementation(libs.okhttp)
```

### 1.5 AuthInterceptor — HECHO

#### `D:\Agromarket\app\src\main\java\ec\uleam\fcvt\agromarket\data\remote\AuthInterceptor.kt`

```kotlin
package ec.uleam.fcvt.agromarket.data.remote

import ec.uleam.fcvt.agromarket.data.session.SessionEvents
import ec.uleam.fcvt.agromarket.data.session.TokenHolder
import okhttp3.Interceptor
import okhttp3.Response
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AuthInterceptor @Inject constructor(
    private val tokenHolder: TokenHolder,
    private val sessionEvents: SessionEvents
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val peticion = chain.request().newBuilder()
            .header("Accept", "application/json")
            .apply {
                tokenHolder.obtener()?.let { header("Authorization", "Bearer $it") }
            }
            .build()

        val respuesta = chain.proceed(peticion)

        if (respuesta.code == 401) {
            sessionEvents.notificarSesionExpirada()
        }

        return respuesta
    }
}
```

**Conceptos**
- Un `Interceptor` es el equivalente de los interceptores de Axios, pero request y response van en la
  misma función: todo lo anterior a `chain.proceed()` es el de request, y lo posterior el de response.
- Las peticiones de OkHttp son inmutables: se copia con `newBuilder()`.
- No se toca `Content-Type`: lo pone cada converter, y así el multipart de `POST pedidos` sigue funcionando.
- El interceptor no borra nada: solo avisa. `SessionRepository` decidirá pasar a `SinSesion`.

### 1.6 NetworkModule de Hilt — HECHO

#### `D:\Agromarket\app\src\main\java\ec\uleam\fcvt\agromarket\di\NetworkModule.kt`

```kotlin
package ec.uleam.fcvt.agromarket.di

import ec.uleam.fcvt.agromarket.BuildConfig
import ec.uleam.fcvt.agromarket.data.remote.AuthApi
import ec.uleam.fcvt.agromarket.data.remote.AuthInterceptor
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.util.concurrent.TimeUnit
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {

    @Provides
    @Singleton
    fun proveerJson(): Json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
    }

    @Provides
    @Singleton
    fun proveerOkHttpClient(authInterceptor: AuthInterceptor): OkHttpClient =
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .addInterceptor(authInterceptor)
            .apply {
                if (BuildConfig.DEBUG) {
                    addInterceptor(
                        HttpLoggingInterceptor().apply {
                            level = HttpLoggingInterceptor.Level.BODY
                        }
                    )
                }
            }
            .build()

    @Provides
    @Singleton
    fun proveerRetrofit(client: OkHttpClient, json: Json): Retrofit =
        Retrofit.Builder()
            .baseUrl("${BuildConfig.API_HOST}/api/")
            .client(client)
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()

    @Provides
    @Singleton
    fun proveerAuthApi(retrofit: Retrofit): AuthApi = retrofit.create(AuthApi::class.java)
}
```

**Conceptos**
- `@Module` + `@InstallIn(SingletonComponent::class)`: recetas para construir objetos que viven
  mientras viva la app. Se usa `@Provides` porque `OkHttpClient` y `Retrofit` son clases de terceros
  y no se les pueden añadir anotaciones.
- `object`: un singleton del lenguaje, como un módulo de JS que exporta funciones sueltas.
- Los parámetros de cada `@Provides` son sus dependencias: Hilt encadena `AuthInterceptor` →
  `TokenHolder` y `SessionEvents` solo.
- `ignoreUnknownKeys`: un campo nuevo del backend no rompe el parseo. `coerceInputValues`: un valor
  desconocido cae al default, que es lo que hace funcionar a `EstadoRepartidor.DESCONOCIDO`.
- La base termina en `/api/` y las rutas de `@POST`/`@GET` no llevan `/` inicial; si lo llevan, se
  pierde el `/api`.
- El log en nivel `BODY` **imprime el token y la contraseña**. Por eso va solo en debug. Si molesta,
  usa `Level.BASIC`.

**Verificar:** Hilt genera `NetworkModule_Proveer*Factory` en `app\build\generated\ksp\debug\java\...`.

### 1.7 Prueba de humo — HECHO

Resultado: `POST auth/login` devolvió 200 con `token` y `usuario`, y los DTOs cuadraron
(`balance` llega como `"0.00"` y lo convirtió `FlexibleBigDecimalSerializer`; las claves de más,
como `created_at` o `microsoft_id`, las ignoró `ignoreUnknownKeys`).

Cómo repetirla si algo se rompe más adelante:

1. Backend levantado y `API_HOST` con la IP real de la Wi-Fi.
2. Desde el navegador del **celular**: `http://TU_IP:8000/api/configuraciones/publicas`. Es la única
   ruta pública de datos; el catálogo y el resto exigen token. Si no carga, suele ser el firewall:
   `New-NetFirewallRule -DisplayName "Agromarket 8000" -Direction Inbound -LocalPort 8000 -Protocol TCP -Action Allow`
   en PowerShell como administrador.
3. Bloque temporal en `MainActivity` (`@Inject lateinit var authApi`, `lifecycleScope.launch { ... }`)
   llamando a `authApi.login(...)`, con `Log.d`/`Log.e` bajo la etiqueta `PruebaRed`. **Borrarlo después.**

| Lo que ves en Logcat | Qué significa |
|---|---|
| `OK usuario=…` | Funciona todo: red, JSON, DTOs y Hilt |
| `HttpException` 422 | La red también funciona; solo falló la contraseña |
| `ConnectException` o timeout | No llega: IP, firewall o red distinta |
| `CLEARTEXT … not permitted` | El manifest de debug no se aplicó |
| `SerializationException` | Conecta, pero un DTO no cuadra con la respuesta |
| `UninitializedPropertyAccessException` | Falta `@AndroidEntryPoint` o `@Inject` |

---

## 2. Sesión

Equivalente de `store/AuthContext.tsx` más el `AsyncStorage` del Expo.

**Decidido:** el login es **solo con Microsoft** (MSAL + registro en Azure), para limitar la app a
cuentas de la ULEAM. `POST auth/login` sigue existiendo en el backend y sirve como prueba de red,
pero no va en la UI. El registro de Azure se ata al paquete y a la huella de firma, así que el
paquete definitivo debe decidirse antes.

**Qué NO replicar del Expo**
- El 401 que borra el almacenamiento pero deja la UI con sesión.
- El token push sin limpiar al cerrar sesión. Orden correcto: borrar el token push, `logout` en el
  servidor y después limpiar lo local.
- El carrito que sobrevive al cierre de sesión.

### 2.1 Dependencia de DataStore — HECHO

DataStore sustituye a SharedPreferences y hace de `AsyncStorage`: guarda pares clave-valor en disco,
de forma asíncrona, y los expone como `Flow`.

Última estable consultada en el maven de Google: **1.2.1** (por encima solo hay `1.3.0-alphaXX`).

#### `D:\Agromarket\gradle\libs.versions.toml`

En `[versions]`:

```toml
datastore = "1.2.1"
```

En `[libraries]`:

```toml
androidx-datastore-preferences = { group = "androidx.datastore", name = "datastore-preferences", version.ref = "datastore" }
```

#### `D:\Agromarket\app\build.gradle.kts`

En `dependencies`, debajo del bloque `// Red`:

```kotlin
    // Sesión
    implementation(libs.androidx.datastore.preferences)
```

**Conceptos**
- El guion del TOML se convierte en punto en Kotlin: `androidx-datastore-preferences` se escribe
  `libs.androidx.datastore.preferences`.
- `datastore-preferences` es la variante clave-valor; `datastore-proto`, con esquema tipado, aquí sobra.

**Verificar:** Sync y Make Project.

### 2.2 EstadoSesion y SessionRepository — HECHO

`data/session/EstadoSesion.kt`: `sealed interface` con `Cargando`, `SinSesion`,
`PerfilIncompleto(usuario)` y `Activa(usuario)`. Usa `UsuarioDto` como modelo, sin capa de dominio
aparte: decisión consciente para una app de este tamaño.

`data/session/SessionRepository.kt` (`@Singleton`): DataStore llamado "sesion" con las claves `token`
y `usuario`, `StateFlow<EstadoSesion>`, y en el `init` dos corrutinas: cargar la sesión guardada
(rellenando el `TokenHolder`) y escuchar `sesionExpirada` para limpiar. `cerrarSesion()` llama a
`POST auth/logout` **antes** de borrar lo local, porque el interceptor necesita el token para esa
llamada; el backend aprovecha y pone `expo_push_token` a null.

La regla del perfil incompleto vive en un solo sitio: sin `cedula` -> `PerfilIncompleto`.

### 2.3 Login con Microsoft (MSAL) — HECHO

**Decidido:** login solo con Microsoft, para limitar la app a cuentas de la ULEAM. El registro de
Azure "Agromarket FCVT" es multitenant y ya estaba probado con una cuenta real de estudiante.

- **Azure**: plataforma Android con paquete `ec.uleam.fcvt.agromarket` y el hash base64 del keystore
  de debug. El APK de entrega irá firmado con otro keystore: habrá que añadir su hash como segundo
  redirect URI, o el login funcionará en desarrollo y fallará en la entrega.
- **`res/raw/msal_config.json`**: `account_mode: SINGLE`, autoridad `common`, redirect `msauth://...`
  con el hash **codificado** (`%2F`, `%3D`). El client ID no es secreto y va al repo.
- **Manifest**: `BrowserTabActivity` con `intent-filter` de esquema `msauth`; ahí el hash va **sin**
  codificar y con barra inicial en `path`.
- **`settings.gradle.kts`**: repositorio `Duo-SDK-Feed` de Microsoft, limitado con
  `content { includeGroup("com.microsoft.device.display") }`, porque `display-mask` (dependencia de
  MSAL) no está en Maven Central.
- **`data/auth/MicrosoftAuthClient.kt`**: envuelve MSAL en funciones `suspend` con
  `suspendCancellableCoroutine`; `Mutex` para crear la aplicación una sola vez; `onCancel` resuelve
  con `MicrosoftCancelado` para no mostrar un error cuando el usuario se arrepiente.
- Flujo: MSAL devuelve el `access_token` de Graph -> `POST auth/microsoft` -> token de Sanctum.

### 2.4 Pantallas de autenticación — HECHO

En `ui/auth`: `LoginViewModel` + `LoginScreen` (logo, botón naranja, snackbar) y
`CompletarPerfilViewModel` + `CompletarPerfilScreen` (cédula de 10 dígitos y teléfono, `imePadding`).

`util/ErroresApi.kt` centraliza la traducción de excepciones: la extensión `Throwable.mensajeApi`
prioriza `errors[campo][0]` sobre `message` (en un 422 de Laravel el primero es el mensaje útil) y
convierte `IOException` en "Sin conexión con el servidor".

**Pendiente del backend, fuera de la migración:** `AuthController::microsoft` no valida el dominio
del correo, así que hoy cualquier cuenta Microsoft entraría como cliente. El control real va ahí, no
en el cliente.

---

## 3. Tema y navegación — HECHO

### 3.1 Paleta y tema

`ui/theme/Color.kt` con los colores de `constants/colors.ts` y `Theme.kt` con un `lightColorScheme`
que los mapea a roles de Material 3 (`primary` verde, `secondary` naranja, `background` hueso).
Sin modo oscuro y **sin color dinámico**: el original es solo claro, y el color dinámico teñiría la
app con el fondo de pantalla del usuario, borrando la marca.

### 3.2 Navegación

- `navigation-compose` 2.10.2 y `material-icons-core` **1.7.8 fijado a mano**: `material3` 1.4.0 ya
  no arrastra los iconos y el BOM no los gestiona; ese artefacto quedó congelado en esa versión.
- `ui/navigation/Rutas.kt`: rutas **type-safe**, `@Serializable data object` por destino. Se navega
  con el objeto, no con una cadena, así que un error de nombre no compila.
- `ui/navigation/NavegacionCliente.kt`: `Scaffold` + `NavigationBar` con las 4 pestañas y un
  `NavHost`. El `navigate` lleva `popUpTo(startDestination){ saveState = true }`, `launchSingleTop` y
  `restoreState`: sin eso, cambiar de pestaña apila pantallas y el botón Atrás recorre todas.
- `MainActivity` solo observa `EstadoSesion` con un `when` exhaustivo. Nadie ordena "ve al login":
  cambia el estado y la UI reacciona. Por eso el 401 expulsa de verdad.

**Del Expo NO se replica** el baile de `navigationRef` + `eventoPendienteRef` + `onReady` para las
notificaciones: en Android eso se resuelve leyendo el `Intent` en `onCreate`/`onNewIntent` (sección 8).

**Pendiente:** badge de cantidad en la pestaña Carrito; necesita el `CarritoRepository`.

---

## 4. Catálogo y carrito — HECHO

### Qué dice el backend

`GET productos` solo devuelve productos con **`stock > 0`**, ordenados por nombre y con la categoría
incrustada. `categoria_id` y `buscar` son opcionales; `buscar` es un `ilike`.

### Bugs del Expo que NO se replican

1. Una petición por cada tecla: `useProductos` no tiene debounce.
2. El *pull to refresh* nunca se ve: el `FlatList` solo se dibuja cuando `cargando` es `false`, así
   que `refreshing={cargando}` es siempre falso.
3. El error se captura y no se muestra: si el backend se cae, el usuario lee "No hay productos".
4. Colores a mano (`#16a34a`) que no salen de la paleta.
5. `agregar()` sin límite de stock (eso toca al carrito).

### 4.1 DTOs, API e imágenes — HECHO

`CatalogoDtos.kt` (`ProductoDto` con `precio` como `BigDecimal` y `categoria` nullable),
`CatalogoApi.kt` (Retrofit omite los `@Query` nulos, así que el filtro opcional sale gratis),
proveedor en `NetworkModule`, Coil 3.6.3 (`coil-compose` + `coil-network-okhttp`) y
`util/Imagenes.kt` con `urlArchivo()`, porque las imágenes se sirven en `{host}/archivos/...`, fuera
de `/api` y sin token.

### 4.2 CatalogoViewModel — HECHO

Dos flujos con papeles distintos: `_estado` para la UI, inmediato, y `filtro` para disparar
peticiones, amortiguado con `debounce(300)` (requiere `@OptIn(FlowPreview::class)`),
`distinctUntilChanged()` y `collectLatest`, que cancela la petición en vuelo cuando cambia el filtro
y evita respuestas desordenadas. El campo `recarga` es un contador que hace distinto al filtro para
forzar el *pull to refresh* pese a `distinctUntilChanged`. Las categorías fallan en silencio; el
error que sí se muestra es el de los productos.

### 4.3 CatalogoScreen — HECHO

Buscador, chips de categoría (`FilterChip` en un `LazyRow`), `LazyColumn` con `key = { it.id }` y
`AsyncImage` de Coil. Tres estados de carga distintos, que es lo que el Expo mezclaba en uno:
`cargandoInicial` (rueda centrada), cambio de filtro o búsqueda (**sin indicador**: la lista anterior
se queda quieta) y `refrescando` (el indicador del gesto). El vacío distingue "no hay productos" de
"no se pudo cargar".

### 4.4 Carrito — HECHO

`data/carrito/CarritoRepository.kt` (`@Singleton`, en memoria): `StateFlow<List<ItemCarrito>>` y los
derivados `cantidadTotal` y `total` como flujos, nunca campos guardados. Dinero en `BigDecimal`: el
Expo multiplicaba `Number(precio)` en coma flotante y el total podía no cuadrar con el del backend.

**Decisión propia, distinta del Expo:** `cambiarCantidad` **nunca elimina**. La cantidad se limita con
`coerceIn(1, stock)` y para eliminar está `quitar()`. El invariante queda fácil de defender: un item
del carrito siempre tiene entre 1 y `stock` unidades. En la UI, el botón `-` se desactiva en 1 y el
`+` al llegar al stock, así el tope se ve y no solo se aplica.

`SessionRepository.limpiarLocal()` lo vacía, así que el carrito muere tanto al cerrar sesión como
cuando un 401 expulsa al usuario. El Expo tenía `limpiar()` pero no la llamaba nunca.

`ui/client/CarritoViewModel.kt` + `CarritoScreen.kt`: filas con imagen, controles de cantidad y
subtotal; pie fijo con `Modifier.weight(1f)` en la lista; `AlertDialog` solo para vaciar, que es la
única acción destructiva. El badge de la pestaña usa `BadgedBox` y lee el mismo repositorio, así que
sube solo al agregar desde el catálogo.

`util/Moneda.kt` con `BigDecimal.aDinero()`: el único sitio de la app que escribe el `$`. En el Expo
cada pantalla lo concatenaba a mano, y por eso el Checkout tiene un doble `$`.

---

## 5. Checkout, MisPedidos y Seguimiento — HECHO

**Payphone: FUERA DEL ALCANCE, no en cola.** Se exploró en el prototipo, pero el tutor y los dueños
**no llegaron a un acuerdo** sobre si entraba, así que nunca formó parte de lo comprometido. Lo
acordado es el pago por transferencia con comprobante. `EstadoPedido` incluye `pendiente_pago` y
`cancelado` porque **existen en la base** (migración `add_payphone_a_pedidos`) y el prototipo ya creó
pedidos con esos estados: el cliente tiene que poder leerlos aunque nunca los genere. El
`intent-filter` de `agromarket://payphone-redirect` **no** se registra mientras el flujo no exista:
un esquema propio que ninguna app reclama es secuestrable.

### 5.1 - 5.2 DTOs y API — HECHO

Enums `EstadoPedido` y `MetodoEntrega` con `DESCONOCIDO`, `FlexibleBigDecimalNullableSerializer`
(los pines y `costo_delivery` pueden faltar), `PedidoDto`/`DetallePedidoDto`/`ConfiguracionesPublicasDto`.

`PedidoApi` con **multipart**: `@Part` para los campos, `MultipartBody.Part` para el archivo y
`@PartMap` con claves `items[i][producto_id]`, que es como Laravel espera un array. El mapa necesita
`@JvmSuppressWildcards` o Retrofit lo rechaza **en tiempo de ejecución**, no al compilar. Las partes
nulas se omiten solas, así que los campos de delivery solo viajan si aplican.

Aquí **no** se pone `Content-Type` a mano: OkHttp calcula el `boundary`. Era justo lo que rompería el
header fijo del Axios del Expo.

### 5.3 - 5.4 Checkout — HECHO

`util/Archivos.kt` copia el `content://` Uri a `cacheDir` antes de subirlo: el selector no da rutas,
y OkHttp necesita algo que pueda leer varias veces por si reintenta.

`CheckoutViewModel` usa `combine` para el total (subtotal del carrito + delivery si aplica), nunca
guardado. `puedeEnviar` reúne las validaciones que el Expo comprobaba con dos `Alert` seguidos.

`CheckoutScreen` usa el **Photo Picker** (`PickVisualMedia`): corre fuera de la app y **no pide
permiso de galería**, a diferencia del `requestMediaLibraryPermissionsAsync` del Expo.

**Del backend:** si falta stock, `store` lanza una `Exception` genérica y llega como **500**, no 422;
`mensajeApi` igual saca el motivo real.

### 5.5 Mapa del campus — HECHO

`ui/components/MapaCampus.kt`, sin librerías: `detectTransformGestures` (zoom y arrastre),
`graphicsLayer` (dibuja sin re-medir) y `detectTapGestures` para poner el pin **tocando donde estás**.

El porcentaje sale de invertir la transformación:
`enContenido = (punto - centro - desplazamiento) / escala + centro`.
**El Expo no divide por el zoom**, y por eso allí el pin se descuadra al acercar. El pin se dibuja
fuera de la capa escalada, o crecería 4x.

El asset se carga con una `ImageRequest` de Coil a 2400 px y `RGB_565` (~9,7 MB en vez de 19,5):
Coil decodifica al tamaño de dibujo y eso se ve borroso al hacer zoom.

**El mapa es provisional.** Al cambiarlo: actualizar `RELACION_MAPA`, y recordar que los pines
guardados son porcentajes de *esa* imagen, así que un encuadre distinto mueve los pines viejos.

### 5.6 Mis Pedidos — HECHO

`ui/components/EstadoPedidoUi.kt`: extensiones `EstadoPedido.etiqueta` y `.color` con un `when`
exhaustivo. El Expo duplicaba `ESTADO_CONFIG` en dos pantallas y caía en un `??` que mostraba
`listo_para_delivery` en crudo; aquí, si se añade un estado, **no compila** hasta decidir cómo se ve.

La tarjeta muestra `numero_orden_cliente` (contador por cliente) y no el id global: el usuario ve
"Pedido #1". Ese campo existe en la tabla y **no estaba en los tipos del Expo**.

`LaunchedEffect(Unit) { cargar() }` hace de `useFocusEffect`: al volver a la pestaña la pantalla
entra de nuevo en composición y recarga, mientras la lista anterior sigue visible.

### 5.7 Seguimiento del pedido — HECHO

`zxing-core` (Java puro: solo genera la matriz, nosotros la pintamos; `zxing-android-embedded` se
reserva para el escáner del repartidor) y `util/Qr.kt`. Detalles que importan para que el QR se lea:
`ErrorCorrectionLevel.M` (aguanta un 15% dañado), `MARGIN 1` (sin zona tranquila muchos escáneres
fallan) y **blanco y negro puros**; el Expo lo pintaba verde, bonito y con menos contraste.

El valor codificado es `"{id}:{hash}"` con el **id global**, no el número de orden del cliente: es lo
que el repartidor escanea y lo que el backend espera. Se memoiza con `remember(pedidoId, hash)`, o se
regeneraría en cada refresco.

**Polling:** un `while (true)` con `delay(10_000)` dentro de `LaunchedEffect`. La corrutina muere
sola al salir de la pantalla, así que es el `clearInterval` que no se puede olvidar. Y la clave del
efecto incluye `estado.esEstadoFinal`: cuando el pedido llega a entregado, rechazado o cancelado,
Compose cancela el efecto y el `return@LaunchedEffect` lo corta. **El Expo sigue preguntando para
siempre**, incluso en un pedido ya entregado.

El `when` del estado manda rechazado y cancelado a su propia tarjeta (con `motivo_cancelacion`) y el
resto a la línea de tiempo, que usa `errorContainer`/`onErrorContainer` en vez de un rojo inventado.

**Pendiente:** probarlo en el celular (que el QR aparezca solo al aprobar en Filament y que un lector
externo lo lea).

## 6. Perfil

Pendiente.

## 7. Modo repartidor

Pendiente. Incluye CameraX/ML Kit para el escáner y WorkManager para la cola offline.

## 8. FCM y tiempo real

Pendiente. FCM en lugar de Expo Push, y cliente `pusher-java` para Reverb.
