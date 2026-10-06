package ec.uleam.fcvt.agromarket.util

// RESPALDO, no fuente de verdad: la lista real llega de GET facultades, que
// expone AuthController::FACULTADES. Esto solo se usa si esa llamada falla,
// para que nadie se quede sin poder postular.
// Solo el campus principal de Manta; las extensiones son sedes distintas.
val FACULTADES_RESPALDO = listOf(
    "Facultad Ciencias de la Salud",
    "Facultad Ciencias Administrativas, Contables y Comercio",
    "Facultad de Educación, Turismo, Artes y Humanidades",
    "Facultad Ingeniería, Industria y Construcción",
    "Facultad Ciencias de la Vida y Tecnologías",
    "Facultad Ciencias Sociales, Derecho y Bienestar"
)