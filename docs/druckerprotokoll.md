# Druckerschnittstelle „Print Master“ 5.24.1 – Referenz für Subagenten

Quelle: `com.project.aimotech.printmaster` 5.24.1 (XAPK von APKPure), DEX disassembliert mit
`dexdump` (Android build-tools 36). Alle Bytefolgen sind aus den `fill-array-data`-Tabellen der
Klassen gelesen, nicht geraten. Kennzeichnung:

- **[belegt]** – direkt im Code gesehen (Klasse/Methode angegeben)
- **[abgeleitet]** – aus Code-Kontext/UI-Strings geschlossen, Bedeutung plausibel, aber nicht bewiesen
- **[offen]** – nicht ermittelt, muss am echten Drucker getestet werden

Paketpräfix im Folgenden weggelassen: `printer/…` = `com.project.aimotech.printer.…`.

---

## 1. Zielgerät des Nutzers

| Merkmal | Wert |
|---|---|
| Name auf Gerät | **A421** (20–50 mm Etiketten) |
| Bluetooth-Name | `Q828G63R7830146` |
| Zuordnung | `assets/DefaultPrinter.json`: `sn: "Q828"` → `type: "M108TA"`, `displayName: "A421"`, `isDerive: true`, `series: "M110"` **[belegt]** (zweiter Eintrag `sn: "Q918"` ist ebenfalls A421) |
| Treiberklasse | `printer.M108TAPrinter` → erbt `M110Printer` → `QuinPrinter` → `Printer` **[belegt]** |
| Transport | **Bluetooth Classic SPP (RFCOMM)**, kein BLE **[belegt]** |
| Auflösung | 8 Punkte/mm (203 dpi) **[abgeleitet]** – Druckkopf 384 Punkte = 48 Bytes/Zeile (`M110Printer.s1` füllt auf 48 Bytes auf) **[belegt]** |
| Papiervorlagen Serie M110 | `assets/localPaper.json`, Serie `M110/M120/M100`: 50×80, 50×50, 50×30, 40×60, 40×40, 40×30, 30×30, 30×20, 20×20, 20×10 mm (Breite×Höhe), Typ 2 = Lückenetikett weiß, Typ 3 = transparent **[belegt]** |
| Druckbare Fläche | Jede Vorlage hat Ränder `leftOffset`/`rightOffset` = 1 mm, `topOffset`/`bottomOffset` = 1,5 mm **[belegt]**. Druckbreite = Etikettenbreite − 2 mm, **höchstens 48 mm = 384 Punkte** (Kopfbreite). Ein 50-mm-Etikett wird also mit 48 mm Bildbreite gedruckt. |

### Modellerkennung (für spätere Modelle)

`PrinterInfo.B(name)` sucht in der Druckerliste (`DefaultPrinter.json`, 273 Einträge) den Eintrag,
dessen `sn` bzw. `deriveName` ein Präfix des Bluetooth-Namens ist (`startsWith`) **[belegt]**.
Regel für den Nachbau: **die ersten 4 Zeichen des BT-Namens = `sn`** → `type` → Treiberfamilie.
`DefaultPrinter.json` kann 1:1 als Modelltabelle übernommen werden (Felder: `sn, type, series,
displayName, deriveName, isDerive, paperEncrypt, newEncrypt, colorEncrypt, ttrEncrypt, …`).
Modelle mit `paperEncrypt/newEncrypt = true` nutzen RFID/verschlüsseltes Papier – **nicht** Ziel.

---

## 2. Transport (Bluetooth Classic)

**[belegt]** `bluetooth/classic/BluetoothService`, `BluetoothSPP`, `bluetooth/QueueBluetooth`:

- Socket: `device.createRfcommSocketToServiceRecord(UUID 00001101-0000-1000-8000-00805F9B34FB)`
  (Standard-SPP). Zweite UUID `fa87c0d0-afac-11de-8a39-0800200c9a66` nur für den Server-/Insecure-Fall
  (Android-Beispielcode-Erbe), für den Client nicht nötig.
