# Guion de defensa

Las preguntas que es razonable esperar, con una respuesta corta para decir en
voz alta y el dato que la respalda por si insisten.

**Tres reglas al usarlo:**

1. **Responde corto primero.** Una o dos frases. Si quieren más, preguntan.
   Una respuesta larga suena a que estás justificándote.
2. **Ten el dato detrás, no delante.** "Está en la documentación" no vale;
   "lo probé en un teléfono y quedó esto" sí.
3. **Lo que no sepas, dilo.** Está todo escrito: si algo no se hizo, está
   anotado como pendiente con su motivo. Eso es más fuerte que improvisar.

---

## 1. La premisa

### P1. ¿Qué es exactamente lo que presentas?

**Respuesta corta.** Un cliente móvil Android nativo que digitaliza el canal
de pedidos de un emprendimiento universitario que hoy funciona por WhatsApp,
con su panel de administración y su backend. El ciclo completo: catálogo,
pedido con comprobante de transferencia, validación, entrega verificada por
código QR e incentivo al repartidor.

**Lo que lo delimita.** El objeto del trabajo es **el cliente Android**. El
servidor ya existía y solo se tocó donde el cliente lo exigía.

### P1b. ¿Hasta dónde llega el reparto?

**Respuesta corta.** **Solo dentro del campus.** El cliente es alguien que está
en la universidad, el repartidor es otro estudiante que se desplaza **a pie**, y
la entrega ocurre en un punto del campus que el propio cliente marca sobre el
mapa.

**Por qué conviene decirlo pronto.** Esa frontera explica media docena de
decisiones que, sin ella, parecen carencias:

| Decisión | Lo que la justifica |
|---|---|
| Un **pin sobre el plano del campus**, no una dirección postal | **Google Maps no tiene bien cartografiado el interior del campus**: los bloques, las facultades y los puntos de encuentro no aparecen o están mal situados, así que marcar ahí no sirve para encontrarse. Un plano propio del campus sí los muestra. Y dentro del recinto tampoco hay calles ni numeración: «frente al bloque 3» no es una dirección, un punto en el plano sí |
| **Sin navegación por ruta** | Por lo anterior, no habría sobre qué trazarla; y las distancias son de minutos andando, así que una ruta no aporta nada y añadiría una dependencia externa con su clave de API |
| **Costo de entrega fijo**, no por distancia | Todos los trayectos son equivalentes |
| Un **incentivo de centavos**, no una tarifa | No es un empleo, es un estímulo entre pares |
| **Sin seguimiento de la posición del repartidor** | Recorridos cortos; rastrear a una persona para ahorrar dos minutos no compensa el coste de privacidad |

**La objeción que hay que esperar**, y conviene responderla antes de que la
hagan: *«entonces esto no sirve fuera de la universidad»*. La respuesta honesta
es que **el plano del campus y la lista de facultades son lo único específico**;
el resto del sistema —catálogo, pedidos, validación del pago, entrega
verificada por QR, incentivos— no depende del lugar. Sustituir el plano por un
mapa con direcciones es cambiar una pantalla, no el modelo.

**Lo que NO hay que decir.** Que se diseñó así «porque era más fácil». Se
diseñó así porque el problema es ese: el emprendimiento vende dentro de la
universidad y sus clientes están dentro de la universidad.

**Para el Capítulo IV.** Lo de Google Maps es una afirmación comprobable, y una
afirmación comprobable se demuestra, no se cuenta. Una ilustración a dos
columnas —el campus en Google Maps frente al plano propio con un pin puesto—
justifica la decisión en un golpe de vista y responde la pregunta antes de que
la hagan.

### P2. ¿Por qué nativo y no multiplataforma?

**Respuesta corta.** Era el objetivo del trabajo: construir el cliente con el
stack nativo —Kotlin, Jetpack Compose, Hilt, MVVM— y demostrar el dominio de
esa plataforma.

**Si insisten, el argumento no es ideológico sino medible.** Lo nativo dio
ventajas concretas **en esta aplicación**:

