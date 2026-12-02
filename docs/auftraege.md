# Aufträge – Welle 1

Fertige Aufträge nach der Vorlage in `umsetzungsplan.md`. Die Hauptsession startet sie; A2 und D1
laufen parallel in eigenen Sessions, A1 interaktiv mit dem Nutzer. A2 und D1 teilen sich keine Datei.

---

## A2 – Treiberschicht

```
Aufgabe A2: Druckerlogik als reines Kotlin mit JVM-Unit-Tests (A421 = M108TA, M110), ohne Gerät.
Repo: C:\Temp\Git\PrinterUniversal – du arbeitest im eigenen Worktree auf Zweig aufgabe/a2.
Lesen: docs/umsetzungsplan.md (Abschnitt „A2“ + „Arbeitsweise“), docs/druckerprotokoll.md (§1, §3–§6).
Darf ändern:
  - neu: android/app/src/main/java/de/etiketten/studio/printer/*.kt
  - neu: android/app/src/test/java/de/etiketten/studio/printer/*.kt
  - neu: android/app/src/main/assets/printers.json
  - android/app/build.gradle.kts – NUR die Zeile testImplementation("junit:junit:4.13.2") ergänzen
  Alles andere nicht (insbesondere nicht Printer.kt, PrintScreen.kt, die UI-Dateien, docs/umsetzungsplan.md).
Fertig, wenn: im Ordner android `./gradlew testDebugUnitTest assembleDebug` grün, mit den Tests aus
  „A2 – Fertig, wenn“ (Packer-Beispiel §5 byte-genau, 50-mm-Etikett → 48 Byte/Zeile, M108TA-Job = 4 Blöcke
  aus §4, Q828G63R7830146 → M108TA/„A421“, Parser für §6 inkl. 1A 3B + 1A 04 in einem Paket und
  Meldung über zwei Pakete verteilt).
Verboten: Druckerbefehle außerhalb §3.1 · weitere Abhängigkeiten · adb ohne „-s emulator-5554“ ·
          merge/push · Dateien anderer Aufgaben.
Abgabe: Commit(s) auf aufgabe/a2, dann Bericht in ≤ 5 Zeilen: gemacht · geprüft (Befehle + Ergebnis) · offen.
Hinweise: JAVA_HOME=C:\dev\jdk17. Die Modelltabelle des Originals liegt im Repo unter
  docs/original/DefaultPrinter.json. Nur die Felder
  sn, type, displayName, deriveName, series übernehmen.
```

Empfohlenes Modell: Sonnet (klar abgegrenzt, testgetrieben).

---

## D1 – Typografie und Icons

```
Aufgabe D1: UI-Code auf Typo-Rollen, Outlined-Icons und Tag/Nacht-Starttheme umstellen (Xprts Ave).
Repo: C:\Temp\Git\PrinterUniversal – du arbeitest im eigenen Worktree auf Zweig aufgabe/d1.
Lesen: docs/umsetzungsplan.md (Abschnitte „Design: Xprts Ave“, „Regeln für alle Aufgaben“, „D1“),
       android/app/src/main/java/de/etiketten/studio/Theme.kt,
       Design-System Xprts Ave: https://claude.ai/artifact/QCi9dsXpo3PTta7WLBHk9S
       (project/README.md und project/components/*/README.md lesen; nur lesen, nichts dort ändern).
Darf ändern: android/app/src/main/java/de/etiketten/studio/{HomeScreen,EditorScreen,Panels,PrintScreen,MainActivity}.kt,
  android/app/src/main/AndroidManifest.xml (nur android:theme), neu: android/app/src/main/res/values*/themes.xml,
  neu: docs/screens/*.png. Alles andere nicht (insbesondere nicht Theme.kt-Farbwerte, Printer.kt, Render.kt,
  Model.kt, docs/umsetzungsplan.md).
Fertig, wenn:
  - `./gradlew assembleDebug` grün,
  - `grep -n "fontSize\|Color(0x" *.kt` im Paketordner trifft nur noch Render.kt/ImageProc.kt/Barcode.kt/QrCode.kt
    und die bewusst erlaubten Stellen auf der Etikett-Fläche (Schatten, Griffe),
  - Icons aus Icons.Outlined (gefüllt nur für aktive Zustände), jedes Bedien-Icon mit contentDescription,
  - Start im Dunkelmodus ohne weißes Aufblitzen (Fenster-Theme Tag/Nacht),
  - Lizenzhinweis „Overpass – SIL Open Font License 1.1“ erreichbar (z. B. Menü „Über“ auf dem Home-Screen),
  - Screenshots Home, Editor, Drucken jeweils hell und dunkel aus dem Emulator in docs/screens/.
Verboten: neue Abhängigkeiten · Layout-Umbauten über die Aufgabe hinaus · adb ohne „-s emulator-5554“
          (Emulator: AVD „bauakte“) · merge/push · Dateien anderer Aufgaben.
Abgabe: Commit(s) auf aufgabe/d1, dann Bericht in ≤ 5 Zeilen: gemacht · geprüft (Befehle + Ergebnis) · offen.
```

