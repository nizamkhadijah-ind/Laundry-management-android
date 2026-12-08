package com.nizamkhadijah.laundrymanagement.ui.navigation

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Test

class NavigationLayoutModeTest {

    @Test
    fun `phone portrait uses bottom navigation`() {
        assertEquals(
            NavigationLayoutMode.BOTTOM_BAR,
            resolveNavigationLayoutMode(windowWidth = 360.dp, windowHeight = 800.dp)
        )
        assertEquals(
            NavigationLayoutMode.BOTTOM_BAR,
            resolveNavigationLayoutMode(windowWidth = 412.dp, windowHeight = 915.dp)
        )
    }

    @Test
    fun `tablet portrait always uses bottom navigation`() {
        assertEquals(
            NavigationLayoutMode.BOTTOM_BAR,
            resolveNavigationLayoutMode(windowWidth = 600.dp, windowHeight = 960.dp)
        )
        assertEquals(
            NavigationLayoutMode.BOTTOM_BAR,
            resolveNavigationLayoutMode(windowWidth = 800.dp, windowHeight = 1280.dp)
        )
        assertEquals(
            NavigationLayoutMode.BOTTOM_BAR,
            resolveNavigationLayoutMode(windowWidth = 900.dp, windowHeight = 1400.dp)
        )
    }

    @Test
    fun `phone landscape with narrow width uses bottom navigation`() {
        assertEquals(
            NavigationLayoutMode.BOTTOM_BAR,
            resolveNavigationLayoutMode(windowWidth = 480.dp, windowHeight = 360.dp)
        )
    }

    @Test
    fun `phone landscape with wide width adapts to compact rail`() {
        assertEquals(
            NavigationLayoutMode.RAIL,
            resolveNavigationLayoutMode(windowWidth = 800.dp, windowHeight = 360.dp)
        )
    }

    @Test
    fun `tablet landscape with adequate space uses rail`() {
        assertEquals(
            NavigationLayoutMode.RAIL,
            resolveNavigationLayoutMode(windowWidth = 768.dp, windowHeight = 600.dp)
        )
        assertEquals(
            NavigationLayoutMode.EXTENDED_RAIL,
            resolveNavigationLayoutMode(windowWidth = 1280.dp, windowHeight = 800.dp)
        )
    }

    @Test
    fun `tablet landscape with narrow split screen window uses bottom navigation`() {
        assertEquals(
            NavigationLayoutMode.BOTTOM_BAR,
            resolveNavigationLayoutMode(windowWidth = 540.dp, windowHeight = 480.dp)
        )
        assertEquals(
            NavigationLayoutMode.BOTTOM_BAR,
            resolveNavigationLayoutMode(windowWidth = 480.dp, windowHeight = 800.dp)
        )
    }

    @Test
    fun `orientation transitions update mode dynamically`() {
        val portraitMode = resolveNavigationLayoutMode(windowWidth = 800.dp, windowHeight = 1280.dp)
        val landscapeMode = resolveNavigationLayoutMode(windowWidth = 1280.dp, windowHeight = 800.dp)
        val backToPortraitMode = resolveNavigationLayoutMode(windowWidth = 800.dp, windowHeight = 1280.dp)

        assertEquals(NavigationLayoutMode.BOTTOM_BAR, portraitMode)
        assertEquals(NavigationLayoutMode.EXTENDED_RAIL, landscapeMode)
        assertEquals(NavigationLayoutMode.BOTTOM_BAR, backToPortraitMode)
    }
}
