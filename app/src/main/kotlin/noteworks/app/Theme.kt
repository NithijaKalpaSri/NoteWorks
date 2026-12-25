package noteworks.app

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp
import noteworks.core.extOf

private val Light = lightColorScheme(
    primary = Color(0xFF1F5FBF), onPrimary = Color.White, primaryContainer = Color(0xFFD8E5FF), onPrimaryContainer = Color(0xFF001B41),
    secondaryContainer = Color(0xFFDAE4F6), onSecondaryContainer = Color(0xFF121C2B), background = Color(0xFFF8F9FF), surface = Color(0xFFF8F9FF),
    onSurface = Color(0xFF191C21), onSurfaceVariant = Color(0xFF444954), surfaceContainerLow = Color(0xFFF1F4FB), surfaceContainer = Color(0xFFEBEFF7),
    surfaceContainerHigh = Color(0xFFE5E9F2), surfaceContainerHighest = Color(0xFFDFE4ED), outlineVariant = Color(0xFFC4C9D5),
)
private val Dark = darkColorScheme(
    primary = Color(0xFFADC7FF), onPrimary = Color(0xFF002E69), primaryContainer = Color(0xFF123F82), onPrimaryContainer = Color(0xFFD8E5FF),
    secondaryContainer = Color(0xFF364354), onSecondaryContainer = Color(0xFFDAE4F6), background = Color(0xFF111318), surface = Color(0xFF111318),
    onSurface = Color(0xFFE2E5EC), onSurfaceVariant = Color(0xFFC1C6D2), surfaceContainerLow = Color(0xFF191C21), surfaceContainer = Color(0xFF1D2026),
    surfaceContainerHigh = Color(0xFF272B31), surfaceContainerHighest = Color(0xFF32353C), outlineVariant = Color(0xFF444954),
)

/** A soft background with a readable icon or label colour on top. */
@Immutable
class Tint(val back: Color, val front: Color)

private val LightTints = listOf(
    Tint(Color(0xFFD9E6FF), Color(0xFF1B52A8)), Tint(Color(0xFFFFE0C9), Color(0xFF93430A)), Tint(Color(0xFFCFEFDB), Color(0xFF17613C)),
    Tint(Color(0xFFF6DBF1), Color(0xFF843078)), Tint(Color(0xFFF5E6A9), Color(0xFF665200)), Tint(Color(0xFFCBEDF2), Color(0xFF0B5C6A)),
)
private val DarkTints = listOf(
    Tint(Color(0xFF1D3A66), Color(0xFFB5CDFF)), Tint(Color(0xFF55300F), Color(0xFFFFBE8C)), Tint(Color(0xFF17452D), Color(0xFF95DBB2)),
    Tint(Color(0xFF532A4C), Color(0xFFF0B3E5)), Tint(Color(0xFF463A08), Color(0xFFE5CD6D)), Tint(Color(0xFF0E434D), Color(0xFF8AD6E3)),
)

/** Each top-level folder keeps one colour, shared by everything inside it. */
@Composable
fun folderTint(path: String): Tint {
    val n = Math.floorMod(path.substringBefore('/').hashCode(), LightTints.size)
    return (if (isSystemInDarkTheme()) DarkTints else LightTints)[n]
}

@Composable
fun fileTint(path: String): Tint {
    val n = when (extOf(path)) {
        "md", "txt", "doc", "docx" -> 0
        "pdf" -> 1
        "xls", "xlsx", "csv" -> 2
        in IMAGES -> 3
        "ppt", "pptx" -> 4
        else -> 5
    }
    return (if (isSystemInDarkTheme()) DarkTints else LightTints)[n]
}

@Composable
fun NoteWorksTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val context = LocalContext.current
    val base = Typography()
    MaterialTheme(
        // Follows the phone's wallpaper colours on Android 12 and newer.
        colorScheme = when {
            Build.VERSION.SDK_INT >= 31 -> if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            dark -> Dark
            else -> Light
        },
        typography = base.copy(
            headlineLarge = base.headlineLarge.copy(fontWeight = FontWeight.SemiBold),
            titleLarge = base.titleLarge.copy(fontWeight = FontWeight.Medium),
        ),
        shapes = Shapes(medium = RoundedCornerShape(20.dp), large = RoundedCornerShape(28.dp)),
        content = content,
    )
}
