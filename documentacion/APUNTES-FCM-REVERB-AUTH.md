# Apuntes: FCM, Reverb y autenticación

Repaso de las tres conexiones externas de la aplicación, escrito a partir de la
sesión de estudio del 10-nov-2026.

**Cómo usarlos.** Cada bloque tiene tres partes: lo que dijiste con tus propias
palabras, la versión precisa, y el dato del código que lo ancla. Repasa leyendo
solo **tus frases** y reconstruyendo el resto; si lo reconstruyes, lo sabes. Si
no, lee la versión precisa y vuelve a intentarlo mañana.

Para el detalle de implementación, ARQUITECTURA.md. Esto es para **recordar**,
no para consultar.

---

## 1. La frase que lo resume todo

> **"FCM era para las notificaciones y Reverb era para que las pantallas se
> actualicen sin hacer polling."**

Es correcta y es el mejor punto de partida que tienes, porque contiene la
distinción que de verdad importa:

| | FCM | Reverb |
|---|---|---|
| **Para qué** | Avisar **al usuario** | Actualizar **la pantalla** |
| **Funciona con la app cerrada** | Sí | No |
| **Quién mantiene la conexión** | Google (Play Services) | Tu propia app |
| **Qué manda** | Un aviso corto con `pedido_id` y `tipo` | El cambio que acaba de ocurrir |
| **Si falla** | El usuario no se entera hasta que abra la app | La pantalla se queda vieja hasta que refresque |

**La prueba de que son cosas distintas:** con la app abierta llegan **las dos**.
Reverb actualiza la pantalla y además salta la notificación. No es duplicación:
son dos canales con dos trabajos.

---

## 2. FCM — las notificaciones push

### Lo que dijiste

> "Es más óptimo porque es parte de Google y no tendría que mantener un servicio
> vivo."

> "También le dice al cliente dónde y qué es el dato de la notificación, al
> mandarlo a la pantalla correcta."

### La versión precisa

Lo primero es **exactamente correcto**, y conviene saber decirlo con el
mecanismo: Play Services mantiene **una sola conexión** con los servidores de
Google, **compartida por todas las apps del teléfono**. Cuando llega un mensaje
para la tuya, el sistema **despierta tu proceso**.

Por eso no necesitas un servicio vivo. Y por eso un WebSocket propio **no
podría** hacer este trabajo: tendrías que mantener tu proceso despierto, y
Android lo mataría o lo metería en Doze.

Lo segundo también, y es la parte que tú mismo descubriste razonando: el aviso
lleva **dos** datos, no uno.

- `pedido_id` → **cuál** pedido.
- `tipo` → **a qué pantalla** llevar al usuario.

Tu frase al darte cuenta fue: *"si solo estuviera `pedido_id`, solo le diría
cuál pedido es, pero no dónde puede visualizarlo"*. Eso es justo el motivo de
que exista `tipo`.

### Los datos que lo anclan

**Los siete `tipo` y su destino** (`DestinoPush.kt`):

| `tipo` | Destino | Modo |
|---|---|---|
| `pedido_aprobado`, `pedido_en_camino`, `pedido_entregado` | Seguimiento del pedido | Cliente |
| `repartidor_aprobado`, `repartidor_rechazado` | Perfil | Cliente |
| `nuevo_pedido` | Tablero | **Repartidor** |
| `incentivo_acreditado` | Billetera | **Repartidor** |

Los dos últimos **cambian de modo** antes de navegar.

**Quién dibuja la notificación, según dónde esté la app:**

- App **abierta** → la dibuja tu código, en `AgromarketMessagingService.onMessageReceived`.
- App **en segundo plano o cerrada** → la dibuja **el SDK de Firebase**, sin pasar por tu código.

Por eso el backend manda `notification` **y** `data`, no solo `data`: el bloque
`notification` es lo único que el SDK sabe dibujar por su cuenta.

**Dónde sí llega y dónde no** (verificado en el Infinix, las cuatro situaciones):

| Situación | ¿Llega? |
|---|---|
| App en primer plano | Sí (la dibuja tu código) |
| App en segundo plano | Sí (la dibuja el SDK) |
| App **cerrada deslizándola** de recientes | **Sí** — el sistema resucita el proceso |
| **Forzar detención** desde Ajustes | **No**, hasta que el usuario la abra a mano |

La última no es un fallo tuyo: el paquete queda en *stopped state* y Android no
le entrega nada. Es una decisión del sistema operativo.

