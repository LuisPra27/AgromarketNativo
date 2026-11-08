<?php

namespace App\Support;

use Illuminate\Support\Facades\Log;

/**
 * Emisión de eventos de broadcasting que NO puede tumbar la operación.
 *
 * Los ocho eventos del proyecto son ShouldBroadcastNow, o sea que se publican
 * en Reverb de forma SÍNCRONA, dentro de la misma petición. Si Reverb está
 * caído, el cliente de Pusher lanza una excepción, y esa excepción sube por
 * toda la pila: cuando el `event()` va dentro de un `DB::transaction`, hace
 * ROLLBACK. Así se perdía un pedido entero —con su comprobante ya subido—
 * solo porque el WebSocket no estaba levantado.
 *
 * El tiempo real es una comodidad: el Tablero del repartidor se recarga solo y
 * el admin ve los badges al instante. No es una condición para vender. Un
 * aviso que no sale es un inconveniente; un pedido que no se guarda es una
 * venta perdida, así que el fallo se registra y se sigue.
 *
 * Por qué no se usa la cola (ShouldBroadcast en vez de ShouldBroadcastNow):
 * QUEUE_CONNECTION=database pero NADIE ejecuta `queue:work` (ver
 * scripts/backend.ps1). Los eventos se acumularían en la tabla `jobs` y el
 * tiempo real dejaría de funcionar SIN UN SOLO ERROR, que es peor que esto.
 * El día que haya un worker, el camino correcto es ShouldBroadcast y quitar
 * este envoltorio.
 */
class Eventos
{
    public static function emitir(object $evento): void
    {
        try {
            event($evento);
        } catch (\Throwable $e) {
            self::registrar($evento, $e);
        }
    }

    /**
     * Igual, pero con ->toOthers(): no se le devuelve el evento a la conexión
     * que lo originó, que se identifica con la cabecera X-Socket-ID. Se usa
     * desde Filament, donde el admin que acaba de aprobar algo no necesita
     * que se lo cuenten.
     */
    public static function emitirAOtros(object $evento): void
    {
        try {
            broadcast($evento)->toOthers();
        } catch (\Throwable $e) {
            self::registrar($evento, $e);
        }
    }

    // warning y no error: no hay nada roto en los datos, solo un aviso que no
    // salió. El nombre de la clase va en el mensaje para saber qué aviso se
    // perdió sin tener que deducirlo del stack.
    private static function registrar(object $evento, \Throwable $e): void
    {
        Log::warning('No se pudo emitir ' . class_basename($evento) . ': ' . $e->getMessage());
    }
}
