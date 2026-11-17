<?php

use Illuminate\Database\Migrations\Migration;
use Illuminate\Database\Schema\Blueprint;
use Illuminate\Support\Facades\Schema;

/**
 * Solicitud de devolucion de un viaje por parte del repartidor.
 *
 * NO es una cancelacion directa, y ese es el punto: el pedido es FISICO. Si el
 * repartidor ya lo recogio, soltarlo con un boton dejaria la mercancia con una
 * persona y el pedido libre para que otro lo aceptara. Por eso el repartidor
 * SOLICITA y el administrador ACEPTA, que es el momento en que el pedido vuelve
 * de verdad al local.
 *
 * Dos columnas y no un estado nuevo: mientras la solicitud esta pendiente el
 * pedido SIGUE en_camino, porque esa es la verdad (el repartidor lo tiene). Un
 * estado nuevo habria obligado a tocar el enum, la linea de tiempo del cliente
 * y los filtros del admin para describir algo que no cambia donde esta el
 * pedido, solo lo que se ha pedido sobre el.
 */
return new class extends Migration
{
    public function up(): void
    {
        Schema::table('pedidos', function (Blueprint $tabla) {
            $tabla->string('devolucion_motivo', 255)->nullable();
            $tabla->timestamp('devolucion_solicitada_en')->nullable();
        });
    }

    public function down(): void
    {
        Schema::table('pedidos', function (Blueprint $tabla) {
            $tabla->dropColumn(['devolucion_motivo', 'devolucion_solicitada_en']);
        });
    }
};
