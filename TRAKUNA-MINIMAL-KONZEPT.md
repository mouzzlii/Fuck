# TRAKUNA 2.0 – verbindlicher Minimalumfang

**Stand:** 29.11.2026  
**Geltung:** Verbindliche Produkt- und Abnahmegrenzen für die Android-Anwendung.  
**Leitentscheidung:** TRAKUNA ist ein schlanker Paketshop-Assistent für Mehrfacherfassung, bestätigte Partnerübergabe und Druckweiterleitung. Keine zweite Logistikplattform.

## 1. Zweck

TRAKUNA sammelt mehrere Pakete in einer gemeinsamen Liste. Der Mitarbeiter kontrolliert die Paketnummern und die jeweils ausdrücklich gewählte Partnerzuordnung. Erst nach Bestätigung werden die Pakete nach Partner gruppiert und an die Geschäftskundenportale weitergegeben. Partneretiketten kommen zu TRAKUNA zurück und werden von dort über Android Print Framework an einen eingerichteten Druckdienst gesendet.

## 2. Verbindlicher Ablauf

1. **Partner auswählen:** Vor jedem Scan wird der Paketpartner ausdrücklich ausgewählt. Keine automatische Carrier-Zuordnung.
2. **Erfassen:** Google Code Scanner erfasst nacheinander einzelne Paketbarcodes. Manuelle Eingabe ist der Rückfall.
3. **Prüfen:** TRAKUNA validiert den erkannten Inhalt, verhindert doppelte Codes und zeigt die Zuordnung.
4. **Sammeln:** Jeder Eintrag wird lokal und verschlüsselt im Batch gespeichert. Partnerzuordnung kann je Paket korrigiert werden.
5. **Bestätigen:** Der Mitarbeiter prüft die vollständige Liste und bestätigt die Übergabe ausdrücklich.
6. **Weitergeben:** TRAKUNA gruppiert die Einträge nach Partner, kopiert die Paketnummern jeder Gruppe gemeinsam und öffnet das jeweilige offizielle Geschäftskundenportal.
   - Jede Partnergruppe muss in der aktuellen Sitzung einzeln geöffnet worden sein, bevor die Sammelliste geleert werden kann. Im Testmodus zählt die jeweilige Simulation.
   - Vor dem Leeren bestätigt der Mitarbeiter ausdrücklich, dass alle externen Partnerbearbeitungen abgeschlossen sind. TRAKUNA kann den Abschluss im fremden Portal nicht technisch prüfen.
7. **Etikett zurückgeben:** Das Partnerprogramm erstellt das Etikett. Der Mitarbeiter teilt PDF/Bild an TRAKUNA.
8. **Drucken:** TRAKUNA übergibt das Etikett über Android Print Framework an den eingerichteten Druckdienst. Derselbe Drucker kann Etiketten unterschiedlicher Partner ausgeben.

## 3. Unterstützte Partner

Österreichische Post, Hermes, DPD, GLS, UPS, DHL und FedEx.

Die Partnerauswahl wird pro Paket ausdrücklich vorgenommen und gespeichert. Ein Barcode allein ist kein sicherer Nachweis des Paketdienstes. Bei Unklarheit darf TRAKUNA keinen Partner erraten. Die Portalübergabe öffnet die Geschäftskundenseite und stellt die Paketnummern gruppiert bereit; eine automatische Formularbefüllung oder Carrier-API wird nicht behauptet.

## 4. Einfache Oberfläche

Die Hauptansicht enthält ausschließlich:
- Paketpartner-Auswahl für das nächste Paket.
- „Nächstes Paket scannen“.
- Manuelle Paketnummerneingabe.
- Gemeinsame Sammelliste mit Paketnummer und Partner.
- Partnerkorrektur und Entfernen eines Eintrags.
- „Liste prüfen & Übergabe bestätigen“.
- Partnergruppen zur Portalübergabe.
- Etikettübernahme und „Drucker auswählen & drucken“.
- Android-Druckdienste einrichten.

Keine Tracking-Suche, kein Lagerbereich, keine Kunden-/Empfängerverwaltung, keine Statistik, keine unnötigen Dashboards oder zusätzliche Verwaltungsansichten.

## 5. Testbetrieb und Livebetrieb

