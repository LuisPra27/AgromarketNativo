<?php

namespace App\Events;

use App\Models\Usuario;
use Illuminate\Broadcasting\InteractsWithSockets;
use Illuminate\Broadcasting\PrivateChannel;
use Illuminate\Contracts\Broadcasting\ShouldBroadcastNow;
use Illuminate\Foundation\Events\Dispatchable;
use Illuminate\Queue\SerializesModels;

/**
 * El balance del repartidor cambio, por cualquiera de los dos motivos:
 *
 *  - ENTREGA: se le acredita el incentivo al completar un viaje.
 *  - LIQUIDACION: el administrador le paga y el balance vuelve a cero.
 *
 * El segundo es el que hacia falta. El primero lo provoca el propio
 * repartidor, asi que su pantalla se recompone y recarga sola; el pago en
 * cambio ocurre en Filament, en otro dispositivo, y hasta ahora el repartidor
 * no se enteraba hasta que arrastraba para refrescar.
 *
 * Va por el canal privado del usuario, el mismo que ya usan
 * repartidor.aprobado y repartidor.rechazado, asi que no hace falta suscribir
 * nada nuevo en el cliente: ese canal ya esta conectado desde que hay sesion.
 *
 * El payload lleva el balance por comodidad al depurar, pero el cliente NO lo
 * usa: al recibirlo pide auth/me y deja que el balance siga saliendo de la
 * sesion, que es la unica fuente (si no, Perfil y Billetera podrian mostrar
 * numeros distintos).
 */
class BalanceActualizado implements ShouldBroadcastNow
{
    use Dispatchable, InteractsWithSockets, SerializesModels;

    public function __construct(public Usuario $usuario, public string $motivo)
    {
    }

    public function broadcastOn(): array
    {
        return [
            new PrivateChannel("usuario.{$this->usuario->id}"),
        ];
    }

    public function broadcastAs(): string
    {
        return 'balance.actualizado';
    }

    public function broadcastWith(): array
    {
        return [
            'usuario_id' => $this->usuario->id,
            'balance'    => (string) $this->usuario->balance,
            // 'entrega' o 'liquidacion'. El cliente lo usa para decidir si
            // ademas tiene que recargar la lista de viajes.
            'motivo'     => $this->motivo,
        ];
    }
}
