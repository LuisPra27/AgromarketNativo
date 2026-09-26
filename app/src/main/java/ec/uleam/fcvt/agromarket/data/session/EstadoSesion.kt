package ec.uleam.fcvt.agromarket.data.session

import ec.uleam.fcvt.agromarket.data.remote.dto.UsuarioDto

sealed interface EstadoSesion {

    data object Cargando : EstadoSesion

    data object SinSesion : EstadoSesion

    data class PerfilIncompleto(val usuario: UsuarioDto) : EstadoSesion

    data class Activa(val usuario: UsuarioDto) : EstadoSesion
}