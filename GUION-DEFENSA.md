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

### P1. ¿Por qué un cliente Android nativo?

**Respuesta corta.** Era el objetivo del trabajo desde el principio: construir
el cliente móvil con el stack nativo de Android —Kotlin, Jetpack Compose,
Hilt, MVVM— y demostrar el dominio de esa plataforma.

**Si insisten en el "¿y por qué no multiplataforma?".** Porque la migración
dio ventajas concretas y medibles en esta aplicación, no en abstracto:

| Lo nativo permitió | Resultado |
|---|---|
| `WorkManager` | La cola del escáner reintenta **con la app cerrada**. El prototipo solo reintentaba al volver a abrir la pantalla |
| ML Kit empaquetado | El escáner funciona **sin Play Services y sin internet** |
| Cliente Pusher nativo | El tiempo real **funciona**; en el prototipo nunca llegó a funcionar |
| Control del *build* | R8, firma propia, configuración de seguridad de red por variante |

### P2. ¿Entonces para qué hiciste primero la versión en Expo?

**Esta es la pregunta importante, y la respuesta es simple: fue el
prototipo.**

**Respuesta corta.** El Expo sirvió para validar el flujo de negocio con
usuarios reales antes de invertir en la versión definitiva. Cuando empezó la
migración, ya no había que adivinar qué tenía que hacer la aplicación: había
una implementación funcionando de la que copiar **el comportamiento**, no el
código.

**El dato que lo cierra.** La migración destapó **cinco defectos que el
prototipo llevaba meses escondiendo**:

- El tiempo real **nunca funcionó**: escuchaba un evento llamado
  `pedido.listo`, y el que el servidor emite se llama
  `pedido.listo_para_delivery`.
- El QR de un pedido de **retiro** daba 403 siempre, porque nadie acepta el
  viaje y el servidor exige que quien escanea sea el repartidor asignado.
- El pin del mapa **se descuadraba al hacer zoom**, porque la transformación
  no se dividía por la escala.
- La cola del escáner solo reintentaba **al abrir la pantalla**.
- El token de notificaciones se rechazaba en silencio y el error se tragaba
  con un `console.warn`.

> **No digas "me equivoqué empezando por Expo".** Invita a preguntar qué más.
> Di que el prototipo cumplió su función —reducir el riesgo de requisitos— y
> que la reescritura además encontró lo que escondía.

### P3. ¿Y iOS?

**Respuesta corta.** Está fuera del alcance de este trabajo. Y si se aborda,
es una aplicación aparte: el cliente Android es la implementación de
referencia, con el comportamiento ya validado.

**Si preguntan por qué Android primero.** Por tres motivos prácticos: la App
Store revisa manualmente y es más estricta con permisos y librerías, exige
cuenta de desarrollador de pago y un equipo Apple para compilar, y el público
objetivo —la comunidad universitaria— es mayoritariamente Android.

> **Comprueba el dato del parque de dispositivos en Ecuador antes de citarlo.**
> No lo des por sabido: si das un porcentaje, que sea de una fuente que puedas
> nombrar.

---

## 2. Decisiones de arquitectura

### P4. ¿Por qué el login es solo con Microsoft?

**Respuesta corta.** Porque toda la comunidad universitaria ya tiene cuenta
institucional, y delegar la identidad en Azure limita la aplicación a gente de
la ULEAM sin tener que gestionar contraseñas.

**Lo que demuestra que no es ingenuo.** El control real **no** está en
Microsoft, está en el servidor: `AuthController` comprueba el dominio del
correo y devuelve **403** si no es institucional. Y la comparación es del
dominio completo, no un `str_ends_with`, que dejaría pasar
`atacante@uleam.edu.ec.otrodominio.com`.

### P5. ¿Por qué la aplicación está registrada en tu Azure personal y no en el de la universidad?

**Respuesta corta.** Porque el emprendimiento **no tiene afiliación oficial**
con la ULEAM, así que no hay acceso al directorio institucional. No hace falta:
el único permiso que pide la aplicación es `User.Read`, que cada usuario
consiente por sí mismo.

**El matiz que conviene adelantar tú.** Son dos cosas distintas: dónde se
**administra** la aplicación (directorio personal) y dónde **inician sesión**
los usuarios (el inquilino de la ULEAM, verificado contra el endpoint público
de Microsoft). Y el control de que el correo sea institucional lo hace el
servidor, que sí es propio.

