<?php

namespace App\Http\Controllers\Api;

use App\Http\Controllers\Controller;
use App\Models\Pedido;
use App\Models\Producto;
use App\Models\Usuario;
use Illuminate\Http\JsonResponse;
use Symfony\Component\HttpFoundation\Response;
use Illuminate\Http\Request;
use Illuminate\Support\Facades\DB;
use Illuminate\Support\Facades\Storage;
use Illuminate\Validation\ValidationException;
use App\Services\FcmPushService;
use App\Events\BalanceActualizado;
use App\Events\PedidoCreado;
use App\Events\PedidoAceptadoRepartidor;
use App\Events\PedidoEntregado;
use App\Support\Eventos;

class PedidoController extends Controller
{
    public function index(Request $request): JsonResponse
    {
        $pedidos = Pedido::with(['detalles.producto'])
            ->where('cliente_id', $request->user()->id)
            ->orderBy('created_at', 'desc')
            ->get();

        return response()->json($pedidos);
    }

    public function store(Request $request): JsonResponse
    {
        // Un usuario que entro con Microsoft puede tener cedula null: Graph
        // solo nos da nombre, correo e id, asi que la cedula se pide despues
        // en completar-perfil. Mientras falte, la app lo retiene en el estado
        // PerfilIncompleto y el NavHost del cliente ni se construye, o sea que
        // por la interfaz es imposible llegar aqui.
        //
        // Se comprueba igual porque eso es una garantia del CLIENTE, y el
        // cliente no es confiable: con el token de Sanctum ya emitido, un
        // POST directo crearia el pedido y el administrador se quedaria con
        // una venta que no puede atribuir a nadie.
        //
        // Va ANTES del validate a proposito: mas abajo el comprobante se
        // guarda en disco, y rechazar despues dejaria el archivo huerfano.
        if (! $request->user()->cedula) {
            return response()->json([
                'message' => 'Completa tu perfil antes de hacer un pedido.',
            ], 403);
        }

        $request->validate([
            'metodo_entrega'       => 'required|in:retiro,delivery',
            'items'                => 'required|array|min:1',
            'items.*.producto_id'  => 'required|integer|exists:productos,id',
            'items.*.cantidad'     => 'required|integer|min:1',
            'comprobante'          => 'required|file|mimes:jpg,jpeg,png,pdf|max:20480',
            // Obligatorios SOLO en delivery: en retiro no hay a donde ir.
            // Es el control de verdad; la app tambien los exige, pero eso solo
            // evita el viaje de ida y vuelta y se puede saltar con Postman.
            // Los pines son porcentajes de la imagen del mapa, de ahi el 0-100.
            'punto_encuentro'      => 'required_if:metodo_entrega,delivery|string|max:500',
            'pin_x'                => 'required_if:metodo_entrega,delivery|numeric|between:0,100',
            'pin_y'                => 'required_if:metodo_entrega,delivery|numeric|between:0,100',
        ]);

        // Subir comprobante. OJO AL ORDEN: esto escribe en DISCO y la
        // transaccion viene despues, asi que un rollback (el caso real es
        // falta de stock) borraria la fila pero NO el archivo, que se
        // quedaria para siempre sin que nadie lo referencie.
        //
        // Meter la escritura DENTRO de la transaccion no arreglaria nada:
        // DB::transaction revierte filas, no ficheros. El sistema de
        // archivos no es transaccional, asi que hay que limpiar a mano.
        $path = $request->file('comprobante')->store('comprobantes', 'public');

        try {
            $pedido = DB::transaction(function () use ($request, $path) {
                // Se bloquea la fila del cliente ANTES de calcular su número de
                // orden. numero_orden_cliente sale de un max()+1, así que dos
                // pedidos simultáneos del mismo cliente leerían el mismo máximo y
                // se llevarían el mismo número. No se puede bloquear con
                // lockForUpdate sobre el propio max(): PostgreSQL no admite
                // FOR UPDATE junto a una función de agregado. Bloquear al cliente
                // serializa solo sus pedidos y no estorba a los demás.
                Usuario::where('id', $request->user()->id)->lockForUpdate()->first();

                // Calcular total
                $total = 0;
                $items = [];

                foreach ($request->items as $indice => $item) {
                    $producto = Producto::findOrFail($item['producto_id']);

                    if ($producto->stock < $item['cantidad']) {
                        // ValidationException y no \Exception: con la excepción
                        // genérica esto salía como 500, o sea "el servidor falló",
                        // cuando lo que pasó es que el cliente pidió más de lo que
                        // hay. El 422 además viaja con la forma que el móvil ya
                        // entiende ({message, errors:{campo:[msgs]}}), y la clave
                        // dice QUÉ ítem del carrito sobra.
                        throw ValidationException::withMessages([
                            "items.{$indice}.cantidad" => "Solo quedan {$producto->stock} de {$producto->nombre}.",
                        ]);
                    }

                    $subtotal = $producto->precio * $item['cantidad'];
                    $total += $subtotal;

                    $items[] = [
                        'producto'         => $producto,
                        'cantidad'         => $item['cantidad'],
                        'precio_unitario'  => $producto->precio,
                        'subtotal'         => $subtotal,
                    ];
                }

                // Agregar costo de delivery si aplica
                if ($request->metodo_entrega === 'delivery') {
                    $costoDelivery = (float) \App\Models\Configuracion::get('costo_delivery', 0.30);
                    $total += $costoDelivery;
                }

                // Crear pedido
                $pedido = Pedido::create([
                    'cliente_id'           => $request->user()->id,
                    'total'                => $total,
                    'metodo_entrega'       => $request->metodo_entrega,
                    'estado'               => 'pendiente_validacion',
                    'comprobante_pago_url' => $path,
                    'punto_encuentro'      => $request->punto_encuentro,
                    'pin_x'                => $request->pin_x,
                    'pin_y'                => $request->pin_y,
                    'numero_orden_cliente' => Pedido::where('cliente_id', $request->user()->id)->max('numero_orden_cliente') + 1,
                ]);

                // Crear detalles
                foreach ($items as $item) {
                    $pedido->detalles()->create([
                        'producto_id'     => $item['producto']->id,
                        'cantidad'        => $item['cantidad'],
                        'precio_unitario' => $item['precio_unitario'],
                        'subtotal'        => $item['subtotal'],
                    ]);
                }

                // Disparar evento para badges admin en tiempo real
                Eventos::emitir(new PedidoCreado($pedido));

                return $pedido;
            });
        } catch (\Throwable $e) {
            // Solo se limpia la basura: el error sigue subiendo, porque el
            // cliente tiene que enterarse de que su pedido no se creo.
            Storage::disk('public')->delete($path);

            throw $e;
        }

        return response()->json([
            'message' => 'Pedido creado correctamente.',
            'pedido'  => $pedido->load('detalles.producto'),
        ], 201);
    }

