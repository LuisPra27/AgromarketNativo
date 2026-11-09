<?php

use Illuminate\Database\Migrations\Migration;
use Illuminate\Database\Schema\Blueprint;
use Illuminate\Support\Facades\Schema;

/**
 * Une cada viaje entregado con la liquidacion que lo pago.
 *
 * Hasta ahora `liquidaciones` guardaba a quien, cuanto y cuando se pago, pero
 * no QUE viajes cubria ese pago: el balance se acumulaba al entregar y se
 * reseteaba a cero al liquidar, sin dejar rastro de la correspondencia. Eso
 * bastaba para pagar, pero no para que el repartidor —ni nadie— pueda
 * auditar despues que un viaje concreto ya fue pagado.
 *
 * nullOnDelete y no cascade: si se borra una liquidacion, los pedidos NO se
 * borran; vuelven a quedar como pendientes de pago, que es el estado honesto.
 */
return new class extends Migration
{
    public function up(): void
    {
        Schema::table('pedidos', function (Blueprint $tabla) {
            $tabla->foreignId('liquidacion_id')
                ->nullable()
                ->after('repartidor_id')
                ->constrained('liquidaciones')
                ->nullOnDelete();
        });
    }

    public function down(): void
    {
        Schema::table('pedidos', function (Blueprint $tabla) {
            $tabla->dropConstrainedForeignId('liquidacion_id');
        });
    }
};
