<?php

use Illuminate\Support\Facades\Broadcast;
use App\Models\User;
use App\Models\Usuario;

/*
|--------------------------------------------------------------------------
| Broadcast Channels
|--------------------------------------------------------------------------
|
| Here you may register all of the event broadcasting channels that your
| application supports. The given channel authorization callbacks are
| used to check if an authenticated user can listen to the channel.
|
*/

// Canal para notificaciones de nuevos pedidos a repartidores
Broadcast::channel('repartidores', function (Usuario $usuario) {
    return $usuario->estado_repartidor === 'aprobado';
});

// Canal privado por usuario (aprobación/rechazo repartidor, etc.)
Broadcast::channel('usuario.{usuarioId}', function (Usuario $usuario, int $usuarioId) {
    return $usuario->id === $usuarioId;
});

// Canal admin para badges de navegación en tiempo real.
//
// OJO con el tipo: el administrador entra al panel de Filament como
// App\Models\User (tabla `users`, guard `web`), NO como App\Models\Usuario,
// que es el modelo del movil. Hasta el 9/11/2026 este callback pedia un
// Usuario y comprobaba $usuario->rol === 'administrador', dos cosas que el
// admin real no cumple: User no tiene columna `rol` y en `usuarios` no hay
// ningun administrador. Nunca se noto porque el canal era PUBLICO y en el
// protocolo de Pusher los canales publicos no se autorizan: este callback no
// llegaba a ejecutarse jamas.
//
// Sin tipo en el parametro a proposito: a este canal pueden llegar peticiones
// desde los DOS endpoints de autorizacion, el /broadcasting/auth web del panel
// y el /api/broadcasting/auth del movil. Con un tipo fijo, el del otro modelo
// reventaria con un TypeError (500) en vez de recibir un 403 limpio.
Broadcast::channel('admin.pedidos', function ($usuario) {
    // Estar autenticado en el panel ES la autorizacion: la tabla `users` solo
    // tiene administradores. Un Usuario del movil no pinta nada aqui.
    return $usuario instanceof User;
});