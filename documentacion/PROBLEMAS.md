# Problemas encontrados y resueltos

Catálogo de los defectos que se encontraron durante la migración y de cómo se
resolvieron. Está pensado para **presentarse**: cada entrada dice qué se veía,
por qué pasaba, por qué no se había detectado antes y cómo se comprobó que
quedó arreglado.

- `ARQUITECTURA.md` explica **cómo funciona el código hoy**.
- `PRUEBAS.md` documenta **el plan de pruebas y su resultado**.
- **Este archivo** documenta **lo que estaba mal**.

Última revisión: 21 de noviembre de 2026.

---

## Resumen

**36 problemas corregidos.** Por tipo:

| Tipo | Cuántos | El más grave |
|---|---|---|
| Bloqueantes | 5 | El modo repartidor entero era inservible |
| Seguridad | 8 | Un directorio ajeno podía suplantar un correo de la ULEAM |
| Corrección de datos | 5 | Carrera al numerar los pedidos |
| Rendimiento | 6 | Ninguna clave foránea indexada |
| Fiabilidad | 5 | Un Reverb caído perdía el pedido |
| Interfaz y coherencia | 7 | Un identificador de pedido que no coincidía con el del admin |

**Cómo se encontraron**, que es lo que más dice de ellos:

| Cómo | Cuántos |
|---|---|
| **Probando en un celular físico contra el backend real** | 12 |
| Leyendo el código para documentarlo **o para explicarlo** | 12 |
| Comparando con una version exploratoria previa | 5 |
| Al compilar o al preparar el APK de entrega | 4 |
| Revisando el código ya publicado en el repositorio | 3 |

Solo **4 de 36** los habría encontrado el compilador. Los demás exigieron
ejecutar la aplicación o releer el código con intención de explicarlo.

---

## 1. Bloqueantes

Funcionalidad que simplemente no existía, aunque todo compilara.

### 1.1 El modo repartidor entero era inservible

**Síntoma.** El Tablero mostraba siempre "Ya tienes un viaje en curso", aunque
el repartidor no tuviera ninguno. Nunca llegaba a listar los viajes
disponibles, así que **no se podía aceptar ni un solo pedido**.

**Causa.** El backend respondía `response()->json(null)` cuando no había
viaje. Parece correcto y no lo es:

```php
// Illuminate\Http\JsonResponse::__construct
$this->setData($data ?? new ArrayObject());
```

Un `null` se convierte en `{}`. El cliente recibía un objeto vacío, lo
deserializaba como un `PedidoDto` con todos los campos a cero y concluía que
**sí** había un viaje.

**Por qué no se detectó.** Hacen falta tres condiciones a la vez: un
repartidor aprobado, sin viaje en curso, y alguien mirando el Tablero. Hasta
la prueba en celular no se habían dado juntas.

**Arreglo.** `response()->noContent()` (204) en el servidor, y en el cliente
`Response<PedidoDto>` en lugar de `PedidoDto?`.

> **Detalle que costó un intento:** con `PedidoDto?` no basta. Retrofit **no
> sabe leer la nulabilidad de Kotlin en una función `suspend`**: ve el cuerpo
> vacío del 204 y lanza igual, aunque el tipo admita nulos. Con `Response<T>`
> la ausencia de cuerpo es un dato y no una excepción; el precio es que
> tampoco lanza ante errores HTTP de verdad, así que hay que mirar
> `isSuccessful` a mano. Está centralizado en `viajeActualONulo()`.

**Verificación.** En el celular, con el APK de release: el Tablero pide
`viaje-actual` y, al no haber viaje, pide `disponibles`. Visible en el log de
peticiones del backend.

### 1.2 El APK de entrega no podía hablar con el backend

**Síntoma.** Ninguno todavía: se detectó **antes** de instalar el APK firmado.

**Causa.** El permiso de tráfico http vivía en
`app/src/debug/AndroidManifest.xml`, o sea **solo en debug**. Desde API 28
Android bloquea el http en claro por defecto, así que el APK de release no
podía alcanzar el backend de desarrollo.

**Por qué era peligroso.** El manifest de release compila igual de bien; el
fallo solo aparece al ejecutar. Habrían fallado los cinco casos de prueba del
APK firmado y el sospechoso natural habría sido **R8**, que no tiene nada que
ver. Es el tipo de error que hace perder una tarde buscando en el sitio
equivocado.

**Arreglo.** Un `network_security_config.xml` **generado en tiempo de
compilación** a partir de `API_HOST`, que permite http **solo contra ese
host**; todo lo demás sigue exigiendo TLS. Se genera y no se escribe a mano
por el mismo motivo por el que `WS_HOST` se deriva de `API_HOST`: una IP
escrita en un recurso sería una segunda copia desincronizándose.

**Verificación.** El XML generado lleva el host correcto, el manifest
fusionado de release lo referencia, y el APK firmado funcionó en el celular.

### 1.3 El APK de release se mandaba con el `redirect_uri` equivocado