### P6. ¿Por qué no está el pago con tarjeta?

**Respuesta corta.** Porque **no llegó a acordarse**. El pago con tarjeta se
exploró en el prototipo, pero el tutor y los dueños del local no coincidieron
en si entraba, así que **nunca formó parte del alcance comprometido**. Lo
acordado es el pago por transferencia con comprobante, y eso es lo que está
implementado y probado de punta a punta.

**El matiz que lo cierra.** No es una funcionalidad a medias: es un requisito
que no se cerró. El sistema quedó **preparado para cuando se cierre** —los
estados existen en la base de datos y el lado del servidor está escrito—, pero
no se implementó en el cliente porque implementar un requisito sin acordar es
peor que no implementarlo.

**No digas "está al final de la cola" ni "no me dio tiempo".** Las dos frases
convierten una decisión en un retraso. Es un límite de alcance, y los límites
de alcance se declaran, no se piden perdón por ellos.

> Si preguntan por qué se dejó el hueco en vez de quitarlo entero: porque el
> prototipo ya había creado pedidos con esos estados, y el cliente tiene que
> poder leerlos sin romperse aunque nunca los genere.

### P7. ¿Por qué MVVM, Compose, Hilt?

**Respuesta corta.** Es el stack que recomienda Google hoy, y cada pieza
resuelve algo concreto aquí: Compose para una interfaz declarativa como la de
React, que ya conocía; `StateFlow` para que el estado sobreviva a los giros de
pantalla; Hilt para no construir a mano la cadena de red, sesión y
repositorios.

**Un ejemplo que lo aterriza.** El balance del repartidor **se deriva de la
sesión**, no se guarda aparte. Por eso el Perfil y la Billetera no pueden
mostrar números distintos: es imposible por construcción, no por disciplina.

---

## 3. Seguridad

### P8. ¿Qué medidas de seguridad tiene?

**Respuesta corta.** Token Bearer con expiración de sesión manejada, el
dominio institucional validado **en el servidor**, los canales de tiempo real
privados y autorizados uno a uno, el tráfico sin cifrar permitido **solo**
contra el servidor de desarrollo, y los secretos fuera del repositorio.

**Lo que conviene decir sin que lo pregunten.** El almacén de claves de firma
vive **fuera** del repositorio, porque `.gitignore` no cubre `*.jks` y un
descuido ahí no se arregla borrando el archivo: queda en el historial.

### P9. ¿Encontraste vulnerabilidades?

**Esta pregunta te conviene.** Respóndela a fondo.

**Respuesta corta.** Dos, las dos del mismo tipo y en canales vecinos: un
canal de tiempo real declarado como privado en la configuración pero emitido
como público. En el protocolo de Pusher **los canales públicos no se
autorizan**, así que el control de acceso que estaba escrito **nunca llegaba a
ejecutarse**.

El segundo era peor: el mensaje incluía el **nombre completo del cliente**.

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

**Respuesta corta.** 27, catalogados con su causa y su verificación. Y el dato
que más dice de ellos: **solo 4 de 27 los habría encontrado el compilador**.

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
desarrollo, y cerrar el sondeo sustituyéndolo por los eventos de tiempo real,
que ya funcionan.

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
cambió donde la migración lo exigía: el envío de notificaciones pasó de Expo
Push a FCM, y se corrigieron los defectos que la migración destapó.

---

## 7. Los números que conviene llevar memorizados

| Dato | Valor |
|---|---|
| Archivos Kotlin / líneas | 78 / 6.726 |
| Casos de prueba en teléfono físico | 13, todos superados |
| Problemas encontrados y resueltos | 27 |
| De esos, detectables al compilar | **4** |
| Migraciones de base de datos | 22 |
| Canales de tiempo real cerrados por seguridad | 2 |
| Reglas de R8 propias que hicieron falta | 5 `-dontwarn`, ninguna más |

**El número que más trabaja por ti es el "4 de 27".** Justifica por sí solo
toda la fase de pruebas en hardware real.

---

## Dónde está cada cosa

| Documento | Qué contiene |
|---|---|
| `ARQUITECTURA.md` | Cómo funciona el código, por capas. §21.1 decisiones, §21.2 deuda, §22 escalabilidad |
| `PROBLEMAS.md` | Los 27 defectos, con causa y verificación |
| `PRUEBAS.md` | El plan de pruebas y sus resultados |
| `README.md` | Puesta en marcha y seguridad pendiente |
