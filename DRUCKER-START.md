# TRAKUNA 2.0 – Druckerstart auf Android

Diese Anleitung gilt für den aktuellen v2.0-Sollumfang. Sie ersetzt keine Herstelleranleitung des Druckers.

## Grundprinzip

TRAKUNA steuert keine Druckerhardware direkt. Partnerprogramme geben Etiketten an TRAKUNA zurück; TRAKUNA speichert sie verschlüsselt, ordnet jedes Etikett einem Paket desselben Partners zu und übergibt den Druckauftrag über das Android Print Framework an den eingerichteten Druckdienst.

WLAN und Bluetooth werden durch Android-Druckdienste bzw. passende Herstellertreiber bereitgestellt. TRAKUNA benötigt dafür keine eigene Zebra-, DataWedge- oder Bluetooth-Protokollimplementierung.

## Einrichtung

1. Den vom Betreiber freigegebenen Drucker über WLAN oder Bluetooth nach Herstelleranleitung verbinden.
2. Falls nötig, die offizielle Druckdienst-App des Herstellers aus Google Play installieren.
3. Android-Einstellungen öffnen und unter **Drucken** bzw. **Verbundene Geräte / Verbindungseinstellungen** den passenden Druckdienst aktivieren. Der genaue Menüpfad hängt von Android-Version und Hersteller ab.
4. In TRAKUNA **DRUCKDIENSTE EINRICHTEN** öffnen. Prüfen, ob Android den erwarteten Druckdienst anzeigt.
5. Zunächst mit einem freigegebenen Testetikett prüfen, ob Papierformat, Ausrichtung und Vorschau stimmen.

## Etikettendruck

1. Im Partnerprogramm ein oder mehrere Etiketten über **Teilen** an TRAKUNA senden.
2. Den zugehörigen Paketpartner ausdrücklich auswählen.
3. In der TRAKUNA-Etikettenwarteschlange jedes Etikett dem konkreten Paket derselben Partnergruppe zuordnen.
4. **DRUCKEN** wählen und im Android-Druckdialog den eingerichteten Drucker sowie Vorschau und Etikettengröße kontrollieren.
5. Erst nach tatsächlicher Ausgabe **GEDRUCKT BESTÄTIGEN & ENTFERNEN** wählen. Das Öffnen des Druckdialogs entfernt das Etikett nicht.

## Testmodus und Sicherheit

- Neuinstallationen starten im Testmodus. Echte Partnerübergaben und Etikettendruck sind gesperrt.
- Livebetrieb nur über den sichtbaren Schalter und die ausdrückliche Bestätigung aktivieren.
- Ein Etikett ohne gültige Zuordnung zu einem Paket desselben Partners kann nicht gedruckt werden.
- Die Sammelliste kann nicht geleert werden, solange Etiketten auf Druckbestätigung warten.
- Etiketten und Warteschlangenmetadaten sind nach der Partnerzuordnung mit Android Keystore/AES-GCM verschlüsselt.
- Nicht zugeordnete Importdateien liegen vorübergehend im privaten App-Cache und werden nach Zuordnung oder bewusstem Verwerfen gelöscht.
- Es werden keine Druckerpasswörter oder Partnerzugangsdaten in TRAKUNA gespeichert.

## Kompatibilitätsgrenze

TRAKUNA nutzt Android Print Framework. Ein Drucker ist daher nur nutzbar, wenn für ihn ein kompatibler Android-Druckdienst oder Herstellertreiber installiert ist. Eine pauschale Garantie für jedes WLAN- oder Bluetooth-Druckermodell wäre technisch nicht seriös. Der Druckdialog zeigt die tatsächlich verfügbaren Drucker.

## Abnahme vor dem Pilot

- [ ] Drucker vom Betreiber freigegeben und über WLAN oder Bluetooth verbunden.
- [ ] Passender Android-Druckdienst aktiviert.
- [ ] Testetikett zeigt richtige Größe und Ausrichtung.
- [ ] Etikett kann einem Paket desselben Partners zugeordnet werden.
- [ ] Druckdialog allein entfernt keinen Warteschlangeneintrag.
- [ ] Physischer Ausdruck wird bestätigt; erst dann wird der Eintrag entfernt.
- [ ] Testmodus bleibt Standard; Livebetrieb nur nach ausdrücklicher Freigabe.
