<?php

use Illuminate\Database\Migrations\Migration;
use Illuminate\Database\Schema\Blueprint;
use Illuminate\Support\Facades\Schema;

/**
 * Indices para las consultas que se repiten, y para las claves foraneas.
 *
 * Hasta aqui las tablas del negocio solo tenian su clave primaria y tres
 * `unique` sueltos: NINGUNA clave foranea estaba indexada. En MySQL eso no
 * pasa porque las crea solo; **PostgreSQL no lo hace** y Laravel tampoco lo
 * anade, asi que es el despiste clasico al migrar de uno a otro.
 *
 * Con los datos de hoy (decenas de filas) el planificador los va a IGNORAR, y
 * hace bien: recorrer la tabla entera es mas rapido que leer un indice. El
 * valor esta en dos sitios:
 *
 *  1. Cuando la tabla crezca. `detalle_pedido` es la que mas crece, varias
 *     filas por pedido, y se consulta en CADA listado por el eager load de
 *     `detalles.producto`.
 *  2. YA MISMO, en los borrados. Al borrar un usuario, un producto o una
 *     liquidacion, PostgreSQL tiene que comprobar que nadie los referencia; sin
 *     indice en la columna que apunta, eso es un recorrido completo de la tabla
 *     hija y ademas se toman mas bloqueos de los necesarios.
 *
 * No se anade indice a `productos.nombre` para el buscador: el filtrado es
 * LOCAL en el cliente (se descarga el catalogo entero una vez), asi que no hay
 * ninguna consulta que lo use. El dia que el catalogo crezca y el buscador
 * vuelva al servidor, ahi hara falta algo mas que un btree, porque la busqueda
 * es por substring e ignorando tildes: toca trigramas (pg_trgm) o tsvector.
 */
return new class extends Migration
{
    public function up(): void
    {
        Schema::table('pedidos', function (Blueprint $tabla) {
            // "Mis pedidos": where cliente_id ... order by created_at desc.
            // Compuesto y en este orden: primero por lo que filtra, despues
            // por lo que ordena. Un btree se recorre hacia atras, asi que no
            // hace falta declararlo DESC.
            $tabla->index(['cliente_id', 'created_at']);

            // viaje-actual y mis-viajes: where repartidor_id ... and estado.
            $tabla->index(['repartidor_id', 'estado']);

            // Los tres contadores de los badges del admin, que se calculan en
            // cada carga del panel, y el primer filtro de `disponibles`.
            $tabla->index('estado');

            // Clave foranea: sin esto, borrar una liquidacion recorre pedidos
            // entero para comprobar que no la referencia nadie.
            $tabla->index('liquidacion_id');
        });

        Schema::table('detalle_pedido', function (Blueprint $tabla) {
            // El eager load de detalles.producto, en todos los listados.
            $tabla->index('pedido_id');
            // Clave foranea: borrar o cambiar un producto.
            $tabla->index('producto_id');
        });

        Schema::table('productos', function (Blueprint $tabla) {
            $tabla->index('categoria_id');
        });

        Schema::table('liquidaciones', function (Blueprint $tabla) {
            // mis-liquidaciones, y la foranea hacia usuarios.
            $tabla->index('usuario_id');
        });
    }

    public function down(): void
    {
        Schema::table('pedidos', function (Blueprint $tabla) {
            $tabla->dropIndex(['cliente_id', 'created_at']);
            $tabla->dropIndex(['repartidor_id', 'estado']);
            $tabla->dropIndex(['estado']);
            $tabla->dropIndex(['liquidacion_id']);
        });

        Schema::table('detalle_pedido', function (Blueprint $tabla) {
            $tabla->dropIndex(['pedido_id']);
            $tabla->dropIndex(['producto_id']);
        });

        Schema::table('productos', function (Blueprint $tabla) {
            $tabla->dropIndex(['categoria_id']);
        });

        Schema::table('liquidaciones', function (Blueprint $tabla) {
            $tabla->dropIndex(['usuario_id']);
        });
    }
};
