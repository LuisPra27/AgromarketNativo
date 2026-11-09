<?php

use Illuminate\Support\Facades\Route;

Route::get('/', function () {
    return view('welcome');
});

// La ruta /archivos/{path} ya NO se declara aqui: vivia en este archivo y le
// aplicaba el grupo de middleware `web` entero, asi que cada imagen arrancaba
// una sesion y devolvia Set-Cookie. Ahora se registra en bootstrap/app.php con
// `then:`, sin ningun grupo, y la sirve App\Http\Controllers\ArchivoController.

// Payphone exige que la navegación hacia su formulario (y la respuesta de
// vuelta) ocurra en un dominio web real registrado en su portal — no acepta
// abrir el enlace de pago directo desde una app móvil. Estas dos rutas son
// el puente entre la app y Payphone. Ver PayphoneWebController para el
// porqué completo.
use App\Http\Controllers\PayphoneWebController;

Route::get('/payphone/bridge/{clientTransactionId}', [PayphoneWebController::class, 'bridge']);
Route::get('/payphone/cajita/{clientTransactionId}', [PayphoneWebController::class, 'cajita']);
Route::get('/payphone/confirmar', [PayphoneWebController::class, 'confirmar']);
