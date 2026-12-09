package com.nizamkhadijah.laundrymanagement.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class DesignSystemTokensTest {

    @Test
    fun `official soft sky blue palette hex codes match design system specification`() {
        assertEquals(Color(0xFF4169F5), ElectricBlue)
        assertEquals(Color(0xFF7952E8), RoyalViolet)
        assertEquals(Color(0xFF19B9D5), AquaCyan)
        assertEquals(Color(0xFFFF8B5E), CoralAccent)
        assertEquals(Color(0xFF20B990), MintSuccess)
        assertEquals(Color(0xFFEAF2FF), AppBackground)
        assertEquals(Color(0xFFDCEAFF), PaleBlueNav)
        assertEquals(Color(0xFF202A40), TextPrimary)
        assertEquals(Color(0xFFFFFFFF), SurfaceWhite)
    }

    @Test
    fun `semantic light tokens map cleanly to soft sky blue and electric blue navigation`() {
        assertEquals(MintSuccess, LightSemanticColors.success)
        assertEquals(CoralAccent, LightSemanticColors.warning)
        assertEquals(AquaCyan, LightSemanticColors.info)
        assertEquals(AppBackground, LightSemanticColors.background)
        assertEquals(ElectricBlue, LightSemanticColors.navBackground)
        assertEquals(SurfaceWhite, LightSemanticColors.navActiveIndicator)
        assertEquals(ElectricBlue, LightSemanticColors.navActiveContent)
        assertEquals(SurfaceWhite, LightSemanticColors.navInactive)
        assertEquals(TextPrimary, LightSemanticColors.textPrimary)
        assertEquals(SurfaceWhite, LightSemanticColors.surface)
    }

    @Test
    fun `gradient, spacing, elevation, and shape tokens are initialized`() {
        assertNotNull(DefaultLaundryGradients.primary)
        assertNotNull(DefaultLaundryGradients.primaryBlue)
        assertNotNull(DefaultLaundryGradients.secondaryViolet)
        assertNotNull(DefaultLaundryGradients.infoCyan)

        assertEquals(4.dp, DefaultLaundrySpacing.xxs)
        assertEquals(8.dp, DefaultLaundrySpacing.xs)
        assertEquals(12.dp, DefaultLaundrySpacing.sm)
        assertEquals(16.dp, DefaultLaundrySpacing.md)
        assertEquals(20.dp, DefaultLaundrySpacing.lg)
        assertEquals(24.dp, DefaultLaundrySpacing.xl)

        assertEquals(0.dp, DefaultLaundryElevation.none)
        assertEquals(2.dp, DefaultLaundryElevation.card)
        assertEquals(4.dp, DefaultLaundryElevation.floating)
    }
}
