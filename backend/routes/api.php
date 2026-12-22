<?php

use App\Http\Controllers\Api\AuthController;
use App\Http\Controllers\Api\CategoriaController;
use App\Http\Controllers\Api\ProductoController;
use App\Http\Controllers\Api\PedidoController;
use Illuminate\Http\Request;
use Illuminate\Support\Facades\Broadcast;
use Illuminate\Support\Facades\Route;

// Rutas públicas
Route::get('configuraciones/publicas', function () {
    $claves = [
        'cuenta_banco',
        'cuenta_numero',
        'cuenta_tipo',
        'cuenta_titular',
        'cuenta_cedula',
        'costo_delivery',
        'incentivo_repartidor',
    ];
    $configs = \App\Models\Configuracion::whereIn('clave', $claves)->get()
        ->pluck('valor', 'clave');
    return response()->json($configs);
});

// Lista de facultades del campus. Pública a propósito: no es información
// sensible y así el selector funciona aunque el token haya expirado.
// Fuente única; el móvil ya no mantiene su propia copia.
Route::get('facultades', fn () => response()->json(AuthController::FACULTADES));

Route::prefix('auth')->group(function () {
    Route::post('login', [AuthController::class, 'login']);
    Route::post('microsoft', [AuthController::class, 'microsoft']);
});

// Rutas protegidas
Route::middleware('auth:usuario')->group(function () {
    Route::prefix('auth')->group(function () {
        Route::post('logout', [AuthController::class, 'logout']);
        Route::get('me', [AuthController::class, 'me']);
        Route::post('push-token', [AuthController::class, 'updatePushToken']);
        Route::post('postular-repartidor', [AuthController::class, 'postularRepartidor']);
        Route::post('completar-perfil', [AuthController::class, 'completarPerfil']);
    });

    // Autorización de canales privados para el móvil. El /broadcasting/auth
    // que registra withRouting(channels:) va con middleware 'web' (sesión de
    // navegador), así que un cliente con token Bearer recibe 403. Este queda
    // bajo auth:usuario y responde en POST /api/broadcasting/auth.
    Route::post('broadcasting/auth', fn (Request $request) => Broadcast::auth($request));

    // Catálogo
    Route::get('productos', [ProductoController::class, 'index']);
    Route::get('categorias', [CategoriaController::class, 'index']);

    // Pedidos
    Route::get('pedidos', [PedidoController::class, 'index']);
    Route::post('pedidos', [PedidoController::class, 'store']);
    Route::get('pedidos/{pedido}', [PedidoController::class, 'show']);

    // Repartidor. El grupo entero exige estado_repartidor == 'aprobado':
    // antes solo pedian sesion, asi que cualquier usuario con token podia
    // llamarlas a mano aunque la app no se lo ofreciera. Poner la condicion
    // en el grupo y no en cada metodo hace que una ruta nueva nazca protegida.
    Route::middleware('repartidor.aprobado')->group(function (): void {
        Route::get('repartidor/disponibles', [PedidoController::class, 'disponibles']);
        Route::get('repartidor/mis-viajes', [PedidoController::class, 'misViajes']);
        Route::post('repartidor/{pedido}/accept', [PedidoController::class, 'accept']);
        Route::post('repartidor/{pedido}/complete', [PedidoController::class, 'complete']);
        Route::post('repartidor/{pedido}/solicitar-cancelacion', [PedidoController::class, 'solicitarCancelacion']);
        Route::get('repartidor/viaje-actual', [PedidoController::class, 'viajeActual']);
        Route::get('repartidor/mis-liquidaciones', [AuthController::class, 'misLiquidaciones']);
    });
});
