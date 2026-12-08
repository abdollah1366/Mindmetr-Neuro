package ir.mindmetr.neuro.design

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val Light = lightColorScheme(
    primary = Color(0xFF00665F), onPrimary = Color.White,
    secondary = Color(0xFF234465), background = Color(0xFFF4F8F8),
    surface = Color(0xFFFFFFFF), onSurface = Color(0xFF122C40),
    surfaceVariant = Color(0xFFDAE8E8), onSurfaceVariant = Color(0xFF324B57),
)
private val Dark = darkColorScheme(
    primary = Color(0xFF79DACF), onPrimary = Color(0xFF003731),
    secondary = Color(0xFFACCBEA), background = Color(0xFF0C1925),
    surface = Color(0xFF10232F), onSurface = Color(0xFFE0EDF1),
    surfaceVariant = Color(0xFF233F49), onSurfaceVariant = Color(0xFFC5D8DB),
)

@Composable
fun NeuroTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (dark) Dark else Light, content = content)
}

@Composable
fun SectionCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge)
            content()
        }
    }
}
