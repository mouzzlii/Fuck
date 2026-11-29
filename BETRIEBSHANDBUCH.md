# TRAKUNA 2.0 – kurzes Betriebshandbuch

**Stand:** 29.11.2026 · Draft, noch nicht für den produktiven Paketshop freigegeben.

TRAKUNA sammelt Pakete, übergibt bestätigte Paketgruppen an Geschäftskundenportale und leitet zurückgegebene Etiketten an den Android-Druckdienst weiter. Die App ersetzt keine Partnerprogramme.

## 0. Testmodus und Livebetrieb

TRAKUNA startet standardmäßig im **Testmodus**. In diesem Modus kannst du mehrere Pakete erfassen, die Liste prüfen und die Partnergruppen simulieren. Es werden keine Paketnummern kopiert, keine echten Geschäftskundenportale geöffnet und keine Partneretiketten übernommen oder gedruckt.

Für einen echten Paketshop-Vorgang muss der Modusschalter bewusst auf Livebetrieb gestellt und der Warnhinweis bestätigt werden. Danach müssen alle Einträge erneut geprüft und die Sammelliste erneut bestätigt werden. Beim Zurückschalten in den Testmodus bleiben bereits übernommene Etiketten verschlüsselt in der Warteschlange; echter Druck bleibt gesperrt.

## 1. Pakete sammeln

1. Den richtigen Paketpartner auswählen, bevor du scannst.
2. „Nächstes Paket scannen“ antippen und den Barcode auf dem Paketlabel erfassen.
3. Prüfen, ob die angezeigte Paketnummer korrekt ist.
4. Für weitere Pakete den Partner passend auswählen und erneut scannen.
5. Falls der Scanner nicht verfügbar ist, die Paketnummer manuell eingeben und zur Liste hinzufügen.
6. In der Sammelliste kontrollieren, ob jedes Paket beim richtigen Partner steht. Über „Partner ändern“ lässt sich eine Zuordnung korrigieren; falsche Einträge können entfernt werden.

TRAKUNA erkennt den Paketpartner nicht automatisch. Die Auswahl vor dem Scan ist absichtlich erforderlich, damit eine Nummer nicht dem falschen Dienst zugeordnet wird.

## 2. Liste bestätigen und Partnerportale öffnen

1. Die vollständige Sammelliste prüfen.
2. „Liste prüfen & Übergabe bestätigen“ antippen.
3. TRAKUNA zeigt die Paketgruppen nach Partner.
4. Eine Partnergruppe antippen. TRAKUNA kopiert die Paketnummern dieser Gruppe gemeinsam in die Zwischenablage und öffnet das Geschäftskundenportal.
5. Im Partnerprogramm die tatsächliche Bearbeitung durchführen.

Das Öffnen des Portals und Kopieren der Nummern ist keine automatische Buchung und keine Bestätigung des Paketdienstes. Die externe Webseite muss vom Mitarbeiter bedient werden.

## 3. Etikett zurückgeben und drucken
Mehrere zurückgegebene PDF-/Bildetiketten können in einem Teilen-Vorgang übernommen werden. TRAKUNA fragt den zugehörigen Partner ab, wandelt Bilder bei Bedarf in PDF um und legt jedes Etikett verschlüsselt in der Warteschlange ab. Jedes Etikett kann einzeln gedruckt und nach dem tatsächlichen Ausdruck ausdrücklich bestätigt und entfernt werden. Ein geöffneter Druckdialog entfernt nichts.


1. Im Partnerprogramm ein oder mehrere Etiketten als PDF/Bild über Android „Teilen“ an TRAKUNA senden.
2. TRAKUNA prüft die Dateien und fragt ausdrücklich nach dem zugehörigen Paketpartner.
3. Die Etiketten werden einzeln verschlüsselt in die lokale Warteschlange übernommen.
4. Beim gewünschten Eintrag „Drucken“ antippen und im Android-Druckdialog den eingerichteten Drucker sowie Etikettengröße/Vorschau kontrollieren.
5. Erst nach dem tatsächlichen Ausdruck „Gedruckt bestätigen & entfernen“ wählen. Der Druckdialog allein entfernt keinen Eintrag.

Ein WLAN- oder Bluetooth-Drucker muss über einen kompatiblen Android-Druckdienst bzw. Herstellertreiber eingerichtet sein. Nicht jedes Modell wird automatisch unterstützt. Ein erfolgreicher Druckdialog ist erst nach physischer Ausgabe des Etiketts ein bestätigter Druck.

## 4. Sammelliste leeren

Jede Partnergruppe muss in der aktuellen Sitzung einmal geöffnet (im Testmodus simuliert) worden sein. Erst dann wird „Abgeschlossene Liste leeren“ freigeschaltet. Vor dem Entfernen fragt TRAKUNA ausdrücklich, ob alle externen Partnerbearbeitungen tatsächlich abgeschlossen sind. TRAKUNA kann den Abschluss im Geschäftskundenportal nicht selbst prüfen. Die benötigten Etiketten müssen außerdem übernommen und gedruckt bzw. bewusst verworfen sein.

## 5. Datenschutz und Fehler

- Paketnummern werden lokal und verschlüsselt gespeichert.
- Keine echten Kundendaten in öffentlichen Screenshots, GitHub-Issues oder Chats teilen.
- Wenn der Cache nicht lesbar ist, zeigt TRAKUNA einen Fehler und überschreibt die vorhandenen Daten nicht. Nicht deinstallieren oder App-Daten löschen.
- Doppelte Codes werden abgewiesen.
- Bei unklarer Paketnummer oder falschem Partner den Eintrag nicht bestätigen; erst prüfen und korrigieren.
- Partneretiketten nur aus dem autorisierten Partnerprogramm übernehmen.

## 6. Nicht enthalten

- Keine Sendungsverfolgung.
- Kein Lager und kein „Im Lager“-Modus.
- Keine automatische Carrier-Zuordnung oder automatische Formularbefüllung.
- Keine Zebra-/DataWedge-Steuerung.
- Keine Cloud- oder Mehrgeräte-Synchronisierung.

## 7. Status

Der aktuelle Code wird im Draft [PR #36](https://github.com/mouzzlii/Fuck/pull/36) entwickelt. Vor produktivem Einsatz sind erfolgreicher Build, Android-Instrumentierung, Installation auf dem Pixel, reale Partnerportalübergabe und physischer Druckertest erforderlich.