- Vor `connect()` kurzes `Thread.sleep` und `cancelDiscovery()`.
- Senden: **ganzer Puffer in einem `OutputStream.write()` + `flush()`**, keine eigene Stückelung,
  keine Pausen, kein CRC, kein Framing. Flusskontrolle macht RFCOMM.
- Sende-Warteschlange: `QueueBluetooth.k(n, byte[]...)` hängt die Teile zusammen und schreibt das
  Ergebnis **n-mal** (n = „份“ = Exemplare). Ein Thread nimmt Aufträge aus einer
  `LinkedBlockingQueue` – Befehle gehen strikt nacheinander raus.
- Empfang: Lese-Thread mit 1024-Byte-Puffer. Kommen ≥ 20 Bytes, wartet die App **160 ms** auf
  weitere Bytes und reicht dann alles zusammen an den Parser (Abschnitt 5) weiter.
- Unter Windows/Linux/macOS erscheint der gekoppelte Drucker als **virtueller COM-Port** – damit
  lässt sich das Protokoll ohne Android testen (pyserial, 115200 Bd ist egal, RFCOMM ignoriert die Baudrate).
- **iOS:** Bluetooth Classic SPP ist auf iOS ohne MFi nicht nutzbar. Ein iOS-Nachbau ist mit diesem
  Drucker **nicht** ohne weiteres möglich **[abgeleitet]**.

---

## 3. Befehlstabellen (vollständig)

Konstanten aus `printer.InsSet` (Setzen), `printer.InsGet` (Abfragen), `printer.InsOther`.
Spalte „Feld“ = obfuskierter Feldname, damit spätere Agenten im Dump nachschlagen können.

### 3.1 Für den A421 relevant

| Zweck | Bytes | Feld | Status |
|---|---|---|---|
| Init (ESC @) | `1B 40` | InsOther.a | [belegt] |
| Druckmodus/Start-Präfix | `1F 11 35 00` | InsSet.w | [belegt] im A421-Ablauf; Bedeutung [offen] (Variante `1F 11 35 01` = InsSet.x bei komprimiertem Druck) |
| Exemplare | `1F 11 21 nn` | InsSet.o | [abgeleitet]: nn = `PrintTask.b`, das an anderer Stelle als Exemplarzahl („份“) benutzt wird |
| Rasterbild (ESC/POS GS v 0) | `1D 76 30 00 xL xH yL yH <daten>` | InsSet.Y | [belegt] |
| Dichte setzen (einfach) | `1F 11 02 nn` (nur wenn nn ≠ 0) | InsSet.a, `QuinPrinter.j0` („设置单浓度“) | [belegt]; Wertebereich [offen] |
| Papiertyp setzen | `1F 11 cc` | InsSet.d + Code, `QuinPrinter.p0` | [belegt], Codes s. 3.3 |
| Auto-Abschaltung setzen | `1B 4E 07 nn` | InsSet.N, `QuinPrinter.i0` („setAutoPower“) | [belegt]; Einheit [offen] |
| Auto-Abschaltung lesen | `1F 11 0E` → Antwort `1A 09 nn` | InsGet.d, `QuinPrinter.o` | [belegt] |
| Akku lesen | `1F 11 08` → Antwort `1A 04 nn` | InsGet.b, `QuinPrinter.p` („getBattery“) | [belegt] |
| Seriennummer lesen | `1F 11 09` → Antwort `1A 08 <ASCII>` | InsGet.c, `QuinPrinter.M` | [abgeleitet]: Antwort landet in `PrinterInfo.g`, das zur Modellsuche dient |
| Papier neu einmessen | `1B 4E 10` → Antwort `1A 16 …` | InsGet.s, `QuinPrinter.e0` (ResetPaperListener) | [abgeleitet] |
| Handshake nach Verbindung | `1F 11 38`, `1F 11 12`, `1F 11 13`, `1F 11 07` (in dieser Reihenfolge, je einzeln) | InsGet.r, f, g, a – `QuinPrinter.g1` | [belegt]; welche Antwort zu welchem Befehl gehört: [offen] (vermutlich Fähigkeiten `1A 3B`, Firmware `1A 07`, …) |
| Mehrfach-Dichte | `1F 11 69 <bytes>` | InsSet.b, `QuinPrinter.n0` | [belegt], nur wenn Fähigkeit „多浓度“ gemeldet |
| 10-Parameter-Dichte | `1B 4E 62 14 <20 Bytes + CRC16 (2)>` = 22 Byte Nutzlast | InsSet.c, `QuinPrinter.x0`, `util.ConcentrationUtil.c` | [belegt]; für A421 vermutlich nicht nötig |
| Gerätename setzen | `1B 4E 08 <ASCII>` | InsSet.O, `QuinPrinter.S(String)` | [abgeleitet] |

