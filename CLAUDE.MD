# Agromarket FCVT — cliente Android nativo

## Cómo trabajar conmigo (IMPORTANTE)
- Yo escribo TODO el código. Tú eres guía paso a paso: NO crees ni edites archivos salvo que yo lo pida explícitamente. Única excepción: puedes actualizar la sección "Progreso" de este CLAUDE.md cuando yo confirme que un paso terminó y compila.
- Cada paso: ruta completa del archivo (Windows), qué cambiar en formato ANTES/DESPUÉS, y una explicación breve del porqué y de cada concepto de Kotlin/Android que aparezca.
- Cuando te pegue código o errores, revísalos y explícame qué está mal en vez de reescribirlos.
- Español, conciso. Compara con React/Expo, que ya conozco.
- Antes de dar un paso, VERIFICA en el repo qué existe realmente. Nunca asumas que algo ya está creado.
- Si algo del original (Expo) o de este documento parece un error o contradice lo que ves, dímelo.
- Versiones de librerías: no las inventes, indícame cómo consultarlas (maven-metadata.xml) o léelas del proyecto.

## Contexto
- Migración del cliente móvil de Expo/React Native a Android nativo: Kotlin + Jetpack Compose + Hilt + Retrofit + kotlinx.serialization, arquitectura MVVM.
- Tesis de grado (ULEAM, FACIVITEC): app que digitaliza el canal de pedidos remotos de un emprendimiento universitario que hoy opera por WhatsApp.
- Paquete definitivo: ec.uleam.fcvt.agromarket (namespace y applicationId). Es el mismo del Expo, así que su google-services.json sirve para FCM. Azure y Firebase quedan atados a este paquete y a la huella de firma.
- AGP 9.3.3, Kotlin 2.4.20, Hilt 2.60.1, Compose BOM 2026.09.00. Catálogo en gradle/libs.versions.toml. minSdk: verificar en app/build.gradle.kts (recomendado 26).
- Backend Laravel 13 + Sanctum + PostgreSQL + Filament, en Docker. Solo cambia para pasar de Expo Push a FCM.
- Pruebo probablemente en celular físico (IP de la PC en la WiFi). La URL base va en local.properties -> BuildConfig; tráfico http solo en debug (app/src/debug/).
- Al final este repo se unirá al repo viejo con `git subtree add --prefix=android` (historial conservado); el Expo se retira al final (etiqueta expo-final).

## Frontend original (Expo) — guía de referencia
**Ruta:** `C:\Users\luism\Desktop\AGROMARKETORIGIN\Agromarket\frontend\mobile\src`
(verificar que existe antes de usarla; si no puedes leerla, dímelo en vez de asumir su contenido)

Es la app que funciona hoy. SOLO LECTURA: nunca modificarla. Es la fuente de verdad del comportamiento, no de la forma de escribir el código.

### Cómo usarlo
- Antes de guiarme en una pantalla, LEE su archivo original completo y dime qué reglas de negocio, endpoints y casos borde contiene.
- Migra el comportamiento, no la sintaxis: nada de traducir línea por línea. Usa idioms de Android (ViewModel, StateFlow, Compose).
- Si el original tiene un bug o un parche (ver "No replicar"), dímelo y propón la solución correcta en Android.
- Si el original contradice este documento o el README del backend, gana el código del Expo; avísame de la diferencia.

