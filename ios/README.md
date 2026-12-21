# Schule für iPhone und iPad

Der Ordner `ios` enthält das vollständige Projekt nach Etappe 8. Alle vorangegangenen Etappen sind bereits integriert.

## Auf dem Mac starten

Xcode 26, einen iOS-Simulator ab iOS 17 und XcodeGen verwenden. Im Terminal in den entpackten Hauptordner wechseln.

```bash
cd ios
./scripts/test-simulator.sh
open Schule.xcodeproj
```

Das Skript erzeugt das Projekt beim ersten Aufruf, wählt bevorzugt einen laufenden Simulator und führt die Tests aus. Bei mehreren Geräten nimmt es auch eine Simulator-UDID als erstes Argument an. Das Protokoll liegt in `build/simulator.log`. Nach Strukturänderungen das Projekt mit `xcodegen generate` neu erzeugen.

In Xcode das Schema **Schule** und einen iPhone- oder iPad-Simulator auswählen. Mit **⌘R** starten und mit **⌘U** die Tests wiederholen. Die ersten Schritte und die gerätespezifischen Prüffälle stehen in [PRUEFPLAN.md](PRUEFPLAN.md).

**Anmeldung** · Das Passwortfeld nimmt auch einen Freundescode an. Debug erlaubt die Adresse eines vorhandenen Demo-Servers, etwa `http://localhost:8765` ohne `/api`. Release verwendet `https://schule.gayjetlag.de`. Das Paket enthält weder Zugangsdaten noch einen eigenen Server. Das Öffnen einer ungelesenen Unterhaltung kann eine Lesebestätigung auslösen. Für Schreibtests eine Testumgebung verwenden.

## Projektaufbau

| Bereich | Inhalt |
|---|---|
| `App/Screens` | Login, Heute, Woche, Aufgaben, Moodle, Post, Verlauf und Einstellungen |
| `App/Navigation` | Navigation pro Bereich, System-Tab-Leiste, eigene iPad-Seitenleiste, Schnellaktionen, URL-Schema und Tastatur |
| `App/Files` | Quick Look, Teilen und Safari |
| `Shared` | API, Modelle, Fachlogik, Design, App Group, Cache und gemeinsame Intents |
| `Widgets` | W1 bis W13, Zeitleisten, Vorschauen, Live Activity und zwei Controls |
| `Tests` | XCTest mit 37 JSON-Beispielen und zusätzlichen Grenzfällen |
| `Config`, `project.yml` | Plists, Entitlements, Targets und Schema |
| `UITests` | Bedienung im Simulator mit Bildern aller Seiten |
| `scripts` | Simulatorprüfung, Oberflächentests und IPA-Erzeugung |

Die installierbaren Targets heißen **Schule** und **SchuleWidgets**. **SchuleTests** ist auf den Simulator beschränkt. Die Projektdatei wird von XcodeGen erzeugt. Alle App-Funktionen verwenden Apple-Frameworks. **SchuleUITests** bedient die App gegen den Demo-Server (`scripts/ui-tests.sh`) und speichert Bilder aller Seiten in `build/screenshots`. Der Server bleibt unverändert.

**Mitteilungen** · Ein kostenloser Apple-Account erlaubt keinen Remote-Push. Die App fragt deshalb selbst beim Server nach, wenn iOS ihr oder einem Widget Zeit gibt, und zeigt Neuigkeiten als lokale Mitteilung (`NoticeCenter`, `NoticeLogic`). Klausur-Erinnerungen und Briefing plant sie voraus, sie kommen zur eingestellten Uhrzeit.

## App Group und SideStore

1. Für einen direkten Gerätebuild in Xcode bei beiden installierbaren Targets unter **Signing & Capabilities** dasselbe Team auswählen. Ist die Bundle-ID vergeben, `BUNDLE_PREFIX` in `project.yml` ändern, das Projekt neu erzeugen und die Teamauswahl prüfen.
2. Für SideStore im Ordner `ios` den Befehl `./scripts/build-ipa.sh` ausführen. Er erzeugt das Projekt neu, baut Release und signiert die eingebettete Erweiterung und danach die App ad hoc mit ihren jeweiligen Entitlements. Das Skript kontrolliert die App Group in beiden Signaturen und schreibt `build/Schule.ipa`.
3. Bei der Installation die Widget-Erweiterung behalten. Nach der Anmeldung ein Widget hinzufügen. Unter **Einstellungen → Konto und App → Status** die App Group und den Stand der Widget-Daten prüfen. Vor Etappe 6 ist der Status direkt unter Einstellungen zu finden.

Die App sucht zuerst nach dem von SideStore hinterlegten Namen in `ALTAppGroups` und prüft den tatsächlichen Containerzugriff. Wenn die Gruppe fehlt, arbeitet die App mit lokalem Speicher. Das Widget hat dann keinen Zugriff auf die Daten. Eine leere Anzeige nach der Installation zuerst an beiden Signaturen und der eingebetteten Erweiterung prüfen.

## Verhalten und Grenzen

- Uhrzeiten und Datumswechsel beziehen sich auf Europe/Berlin. Die Anmeldung speichert das Sitzungscookie. Passwörter, Unterhaltungen unter `/thread/`, Einladungen und persönliche Verwaltungslinks bleiben aus dem Antwortcache. Lokale Antwortentwürfe und die Dateiauswahl für Abgaben bleiben während der Sitzung im Arbeitsspeicher. Ein Prozessneustart verwirft sie.
- Der automatische Start der Live Activity ist standardmäßig aus. Der Schalter liegt unter **Einstellungen → Benachrichtigungen**. Innerhalb des Unterrichtsfensters ist ein manueller Start möglich. Nach manuellem Stopp erfolgt am selben Tag kein automatischer Neustart. Ein manueller Start oder erneutes Einschalten hebt diese Sperre auf.
- Das Unterrichtsfenster beginnt 15 Minuten vor der ersten regulären Stunde und endet mit der letzten. Die App setzt ein Limit von acht Stunden. Im Vordergrund prüft sie die Zeitgrenzen. Im Hintergrund hängen Aktualisierung und Ende vom nächsten durch iOS erlaubten Lauf ab. Der Countdown läuft bis zur aktuellen Grenze. Ein veralteter Stand wird gekennzeichnet.
- Die beiden Kontrollzentrum-Elemente sind ab iOS 18 vorgesehen. **Heute** verwendet einen eigenen `OpenIntent`, der intern dieselbe Route wie `schule://heute` öffnet. Apples `OpenURLIntent` verlangt einen Universal Link. Die App kommt ohne Associated Domains aus.
- Die IPA wird erst auf dem Mac gebaut. Simulator, Apple-SDK-Typprüfung, Signatur, Installation und Darstellung auf echten Geräten sind die noch offenen Prüfungen. Die Vorprüfung ist im Prüfplan ausgewiesen.

[Apple-Dokumentation zu OpenURLIntent](https://developer.apple.com/documentation/appintents/openurlintent) · [Controls](https://developer.apple.com/documentation/widgetkit/creating-controls-to-perform-actions-across-the-system) · [LiveActivityIntent](https://developer.apple.com/documentation/appintents/liveactivityintent)
