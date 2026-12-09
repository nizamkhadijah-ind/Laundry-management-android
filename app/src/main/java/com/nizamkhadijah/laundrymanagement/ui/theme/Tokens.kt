package com.nizamkhadijah.laundrymanagement.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

@Immutable
data class SemanticColors(
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val surface: Color,
    val surfaceElevated: Color,
    val background: Color,
    val navBackground: Color,
    val navActiveIndicator: Color,
    val navActiveContent: Color,
    val navInactive: Color,
    val navDivider: Color,
    val border: Color,
    val divider: Color,
    val disabledContainer: Color,
    val disabledContent: Color,
    val success: Color,
    val successContainer: Color,
    val onSuccessContainer: Color,
    val warning: Color,
    val warningContainer: Color,
    val onWarningContainer: Color,
    val info: Color,
    val infoContainer: Color,
    val onInfoContainer: Color,
    val error: Color,
    val errorContainer: Color,
    val onErrorContainer: Color
)

val LightSemanticColors = SemanticColors(
    textPrimary = TextPrimary,
    textSecondary = TextSecondary,
    textMuted = TextMuted,
    surface = SurfaceWhite,
    surfaceElevated = SurfaceElevated,
    background = AppBackground,
    navBackground = NavBackgroundElectricBlue,
    navActiveIndicator = NavActiveIndicatorWhite,
    navActiveContent = NavActiveContentElectricBlue,
    navInactive = NavInactiveWhite,
    navDivider = NavDividerOnElectricBlue,
    border = BorderSubtle,
    divider = DividerSubtle,
    disabledContainer = DisabledContainer,
    disabledContent = DisabledContent,
    success = SuccessColor,
    successContainer = SuccessContainer,
    onSuccessContainer = OnSuccessContainer,
    warning = WarningColor,
    warningContainer = WarningContainer,
    onWarningContainer = OnWarningContainer,
    info = InfoColor,
    infoContainer = InfoContainer,
    onInfoContainer = OnInfoContainer,
    error = ErrorColor,
    errorContainer = ErrorContainerColor,
    onErrorContainer = OnErrorContainerColor
)

@Immutable
data class LaundryGradients(
    val primary: Brush,
    val primaryBlue: Brush,
    val secondaryViolet: Brush,
    val infoCyan: Brush,
    val softAccentTint: Brush
)

val DefaultLaundryGradients = LaundryGradients(
    primary = Brush.linearGradient(
        colors = listOf(ElectricBlue, RoyalViolet)
    ),
    primaryBlue = Brush.linearGradient(
        colors = listOf(ElectricBlue, ElectricBlueLightEnd)
    ),
    secondaryViolet = Brush.linearGradient(
        colors = listOf(RoyalViolet, RoyalVioletLightEnd)
    ),
    infoCyan = Brush.linearGradient(
        colors = listOf(AquaCyan, AquaCyanLightEnd)
    ),
    softAccentTint = Brush.linearGradient(
        colors = listOf(
            ElectricBlue.copy(alpha = 0.08f),
            RoyalViolet.copy(alpha = 0.08f)
        )
    )
)

@Immutable
data class LaundrySpacing(
    val xxs: Dp = 4.dp,
    val xs: Dp = 8.dp,
    val sm: Dp = 12.dp,
    val md: Dp = 16.dp,
    val lg: Dp = 20.dp,
    val xl: Dp = 24.dp,
    val xxl: Dp = 32.dp
)

val DefaultLaundrySpacing = LaundrySpacing()

@Immutable
data class LaundryElevation(
    val none: Dp = 0.dp,
    val card: Dp = 2.dp,
    val floating: Dp = 4.dp
)

val DefaultLaundryElevation = LaundryElevation()

@Immutable
data class LaundryDesignShapes(
    val badge: Shape = RoundedCornerShape(8.dp),
    val button: Shape = RoundedCornerShape(14.dp),
    val input: Shape = RoundedCornerShape(14.dp),
    val card: Shape = RoundedCornerShape(20.dp),
    val heroCard: Shape = RoundedCornerShape(22.dp)
)

val DefaultLaundryDesignShapes = LaundryDesignShapes()