Empfohlenes Modell: Opus (Gestaltungsentscheidungen je Textrolle).

---

## A1 – Protokoll-Sonde (interaktiv, Hauptsession mit dem Nutzer)

Voraussetzung P0: A421 in Windows gekoppelt, ausgehender COM-Port bekannt, Papier eingelegt.
Ablauf in der Hauptsession: Werkzeug `tools/a421_probe.py` nach „A1“ im Plan schreiben, Self-Check
ausführen, dann mit dem Nutzer `status` → `print` (40×30) → `density-strip` fahren, Ergebnisse als
**[verifiziert am A421]** in `docs/druckerprotokoll.md` §8 eintragen, auf Zweig `aufgabe/a1` committen.
Python-Abhängigkeiten (pyserial, Pillow) über `uv run --with` – nichts global installieren.

---

# Aufträge – Welle 2

A3 und A5 laufen parallel (keine gemeinsamen Dateien). A6 (Pakete 1, 2, 5) startet erst nach A5,
weil beide `Model.kt` und `EditorScreen.kt` anfassen.

## A3 – Verbindung, Empfang und Status

```
Aufgabe A3: dauerhafte RFCOMM-Verbindung mit Live-Status und echtem A421-Treiber statt „verbinden–senden–trennen“.
Lesen: docs/umsetzungsplan.md (Abschnitte „A3“, „Arbeitsweise“, „Regeln für alle Aufgaben“),
       docs/druckerprotokoll.md (§2, §4, §6, §8 mit Messung und Testdruck), vorhandener Code in printer/ (aus A2).
Darf ändern:
  - android/app/src/main/java/de/etiketten/studio/Printer.kt
  - neu/ändern: android/app/src/main/java/de/etiketten/studio/printer/*.kt (+ Tests unter src/test/.../printer/)
  - android/app/src/main/java/de/etiketten/studio/PrintScreen.kt – NUR die Aufrufe anpassen, die durch die
    neue API nicht mehr kompilieren; keine UI-Umbauten (die macht A4)
  - android/app/src/main/AndroidManifest.xml – nur Berechtigungen
  Alles andere nicht (insbesondere nicht Model.kt, HomeScreen.kt, EditorScreen.kt, Theme.kt, docs/umsetzungsplan.md).
Inhalt (Kurzfassung, Details im Plan):
  - ESC/POS- und TSPL-Code aus Printer.kt als GenericEscPosDriver/TsplDriver nach printer/ (Logik unverändert).
  - Treiberwahl: Modell aus dem BT-Namen (PrinterModels) → type → Treiber (M108TA → M108TADriver, M110/M108/
    M110s/M150/M100 → M110Driver, sonst Generic-Rückfall mit bisheriger Sprachauswahl).
  - Druckbild nur druckbare Fläche: Ränder fest 1 mm seitlich / 1,5 mm oben+unten, max. 384 Punkte breit
    (Raster.printableWidthDots), auf Weiß rendern.
  - PrinterConnection: RFCOMM UUID 1101 (secure, Rückfall insecure, vorher cancelDiscovery), ein Schreib-Thread
    mit Warteschlange (ganze Puffer + flush), Lese-Thread → ResponseParser → StateFlow<PrinterStatus>
    (verbunden, Modell, Akku, Papier, Deckel, Hitze, Firmware, Seriennummer).
  - Nach Verbinden: Handshake, Seriennummer (1F 11 09), Akku; Akku alle 60 s.
  - print(job): vorher prüfen (Deckel zu, nicht heiß, Papier nicht als fehlend gemeldet) → senden → auf
    PrintDone/PrintCancelled warten, Timeout 30 s; nächster Auftrag erst danach.
  - Abbruch erkennen, Status zurücksetzen, letztes Gerät merken, neu verbinden auf Wunsch.
  - Android 12+: BLUETOOTH_CONNECT/BLUETOOTH_SCAN zur Laufzeit (vorhandenen Code prüfen).
Fertig, wenn:
  - `./gradlew testDebugUnitTest assembleDebug` grün (JAVA_HOME=C:\dev\jdk17, Ordner android);
  - neue JVM-Tests: Treiberwahl (Q828… → M108TADriver, M002… → M110Driver, unbekannt → Generic),
    Verbindungslogik gegen Fake-Streams (Handshake gesendet, Status aus Antworten, Druck wartet auf 1A 0F 0C,
    Timeout und Abbruch, Fehlstatus blockiert den Druck);
  - App startet im Emulator ohne Absturz (AVD bauakte, adb nur mit -s emulator-5554). Bluetooth gibt es im
    Emulator nicht – der Gerätetest mit dem A421 läuft danach in der Hauptsession mit dem Nutzer.
Verboten: Druckerbefehle außerhalb §3.1 · neue Abhängigkeiten · den Drucker über COM6 ansprechen ·
          adb ohne „-s emulator-5554“ / Installation auf echten Geräten · merge/push · Dateien anderer Aufgaben.
```

