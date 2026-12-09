package com.nizamkhadijah.laundrymanagement.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.dp

val LocalSemanticColors = staticCompositionLocalOf { LightSemanticColors }
val LocalLaundryGradients = staticCompositionLocalOf { DefaultLaundryGradients }
val LocalLaundrySpacing = staticCompositionLocalOf { DefaultLaundrySpacing }
val LocalLaundryElevation = staticCompositionLocalOf { DefaultLaundryElevation }
val LocalLaundryDesignShapes = staticCompositionLocalOf { DefaultLaundryDesignShapes }

private val LightColorScheme = lightColorScheme(
    primary = ElectricBlue,
    onPrimary = ElectricBlueOn,
    primaryContainer = ElectricBlueContainer,
    onPrimaryContainer = ElectricBlueOnContainer,
    secondary = RoyalViolet,
    onSecondary = RoyalVioletOn,
    secondaryContainer = RoyalVioletContainer,
    onSecondaryContainer = RoyalVioletOnContainer,
    tertiary = AquaCyan,
    onTertiary = AquaCyanOn,
    tertiaryContainer = AquaCyanContainer,
    onTertiaryContainer = AquaCyanOnContainer,
    error = ErrorColor,
    onError = OnErrorColor,
    errorContainer = ErrorContainerColor,
    onErrorContainer = OnErrorContainerColor,
    background = AppBackground,
    onBackground = TextPrimary,
    surface = SurfaceWhite,
    onSurface = TextPrimary,
    surfaceVariant = SurfaceMuted,
    onSurfaceVariant = TextSecondary,
    outline = BorderSubtle,
    outlineVariant = DividerSubtle
)

val LaundryShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(26.dp)
)

object LaundryTheme {
    val colors: SemanticColors
        @Composable
        @ReadOnlyComposable
        get() = LocalSemanticColors.current

    val gradients: LaundryGradients
        @Composable
        @ReadOnlyComposable
        get() = LocalLaundryGradients.current

    val spacing: LaundrySpacing
        @Composable
        @ReadOnlyComposable
        get() = LocalLaundrySpacing.current

    val elevation: LaundryElevation
        @Composable
        @ReadOnlyComposable
        get() = LocalLaundryElevation.current

    val shapes: LaundryDesignShapes
        @Composable
        @ReadOnlyComposable
        get() = LocalLaundryDesignShapes.current
}

@Composable
fun LaundryManagementTheme(
    content: @Composable () -> Unit
) {
    CompositionLocalProvider(
        LocalSemanticColors provides LightSemanticColors,
        LocalLaundryGradients provides DefaultLaundryGradients,
        LocalLaundrySpacing provides DefaultLaundrySpacing,
        LocalLaundryElevation provides DefaultLaundryElevation,
        LocalLaundryDesignShapes provides DefaultLaundryDesignShapes
    ) {
        MaterialTheme(
            colorScheme = LightColorScheme,
            typography = LaundryTypography,
            shapes = LaundryShapes,
            content = content
        )
    }
}