| Lo nativo permitió | Resultado |
|---|---|
| `WorkManager` | La cola del escáner reintenta **con la aplicación cerrada**, no solo al abrir la pantalla |
| ML Kit empaquetado | El escáner funciona **sin Play Services y sin internet**, que es lo normal en un campus |
| Cliente Pusher nativo | Tiempo real con canales privados autorizados uno a uno |
| Control del *build* | R8, firma propia y configuración de seguridad de red por variante |

> **No menciones el prototipo si no preguntan.** No es un entregable de este
> trabajo; es trabajo personal previo. Aparece de pasada en `PROBLEMAS.md`
> —cinco defectos salieron de compararlo— así que **no digas que no está
> documentado**. Si sale el tema, P3.

### P3. ¿Habías hecho algo antes de esto?

**Solo si lo preguntan.** Respuesta corta: sí, una versión exploratoria propia
que sirvió para entender el flujo del negocio. No forma parte del trabajo ni
se documentó; **lo que se presenta es la aplicación nativa**.

**Si tiran del hilo**, el dato interesante es que construir la versión
definitiva **sacó a la luz defectos que aquella exploración escondía**: el
tiempo real escuchaba un nombre de evento que el servidor no emite, el código
QR de los pedidos de retiro devolvía 403 siempre, y el punto del mapa se
descuadraba al hacer zoom. Son hallazgos del trabajo presentado.

> **No digas "me equivoqué".** Y no conviertas esto en el tema: una pregunta
> de contexto no es una pregunta de fondo.

### P4. ¿Y iOS?

**Respuesta corta.** Fuera del alcance. Si se aborda algún día es una
aplicación aparte, y el cliente Android queda como implementación de
referencia, con el comportamiento ya validado.

**Si preguntan por qué Android.** Por tres motivos prácticos: la App Store
revisa manualmente y es más estricta con permisos y librerías, exige cuenta de
desarrollador de pago y un equipo Apple para compilar, y el público
objetivo —la comunidad universitaria— es mayoritariamente Android.

> **Comprueba el dato del parque de dispositivos en Ecuador antes de citarlo.**
> Si das un porcentaje, que sea de una fuente que puedas nombrar.

---

## 2. Decisiones de arquitectura

### P5. ¿Por qué el login es solo con Microsoft?

**Respuesta corta.** Porque toda la comunidad universitaria ya tiene cuenta
institucional, y delegar la identidad en Azure limita la aplicación a gente de
la ULEAM sin tener que gestionar contraseñas.

**Lo que demuestra que no es ingenuo.** El control real **no** está en
Microsoft, está en el servidor: `AuthController` comprueba el dominio del
correo y devuelve **403** si no es institucional. Y la comparación es del
dominio completo, no un `str_ends_with`, que dejaría pasar
`atacante@uleam.edu.ec.otrodominio.com`.

### P6. ¿Por qué la aplicación está registrada en tu Azure personal y no en el de la universidad?

**Respuesta corta.** Porque el emprendimiento **no tiene afiliación oficial**
con la ULEAM, así que no hay acceso al directorio institucional. No hace falta:
el único permiso que pide la aplicación es `User.Read`, que cada usuario
consiente por sí mismo.

**El matiz que conviene adelantar tú.** Son dos cosas distintas: dónde se
**administra** la aplicación (directorio personal) y dónde **inician sesión**
los usuarios (el inquilino de la ULEAM). Y los dos controles los hace el
**servidor**, que sí es propio: comprueba contra Microsoft que el token venga
del inquilino de la ULEAM, y además que el correo sea de un dominio
institucional.

**Si preguntan por qué las dos cosas**, ahí hay una respuesta que luce: el
dominio del correo **solo** no basta, porque el correo de un directorio de
Entra ID es mutable y lo escribe el administrador de esa organización, así que
otra organización podría poner un correo de la ULEAM en una cuenta suya. Es un
ataque conocido —**nOAuth**— y por eso el ancla de identidad es el inquilino,
que no se puede falsificar desde fuera.

### P7. ¿Por qué MVVM, Compose, Hilt?