### Si preguntan por los errores que arreglaste aquí

- **Dos notificaciones de pedidos distintos se pisaban.** Android considera que
  dos `PendingIntent` son el mismo si coinciden `requestCode`, acción y datos —
  y **los extras no cuentan**. Con un `requestCode` fijo, tocar la notificación
  del pedido 8 abría el 13. Arreglado derivando el `requestCode` de
  `"tipo:pedido_id"` y notificando con `notify(tag, id)`.
- **`pedido_id` llegaba con dos tipos distintos** según el camino: `Int` desde
  tu código, `String` desde el SDK (el payload de FCM es un mapa de cadenas).
  Ahora va como `String` por los dos caminos.

---

## 3. Reverb — el tiempo real

### Lo que dijiste

> "El Session consigue mis credenciales y se conecta al Reverb."

> "Se crearía otra conexión en vez de usar la que ya existe."

> "Diferentes mensajes para diferentes usuarios (cliente y repartidor)."

> "Si es a un simple usuario, les 'pasa la página'; si es a los repartidores,
> usa un megáfono."

### La versión precisa

**Quién conecta: `SessionRepository`, no la pantalla.** Y el motivo es el que
tú diste: si cada pantalla conectara, habría varias conexiones en vez de una.
La conexión está atada **a la sesión**, no a lo que el usuario esté mirando:
se abre cuando hay sesión y se cierra cuando no.

**Tu metáfora del megáfono es buena, pero afínala.** No es "uno privado y uno
público": **los dos canales son privados**. La diferencia es a cuánta gente
alcanza cada uno.

| Canal | Quién lo escucha | Qué llega |
|---|---|---|
| `private-usuario.{id}` | **Una sola persona** | `repartidor.aprobado`, `repartidor.rechazado`, `balance.actualizado` |
| `private-repartidores` | **Todos los repartidores aprobados** | `pedido.listo_para_delivery` |

El de `usuario.{id}` es tu "pasar la página"; el de `repartidores` es tu
"megáfono". Lo que **no** cambia entre ellos es que los dos piden autorización.

**La autorización, que es la parte que te costó y es la que más vale.** Tu
pregunta fue: *"¿el canal pasó a ser privado y ahora sí pide autorización?"* —
y es exactamente eso. El prefijo `private-` **es parte del nombre del canal** en
el protocolo de Pusher, no un detalle de la librería. Es lo que hace que el
cliente, antes de suscribirse, pida una firma a `POST /api/broadcasting/auth`.

De ahí se sigue la consecuencia que descubriste: **en un canal público el
callback de autorización nunca se ejecuta**. `repartidores` estaba declarado en
`channels.php` con su comprobación de `estado_repartidor == 'aprobado'`, pero el
evento usaba `Channel()` en vez de `PrivateChannel()`, así que esa comprobación
**no corría nunca**: cualquiera con la clave pública podía escuchar los avisos
de pedido listo.

> **Clave pública vs. secreto.** `REVERB_APP_KEY` es **pública**: viaja en claro
> en el handshake y solo identifica la app. Lo que autoriza de verdad es
> `REVERB_APP_SECRET`, que solo usa el servidor para firmar.

**Qué hace la app al recibir el evento.** No se cree el contenido: lo trata como
un "vuelve a mirar".

- `repartidor.aprobado` / `rechazado` → `refrescarUsuario()`, o sea `GET auth/me`.
  Tu frase: *"para obtener el estado directamente de Laravel"*. Por eso el modo
  repartidor aparece sin que el usuario toque nada.
- `pedido.listo_para_delivery` → el Tablero **recarga desde la API**. El evento
  solo dice que hay algo nuevo, no qué.
- `balance.actualizado` → lleva el balance en el payload, **y el cliente no lo
  usa**: pide `auth/me`. Si lo tomara del evento, Perfil y Billetera podrían
  acabar mostrando cifras distintas.

Una sola fuente de verdad: el servidor.

### Lo que Reverb NO cubre, y por qué sigue habiendo polling

**El cliente no recibe cambios de estado de su pedido por Reverb.** Los seis
eventos de pedido van a `admin.pedidos`, que alimenta el panel de Filament. El
cliente se entera por dos vías distintas:

- La **notificación de FCM** (`pedido_aprobado`, `pedido_en_camino`, `pedido_entregado`).
- El **polling de 10 segundos** (`INTERVALO_REFRESCO`) de la pantalla de Seguimiento.

