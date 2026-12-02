# Umsetzungsplan: Etiketten-App für den A421 (und später weitere Modelle)

Grundlage: [`druckerprotokoll.md`](druckerprotokoll.md) (Druckerschnittstelle, aus der APK gelesen)
und [`../MECHANICS.md`](../MECHANICS.md) (Editor- und Bildverarbeitungswerte aus dem früheren Nachbau).

## Ausgangslage und Entscheidung

In diesem Repository (`C:\Temp\Git\PrinterUniversal`, übernommen aus `C:\Temp\Git\CraftAnything\app`)
gibt es schon einen Nachbau dieser APK:

- **Android-App** `android/` (Kotlin, Jetpack Compose, minSdk 26): Editor mit Text, Zeit, Barcode
  (6 Formate), QR, Formen, 20 Icons, 8 Rahmen, Schriften, 4 Fotomodi, Speichern als JSON,
  Bluetooth-Druck – aber nur mit **generischem** ESC/POS bzw. TSPL (`Printer.kt`), weil das echte
  Protokoll damals unbekannt war.
- Desktop-Version in Rust/egui (`src/`), druckt nur über den Windows-Druckdialog.

**Empfehlung:** Die **Android-App weiterbauen** und ihr eine echte Treiberschicht geben.
Gründe: Der A421 spricht nur Bluetooth Classic (SPP) – das geht auf Android, nicht auf iOS; der
Editor existiert schon; der neue Teil ist im Kern ein Treiber + Status-UI. Der Desktop-Zweig bleibt
unangetastet.

Bewusst **weggelassen** (Kaufkram/Cloud des Originals): Login, VIP/Abo, Google-Billing, KI-Bilder,
Cloud-Vorlagen/-Schriften/-Materialien, Zoho-Chat, Analytics/Werbung, Firmware-Update, WLAN-Konfiguration,
RFID-Papier/Verschlüsselung.

## Arbeitsweise mit Subagenten

- **Repository:** `C:\Temp\Git\PrinterUniversal`, Zweig `main` = geprüfter Stand. Jede Aufgabe läuft auf
  einem eigenen Zweig `aufgabe/<id>` in einem eigenen Worktree. Gemergt wird nur nach Prüfung und dem OK
  des Nutzers, nie durch den Agenten selbst.
- **Koordination:** Eine Hauptsession verteilt die Aufträge, prüft Diff, Build und Tests, lässt ein
  Review laufen und pflegt diese Datei. **Agenten ändern `umsetzungsplan.md` nicht.**
- **Hardware:** A1 und A7 laufen interaktiv mit dem Nutzer, nie unbeaufsichtigt.
- **Wellen:** 1 = A1, A2, D1 · 2 = A3, A5, A6 (1/2/5) · 3 = A4+D2, A6 (3/4) · 4 = A7.

### Status

| Aufgabe | Welle | Stand | Zweig / Session |
|---|---|---|---|
| D0 Design-Basis | – | gemergt | `main` |
| A1 Protokoll-Sonde | 1 | gemergt (Rest: Exemplare > 1 bei A4, schmale Etiketten, Auto-Aus-Einheit) | `main` |
| A2 Treiberschicht | 1 | gemergt (25 Tests) – Typ→Treiber-Zuordnung fehlt noch, macht A3 | `main` |
| D1 Typo & Icons | 1 | gemergt | `main` |
| A3 Verbindung & Status | 2 | gemergt – am Pixel 10 + A421 gedruckt (Gefrierdose 50×30); Druckerliste gefiltert | `main` |
| A5 Größen & Vorlagen | 2 | gemergt (8 Vorlagen, Randlinie = Druckzuschnitt) | `main` |
| A6 Pakete 1, 2, 5 | 3 | gemergt (Icon-Suche, Tabellen, Spiegeln, Barcode-Klartext repariert) | `main` |
| A4 + D2 Drucker-UI | 3 | gemergt – am Pixel 10 + A421: Status, Deckel-Meldung, 2 Exemplare | `main` |
| A6 Pakete 3, 4 | 3 | gestrichen (Entscheidung Nutzer, 2026-11-28) | – |
| A7 Endtest | 4 | bestanden (3 Etiketten), Ergebnis `docs/endtest.md`; Einmessen-Knopf für A421 entfernt | `main` |

