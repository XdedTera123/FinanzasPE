package pe.finanzaspe.app.domain.model

fun categoryTypeLabel(type: String): String {
    return when (type) {
        "EXPENSE" -> "Gasto"
        "INCOME" -> "Ingreso"
        "BOTH" -> "Ambos"
        else -> type.ifBlank { "Sin tipo" }
    }
}

val CategoryTypeOptions = listOf(
    "EXPENSE" to "Gasto",
    "INCOME" to "Ingreso",
    "BOTH" to "Ambos"
)
