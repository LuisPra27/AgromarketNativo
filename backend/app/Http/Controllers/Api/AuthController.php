<?php

namespace App\Http\Controllers\Api;

use App\Http\Controllers\Controller;
use App\Models\Usuario;
use Illuminate\Http\JsonResponse;
use Illuminate\Http\Request;
use Illuminate\Support\Facades\Hash;
use Illuminate\Support\Facades\Http;
use Illuminate\Validation\Rule;
use Illuminate\Validation\ValidationException;

class AuthController extends Controller
{
    // Login/registro con Microsoft (Azure AD / Entra ID).
    // El móvil hace el flujo OAuth y nos manda el access_token de Microsoft Graph;
    // nosotros lo validamos consultando /me directamente a Microsoft (así no
    // tenemos que validar la firma del JWT nosotros mismos).
    public function microsoft(Request $request): JsonResponse
    {
        $request->validate([
            'access_token' => 'required|string',
        ]);

        $graphResponse = Http::withToken($request->access_token)
            ->get('https://graph.microsoft.com/v1.0/me');

        if ($graphResponse->failed()) {
            return response()->json([
                'message' => 'No se pudo validar la cuenta de Microsoft.',
            ], 401);
        }

        $perfil = $graphResponse->json();
        $correo = $perfil['mail'] ?? $perfil['userPrincipalName'] ?? null;
        $nombre = $perfil['displayName'] ?? 'Usuario ULEAM';
        $microsoftId = $perfil['id'] ?? null;

        if (! $correo || ! $microsoftId) {
            return response()->json([
                'message' => 'La cuenta de Microsoft no tiene correo disponible.',
            ], 422);
        }

        // 403 y no 422: la cuenta de Microsoft es válida, lo que no es válido
        // es que no pertenezca a la ULEAM.
        if (! self::esCorreoInstitucional($correo)) {
            return response()->json([
                'message' => 'Debes iniciar sesión con tu cuenta institucional de la ULEAM.',
            ], 403);
        }

        $usuario = Usuario::where('microsoft_id', $microsoftId)
            ->orWhere('correo', $correo)
            ->first();

        if ($usuario) {
            // Por si el usuario ya existía (ej. registrado antes por correo/clave)
            // pero es la primera vez que entra con Microsoft.
            if (! $usuario->microsoft_id) {
                $usuario->update(['microsoft_id' => $microsoftId]);
            }
        } else {
            $usuario = Usuario::create([
                'nombre_completo'   => $nombre,
                'correo'            => $correo,
                'microsoft_id'      => $microsoftId,
                'rol'               => 'cliente',
                'estado_repartidor' => 'no_postulado',
                'balance'           => 0,
            ]);
        }

        $token = $usuario->createToken('mobile')->plainTextToken;

        return response()->json([
            'token'   => $token,
            'usuario' => $usuario,
        ]);
    }

    // Se parte por la arroba y se compara el dominio COMPLETO contra la lista.
    // Con str_ends_with($correo, 'uleam.edu.ec') pasaria algo como
    // atacante@uleam.edu.ec.otrodominio.com, porque termina en esa cadena.
    // El tercer parámetro de in_array activa la comparación estricta, que
    // compara también el tipo y evita las conversiones silenciosas de PHP.
    private static function esCorreoInstitucional(string $correo): bool
    {
        $partes = explode('@', $correo);

        // Un correo válido tiene exactamente una arroba. Si llegan cero o dos,
        // se rechaza en vez de intentar adivinar cuál es el dominio.
        if (count($partes) !== 2) {
            return false;
        }

        return in_array(mb_strtolower($partes[1]), self::DOMINIOS_INSTITUCIONALES, true);
    }

    // Completa la cédula y teléfono tras el primer login con Microsoft (la BD la sigue
    // exigiendo para el resto de la lógica de la app: pedidos, liquidaciones, etc.)
    public function completarPerfil(Request $request): JsonResponse
    {
        $usuario = $request->user();

        $request->validate([
            'cedula' => [
                'required',
                'string',
                'size:10',
                Rule::unique('usuarios', 'cedula')->ignore($usuario->id),
            ],
            'telefono' => ['nullable', 'string', 'max:20'],
        ]);

        $usuario->update([
            'cedula' => $request->cedula,
            'telefono' => $request->telefono,
        ]);

        // Devuelve el usuario PELADO, igual que auth/me. Antes iba envuelto en
        // {usuario} y auth/me no, así que el cliente arrastraba dos DTO para el
        // mismo objeto sin ninguna razón: se escribieron en momentos distintos.
        return response()->json($usuario->fresh());
    }