Stände: offen · in Arbeit · in Prüfung · gemergt · blockiert (wartet auf …).

### Auftragsvorlage

Jeder Auftrag an einen Agenten folgt diesem Muster (fertige Aufträge: [`auftraege.md`](auftraege.md)):

```
Aufgabe <id>: <Ziel in einem Satz>
Repo: C:\Temp\Git\PrinterUniversal – du arbeitest im eigenen Worktree auf Zweig aufgabe/<id>.
Lesen: docs/umsetzungsplan.md (Abschnitt <id> + „Regeln für alle Aufgaben“), docs/druckerprotokoll.md
       <bei UI zusätzlich: Design-System Xprts Ave, README und Komponenten-READMEs>
Darf ändern: <genaue Dateiliste>. Alles andere nicht, auch nicht docs/umsetzungsplan.md.
Fertig, wenn: <Prüfbefehle und Kriterien aus dem Plan>
Verboten: Druckerbefehle außerhalb §3.1 · neue Abhängigkeiten ohne Rückfrage ·
          adb ohne „-s emulator-5554“ (nie auf echte Geräte) · merge/push · Dateien anderer Aufgaben
Abgabe: Commit(s) auf aufgabe/<id>, dann Bericht in ≤ 5 Zeilen: gemacht · geprüft (Befehle + Ergebnis) · offen
```

Build-Umgebung (Windows): `JAVA_HOME=C:\dev\jdk17`, im Ordner `android`: `./gradlew testDebugUnitTest assembleDebug`.
Emulator: AVD `bauakte` (Android 14) – nur dieses Image ist installiert.

## Design: Xprts Ave

Grundlage ist das Design-System **Xprts Ave** (claude.ai/artifact/QCi9dsXpo3PTta7WLBHk9S): Material 3,
UI-Grün `primary` #006C51 (dunkel #81D7B6), Signal-Amber `tertiary` für Hinweise, Overpass für
Überschriften, Roboto für alles andere, Dunkelmodus Pflicht. Jeder Agent liest vor UI-Arbeit dessen
`README.md` und die Komponenten-READMEs.

**Schon erledigt (D0, 2026-11-28):**

- `android/app/src/main/java/de/etiketten/studio/Theme.kt`: `XprtsAveTheme` mit Hell/Dunkel-Schema
  (Werte 1:1 aus `tokens.json`), Typografie (Display/Headline/Title-Large in Overpass, Rest Roboto),
  `Space.s1…s8` (4-dp-Raster), `BrandGreen`, `LabelPaper`. Formen = M3-Standard (identisch mit den
  Radius-Tokens), daher nicht überschrieben. Kein Dynamic Color.
- `res/font/overpass_variable.ttf` (aus der WOFF2 des Design-Systems, variabel 100–900, SIL OFL).
- Alle hart verdrahteten Farben (`Accent`, `Danger`, `Color(0x…)`, `Color.White/Gray`) in Home-, Editor-,
  Panel- und Druck-Screen auf Farbrollen umgestellt. Arbeitsfläche `surfaceContainer`, Auswahl `primary`,
  Mittellinien beim Verschieben `tertiary` (Amber = Hinweis). Das Etikett selbst bleibt immer weiß
  (`LabelPaper`), weil es echtes Papier zeigt.
- Launcher-Icon: eigenes Etiketten-Symbol bleibt, Farbe jetzt Markengrün #016E53. Das Xprts-Ave-Schild
  ist das Icon der Marken-App und wird hier bewusst nicht verwendet.
- Geprüft: `gradlew assembleDebug` grün; Home und Editor im Emulator (Android 14) hell und dunkel angesehen.

**Regeln für alle Aufgaben (A3–A7, D1–D3):**