### Mapa: original -> Android
| Original (src/...) | Contiene | Equivalente Android |
|---|---|---|
| services/api.ts | Axios, URL base, token Bearer, 401 | Módulo de red Hilt: OkHttp + AuthInterceptor + Retrofit |
| services/pushNotifications.ts | Registro del token Expo | FCM (onNewToken) + POST auth/push-token |
| services/realtime.ts | Echo/Reverb, canales repartidores y usuario.{id} | Cliente pusher-java como singleton, eventos en SharedFlow |
| store/AuthContext.tsx | Sesión, refresco de usuario, push, emisor de navegación | SessionRepository (DataStore) + Intent en onCreate/onNewIntent |
| store/CarritoContext.tsx | Carrito en memoria | CarritoRepository (StateFlow, BigDecimal, límite de stock) |
| navigation/AppNavigator.tsx, ClienteTabs.tsx | Flujo por sesión, tabs, deep links de push | NavHost + Scaffold/NavigationBar, estado de sesión sellado |
| constants/colors.ts, facultades.ts | Paleta, lista de facultades | ui/theme/Color.kt, util/Facultades.kt |
| constants/microsoftAuth.ts | Config OAuth Microsoft | MSAL (solo si se decide Microsoft) |
| types/index.ts | Modelos TS (los montos llegan como String) | data/remote/dto/* |
| hooks/useProductos.ts, useNetworkStatus.ts | Catálogo, red | ViewModel con flatMapLatest + NetworkMonitor |
| components/MapaCampus.tsx, MapaCampusPreview.tsx | Selector y visor de pin (pin_x/pin_y en %) | Composable de zoom/arrastre propio |
| components/SinConexion.tsx | Pantalla sin red | Composable simple |
| screens/auth/* | Login (solo Microsoft), CompletarPerfil; RegisterScreen NO está en el navegador | Según decisión de login |
| screens/cliente/* | Catálogo, Carrito, Checkout (transferencia + Payphone), MisPedidos, SeguimientoPedido, Perfil | Un ViewModel por pantalla |
| screens/repartidor/* | RepartidorTabs, Tablero, ViajeActual, EscanerQR (cola offline), Billetera | Idem + CameraX/ML Kit + WorkManager |

### Orden de migración
1. Red (api.ts) 2. Sesión y login 3. Tema y navegación 4. Catálogo y carrito 5. Checkout, MisPedidos, Seguimiento 6. Perfil 7. Modo repartidor 8. FCM y tiempo real.
En cada paso, leer primero los archivos del original que aplican.

## API real (base /api/; imágenes: {host}/archivos/{imagen_url}, host sin /api)
- POST auth/microsoft {access_token} -> {token, usuario}
- POST auth/login {correo, clave} -> {token, usuario} (existe en el backend; la UI del Expo no lo usa)
- POST auth/completar-perfil {cedula, telefono} -> {usuario}
- POST auth/postular-repartidor {facultad} -> {usuario}
- GET auth/me -> usuario (SIN envoltorio); POST auth/logout; POST auth/push-token
- GET productos?categoria_id&buscar; GET categorias
- GET configuraciones/publicas -> mapa plano: cuenta_banco, cuenta_tipo, cuenta_numero, cuenta_titular, cuenta_cedula, costo_delivery
- POST pedidos (multipart: metodo_entrega, comprobante, items[i][producto_id|cantidad], punto_encuentro, pin_x, pin_y)
- POST pedidos/payphone/prepare -> {pedido, bridge_url, bridge_url_cajita}
- GET pedidos; GET pedidos/{id} (con detalles, codigo_qr_hash, motivo_cancelacion)
- GET repartidor/viaje-actual | disponibles | mis-liquidaciones
- POST repartidor/{id}/accept; POST repartidor/{id}/complete {codigo_qr}
- Errores de validación 422: {message, errors:{campo:[msgs]}}. Credenciales malas también llegan como 422 en el campo correo.
- Tiempo real: Reverb (protocolo Pusher, puerto 8080, sin TLS). Canal público "repartidores", evento pedido.listo. Canal privado usuario.{id} (eventos repartidor.aprobado/rechazado); la autorización del canal privado no está clara en el Expo: revisar routes/channels.php del backend.
- Push: hoy Expo Push; pasar a FCM. Los datos de la notificación traen pedido_id y tipo.

## Convenciones de DTOs y red
- kotlinx.serialization con @SerialName para snake_case. Json: ignoreUnknownKeys = true y coerceInputValues = true.
- Montos y pines llegan como String ("0.00"): BigDecimal con FlexibleBigDecimalSerializer.
- Enums con valor DESCONOCIDO por defecto (un estado nuevo del backend no debe romper la lista). EstadoPedido: pendiente_pago, pendiente_validacion, rechazado, preparando, listo_para_delivery, en_camino, entregado, cancelado (confirmar pendiente_pago en la migración).
- Campos que pueden ser null: cedula (usuario que entró con Microsoft sin completar perfil), telefono, facultad, imagen_url, codigo_qr_hash, punto_encuentro, pin_x/pin_y.
- Retrofit: la base termina en "/", las rutas de @POST/@GET no llevan "/" inicial.
- Token: DataStore + copia en memoria para el interceptor. El 401 emite un evento de sesión expirada que SessionRepository convierte en SinSesion.
- Estado de sesión como sealed interface: Cargando, SinSesion, PerfilIncompleto (sin cédula), Activa.

## Reglas de negocio (README del proyecto)
- El pedido nace en pendiente_validacion; el admin aprueba en Filament -> preparando (baja el stock y genera el hash QR).
- El cliente muestra el QR con formato "{pedidoId}:{hash}"; el repartidor lo escanea -> POST repartidor/{id}/complete {codigo_qr = hash} -> entregado, y se acreditan $0.25 (configurable en la tabla configuraciones, incentivo_repartidor).
- App única (patrón Uber): el modo Repartidor solo existe si estado_repartidor == aprobado; se entra desde Perfil. Cualquier usuario puede postular con su facultad.
- Escáner offline-first: si no hay red se guarda el escaneo y se reintenta al recuperarla.
- OJO: el Expo implementa además Payphone (tarjeta), costo_delivery y los estados pendiente_pago/cancelado, que el README no recoge. DECISIÓN PENDIENTE: si Payphone entra al MVP.
- No agregar funcionalidades fuera de las reglas documentadas.

## Entorno del backend (Docker, Windows)
- El backend NO se instala en Windows: no hace falta PHP ni Composer local. Todo corre en Docker con scripts PowerShell en la raíz del repo viejo (scripts/dev.ps1, backend.ps1, docker.ps1).
- Si PowerShell bloquea los scripts: `Set-ExecutionPolicy -Scope CurrentUser RemoteSigned`.
- Rutina: `./scripts/dev.ps1 start` / `stop`. Panel admin en http://127.0.0.1:8000/admin. PostgreSQL publicado en el puerto 5433.
- El backend NO monta volumen: cualquier cambio en backend/.env o en código PHP exige `./scripts/backend.ps1 rebuild` y volver a arrancar. Cambios en datos (migrate, seed) no lo requieren.
- backend/.env debe tener DB_CONNECTION=pgsql, DB_HOST=host.docker.internal, DB_PORT=5433, APP_KEY (generar con `docker run --rm --entrypoint php agromarket-backend artisan key:generate --show`) y APP_URL con puerto. Un .env copiado de .env.example trae sqlite por defecto.
- Si Postgres rechaza la contraseña, viene del volumen viejo: alinear con `docker exec agromarket_db psql -U postgres -c "ALTER USER postgres PASSWORD '...'"`.
- Usuario cliente de prueba creado en Filament: correo e1234567890@live.uleam.edu.ec (rol cliente).

## Decisiones pendientes
- Payphone en el MVP o fuera.
- Paquete definitivo (antes de Firebase/Azure). Urge: el registro de Azure queda atado al paquete y a la huella de firma. El Expo usa ec.uleam.fcvt.agromarket y su google-services.json ya está registrado con ese paquete.

## Decisiones tomadas
- Login SOLO con Microsoft (MSAL + registro en Azure), no correo y clave. Motivo: estudiantes, profesores y personal ya tienen cuenta institucional (@live.uleam.edu.ec o @uleam.edu.ec); delegar la identidad en Azure limita la app a gente de la ULEAM. El README del backend (Fase 6) dice lo contrario porque se decidió después. POST auth/login sigue existiendo en el backend y sirve como prueba de red, pero no va en la UI.
- Pendiente de arreglar en el backend (fuera de la migración): el Expo usa el endpoint "common" de Microsoft (acepta cuentas personales) y AuthController::microsoft no valida el dominio del correo, así que hoy cualquier cuenta Microsoft entraría como cliente. Arreglo: tenant de la ULEAM en MSAL y validación del dominio en el backend, que es el control real.

## No replicar del Expo
- console.log de depuración y el texto "Backend: API_URL" del Perfil.
- Parches de "viaje válido" en ViajeActual/Tablero (arreglar el backend que devuelve pedidos incompletos).
- IPs de fallback en api.ts y realtime.ts (usar local.properties; el build falla si faltan).
- El 401 que borra el almacenamiento pero deja la UI con sesión.
- Token push sin limpiar al cerrar sesión (orden correcto: borrar token push, logout en el servidor, limpiar local).
- cambiarCantidad sin límite de stock; carrito sin vaciar al cerrar sesión.
- Doble "$" en Checkout ("+ $${...}", "Delivery ${...}").
- Etiquetas y colores de estado duplicados (centralizar en un enum + when exhaustivo).

## Progreso
- HECHO (verificar en el repo): proyecto base Empty Activity (Compose), plugins y dependencias Hilt/Retrofit/serialization, DTOs de login (FlexibleBigDecimalSerializer, Enums con EstadoRepartidor, AuthDtos) y AuthApi, permiso INTERNET, AgromarketApp con @HiltAndroidApp registrada con android:name, @AndroidEntryPoint en MainActivity. Módulo de red paso 1: API_HOST en local.properties -> BuildConfig.API_HOST (build falla si falta; buildConfig = true). Paso 2: http solo en debug con app/src/debug/AndroidManifest.xml (usesCleartextTraffic="true" vía manifest merger; verificado en el merged manifest). Pasos 3-6: TokenHolder (@Volatile) y SessionEvents (SharedFlow) en data/session, OkHttp declarado explícito en el catálogo, AuthInterceptor (Accept, Bearer, 401 -> notificarSesionExpirada) y di/NetworkModule.kt (Json, OkHttpClient con timeouts de 10 s y logging solo en debug, Retrofit con base {API_HOST}/api/, AuthApi). assembleDebug compila y Hilt genera las factorías del módulo. Paso 7 (prueba de humo) OK contra el backend real: POST auth/login devolvió 200 con token y usuario, y los DTOs cuadran (balance "0.00" -> BigDecimal, estado_repartidor -> enum, claves extra ignoradas). API_HOST ya apunta a la IP real de la WiFi.
- HECHO (sesión): bloque temporal de prueba borrado de MainActivity. Dependencia DataStore (androidx.datastore:datastore-preferences 1.2.1, última estable). EstadoSesion como sealed interface (Cargando, SinSesion, PerfilIncompleto, Activa) en data/session; usa UsuarioDto como modelo, sin capa de dominio aparte (decisión consciente).
- HECHO (sesión, cont.): AuthApi con me() y logout() + MensajeDto; SessionRepository (DataStore "sesion", StateFlow<EstadoSesion>, carga al arrancar rellenando TokenHolder, collect de sesionExpirada -> SinSesion, cerrarSesion que llama a POST auth/logout antes de limpiar). Paquete renombrado a ec.uleam.fcvt.agromarket (namespace + applicationId + carpetas + imports + test instrumentado); clean + assembleDebug OK.
- HECHO (login Microsoft): registro de Azure "Agromarket FCVT" ya existente (multitenant, "Todos los usuarios de cuentas Microsoft"), probado en campo con una cuenta real de estudiante desde el Expo, así que el consentimiento NO está bloqueado en el tenant de la ULEAM. MSAL 8.5.0 en el catálogo, res/raw/msal_config.json (account_mode SINGLE, authority common, redirect msauth://ec.uleam.fcvt.agromarket/<hash>) y BrowserTabActivity en el manifest. En settings.gradle.kts hizo falta el repo Duo-SDK-Feed de Microsoft, porque com.microsoft.device.display:display-mask (dependencia de MSAL) no está en Maven Central. assembleDebug OK.
- POR VERIFICAR: versión estable de kotlinx-serialization-json (hoy 1.12.0-RC). Desinstalar del celular la app vieja com.example.agromarket (el sistema la ve como otra app).
- HECHO (login funcionando de punta a punta): plataforma Android añadida en Azure (msauth://...), MicrosoftAuthClient (MSAL envuelto en suspend con suspendCancellableCoroutine, Mutex para crear la app una sola vez), AuthApi.microsoft + MicrosoftLoginRequest, LoginViewModel (LoginUiState, mensajeDeError para HttpException/IOException), tema de marca (Color.kt con la paleta del Expo, Theme.kt solo claro y sin color dinámico), LoginScreen (logo, botón naranja, snackbar) y MainActivity observando EstadoSesion con when exhaustivo (PantallaCargando y Provisional temporales) + SesionViewModel con cerrarSesion. Probado en celular con una cuenta real @live.uleam.edu.ec: entra y cae en PerfilIncompleto porque no tiene cédula.
- HECHO (completar perfil): util/ErroresApi.kt con la extensión Throwable.mensajeApi (prioriza errors[campo][0] sobre message, IOException -> sin conexión) y LoginViewModel refactorizado para usarla; CompletarPerfilRequest/UsuarioResponse (ojo: este endpoint SÍ envuelve en {usuario}), AuthApi.completarPerfil, CompletarPerfilViewModel (estado con cedula/telefono filtrados a dígitos, puedeContinuar derivado) y CompletarPerfilScreen (OutlinedTextField, imePadding, snackbar). Probado en el celular: de PerfilIncompleto pasa a Activa.
- HECHO (navegación): navigation-compose 2.10.2 + material-icons-core 1.7.8 (fijado a mano: material3 1.4.0 ya no lo arrastra y el BOM no lo gestiona). ui/navigation/Rutas.kt con rutas type-safe (@Serializable data object). NavegacionCliente.kt: Scaffold + NavigationBar con las 4 pestañas y NavHost con pantallas EnConstruccion; navigate con popUpTo(startDestination){saveState} + launchSingleTop + restoreState. MainActivity dibuja NavegacionCliente en la rama Activa. Pantallas de login y completar perfil unificadas en ui/auth (antes ui/login y ui/perfil). Probado en el celular.
- HECHO (catálogo 4.1 y 4.2): CatalogoDtos (ProductoDto/CategoriaDto), CatalogoApi (@Query nulos omitidos), proveedor en NetworkModule, Coil 3.6.3 para imágenes, util/Imagenes.kt con urlArchivo(), y CatalogoViewModel con debounce(300) + distinctUntilChanged + collectLatest y contador de recarga para el pull to refresh.
- HECHO (4.3 y 4.4a): CatalogoScreen (buscador, chips, LazyColumn con Coil, vacío que distingue "no hay productos" de "no se pudo cargar"). Tres estados de carga separados: cargandoInicial (rueda), filtro/búsqueda (sin indicador, la lista vieja se queda) y refrescando (gesto de pull to refresh). CarritoRepository en memoria (StateFlow, BigDecimal, tope de stock en agregar Y en cambiarCantidad) y SessionRepository.limpiarLocal lo vacía, así que el carrito muere tanto en logout como en 401.
- HECHO (sección 4 cerrada): botón Agregar conectado (CatalogoViewModel expone idsEnCarrito con stateIn para el texto "✓ Agregado"), badge con BadgedBox en la pestaña Carrito, CarritoViewModel y CarritoScreen (filas con ± y X, pie con total y botones, diálogo de confirmación al vaciar). util/Moneda.kt con BigDecimal.aDinero(): único sitio que pone el "$".
- DECISIÓN propia (distinta del Expo): cambiarCantidad NUNCA elimina; la cantidad se limita con coerceIn(1, stock) y eliminar es solo quitar(). En la UI, el botón - se desactiva en 1 y el + al llegar al stock.
- DECIDIDO (Payphone): fuera del MVP por ahora, pero con el hueco preparado. El tutor lo quiere fuera y los dueños lo piden; va al final de la cola, después de repartidor y FCM. EstadoPedido incluye pendiente_pago y cancelado (existen en la BD, migración add_payphone_a_pedidos) y así los pedidos creados desde el Expo se leen bien. NO registrar el intent-filter de agromarket://payphone-redirect hasta que se implemente.
- HECHO (5.1 a 5.4): enums EstadoPedido/MetodoEntrega, FlexibleBigDecimalNullableSerializer (para pin_x/pin_y y costo_delivery), PedidoDtos (PedidoDto, DetallePedidoDto, ConfiguracionesPublicasDto, CrearPedidoResponse), PedidoApi con multipart (@PartMap con claves items[i][...] y @JvmSuppressWildcards), util/Multipart.kt y util/Archivos.kt (copia el content:// Uri a cacheDir), CheckoutViewModel (combine para el total con delivery, puedeEnviar derivado) y CheckoutScreen con Photo Picker (sin permisos de galería). Probado de punta a punta: el pedido llega a Filament con su comprobante.
- OJO backend: si falta stock, store lanza una Exception genérica y llega como 500, no como 422; mensajeApi igual muestra el motivo.
- README.md nuevo en la raíz con la sección "Seguridad a verificar antes de la entrega" (validación de dominio en auth/microsoft, hash de firma del APK en Azure, reglas de R8, y no registrar el deep link de Payphone).
- HECHO (5.5 mapa): ui/components/MapaCampus.kt propio, sin librerías: detectTransformGestures para zoom/arrastre, graphicsLayer para dibujar y detectTapGestures para poner el pin tocando. El porcentaje sale de invertir la transformación: (punto - centro - desplazamiento) / escala + centro. El Expo NO divide por el zoom, por eso allí el pin se descuadra al acercar. El pin se dibuja fuera de la capa escalada para que no crezca. Asset mapa_campus.webp (3778x3191, lossy) cargado con una ImageRequest de Coil a 2400 px y RGB_565 (~9,7 MB) para que el zoom no se vea borroso.
- OJO mapa: es provisional. Al cambiarlo hay que actualizar RELACION_MAPA y tener en cuenta que los pines guardados son % de ESA imagen; si cambia el encuadre, los pines viejos apuntan a otro sitio. El webp actual es lossy: para texto y líneas finas conviene reconvertir en lossless.
- HECHO (5.6 Mis Pedidos): ui/components/EstadoPedidoUi.kt con las extensiones EstadoPedido.etiqueta y .color en un when exhaustivo (el Expo duplicaba ESTADO_CONFIG en dos pantallas); util/Fechas.kt con formatearFecha (java.time, minSdk 26, sin desugaring); MisPedidosViewModel y MisPedidosScreen (tarjetas con número de orden POR CLIENTE, badge de estado, pull to refresh, vacío). La pantalla recarga con LaunchedEffect(Unit) al volver a la pestaña, que es el useFocusEffect del Expo. Ruta SeguimientoPedido(pedidoId) como data class type-safe, todavía apuntando a EnConstruccion.
- HECHO (5.7a): zxing-core 3.5.4 (Java puro, solo genera la matriz; zxing-android-embedded se dejará para el escáner del repartidor), util/Qr.kt con generarQr() -> ImageBitmap (ErrorCorrectionLevel.M, MARGIN 1, blanco y negro puros: el Expo lo pintaba verde y eso baja el contraste) y SeguimientoPedidoViewModel con esEstadoFinal derivado. assembleDebug OK.
- HECHO (5.7b, SECCIÓN 5 CERRADA en código): SeguimientoPedidoScreen con cabecera, QR ("{id}:{hash}", solo si hay hash y el estado es preparando/listo_para_delivery/en_camino), tarjetas de rechazado y cancelado con motivo_cancelacion, línea de tiempo de 5 pasos y lista de productos. Polling de 10 s en un while dentro de LaunchedEffect, con clave estado.esEstadoFinal: al llegar a entregado/rechazado/cancelado Compose cancela el efecto y deja de preguntar (el Expo pregunta para siempre). El QR se memoiza con remember(pedidoId, hash) para no regenerarlo en cada refresco. Ruta leída con toRoute<SeguimientoPedido>(). assembleDebug OK.
- POR PROBAR EN EL CELULAR (sección 5): que el QR aparezca al aprobar el pedido en Filament sin tocar la app (polling), que se lea con un lector externo y que la línea de tiempo avance.
- HECHO (sección 6, Perfil): util/Facultades.kt como FACULTADES_RESPALDO, AuthApi con facultades() y postularRepartidor(), EstadoRepartidorUi (etiqueta/color/puedePostular), PerfilViewModel (usuario DERIVADO del SessionRepository con map+stateIn, carga de facultades con doble red: si falla o viene vacía cae al respaldo) y PerfilScreen (cabecera con avatar, datos, estado de repartidor, selector de facultad en AlertDialog con LazyColumn, confirmación al postular y al cerrar sesión). Sin el "Backend: API_URL" del Expo.
- BACKEND (aplicado en el repo viejo): AuthController::FACULTADES pasó a public const y se añadió la ruta pública GET /api/facultades. Así el móvil deja de mantener su propia copia; la validación sigue con Rule::in en el servidor. DECIDIDO: las facultades siguen siendo constante en código, NO se hace tabla ni CRUD en Filament (cambian cada varios años, está fuera del alcance del README, y usuarios.facultad guarda el texto, así que un renombrado exigiría migrar datos). Requiere reconstruir la imagen del backend.
- HECHO (visual): icono adaptativo con los assets del Expo (mipmap-xxxhdpi/ic_launcher_frente.png y ic_launcher_mono.png, fondo @color/verde_agromarket) y pantalla de arranque con core-splashscreen 1.2.0 (Theme.Agromarket.Splash + installSplashScreen antes de super.onCreate). assembleDebug OK.
- POR ARREGLAR (visual/negocio, después de terminar la migración): en Seguimiento, el QR aparece también en pedidos de RETIRO y la etiqueta dice "listo para delivery" aunque no haya delivery. Viene del backend, que usa el mismo estado para ambos métodos. Decidir si el QR solo aplica a delivery y cómo nombrar el estado en retiro.
- Mejoras visuales pendientes (ofrecidas y no elegidas aún): TopAppBar por pestaña, tipografía propia, y detalles de tarjetas y estados vacíos.
- HECHO (visual, cont.): el icono adaptativo usa el LOGO real. Ojo: android-icon-foreground.png del Expo es el chevron azul de la plantilla, NO el logo; el logo está en adaptive-icon.png / icon.png / logo.png (los tres son el mismo archivo). El frente se generó escalando el logo al 66% (zona segura del icono adaptativo) sobre lienzo de 432 px, con fondo BLANCO porque el logo trae el blanco incrustado; sin capa monochrome, que es texto a color y no se reduce a silueta. El splash también va en blanco.
- HECHO (rendimiento del catálogo): el filtrado de buscador y categorías pasó a ser LOCAL. Se carga el catálogo una vez y se filtra en memoria (contains ignoreCase), así que no hay red ni debounce por tecla. Fuera el flujo filtro, debounce, distinctUntilChanged, collectLatest y el contador de recarga. Los @Query de CatalogoApi se dejan: harán falta si el catálogo crece a miles o se pagina. OJO: contains no ignora tildes ("platano" no encuentra "plátano").
- HECHO (visual, cont.): animación al filtrar con Modifier.animateItem (fadeIn/fadeOut + placement con spring); exige key estable en items y que TarjetaProducto acepte y aplique el modifier. Y ui/components/ImagenProducto.kt: marcador único para productos sin foto o con foto rota (onError de Coil), con el logo pedido a Coil con size(240) para no decodificar 4,6 MB por hueco.
- BACKEND (aplicado, arregla la subida de imágenes en Filament): APP_URL pasó de http://localhost a http://localhost:8000 en backend/.env. Sin el puerto, Livewire generaba el endpoint de subida en el puerto 80, donde corre GLPI, y la carga se quedaba girando para siempre (comprobado: 80 devuelve 404 y 8000 devuelve 419). Además, en scripts/backend.ps1 se añadió -e PHP_CLI_SERVER_WORKERS=4 y --no-reload: Laravel IGNORA los trabajadores sin ese flag, así que el servidor atendía una petición a la vez. Verificado: master + 4 trabajadores, y la subida ya funciona.
- OJO: con APP_URL=localhost:8000, Filament solo funciona bien desde la PC. Para administrar desde otro dispositivo habría que poner la IP en APP_URL.
- HECHO (sección 7, modo repartidor, completa en código): RepartidorApi + RepartidorDtos (viajeActual devuelve PedidoDto? porque el backend manda null literal; PedidoDto ganó el campo cliente). El modo repartidor es un MODO, no un destino: MainActivity alterna entre NavegacionCliente y NavegacionRepartidor con rememberSaveable + BackHandler y la guarda estado_repartidor == APROBADO; dos NavHost independientes, cada uno con su pila. Cabecera naranja (secondary) y dos vectores propios ic_qr.xml / ic_billetera.xml, porque material-icons-core no los trae y extended entraría entero al no haber minify en release.
- HECHO (7.3 Tablero): primero viaje-actual y solo si no hay se piden disponibles; aceptandoId por pedido; ante error al aceptar (409 = otro repartidor se adelantó) se muestra el mensaje Y se recarga la lista. Sin el parche del "viaje válido" del Expo.
- HECHO (7.4 Viaje actual): MapaCampus ahora acepta onPinCambiado nullable = modo solo lectura (un componente para seleccionar y para ver, el Expo tenía dos). Si falla la red NO se borra el pedido en pantalla, a diferencia del Expo: el repartidor sigue viendo a quién entregar.
- HECHO (7.5 Escáner): CameraX 1.6.2 + ML Kit barcode-scanning 17.3.0 (variante empaquetada: funciona sin Play Services y sin internet; se descartó Google Code Scanner por eso). Permiso CAMERA + uses-feature required=false. Cola offline real: EscaneosPendientesRepository (DataStore propio), SincronizarEscaneosWorker (@HiltWorker) y SincronizacionEscaneos con WorkManager + NetworkType.CONNECTED, así se reintenta al volver la red aunque la app esté cerrada (el Expo solo reintenta al abrir la pantalla). El Worker descarta de la cola los 4xx (QR incorrecto, ya entregado) y solo reintenta fallos de red. AgromarketApp implementa Configuration.Provider con HiltWorkerFactory y el manifest quita SOLO el WorkManagerInitializer: si falta una de las dos cosas, revienta en ejecución aunque compile.
- HECHO (7.6 Billetera): balance DERIVADO de la sesión (misma fuente que Perfil), historial de liquidaciones, y las dos llamadas separadas para que un fallo no tape al otro.
- BACKEND: configuraciones/publicas ahora expone incentivo_repartidor, así que la app ya no promete "$0.25" a mano; si no llega, muestra un texto genérico.
- POR PROBAR EN EL CELULAR (sección 7): aceptar un viaje, ver el pin del cliente, escanear el QR y que suba el balance; y la cola offline con modo avión.
- SIGUIENTE: sección 8, FCM (sustituir Expo Push, token en POST auth/push-token, limpiar al cerrar sesión) y tiempo real con Reverb (pusher-java, canal repartidores y usuario.{id}).
- hiltViewModel() importado desde androidx.hilt.lifecycle.viewmodel.compose en las 4 pantallas (el paquete viejo quedó deprecado en hilt-navigation-compose 1.4.0).
- Los pasos del módulo de red, con código y verificación, están en GUIA.md.
- Actualizar esta sección al terminar cada paso.