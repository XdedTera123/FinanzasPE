package pe.finanzaspe.app.presentation.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import pe.finanzaspe.app.domain.review.normalizeMerchant
import pe.finanzaspe.app.ui.theme.FinanzasTheme
import pe.finanzaspe.app.util.MoneyFormatter

fun categoryEmoji(name: String?): String = when (normalizeMerchant(name.orEmpty())) {
    "comida" -> "🍽️"
    "transporte" -> "🚌"
    "compras" -> "🛍️"
    "entretenimiento" -> "🎬"
    "servicios" -> "💡"
    "salud" -> "💊"
    "sueldo" -> "💼"
    "yape recibido" -> "📲"
    "transferencia" -> "🏦"
    "sin clasificar", "" -> "❔"
    else -> "📦"
}

private val palette = listOf(
    Color(0xFF6366F1), Color(0xFF0EA5E9), Color(0xFFF59E0B), Color(0xFFEC4899),
    Color(0xFF10B981), Color(0xFF8B5CF6), Color(0xFFEF4444), Color(0xFF14B8A6)
)

fun categoryColor(name: String?): Color = palette[(normalizeMerchant(name.orEmpty()).hashCode() and 0x7fffffff) % palette.size]

@Composable
fun CategoryAvatar(name: String?, size: Dp = 40.dp) {
    Box(
        modifier = Modifier.size(size).background(categoryColor(name).copy(alpha = 0.16f), CircleShape),
        contentAlignment = Alignment.Center
    ) { Text(categoryEmoji(name), fontSize = (size.value * 0.45f).sp) }
}

@Composable
fun SignedAmount(type: String, cents: Long, modifier: Modifier = Modifier, large: Boolean = false) {
    val income = type == "INCOME"
    Text(
        (if (income) "+" else "-") + MoneyFormatter.pen(cents),
        modifier = modifier,
        color = if (income) FinanzasTheme.colors.positive else MaterialTheme.colorScheme.onSurface,
        style = if (large) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1
    )
}

/** Fila estandar: icono, titulo, detalle y monto. */
@Composable
fun MoneyRow(
    category: String?,
    title: String,
    subtitle: String,
    type: String,
    cents: Long,
    modifier: Modifier = Modifier,
    leading: @Composable (() -> Unit)? = null
) {
    Row(
        modifier = modifier.fillMaxWidth().padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        leading?.invoke()
        CategoryAvatar(category)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        SignedAmount(type, cents)
    }
}

@Composable
fun ScreenHeader(title: String, subtitle: String? = null, actions: @Composable RowScope.() -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            subtitle?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium) }
        }
        actions()
    }
}

@Composable
fun GroupLabel(text: String, modifier: Modifier = Modifier, trailing: String? = null) {
    Row(modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        trailing?.let { Text(it, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}
