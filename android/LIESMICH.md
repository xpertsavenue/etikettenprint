# Etiketten-Studio für Android

**Installieren:** Die Datei `Etiketten-Studio.apk` (ein Ordner höher) aufs Handy kopieren und dort antippen.
Android fragt einmal, ob Apps aus dieser Quelle installiert werden dürfen. Das erlauben.

**Drucken:** Drucker einschalten, in der App auf „Drucker“ tippen, „Drucker suchen“ und das Gerät wählen.
Kommt nichts oder Zeichensalat heraus, unter „Druckersprache“ die andere Sprache wählen
(ESC/POS für Mini-/Bondrucker, TSPL für Etikettendrucker mit Lückensensor).
Das eigene Protokoll des Originals ist nicht bekannt. Deshalb nutzt die App diese zwei verbreiteten Druckersprachen.

**Neu bauen:** In diesem Ordner `gradlew assembleRelease` ausführen (Android-SDK und JDK 17 nötig).
Zum Signieren `keystore.properties` mit `storeFile`, `storePassword`, `keyAlias` und `keyPassword` in diesem Ordner anlegen.
