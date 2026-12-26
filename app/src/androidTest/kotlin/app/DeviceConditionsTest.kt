package com.precipite.spectra.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * What this side of the refresh decision still owns: the device's conditions.
 * Core holds the clock, plans the cadence and runs both loops.
 */
@RunWith(AndroidJUnit4::class)
class DeviceConditionsTest {
    @Test
    fun pricesAreWantedOnlyOnTheHomeTab() = withIsolatedAppState {
        assertEquals(MainAppTab.HOME, app.navigator.selectedTab)
        assertTrue(app.deviceConditions().wantsPriceRefresh)
        for (tab in MainAppTab.entries.filter { it != MainAppTab.HOME }) {
            app.navigator.selectTab(tab)
            assertFalse(tab.name, app.deviceConditions().wantsPriceRefresh)
        }
        app.navigator.selectTab(MainAppTab.HOME)
        assertTrue(app.deviceConditions().wantsPriceRefresh)
    }

    @Test
    fun coreIsToldWhetherTheAppIsInFront() = withIsolatedAppState {
        assertTrue(app.deviceConditions().appIsActive)
        app.setAppIsActive(false)
        assertFalse(app.deviceConditions().appIsActive)
        app.setAppIsActive(true)
        assertTrue(app.deviceConditions().appIsActive)
    }
}
