package org.olcbox.app.ui.sdui

import java.io.File
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** Every screen bundled in the app must pass the same validation the app applies to a downloaded one. */
class BundledScreensTest {
    private val dir = File("src/commonMain/composeResources/files/ui")

    @Test
    fun allBundledScreensParse() {
        val files = dir.listFiles { f -> f.name.endsWith(".json") }.orEmpty()
        assertTrue(files.isNotEmpty(), "no screens found in ${dir.absolutePath}")
        for (f in files) {
            val screen = f.name.removeSuffix(".json")
            assertNotNull(SduiSchema.parse(f.readText(), screen), "$screen.json is rejected by the validator")
        }
    }
}