    public function show(Request $request, Pedido $pedido): JsonResponse
    {
        if ($pedido->cliente_id !== $request->user()->id) {
            return response()->json(['message' => 'No autorizado.'], 403);
        }

        return response()->json($pedido->load(['detalles.producto', 'repartidor']));
    }

    public function complete(Request $request, Pedido $pedido): JsonResponse
    {
        $request->validate([
            'codigo_qr' => 'required|string',
        ]);

        if ($pedido->repartidor_id !== $request->user()->id) {
            return response()->json(['message' => 'No eres el repartidor asignado a este pedido.'], 403);
        }

        if (!in_array($pedido->estado, ['en_camino', 'listo_para_delivery'])) {
            return response()->json(['message' => 'Este pedido no puede completarse en su estado actual.'], 422);
        }

        if ($request->codigo_qr !== $pedido->codigo_qr_hash) {
            return response()->json(['message' => 'Código QR incorrecto.'], 422);
        }

        $incentivo = (float) \App\Models\Configuracion::get('incentivo_repartidor', 0.25);

        // Las comprobaciones de arriba se hacen sobre el pedido LEIDO AL ENTRAR,
        // asi que dos escaneos casi simultaneos del mismo QR las pasaban los dos
        // y el incentivo se acreditaba DOS VECES. Aqui se vuelve a leer la fila
        // bloqueada y se exige que siga sin entregar: el segundo escaneo se
        // queda esperando al primero, lo encuentra ya en 'entregado' y no suma.
        // Es el mismo patron que accept(), que si lo tenia desde el principio.
        $acreditado = DB::transaction(function () use ($pedido, $request, $incentivo) {
            $pedidoFresh = Pedido::where('id', $pedido->id)
                ->whereIn('estado', ['en_camino', 'listo_para_delivery'])
                ->lockForUpdate()
                ->first();

            if (! $pedidoFresh) {
                return false;
            }

            $pedidoFresh->update(['estado' => 'entregado']);
            $request->user()->increment('balance', $incentivo);

            return true;
        });

        if (! $acreditado) {
            return response()->json(['message' => 'Este pedido ya fue entregado.'], 422);
        }

        // Disparar evento para badges admin en tiempo real
        Eventos::emitir(new PedidoEntregado($pedido->fresh()));

        $pedido->load(['cliente', 'repartidor']);

        FcmPushService::enviar(
            [$pedido->cliente->fcm_token],
            'Tu pedido fue entregado ✅',
            "Pedido entregado con éxito. ¡Gracias por tu compra!",
            ['tipo' => 'pedido_entregado', 'pedido_id' => $pedido->id]
        );

        FcmPushService::enviar(
            [$request->user()->fcm_token],
            'Entrega confirmada 💰',
            "Ganaste \${$incentivo} por la entrega.",
            ['tipo' => 'incentivo_acreditado', 'pedido_id' => $pedido->id]
        );

        // Avisa en vivo del balance nuevo. Aqui es poco util porque el propio
        // repartidor acaba de escanear y su pantalla recarga sola, pero se
        // emite igual para que el evento signifique siempre lo mismo: "tu
        // balance cambio", venga de una entrega o de un pago.
        Eventos::emitir(new BalanceActualizado($request->user()->fresh(), 'entrega'));

        return response()->json(['message' => 'Entrega confirmada. ¡Gracias!']);
    }

