package com.afkeyboard.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldColors
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.afkeyboard.R

/** Canonical Light (Grey) and Dark (Charcoal) brand tokens from docs/mockups/README.md. */
@Immutable
data class AFColors(
    val windowBackground: Color,
    val windowBorder: Color,
    val surface: Color,
    val cardBackground: Color,
    val inputBackground: Color,
    val inputBorder: Color,
    val keyBase: Color,
    val keyEdge: Color,
    val primaryInk: Color,
    val mutedText: Color,
    val listeningLed: Color, // orange means ONLY listening
    val idleLed: Color,
    val primaryButtonBackground: Color,
    val primaryButtonForeground: Color,
    val secondaryButtonBackground: Color,
    val successBackground: Color,
    val successForeground: Color,
    val errorBackground: Color,
    val errorForeground: Color,
    val errorBorder: Color,
    val noteBackground: Color,
    val noteForeground: Color,
)

private val LightAFColors = AFColors(
    windowBackground = Color(0xFFE4E7EA),
    windowBorder = Color(0xFFC2C8CF),
    surface = Color(0xFFF6F7F8),
    cardBackground = Color(0xFFF6F7F8),
    inputBackground = Color(0xFFFFFFFF),
    inputBorder = Color(0xFFCDD2D7),
    keyBase = Color(0xFFCDD2D7),
    keyEdge = Color(0xFFB3BAC1),
    primaryInk = Color(0xFF23282D),
    mutedText = Color(0xFF525B64),
    listeningLed = Color(0xFFE54D12),
    idleLed = Color(0xFFC2C8CF),
    primaryButtonBackground = Color(0xFF1F2428),
    primaryButtonForeground = Color(0xFFF6F7F8),
    secondaryButtonBackground = Color(0xFFE4E7EA),
    successBackground = Color(0xFFE3F3E8),
    successForeground = Color(0xFF166534),
    errorBackground = Color(0xFFFDECEC),
    errorForeground = Color(0xFFB42318),
    errorBorder = Color(0xFFB42318),
    noteBackground = Color(0xFFDDE7F2),
    noteForeground = Color(0xFF1E3A5F),
)

private val DarkAFColors = AFColors(
    windowBackground = Color(0xFF202427),
    windowBorder = Color(0xFF343A3F),
    surface = Color(0xFF343A3F),
    cardBackground = Color(0xFF2B3035),
    inputBackground = Color(0xFF202427),
    inputBorder = Color(0xFF3D444B),
    keyBase = Color(0xFF111416),
    keyEdge = Color(0xFF000000),
    primaryInk = Color(0xFFF0F2F3),
    mutedText = Color(0xFFADB5BC),
    listeningLed = Color(0xFFFF6A2B),
    idleLed = Color(0xFF4A5259),
    primaryButtonBackground = Color(0xFFF0F2F3),
    primaryButtonForeground = Color(0xFF202427),
    secondaryButtonBackground = Color(0xFF343A3F),
    successBackground = Color(0xFF173524),
    successForeground = Color(0xFF6EE7A0),
    errorBackground = Color(0xFF3B1B1D),
    errorForeground = Color(0xFFFF9494),
    errorBorder = Color(0xFFC42B2B),
    noteBackground = Color(0xFF243447),
    noteForeground = Color(0xFFD6E6F7),
)

val LocalAFColors = staticCompositionLocalOf { LightAFColors }

val FamiljenGrotesk = FontFamily(
    Font(R.font.familjen_grotesk_regular, FontWeight.Normal),
    Font(R.font.familjen_grotesk_medium, FontWeight.Medium),
    Font(R.font.familjen_grotesk_semibold, FontWeight.SemiBold),
    Font(R.font.familjen_grotesk_bold, FontWeight.Bold),
)

private val BaseTypography = Typography()
private val AFTypography = Typography(
    displayLarge = BaseTypography.displayLarge.copy(fontFamily = FamiljenGrotesk),
    displayMedium = BaseTypography.displayMedium.copy(fontFamily = FamiljenGrotesk),
    displaySmall = BaseTypography.displaySmall.copy(fontFamily = FamiljenGrotesk),
    headlineLarge = BaseTypography.headlineLarge.copy(fontFamily = FamiljenGrotesk, fontWeight = FontWeight.Bold),
    headlineMedium = BaseTypography.headlineMedium.copy(fontFamily = FamiljenGrotesk, fontWeight = FontWeight.Bold),
    headlineSmall = BaseTypography.headlineSmall.copy(fontFamily = FamiljenGrotesk, fontWeight = FontWeight.SemiBold),
    titleLarge = BaseTypography.titleLarge.copy(fontFamily = FamiljenGrotesk, fontWeight = FontWeight.SemiBold),
    titleMedium = BaseTypography.titleMedium.copy(fontFamily = FamiljenGrotesk, fontWeight = FontWeight.SemiBold),
    titleSmall = BaseTypography.titleSmall.copy(fontFamily = FamiljenGrotesk, fontWeight = FontWeight.Medium),
    bodyLarge = BaseTypography.bodyLarge.copy(fontFamily = FamiljenGrotesk),
    bodyMedium = BaseTypography.bodyMedium.copy(fontFamily = FamiljenGrotesk),
    bodySmall = BaseTypography.bodySmall.copy(fontFamily = FamiljenGrotesk),
    labelLarge = BaseTypography.labelLarge.copy(fontFamily = FamiljenGrotesk, fontWeight = FontWeight.SemiBold),
    labelMedium = BaseTypography.labelMedium.copy(fontFamily = FamiljenGrotesk, fontWeight = FontWeight.Medium),
    labelSmall = BaseTypography.labelSmall.copy(fontFamily = FamiljenGrotesk, fontWeight = FontWeight.Medium),
)