- Farben nur über `MaterialTheme.colorScheme.<rolle>`; kein `Color(0x…)` in UI-Code. Ausnahmen:
  `LabelPaper`, schwarze Tinte und Griffe auf dem Etikett.
- Schrift über `MaterialTheme.typography.<rolle>`, nicht über `fontSize`. Abstände aus `Space`.
- Native Material-3-Komponenten (`Button`, `FilledTonalButton`, `OutlinedTextField`, `FilterChip` …),
  nur über das Theme eingefärbt. Pro Screen höchstens ein Filled Button und ein Amber-Element.
- Texte: Du-Form, Verb zuerst („Etikett drucken“), keine Ausrufezeichen und Emojis, Einheit mit
  schmalem Leerzeichen („40 mm“). Fehlermeldungen sagen, was zu tun ist.
- `contentDescription` an jedem Bedien-Icon (TalkBack).

### D1 – Typografie und Icons vereinheitlichen (parallel zu A2, vor A4)

- **Dateien:** `HomeScreen.kt`, `EditorScreen.kt`, `Panels.kt`, `PrintScreen.kt`, `MainActivity.kt`.
  Läuft **vor** A4/A5/A6 oder nach ihnen, nie gleichzeitig mit ihnen (gleiche Dateien).
- **Inhalt:** alle `fontSize = …sp`/`fontWeight` durch Typo-Rollen ersetzen (Kartentitel `titleMedium`,
  Hilfetext `bodySmall`, Abschnittstitel `titleSmall` …). Icons von `Icons.Default` auf
  `Icons.Outlined` (Design-System: Material Symbols, Fill 0; gefüllt nur für aktive Ziele).
  Manifest-Fenstertheme auf eine Tag/Nacht-Variante umstellen, damit beim Start im Dunkelmodus nichts
  weiß aufblitzt. Lizenzhinweis für Overpass (SIL OFL) in der App anzeigen (z. B. Menü „Über“).
- **Fertig, wenn:** `grep -n "fontSize\|Color(0x" *.kt` findet nur noch `Render.kt`/Bildcode; Screenshots
  von Home, Editor und Drucken hell und dunkel in `docs/screens/` abgelegt.

### D2 – Druckerstatus-Darstellung (Teil von A4)

| Zustand | Darstellung |
|---|---|
| Verbunden, bereit | Chip `secondaryContainer`, Icon `Print` |
| Akku < 20 %, Drucker lädt | Hinweis `tertiaryContainer` (das eine Amber-Element) |
| Deckel offen, kein Papier, zu heiß, getrennt | Banner `errorContainer`, Text sagt die Lösung („Deckel schließen“) |
| Druckt / fertig | Fortschritt `primary`, danach Snackbar „Gedruckt“ |

### D3 – Große Fenster (optional, später)

Ab 600 dp Breite NavigationRail statt Kopfleisten-Icons, Editor zweispaltig (Fläche links, Panel
rechts) ab 840 dp, wie im Design-System unter „Layout und Plattformen“ beschrieben.

## Funktionsumfang

| Funktion | Original | Nachbau heute | Plan |
|---|---|---|---|
| Drucker verbinden, Status (Akku, Papier, Deckel, Hitze) | ja | nur Verbinden | **A2–A4** |
| Druckeinstellungen (Dichte, Papiertyp, Auto-Aus, Einmessen, Exemplare) | ja | nein | **A4** |
| Text mit Schriften, Ausrichtung, fett/kursiv/… | ja | ja | – |
| Eigene Schriften (.ttf/.otf) | Upload | ja | – |
| Icons | Cloud-Katalog | 20 eigene | **A6**: ~2000 Material-Icons (Bibliothek ist schon eingebunden) |
| Fotos → druckbar (Rasterung, Graustufen, Strich, S/W) | ja | ja | – |
| Rahmen, Formen, Linien | ja | ja | – |
| Barcode / QR | 17 Formate (zxing) | 6 + QR | A6 optional: zxing-core |
| Datum/Uhrzeit (live, Format, +Tage) | ja | ja | – |
| Vorlagen | Cloud + lokal | Speichern/Laden | **A5**: eingebaute Vorlagen + Größen-Presets |
| **Vorschlag:** Tabellen | ja | nein | A6 |
| **Vorschlag:** Stapeldruck aus Excel/CSV (ein Etikett je Zeile) | ja | nein | A6 |
| **Vorschlag:** Seriennummer/Zähler (001, 002 …) | ja (über Stapel) | nein | A6 |
| **Vorschlag:** Barcode/QR per Kamera scannen | ja | nein | A6 optional |
| **Vorschlag:** Spiegeln (für transparente Etiketten) | ja | ? | A6 |
| **Vorschlag:** Text per OCR aus Foto | ja (Cloud/onnx) | nein | später |
| **Vorschlag:** PDF drucken (z. B. Versandetikett) | ja (pdfium) | nein | später (Android `PdfRenderer` reicht) |