    public function disponibles(Request $request): JsonResponse
    {
        $pedidos = Pedido::with(['cliente', 'detalles.producto'])
            ->where('estado', 'listo_para_delivery')
            ->where('metodo_entrega', 'delivery')
            ->whereNull('repartidor_id')
            ->where('cliente_id', '!=', $request->user()->id)
            ->orderBy('created_at')
            ->get();

        // En el Tablero el repartidor AUN NO ha aceptado el viaje, asi que no
        // debe ver datos personales de alguien a quien quiza no le lleve nada.
        // La pantalla solo pinta el nombre; cedula, telefono y correo viajaban
        // en el JSON sin que nada los usara. Se ocultan aqui y no con $hidden
        // en el modelo porque en viaje-actual, una vez aceptado, el repartidor
        // SI necesita el telefono para avisar al cliente de que llego.
        $pedidos->each(function (Pedido $pedido): void {
            $pedido->cliente?->makeHidden(['cedula', 'telefono', 'correo']);
        });

        return response()->json($pedidos);
    }

    // Devuelve 204 y NO un cuerpo cuando no hay viaje. Antes hacia
    // response()->json(null), que parece lo correcto pero NO lo es:
    // Illuminate\Http\JsonResponse hace setData($data ?? new ArrayObject()),
    // asi que un null se convierte en "{}". El cliente Android declara
    /**
     * El historial de viajes del repartidor, para su billetera.
     *
     * Solo los ENTREGADOS: un viaje en curso ya lo muestra viaje-actual, y
     * mezclarlos haria que el historial cambiase bajo los pies del usuario.
     *
     * Trae `liquidacion` para que el cliente pueda separarlos en dos listas:
     * los que todavia no se han cobrado (liquidacion_id null) y los que ya
     * pago el administrador. Sin ese dato el reparto habria que adivinarlo
     * comparando fechas, y `updated_at` se mueve si alguien edita el pedido.
     *
     * Se carga `detalles.producto` pero no se pagina: un repartidor
     * universitario hace decenas de viajes, no miles. Si algun dia crece, este
     * es el sitio donde meter la paginacion.
     */
    public function misViajes(Request $request): JsonResponse
    {
        $pedidos = Pedido::with(['cliente', 'detalles.producto', 'liquidacion'])
            ->where('repartidor_id', $request->user()->id)
            ->where('estado', 'entregado')
            ->orderBy('updated_at', 'desc')
            ->get();

        return response()->json($pedidos);
    }

    // viajeActual(): PedidoDto? y al intentar construir un PedidoDto desde un
    // objeto vacio lanzaba excepcion; como disponibles() se pide DESPUES en el
    // mismo try, el Tablero entero se quedaba en "No se pudieron cargar los
    // viajes" siempre que el repartidor no tuviera un viaje en curso, que es
    // el estado normal. Con 204 Retrofit entrega null y no hay nada que
    // deserializar.
    public function viajeActual(Request $request): Response
    {
        $pedido = Pedido::with(['cliente', 'detalles.producto'])
            ->where('repartidor_id', $request->user()->id)
            ->where('estado', 'en_camino')
            ->latest('updated_at')
            ->first();

        if (!$pedido) {
            return response()->noContent();
        }

        return response()->json($pedido);
    }

