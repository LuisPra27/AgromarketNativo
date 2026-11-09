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

// Firma del APK de release. El keystore vive FUERA del repo y su contrasena en
// local.properties, que si esta en .gitignore; en el repo no queda ninguna de
// las dos cosas. A diferencia de API_HOST, que falla al configurar, aqui la
// ausencia NO rompe el build: sin esto se sigue compilando debug, y lo que
// falla es assembleRelease (ver el bloque tasks.matching del final).
//
// OJO con la ruta en local.properties: un .properties trata la barra invertida
// como ESCAPE, asi que "D:\Servidores\..." se lee como "D:Servidores..." y
// "\a" hasta se convierte en un caracter de campana. Hay que escribirla con
// barras normales, o escapar cada una como hace sdk.dir (D\:\\Android\\Sdk).
val keystoreArchivo = localProps.getProperty("KEYSTORE_FILE")?.let { file(it) }
val keystoreClave: String? = localProps.getProperty("KEYSTORE_PASSWORD")
val keystoreAlias: String = localProps.getProperty("KEYSTORE_ALIAS") ?: "agromarket"
val sePuedeFirmar = keystoreArchivo?.exists() == true && !keystoreClave.isNullOrBlank()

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

    signingConfigs {
        // Se crea solo si hay con que, para que un clon del repo sin keystore
        // siga compilando debug en vez de fallar al configurar el proyecto.
        if (sePuedeFirmar) {
            create("release") {
                storeFile = keystoreArchivo
                storePassword = keystoreClave
                keyAlias = keystoreAlias
                // El keystore es PKCS12, que NO admite una contrasena distinta
                // para la clave: es la misma del almacen a proposito.
                keyPassword = keystoreClave
            }
        }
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

            // findByName y no getByName: devuelve null si no se creo arriba,
            // que es justo lo que queremos cuando no hay keystore.
            signingConfig = signingConfigs.findByName("release")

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

// Un APK de release SIN FIRMAR no se puede instalar, y hasta ahora eso pasaba
// EN SILENCIO: assembleRelease terminaba con exito y dejaba un
// app-release-unsigned.apk que no sirve para nada. Mejor que falle y diga por
// que. Va en doFirst y no al configurar para no estorbar a los builds de debug.
tasks.matching { it.name == "assembleRelease" }.configureEach {
    // Se lee AQUI, al configurar, y no dentro del doFirst. Si el doFirst
    // leyera sePuedeFirmar directamente capturaria el objeto del script de
    // Gradle, que la cache de configuracion no sabe serializar ("cannot
    // serialize Gradle script object references"). Capturando solo el
    // booleano, la lambda no arrastra nada mas.
    val puedeFirmar = sePuedeFirmar
    doFirst {
        if (!puedeFirmar) {
            error(
                "No se puede firmar el APK de release. Anade a local.properties:\n" +
                    "  KEYSTORE_FILE=D:/Servidores/Agromarket/agromarket-release.jks  (con barras /)\n" +
                    "  KEYSTORE_PASSWORD=...\n" +
                    "Opcional: KEYSTORE_ALIAS (por defecto 'agromarket')."
            )
        }
    }
}


// El backend de desarrollo habla http en claro, y desde API 28 Android lo
// bloquea por defecto. Hasta el 8-nov-2026 el permiso vivia en
// src/debug/AndroidManifest.xml, o sea SOLO en debug: el APK de release no
// podia hablar con el backend, y como eso solo se nota al ejecutar, los fallos
// habrian parecido de R8 sin serlo.
//
// Se genera un network_security_config.xml que permite http SOLO para el host
// de API_HOST; todo lo demas sigue exigiendo TLS. Se GENERA y no se escribe a
// mano para que no haya una IP duplicada en un recurso: la unica fuente sigue
// siendo local.properties, igual que WS_HOST. Al venir de API_HOST, vale tanto
// para la IP de la WiFi como para el 10.0.2.2 del emulador sin tocar nada.
//
// Esto es una concesion al entorno de DESARROLLO. El dia que el backend este
// hospedado con TLS, la linea correcta es borrar la tarea entera y dejar que
// base-config exija https.
abstract class GenerarSeguridadRed : DefaultTask() {

    @get:Input
    abstract val host: Property<String>

    @get:OutputDirectory
    abstract val salida: DirectoryProperty

    @TaskAction
    fun generar() {
        val archivo = salida.get().file("xml/network_security_config.xml").asFile
        archivo.parentFile.mkdirs()
        archivo.writeText(
            """
            <?xml version="1.0" encoding="utf-8"?>
            <!-- GENERADO por la tarea generarSeguridadRed. No editar a mano. -->
            <network-security-config>
                <base-config cleartextTrafficPermitted="false" />
                <domain-config cleartextTrafficPermitted="true">
                    <domain includeSubdomains="false">${host.get()}</domain>
                </domain-config>
            </network-security-config>
            """.trimIndent()
        )
    }
}

// AGP 9 prohibe meter un Provider en sourceSets ("You cannot add Provider
// instances to the Android SourceSet API") y obliga a la Variant API, que es
// la que sabe enganchar una carpeta GENERADA y arrastrar la dependencia de
// tarea sola. addGeneratedSourceDirectory ademas fija el directorio de salida.
androidComponents {
    onVariants { variant ->
        val sufijo = variant.name.replaceFirstChar { it.uppercase() }
        val tarea = tasks.register<GenerarSeguridadRed>("generarSeguridadRed$sufijo") {
            host.set(wsHost)
        }
        variant.sources.res?.addGeneratedSourceDirectory(tarea, GenerarSeguridadRed::salida)
    }
}