## Ablauf und Abhängigkeiten

```
P0 (du, 10 min) ─► A1 Protokoll-Sonde (PC + Drucker) ─────────────┐
                                                                   ▼
A2 Treiberschicht (ohne Gerät) ─► A3 Verbindung & Status ─► A4 Drucker-UI (+D2) ─► A7 Endtest
D1 Typo & Icons (UI-Dateien) ─► A5 Größen & Vorlagen ─────────────────────────────┤
                             └► A6 Pakete 1, 2, 5 ──────────────────────────────────┤
                         A4 ─► A6 Pakete 3, 4 (Stapeldruck, Zähler) ──────────────┘
```

A1, A2 und D1 können gleichzeitig laufen; A5 und A6 starten nach D1, weil sie dieselben UI-Dateien
anfassen. A6-Pakete 3 und 4 brauchen zusätzlich A3/A4. A2/A5/A6 dürfen sich keine Dateien teilen (siehe
„Dateien“ je Aufgabe). A3 startet nach A2; die Werte aus A1 fließen in A3/A4 ein.

---

## P0 – Vorbereitung (du)

1. A421 einschalten, in **Windows → Bluetooth** koppeln (PIN meist `0000`/`1234`).
2. *Geräte-Manager → Anschlüsse (COM & LPT)* → den **ausgehenden** COM-Port des Druckers notieren.
3. Optional (Goldstandard): Android-Handy → Entwickleroptionen → „Bluetooth HCI-Snoop-Log“ an,
   mit der Original-App ein Etikett drucken, `adb bugreport` ziehen.

---

## A1 – Protokoll-Sonde am echten Drucker (Python, Windows)

**Ziel:** die offenen Punkte aus `druckerprotokoll.md` §8 am A421 klären, bevor die App sie
fest einbaut.

- **Dateien:** neu `tools/a421_probe.py` (+ `test_a421_probe.py`).
- **Werkzeuge:** Python 3, `pyserial`, `Pillow`.
- **Funktionen (CLI):**
  - `status` – verbinden, Handshake `1F1138, 1F1112, 1F1113, 1F1107`, dann `1F1108`, `1F1109`,
    `1F110E`; jede Antwort roh als Hex **und** mit dem Parser aus §6 dekodiert ausgeben.
  - `print --width-mm 40 --height-mm 30 --copies 1 [--density N] [--paper gap|continuous|mark]` –
    Testbild erzeugen (Rahmen 1 mm innen, Pfeil nach oben, Text „OBEN LINKS“ oben links, Breite in mm
    als Text), packen nach §5, senden nach §4, auf `1A 0F 0C` warten (Timeout 20 s), alle
    Antworten loggen.
  - `density-strip` – nacheinander Dichte 1…15 setzen und je ein schmales Etikett mit der Zahl drucken.
- **Self-Check:** `test_a421_probe.py` prüft den Packer byte-genau am Beispiel aus §5
  (320×240 → Kopf `1D 76 30 00 30 00 F0 00`, je Zeile 8 Null-Bytes + 40 Bildbytes) und den
  Antwort-Parser mit `1A 04 A2` → 5 %, `1A 06 88` → kein Papier, `1A 0F 0C` → fertig.
