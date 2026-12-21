# Prüfplan · Schule

## Bisherige Prüfungen

Alle 165 XCTest-Fälle des Gesamtstands liefen unter Linux mit Swift 6.2 im Swift-5-Sprachmodus fehlerfrei. Die Tests liefen mit einer von Berlin abweichenden Systemzeitzone. Eine separate Arbeitskopie verwendete Ersatzimplementierungen für Apple-spezifische Speicher- und Systemaufrufe und lud Ressourcen aus einem temporären Swift-Paket. Die Auslieferung enthält die iOS-Quellen und die Tests für Xcode.

| Testbereich | Fälle |
|---|---:|
| Datum, Formatierung, Routen, Navigation, Speicherung und JSON-Decoder | 37 |
| Stundenwechsel, Widget-Daten, Zeitleisten und Widget-Inhalte | 34 |
| Heute, Woche und Ausrichtung im iPad-Raster | 21 |
| Aufgaben einschließlich Eingabevalidierung | 19 |
| Moodle | 15 |
| Post und Verlauf | 17 |
| Einstellungen | 13 |
| Temporäre Dateien, Typprüfung, gemischte JSON-Werte und Moodle-Cache | 4 |
| Zeitfenster und Zustandsdaten der Live Activity | 5 |
| **Gesamt** | **165** |

Zusätzlich geprüft wurden folgende Abläufe.

- Für jeden Stand von 2 bis 8 hat eine für Linux angepasste XcodeGen-Version 2.49.1 das Projekt aus dem entpackten Archiv erzeugt. Geprüft wurden Quellen, Ressourcen, Einbettung der Erweiterung, Entitlements, gemeinsame Schriften, Schema und Simulator-Testziel. Der Swift-Parser hat jeweils die Debug- und Release-Quellen mit Ziel iOS 17 gelesen.
- Gegen eine lokale Instanz der FastAPI-Referenz mit Demodaten wurden Anmeldung, Fehlermeldung, Wiederherstellung, Datumsauswahl, Offline-Verhalten, Sitzungsablauf, Abmeldung und Rollenwechsel geprüft. Beim Test der Freundesrolle wurde das Schulmanager-Gegenstück simuliert. Für den isolierten Test waren zwei leere HTML-Dateien für die im Referenzpaket fehlenden Seiten `gast.html` und `android.html` und ein lokaler Kalenderersatz hinterlegt. Die Serverquellen blieben unverändert.
- Ein separater lokaler Testdienst prüfte die HTTP-Methoden, die unveränderten Dateibytes beim Moodle-Upload, Dateinamen mit Sonderzeichen, die Entwurfsnummer, Dateitypen, das Entfernen temporärer Dateien und die Widget-Reaktion auf erfolgreiches und abgelehntes Abhaken. Dabei wurde weder eine echte Nachricht verschickt noch eine echte Aufgabe abgegeben.
- Die Shell-Skripte wurden syntaktisch und ihr Ablauf mit simulierten Apple-Befehlen geprüft. Ein Simulatorlauf oder ein signierter Gerätebuild ist damit noch nicht belegt.

## Auf dem Mac und auf den Geräten prüfen

Für den vollständigen Durchlauf den Ordner `ios` im Hauptverzeichnis nutzen. Das Skript `./scripts/test-simulator.sh` führt den Apple-Build und die Tests aus. Bei einem Fehler sind die erste Meldung mit Dateiname und Zeile in `build/simulator.log` sowie die Xcode-Version hilfreich. Vor dem Teilen persönliche Daten und Zugangsinformationen entfernen.

### Etappe 2 · Gemeinsame Daten und Stundenwechsel

- [ ] In einem Testkonto anmelden und unter **Konto und App → Status** den Gruppennamen prüfen. W1 „Stundenplan“, W2 „Stundenplan breit“ und W10 „Beginn & Schluss“ hinzufügen. Zur App zurückkehren. Die Anzeige „Widget-Daten“ sollte einen Zeitstempel erhalten.
- [ ] Vor Unterrichtsbeginn, in einer Pause, während einer Stunde und nach der letzten Stunde Fach, Raum, Änderung und Uhrzeit mit dem Tagesplan vergleichen. Sperrbildschirm und StandBy berücksichtigen.
- [ ] Mit gefülltem Cache offline starten und erneut laden. Danach die Verbindung herstellen. Nach Abmeldung dürfen frühere Daten beim nächsten Widget-Laden nicht mehr erscheinen.

### Etappe 3 · Heute und Woche

- [ ] Die Bildschirme mit den Referenzen 01 und 02 in Hell und Dunkel vergleichen. Mit Wischen, Pfeilen und dem Rücksprung zum aktuellen Tag navigieren. Den Sekunden-Countdown in den letzten 15 Minuten, Pausen, EVA und Ferien prüfen.
- [ ] Im Testkonto eigenen Unterricht eintragen und für einen einzelnen Tag „Fällt aus“ und anschließend „Findet doch statt“ wählen. Diese Änderung darf die Zahl der fremden Planänderungen nicht erhöhen.
- [ ] Eine Woche vor- und zurückblättern. Durch Antippen eines Wochentags muss sich genau dieser Tag öffnen.

### Etappe 4 · Aufgaben

- [ ] Die fünf Reiter mit den Referenzen 03 bis 08b vergleichen. Erledigte ausblenden, frühere Einträge öffnen, die Fehlzeiten filtern und die EVA-Auswertung umstellen.
- [ ] Hausaufgabe, Klausur und Beurlaubung im Testkonto anlegen, bearbeiten und löschen. Ungültige Datums- und Stundenangaben prüfen. Beim Abhaken ohne Netz muss die bisherige Anzeige zurückkehren.

