# Handoff – Etiketten-Studio (PrinterUniversal)

Stand: 2026-12-01, `main` @ Fonts-Commit. Lies diese Datei zuerst; Details stehen in den verlinkten Dokumenten.

## Worum es geht

Nachbau der Android-App „Print Master“ (Labeldrucker) **ohne Kaufkram**, zuerst für den **A421** des
Nutzers, erweiterbar auf weitere Modelle. Kotlin + Jetpack Compose, Design-System **Xprts Ave**.

## Stand – fertig und am Gerät geprüft

| Bereich | Was | Belegt |
|---|---|---|
| Protokoll | aus der APK rekonstruiert, Kernbefehle am A421 gemessen | `docs/druckerprotokoll.md` §8 |
| Treiber | Modelltabelle (273 Modelle), Raster-Packer, M110/M108TA, Antwort-Parser, Generic ESC/POS/TSPL | Unit-Tests |
| Verbindung | dauerhaftes RFCOMM, Live-Status, Treiberwahl nach BT-Name, Druck wartet auf „fertig“ | Pixel 10 + A421 |
| Druckseite | Status (Akku/Deckel/Papier/Hitze), Papiertyp, Dichte, Auto-Aus, Exemplare, Testdruck, gefilterte Druckerliste | Pixel 10 + A421 |
| Editor | Text, Zeit, Barcode (Klartext repariert), QR, Formen, Rahmen, Fotos (4 Modi), Icons (20 eigene + ~2100 Material mit Suche), Tabellen, Spiegeln | Endtest |
| Vorlagen | 8 eingebaute + eigene speichern/teilen, Größen mit Rändern | Endtest |
| Schriften | 12 System + 16 mitgelieferte Google Fonts (OFL/Apache) mit Vorschau im Menü | nur Emulator |
| Design | Xprts-Ave-Theme hell/dunkel, Overpass/Roboto | Screenshots `docs/screens/` |

Endtest bestanden: `docs/endtest.md`. Gestrichen (Nutzerentscheid): Stapeldruck CSV, Zähler/Seriennummer.

## Offen / nächste sinnvolle Schritte

1. **Neue Schriften am A421 drucken** (1 Etikett): dünne Schreibschriften (Dancing Script, Amatic SC) im
   Thermodruck prüfen. Pixel 10 hat noch die Version **vor** den Schriften.
2. Protokoll-Restfragen, alltagsunkritisch: Dichtebereich von `1F 11 02 nn`, Einheit Auto-Aus-Stufe,
   Bedeutung `1F 11 35 00`.
3. Weitere Modelle: Eintrag existiert schon in `printers.json`; Treiber je Familie nach `druckerprotokoll.md` §9.
   D30/Q30-Familie und TSPL-Modelle sind nicht analysiert.
4. Bekannte Abkürzungen im Code: `grep -rn "shortcut:" android/app/src` (z. B. Ränder fest auf M110-Serie,
   Icon-Laden per Reflection – bei Minify Keep-Regeln nötig).

## Repo-Karte

| Pfad | Inhalt |
|---|---|
| `android/app/src/main/java/de/etiketten/studio/` | App: `*Screen.kt` UI, `Model.kt` Datenmodell/JSON, `Render.kt` Druckbild, `Fonts.kt`, `Templates.kt`, `Theme.kt` |
| `…/studio/printer/` | Treiber, Verbindung, Parser, Status – reine Logik mit JVM-Tests |
| `android/app/src/main/assets/` | `printers.json`, `papers.json`, `templates/`, `fonts/` (+ `lizenzen/`), `material-icons.txt` |
| `tools/a421_probe.py` | Protokoll-Sonde für den PC (COM-Port), Self-Check `tools/test_a421_probe.py` |
| `docs/` | `druckerprotokoll.md`, `umsetzungsplan.md` (Statustabelle, Regeln), `auftraege.md`, `endtest.md`, `original/` (Referenzdaten der APK), `screens/` |
| `src/`, `Cargo.toml` | alter Desktop-Nachbau (Rust/egui), nicht weiterentwickelt |

## Bauen und testen

```powershell
$env:JAVA_HOME = "C:\dev\jdk17"; cd C:\Temp\Git\PrinterUniversal\android; .\gradlew testDebugUnitTest assembleDebug
```

`android/local.properties` (SDK-Pfad) ist gitignored – in neuen Worktrees aus dem Hauptordner kopieren.
Unit-Tests: ~63 (Treiber, Parser, Verbindung gegen Fake-Streams, Vorlagen, Barcode-Layout, Icons).

## Geräte

- **Drucker A421:** BT-Name `Q828G63R7830146`, MAC `45:EF:22:1C:8B:0B`, Firmware 2.4.8, nur Bluetooth Classic SPP.
  Am Windows-PC gekoppelt als **COM6** (nur für `tools/a421_probe.py`). Eingelegt: 50 × 30 mm Lückenetiketten.
- **Pixel 10 des Nutzers:** per WLAN-adb verbunden. **Nur nach ausdrücklicher Erlaubnis** darauf installieren.
- **Emulator:** nur AVD `bauakte` (Android 14) lauffähig; immer `adb -s emulator-5554`. Kein Bluetooth.
- Git-Bash + adb: `export MSYS_NO_PATHCONV=1`, sonst werden `/sdcard/...`-Pfade verbogen.

## Arbeitsweise (mit dem Nutzer vereinbart)

- `main` = geprüfter Stand. Jede Aufgabe auf eigenem Zweig/Worktree; Hauptsession prüft Diff, baut, testet,
  macht den Gerätetest mit dem Nutzer und **merged nur nach seinem OK**.
- Subagenten bekommen Aufträge nach der Vorlage in `umsetzungsplan.md` (erlaubte Dateien, Fertig-Kriterien,
  Verbote). Nur die Hauptsession ändert `umsetzungsplan.md`.
- **Etiketten sparen:** Drucktests so planen, dass ein Etikett mehrere Fragen klärt.
- Nur Druckerbefehle aus `druckerprotokoll.md` §3.1 senden; nie Firmware-Befehle (`1F 11 14/15/16`).
- UI-Regeln: Farben nur über Theme-Rollen, Schrift über Typo-Rollen, Du-Form, Verb zuerst, keine Ausrufezeichen.

## Aufräumen

Sechs abgeschlossene Agenten-Sessions (a2, d1, a3, a5, a4, a6) und ihre Worktrees unter
`.claude/worktrees/` sind noch da; alles ist gemergt, sie können archiviert bzw. entfernt werden.
