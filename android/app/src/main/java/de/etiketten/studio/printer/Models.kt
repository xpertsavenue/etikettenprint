package de.etiketten.studio.printer

data class PrinterModel(
    /** Prefix of the Bluetooth name, mostly 4 characters. */
    val sn: String,
    /** Decides which driver class speaks to the printer. */
    val type: String,
    /** Name printed on the device; the type where the table has none. */
    val displayName: String,
    val deriveName: String,
    val series: String,
    /** The printer can measure its paper (original: supportPaperLearn); the A421 cannot. */
    val paperLearn: Boolean = false,
)

/** Model table of the original app; [json] is the content of `assets/printers.json`. */
class PrinterModels(json: String) {
    // shortcut: reads only flat objects with unescaped string values (org.json is a stub in JVM tests);
    // switch to a real JSON parser if the table ever needs more than that.
    val all: List<PrinterModel> = OBJECT.findAll(json).map { obj ->
        val f = FIELD.findAll(obj.value).associate { it.groupValues[1] to it.groupValues[2] }
        val type = f.getValue("type")
        PrinterModel(f.getValue("sn"), type, f["displayName"].orEmpty().ifEmpty { type }, f["deriveName"].orEmpty(), f["series"].orEmpty(), f["paperLearn"] == "true")
    }.toList()

    /** The entry whose `sn` starts the Bluetooth name (longest wins), or null for unknown printers. */
    fun forBluetoothName(name: String): PrinterModel? =
        all.filter { it.sn.isNotEmpty() && name.startsWith(it.sn) }.maxByOrNull { it.sn.length }

    private companion object {
        val OBJECT = Regex("""\{[^{}]*\}""")
        val FIELD = Regex(""""(\w+)"\s*:\s*"([^"\\]*)"""")
    }
}
