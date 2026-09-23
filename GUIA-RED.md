# Guía: módulo de red con Hilt

Guía de los pasos del módulo de red (equivalente Android de `services/api.ts` del Expo).
Escribe tú el código; aquí están las rutas, el contenido y los comandos de verificación.

Compilar sin Android Studio, desde `D:\Agromarket` en PowerShell:

```powershell
$env:JAVA_HOME = "D:\Android Studio\jbr"; .\gradlew :app:assembleDebug
```

## Qué conservar del Expo (`services/api.ts`)

- Base `{host}/api`; el host sin `/api` se usa para las imágenes (`{host}/archivos/...`).
- Timeout de 10 s.
- `Accept: application/json`: sin este header Laravel responde 302 con HTML en vez de 422 en JSON.
- `Authorization: Bearer {token}` cuando hay token.
- Un 401 significa sesión inválida.

## Qué NO replicar

- `FALLBACK_API_URL` y su `console.warn`: si falta la URL, el build debe fallar.
- El 401 que borra el almacenamiento pero deja la UI con sesión: aquí se emite un evento.
- Leer el almacenamiento en cada petición: se usa una copia del token en memoria.
- `Content-Type: application/json` fijo para todo: rompería el multipart de `POST pedidos`. Cada converter de Retrofit pone el suyo.
- Mostrar la URL del backend en la pantalla de Perfil.

---

## Paso 1 — URL del backend en `BuildConfig` (HECHO)

### `D:\Agromarket\local.properties`

```properties
API_HOST=http://192.168.X.X:8000
```

Sin `/api` y sin `/` final. La IP es la IPv4 del adaptador **Wi-Fi** (`ipconfig`), no la de un
adaptador virtual como `192.168.56.1`. Este archivo no se versiona: es el equivalente de tu `.env`.

### `D:\Agromarket\app\build.gradle.kts`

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

**Verificar:** `app\build\generated\source\buildConfig\debug\com\example\agromarket\BuildConfig.java`
contiene `public static final String API_HOST = "http://...";`.

---

## Paso 2 — http solo en debug (HECHO)

### `D:\Agromarket\app\src\debug\AndroidManifest.xml` (archivo nuevo)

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

---

## Paso 3 — Token en memoria y evento de sesión expirada

Dos clases pequeñas. El token vive también en DataStore (paso posterior), pero el interceptor no
puede esperar a una lectura asíncrona en cada petición, así que mantiene una copia en memoria.

### `D:\Agromarket\app\src\main\java\com\example\agromarket\data\session\TokenHolder.kt` (nuevo)

```kotlin
package com.example.agromarket.data.session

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

### `D:\Agromarket\app\src\main\java\com\example\agromarket\data\session\SessionEvents.kt` (nuevo)

```kotlin
package com.example.agromarket.data.session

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

**Verificar:** compila.

---

## Paso 4 — Declarar OkHttp explícito

Hoy OkHttp llega de forma indirecta: Retrofit trae una versión y `logging-interceptor` otra más
nueva, y Gradle se queda con la mayor. Funciona, pero conviene fijarlo.

### `D:\Agromarket\gradle\libs.versions.toml`

En `[libraries]`, junto a la entrada de `okhttp-logging-interceptor`:

```toml
okhttp = { group = "com.squareup.okhttp3", name = "okhttp", version.ref = "okhttp" }
```

La versión `okhttp = "5.5.0"` ya existe en `[versions]`.

### `D:\Agromarket\app\build.gradle.kts`

En el bloque `// Red` de `dependencies`:

```kotlin
implementation(libs.okhttp)
```

**Verificar:** compila.

---

## Paso 5 — AuthInterceptor

### `D:\Agromarket\app\src\main\java\com\example\agromarket\data\remote\AuthInterceptor.kt` (nuevo)

```kotlin
package com.example.agromarket.data.remote

import com.example.agromarket.data.session.SessionEvents
import com.example.agromarket.data.session.TokenHolder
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

**Verificar:** compila.

---

## Paso 6 — NetworkModule de Hilt

### `D:\Agromarket\app\src\main\java\com\example\agromarket\di\NetworkModule.kt` (nuevo)

```kotlin
package com.example.agromarket.di

import com.example.agromarket.BuildConfig
import com.example.agromarket.data.remote.AuthApi
import com.example.agromarket.data.remote.AuthInterceptor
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

**Verificar:** compila. Si el compilador se queja de `asConverterFactory`, prueba la sobrecarga sin
argumentos: `json.asConverterFactory()`.

---

## Paso 7 — Prueba de humo

Con el backend levantado (`./scripts/dev.ps1 start` en el repo viejo) y el celular en la misma WiFi:

1. Inyectar `AuthApi` en algo temporal y llamar a `login` con el usuario de prueba
   (`e1234567890@live.uleam.edu.ec`).
2. Mirar Logcat: debe verse la petición a `{API_HOST}/api/auth/login` y la respuesta con `token` y `usuario`.
3. Si no llega nada, revisar en este orden: la IP de `API_HOST`, que el firewall de Windows permita el
   puerto 8000, y que el celular esté en la misma red.

Errores esperables y su significado:

| Error | Causa |
|---|---|
| `CLEARTEXT communication not permitted` | falta el manifest de debug del paso 2 |
| `Failed to connect` / timeout | IP incorrecta, firewall o red distinta |
| HTTP 422 con `errors.correo` | credenciales incorrectas (así responde Laravel) |
| Respuesta HTML en vez de JSON | falta el header `Accept` |

---

## Después de esto

`SessionRepository` con DataStore (persistir token y usuario, escuchar `sesionExpirada`, estado de
sesión como `sealed interface`) y la pantalla de login.

**Pendiente de decidir:** login definitivo (Microsoft o correo y clave), Payphone dentro o fuera del
MVP, y el paquete definitivo. Ojo: el Expo usa `ec.uleam.fcvt.agromarket` y su `google-services.json`
ya está registrado con ese paquete.