### 3.2 Alle übrigen Konstanten (Bedeutung meist [offen])

`InsSet`: b `1F1169` · c `1B4E6214` · e `1F110C` · f `1F110D` · g `1F110F` · h `1F1114` (Firmware-Update) ·
i `1F1115` · j `1F1116` (Firmware-CRC) · k `1F1117` · l `1F111A` · m `1F112A` · n `1F112B` ·
p `1F1123` (`w0(n)`) · q `1F1124` (`m0(n)`) · r `1F1125` · s `1F1127` · t `1F1129` · u `1F1130` ·
v `1F1132` · y `1F113911` · z `1F1137` · A `1F112C` · B `1A1801` · C `1F1140` · D `1F112E` · E `1F112F` ·
F `1F115488` · G `1F115489` · H `1F113C` · I `1F113D` · J `1F113E` · K `1F113F` (Farbband/Material) ·
L `1F1188` · M `1B4E04` · P `1B4E1C01` · Q `1B4E1C02` · R `1B4E1E` · S `1B4E1F` · T `1B4E20` ·
U `1B4E2000` · V `1B4E24` (`l(a,b)`) · W `1B4E25` (`q0(n)`, Antwort `1A 5E nn`) · X `1B64` (ESC d) ·
Z `1D783000` (Rot/Schwarz-Raster) · a0 `1DBC3000` (Spezialraster) · b0 `1B4E27` (`k0(a, b16)`) ·
c0…x0 `1F14 01…17`.

`InsGet`: a `1F1107` · b `1F1108` · c `1F1109` · d `1F110E` · e `1F1111` · f `1F1112` · g `1F1113` ·
h `1F1118` · i `1F1119` · j `1F111B` · k `1F1120` · l `1F1122` (Verbrauchsmaterial-Rest) · m `1F1128` ·
n `1F1131` (RFID-Nummer) · o `1F1133` · p `1F1134` · q `1F1136` · r `1F1138` · s `1B4E10` · t `1F113A` ·
u `1F1141` … G `1F114D` · H `1F111C` · I `1F111D` · J `1F111E` · K `1F111F` · L `1F114E` · M `1F114F` ·
N `1F1150` · O `1F1151` · P `1F114B` (Datumsformat) · Q `1F1153` · R `1F1154` · S `1F1168` · T `1F1165` ·
U `1F1199` (UID).

`InsOther`: a `1B40` · b `1B4E21` · c `1F114A`.

> Regel für Agenten: **Nur die Befehle aus 3.1 senden.** Unbekannte Befehle (besonders
> `1F 11 14/15/16` = Firmware-Update) nie „zum Ausprobieren“ an den Drucker schicken.

### 3.3 Papiertyp-Codes (`QuinPrinter.p0`) [belegt]

| App-Wert | Byte `cc` in `1F 11 cc` | Antwort-Wert (`1A 0C`) | Bedeutung (Abgleich mit `localPaper.json` `paperType`) |
|---|---|---|---|
| 0 | `0B` | `0B` → 0 | Endlospapier |
| 1, 2 | `0A` | sonst → 2 | Lückenetikett (Standard für A421) |
| 3 | `26` | `26` → 3 | Schwarzmarke bzw. transparentes Etikett [abgeleitet] |
| 4 | `4E` | – | [offen] |

---

## 4. Druckablauf A421 (`M108TAPrinter.k1`) [belegt]

Vorbedingung im Original: Flag `PrinterInfo.n` muss gesetzt sein (Drucker „bereit“), sonst wird
nichts gesendet. Das Flag-Feld `M108TAPrinter.N` ist normal `false` → Standardpfad:

