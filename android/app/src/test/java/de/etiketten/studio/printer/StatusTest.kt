package de.etiketten.studio.printer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StatusTest {
    private val a421 = PrinterModel("Q828", "M108TA", "A421", "", "")
    private fun items(s: PrinterStatus) = statusItems(s).map { it.kind to it.tone }

    @Test fun disconnectedIsOneErrorBanner() {
        assertEquals(listOf(StatusKind.Disconnected to Tone.Error), items(PrinterStatus()))
        assertTrue(statusItems(PrinterStatus()).single().text.contains("Neu verbinden"))
    }

    @Test fun readyShowsModelAndBattery() {
        val s = statusItems(PrinterStatus(connected = true, model = a421, battery = 88, paper = true, coverOpen = false, overheated = false))
        assertEquals(listOf("A421 bereit", "Akku 88 %"), s.map { it.text })
        assertTrue(s.all { it.tone == Tone.Ok })
    }

    @Test fun lowBatteryAndChargingAreTheOneHint() {
        assertEquals(listOf(StatusKind.Ready to Tone.Ok, StatusKind.Battery to Tone.Hint), items(PrinterStatus(connected = true, battery = 19)))
        assertEquals(listOf(StatusKind.Ready to Tone.Ok, StatusKind.Battery to Tone.Ok), items(PrinterStatus(connected = true, battery = 20)))
        assertEquals(listOf(StatusKind.Ready to Tone.Ok, StatusKind.Charging to Tone.Hint), items(PrinterStatus(connected = true, battery = 5, charging = true)))
        assertEquals(listOf(StatusKind.Ready to Tone.Ok), items(PrinterStatus(connected = true)))
    }

    @Test fun problemsComeFirstAndSayWhatToDo() {
        val s = statusItems(PrinterStatus(connected = true, model = a421, coverOpen = true, paper = false, overheated = true))
        assertEquals(listOf(StatusKind.Cover, StatusKind.Paper, StatusKind.Heat, StatusKind.Ready), s.map { it.kind })
        assertEquals(listOf("Deckel offen – Deckel schließen", "Kein Papier – Etikettenrolle einlegen", "Drucker zu heiß – kurz warten", "A421 verbunden"), s.map { it.text })
    }

    @Test fun deviceSettingsRoundTripAndKeyPerPrinter() {
        val d = DeviceSettings(PaperType.Mark, 12, 4)
        assertEquals(d, DeviceSettings.decode(d.encode()))
        assertEquals(DeviceSettings(), DeviceSettings.decode(DeviceSettings().encode()))
        assertEquals(DeviceSettings(), DeviceSettings.decode(null))
        assertEquals(DeviceSettings(density = 3), DeviceSettings.decode("density=3;paper=Foil;autoOff=99;x"))
        assertNotEquals(DeviceSettings.key("45:EF:22:1C:8B:0B"), DeviceSettings.key("45:EF:22:1C:8B:0C"))
    }

    @Test fun onlyValuesTheUserSetAreSent() {
        val d = M108TADriver()
        assertEquals(emptyList<String>(), DeviceSettings().commands(d).map(::hex))
        assertEquals(listOf("1F 11 0A", "1F 11 02 08"), DeviceSettings(PaperType.Gap, 8).commands(d).map(::hex))
        assertEquals(listOf("1B 4E 07 04"), DeviceSettings(autoOff = 4).commands(d).map(::hex))
        assertEquals(emptyList<String>(), DeviceSettings(PaperType.Gap, 8, 4).commands(GenericEscPosDriver(384, true)))
    }

    private fun hex(b: ByteArray) = b.joinToString(" ") { "%02X".format(it) }
}