Empfohlenes Modell: Opus (Nebenläufigkeit, Fehlerfälle).

## A5 – Etikettengrößen und Vorlagen

```
Aufgabe A5: Größen-Presets mit Rändern aus dem Original und 8–12 eingebaute Vorlagen.
Lesen: docs/umsetzungsplan.md (Abschnitte „A5“, „Regeln für alle Aufgaben“, „Design: Xprts Ave“),
       docs/original/localPaper.json, docs/druckerprotokoll.md §1 („Druckbare Fläche“).
       Vorhandener Stand: Model.kt (LABEL_PRESETS, TEMPLATES und deren Aufbau), HomeScreen.kt (Vorlagen-Reihe, SizeDialog).
Darf ändern:
  - android/app/src/main/java/de/etiketten/studio/Model.kt – nur LABEL_PRESETS, TEMPLATES samt Aufbau,
    optional Randfelder am Label (abwärtskompatibel beim Laden alter JSON-Dateien)
  - android/app/src/main/java/de/etiketten/studio/HomeScreen.kt (Vorlagen-Einstieg, SizeDialog)
  - android/app/src/main/java/de/etiketten/studio/EditorScreen.kt – NUR das Zeichnen der Randhilfslinie
  - neu: Templates.kt, android/app/src/main/assets/papers.json, android/app/src/main/assets/templates/*.json,
    Tests unter android/app/src/test/java/de/etiketten/studio/
  Alles andere nicht (insbesondere nicht Printer.kt, PrintScreen.kt, printer/*, Theme.kt, docs/umsetzungsplan.md).
Inhalt: wie Plan „A5“: Presets je Serie aus localPaper.json mit Rändern (A421: Serie M110/M120/M100),
  „Eigene Größe“ 20–50 mm Breite; Ränder als Hilfslinie im Editor (Farbe outlineVariant, gestrichelt);
  Vorlagen im vorhandenen Label-JSON-Format (vorhandene Vorlagen übernehmen, ergänzen bis 8–12:
  z. B. Vorratsglas, MHD +7 Tage, Adressetikett, Preisschild, Kabelfahne, Ordnerrücken, Gefrierdose, QR-WLAN);
  „Als Vorlage speichern“ und Vorlagen teilen/importieren (Android-Share mit .json).
  Texte nach den Regeln (Du-Form, Verb zuerst, keine Ausrufezeichen).
Fertig, wenn: `./gradlew testDebugUnitTest assembleDebug` grün; Unit-Test: jede Vorlage lädt und alle
  Elemente liegen innerhalb der druckbaren Fläche; alte gespeicherte Etiketten laden weiter;
  Screenshots Home (Vorlagen) und Größenauswahl hell/dunkel in docs/screens/ (Emulator bauakte, -s emulator-5554).
Verboten: neue Abhängigkeiten · Drucker/COM6 · adb ohne „-s emulator-5554“ · merge/push · Dateien anderer Aufgaben.
```

Empfohlenes Modell: Sonnet.

---

# Aufträge – Welle 3

A4 und A6 laufen parallel. A4 besitzt die Drucker-Dateien, A6 die Editor-Dateien – keine Überschneidung.

## A4 + D2 – Drucker-Seite mit Status und Einstellungen