**Causa.** El hash de firma va **dentro** del `redirect_uri` de MSAL, y debug
y release se firman con claves distintas. Pero el `redirect_uri` estaba
escrito a mano en `src/main`, compartido por las dos variantes.

**Qué habría pasado.** El APK de release manda el URI de **debug**; Azure lo
acepta porque está en su lista blanca; Microsoft responde a la ruta de debug;
Android no encuentra ninguna app que la atienda, y **el login se queda colgado
sin ningún error**.

**Arreglo.** Un `msal_config.json` por variante y un `manifestPlaceholder` por
buildType.

### 1.4 El tiempo real nunca había funcionado

**Causa.** Cuatro motivos independientes a la vez: `BROADCAST_CONNECTION=log`,
ningún evento emitía en el canal de repartidores, el cliente escuchaba un
nombre de evento que no existe (`pedido.listo` en vez de
`pedido.listo_para_delivery`), y no había endpoint de autorización usable
desde el móvil.

**Arreglo.** Los cuatro, uno por uno. **Verificación:** en celular físico, los
dos canales privados reciben eventos y el Tablero se recarga solo.

---

### 1.5 Tras cerrar sesion no se podia volver a entrar

**Que se veia.** La pantalla de login con el boton en gris y una rueda girando,
indefinidamente. Saliendo de la aplicacion y volviendo a abrirla, el boton
aparecia normal.

**Que pasaba.** La rueda no indicaba nada: el boton estaba **deshabilitado**
(`enabled = !estado.cargando`) y no se podia pulsar. `LoginViewModel` ponia
`cargando = true` al empezar y lo soltaba en los dos caminos de error, pero
**no en el camino bueno**: cuando el login salia bien, la pantalla desaparecia
sola al pasar la sesion a `Activa` y parecia que no hacia falta.

Si hacia falta, porque **ese ViewModel no muere con la pantalla**. `LoginScreen`
se dibuja directamente en el `when` de `MainActivity`, no dentro de un
`NavHost`, asi que su `hiltViewModel()` cuelga del `ViewModelStore` de la
**Activity** y vive mientras viva la Activity. Al volver al login reaparecia la
misma instancia, todavia en `cargando`.

**Por que no se habia detectado.** Porque para verlo hay que iniciar sesion,
cerrarla y volver a entrar **sin matar la aplicacion**, y eso casi nunca se hace
seguido: al probar se cierra sesion y se sale, o se reinstala, y las dos cosas
destruyen la Activity y con ella el ViewModel. Y el sintoma **se disfrazaba de
normalidad**: una rueda girando se lee como "esta cargando", no como "esto esta
roto".

**Por que importaba mas de lo que parece.** No era solo el logout. El mismo
camino lo recorre una sesion que **caduca por un 401**: al usuario lo devuelven
al login y se quedaba sin poder entrar hasta matar la aplicacion a mano. Y en
una demostracion, cerrar sesion para ensenar el inicio de sesion es lo primero
que uno hace.

**Arreglo.** Soltar el estado tambien despues de `sessionRepository.iniciarSesion(...)`.
Una linea, con el comentario que explica por que hace falta aunque la pantalla
ya no este.

**Verificacion.** `assembleRelease` correcto y probado en el telefono: entrar,
cerrar sesion y volver a entrar sin salir de la aplicacion.

---

## 2. Seguridad

### 2.1 y 2.2 Dos canales públicos con datos dentro

El mismo fallo, dos veces, en canales vecinos.

**Causa.** `routes/channels.php` declaraba la autorización de ambos canales,
pero los eventos emitían con `new Channel(...)`. **En el protocolo de Pusher
los canales públicos no se autorizan**, así que ese callback **nunca llegaba a
ejecutarse**. Cualquiera con la clave pública de Reverb y acceso al puerto
podía suscribirse.

| Canal | Qué exponía | Cerrado |
|---|---|---|
| `repartidores` | id, estado, método y total de cada pedido listo | 7/11/2026 |
| `admin.pedidos` | lo anterior **más el nombre completo del cliente** | 9/11/2026 |

**Lo que enseña el segundo caso.** Se arregló el primero y se pasó por alto el
de al lado, que además era peor porque llevaba **dato personal**. Al cerrarlo
aparecieron dos cosas más:

- **El callback pedía el modelo equivocado.** Esperaba un `Usuario` y
  comprobaba `rol === 'administrador'`, pero el administrador entra al panel
  como `App\Models\User` —otra tabla, otro guard— y en `usuarios` no hay
  **ningún** administrador. No habría autorizado ni al admin real.
- **Nadie escuchaba el canal.** No existe ninguna inicialización de Echo en el
  backend, así que los badges del panel nunca fueron en vivo.

**Arreglo.** `PrivateChannel` en los ocho eventos, los listeners de Filament a
`echo-private:`, y el callback comprobando `instanceof User` sin tipo en el
parámetro, porque al canal pueden llegar peticiones desde los dos endpoints de
autorización.

### 2.3 Un intento de *path traversal* devolvía 500

**Síntoma.** `/archivos/..%2F..%2F.env` respondía **500** en vez de 404.