- **Sicherheit:** ausschließlich die Befehle aus §3.1 senden. Nichts aus `1F 11 14/15/16`.
- **Fertig, wenn:** §8 Punkte 1–5 in `druckerprotokoll.md` mit Ergebnis ergänzt und als
  **[verifiziert am A421]** markiert sind; Logs der Läufe unter `tools/logs/` abgelegt.
- **Braucht dich:** Drucker eingeschaltet, Papier eingelegt, du schaust auf die Ausdrucke und
  beantwortest: Ausrichtung korrekt? Wie viele Etiketten? Welche Dichte sieht gut aus?

---

## A2 – Treiberschicht in der Android-App (ohne Gerät testbar)

**Ziel:** sauber getrennte, modell-erweiterbare Druckerlogik als reines Kotlin mit JVM-Unit-Tests.

- **Dateien:** neu `android/app/src/main/java/de/etiketten/studio/printer/` (`Models.kt`,
  `Driver.kt`, `M110Driver.kt`, `Raster.kt`, `Responses.kt`), Asset `printers.json`,
  Tests unter `android/app/src/test/java/de/etiketten/studio/printer/`. `Printer.kt` **nicht** anfassen
  (macht A3).
- **Inhalt:**
  - `printers.json`: aus `DefaultPrinter.json` des Originals die Felder `sn, type, displayName, series`
    übernehmen (alle Einträge – kostet nichts und macht spätere Modelle zur Datenfrage).
  - `PrinterModels.forBluetoothName(name)` → Präfix-Suche nach `sn` (erste 4 Zeichen, §1).
  - `interface PrinterDriver { handshake(); printJob(bitmap, copies): List<ByteArray>;
    setDensity(n); setPaperType(t); setAutoOff(n); readBattery(); calibratePaper() }` –
    jede Methode liefert nur Bytes, sendet nichts.
  - `M108TADriver` (A421) und `M110Driver` (Basis M110/M108/M110s/M150) mit den Sequenzen aus §4.
    Das vorhandene ESC/POS/TSPL bleibt in `Printer.kt`; das Verschieben macht A3.
  - `Raster.pack(bitmap)`: exakt §5 (Schwelle Rot < 128, MSB zuerst, Kopf LE, Auffüllen auf 48 Byte).
    Breiter als 384 Punkte → Fehler werfen, nicht stillschweigend senden.
  - `ResponseParser.feed(bytes): List<PrinterEvent>` – Puffer für zerstückelte Pakete, Codes aus §6,
    unbekannte überspringen.
- **Fertig, wenn:** `gradlew testDebugUnitTest` grün; Tests decken ab: Packer-Beispiel §5 byte-genau,
  50-mm-Etikett → Bild 384 Punkte breit, 48 Byte je Zeile (§1 „Druckbare Fläche“),
  M108TA-Druckjob = genau die 4 Blöcke aus §4, Modellsuche `Q828G63R7830146` → `M108TA`/„A421“,
  Parser für jede Zeile der Tabelle §6 (A421-relevante Codes) inkl. zwei Meldungen in einem Paket
  (davon einmal `1A 3B` + 4 Bytes direkt gefolgt von `1A 04 nn`) und
  einer über zwei Pakete verteilten Meldung.

---

## A3 – Verbindung, Empfang und Status (nach A2)

**Ziel:** dauerhafte RFCOMM-Verbindung mit Live-Status statt „verbinden–senden–trennen“.

- **Dateien:** `Printer.kt` (Transport umbauen), neu `printer/Connection.kt`; `AndroidManifest.xml`
  nur falls Berechtigungen fehlen.