@Composable
fun AFKeyboardTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val afColors = if (darkTheme) DarkAFColors else LightAFColors
    val materialScheme = if (darkTheme) {
        darkColorScheme(
            primary = afColors.primaryButtonBackground,
            onPrimary = afColors.primaryButtonForeground,
            secondary = afColors.secondaryButtonBackground,
            onSecondary = afColors.primaryInk,
            secondaryContainer = afColors.surface,
            onSecondaryContainer = afColors.primaryInk,
            background = afColors.windowBackground,
            onBackground = afColors.primaryInk,
            surface = afColors.cardBackground,
            onSurface = afColors.primaryInk,
            surfaceVariant = afColors.surface,
            onSurfaceVariant = afColors.mutedText,
            outline = afColors.inputBorder,
            outlineVariant = afColors.windowBorder,
            error = afColors.errorForeground,
            onError = afColors.errorBackground,
            errorContainer = afColors.errorBackground,
            onErrorContainer = afColors.errorForeground,
        )
    } else {
        lightColorScheme(
            primary = afColors.primaryButtonBackground,
            onPrimary = afColors.primaryButtonForeground,
            secondary = afColors.secondaryButtonBackground,
            onSecondary = afColors.primaryInk,
            secondaryContainer = afColors.windowBackground,
            onSecondaryContainer = afColors.primaryInk,
            background = afColors.windowBackground,
            onBackground = afColors.primaryInk,
            surface = afColors.cardBackground,
            onSurface = afColors.primaryInk,
            surfaceVariant = afColors.surface,
            onSurfaceVariant = afColors.mutedText,
            outline = afColors.inputBorder,
            outlineVariant = afColors.windowBorder,
            error = afColors.errorForeground,
            onError = Color.White,
            errorContainer = afColors.errorBackground,
            onErrorContainer = afColors.errorForeground,
        )
    }

    CompositionLocalProvider(LocalAFColors provides afColors) {
        MaterialTheme(
            colorScheme = materialScheme,
            typography = AFTypography,
            content = content,
        )
    }
}

enum class BannerKind { SUCCESS, ERROR, NOTE }

data class BannerMessage(val text: String, val kind: BannerKind)

@Composable
fun AFScreenColumn(
    title: String,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = LocalAFColors.current
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.headlineMedium,
            color = colors.primaryInk,
            modifier = Modifier.semantics { heading() },
        )
        content()
    }
}

@Composable
fun afTextFieldColors(): TextFieldColors {
    val colors = LocalAFColors.current
    return OutlinedTextFieldDefaults.colors(
        focusedContainerColor = colors.inputBackground,
        unfocusedContainerColor = colors.inputBackground,
        focusedBorderColor = colors.primaryInk,
        unfocusedBorderColor = colors.inputBorder,
        errorBorderColor = colors.errorBorder,
        errorSupportingTextColor = colors.errorForeground,
        errorLabelColor = colors.errorForeground,
    )
}

@Composable
fun AFCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = LocalAFColors.current
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = colors.cardBackground,
        border = BorderStroke(1.dp, colors.windowBorder),
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content,
        )
    }
}

@Composable
fun AFBadge(
    text: String,
    kind: BannerKind,
    modifier: Modifier = Modifier,
) {
    val colors = LocalAFColors.current
    val (bg, fg) = when (kind) {
        BannerKind.SUCCESS -> colors.successBackground to colors.successForeground
        BannerKind.ERROR -> colors.errorBackground to colors.errorForeground
        BannerKind.NOTE -> colors.noteBackground to colors.noteForeground
    }
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(999.dp),
        color = bg,
    ) {
        Text(
            text = text,
            color = fg,
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
        )
    }
}

@Composable
fun AFBanner(
    message: BannerMessage,
    modifier: Modifier = Modifier,
) {
    val colors = LocalAFColors.current
    val (bg, fg, border) = when (message.kind) {
        BannerKind.SUCCESS -> Triple(colors.successBackground, colors.successForeground, colors.successForeground.copy(alpha = 0.25f))
        BannerKind.ERROR -> Triple(colors.errorBackground, colors.errorForeground, colors.errorBorder)
        BannerKind.NOTE -> Triple(colors.noteBackground, colors.noteForeground, colors.noteForeground.copy(alpha = 0.25f))
    }
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .semantics { liveRegion = LiveRegionMode.Polite },
        shape = RoundedCornerShape(10.dp),
        color = bg,
        border = BorderStroke(1.dp, border),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = message.text,
                color = fg,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

@Composable
fun AFPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val colors = LocalAFColors.current
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.heightIn(min = 48.dp),
        shape = RoundedCornerShape(10.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = colors.primaryButtonBackground,
            contentColor = colors.primaryButtonForeground,
            disabledContainerColor = colors.windowBorder,
            disabledContentColor = colors.mutedText,
        ),
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
    ) {
        Text(text = text, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
fun AFSecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val colors = LocalAFColors.current
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.heightIn(min = 48.dp),
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, colors.windowBorder),
        colors = ButtonDefaults.buttonColors(
            containerColor = colors.secondaryButtonBackground,
            contentColor = colors.primaryInk,
            disabledContainerColor = colors.windowBackground,
            disabledContentColor = colors.mutedText,
        ),
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
    ) {
        Text(text = text, style = MaterialTheme.typography.labelLarge)
    }
}