**Respuesta corta.** Es el stack que recomienda Google hoy, y cada pieza
resuelve algo concreto aquí: Compose para una interfaz declarativa como la de
React, que ya conocía; `StateFlow` para que el estado sobreviva a los giros de
pantalla; Hilt para no construir a mano la cadena de red, sesión y
repositorios.

**Un ejemplo que lo aterriza.** El balance del repartidor **se deriva de la
sesión**, no se guarda aparte. Por eso el Perfil y la Billetera no pueden
mostrar números distintos: es imposible por construcción, no por disciplina.

### P7b. ¿Me explica su base de datos?

**Lo primero, para no entrar en pánico.** El diccionario de datos del Anexo 1
es material de **consulta**, no de memorización. Un tribunal no pregunta qué
hace `email_verified_at`. Pregunta por el diseño, y eso son ocho frases.

**Las ocho tablas, una línea cada una:**

| Tabla | Para qué existe |
|---|---|
| `usuarios` | Quién usa la aplicación: clientes y repartidores. Son el mismo tipo de usuario; lo que cambia es `estado_repartidor`. |
| `users` | Las cuentas del panel de administración. Es otra tabla y otro mecanismo de acceso. |
| `categorias` | Agrupa los productos para el filtro del catálogo. |
| `productos` | Lo que se vende, con precio y existencias. |
| `pedidos` | El centro del modelo: quién pide, quién entrega, en qué estado está y dónde se entrega. |
| `detalle_pedido` | Las líneas de cada pedido: qué producto y cuántas unidades. |
| `liquidaciones` | Los pagos de incentivos al repartidor. |
| `configuraciones` | Los valores que el administrador cambia sin tocar el programa: cuenta bancaria, costo de envío, incentivo. |

**Las cinco preguntas que de verdad pueden hacerte, con la respuesta:**

1. **¿Por qué dos tablas de usuarios?** Porque son dos sistemas de acceso
   distintos: el panel entra por sesión de navegador y la aplicación por token.
   Mezclarlos obligaría a que un administrador tuviera cédula y facultad, que
   no tiene sentido.

2. **¿Por qué la cédula admite nulos?** Porque el inicio de sesión
   institucional no la entrega: Microsoft devuelve nombre, correo e
   identificador. Se pide en un segundo paso, y hasta que el usuario la
   complete no puede hacer pedidos. Esa regla se comprueba **en el servidor**,
   no solo en la aplicación (Anexo 3, apartado 3.2.4).

3. **¿Por qué `detalle_pedido` guarda el precio si ya está en `productos`?**
   Porque el precio del producto cambia y el del pedido no puede cambiar
   después. Se copia en el momento de la compra para que un pedido de hace un
   mes siga valiendo lo que valía.

4. **¿Por qué `pedidos` tiene tantos campos que admiten nulos?** Porque un
   pedido pasa por etapas: no tiene repartidor hasta que alguien lo acepta, no
   tiene código de entrega hasta que el administrador lo aprueba, y no tiene
   punto en el plano si es de retiro. El nulo significa «todavía no» o «no
   aplica», no «falta un dato».

5. **¿Por qué declaró índices a mano?** Porque PostgreSQL, a diferencia de
   otros gestores, no crea automáticamente el índice de una clave foránea, y
   el framework tampoco. Son ocho, y cada uno está atado a una consulta
   concreta de la aplicación (Anexo 1, última tabla).

**Lo que NO hay que decir.** Que hay columnas sin usar. Las hay —tres de una
pasarela de pago descartada—, pero están explicadas en el Anexo 1 y
mencionarlas sin que pregunten abre un tema que no suma. Si preguntan: se
mantienen porque quitarlas exige una migración y no estorban.

---

## 3. Seguridad

### P8. ¿Qué medidas de seguridad tiene?

**Respuesta corta.** Token Bearer de Sanctum, el dominio institucional
validado **en el servidor**, autorización por rol también en el servidor y no
solo en la interfaz, los canales de tiempo real privados y autorizados uno a
uno, el tráfico sin cifrar permitido **solo** contra el host de desarrollo, y
los secretos fuera del repositorio.