```
1)  1F 11 35 00                         einzeln senden
2)  1B 40                               einzeln senden
3)  1F 11 21 <exemplare:1 Byte>         einzeln senden
4)  1D 76 30 00 <bildkopf+daten>        einzeln senden (ein einziger Block, keine Bänder)
```

- Kein Vorschub-/Endebefehl danach – der Drucker transportiert selbst bis zur Lücke **[belegt: nichts gesendet]**.
- Exemplare: der Drucker wiederholt selbst; das Bild wird nur **einmal** gesendet **[abgeleitet]**.
- Dichte und Papiertyp werden **nicht** pro Druckauftrag gesendet, sondern über die
  Einstellungsbefehle (3.1) vorab gesetzt **[belegt: nicht in k1]**.
- Fertig-Meldung des Druckers: `1A 0F 0C` → „Druck abgeschlossen“ (Abschnitt 5). Nächsten
  Auftrag erst danach senden **[abgeleitet]**.

Zum Vergleich (für weitere Modelle) **[belegt]**:

| Klasse | Sequenz |
|---|---|
| `M110Printer.k1` (M110, M108, M110s, M150 …) | `[1B 40][1D 76 30 00 + bild]` als ein Block, **n-mal** gesendet (n = Exemplare) |
| `M110Printer.t1` | `1B 40` · `1F 11 35 01` · `1F 11 21 nn` · `1D 76 30 00 + LZO-komprimiert` · `1F 11 35 00` – wird im Original **nie erreicht** (Bedingung verlangt Modellname „M110C“ **und** „M110SA“ zugleich); nur als Muster für komprimierten Druck |
| `M110SAPrinter.k1`/`u1` (M110SA) | eigene Methode, nutzt `1B 40`, `1F 11 35 01`, `1F 11 21 nn`, `1D 76 30 00`, `1F 11 35 00` – Reihenfolge und Bildformat **[offen]**, vor Nutzung lesen |
| `M110CPrinter` (M110C) | eigene Klasse direkt von `QuinPrinter`, nicht analysiert |
| `M110Printer.m1` (Sonderpfad, Rot/Schwarz) | `1B 40` · `1F 11 21 nn` · `1D 78 30 00 + rb-bild` bzw. `1F 11 35 01` + n× `1D BC 30 00 + bild` + `1F 11 35 00` |
| `QuinPrinter.l1` (Basis) | `[1F 11 21 nn][1D 76 30 00 + bild]` |

---

## 5. Bildformat [belegt]

`lens.XNvUtil.img2Nv(bitmap)` → `img2Nv(bitmap, threshold=128, flip=false)`, danach `M110Printer.s1`.

1. Bitmap → ARGB_8888, `XBitmapUtil.threshold(bmp, 128)` (Schwarz/Weiß; Bild ist vorher schon gerastert).
2. `wb = floor(width / 8)` Bytes pro Zeile, Restpixel rechts **fallen weg** → Breite immer als
   Vielfaches von 8 rendern.
3. Pixel ist **schwarz (Bit = 1)**, wenn der **Rot-Kanal < 128** ist. Erstes Pixel = **MSB**.
   Zeilen von oben nach unten, links nach rechts.
4. Kopf (4 Byte): `wb_lo wb_hi h_lo h_hi` (Little Endian) – genau die `xL xH yL yH` von `GS v 0`.
5. `s1`: Ist `wb < 48`, wird jede Zeile auf **48 Bytes** erweitert und der Kopf auf `30 00 h_lo h_hi` gesetzt:
   - Auffüllung `pad = 48 − wb`.
   - `pad > 2`: **erst `pad` Null-Bytes, dann Bilddaten** → Bild liegt am rechten Ende des Druckkopfs.
   - `pad ≤ 2`: erst Bilddaten, dann Nullen.
   - Ist `wb ≥ 48`: unverändert. `wb > 48` (z. B. 50-mm-Etikett als 400 Punkte gerendert) muss der
     eigene Treiber **verhindern**: Bild vorher auf die druckbare Fläche aus §1 beschneiden bzw. so
     rendern, dass die Breite ≤ 384 Punkte ist. Was der Drucker mit breiteren Zeilen macht: [offen].