### Etappe 5 · Moodle und Post

- [ ] Die Referenzen 09 bis 14 abgleichen. Moodle verbinden, Kurse anheften und wieder lösen, Unterabschnitte öffnen sowie Links, PDF, Bild und andere Anhänge prüfen.
- [ ] Zwei Testdateien mit Sonderzeichen hinzufügen und den Entwurf speichern. Eine Datei entfernen, die Rückfrage zur endgültigen Abgabe abbrechen und den Entwurf kontrollieren. Für den vollständigen Abgabetest eine dafür vorgesehene Testaufgabe verwenden.
- [ ] In einer Testunterhaltung ältere Nachrichten laden. Der sichtbare Lesepunkt soll erhalten bleiben. Enter fügt eine neue Zeile ein. Erst die Bestätigung mit Empfängern, Betreff und Text darf senden. Bei Verbindungsabbruch zuerst den Verlauf neu laden. Keine doppelte Sendung auslösen.
- [ ] Mit Freundescode anmelden. Post und der direkte Link auf eine Unterhaltung müssen gesperrt bleiben.

### Etappe 6 · Verlauf und Einstellungen

- [ ] Referenzen 15 bis 17 abgleichen. Beim Öffnen des Verlaufs muss der Hinweis auf neue Einträge verschwinden. Weitere Einträge nachladen.
- [ ] Alle für die jeweilige Rolle sichtbaren Gruppen öffnen. Speicherverhalten, Benachrichtigungseinstellungen, Briefing, Abruf, Bus, Kalender-Abo, eigenen Unterricht und Freunde prüfen. Kalenderlinks und Einladungen im Testkonto belassen.
- [ ] Unter **Benachrichtigungen** die Testmitteilung senden und antippen, der Verlauf muss sich öffnen. Eine Klausur für morgen eintragen und die Erinnerung zur eingestellten Uhrzeit abwarten.
- [ ] System, Hell und Dunkel nacheinander einstellen. Abmeldung zuerst abbrechen und dann bestätigen. Beim Kontowechsel dürfen keine früheren Entwürfe oder Dateien angezeigt werden.

### Etappe 7 · Weitere Widgets und Live Activity

| Widget | Kontrolle |
|---|---|
| W3 Tagesplan | Automatisch und Immer morgen, Zeilenlink und Startknopf |
| W4 Hausaufgaben | Fachfilter, erfolgreiche und abgelehnte Änderung |
| W5 Nächste Klausur | Heute, morgen, innerhalb von drei Tagen und leere Liste |
| W6 Bus | Zeitstempel, deaktivierter Check, Verspätung und Ausfall |
| W7 Änderungen | Aktueller und nächster Schultag mit jeweils passendem Link |
| W8 Moodle-Fristen | Überfällige zuerst, Link auf die richtige Aufgabe |
| W9 Woche | Freitagnachmittag, Wochenende, Ferien und extragroße Ansicht |
| W11 Ferien-Countdown | Schultage vor Ferien und freie Tage während der Ferien |
| W12 Post | Ungelesene Unterhaltung, leeres Postfach und Freundesrolle |
| W13 Schulblick | Alle vier Kacheln und Ziele, bei Freunden Unterrichtsende |

- [ ] In Xcode die 13 Widget-Vorschauen für Unterricht, Ferien, fehlende Daten und Fehler prüfen. Auch getönte Darstellung und fette Systemschrift prüfen.
- [ ] Auf dem Gerät „Laufende Stunde“ aktivieren. Vor dem Startfenster, 15 Minuten vor der ersten Stunde und in der Pause testen. Es darf höchstens eine Aktivität geben. Sperrbildschirm und auf unterstützten Geräten die Dynamic Island prüfen.
- [ ] Ab iOS 18 die beiden Controls hinzufügen. „Heute“ muss zur Tagesansicht führen. Die Live Activity starten, wieder beenden und nach der letzten Stunde kontrollieren. Die App nach einem längeren Hintergrundaufenthalt erneut öffnen.

### Etappe 8 · iPad und Bedienungshilfen

- [ ] Mit einer geöffneten Moodle-Aufgabe oder Unterhaltung drehen und die Fensterbreite ändern. Die gewählte Unterseite soll erhalten bleiben. Seitenleiste ein- und ausklappen, die Symbole bleiben dabei sichtbar. Post mit geöffneter Unterhaltung und Moodle ab 1.100 Punkten Inhaltsbreite zweispaltig prüfen.
- [ ] Die iPad-Referenzen im Hoch- und Querformat vergleichen. Gleiche Stunden müssen im Wochenraster auch bei Lücken und zusätzlichen Klausuren auf gleicher Höhe stehen.
- [ ] Mit externer Tastatur **⌘1–⌘5** für die verfügbaren Bereiche, **⌘R** zum Neuladen, **⌘N** für einen neuen Eintrag, **⌘,** für die Einstellungen und die Pfeiltasten für Tag und Woche testen. **⌘↩** in Post muss die Bestätigung öffnen.
- [ ] Fette Schrift, VoiceOver und Dynamic Type bis mindestens „Bedienungshilfen 2“ einschalten. Beschriftungen, Reihenfolge, horizontale Reiter, Schaltflächen, Formularblätter und Zeigereffekte prüfen.
- [ ] Nach Installation über SideStore den Gruppentest aus Etappe 2 mit derselben Installation wiederholen. Die Prüfung umfasst das Lesen einer neu geänderten Testaufgabe durch das Widget und das Zurückschreiben über W4.
