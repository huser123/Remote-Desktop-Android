package hu.tavasztal.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val light = lightColorScheme(
    primary = Color(0xFF1E5A80), onPrimary = Color.White,
    primaryContainer = Color(0xFFCFE4F3), onPrimaryContainer = Color(0xFF0B2C41),
    secondary = Color(0xFF8A5A00), onSecondary = Color.White,
    secondaryContainer = Color(0xFFFBE3B4), onSecondaryContainer = Color(0xFF3A2600),
    tertiary = Color(0xFF2E6B4F), onTertiary = Color.White,
    tertiaryContainer = Color(0xFFC9EBD8), onTertiaryContainer = Color(0xFF0C3322),
    background = Color(0xFFF5F7F9), onBackground = Color(0xFF16202A),
    surface = Color(0xFFF5F7F9), onSurface = Color(0xFF16202A),
    surfaceVariant = Color(0xFFDFE6EC), onSurfaceVariant = Color(0xFF46545F),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFFFFFFF), surfaceContainer = Color(0xFFECF0F4),
    surfaceContainerHigh = Color(0xFFE6EBF0), surfaceContainerHighest = Color(0xFFDFE6EC),
    outline = Color(0xFF75838E), outlineVariant = Color(0xFFC6D0D8),
)

private val dark = darkColorScheme(
    primary = Color(0xFF93C9EE), onPrimary = Color(0xFF06314B),
    primaryContainer = Color(0xFF1C4A68), onPrimaryContainer = Color(0xFFD3E9F8),
    secondary = Color(0xFFF2B33D), onSecondary = Color(0xFF3F2A00),
    secondaryContainer = Color(0xFF5A3F06), onSecondaryContainer = Color(0xFFFFE1A8),
    tertiary = Color(0xFF8FD3B0), onTertiary = Color(0xFF07371F),
    tertiaryContainer = Color(0xFF1F5039), onTertiaryContainer = Color(0xFFC9EBD8),
    background = Color(0xFF0F161C), onBackground = Color(0xFFE2E8ED),
    surface = Color(0xFF0F161C), onSurface = Color(0xFFE2E8ED),
    surfaceVariant = Color(0xFF2A3640), onSurfaceVariant = Color(0xFFB4C1CB),
    surfaceContainerLowest = Color(0xFF0A1015), surfaceContainerLow = Color(0xFF172029), surfaceContainer = Color(0xFF1B2630),
    surfaceContainerHigh = Color(0xFF24313C), surfaceContainerHighest = Color(0xFF2D3B47),
    outline = Color(0xFF85939E), outlineVariant = Color(0xFF394650),
)

@Composable
fun AppTheme(darkMode: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) =
    MaterialTheme(colorScheme = if (darkMode) dark else light, content = content)