6. Gesamtes Paket: `1D 76 30 00` + Kopf + `48 × h` Bytes.

Beispiel 40 × 30 mm: Bild 320 × 240 px → `wb = 40`, `pad = 8` →
`1D 76 30 00 30 00 F0 00` + 240 Zeilen à (8 × `00` + 40 Byte Bild).

Die Rasterung (Dithering) selbst passiert vorher in nativem Code (`libXBitmap.so`); die genauen
Algorithmen stehen bereits in [`../MECHANICS.md`](../MECHANICS.md) (Stucki /42, Schwelle ≤ 128,
Fotomodi Rasterung/Graustufen/Strichzeichnung/Schwarz-Weiß).

Orientierung **[verifiziert am A421]**: Bildbreite = Etikettenbreite quer zum Papierlauf; Zeile 0 (oben im
Bild) kommt zuerst aus dem Drucker – ein Pfeil nach oben im Bild zeigt zum Papierausgang. Ein 50-mm-Etikett
mit 48 mm Bildbreite (384 Punkte, keine Auffüllung) und 1,5 mm Rand oben/unten druckt vollständig.
Schmalere Bilder (Auffüllung > 2 Byte) liegen **rechts** **[verifiziert am A421]**: ein 40-mm-Design
(38 mm Bild) auf einer 50-mm-Rolle druckt an der rechten Etikettkante (Endtest, `docs/endtest.md`).
„Papier einmessen“ (`1B 4E 10`) ignoriert der A421 – das Original bietet es nur Modellen mit
`supportPaperLearn: true` an (89 von 273, nicht der A421) **[verifiziert am A421]**.

---

## 6. Antworten des Druckers (`QuinPrinter$InstructionProcessor.o`) [belegt]

Format: `1A <code> <daten…>` (ein vorangestelltes `1B` wird ebenfalls übersprungen). Mehrere
Meldungen können hintereinander in einem Paket stehen; der Parser gibt jeweils die Länge zurück
und läuft weiter. Wichtigste Codes:

| Code | Daten | Bedeutung | Status |
|---|---|---|---|
| `03` | `A8` / `A9` | Temperatur normal / **überhitzt** (`PrinterInfo.k`, UI „xb_temperatureTips“, „高温“) | [abgeleitet] |
| `04` | 1 Byte | **Akku**: `A1`→10 %, `A2`→5 %, `A3`→3 %, `A4`→ −1 (vermutlich „lädt“), sonst Wert = Prozent | [belegt] Werte, [abgeleitet] Deutung |
| `05` | `98` / `99` | **Deckel**: `98` = **zu** [verifiziert am A421, Deckel geschlossen → `98`], `99` = offen [abgeleitet] (`PrinterInfo.j`, UI „xb_coverTips“) | [verifiziert] |
| `06` | `88` / `89` | **Papier**: `88` → kein Papier, `89` → Papier da (`PrinterInfo.i`, UI „xb_paper_deficiency“, „lackPaper“) | [abgeleitet] |
| `07` | n Bytes | **Firmware-Version**, Bytes mit „.“ verbunden (`PrinterInfo.h`) | [belegt] |
| `08` | bis zu 15 ASCII | **Seriennummer** (nur 0-9/A-Z, sonst als „8“ gewertet) → `PrinterInfo.g` | [belegt] |
| `09` | 1 Byte | Auto-Abschaltung (Antwort auf `1F 11 0E`) | [belegt] |
| `0A` | 2–4 Bytes (umgedreht) | Firmware-Update-CRC32 | [belegt], nicht nötig |
| `0B` | `B8` | **Druck abgebrochen** → Warteschlange leeren | [belegt] |
| `0C` | 1 Byte | Papiertyp (s. 3.3) | [belegt] |
| `0F` | `0C` | **Druck abgeschlossen** (`PrintResultListener.onComplete`) | [belegt] |
| `15` | `t hi lo` | Restmenge Verbrauchsmaterial (t = 0/1/2), bei 0 Fehler + Warteschlange leeren | [belegt], RFID-Modelle |
| `16` | – | Papier eingemessen (ResetPaper) | [abgeleitet] |
| `17` | 1 Byte | Firmware-Update fertig, wenn 3/7/8 | [abgeleitet] |
| `3B` | 4 Bytes (Byte1 unbenutzt; Meldung insgesamt 6 Bytes inkl. `1A 3B`) | **Fähigkeiten**: Byte2 Bit0 = Mehrfach-Dichte, Byte3 Bit0 = Mehrfachverbindung, Byte3 Bit2 = `PrinterInfo.I`, Byte4 Bit4 = UID-Unterstützung | [belegt] |
| `5E` | 1 Byte | Wert zu `1B 4E 25` | [belegt], Bedeutung [offen] |
| `3E/3F/40/31/35/4B/4E/99/20` | … | RFID/Farbband/Material-Nr./Datumsformat/UID – für A421 ignorieren | [belegt] |