```
Aufgabe A4: Druckseite mit Live-Status und Druckereinstellungen für bekannte Modelle (A421), nach D2.
Lesen: docs/umsetzungsplan.md (Abschnitte „A4“, „D2“, „Regeln für alle Aufgaben“, „Design: Xprts Ave“),
       docs/druckerprotokoll.md (§3.1, §3.3, §6, §8), Code: Printer.kt (BluetoothPrinter.status, connect,
       print, PrintSettings), printer/Connection.kt (PrinterStatus, PrintError), printer/Driver.kt.
       Design-System: https://claude.ai/artifact/QCi9dsXpo3PTta7WLBHk9S (README + Komponenten, nur lesen).
Darf ändern: PrintScreen.kt, HomeScreen.kt (nur die Drucker-Karte oben), Printer.kt (PrintSettings,
  BluetoothPrinter-API für Einstellungen), printer/*.kt (+ Tests) – nur Befehle aus §3.1.
  Alles andere nicht (insbesondere nicht EditorScreen.kt, Panels.kt, Model.kt, Render.kt, Icons.kt,
  Theme.kt, docs/umsetzungsplan.md).
Inhalt:
  - Statuszeile/Chips aus BluetoothPrinter.status: Modellname, Akku %, Papier, Deckel, Hitze, getrennt –
    Darstellung genau nach Tabelle D2 (secondaryContainer / tertiaryContainer / errorContainer).
  - Einstellungen für bekannte Modelle: Papiertyp (Lücke/Endlos/Marke), Dichte (nur wenn der Nutzer sie
    ändert senden; Bereich unbekannt → Regler 1–15, Standard „vom Drucker“), Auto-Aus-Stufe, „Papier
    einmessen“, „Testdruck“. Einstellungen je Drucker (Adresse) speichern, nach Neustart erhalten.
  - Für bekannte Modelle die Auswahl „Druckersprache“ und andere generische Optionen ausblenden; für
    unbekannte Drucker bleiben sie.
  - Verbindung: verbinden beim Öffnen der Seite, Knopf „Neu verbinden“ bei Abbruch.
  - Exemplare 1–99 (A421: der Drucker wiederholt selbst).
  - Fehlertexte aus PrintError übernehmen (Du-Form, Lösung nennen), Erfolg als Snackbar „Gedruckt“.
  - TalkBack: contentDescription an allen Symbolen.
Fertig, wenn: `./gradlew testDebugUnitTest assembleDebug` grün; Unit-Tests für neue Logik (Speichern je
  Drucker, Abbildung Status → Anzeigezustand); Screenshots der Druckseite hell/dunkel im Emulator in
  docs/screens/ (ohne Bluetooth: Zustand „nicht verbunden“). Gerätetest (inkl. Exemplare = 2) macht
  danach die Hauptsession mit dem Nutzer.
Verboten: Druckerbefehle außerhalb §3.1 · neue Abhängigkeiten · Drucker über COM6 · adb ohne
  „-s emulator-5554“ / echte Geräte · merge/push · Dateien anderer Aufgaben.
```

Empfohlenes Modell: Opus.

## A6 – Editor-Pakete 1, 2, 5 und Barcode-Klartext

```
Aufgabe A6: Icon-Auswahl mit Suche, Tabellen-Element, Spiegeln, und den Barcode-Klartext im Druckbild reparieren.
Lesen: docs/umsetzungsplan.md (Abschnitte „A6“, „Regeln für alle Aufgaben“, „Design: Xprts Ave“),
       ../MECHANICS.md bzw. MECHANICS.md (Editor-Werte), Code: Model.kt, Render.kt, Icons.kt, Panels.kt,
       EditorScreen.kt, Barcode.kt. Design-System wie oben (nur lesen).
Darf ändern: Model.kt, Render.kt, Icons.kt, Panels.kt, EditorScreen.kt, Barcode.kt, neu: weitere Dateien
  für diese Funktionen, Tests unter android/app/src/test/java/de/etiketten/studio/.
  Alles andere nicht (insbesondere nicht PrintScreen.kt, HomeScreen.kt, Printer.kt, printer/*, Theme.kt,
  Templates.kt, assets/templates, docs/umsetzungsplan.md).
Inhalt:
  1. Icons: Auswahl mit Suche über die Material-Icons aus `material-icons-extended` (schon eingebunden, keine
     neue Abhängigkeit). Im Etikett-JSON den Icon-Namen speichern; Render.kt zeichnet das Icon schwarz in
     voller Auflösung. Die 20 eigenen Icons bleiben, alte Etiketten laden weiter.
  2. Tabellen-Element: Zeilen/Spalten, Linienstärke, Text je Zelle (Schrift wie Text-Element).
  5. Spiegeln (horizontal) für das ganze Etikett – wirkt auf Vorschau und Druckbild.
  Fehler: Im Druckbild (8 Punkte/mm) überlagert der Klartext unter dem Barcode die Striche
     (sichtbar in docs/screens/print_light.png) – Klartext unter die Striche setzen, Höhe einplanen.
  Neue Kinds abwärtskompatibel ins JSON; vorhandene Vorlagen in assets/templates müssen weiter laden.
Fertig, wenn: `./gradlew testDebugUnitTest assembleDebug` grün; je Paket ein Unit-Test der Logik
  (JSON hin/zurück für Icon-Name, Tabelle, Spiegeln; Barcode: Klartext-Bereich überschneidet die Striche
  nicht); Screenshots Editor mit Icon-Suche, Tabelle und gespiegeltem Etikett hell/dunkel in docs/screens/.
Verboten: neue Abhängigkeiten · Drucker/COM6 · adb ohne „-s emulator-5554“ / echte Geräte ·
  merge/push · Dateien anderer Aufgaben.
```

Empfohlenes Modell: Sonnet.
