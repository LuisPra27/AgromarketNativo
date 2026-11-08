<?php

namespace App\Http\Controllers\Api;

use App\Http\Controllers\Controller;
use App\Models\Pedido;
use App\Models\Producto;
use App\Models\Usuario;
use Illuminate\Http\JsonResponse;
use Illuminate\Http\Request;
use Illuminate\Support\Facades\DB;
use Illuminate\Support\Facades\Storage;
use App\Services\FcmPushService;
use App\Events\PedidoCreado;
use App\Events\PedidoAceptadoRepartidor;
use App\Events\PedidoEntregado;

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
        $request->validate([
            'metodo_entrega'       => 'required|in:retiro,delivery',
            'items'                => 'required|array|min:1',
            'items.*.producto_id'  => 'required|integer|exists:productos,id',
            'items.*.cantidad'     => 'required|integer|min:1',
            'comprobante'          => 'required|file|mimes:jpg,jpeg,png,pdf|max:20480',
            'punto_encuentro'      => 'nullable|string|max:500',
            'pin_x'                => 'nullable|numeric',
            'pin_y'                => 'nullable|numeric',
        ]);

        // Subir comprobante
        $path = $request->file('comprobante')->store('comprobantes', 'public');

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

            foreach ($request->items as $item) {
                $producto = Producto::findOrFail($item['producto_id']);

                if ($producto->stock < $item['cantidad']) {
                    throw new \Exception("Stock insuficiente para {$producto->nombre}.");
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
            event(new PedidoCreado($pedido));

            return $pedido;
        });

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

        DB::transaction(function () use ($pedido, $request, $incentivo) {
            $pedido->update(['estado' => 'entregado']);
            $request->user()->increment('balance', $incentivo);
        });

        // Disparar evento para badges admin en tiempo real
        event(new PedidoEntregado($pedido->fresh()));

        $pedido->load(['cliente', 'repartidor']);

        FcmPushService::enviar(
            [$pedido->cliente->expo_push_token],
            'Tu pedido fue entregado ✅',
            "Pedido entregado con éxito. ¡Gracias por tu compra!",
            ['tipo' => 'pedido_entregado', 'pedido_id' => $pedido->id]
        );

        FcmPushService::enviar(
            [$request->user()->expo_push_token],
            'Entrega confirmada 💰',
            "Ganaste \${$incentivo} por la entrega.",
            ['tipo' => 'incentivo_acreditado', 'pedido_id' => $pedido->id]
        );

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

        return response()->json($pedidos);
    }

    public function misViajes(Request $request): JsonResponse
    {
        $pedidos = Pedido::with(['cliente', 'detalles.producto'])
            ->where('repartidor_id', $request->user()->id)
            ->whereIn('estado', ['en_camino', 'entregado'])
            ->orderBy('updated_at', 'desc')
            ->get();

        return response()->json($pedidos);
    }

    public function viajeActual(Request $request): JsonResponse
    {
        $pedido = Pedido::with(['cliente', 'detalles.producto'])
            ->where('repartidor_id', $request->user()->id)
            ->where('estado', 'en_camino')
            ->latest('updated_at')
            ->first();

        if (!$pedido) {
            return response()->json(null);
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
    event(new PedidoAceptadoRepartidor($actualizado->fresh()));

    FcmPushService::enviar(
    [$actualizado->cliente->expo_push_token],
    'Tu pedido va en camino 🛵',
    "{$request->user()->nombre_completo} está llevando tu pedido.",
    ['tipo' => 'pedido_en_camino', 'pedido_id' => $actualizado->id]
    );

    return response()->json([
        'message' => 'Viaje aceptado correctamente.',
        'pedido'  => $actualizado->load(['cliente', 'detalles.producto']),
    ]);
    }
}