Robustheit: unbekannte Codes überspringen (Original springt je nach Code 1–15 Bytes weiter);
Pakete können zerstückelt ankommen → Empfangspuffer sammeln, bis eine Meldung vollständig ist.

---

## 7. Minimal-Ablauf für einen eigenen Treiber (A421)

```
verbinden (RFCOMM, UUID 1101)
→ 1F 11 38 · 1F 11 12 · 1F 11 13 · 1F 11 07      (Handshake, Antworten loggen)
→ 1F 11 08                                         (Akku) → 1A 04 nn
→ optional: 1F 11 0A (Papier = Lückenetikett), 1F 11 02 nn (Dichte)
drucken:
→ 1F 11 35 00 · 1B 40 · 1F 11 21 <n> · 1D 76 30 00 30 00 <h_lo h_hi> <48*h Bytes>
← 1A 0F 0C  (fertig)   | 1A 06 88 (kein Papier) | 1A 05 98 (Deckel offen) | 1A 03 A9 (heiß)
```

---

## 8. Offene Punkte (am Gerät klären)

1. Gültiger Dichte-Bereich für `1F 11 02 nn` (Vorschlag: Teststreifen nn = 1…15) und Standardwert.
2. Zuordnung Handshake-Befehl ↔ Antwort (`1F 11 38/12/13/07`).
3. Ausrichtung des Bildes am Kopf (Abschnitt 5, `pad > 2` → rechtsbündig) und Druckrichtung.
4. Ob `1F 11 21 nn` wirklich Exemplare sind (Test: nn = 2 → 2 Etiketten?).
5. Einheit von `1B 4E 07 nn` (Minuten?).
6. Bedeutung von `1F 11 35 00`.

### Messung am A421 (2026-11-28, Windows, COM6) **[verifiziert am A421]**

Windows koppelt den Drucker normal (Dienst `JL_SPP`, Adresse `45:EF:22:1C:8B:0B`, JieLi-Bluetooth-Chip) und legt
einen ausgehenden COM-Port an (hier COM6). Er wird nicht dauerhaft „verbunden“ angezeigt – die Verbindung
entsteht erst beim Öffnen des Ports. Lesende Abfragen, je einzeln gesendet:

| Befehl | Antwort | Deutung |
|---|---|---|
| `1F 11 38` | `1A 17 03` | Code `17` = Firmware-Update-Status |
| `1F 11 12` | `1A 05 98` | Code `05` = Deckel (Wert `98` bei eingeschaltetem Gerät – Deutung offen/zu noch prüfen) |
| `1F 11 13` | `1A 03 A8` | Code `03` = Temperatur normal |
| `1F 11 07` | `1A 07 02 04 08` | Code `07` = Firmware 2.4.8 (3 Bytes, mit „.“ verbunden) |
| `1F 11 08` | `1A 04 58` | Code `04` = Akku 88 % (Rohwert = Prozent) |
| `1F 11 09` | `1A 08` + 15 ASCII | Code `08` = Seriennummer `Q828G63R7830146` = Bluetooth-Name |
| `1F 11 0E` | `1A 09 04` | Code `09` = Auto-Aus, Stufe 4 (Einheit offen) |

Damit ist Punkt 2 geklärt. Jede Antwort kam innerhalb von 700 ms.

### Testdruck am A421 (2026-11-28, ein Etikett 50 × 30 mm) **[verifiziert am A421]**