- **Inhalt:**
  - ESC/POS- und TSPL-Code aus `Printer.kt` als `GenericEscPosDriver`/`TsplDriver` nach `printer/`
    verschieben (Logik unverändert), als Rückfall für unbekannte Modelle.
  - Druckbild: `printBitmap` rendert nur die druckbare Fläche (Etikett minus Ränder, max. 384 Punkte
    breit), bevor es an den Treiber geht. Ränder fest 1 mm seitlich / 1,5 mm oben und unten (Werte der
    M110-Serie); sobald A5 `papers.json` liefert, von dort lesen. A3 wartet nicht auf A5.
  - `PrinterConnection`: verbinden wie Original (§2: UUID 1101, `cancelDiscovery`, secure, Rückfall
    insecure), **ein** Schreib-Thread mit Warteschlange (ganze Puffer, `flush`), Lese-Thread →
    `ResponseParser` → `StateFlow<PrinterStatus>` (verbunden, Modell, Akku, Papier, Deckel, Hitze,
    Firmware, Seriennummer).
  - Nach Verbinden: Modell aus BT-Namen bestimmen (A2), Handshake senden, Akku abfragen, Akku alle
    60 s erneut.
  - `print(job)`: Vorab prüfen (Papier da, Deckel zu, nicht heiß) → senden → auf „fertig“
    (`1A 0F 0C`) oder Fehler/Abbruch (`1A 0B B8`) warten, Timeout 30 s; nächster Auftrag erst danach.
  - Verbindungsabbruch erkennen, Status zurücksetzen, letztes Gerät merken und auf Wunsch neu verbinden.
  - Android 12+: `BLUETOOTH_CONNECT`/`BLUETOOTH_SCAN` zur Laufzeit anfragen (vorhandenen Code prüfen).
- **Fertig, wenn:** App baut (`gradlew assembleDebug`), Unit-Tests aus A2 weiter grün, und auf dem
  Handy mit A421: Status zeigt Akku/Papier korrekt, Deckel öffnen → Meldung erscheint, Testdruck kommt raus.

---

## A4 – Drucker-UI (nach A3)

- **Dateien:** `PrintScreen.kt`, ggf. `HomeScreen.kt` (Statusanzeige in der Kopfzeile).
- **Inhalt:** erkanntes Modell + Bild/Name, Statussymbole (Akku %, Papier, Deckel, Hitze),
  Exemplare (1–99), Dichte-Regler (Bereich/Standard aus A1), Papiertyp (Lücke/Endlos/Marke),
  Auto-Aus, „Papier einmessen“, „Testdruck“. Einstellungen je Drucker speichern (vorhandenes
  `PrintSettings.save/load` erweitern). Klare deutsche Fehlermeldungen („Deckel offen“, „Kein Papier“,
  „Drucker zu heiß – kurz warten“). Bedienbar mit TalkBack (contentDescription an allen Symbolen).
- **Fertig, wenn:** alle Einstellungen wirken am Gerät (sichtbar im Ausdruck bzw. in der Statusantwort)
  und überleben einen App-Neustart.

---

## A5 – Etikettengrößen und Vorlagen (parallel)

- **Dateien:** neu `assets/papers.json`, `assets/templates/*.json`, `Templates.kt`; in `HomeScreen.kt`
  nur den Einstieg „Neu aus Vorlage“.
- **Inhalt:**
  - Größen-Presets je Serie aus `localPaper.json` des Originals (für A421: Serie M110 – 50×80, 50×50,
    50×30, 40×60, 40×40, 40×30, 30×30, 30×20, 20×20, 20×10 mm; weiß/transparent) **mit den Rändern**
    (`leftOffset/rightOffset/topOffset/bottomOffset`) + „Eigene Größe“ (20–50 mm Breite, Ränder 1 mm
    seitlich / 1,5 mm oben und unten). Der Editor zeigt die Ränder als Hilfslinie.
  - 8–12 eingebaute Vorlagen im vorhandenen Label-JSON-Format (z. B. Vorratsglas mit Datum,
    Adressetikett, Preisschild, Kabelfahne, MHD „+7 Tage“, Ordnerrücken, Gefrierdose, QR-WLAN).
  - „Als Vorlage speichern“ und Vorlagen teilen/importieren (Android-Share mit `.json`).
