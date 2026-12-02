# A7 – Endtest am A421

Datum: 2026-11-28 · Gerät: Pixel 10 (Android, WLAN-adb) · Drucker: A421 (`Q828G63R7830146`, Firmware 2.4.8)
· Rolle: 50 × 30 mm Lückenetiketten · App-Stand: `main` nach Welle 3 + Korrektur „Papier einmessen“.
Verbrauch im Endtest: **3 Etiketten**.

| # | Prüfung | Ergebnis |
|---|---|---|
| 1 | Vorlage „Preisschild“ (40 × 30) drucken, EAN mit der Handykamera lesen | bestanden – lesbar. Das 38-mm-Bild liegt auf der 50-mm-Rolle rechts (Auffüllung links, wie im Original, Protokoll §5) |
| 2 | Vorlage „QR-WLAN“ (50 × 30) drucken, QR mit der Handykamera lesen | bestanden |
| 3 | „Vorratsglas“ (50 × 30) mit Foto (Rasterung) und Icon aus der Suche drucken | bestanden – Foto erkennbar, Icon sauber |
| 4 | Drucker aus → „Nicht verbunden“ → an → „Neu verbinden“ → „A421 bereit“ | bestanden |
| 5 | Papiertyp „Lücke“ setzen, App beenden und neu öffnen | bestanden – Einstellung bleibt |
| – | „Papier einmessen“ | **Fehler gefunden und behoben:** Der A421 kann das nicht (`supportPaperLearn: false` im Original) und ignoriert den Befehl. Der Knopf erscheint jetzt nur bei den 89 Modellen, die es können (Test `paperLearningFollowsTheOriginal`). Am Pixel 10 geprüft: Knopf weg. |

Früher am Gerät belegt und nicht wiederholt: Status und Deckel-Meldung, 2 Exemplare, Rahmen vollständig bei
50 mm, Dunkelmodus, gefilterte Druckerliste.

Hinweise für den Alltag:

- Der A421 meldet die eingelegte Rollengröße nicht. Die Etikettengröße wird in der App gewählt; ein
  kleineres Design auf einer breiteren Rolle landet rechts.
- Offen und für den Alltag unkritisch: Dichtebereich, Einheit der Auto-Aus-Stufe, Bedeutung von `1F 11 35 00`.
