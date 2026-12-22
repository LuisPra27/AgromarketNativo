<?php

namespace App\Http\Middleware;

use Closure;
use Illuminate\Http\Request;
use Symfony\Component\HttpFoundation\Response;

/**
 * Exige que quien llama sea un repartidor APROBADO.
 *
 * Hasta el 22-dic-2026 las rutas de repartidor solo pedian estar autenticado.
 * La app nativa nunca las llama sin permiso, porque el modo repartidor solo
 * aparece si estado_repartidor == 'aprobado'; pero esa es una garantia del
 * CLIENTE, y con un token de Sanctum ya emitido cualquier usuario podia
 * pedirlas a mano. La mas grave era repartidor/disponibles, que ademas
 * devolvia datos personales de clientes con pedidos pendientes.
 *
 * Va como middleware y no como un if en cada metodo a proposito: asi una ruta
 * de repartidor que se anada en el futuro queda protegida por estar DENTRO del
 * grupo, en vez de depender de que alguien se acuerde de copiar la comprobacion.
 */
class EsRepartidorAprobado
{
    public function handle(Request $request, Closure $next): Response
    {
        $usuario = $request->user();

        // 403 y no 401: el token es valido, lo que falta es el permiso.
        if (! $usuario || $usuario->estado_repartidor !== 'aprobado') {
            return response()->json([
                'message' => 'Necesitas estar aprobado como repartidor para usar esta función.',
            ], 403);
        }

        return $next($request);
    }
}