Tres pantallas preguntan en bucle: **Seguimiento** (cliente), **Tablero** y
**ViajeActual**. El Tablero hace **las dos cosas** —escucha Reverb y además
pregunta—, que es la mezcla que más despista al depurar.

**Se podría sustituir por un evento**, y el patrón ya está escrito:
`PedidoListoParaDelivery` emite en dos canales a la vez, así que bastaría añadir
`new PrivateChannel("usuario.{$this->pedido->cliente_id}")` a los cuatro eventos
que le importan al cliente, y un solo `EventoRealtime.PedidoActualizado(pedidoId)`
en Android, porque la reacción es idéntica en los cuatro casos: recargar.

**DECIDIDO (10-nov-2026): se queda como está.** No porque esté bien, sino
porque **no es lo primero que se rompe**. El orden real de §22 es: (1)
`artisan serve`, que es el servidor de *desarrollo* de PHP y cae con una decena
de concurrentes; (2) cero paginación; (3) **este** polling. Arreglar el tercero
dejando el primero no compra nada. Se arregla en la misma tanda que el
servidor, el día que haya que alojarlo de verdad.

> Y si se quita, la opción correcta no es "eventos en vez de polling" sino
> **eventos + polling a 60 s**: el polling tiene un segundo trabajo que no es
> obvio, que es recuperarse si el WebSocket muere en silencio (cambio de WiFi a
> datos, vuelta de suspensión). Seis veces menos carga, red de seguridad
> intacta.

**Dos cosas que ya lo contienen**, y están en el código a propósito:

- Solo corre **mientras la pantalla está visible** (el `LaunchedEffect` se cancela al salir).
- Seguimiento **para al llegar a un estado final** (`esEstadoFinal`). El prototipo preguntaba para siempre.

### Lo que pasa si Reverb está apagado

Tu respuesta fue correcta: *"no se verían las actualizaciones en tiempo real de
nada, a menos de que se haga la consulta explícitamente o polling"*. La
aplicación **sigue funcionando**; solo deja de actualizarse sola.

Y conviene saber que eso **costó un bug grave**: los eventos son
`ShouldBroadcastNow` (síncronos, en la misma petición) y el `event()` estaba
**dentro** de la transacción, así que un Reverb caído hacía **rollback del
pedido entero**, con su comprobante ya subido. Ahora `App\Support\Eventos`
registra un `Log::warning` y **sigue**. El criterio: *el tiempo real es una
comodidad; un pedido que no se guarda es una venta perdida*.

---

## 4. Autenticación — Microsoft y Sanctum

### Lo que dijiste

> "Dos tokens: el de Microsoft y el de Sanctum. Microsoft una sola vez, Sanctum
> para el resto de mi app."

> "Microsoft lo mandó, así que le pregunta a Microsoft si es verdad, porque el
> cliente no es confiable."

> "Si mi servidor puede verificar una restricción, debería hacerla."

### La versión precisa

**Los dos tokens, y el error que conviene recordar como error.** Al principio
los llamaste *"el token de la organización y el token de mi usuario"*. No es
eso: **los dos son de tu usuario**. Lo que los distingue es **quién los emite y
para qué sirven**.

| | Token de Microsoft | Token de Sanctum |
|---|---|---|
| **Lo emite** | Microsoft (Entra ID) | **Tu** servidor |
| **Sirve para** | Preguntar a Microsoft Graph quién eres | Hablar con **tu** API |
| **Cuántas veces se usa** | **Una** | En **todas** las peticiones |
| **Dónde vive** | Se usa y se descarta | DataStore + `TokenHolder` |

### El orden del login, que es la pregunta que falla más

```
app → Microsoft           MSAL abre el navegador; el usuario se autentica
                          y vuelve un access_token al teléfono

app → tu servidor         POST auth/microsoft, llevando ese token

tu servidor → Microsoft   GET graph.microsoft.com/v1.0/me
                          ¿este token es de verdad, y de quién?

tu servidor               ¿el correo es @uleam.edu.ec? si no, 403

tu servidor → app         token de Sanctum + usuario
```

De ahí en adelante **Microsoft ya no aparece**: todo va con el token de Sanctum.

Dos cosas que se olvidan de este esquema:

1. **Tu servidor no habla con Microsoft antes.** No sabe que alguien intenta
   entrar hasta que le llega el token.
2. **Microsoft *emitió* el token, pero quien lo *mandó* fue la app.** Esa
   distinción es toda la razón de la tercera línea.