**Por qué importa aunque no sea una brecha.** El archivo no se servía nunca,
pero un 500 **delata que la petición le hizo algo** al servidor, que es
justamente la información que busca quien prueba. Además llenaba el log.

**Causa.** Ante un `..`, Flysystem no devuelve `false`: **lanza**
`PathTraversalDetected`, y la excepción no se capturaba.

**Arreglo.** Capturarla y responder el mismo 404 que cualquier archivo
inexistente, más una segunda comprobación con `realpath` contra la raíz.

---

### 2.4 Se podían crear pedidos sin haber completado el perfil

**Qué se veía.** Nada, por la interfaz. El cliente lo hace **imposible**: un
usuario sin cédula se queda en el estado `PerfilIncompleto` y el `NavHost` del
cliente **ni se construye**, así que no hay Catálogo al que volver con Atrás ni
ruta que adivinar.

**Por qué pasaba.** Esa garantía era **solo del cliente**. `cedula` es
`nullable` en la base de datos desde que se añadió el login con Microsoft —Graph
solo devuelve nombre, correo e `id`, así que la cédula se pide después— y
`PedidoController::store` no la miraba. Con el token de Sanctum ya emitido, un
`POST /api/pedidos` directo creaba el pedido.

**Por qué no se había detectado.** Porque por la aplicación no se puede llegar
ahí, y la máquina de estados se diseñó precisamente para eso. El hueco solo se
ve preguntando *"¿y si alguien no usa mi aplicación?"*, que es la pregunta que
ya se había aplicado al login y no a esta regla.

**Qué tan grave era.** Poco: quien lo hiciera está autenticado y es de la
ULEAM. El daño es un pedido que el administrador no puede atribuir a nadie, y
exige saltarse la interfaz a propósito. Pero contradecía una regla propia del
proyecto: *si el servidor puede verificar una restricción, debe hacerla*.

**Arreglo.** Un 403 al principio de `store()`, **antes del `validate`**: más
abajo el comprobante se guarda en disco, y rechazar después dejaría el archivo
huérfano.

**Verificación.** Con dos tokens reales contra el backend: usuario sin cédula →
403 `"Completa tu perfil antes de hacer un pedido."`; usuario con cédula → 422
de validación normal, o sea que no estorba a quien sí puede pedir.

### 2.5 Cualquier repartidor podía leer el hash de contraseña de otros usuarios

**Qué se veía.** Nada. La aplicación no mostraba esos datos en ninguna pantalla,
así que desde la interfaz el sistema parecía correcto.

**Qué pasaba.** El pedido se envía al repartidor con su relación `cliente`
cargada, en tres endpoints: `repartidor/viaje-actual`, `repartidor/disponibles`
y `repartidor/mis-viajes`. El modelo `Usuario` **no declaraba `$hidden`**, así
que Laravel serializaba la fila entera. Viajaban también `clave` (el hash de la
contraseña), `fcm_token` (el identificador del dispositivo para notificaciones)
y `microsoft_id`.

En `disponibles` ocurría además **antes de aceptar el viaje**, o sea con los
datos de clientes cuyo pedido ese repartidor quizá nunca tomara.

**Por qué no se había detectado.** Porque la interfaz no los pinta, y ese es
justo el error de razonamiento: que la aplicación no muestre un dato no
significa que no se envíe. Basta un proxy, o el navegador contra la API con un
token válido, para leerlo. La protección tiene que estar en el servidor.

**Arreglo.** `$hidden` en el modelo `Usuario` con las tres columnas más
`remember_token`. No afecta a nada más: Filament lee esos campos con
`$record->fcm_token`, que es acceso a atributo en PHP y `$hidden` no toca, y en
el cliente Android `fcm_token` solo aparece en la petición que *envía* el token,
nunca en una respuesta.

**Verificación.** `Usuario::first()->toArray()` devuelve ahora exactamente
`id, cedula, nombre_completo, correo, rol, balance, created_at, updated_at,
estado_repartidor, facultad, telefono`. Los tres campos sensibles ya no
aparecen, y los que quedan son los que el DTO del cliente espera.

---


### 2.6 Un registro publico sin validar el dominio rodeaba el acceso institucional

**Que se veia:** nada. La aplicacion nunca llamo a esa ruta.

