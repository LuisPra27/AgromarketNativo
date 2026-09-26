# Guía de migración a Android

Pasos de la migración del cliente Expo a Android nativo, por áreas.
Escribe tú el código; aquí están las rutas, el contenido y cómo verificar cada paso.

El estado general del proyecto está en `CLAUDE.MD`, sección "Progreso". Esta guía es el detalle.

**Índice**

- [0. Comandos útiles](#0-comandos-útiles)
- [1. Red](#1-red) — HECHO
- [2. Sesión](#2-sesión) — en curso
- [3. Tema y navegación](#3-tema-y-navegación) — pendiente
- [4. Catálogo y carrito](#4-catálogo-y-carrito) — pendiente
- [5. Checkout, MisPedidos y Seguimiento](#5-checkout-mispedidos-y-seguimiento) — pendiente
- [6. Perfil](#6-perfil) — pendiente
- [7. Modo repartidor](#7-modo-repartidor) — pendiente
- [8. FCM y tiempo real](#8-fcm-y-tiempo-real) — pendiente

---

## 0. Comandos útiles

Compilar sin Android Studio, desde `D:\Agromarket` en PowerShell:

```powershell
$env:JAVA_HOME = "D:\Android Studio\jbr"; .\gradlew :app:assembleDebug
```

Levantar el backend, en el repo viejo:

```powershell
./scripts/dev.ps1 start
```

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

**Verificar:** `app\build\generated\source\buildConfig\debug\ecLeamcvtgromarket\BuildConfig.java`
contiene `public static final String API_HOST = "http://...";`.

### 1.2 http solo en debug — HECHO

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

#### `D:\Agromarket\app\src\main\java\ecLeamcvtgromarket\data\session\TokenHolder.kt`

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

#### `D:\Agromarket\app\src\main\java\ecLeamcvtgromarket\data\session\SessionEvents.kt`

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

#### `D:\Agromarket\app\src\main\java\ecLeamcvtgromarket\data\remote\AuthInterceptor.kt`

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

#### `D:\Agromarket\app\src\main\java\ecLeamcvtgromarket\di\NetworkModule.kt`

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

### 2.1 Dependencia de DataStore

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

### 2.2 SessionRepository — pendiente

Guardará el token y el usuario, rellenará el `TokenHolder` al arrancar, escuchará `sesionExpirada` y
expondrá el estado de sesión como `sealed interface`: `Cargando`, `SinSesion`, `PerfilIncompleto`
(usuario sin cédula) y `Activa`.

### 2.3 Login con MSAL — pendiente

---

## 3. Tema y navegación

Pendiente. Paleta de `constants/colors.ts` a `ui/theme/Color.kt`, lista de facultades a
`util/Facultades.kt`, y `NavHost` con `Scaffold`/`NavigationBar` en lugar de `AppNavigator.tsx`.

## 4. Catálogo y carrito

Pendiente.

## 5. Checkout, MisPedidos y Seguimiento

Pendiente. Decisión abierta: si Payphone entra en el MVP.

## 6. Perfil

Pendiente.

## 7. Modo repartidor

Pendiente. Incluye CameraX/ML Kit para el escáner y WorkManager para la cola offline.

## 8. FCM y tiempo real

Pendiente. FCM en lugar de Expo Push, y cliente `pusher-java` para Reverb.
