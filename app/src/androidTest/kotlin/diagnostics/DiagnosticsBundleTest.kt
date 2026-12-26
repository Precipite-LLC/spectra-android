package com.precipite.spectra.diagnostics

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.precipite.spectra.app.withIsolatedAppState
import com.precipite.spectra.models.ChainCatalog
import com.precipite.spectra.models.id
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * The file the app shares is core's bundle with every network's document in
 * it, and the cache holds no export but the newest: an older one would keep
 * its addresses there.
 */
@RunWith(AndroidJUnit4::class)
class DiagnosticsBundleTest {
    @Test
    fun theExportIsCoresBundleAndTheOnlyOneKept() = withIsolatedAppState {
        val directory = File(app.context.cacheDir, "diagnostics")
        directory.mkdirs()
        File(directory, "spectra-diagnostics-earlier.json").writeText("{}")
        val file = app.exportDiagnosticsBundle()
        try {
            assertEquals(listOf(file), directory.listFiles()?.toList())
            val bundle = JSONObject(file.readText())
            val environment = bundle.getJSONObject("environment")
            assertTrue(environment.getString("osVersion").isNotEmpty())
            assertEquals(0, environment.getInt("walletCount"))
            assertEquals(
                ChainCatalog.all.map { it.id }.toSet(),
                bundle.getJSONObject("chainDiagnosticsJson").keys().asSequence().toSet(),
            )
        } finally {
            file.delete()
        }
    }
}