### Por qué preguntar a Graph y no leer el token

Hay dos formas de no confiar en el cliente, y las dos son válidas:

| Forma | Qué implica |
|---|---|
| Verificar la firma del JWT | Descargar las claves públicas de Microsoft y comprobar firma, emisor, audiencia y caducidad. Lo haces todo tú. |
| **Preguntar a Graph** (lo elegido) | Una petición HTTP. Si el token es falso o caducado, Microsoft responde 401. |

Más lento —una petición de red por login— pero **no tiene nada que puedas
implementar mal**. Verificar un JWT a mano es donde están los errores clásicos:
no comprobar la audiencia, aceptar `alg: none`, no validar el emisor. Al
preguntar, el que verifica es el que emitió.

### Las dos restricciones

Esto lo formulaste tú y es la respuesta que quieres dar en la defensa:

> **"Si mi servidor puede verificar una restricción, debería hacerla."**

Es el **mismo argumento aplicado dos veces**:

- **El token:** no me creo lo que manda la app → se lo pregunto a Microsoft.
- **El dominio:** no me creo que la app haya filtrado → lo compruebo con un 403.

En los dos casos el razonamiento es idéntico: *el cliente corre en un
dispositivo que no controlo*. Todo lo que la app comprueba, la app puede dejar
de comprobarlo.

**El matiz que no hay que perder:** la comprobación en el cliente **no es
inútil, es otra cosa**. Es experiencia de usuario — avisar antes en vez de
dejar que el servidor rechace. Lo que no puede ser es **la única**.

> Validación en el cliente para que el usuario honesto no se frustre.
> Validación en el servidor para que el deshonesto no entre.

### Al cerrar sesión

Se sueltan **dos cosas**, y por motivos distintos:

| Qué | Por qué |
|---|---|
| El token de Sanctum | `logout` hace `currentAccessToken()->delete()`. El siguiente login crea **uno nuevo**. |
| La cuenta en MSAL | `cerrarSesionMicrosoft()`. Con `account_mode: SINGLE` queda **una** cuenta cacheada. |

**Por qué hay que soltar la cuenta de MSAL**, que es la que razonaste al final:
si alguien entra con una cuenta personal de Hotmail, tu backend la rechaza con
403. Si **no** soltaras la cuenta, MSAL reutilizaría silenciosamente la misma
cuenta rechazada en el siguiente intento, el backend volvería a devolver 403, y
el usuario quedaría en **un bucle sin salida**: nunca le aparece el selector de
cuentas, así que no tiene forma de elegir la correcta.

Y fíjate dónde está el arreglo: **dentro del `catch`**. El propio fallo suelta
la cuenta, así que el siguiente intento sí deja elegir. El error se limpia a sí
mismo.

> Para la defensa: eso no es un bug que arreglaste, es un **callejón sin salida
> que previste**.

---

## 5. Las tres frases que valen tal cual

Si solo te acuerdas de tres cosas de estos apuntes, que sean estas:

1. **"FCM avisa al usuario; Reverb actualiza la pantalla."**
   Con la app abierta llegan las dos, y no es duplicación.

2. **"Si mi servidor puede verificar una restricción, debería hacerla."**
   Validación en el cliente para el honesto, en el servidor para el deshonesto.

3. **"El evento solo dice 'vuelve a mirar'."**
   Ni el Tablero ni el balance se creen el payload: preguntan al servidor, para
   que haya una sola fuente de verdad.

---

## 6. Las cuatro cosas que conviene recordar como errores

Son útiles precisamente porque te costaron, y porque un tribunal valora más una
equivocación entendida que una respuesta perfecta.

| Lo que creías | Lo correcto |
|---|---|
| "El token de la organización y el de mi usuario" | Los dos son de tu usuario; lo que cambia es **quién los emite** |
| "Microsoft mandó el token" | Microsoft lo **emitió**; lo **mandó** la app, y por eso se verifica |
| "Un canal público y uno privado" | **Los dos son privados**; cambia a cuánta gente alcanzan |
| "Un canal público con autorización declarada está protegido" | En un canal público **el callback nunca se ejecuta** |

---

## Lo que queda por repasar

- **Los cuatro estados de sesión**, y por qué existe `PerfilIncompleto`.
- **Cómo sale el evento del servidor**: `Eventos.php`, los eventos síncronos y
  el rollback que provocaba un Reverb apagado (mencionado arriba, sin el
  detalle).