- **Fertig, wenn:** jede Vorlage öffnet sich fehlerfrei im Editor und passt auf ihre Größe
  (kleiner Unit-Test: alle Elemente liegen innerhalb des Etiketts).

---

## A6 – Editor-Erweiterungen (parallel; Umfang nach deiner Auswahl)

- **Dateien:** `EditorScreen.kt`, `Panels.kt`, `Model.kt`, `Render.kt`, `Icons.kt` – **nicht** gleichzeitig
  mit A5 an `HomeScreen.kt` arbeiten.
- **Reihenfolge:** Pakete 1, 2 und 5 jederzeit (nach D1). Pakete 3 und 4 erst nach A3 und A4,
  weil sie den Druckweg mit „fertig“-Meldung und die Exemplar-Einstellung brauchen.
- **Pakete (einzeln beauftragbar):**
  1. **Icons:** Auswahl mit Suche über die Material-Icons, die per
     `material-icons-extended` schon in der App sind (keine neue Abhängigkeit); die 20 eigenen Icons bleiben.
  2. **Tabellen-Element:** Zeilen/Spalten, Linienstärke, Text je Zelle.
  3. **Stapeldruck:** CSV/Excel-Datei wählen, Spalten auf Text/Barcode/QR-Felder binden, Vorschau
     je Zeile, druckt alle Zeilen nacheinander (über A3, wartet je Etikett auf „fertig“).
  4. **Zähler/Seriennummer:** Startwert, Schritt, Stellen, Präfix; Exemplare zählen hoch.
  5. **Spiegeln** (horizontal) für das ganze Etikett.
  6. *Optional:* Kamera-Scan für Barcode/QR und weitere Barcodeformate – braucht eine neue
     Abhängigkeit (zxing-core); nur nach Rückfrage.
- **Fertig, wenn:** je Paket ein Unit-Test der neuen Logik (z. B. CSV-Parser, Zählerformat) grün und
  das Element im Druckbild (`printBitmap`) korrekt erscheint.

---

## A7 – Endtest am Gerät (zuletzt)

Sparsame Checkliste mit dem A421, Rolle 50 × 30 mm, **3 Etiketten** (Ergebnis als `docs/endtest.md`):

1. Vorlage „Preisschild“ (40 × 30) drucken – EAN mit der Handykamera lesbar? Wo liegt das 38-mm-Bild auf
   dem 50-mm-Etikett (klärt die Lage schmaler Bilder, Protokoll §5)?
2. Vorlage „QR-WLAN“ (50 × 30) drucken – QR mit der Handykamera lesbar?
3. „Vorratsglas“ (50 × 30) mit eingefügtem Foto (Rasterung) und einem Icon aus der Suche drucken –
   Foto erkennbar, Icon sauber?
4. Ohne Druck: Drucker aus → „Nicht verbunden“ → an → „Neu verbinden“ → „A421 bereit“.
5. Ohne Druck: Papiertyp „Lücke“ setzen, App beenden und neu öffnen → Einstellung noch da.

Schon früher am Gerät belegt und nicht wiederholt: Status und Deckel-Meldung, 2 Exemplare, Rahmen
vollständig bei 50 mm, Dunkelmodus. Bewusst weggelassen: Dichte-Reihe (Standard druckt gut), Stapeldruck
(gestrichen), alle 4 Fotomodi (gleicher Druckweg wie Punkt 3).

---

## Weitere Modelle später

Neues Modell = Eintrag in `printers.json` (schon vollständig) + ggf. eigene `PrinterDriver`-Klasse.
Familien im Original: `druckerprotokoll.md` §9. Nächste sinnvolle Kandidaten: M110/M120/M200 (gleiches
Protokoll, andere Breite), D30/Q30 (eigene Klasse, nicht analysiert), TSPL-Modelle (eigenes Textprotokoll).
Vorgehen je Modell: Druckmethode `k1` der Klasse im Dump lesen (§9), Sequenz in die Treibertabelle
übernehmen, mit A1-Sonde am Gerät prüfen.
