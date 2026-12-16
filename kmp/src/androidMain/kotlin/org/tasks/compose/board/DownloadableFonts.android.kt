package org.tasks.compose.board

import android.graphics.Typeface
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.Typeface as ComposeTypeface
import androidx.compose.ui.text.googlefonts.Font
import androidx.compose.ui.text.googlefonts.GoogleFont
import org.tasks.kmp.R

private const val AUTHORITY = "com.google.android.gms.fonts"

private val provider = GoogleFont.Provider(
    providerAuthority = AUTHORITY,
    providerPackage = "com.google.android.gms",
    certificates = R.array.com_google_android_gms_fonts_certs,
)

private var providerAvailable: Boolean? = null

@Composable
internal actual fun boardFontSources(): BoardFontSources {
    val context = LocalContext.current
    val downloadable = providerAvailable
        ?: (context.packageManager.resolveContentProvider(AUTHORITY, 0) != null)
            .also { providerAvailable = it }
    return BoardFontSources(googleFonts = downloadable, installedFonts = !downloadable)
}

internal actual fun googleFontFamily(name: String): FontFamily? {
    val font = GoogleFont(name)
    return FontFamily(
        Font(googleFont = font, fontProvider = provider, weight = FontWeight.Normal),
        Font(googleFont = font, fontProvider = provider, weight = FontWeight.Bold),
    )
}

internal actual fun installedFontFamily(names: List<String>): FontFamily? {
    val fallback = Typeface.create(null as String?, Typeface.NORMAL)
    return names
        .firstNotNullOfOrNull { name ->
            Typeface.create(name, Typeface.NORMAL).takeIf { it != fallback }
        }
        ?.let { FontFamily(ComposeTypeface(it)) }
}
