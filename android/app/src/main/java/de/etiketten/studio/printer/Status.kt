package de.etiketten.studio.printer

/** How a status item looks (docs/umsetzungsplan.md D2): secondaryContainer / tertiaryContainer / errorContainer. */
enum class Tone { Ok, Hint, Error }

enum class StatusKind { Ready, Battery, Charging, Cover, Paper, Heat, Disconnected }

data class StatusItem(val kind: StatusKind, val tone: Tone, val text: String)

/** The printer state as the print screen shows it: problems first, at most one hint. */
fun statusItems(s: PrinterStatus): List<StatusItem> {
    if (!s.connected) return listOf(StatusItem(StatusKind.Disconnected, Tone.Error, "Nicht verbunden. Schalte den Drucker ein und tippe auf „Neu verbinden“."))
    val problems = listOfNotNull(
        StatusItem(StatusKind.Cover, Tone.Error, "Deckel offen – Deckel schließen").takeIf { s.coverOpen == true },
        StatusItem(StatusKind.Paper, Tone.Error, "Kein Papier – Etikettenrolle einlegen").takeIf { s.paper == false },
        StatusItem(StatusKind.Heat, Tone.Error, "Drucker zu heiß – kurz warten").takeIf { s.overheated == true },
    )
    val name = s.model?.displayName ?: "Drucker"
    val ready = StatusItem(StatusKind.Ready, Tone.Ok, if (problems.isEmpty()) "$name bereit" else "$name verbunden")
    val battery = when {
        s.charging -> StatusItem(StatusKind.Charging, Tone.Hint, "Drucker lädt")
        s.battery == null -> null
        s.battery < LOW_BATTERY -> StatusItem(StatusKind.Battery, Tone.Hint, "Akku ${s.battery} % – Drucker bald laden")
        else -> StatusItem(StatusKind.Battery, Tone.Ok, "Akku ${s.battery} %")
    }
    return problems + listOfNotNull(ready, battery)
}

const val LOW_BATTERY = 20

/**
 * Settings of one known printer, stored per Bluetooth address; null = keep the printer's own value,
 * so nothing is sent for it (density: §8, the printer's default prints well).
 */
data class DeviceSettings(val paperType: PaperType? = null, val density: Int? = null, val autoOff: Int? = null) {
    fun encode(): String = listOfNotNull(paperType?.let { "paper=${it.name}" }, density?.let { "density=$it" }, autoOff?.let { "autoOff=$it" }).joinToString(";")

    /** The commands for the values the user set. */
    fun commands(d: PrinterDriver): List<ByteArray> =
        listOfNotNull(paperType?.let(d::setPaperType), density?.let(d::setDensity), autoOff?.let(d::setAutoOff)).flatten()

    companion object {
        // shortcut: ranges are not measured yet (§8 points 1 and 5); narrow them once they are.
        val LEVELS = 1..15

        fun key(address: String) = "device.$address"

        /** Reads [encode]'s text; unknown or out-of-range values fall back to the printer's own. */
        fun decode(text: String?): DeviceSettings {
            val m = text.orEmpty().split(';').mapNotNull { p -> p.split('=', limit = 2).takeIf { it.size == 2 }?.let { it[0] to it[1] } }.toMap()
            return DeviceSettings(
                PaperType.entries.firstOrNull { it.name == m["paper"] },
                m["density"]?.toIntOrNull()?.takeIf { it in LEVELS },
                m["autoOff"]?.toIntOrNull()?.takeIf { it in LEVELS },
            )
        }
    }
}