**El ejemplo concreto**, que vale más que la lista: las rutas del repartidor
exigen `estado_repartidor == 'aprobado'` **en un middleware del servidor**,
no solo en la aplicación. Antes esa comprobación vivía únicamente en el
cliente, y eso no protege nada: el cliente es justo la pieza que el atacante
controla. Está puesto en el **grupo** de rutas, de modo que una ruta nueva
nace protegida en lugar de depender de que alguien recuerde copiar la condición.

**NO digas** que los tokens caducan. No caducan:
`config/sanctum.php` tiene `'expiration' => null`, que es el valor por defecto
de Laravel. Lo que sí está manejado es el **401**: el interceptor lo convierte
en un evento de sesión expirada y la aplicación vuelve a `SinSesion` limpiando
token, carrito y token de notificaciones. Si te preguntan por la caducidad, la
respuesta honesta es que es una de las tareas de despliegue del Capítulo VI,
junto con limitar los intentos de `auth/login`.

**Lo que conviene decir sin que lo pregunten.** El almacén de claves de firma
vive **fuera** del repositorio, porque `.gitignore` no cubre `*.jks` y un
descuido ahí no se arregla borrando el archivo: queda en el historial.

### P9. ¿Encontraste vulnerabilidades?

**Esta pregunta te conviene.** Respóndela a fondo.

**Respuesta corta.** Tres, y la más clara de contar es esta: **cualquier
repartidor aprobado podía leer el hash de contraseña de otros usuarios**. El
pedido se le enviaba con los datos del cliente adjuntos y el modelo no ocultaba
ninguna columna, así que en la respuesta viajaban también la contraseña cifrada,
el identificador del dispositivo y el de la cuenta de Microsoft.

**La lección que lleva dentro**, y es la que conviene decir en voz alta: *que la
interfaz no muestre un dato no significa que no se envíe*. La aplicación no los
pintaba en ninguna pantalla; estaban igualmente en la respuesta, y cualquiera
con un proxy los habría visto. La protección tiene que estar en el servidor.

**Las otras dos** son del mismo tipo entre sí, en canales vecinos: un canal de
tiempo real declarado como privado en la configuración pero emitido como
público. En el protocolo de Pusher **los canales públicos no se autorizan**, así
que el control de acceso que estaba escrito **nunca llegaba a ejecutarse**. El
segundo, además, incluía el **nombre completo del cliente** en el mensaje.

**El remate.** Al cerrar el segundo aparecieron dos cosas más: el control de
acceso pedía el modelo de usuario equivocado —no habría autorizado ni al
administrador real— y **nadie estaba escuchando ese canal**, porque el panel
nunca llegó a conectar su cliente de tiempo real.

> La lección que puedes ofrecer: **una comprobación de seguridad que nunca se
> ejecuta es peor que no tenerla**, porque parece que estás protegido.

---

## 4. Calidad y pruebas

### P10. ¿Cómo validaste que funciona?

**Respuesta corta.** Con 13 casos de prueba ejecutados en un teléfono físico
contra el servidor real, no en emulador, y luego repetidos con el APK firmado
y minificado, que es el que se entrega.

**Por qué en hardware real y no en emulador.** Porque el emulador no sirve
para la mitad: el WebSocket no conecta desde ahí por un problema de IPv6 del
propio emulador. Eso se diagnosticó y está documentado, y permitió afirmar que
**no era un fallo de la aplicación**.

### P11. ¿Qué problemas encontraste?

**Respuesta corta.** 30, catalogados con su causa y su verificación. Y el dato
que más dice de ellos: **solo 4 de 30 los habría encontrado el compilador**.

**Los tres patrones**, que valen más que la lista:

1. **Lo que compila no es lo que funciona.** Los cuatro defectos más graves
   compilaban perfectamente; tres solo aparecieron con el APK de entrega
   instalado en un teléfono.
2. **Un fallo en silencio es peor que un error.** El patrón más repetido no es
   "algo falla", es "algo **no** falla y debería": un `null` que el framework
   convierte en objeto vacío, un APK sin firmar que termina con éxito, un
   control de acceso que nunca se ejecuta.