- **Testmodus ist bei Neuinstallation standardmäßig aktiv.** Mitarbeiter können scannen, manuell erfassen, die Liste prüfen und Partnergruppen simulieren.
- Im Testmodus werden keine Paketnummern in die Zwischenablage kopiert, keine Geschäftskundenportale geöffnet und keine echten Partneretiketten übernommen oder gedruckt.
- Livebetrieb ist nur über den sichtbaren Modusschalter und eine ausdrückliche Bestätigung möglich.
- Ein Wechsel zwischen Test- und Livebetrieb setzt die Bestätigung der aktuellen Sammelliste zurück. Die Liste selbst bleibt erhalten und muss erneut geprüft und bestätigt werden.
- Die Moduseinstellung wird lokal gespeichert. Bei fehlender Einstellung gilt Testmodus.

## 6. Cache und Datensicherheit

- Batch bleibt lokal auf dem Gerät; keine Cloud und keine Mehrgeräte-Synchronisierung.
- Begrenztes lokales Diagnoseprotokoll für Fehlerereignisse; nur Zeitstempel, Ereignisname und Fehlertyp. Keine Paketnummern, Empfängerdaten, Portal-URLs oder Etiketteninhalte.
- Android Keystore und AES-GCM verschlüsseln die Sammelliste.
- Speicherung wird synchron bestätigt, bevor ein Eintrag als hinzugefügt angezeigt wird.
- Duplikate werden über die gesamte aktuelle Sammelliste erkannt.
- Beschädigte Daten werden als Fehler angezeigt. Sie dürfen nicht stillschweigend als leere Liste interpretiert oder überschrieben werden.
- Batchgröße ist begrenzt; Einträge werden erst nach bewusster Bestätigung und Abschluss gelöscht.
- Backup-/Wiederherstellungsfunktionen des alten Sendungsregisters werden nicht in die neue normale Oberfläche übernommen. Bestehende verschlüsselte Alt-Daten aus dem früheren Sendungsregister werden weder gelöscht noch migriert; der v2.0-Code greift nicht mehr darauf zu.

## 7. Etikettenwarteschlange und Drucker

Ein gemeinsamer Drucker soll die Etiketten aller Partner ausgeben. TRAKUNA nimmt Partner-PDF/Bild über Android Share/View entgegen und nutzt Android Print Framework. WLAN oder Bluetooth werden durch installierte Android-Druckdienste bzw. Herstellertreiber bereitgestellt.

**Verbindliche Mehrfach-Rückgabe:** Partneretiketten müssen in einer lokalen Warteschlange gesammelt werden. Das Eintreffen eines weiteren Etiketts darf kein zuvor empfangenes Etikett überschreiben oder löschen. Jeder Eintrag erhält eine eindeutige lokale ID und wird einer Partnergruppe zugeordnet. Wenn der Partner keine eindeutigen Paketmetadaten mitliefert, muss der Mitarbeiter die Zuordnung ausdrücklich auswählen; TRAKUNA darf sie nicht erraten. Die Warteschlange muss einen App-Neustart überstehen und Einträge erst nach bewusster Bestätigung des Mitarbeiters entfernen. Das Öffnen des Android-Druckdialogs ist nicht gleichbedeutend mit physisch bestätigtem Druck.
Dies ist ausschließlich eine Etiketten-Druckwarteschlange, kein Paketlager und keine Bestandsverwaltung. Jede Etikettdatei und die Warteschlangenmetadaten werden mit Android Keystore/AES-GCM verschlüsselt. Vor der Partnerzuordnung liegen vollständig geprüfte PDF-Dateien vorübergehend im privaten App-Cache; sie werden nach erfolgreicher Verschlüsselung oder bewusstem Verwerfen gelöscht und nach einem App-Neustart zur Zuordnung wiederhergestellt. Unvollständige .part-Dateien werden nicht wiederhergestellt. Grenzen: maximal 20 MB pro Etikett, 100 Etiketten und 100 MB Gesamtwarteschlange. Ein Teilen-Vorgang kann bis zu 20 Dateien desselben Partners übernehmen; unterschiedliche Partner werden getrennt zugeordnet. Zusätzlich muss jedes Etikett ausdrücklich einem einzelnen Paket desselben Partners zugeordnet werden. Ohne gültige Zuordnung bleibt der Druck gesperrt. Ändert sich die Paketzuordnung oder wird der Paketeintrag entfernt, ist die Druckfreigabe ebenfalls gesperrt, bis eine gültige Zuordnung erneut besteht. Der Druckdialog entfernt keinen Eintrag. Erst die ausdrückliche Bestätigung nach tatsächlichem Ausdruck entfernt die verschlüsselte Datei.