Werkzeug: `tools/a421_probe.py print --w 50 --h 30` (Log in `tools/logs/`, nicht im Repo). Gesendet genau die
Sequenz aus §4 ohne Dichte- oder Papiertyp-Befehl: `1F 11 35 00` · `1B 40` · `1F 11 21 01` ·
`1D 76 30 00 30 00 D8 00` + 48 × 216 Bytes. Ergebnis:

- Drucker meldet `1A 0F 0C` (fertig) – der Fertig-Abgleich in §4 stimmt.
- Rahmen 48 × 27 mm an allen vier Seiten vollständig; Orientierung wie in §5 beschrieben.
- Schwärze mit der eingestellten Dichte des Druckers gut → die App sendet **keinen** Dichtebefehl, solange
  der Nutzer die Dichte nicht ändert.
- Exemplar-Wert `01` druckt genau ein Etikett.

Stand der offenen Punkte: 1 Dichtebereich – nicht gemessen (Standard gut, Bereich erst testen, wenn eine
Dichte-Einstellung gebaut wird) · 2 erledigt · 3 für 50 mm erledigt, schmalere Etiketten offen ·
4 erledigt (siehe unten) · 5 Einheit Auto-Aus – offen ·
6 Bedeutung `1F 11 35 00` – offen, wird wie im Original gesendet.

### App-Test am A421 (2026-11-28, Pixel 10, Stand A4/A6) **[verifiziert am A421]**

- `1F 11 21 02` + Bild einmal gesendet → der Drucker druckt **genau 2** vollständige Etiketten (50 × 30 mm).
  Der A421 wiederholt Exemplare also selbst; Punkt 4 ist erledigt.
- Deckel bei offener Verbindung öffnen → der Drucker meldet das **von sich aus**; die App zeigt „Deckel
  offen“ und nach dem Schließen wieder „A421 bereit“. Damit ist auch `99` = offen belegt.

Goldstandard zur Klärung: Android „Bluetooth HCI Snoop Log“ aktivieren, mit der Original-App ein
Etikett drucken, Bugreport ziehen, in Wireshark (`btspp`/`btrfcomm`) die Bytes ansehen.

---

## 9. Nachschlagen im Original (Werkzeuge)

```
unzip <xapk> com.project.aimotech.printmaster.apk ; unzip <apk> 'classes*.dex'
dexdump -d classes15.dex > classes15.txt   # Druckercode liegt in classes15.dex
```

Wichtige Klassen: `printer.InsSet/InsGet/InsOther` (Befehle), `printer.QuinPrinter` (Basis,
Einstellungen), `printer.QuinPrinter$InstructionProcessor.o([BI)I` (Antwort-Parser),
`printer.M110Printer`, `printer.M108TAPrinter` (Druckablauf), `printer.bluetooth.QueueBluetooth`,
`printer.bluetooth.classic.BluetoothService` (Transport), `lens.XNvUtil` (Bildformat),
`printer.PrinterNameConverter`, `basiclib.printer.PrinterInfo` (Modellsuche).
Byte-Arrays stehen in `fill-array-data`-Payloads der `<clinit>`-Methoden (Dateioffset =
Code-Adresse + 16 + 2 × Ziel-Offset).

### Modellfamilien im Original (Vererbung) [belegt]

- `M110Printer` ← M108, **M108TA (A421)**, M110SA, M110s, M150 (← M100); M108 ← M105, M108z, M109
- `M120Printer` ← M102, M120C, M126 · `M200Printer` ← M200C, M208, M209, M219, M220, M220S
- `D30Printer` ← D10, D20, D30D/N/Pro/U/s, D35, D50, Q30 (← D31, D32, Q30s, Q31, Q32), V30D
- `P1000Printer` ← AMP310, P12 (← F12, LT12, P12Pro) · `P780BTPrinter` ← P24, P580, P780BT PRO
- TSPL-Drucker (`printer.tspl.*`): D480BT, E-Serie u. a. – eigenes Textprotokoll, nicht analysiert.
- `M420Printer` ← M421 (`sn Q379`, Serie M400) – **nicht** verwechseln mit A421.
