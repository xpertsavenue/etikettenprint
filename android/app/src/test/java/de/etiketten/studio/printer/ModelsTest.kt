package de.etiketten.studio.printer

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ModelsTest {
    // Gradle runs unit tests in the module directory.
    private val models = PrinterModels(File("src/main/assets/printers.json").readText())

    @Test fun a421IsFoundByItsBluetoothName() {
        val m = models.forBluetoothName("Q828G63R7830146")!!
        assertEquals(PrinterModel("Q828", "M108TA", "A421", "A421", "M110"), m)
        assertEquals("A421", models.forBluetoothName("Q918XYZ")!!.displayName)
    }

    @Test fun paperLearningFollowsTheOriginal() {
        assertEquals(false, models.forBluetoothName("Q828G63R7830146")!!.paperLearn)
        assertEquals(true, models.forBluetoothName("Q062ABC")!!.paperLearn)
    }

    @Test fun readsTheWholeTable() {
        assertEquals(273, models.all.size)
        assertEquals(273, models.all.map { it.sn }.toSet().size)
        assertEquals(emptyList<PrinterModel>(), models.all.filter { it.type.isEmpty() || it.series.isEmpty() })
    }

    @Test fun shorterAndLongerPrefixesWork() {
        assertEquals("D68", models.forBluetoothName("D68-1234")!!.type)
        assertEquals("PM-201", models.forBluetoothName("PM-201-1234")!!.type)
    }

    @Test fun missingDisplayNameFallsBackToType() {
        assertEquals("M110", models.forBluetoothName("Q002A1")!!.displayName)
    }

    @Test fun unknownNamesGiveNull() {
        for (name in listOf("", "Q82", "JBL Flip 5")) assertNull(name, models.forBluetoothName(name))
    }
}
