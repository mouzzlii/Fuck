# TRAKUNA 2.0 – Implementierungs- und Abnahmestatus

**Stand:** 02.12.2026  
**Repository:** `mouzzlii/Fuck`  
**Arbeitszweig:** `docs/trakuna-minimal-scope`  
**PR:** [#36 – TRAKUNA 2.0](https://github.com/mouzzlii/Fuck/pull/36)  
**Status:** Draft – nicht releasefähig

## Umgesetzt im aktuellen Draft

- Mehrfachscan mit Google Code Scanner und manueller Eingabe; Partner wird vor jedem Scan ausdrücklich gewählt.
- Lokale AES-GCM-verschlüsselte Sammelliste, Dublettenprüfung, Partnerkorrektur und Bestätigung vor externer Aktion.
- Testmodus standardmäßig aktiv; externe Portalöffnung, Kopieren und echter Druck bleiben im Testmodus gesperrt.
- Partneretiketten können im Livebetrieb über Android Teilen empfangen, als PDF geprüft, verschlüsselt in eine persistente Warteschlange übernommen, einem Paket zugeordnet und über Android Print Framework ausgegeben werden.
- Diagnoseprotokoll speichert nur Ereignistypen/Fehler, keine Paketnummern oder Etiketteninhalte.
- Originalscan wird zusätzlich zum normalisierten Paketcode verschlüsselt gespeichert. Der Batch-Codec liest auch bisherige Vier-Feld-Einträge weiter.
- Android `versionCode` auf **57** angehoben; vorheriger Testzweig verwendete bereits 56.

## Isolierte technische Prüfung

- **8 Kotlin-Prüfungen bestanden** mit lokalem Kotlin-Compiler 1.9.0 / Java 21: AIM-Prefix-Entfernung, GLS-alphanumerischer Code, QR-Parameter, Ablehnung nicht unterstützter URL-Schemata, Raw-Scan-Erhalt, Rückwärtskompatibilität des alten Vier-Feld-Formats und Partnergruppierung.
- Das ist ausdrücklich **kein** Android-/Gradle-Build und kein Ersatz für Repository-Unit-Tests.

## Noch nicht verifiziert

- Der read-only Workflow-Änderungs-PR [#40](https://github.com/mouzzlii/Fuck/pull/40) wurde mit Commit `b6c722779c427abd2bd687e5f994b9a635193600` in `main` übernommen. Die aktuelle `.github/workflows/android.yml` enthält nun `pull_request` für Änderungen an `app/**` und den Build-Konfigurationsdateien; der Workflow ist read-only und nutzt keine Deployments.
- Für den zuvor geprüften PR-#36-Head `8605d517260113f8af146c76eb73caddacb640ee` lieferte GitHub keinen zugehörigen Workflow-Lauf und keinen Combined-Status. Der aktuelle Dokumentations-Commit muss erneut auf einen CI-Lauf geprüft werden. Der Android-/Gradle-Build, Repository-Unit-Tests, Android-Lint und Instrumentierung sind daher weiterhin **nicht bestätigt**. Eine Synchronisierung des PR-Zweigs mit `main` bzw. eine neue PR-Aktualisierung ist erforderlich, um den Trigger praktisch nachzuweisen.
- Vollständiger Gradle-Build, Unit-Tests, Android-Lint und Instrumentierung sind nicht bestätigt.
- Keine APK aus dem aktuellen Head als erfolgreich gebaut oder installiert behauptet.
- Kein Test auf dem Pixel mit Google Code Scanner/Kamera.
- Keine reale Anmeldung oder Partnerübergabe mit Shop-Zugangsdaten.
- Kein physischer WLAN-/Bluetooth-Druckertest. Android Print Framework zeigt den Systemdruckdialog; genau ein dauerhaft ausgewählter Drucker ist am konkreten Gerät noch abzunehmen.
- Keine stabile Betreiber-Signierung konfiguriert. Debug-APKs können je CI-Lauf unterschiedliche Signaturen haben; ein Update über eine bereits installierte Debug-Version ist daher nicht garantiert.

## Daten- und Update-Sperre

- Der alte v1.x-`ShipmentStore`-/Handoff-Datenbestand wird im v2.0-Code nicht mehr gelesen. Der alte Store verwendete `SharedPreferences("trakuna_shipments")`, den verschlüsselten Schlüssel `records_encrypted_v2` (Legacy-Klartext: `records_v1`) und den Android-Keystore-Alias `de.trakuna.app.shipments.aes.v1`. V2 verwendet stattdessen `trakuna_parcel_batch_v1` und `de.trakuna.app.parcel_batch.aes.v1`; eine automatische Übernahme ist nicht implementiert.
- Beide Stände verwenden weiterhin `applicationId = "de.trakuna.app"`; V1 hatte `versionCode 54`, V2 `versionCode 57`. Ein Android-In-place-Update kann die privaten App-Daten grundsätzlich erhalten, wenn Paket-ID und installierte Signatur kompatibel sind. Das bedeutet jedoch **nicht**, dass V2 den alten Datenbestand lesen kann. Der alte SharedPreferences-Bestand wird vom neuen Code nicht absichtlich gelöscht, ist aber in V2 nicht sichtbar.
- V1 besitzt einen manuellen JSON-Backup-Export (`ShipmentStore.exportBackupJson()`) und eine Wiederherstellung. Der Export enthält Sendungsnummern, Empfängernamen und interne Notizen **unverschlüsselt**; die V1-Oberfläche warnt ausdrücklich davor und verlangt einen vertrauenswürdigen Speicherort.
- **Wichtige Präzisierung: Ein V1-Backup allein reicht für das V2-Update NICHT aus.** Der aktuelle V2-Zweig enthält weder den alten `ShipmentStore` noch eine JSON-Backup-Import-/Wiederherstellungsoberfläche. Das V1-Format (`TRAKUNA_BACKUP`, Schema bis Version 2, `records` mit Sendungs-/Verlaufseinträgen) ist nicht das V2-Sammellistenformat (`ParcelEntry` mit Code, Partner, Zeitstempel und Originalscan). Es gibt deshalb aktuell keinen nachgewiesenen Weg, die V1-Sicherung in V2 einzulesen.
- Vor Freigabe muss ein expliziter, getesteter Übergang entwickelt werden: V1-JSON sicher auswählen und streng validieren, Datensätze nachvollziehbar in das V2-Datenmodell abbilden (nicht darstellbare Felder/Verläufe transparent behandeln), Vorschau mit Anzahl und Konflikten zeigen, erst nach ausdrücklicher Bestätigung schreiben und anschließend durch erneuten Export/Read-back die Vollständigkeit prüfen. Die alte V1-App und ihre Daten bleiben bis zum erfolgreichen Abnahmetest unangetastet. Falls die Modelle nicht verlustfrei abbildbar sind, müssen V1-Daten separat lesbar/archivierbar bleiben; keine stillschweigende Verwerfung.
- Die Debug-/Release-Signatur ist nicht als kompatibel nachgewiesen. Keine Debug-APK über eine bestehende Shop-Installation installieren. Auch mit vorhandenem V1-JSON-Backup darf das reale Update erst erfolgen, wenn der V2-Import oder eine gleichwertige geprüfte Migrationslösung implementiert und abgenommen ist.
- **Nicht über eine bestehende Installation mit wichtigen lokalen Daten installieren und die alte App nicht deinstallieren**, bevor ein getesteter Export-/Migrationsweg feststeht.
- `versionCode 57` behebt nur die Versionsreihenfolge gegenüber Version 56; es löst keine Signaturinkompatibilität und keine Migration alter Datensätze.
- Die Zugangsdaten für Partnerportale werden nicht in TRAKUNA gespeichert. Die Anmeldung bleibt im jeweiligen Browser/Partnerportal; falls gewünscht, kann dessen Passwortmanager die Zugangsdaten verwalten.

## Partnerziele – Recherche

- Österreichische Post Post-Labelcenter: `https://plc.post.at/` – offizielle Post-Seite beschreibt PLC als Geschäftskunden-Versandsoftware.
- DPD Business: `https://business.dpd.at/`.
- Hermes Österreich Geschäftskundenbereich: `https://www.myhermes.at/geschaeftskunden/uebersicht/`; die genaue vertragsspezifische Portal-Loginadresse ist nicht öffentlich eindeutig belegt.
- GLS YourGLS: offizieller Login-Link auf der GLS-Austria-Geschäftskundenseite.
- UPS CampusShip: offizieller UPS-Businessversanddienst; Zugang hängt von einem freigeschalteten CampusShip-Konto ab.
- DHL Österreich: `https://www.dhl.com/at-de/home/login.html` – allgemeiner Kundenportal-Einstieg; das passende DHL-Produktportal hängt vom Vertrag ab.
- FedEx Österreich: `https://www.fedex.com/de-at/shipping-tools/online-shipping.html` – offizieller FedEx Ship Manager.

## Freigabekriterien

PR bleibt Draft, bis der Android-Build/CI, die sichere Update-/Datenstrategie, die Installation auf dem Pixel, die Testmodus-Sperren, die tatsächlichen Partnerzugänge und der physische Druckertest nachweislich geprüft sind. Keine echten Paketaktionen ohne ausdrückliche Livefreigabe.
