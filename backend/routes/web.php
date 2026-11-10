<?php

use Illuminate\Support\Facades\Route;

Route::get('/', function () {
    return view('welcome');
});

// La ruta /archivos/{path} ya NO se declara aqui: vivia en este archivo y le
// aplicaba el grupo de middleware `web` entero, asi que cada imagen arrancaba
// una sesion y devolvia Set-Cookie. Ahora se registra en bootstrap/app.php con
// `then:`, sin ningun grupo, y la sirve App\Http\Controllers\ArchivoController.

