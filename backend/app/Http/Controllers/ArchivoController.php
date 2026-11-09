<?php

namespace App\Http\Controllers;

use Illuminate\Http\Request;
use Illuminate\Support\Facades\Storage;
use Symfony\Component\HttpFoundation\BinaryFileResponse;

/**
 * Sirve las imagenes de productos y los comprobantes de pago.
 *
 * Esta ruta se registra en bootstrap/app.php con `then:` y NO en web.php, a
 * proposito: alli le aplicaba el grupo `web` entero y cada imagen arrancaba
 * una sesion, devolvia Set-Cookie y escribia una fila en la tabla `sessions`.
 * Una foto de producto no necesita sesion ni CSRF.
 *
 * Que cambio respecto a la version anterior, y por que importa:
 *
 *  - ANTES hacia Storage::get($path), o sea cargaba el archivo ENTERO en
 *    memoria de PHP y lo devolvia como cadena. Ahora es un BinaryFileResponse,
 *    que lo envia en streaming y encima soporta peticiones por rango.
 *
 *  - ANTES la respuesta llevaba `Cache-Control: no-cache, private` (el valor
 *    por defecto de Laravel) y ningun validador. Sin ETag ni Last-Modified el
 *    cliente no puede revalidar, asi que Coil volvia a DESCARGAR la imagen
 *    entera en cada carga del catalogo. Con datos moviles eso se nota.
 *
 * Lo largo de la cache se decide por carpeta, y no es lo mismo una cosa que
 * la otra: las fotos de producto son publicas, mientras que un comprobante es
 * el justificante de pago de una persona.
 */
class ArchivoController extends Controller
{
    // Un ano. Es seguro porque el nombre del archivo es un ULID generado al
    // subirlo: si la foto de un producto cambia, cambia tambien el nombre, asi
    // que una URL concreta nunca sirve un contenido distinto. Eso es justo lo
    // que significa `immutable`.
    private const CACHE_PRODUCTOS = 31536000;

    public function __invoke(Request $peticion, string $path): BinaryFileResponse
    {
        $disco = Storage::disk('public');

        // Flysystem normaliza la ruta y rechaza los `..`, asi que esta
        // comprobacion es ademas la primera defensa contra el path traversal:
        // la ruta viene de un {path} con `.*`, que acepta cualquier cosa.
        //
        // El try NO es decorativo: ante un `..` Flysystem no devuelve false,
        // LANZA PathTraversalDetected, y sin capturarlo un
        // /archivos/..%2F..%2F.env respondia 500 en vez de 404. No llegaba a
        // servir nada, pero un 500 delata que algo le hizo efecto y ademas
        // llena el log. Un intento de traversal merece el mismo 404 que
        // cualquier archivo que no existe.
        try {
            $existe = $disco->exists($path);
        } catch (\League\Flysystem\FilesystemException $e) {
            abort(404);
        }

        if (! $existe) {
            abort(404);
        }

        // Cinturon y tirantes. A partir de aqui se trabaja con la ruta real
        // del sistema de archivos, fuera ya de Flysystem, asi que se
        // comprueba a mano que siga dentro de la carpeta publica.
        $raiz = realpath($disco->path(''));
        $archivo = realpath($disco->path($path));

        if ($raiz === false || $archivo === false || ! str_starts_with($archivo, $raiz)) {
            abort(404);
        }

        $respuesta = response()->file($archivo, [
            // El tipo se fija a mano en vez de dejar que lo adivine el
            // guesser: para los formatos que sube Filament la tabla es corta y
            // no depende de que fileinfo este compilado en la imagen.
            'Content-Type' => $this->tipoDe($archivo),
        ]);

        // Los dos validadores que faltaban. Con ellos el cliente puede
        // preguntar "¿sigue igual?" y recibir un 304 sin cuerpo.
        $respuesta->setAutoEtag();
        $respuesta->setAutoLastModified();

        if (str_starts_with($path, 'productos/')) {
            $respuesta->setPublic();
            $respuesta->setMaxAge(self::CACHE_PRODUCTOS);
            $respuesta->headers->addCacheControlDirective('immutable');
        } else {
            // Comprobantes de pago: son de una persona concreta, asi que
            // `private` para que ningun intermediario los guarde, y
            // revalidacion siempre. El movil no los muestra; solo el panel.
            $respuesta->setPrivate();
            $respuesta->setMaxAge(0);
            $respuesta->headers->addCacheControlDirective('must-revalidate');
        }

        // Convierte la respuesta en un 304 si el cliente ya tiene la version
        // buena. Symfony NO lo hace solo: hay que pedirselo.
        $respuesta->isNotModified($peticion);

        return $respuesta;
    }

    private function tipoDe(string $archivo): string
    {
        return match (strtolower(pathinfo($archivo, PATHINFO_EXTENSION))) {
            'jpg', 'jpeg' => 'image/jpeg',
            'png'         => 'image/png',
            'webp'        => 'image/webp',
            'gif'         => 'image/gif',
            'pdf'         => 'application/pdf',
            default       => 'application/octet-stream',
        };
    }
}
