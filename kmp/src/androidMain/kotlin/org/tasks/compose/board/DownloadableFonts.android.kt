package org.tasks.compose.board

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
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
internal actual fun downloadableFontsSupported(): Boolean {
    val context = LocalContext.current
    return providerAvailable
        ?: (context.packageManager.resolveContentProvider(AUTHORITY, 0) != null)
            .also { providerAvailable = it }
}

internal actual fun googleFontFamily(name: String): FontFamily? {
    val font = GoogleFont(name)
    return FontFamily(
        Font(googleFont = font, fontProvider = provider, weight = FontWeight.Normal),
        Font(googleFont = font, fontProvider = provider, weight = FontWeight.Bold),
    )
}