    public function register(Request $request): JsonResponse
    {
        $request->validate([
            'cedula' => 'required|string|size:10|unique:usuarios,cedula',
            'nombre_completo' => 'required|string|max:100',
            'correo' => 'required|email|unique:usuarios,correo',
            'clave' => 'required|string|min:6|confirmed',
            'telefono' => ['nullable', 'string', 'max:20'],
        ]);

        $usuario = Usuario::create([
            'cedula'            => $request->cedula,
            'nombre_completo'   => $request->nombre_completo,
            'correo'            => $request->correo,
            'clave'             => $request->clave,
            'telefono'          => $request->telefono,
            'rol'               => 'cliente',
            'estado_repartidor' => 'no_postulado',
            'balance'           => 0,
        ]);

        $token = $usuario->createToken('mobile')->plainTextToken;

                return response()->json([
                    'token'   => $token,
                    'usuario' => $usuario,
                ]);
            }

            // Login con email/clave tradicional
            public function login(Request $request): JsonResponse
            {
                $request->validate([
                    'correo' => 'required|email',
                    'clave'  => 'required|string',
                    'fcm_token' => 'nullable|string', // token push opcional
                ]);

                $usuario = Usuario::where('correo', $request->correo)->first();

                if (! $usuario || ! Hash::check($request->clave, $usuario->clave)) {
                    throw ValidationException::withMessages([
                        'correo' => ['Las credenciales no son correctas.'],
                    ]);
                }

                // Actualizar token push si viene del cliente
                if ($request->filled('fcm_token')) {
                    $usuario->update(['fcm_token' => $request->fcm_token]);
                }

                $token = $usuario->createToken('mobile')->plainTextToken;

                return response()->json([
                    'token'   => $token,
                    'usuario' => $usuario,
                ]);
            }

    public function logout(Request $request): JsonResponse
    {
        $request->user()->update(['fcm_token' => null]);
        $request->user()->currentAccessToken()->delete();

        return response()->json(['message' => 'Sesión cerrada correctamente.']);
    }

    public function me(Request $request): JsonResponse
    {
        return response()->json($request->user());
    }

    public function updatePushToken(Request $request): JsonResponse
    {
        // nullable, no required: el cliente manda null al cerrar sesión para
        // soltar el dispositivo, y con 'required' eso devolvía 422 siempre.
        // El campo se llamaba expo_push_token hasta la migración a FCM; se
        // renombró porque guardaba tokens de Firebase desde entonces.
        $request->validate([
            'fcm_token' => 'nullable|string',
        ]);

        $request->user()->update([
            'fcm_token' => $request->fcm_token,
        ]);

        return response()->json(['message' => 'Token registrado correctamente.']);
    }

    // Facultades del campus principal de Manta, según carreras.uleam.edu.ec
    // Esta es la fuente de verdad: se expone en GET /api/facultades y el cliente
    // Android llena su selector desde ahí (solo cae a una copia local si la
    // llamada falla). Queda por alinear el Select de UsuarioResource.php (admin)
    // y, mientras siga vivo, src/constants/facultades.ts del Expo.
    // Dominios institucionales de la ULEAM. El login solo con Microsoft se
    // eligió para limitar la app a gente de la universidad, pero el registro de
    // Azure acepta cualquier cuenta Microsoft (incluida una personal), así que
    // el control real es este: el endpoint acepta cualquier token de Graph que
    // le manden, venga de la app o de Postman.
    public const DOMINIOS_INSTITUCIONALES = [
        'uleam.edu.ec',
        'live.uleam.edu.ec',
    ];

    public const FACULTADES = [
        'Facultad Ciencias de la Salud',
        'Facultad Ciencias Administrativas, Contables y Comercio',
        'Facultad de Educación, Turismo, Artes y Humanidades',
        'Facultad Ingeniería, Industria y Construcción',
        'Facultad Ciencias de la Vida y Tecnologías',
        'Facultad Ciencias Sociales, Derecho y Bienestar',
    ];

    public function postularRepartidor(Request $request): JsonResponse
    {
        $request->validate([
            'facultad' => ['required', 'string', Rule::in(self::FACULTADES)],
        ]);

        $usuario = $request->user();

        if (!in_array($usuario->estado_repartidor, ['no_postulado', 'rechazado'])) {
            return response()->json([
                'message' => 'No puedes postular en tu estado actual.',
            ], 422);
        }

        $usuario->update([
            'facultad'          => $request->facultad,
            'estado_repartidor' => 'pendiente',
        ]);

        // Pelado, como auth/me y completar-perfil. El 'message' que iba aquí lo
        // ignoraba el cliente, que pone su propio texto en pantalla.
        return response()->json($usuario->fresh());
    }

    public function misLiquidaciones(Request $request): JsonResponse
    {
        $liquidaciones = $request->user()
            ->liquidaciones()
            ->orderBy('created_at', 'desc')
            ->get();

        return response()->json($liquidaciones);
    }
}
