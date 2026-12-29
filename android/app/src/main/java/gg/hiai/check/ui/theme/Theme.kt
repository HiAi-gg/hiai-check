package gg.hiai.check.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val CheckBg = Color(0xFF0B1115)
val CheckSurface = Color(0xFF121B20)
val CheckControl = Color(0xFF1B272D)
val CheckLine = Color(0xFF30404A)
val CheckBorder = Color(0xFF364650)
val CheckLime = Color(0xFFC6FC72)
val CheckLimeInk = Color(0xFF101418)
val CheckText = Color(0xFFF5F8FA)
val CheckSoft = Color(0xFFB6C4CA)
val CheckWarn = Color(0xFFFFBD75)
val CheckBarOk = Color(0xFF85B998)
val CheckBarFlag = Color(0xFFFFA358)

private val HiAiCheckColorScheme = darkColorScheme(
    primary = CheckLime,
    onPrimary = CheckLimeInk,
    primaryContainer = Color(0xFF283820),
    onPrimaryContainer = CheckLime,
    secondary = CheckBarOk,
    onSecondary = CheckLimeInk,
    background = CheckBg,
    onBackground = CheckText,
    surface = CheckSurface,
    onSurface = CheckText,
    surfaceVariant = CheckControl,
    onSurfaceVariant = CheckSoft,
    outline = CheckLine,
    outlineVariant = CheckBorder,
    error = CheckWarn,
    onError = CheckLimeInk,
)

@Composable
fun HiAiCheckTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = HiAiCheckColorScheme,
        content = content,
    )
}
