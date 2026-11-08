<?php

return [

    'default' => env('BROADCAST_CONNECTION', 'null'),

    'connections' => [

        'reverb' => [
            'driver' => 'pusher',
            'key' => env('REVERB_APP_KEY'),
            'secret' => env('REVERB_APP_SECRET'),
            'app_id' => env('REVERB_APP_ID'),
            'options' => [
                'host' => env('REVERB_HOST', '127.0.0.1'),
                'port' => env('REVERB_PORT', 8080),
                'scheme' => env('REVERB_SCHEME', 'http'),
                'useTLS' => env('REVERB_SCHEME', 'http') === 'https',
                'encrypted' => env('REVERB_SCHEME', 'http') === 'https',
            ],
            'client_options' => [
                'verify' => false,

                // Opciones de Guzzle, porque el SDK de Pusher publica por HTTP.
                // Los eventos son ShouldBroadcastNow: se publican DENTRO de la
                // peticion del usuario, asi que un Reverb colgado se traduce
                // en un cliente esperando. Con la conexion RECHAZADA se nota
                // al instante, pero si el puerto DESCARTA los paquetes (un
                // firewall en el VPS) Guzzle esperaria su tiempo por defecto.
                // Reverb corre en la misma maquina: 1 s para conectar y 2 s en
                // total sobra, y el fallo lo recoge App\Support\Eventos.
                'connect_timeout' => 1,
                'timeout' => 2,
            ],
        ],

        'null' => [
            'driver' => 'null',
        ],

    ],

];
