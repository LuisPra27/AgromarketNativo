import java.net.URI
import java.util.Properties

val localProps = Properties().apply {
    val archivo = rootProject.file("local.properties")
    if (archivo.exists()) archivo.inputStream().use { load(it) }
}
val apiHost: String = localProps.getProperty("API_HOST")?.trimEnd('/')
    ?: error("Falta API_HOST en local.properties (ej: API_HOST=http://192.168.1.50:8000)")

// El host del WebSocket se DERIVA de API_HOST en vez de ser otra propiedad.
// En el Expo eran dos variables independientes (EXPO_PUBLIC_API_URL y
// EXPO_PUBLIC_WS_HOST) y se desincronizaban: el tiempo real apuntaba a una IP
// vieja y fallaba en silencio. Aqui es imposible que no coincidan.
// Ojo: no se puede escribir java.net.URI aqui, porque en el Kotlin DSL "java"
// resuelve a la extension del plugin Java, no al paquete; de ahi el import.
val wsHost: String = URI(apiHost).host
    ?: error("API_HOST no tiene un host valido: $apiHost")

// Reverb escucha en 8080 (ver scripts/backend.ps1 reverb). La clave es publica:
// el secreto solo lo usa el servidor para firmar la autorizacion de canales.
val wsPort: String = localProps.getProperty("WS_PORT") ?: "8080"
val wsKey: String = localProps.getProperty("WS_KEY") ?: "agromarket-key"

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.hilt.android)
    alias(libs.plugins.ksp)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.google.services)
}

android {
    namespace = "ec.uleam.fcvt.agromarket"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "ec.uleam.fcvt.agromarket"
        minSdk = 26
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        buildConfigField("String", "API_HOST", "\"$apiHost\"")
        buildConfigField("String", "WS_HOST", "\"$wsHost\"")
        buildConfigField("int", "WS_PORT", wsPort)
        buildConfigField("String", "WS_KEY", "\"$wsKey\"")
    }

    buildTypes {
        // El hash de firma del APK forma parte del redirect_uri de MSAL, y
        // debug y release se firman con claves distintas, asi que cada
        // variante necesita el suyo. Aqui va la forma DECODIFICADA (con / y =
        // literales), que es la que entiende android:path; en el JSON de cada
        // variante va la misma cadena codificada para URL (%2F, %3D).
        // Los dos estan registrados en Azure: si falta uno, esa variante no
        // puede iniciar sesion.
        debug {
            manifestPlaceholders["msalPath"] = "/GXvuMlu8mqj/7/LN2H3wXRHRfOU="
        }
        release {
            manifestPlaceholders["msalPath"] = "/lGIhdAgB/j5Y0RvWE3N7O1lMdMo="

            // Las reglas propias NO van aqui: viven en src/release/keepRules/,
            // que AGP lee solo. El keepRules{} de este bloque sirve para
            // IGNORAR las reglas que traen las librerias, no para anadir las
            // nuestras: no tiene ningun file() y descarta lo que se le pase.
            optimization {
                enable = true
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    testImplementation(libs.junit)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
    // Hilt
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.androidx.hilt.navigation.compose)


    // Lifecycle / ViewModel en Compose
    implementation(libs.androidx.lifecycle.viewmodel.compose)

    // Red
    implementation(libs.retrofit)
    implementation(libs.retrofit.converter.kotlinx.serialization)
    implementation(libs.okhttp)
    implementation(libs.okhttp.logging.interceptor)
    implementation(libs.kotlinx.serialization.json)

    // Sesión
    implementation(libs.androidx.datastore.preferences)

    // Login con Microsoft
    implementation(libs.msal)

    // Navegación
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.compose.material.icons.core)

    // Imágenes
    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)

    // Códigos QR
    implementation(libs.zxing.core)

    // Pantalla de arranque
    implementation(libs.androidx.core.splashscreen)

    // Escáner QR
    implementation(libs.androidx.camera.core)
    implementation(libs.androidx.camera.camera2)
    implementation(libs.androidx.camera.lifecycle)
    implementation(libs.androidx.camera.view)
    implementation(libs.mlkit.barcode.scanning)

    // Reintento de escaneos sin conexión
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.hilt.work)
    ksp(libs.androidx.hilt.compiler)

    // Notificaciones push (FCM)
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.messaging)

    // Tiempo real (Reverb habla el protocolo Pusher)
    implementation(libs.pusher.java.client)
}