    public function accept(Request $request, Pedido $pedido): JsonResponse
    {
    if ($pedido->metodo_entrega !== 'delivery') {
        return response()->json(['message' => 'Este pedido es de retiro, no necesita repartidor.'], 422);
    }

    if ($pedido->estado !== 'listo_para_delivery') {
        return response()->json(['message' => 'Este pedido no está disponible para aceptar.'], 422);
    }

    if ($pedido->cliente_id === $request->user()->id) {
        return response()->json(['message' => 'No puedes aceptar tu propio pedido.'], 422);
    }

    $tieneViajeActivo = Pedido::where('repartidor_id', $request->user()->id)
        ->where('estado', 'en_camino')
        ->exists();

    if ($tieneViajeActivo) {
        return response()->json(['message' => 'Ya tienes un viaje en curso. Complétalo antes de aceptar otro.'], 422);
    }

    $actualizado = DB::transaction(function () use ($pedido, $request) {
        $pedidoFresh = Pedido::where('id', $pedido->id)
            ->where('estado', 'listo_para_delivery')
            ->whereNull('repartidor_id')
            ->lockForUpdate()
            ->first();

        if (!$pedidoFresh) {
            return null;
        }

        // Doble chequeo dentro de la transacción: evita que dos taps casi
        // simultáneos del mismo repartidor (o dos pestañas/dispositivos)
        // le asignen dos viajes a la vez por condición de carrera.
        $yaTieneActivo = Pedido::where('repartidor_id', $request->user()->id)
            ->where('estado', 'en_camino')
            ->exists();

        if ($yaTieneActivo) {
            return null;
        }

        $pedidoFresh->update([
            'repartidor_id' => $request->user()->id,
            'estado'        => 'en_camino',
        ]);

        return $pedidoFresh;
    });

    if (!$actualizado) {
        return response()->json(['message' => 'Este viaje ya fue aceptado por otro repartidor, o ya tienes uno en curso.'], 409);
    }

    // Disparar evento para badges admin en tiempo real
    Eventos::emitir(new PedidoAceptadoRepartidor($actualizado->fresh()));

    FcmPushService::enviar(
    [$actualizado->cliente->fcm_token],
    'Tu pedido va en camino 🛵',
    "{$request->user()->nombre_completo} está llevando tu pedido.",
    ['tipo' => 'pedido_en_camino', 'pedido_id' => $actualizado->id]
    );

    return response()->json([
        'message' => 'Viaje aceptado correctamente.',
        'pedido'  => $actualizado->load(['cliente', 'detalles.producto']),
    ]);
    }

    /**
     * El repartidor SOLICITA devolver un viaje que ya acepto.
     *
     * No lo suelta: el pedido es fisico y, si ya lo recogio, soltarlo aqui
     * dejaria la mercancia con una persona y el pedido libre para que otro lo
     * aceptara. Esto solo deja constancia de la solicitud y su motivo; quien
     * devuelve el pedido al Tablero es el administrador, desde Filament,
     * cuando el repartidor le ha entregado la mercancia de vuelta.
     *
     * Mientras tanto el pedido SIGUE en_camino y a nombre de ese repartidor,
     * que es la verdad de donde esta.
     */
    public function solicitarCancelacion(Request $request, Pedido $pedido): JsonResponse
    {
        if ($pedido->repartidor_id !== $request->user()->id) {
            return response()->json(['message' => 'Este viaje no es tuyo.'], 403);
        }

        if ($pedido->estado !== 'en_camino') {
            return response()->json(['message' => 'Solo puedes devolver un viaje que tengas en curso.'], 422);
        }

        if ($pedido->devolucion_solicitada_en !== null) {
            return response()->json(['message' => 'Ya solicitaste devolver este viaje. Espera la respuesta del administrador.'], 422);
        }

        $datos = $request->validate([
            'motivo' => ['required', 'string', 'min:5', 'max:255'],
        ]);

        $pedido->update([
            'devolucion_motivo'        => $datos['motivo'],
            'devolucion_solicitada_en' => now(),
        ]);

        return response()->json([
            'message' => 'Solicitud enviada. Entrega el pedido al administrador para que la apruebe.',
            'pedido'  => $pedido->fresh()->load(['cliente', 'detalles.producto']),
        ]);
    }
}
