<?php

namespace App\Events;

use App\Models\Pedido;
use Illuminate\Broadcasting\Channel;
use Illuminate\Broadcasting\InteractsWithSockets;
use Illuminate\Contracts\Broadcasting\ShouldBroadcastNow;
use Illuminate\Foundation\Events\Dispatchable;
use Illuminate\Queue\SerializesModels;

class PedidoListoParaDelivery implements ShouldBroadcastNow
{
    use Dispatchable, InteractsWithSockets, SerializesModels;

    public function __construct(public Pedido $pedido)
    {
        $this->pedido = $pedido->load(['cliente', 'detalles.producto']);
    }

    public function broadcastOn(): array
    {
        return [
            new Channel('admin.pedidos'),
        ];
    }

    public function broadcastAs(): string
    {
        return 'pedido.listo_para_delivery';
    }

    public function broadcastWith(): array
    {
        return [
            'id' => $this->pedido->id,
            'estado_anterior' => 'preparando',
            'estado_nuevo' => 'listo_para_delivery',
            'metodo_entrega' => $this->pedido->metodo_entrega,
            'total' => $this->pedido->total,
        ];
    }
}