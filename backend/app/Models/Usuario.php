<?php

namespace App\Models;

use Illuminate\Database\Eloquent\Attributes\Fillable;
use Illuminate\Database\Eloquent\Attributes\Hidden;
use Illuminate\Database\Eloquent\Factories\HasFactory;
use Illuminate\Foundation\Auth\User as Authenticatable;
use Illuminate\Notifications\Notifiable;
use Laravel\Sanctum\HasApiTokens;
use Illuminate\Database\Eloquent\Relations\HasMany;

#[Fillable([
    'cedula', 'nombre_completo', 'correo', 'microsoft_id', 'clave', 'rol',
    'estado_repartidor', 'facultad', 'balance', 'fcm_token', 'telefono',
])]
#[Hidden(['clave'])]
class Usuario extends Authenticatable
{
    use HasApiTokens, HasFactory, Notifiable;

    protected $table = 'usuarios';
    protected $authPasswordName = 'clave';

    /**
     * Columnas que NUNCA salen en una respuesta JSON.
     *
     * OJO AL MOTIVO, que no es teorico: el pedido se envia al repartidor con
     * su relacion 'cliente' cargada (viaje-actual, disponibles, mis-viajes), y
     * sin esto Laravel serializa la FILA ENTERA. O sea que cualquier
     * repartidor aprobado podia leer el hash de la contrasena, el token de
     * dispositivo y el id de Microsoft de otros usuarios con solo mirar la
     * respuesta de la API. Que la app no los pinte no es proteccion.
     */
    protected $hidden = [
        'clave',
        'fcm_token',
        'microsoft_id',
        'remember_token',
    ];

    protected function casts(): array
    {
        return [
            'balance' => 'decimal:2',
            'clave' => 'hashed',
        ];
    }

    public function pedidosComoCliente(): HasMany
    {
        return $this->hasMany(Pedido::class, 'cliente_id');
    }

    public function pedidosComoRepartidor(): HasMany
    {
        return $this->hasMany(Pedido::class, 'repartidor_id');
    }

    public function liquidaciones(): HasMany
    {
        return $this->hasMany(Liquidacion::class);
    }
}