3. **Arreglar algo obliga a mirar al lado.** El segundo canal público apareció
   documentando el arreglo del primero.

**Si piden el ejemplo concreto**, usa este: el servidor respondía
`response()->json(null)` cuando el repartidor no tenía viaje. Laravel
convierte ese `null` en `{}`, el cliente lo leía como un pedido real y
concluía que **sí** había viaje. **El modo repartidor entero era inservible**,
y hacían falta tres condiciones a la vez para verlo.

---

## 5. Escalabilidad

### P12. ¿Esto aguanta si crece?

**Respuesta corta.** Para lo que es —el canal de pedidos de un emprendimiento
universitario— está sobrado. Para cientos de usuarios concurrentes, no, y
está medido qué se rompe primero.

**Lo que rompe, por orden:** el servidor web, que hoy es el de desarrollo de
PHP; el sondeo cada 10 segundos de tres pantallas, que multiplica la carga por
el número de usuarios; y la ausencia de paginación, que hace crecer la
respuesta sin límite.

> **No te defiendas de esta pregunta, adelántala.** Que las limitaciones estén
> medidas y escritas es distinto de que no existan, y es lo que separa un
> trabajo terminado de uno abandonado.

### P13. ¿Está listo para producción?

**Respuesta corta.** El cliente sí; el despliegue del servidor no, y está
identificado lo que falta: php-fpm con nginx en lugar del servidor de
desarrollo, y espaciar el sondeo apoyándose en los eventos de tiempo real, que
ya funcionan.

**Cuidado con cómo lo dices**, porque la respuesta fácil es la peor. No es
«sustituir el sondeo por eventos»: el sondeo tiene un segundo trabajo que el
WebSocket no hace, que es **recuperar cuando la conexión muere en silencio** —
no se desconecta, simplemente deja de traer cosas. Lo correcto es **eventos más
sondeo a 60 segundos**, que divide esa carga entre seis sin quedarse sin red de
seguridad. Está decidido así y escrito en `APUNTES-FCM-REVERB-AUTH.md`.

---

## 6. Las incómodas

### P14. ¿Qué harías distinto?

**Respuesta honesta y preparada.** Probar en hardware real **mucho antes**.
Tres de los cuatro defectos bloqueantes solo aparecieron al instalar el APK de
entrega en un teléfono; si esa fase hubiera empezado antes, se habrían
encontrado semanas antes y con menos código encima.

### P15. ¿Esto escala a otro emprendimiento, o solo sirve para este?

**Respuesta corta.** El modelo —catálogo, pedido con comprobante, aprobación,
entrega validada por QR, incentivo— no tiene nada específico de este negocio.
Lo específico es la lista de facultades y el mapa del campus, que están
aislados en dos archivos.

### P16. ¿Por qué el backend apenas cambió?

**Respuesta corta.** Porque el objetivo era el cliente. El servidor solo
cambió donde el cliente nuevo lo exigía: el envío de notificaciones pasó a
FCM, y se corrigieron los defectos que el desarrollo destapó.

---

## 7. Los números que conviene llevar memorizados

| Dato | Valor |
|---|---|
| Archivos Kotlin / líneas | 79 / 7.442 |
| Casos de prueba en teléfono físico | 13, todos superados |
| Problemas encontrados y resueltos | 30 |
| De esos, detectables al compilar | **4** |
| Migraciones de base de datos | 23 |
| Hallazgos de seguridad corregidos | 5 |
| Reglas de R8 propias que hicieron falta | 5 `-dontwarn`, ninguna más |

**El número que más trabaja por ti es el "4 de 30".** Justifica por sí solo
toda la fase de pruebas en hardware real.

---

## Dónde está cada cosa

| Documento | Qué contiene |
|---|---|
| `ARQUITECTURA.md` | Cómo funciona el código, por capas. §21.1 decisiones, §21.2 deuda, §22 escalabilidad |
| `PROBLEMAS.md` | Los 30 defectos, con causa y verificación |
| `PRUEBAS.md` | El plan de pruebas y sus resultados |
| `README.md` | Puesta en marcha y seguridad pendiente |
