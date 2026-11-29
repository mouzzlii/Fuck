# TRAKUNA 2.0 – Paketshop-Sammel- und Partnerübergabe

TRAKUNA ist eine schlanke Android-Anwendung für Paketshops. Sie sammelt mehrere Pakete in einem lokalen Cache, lässt die Liste vor der Übergabe prüfen und vermittelt die Pakete gruppiert an die jeweiligen Geschäftskundenportale. Partneretiketten kommen zurück zu TRAKUNA und werden von dort an den Android-Druckdienst weitergegeben.

Die Anwendung ist Teil der [W-PHONE-Technologiewelt](https://github.com/mouzzlii/KI-Arbeitsplatz/blob/main/docs/W-PHONE/ECOSYSTEM-ARCHITECTURE.md). Die originale W-Signatur bleibt unverändert. TRAKUNA nutzt die blaue W-PHONE-Technologie-/Innovationsvariante; Gold-Grün bleibt die offizielle W-Hauptvariante, Weiß die monochrome Kontrastvariante. Keine Logo-Neuzeichnung oder Recolorierung.

## Verbindlicher Ablauf

TRAKUNA startet standardmäßig im **Testmodus**: Scannen, Sammeln und Gruppieren sind möglich, aber es werden keine Nummern kopiert, keine Partnerportale geöffnet und keine echten Partneretiketten übernommen oder gedruckt. Der Livebetrieb wird erst nach bewusster Bestätigung freigeschaltet. Ein Moduswechsel setzt die Listenbestätigung zurück.

1. Paketpartner vor dem Scan ausdrücklich auswählen.
2. Paketnummern nacheinander mit **Google Code Scanner** erfassen; manuelle Eingabe bleibt als Rückfall.
3. Jedes Paket mit seiner Partnerzuordnung lokal in der verschlüsselten Sammelliste speichern.
4. Doppelte Codes abweisen; Partnerzuordnung je Eintrag korrigierbar halten.
5. Die gesamte Liste prüfen und ausdrücklich bestätigen.
6. TRAKUNA gruppiert die Pakete nach Partner. Für jede Gruppe werden die Nummern gemeinsam kopiert und das offizielle Geschäftskundenportal geöffnet.
7. Das Partnerprogramm erstellt das Etikett. PDF/Bild wird über Android „Teilen“ an TRAKUNA zurückgegeben.
8. TRAKUNA übergibt das Etikett über das Android Print Framework an den eingerichteten Druckdienst.

## Unterstützte Partner

- Österreichische Post
- Hermes
- DPD
- GLS
- UPS
- DHL
- FedEx

Die Partnerauswahl erfolgt ausdrücklich pro Paket. Es gibt keine automatische Carrier-Zuordnung und keine automatische Formularübermittlung in fremde Webseiten. Die Portalübergabe öffnet das Geschäftskundenportal und stellt die Paketnummern gruppiert in der Zwischenablage bereit.

## Bewusst ausgeschlossen

- **Keine Sendungsverfolgung** und keine Tracking-Ansicht.
- **Kein Lagersystem** und kein „Im Lager“-Modus. Ein Lagersystem wird separat entwickelt.
- Keine Nachbildung der Partnerprogramme.
- Keine automatische Buchung, Label-Erstellung oder Carrier-Statusbestätigung.
- Keine Zebra-/DataWedge-Steuerung.
- Keine Cloud und keine Mehrgeräte-Synchronisierung.
- Keine zweite TRAKUNA-App oder zweite Scan-Engine.

## Cache, Datenschutz und Druck

- Sammelliste lokal auf dem Android-Gerät; Verschlüsselung mit Android Keystore und AES-GCM.
- Begrenztes lokales Diagnoseprotokoll nur für Fehlerereignisse; keine Paketnummern, Namen, Portal-URLs oder Etiketteninhalte und keine Übertragung ins Netz.
- Beschädigte oder nicht lesbare Daten werden als Fehler angezeigt und nicht stillschweigend durch eine leere Liste ersetzt.
- Ein Drucker zur selben Zeit; unterschiedliche Partneretiketten werden über denselben Android-Druckpfad gedruckt.
- Mehrere Partneretiketten werden partnerbezogen verschlüsselt in einer lokalen **Druckwarteschlange** gesammelt (kein Paketlager/Bestandssystem); erst nach ausdrücklicher Bestätigung des tatsächlichen Ausdrucks wird ein Eintrag entfernt. Grenzen: 20 MB pro Etikett, 20 Dateien pro Teilen-Vorgang, 100 Einträge bzw. 100 MB Gesamtgröße.
- Vor dem Druck muss jedes Etikett einem konkreten Paket derselben Partnergruppe zugeordnet werden. Die Zuordnung wird vor dem Druck erneut geprüft; die Sammelliste kann erst geleert werden, wenn die Etikettenwarteschlange abgeschlossen ist.
- Wiederholte Übernahme derselben noch wartenden Importdatei nach einem App-Neustart erzeugt dank stabiler Import-ID keinen doppelten Warteschlangeneintrag.
- WLAN oder Bluetooth funktionieren über einen passenden Android-Druckdienst bzw. Herstellertreiber. Eine Garantie für jedes beliebige Druckermodell wäre technisch nicht seriös.
- Eingehende Partneretiketten werden auf PDF/Bild begrenzt; der Android-Druckdialog zeigt die verfügbare Druckerauswahl.

## Repository-Zuordnung

- **Kanonisches Android-Projekt:** [mouzzlii/Fuck](https://github.com/mouzzlii/Fuck) – vollständiger Kotlin-/Gradle-Quellcode.
- **Aktueller Umsetzungszweig:** [PR #36](https://github.com/mouzzlii/Fuck/pull/36) – Draft; wird auf den neuen Mehrfachscan-/Partner-/Druckumfang angepasst.
- [Pakete-Scanner PR #6](https://github.com/mouzzlii/Pakete-Scanner/pull/6) ist ein separater CI-/Verhaltensreferenzstand. Er ist nicht das zweite kanonische Android-Projekt und soll nicht dauerhaft parallel als App gepflegt werden.
- [Betriebshandbuch](BETRIEBSHANDBUCH.md) · [Druckerstart auf Android](DRUCKER-START.md) · [Sicherheitskonzept](SECURITY.md) · [Pilotablauf](PILOT-PAKETSHOP.md)

## Entwicklungsstatus

- Zielumfang und Code werden im Draft PR #36 konsolidiert.
- Google Code Scanner, verschlüsselter Sammelcache, Partnergruppen, Android-Share-Eingang und Android-Druckpfad sind im Arbeitszweig angelegt.
- Isolierte Kotlin-Prüfungen erfolgreich: 12 Paketcodeparser-Prüfungen, Batch-Codec/Partnergruppen, Etikettenmetadaten inkl. Paket-/Import-ID, AES-GCM/AAD-Integrität und Manipulationsablehnung, vollständige gegenüber abgeschnittenen PDFs sowie Diagnoseprotokoll.
- Diese isolierten Prüfungen ersetzen keinen Android-Build. Gradle-Build, Lint, Repository-Unit-Tests und Android-Keystore-Instrumentierung sind noch nicht ausgeführt/nachgewiesen. Für den aktuellen PR-Head meldet GitHub derzeit keine Actions-Checks; Status bleibt pending.
- Noch kein Nachweis eines Tests auf dem echten Pixel, in einem realen Geschäftskundenportal oder mit einem physischen WLAN-/Bluetooth-Drucker.
- Keine Produktionsfreigabe.

**Produktregel:** TRAKUNA erledigt nur Sammeln, Prüfen, Partnerübergabe und Druckweiterleitung. Tracking und Lager bleiben draußen.