**Por que pasaba:** `POST /api/auth/register` validaba `'correo' => 'required|email'`,
sin comprobar el dominio, creaba el usuario con rol cliente y devolvia un token de sesion
valido al instante. Con ese token se accedia al catalogo, se creaban pedidos y se podia
postular a repartidor. Por la puerta de Microsoft el dominio SI se valida
(`AuthController::microsoft` responde 403 con `esCorreoInstitucional`), pero esta ruta la
rodeaba por completo, de modo que el RNF-01 ("corresponde al servidor restringir el acceso
unicamente a las cuentas de los dominios institucionales") no se cumplia.

**Por que no se habia detectado antes:** la ruta es anterior a la decision de iniciar sesion
solo con Microsoft. Al tomarse esa decision se quito del cliente, pero no del servidor, y
desde entonces no habia vuelto a aparecer: ninguna pantalla la usa, ninguna prueba la toca y
el unico sitio donde seguia escrita era el catalogo de servicios del API. Se encontro
releyendo ese catalogo y comprobando cada ruta contra el codigo, el 21-dic-2026.

**Como se corrigio:** borrada la ruta de `routes/api.php` y el metodo `register` del
controlador, dejando en su lugar un comentario con el motivo. Se comprobo antes que no la
llamaba nadie: `AuthApi.kt` declara siete metodos y ninguno es register ni login, y no hay
ninguna otra referencia en `app/`, `routes/`, `tests/` ni `database/`.

**Como se verifico:** los seis usuarios de la base tienen correo `@live.uleam.edu.ec` y
NINGUNO tiene clave, asi que nadie se creo nunca por esta via y nadie se queda fuera (de
paso, eso deja `auth/login` inutilizable: `Hash::check` contra un nulo falla siempre).
Tras reconstruir la imagen: `POST /api/auth/register` responde **404**, mientras que
`auth/microsoft` sigue en 422 sin token, `facultades` y `configuraciones/publicas` en 200
y `auth/me` en 401 sin token. Fila eliminada tambien de la Tabla 28 del Anexo 2.

### 2.7 Las rutas del repartidor solo exigian tener sesion, no estar aprobado

**Que se veia.** Nada. En la aplicacion el modo repartidor solo aparece si
`estado_repartidor == 'aprobado'`, asi que desde la interfaz era imposible
llegar ahi sin permiso.

**Que pasaba.** Esa comprobacion vivia **solo en el cliente**. Las siete rutas
de `repartidor/*` estaban dentro del grupo `auth:usuario`, que unicamente exige
un token valido. Cualquier usuario registrado podia llamarlas a mano con el
token que la propia aplicacion le habia dado al iniciar sesion.

La peor era `repartidor/disponibles`, que ademas carga la relacion `cliente`:
devolvia **cedula, telefono y correo** de todos los clientes con un pedido
pendiente de reparto. El `$hidden` del problema 2.5 tapa la clave y los tokens,
no esos tres campos, que son datos personales legitimos para un repartidor que
ya acepto el viaje, y no para cualquiera.

**Por que no se habia detectado.** Por el mismo error de razonamiento que 2.5,
un paso mas arriba: alli la pregunta era "la pantalla no lo muestra, luego no
viaja"; aqui es "la pantalla no deja entrar, luego nadie entra". Las dos
confunden lo que la aplicacion *ofrece* con lo que el servidor *permite*. Una
garantia que vive en el cliente no es una garantia: el cliente es justo la
pieza que el atacante controla.

**Arreglo.** Un middleware propio, `EsRepartidorAprobado`, aplicado al **grupo**
entero de rutas y no metodo por metodo. Esa decision es lo importante: puesto en
el grupo, una ruta de repartidor que se anada en el futuro nace protegida, en vez
de depender de que alguien recuerde copiar un `if`. Devuelve 403 y no 401 porque
el token es valido; lo que falta es el permiso. Y `disponibles` oculta ahora
`cedula`, `telefono` y `correo` del cliente con `makeHidden`, no con `$hidden` en
el modelo, porque una vez aceptado el viaje `viaje-actual` **si** debe dar el
telefono para que el repartidor avise al llegar.

**Verificacion.** Con dos tokens reales contra el backend: un usuario
`no_postulado` recibe 403 en las siete rutas, incluidas `accept`, `complete` y
`solicitar-cancelacion` sobre un pedido que **si existe** (lo que prueba que el
middleware corta antes de llegar al controlador); el repartidor aprobado sigue
recibiendo 200 y 204 en todas; sin token la respuesta sigue siendo 401 y no 403.
El payload de `disponibles` ya no trae los tres campos y el de `viaje-actual`
si trae el telefono.

---

### 2.8 El dominio del correo no bastaba: un directorio ajeno podia suplantarlo

**Que se veia.** Nada. El login funciona y rechaza correos que no sean de la
ULEAM, asi que por fuera el control parecia completo.

**Que pasaba.** `auth/microsoft` recibe un token de Microsoft Graph, pregunta a
`/me` quien es y comprueba el **dominio del correo**. El problema es de donde
sale ese correo: el campo `mail` de un directorio de Entra ID es **mutable y no
verificado**, asi que el administrador de **cualquier** organizacion de
Microsoft puede ponerle a un usuario suyo un correo `@live.uleam.edu.ec`. Con
ese token se pasaba la comprobacion de dominio, y como el usuario se buscaba
tambien por correo, se entraba **como el usuario de la ULEAM que tuviera ese
correo**.

La restriccion al inquilino de la ULEAM existia, pero vivia en
`msal_config.json`, o sea **en la aplicacion**, y a este endpoint se le puede
llamar sin pasar por ella.

**Por que no se habia detectado.** Porque la comprobacion que habia *parecia*
la correcta: valida en el servidor, con el dominio completo y no un
`str_ends_with`. El error no estaba en como se comprobaba el correo sino en
**confiar en el correo**. Es un ataque con nombre propio, **nOAuth**, descrito
publicamente en 2023, y la propia guia de Microsoft dice que el correo que
devuelve el directorio no debe usarse como identificador.

Es ademas el tercer caso del mismo patron que 2.5 y 2.7, un piso mas arriba:
alli la garantia estaba en la pantalla, aqui en un dato que lo escribe otro.

**Arreglo.** Antes de mirar el dominio, se le pregunta a Graph **de que
organizacion viene el token**, con `GET /v1.0/organization`, y se exige que el
id sea el de la ULEAM. Se consulta a Graph en vez de leer el JWT a mano por el
mismo criterio que ya se seguia con `/me`: ese token es para Graph y solo Graph
debe interpretarlo. `User.Read`, el unico permiso que pide la aplicacion, basta
para esa consulta. Falla **cerrado**: si no se puede confirmar el inquilino, no
se entra. De paso rechaza las cuentas Microsoft personales, que no tienen
acceso a ese endpoint.

**NO** se quito el emparejamiento por correo, aunque parezca lo natural: 550
usuarios creados por el *seeder* tienen correo y **no** tienen `microsoft_id`, y
`correo` es `unique`, asi que quitarlo haria que su primer login intentara crear
un duplicado y respondiera 500. Y deja de hacer falta: el ataque necesita un
directorio ajeno, que es justo lo que la comprobacion del inquilino bloquea.

**Verificacion, y lo que falta.** El identificador del inquilino se confirmo
contra el endpoint publico de descubrimiento de Microsoft: `uleam.edu.ec` y
`live.uleam.edu.ec` resuelven los dos a `31a17900-7589-4cfc-b11a-f4e83c27b8ed`,
que es la constante del codigo. Esa es la parte que, de estar mal, dejaria fuera
a todo el mundo. Y la duda que quedaba —si el directorio de la ULEAM
permite esa consulta a un estudiante— se cerro **con una cuenta real el mismo
dia**: se aparcaron los tres campos unicos del usuario para que el login no
encontrara a nadie, se inicio sesion desde el telefono y el recorrido entero
funciono (Microsoft, perfil incompleto, cedula y telefono, sesion activa), con
**cero rechazos por inquilino** en el registro. Despues se borro el usuario de
prueba y se devolvieron los campos a su sitio, sin tocar los 14 pedidos, los 18
viajes ni las 3 liquidaciones del usuario real.

El rechazo escribe el motivo exacto en el registro de todos modos: sin eso, un
permiso denegado del directorio seria indistinguible de un intento de
suplantacion. **Coste medido:** `auth/microsoft` pasa de una consulta a Graph a
dos, y la peticion completa tardo 1 s. Se paga una vez por inicio de sesion.

---

## 3. Corrección de datos

### 3.1 Dos pedidos simultáneos del mismo cliente recibían el mismo número

**Causa.** `numero_orden_cliente` salía de un `max()+1`, así que dos
transacciones concurrentes leían el mismo máximo.

**Detalle que no es obvio.** **PostgreSQL no admite `FOR UPDATE` junto a una
función de agregado**, así que no se puede bloquear el `max()` directamente.
Se bloquea la **fila del cliente** con `lockForUpdate` al entrar en la
transacción, lo que serializa solo los pedidos de esa persona y no la tabla
entera.

**Verificación.** Con dos sesiones de `psql` en paralelo: la segunda recibe
"canceling statement due to lock timeout".

### 3.2 El QR de un pedido de retiro daba 403 siempre

**Causa.** En retiro nadie acepta el viaje, así que `repartidor_id` queda
nulo, y `complete` exige que quien escanea sea el repartidor asignado. El
escaneo **nunca** podía funcionar.

**Arreglo.** En retiro no se muestra QR, sino una tarjeta con el punto de
retiro, y la línea de tiempo pasa de 5 a 4 pasos. Además
`EstadoPedido.etiqueta` pasó de propiedad a **función** `etiqueta(metodo)`:
como propiedad, olvidarse del método compilaba.

### 3.3 Dos notificaciones de pedidos distintos se pisaban

**Causa.** Dos mecanismos independientes, los dos mal:

- **El `PendingIntent`.** Android considera que dos son el mismo si coinciden
  requestCode, acción y datos — **los extras no cuentan**. Con un requestCode
  fijo, `FLAG_UPDATE_CURRENT` sobrescribía los extras del aviso anterior, así
  que tocar la notificación de un pedido abría otro.
- **El id de la notificación.** `notify(id)` reemplaza por id, así que un
  aviso borraba el otro de la bandeja.

**Arreglo.** requestCode derivado de `tipo:pedido_id`, y `notify(tag, id)`,
que usa **las dos cosas** como clave.

### 3.4 Se podían crear pedidos de delivery sin punto en el mapa

**Por qué importa.** Un pedido sin pin deja al repartidor **sin sitio al que
ir**: la pantalla de viaje dibuja el mapa a partir de `pin_x`/`pin_y`, y el
texto libre no basta, porque "afuera del bloque de Ingeniería" tiene cuatro
lados.

**Arreglo.** Obligatorio en el cliente y en el servidor
(`required_if:metodo_entrega,delivery`), con el aviso en rojo mientras falte:
el botón está desactivado por esa causa y un botón apagado sin explicación es
un callejón sin salida.

---

### 3.5 Dos escaneos simultaneos acreditaban el incentivo dos veces

**Que se veia.** Nada en condiciones normales. Haria falta que el mismo QR se
leyera dos veces en el mismo instante.

**Que pasaba.** `complete()` comprobaba el repartidor asignado, el estado del
pedido y el hash del QR **sobre el pedido leido al entrar en la peticion**, y
solo despues abria la transaccion. Dos peticiones casi simultaneas pasaban las
tres comprobaciones las dos, porque ninguna habia confirmado todavia, y las dos
ejecutaban el `increment('balance')`. El incremento es atomico en SQL, asi que
no se perdia dinero: se sumaba **de mas**.

**Por que no se habia detectado.** Porque la ventana es de milisegundos y hace
falta provocarla. Pero el dato que lo delata estaba a la vista: `accept()`, en el
mismo archivo, **si** tenia `lockForUpdate()` con una segunda comprobacion dentro
de la transaccion, y con un comentario explicando que era contra dos toques
simultaneos. O sea que el problema estaba entendido y resuelto en un metodo y
olvidado en el de al lado, que es el que mueve dinero.

**Arreglo.** El mismo patron de `accept()`: dentro de la transaccion se relee la
fila con `lockForUpdate()` exigiendo que siga sin entregar. El segundo escaneo
espera al primero, lo encuentra ya en `entregado` y responde 422 sin sumar nada.

**Verificacion.** Seis peticiones `complete` **en paralelo** con el mismo hash
sobre el mismo pedido: una sola devolvio 200 y las otras cinco 422, y el balance
del repartidor subio exactamente 0,25, no 1,50. Los datos de prueba se
restauraron despues.

---

## 4. Rendimiento

### 4.1 Ninguna clave foránea estaba indexada

**Causa.** Las tablas del negocio tenían solo su clave primaria y tres
`unique`. **En MySQL el índice de una foránea se crea solo; en PostgreSQL no**,
y Laravel tampoco lo añade: `foreignId()` crea la columna y la restricción,
nada más. Es el despiste clásico al migrar de uno a otro, y **no da ningún
síntoma hasta que hay datos**.

**Arreglo.** Ocho índices, cada uno atado a una consulta concreta.

**Verificación.** Con los datos actuales el planificador los ignora —y hace
bien, recorrer 15 filas es más rápido—, así que se comprobó forzando el plan
con `SET enable_seqscan = off`: los cuatro casos eligen el índice esperado,
y el de `estado` da además un `Index Only Scan`.

> El beneficio no es solo futuro. **Ya mismo**, sin índice en la columna que
> apunta, comprobar una foránea al borrar un usuario o un producto recorre la
> tabla hija entera y toma más bloqueos de los necesarios.

### 4.2 Las imágenes se volvían a descargar siempre

**Causa.** La ruta respondía con `Cache-Control: no-cache, private` y **sin
`ETag` ni `Last-Modified`**. Sin validadores el cliente no puede revalidar, así
que Coil bajaba **la imagen entera en cada carga del catálogo**.

Y había dos problemas más en la misma ruta:

- **Creaba una sesión por imagen**, porque vivía en `web.php` y le aplicaba el
  grupo de middleware completo: `Set-Cookie` en cada foto y una fila en la
  tabla `sessions`.
- **Cargaba el archivo entero en memoria** con `Storage::get()`, sin streaming
  ni *range requests*.

**Arreglo.** Un controlador propio registrado fuera de todo grupo de
middleware, con `BinaryFileResponse`, `ETag`, `Last-Modified` y una caché
diferenciada: un año e `immutable` para las fotos de producto —el nombre es un
ULID, si la foto cambia cambia la URL— y `private` con revalidación para los
comprobantes de pago, que son el justificante de una persona.

**Verificación.** `Cache-Control: immutable, max-age=31536000, public`, sin
`Set-Cookie`, y una segunda petición con `If-None-Match` devuelve **304**.

### 4.3 Cuatro pantallas pedían la misma configuración por separado

**Arreglo.** Un repositorio con caché y `Mutex`.

### 4.4 La Billetera pedía el usuario entero cada 15 segundos

**Causa.** Un bucle para leer un campo que solo cambia cuando el propio
repartidor entrega.

**Arreglo.** Fuera el bucle. Y el 9/11, el caso que sí venía de fuera —que el
administrador pague el balance— pasó a resolverse **por evento**, no
preguntando.

### 4.5 El buscador pedía al servidor en cada tecla

**Arreglo.** El catálogo se descarga una vez y el filtrado es local. Decisión
consciente, documentada con su límite: deja de valer cuando haya cientos de
productos.

### 4.6 El costo de envío cambiado en el panel no llegaba a la aplicación

**Síntoma.** Se cambiaba `costo_delivery` en Filament y el Checkout seguía
sumando el valor viejo. Cerrar la app por completo y volver a abrirla sí lo
actualizaba.

**Causa.** Lo creó el arreglo de 4.3. La caché de `ConfiguracionesRepository`
**no caducaba**: el repositorio es `@Singleton`, así que el dato vivía tanto
como el proceso. Existía un método `olvidar()` para invalidarla —con un
comentario que decía «solo para cuando se sabe que cambiaron en el panel
admin»— pero **no lo llamaba nadie**: cero referencias en todo el proyecto.

**Por qué no se había detectado.** Las configuraciones son datos que casi no
cambian, y durante el desarrollo no se habían cambiado *con la app ya abierta*.
Apareció al ensayar la demostración, que es cuando por primera vez se editó un
valor en el panel y se miró el teléfono sin reiniciarlo.

**Lo que no era el problema.** El endpoint consulta la base directamente, sin
caché de servidor: comprobado que devolvía el valor nuevo al instante. Toda la
obsolescencia era del cliente.

**Arreglo.** La caché caduca a los cinco minutos. Ese plazo conserva el motivo
por el que la caché existe —no repetir la misma petición al moverse entre
pantallas— y cubre el caso real, que es un administrador cambiando un valor y
comprobándolo en el teléfono. `olvidar()` se mantiene para forzar la relectura
antes de que caduque.

**Detalle.** Se mide con `System.currentTimeMillis()` y no con
`elapsedRealtime()`: si el usuario mueve la hora del teléfono hacia atrás, lo
peor que ocurre es que las configuraciones se pidan de nuevo, que es el lado
seguro del fallo.

---

## 5. Fiabilidad

### 5.1 Un Reverb caído hacía *rollback* del pedido

**Síntoma.** Al crear un pedido con el contenedor de Reverb apagado, la
petición fallaba y **el pedido no se guardaba**, con el comprobante ya subido
al disco.

**Causa.** Los eventos son `ShouldBroadcastNow`, o sea síncronos dentro de la
misma petición, y el `event()` iba **dentro del `DB::transaction`**. La
excepción del cliente de Pusher subía por toda la pila y deshacía la
transacción.

Y levantar Reverb es un paso aparte del arranque, así que olvidarlo es lo
normal, no lo excepcional.

**Arreglo.** `App\Support\Eventos`, que registra el fallo y **continúa**. El
criterio: el tiempo real es una comodidad; que el Tablero no se recargue solo
es un inconveniente, que un pedido no se guarde es una venta perdida.

> **Por qué no se usa la cola**, que sería la solución de libro:
> `QUEUE_CONNECTION=database` pero **nadie ejecuta `queue:work`**. Los eventos
> se acumularían en la tabla `jobs` y el tiempo real dejaría de funcionar **sin
> un solo error**, que es peor.

### 5.2 Un Reverb que no responde colgaba la petición

Distinto del anterior: uno que *rechaza* la conexión falla rápido; uno que no
contesta esperaba al timeout por defecto de Guzzle. **Arreglo:**
`connect_timeout` 1 s y `timeout` 2 s.

### 5.3 `assembleRelease` dejaba un APK sin firmar, en silencio

Terminaba con éxito y producía `app-release-unsigned.apk`, que no se puede
instalar. **Arreglo:** la tarea **falla** con un mensaje que dice qué añadir.

### 5.4 El token de notificaciones no se reintentaba

Si el registro fallaba por falta de red, no se volvía a intentar hasta el
siguiente arranque. **Arreglo:** WorkManager con `NetworkType.CONNECTED`.

### 5.5 Un pedido fallido dejaba el comprobante tirado en el disco

**Síntoma.** Ninguno visible. Nadie ve esos archivos: solo ocupan disco y
aparecen en una copia de seguridad sin que nada los referencie.

**Causa.** El orden. `store()` guarda el comprobante en disco **antes** de
abrir la transacción, porque necesita la ruta para meterla en la fila. Si la
transacción hace *rollback* —el caso real es **falta de stock**, que lanza una
`ValidationException` desde dentro— la fila desaparece y el archivo se queda.

**El detalle que importa**, y es el motivo de que el arreglo no sea mover una
línea: meter la escritura **dentro** de la transacción no arregla nada.
`DB::transaction` revierte **filas, no ficheros**. El sistema de archivos no es
transaccional, así que la limpieza hay que escribirla.

**Arreglo.** La transacción va envuelta en `try/catch (\Throwable)`: se borra el
comprobante y **se vuelve a lanzar la excepción**. Lo segundo es tan importante
como lo primero: solo se limpia la basura, el error sigue subiendo, porque el
cliente tiene que enterarse de que su pedido no se creó.

**Verificación**, en las dos direcciones, que es lo que de verdad cierra este
arreglo —el riesgo al escribirlo era borrar el comprobante **también** cuando el
pedido sí se crea, y entonces no habría justificante de pago de nada:

| Caso | Respuesta | Pedido | Archivos en `comprobantes/` |
|---|---|---|---|
| 9999 unidades de un producto con stock 50 | 422 `"Solo quedan 50 de…"` | no se creó | 7 → **7** |
| 1 unidad del mismo producto | 201 | creado | 7 → **8**, y el archivo está |

---

## 6. Interfaz y coherencia

### 6.1 Entrar al carrito saltaba directamente a Mis pedidos

**Síntoma.** Con un pedido recién creado, tocar la pestaña Carrito llevaba al
Checkout o a Mis pedidos, saltándose pantallas.

**Causa, que estaba en otro sitio.** Al crear el pedido se navegaba con
`popUpTo(start) { saveState = true }`, y en ese momento la pila era
`Catálogo → Carrito → Checkout`: `saveState` la guardó **completa**. Después,
al tocar la pestaña Carrito —que navega con `restoreState`— Navigation
restauraba esa pila y volvía a poner el Checkout encima.

**La lección.** `saveState` y `restoreState` son un **par**: cualquier
`navigate` que guarde estado le está dejando algo a cualquier `navigate` que
lo restaure, aunque estén en archivos distintos y escritos con meses de
diferencia.

### 6.2 El buscador no encontraba palabras con tilde

"platano" no encontraba "plátano". **Arreglo:** normalización NFD quitando
diacríticos, aplicada **una vez** al texto buscado y no por producto y por
tecla.

### 6.3 El identificador del pedido no coincidía con el del administrador

**Síntoma.** El cliente veía "Pedido #5" y los números saltaban: 1, 2, 5, 6.

**Causa, y el problema de fondo.** El número salía de un `max()+1` por
cliente, así que al borrar un pedido ese número no se reutilizaba. Pero lo
grave era otra cosa: **Filament muestra el `id`**. El mismo pedido era **#5**
para el cliente y **#13** para el administrador, así que un cliente que
dijera "mi pedido #5" mandaba al admin **al pedido de otra persona**.

**Arreglo.** El cliente ve la **fecha**, que no tiene huecos, no miente y es
como la gente se refiere a un pedido de verdad. El repartidor pasa a ver el
`id` real, el mismo que el administrador: son los dos que necesitan hablar del
mismo pedido entre ellos.

### 6.4 Tras confirmar una entrega, el botón decía "Escanear otro"

No significaba nada: el repartidor acaba de terminar su viaje y no tiene otro
QR delante. **Arreglo:** el botón depende del desenlace, y una entrega
correcta lleva a la billetera, donde se ve el incentivo recién acreditado.

### 6.5 El balance solo se actualizaba arrastrando para refrescar

Cuando el administrador pagaba, el repartidor no se enteraba. **Arreglo:** un
evento por el canal privado que ya estaba conectado.

### 6.6 Las pantallas del cliente no tenían título

**Síntoma.** Las cuatro pestañas empezaban con el contenido pegado a la barra
de estado, sin ninguna cabecera. Parecían estar a medio hacer.

**Lo que lo convierte en defecto y no en gusto:** el **modo repartidor sí
tenía** cabecera con el título de la pestaña desde el principio. Eran dos
mitades de la misma aplicación comportándose distinto.

**Arreglo.** Una cabecera en el `Scaffold` con el nombre de la pestaña activa,
**condicionada a estar en una pestaña**: Checkout y Seguimiento no lo son y ya
traen la suya con flecha de volver, así que sin esa condición saldrían dos
cabeceras apiladas.

### 6.7 Dos mensajes contradictorios a la vez en el Tablero

Salían "no hay viajes disponibles" y "no se pudieron cargar" simultáneamente.
**Arreglo:** los dos textos salen de un `if/else` sobre el mismo campo, así
que son excluyentes por construcción.

---

## 7. Qué enseña todo esto

Tres patrones se repiten, y son más interesantes que los defectos sueltos.

**1. Lo que compila no es lo que funciona.** Cuatro de los defectos más graves
—el modo repartidor inservible, el APK sin permiso de http, el `redirect_uri`
equivocado, el APK sin firmar— **compilaban perfectamente**. Se vieron al
ejecutar, y tres de ellos solo con el APK de entrega en un teléfono real. Es
el argumento de por qué la fase de pruebas en celular físico no era opcional.

**2. Un fallo en silencio es peor que un error.** El patrón más repetido no es
"algo falla", es "algo **no** falla y debería": un `null` que se convierte en
`{}`, un APK sin firmar que termina con éxito, un callback de autorización que
nunca se ejecuta, un índice que nadie echa de menos hasta que hay datos. Por
eso varios arreglos consisten en **hacer que algo falle ruidosamente**.

**3. Arreglar algo obliga a mirar al lado.** El canal `admin.pedidos` se
encontró al documentar el arreglo del canal vecino. El `redirect_uri` se
encontró al registrar la huella en Azure. El permiso de http se encontró al
preparar el APK firmado. Ninguno se buscaba.