„Jeder Drucker“ kann nicht pauschal garantiert werden: Das hängt vom Druckermodell, unterstützten Drucksprachen und verfügbaren Android-Druckdiensten ab. Direkte WLAN-/Bluetooth-Protokolle werden nicht geraten oder ungeprüft implementiert. Die echte Druckerauswahl und Etikettenqualität müssen am konkreten Gerät getestet werden.

## 8. Ausdrücklich ausgeschlossen

- Sendungsverfolgung, Tracking-Ansicht und Statusabfragen.
- Eigenes Lagersystem und „Im Lager“-Modus; das wird separat entwickelt.
- Nachbildung der Partnerprogramme oder automatische Buchung.
- Automatische Carrier-Erkennung als Grundlage einer Partnerentscheidung.
- Zebra-/DataWedge-spezifische Steuerung.
- Cloud, Mehrgeräte-Synchronisierung und Mitarbeiterrollen.
- Zweite kanonische Android-App oder zweite universelle Scan-Engine.

## 9. W-PHONE-Ausrichtung

- Originale W-Signatur und Originalsymbol unverändert übernehmen; keine Neuzeichnung oder Recolorierung.
- Gold-Grün bleibt die offizielle W-Hauptvariante; Blau ist die W-Technologie-/Innovationsvariante und wird für TRAKUNA verwendet; Weiß ist die monochrome Kontrastvariante.
- Metallisches Waldgrün, Gold und Kupfer bleiben ergänzende Materialakzente. Die TRAKUNA-Oberfläche nutzt elektrisches Blau als primären Technologieakzent.
- Ruhige, klare, mobile Oberfläche ohne überladene Menüs.
- W-PHONE ist die übergeordnete Technologie- und Bedienvision; TRAKUNA bleibt die eigenständige Fachanwendung.

## 10. Abnahmekriterien

- Google Code Scanner startet auf einem unterstützten Android-Gerät.
- Paketpartner muss vor dem Scan ausgewählt sein.
- GLS-alphanumerische Codes und andere gültige Paketnummern werden nicht durch starre Ziffernfilter verworfen.
- EAN/UPC-Produktcodes werden beim Scannen als Produktbarcode abgewiesen.
- Mehrere Pakete nacheinander werden in einer gemeinsamen Liste gespeichert.
- Doppelte Codes werden verhindert; Partner kann pro Eintrag korrigiert werden.
- App-Neustart erhält den verschlüsselten Batch.
- Fehlerhafter Cache wird sichtbar gemeldet und nicht überschrieben.
- Erst nach Bestätigung werden Partnergruppen freigeschaltet.
- Jede Gruppe kopiert die zugehörigen Paketnummern und öffnet das korrekte Geschäftskundenportal.
- Mehrere Partneretiketten können nacheinander empfangen werden, ohne dass ältere Einträge überschrieben oder gelöscht werden.
- Jedes Etikett ist einer Partnergruppe und einem einzelnen Paket desselben Partners zugeordnet; bei fehlenden Metadaten erfolgt die Zuordnung ausdrücklich durch den Mitarbeiter.
- Der Druck ist gesperrt, solange die eindeutige Paketzuordnung fehlt oder nicht mehr zur aktuellen Sammelliste passt.
- Die Etikettenwarteschlange bleibt nach App-Neustart erhalten und wird nur nach bewusster Bestätigung geleert.
- Android Print Framework öffnet die Druckerauswahl und gibt ein Testetikett über den installierten Dienst aus; die physische Ausgabe wird separat geprüft.
- Alle Unit- und Instrumentierungstests sowie Build beziehen sich auf den exakten Commit.
- Realer Pixel-, Portal- und Druckertest sind separat dokumentiert.

## 11. Repository- und Statusregeln

Kanonischer Android-Quellcode liegt in [mouzzlii/Fuck](https://github.com/mouzzlii/Fuck). Der aktuelle Draft [PR #36](https://github.com/mouzzlii/Fuck/pull/36) wird auf diesen Umfang angepasst. [Pakete-Scanner PR #6](https://github.com/mouzzlii/Pakete-Scanner/pull/6) dient nur als Referenz für den Ablauf und den CI-Testaufbau, nicht als zweites dauerhaftes Android-Hauptprojekt.

Ein erfolgreicher Cloud-Build beweist nicht, dass die App auf dem Pixel, in den Partnerportalen oder mit einem physischen Drucker funktioniert. Vor der Produktionsfreigabe sind diese Tests erforderlich.
