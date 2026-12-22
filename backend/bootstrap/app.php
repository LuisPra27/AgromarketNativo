<?php

use Illuminate\Foundation\Application;
use Illuminate\Foundation\Configuration\Exceptions;
use Illuminate\Foundation\Configuration\Middleware;
use App\Http\Controllers\ArchivoController;
use Illuminate\Http\Request;
use Illuminate\Support\Facades\Route;

return Application::configure(basePath: dirname(__DIR__))
    ->withRouting(
        web: __DIR__.'/../routes/web.php',
        api: __DIR__.'/../routes/api.php',
        commands: __DIR__.'/../routes/console.php',
        health: '/up',
        channels: __DIR__.'/../routes/channels.php',
        // Las imagenes y comprobantes se registran aqui y no en web.php a
        // proposito: lo que se declara en `then` NO recibe ningun grupo de
        // middleware. En web.php les tocaba el grupo `web` completo y cada
        // foto arrancaba una sesion, devolvia Set-Cookie y escribia una fila
        // en la tabla `sessions`. Una imagen no necesita sesion ni CSRF.
        then: function (): void {
            Route::get('/archivos/{path}', ArchivoController::class)
                ->where('path', '.*')
                ->name('archivos');
        },
    )
    ->withMiddleware(function (Middleware $middleware): void {
        $middleware->alias([
            'repartidor.aprobado' => \App\Http\Middleware\EsRepartidorAprobado::class,
        ]);
    })
    ->withExceptions(function (Exceptions $exceptions): void {
        $exceptions->shouldRenderJsonWhen(
            fn (Request $request) => $request->is('api/*'),
        );
    })->create();
