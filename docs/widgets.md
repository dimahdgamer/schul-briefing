# Widgets (iOS und Android)

Diese Datei beschreibt alle Widgets der App, plattformneutral. Beide Apps bauen alle davon
(Unterschiede auf Android: siehe unten). Wer ein Widget auf einer
Plattform nachbaut, hält sich an diese Datei, damit beide gleich aussehen und dasselbe sagen.

Stand: 2026-12-22. Ausgewählt vom Besitzer: W1–W2 (vorhanden) plus W3–W13 (neu), dazu Live Activity
und Kontrollzentrum (nur iOS).

## Gemeinsame Regeln

**Daten.** Jedes Widget nutzt nur Endpunkte, die es schon gibt. Die App legt jede geladene Antwort
in einen gemeinsamen Speicher (iOS: App Group, Android: Cache-Datei der App). Das Widget liest zuerst
von dort und lädt selbst nach, wenn die Daten zu alt sind (Regel unten). Es braucht dafür die Sitzung
der App (Cookie), es gibt keinen eigenen Login im Widget.

| Endpunkt | Liefert | Widgets |
|---|---|---|
| `GET /api/overview` | Tag (`day`), `next_exam`, `open_homework`, `holidays`, `unread_letters`, `unread_messages`, `status` | W1, W2, W3, W5, W7, W10, W11, W12, W13 |
| `GET /api/overview?date=JJJJ-MM-TT` | derselbe Aufbau für einen anderen Tag | W3 (Einstellung „Morgen“), W7 |
| `GET /api/homework` | `items[]` mit `id`, `subject`, `text`, `due`, `done`, `eva`, `due_estimated` | W4, W13 |
| `POST /api/homework/{id}` `{"done": true}` | Abhaken (liegt auf dem Server, gilt auf allen Geräten) | W4 |
| `GET /api/exams` | `items[]` mit `subject`, `date`, `start`, `end`, `type` | W5 |
| `GET /api/bus` | `enabled`, `state` (`ontime`, `late`, `cancelled`, `missed`, `unknown`, `error`, `unset`, `none`), `text`, `stop` | W6 |
| `GET /api/moodle` | `status.connected`, `deadlines[]` mit `name`, `course`, `date`, `time`, `overdue`, `cmid`, `course_id` | W8 |
| `GET /api/week?start=JJJJ-MM-TT` | `days[]` Mo–Fr mit `lessons`, `exams`, `holiday` | W9 |
| `GET /api/inbox` | `threads[]` (`subject`, `sender`, `unread`, `last_at`), `letters[]` (`title`, `sender`, `unread`) | W12 |
| `GET /api/me` | `role` (`owner` oder `friend`) | W12 |

**Aktualisieren.**
- Die Anzeige wechselt genau an den Zeitpunkten aus `nextBoundary` (`NowNext.kt`): 60 und 15 Minuten
  vor jeder Stunde, zu jedem Stundenbeginn und zu jedem Stundenende. iOS: eine Timeline mit einem
  Eintrag je Zeitpunkt, für den ganzen Tag im Voraus. Android: Wecker auf den nächsten Zeitpunkt.
- Neu vom Server laden: wenn die Daten älter als 30 Minuten sind, nach Schulschluss (dann liefert der
  Server schon den nächsten Schultag, siehe `dayIsOver`) und um Mitternacht.
- Bus (W6) an Schultagen im Überwachungsfenster: so oft, wie das System es erlaubt (iOS etwa alle 15 Minuten).
- Öffnet man die App, stößt sie das Neuladen aller Widgets an.

**Ohne Daten.** Gibt es keine Daten, zeigt das Widget „Keine Daten · App öffnen zum Laden“. Sind die
Daten nur alt (Netz fehlt), zeigt es sie trotzdem, mit „Stand 07:12“ in der kleinen Zeile.

**Aussehen.** Farben, Schriften und Abstände wie in der App (Tokens in `frontend/css/app.css`,
`android/.../ui/theme/`). Laufende Stunde: Bernstein-Markierung (`amber`). Änderung: Text in `yellow`,
Entfall/EVA durchgestrichen oder in `muted`, Fehler in `red`. Hell und dunkel nach System. Auf dem
Sperrbildschirm, in StandBy und bei getönten Icons (iOS) einfarbig, ohne eigene Hintergrundfarbe.

**Texte.** Deutsch, kurz. Fachnamen über `shortSubject` (zum Beispiel „Katholische Religionslehre“ → „Religion“).
Die Wörter „Jetzt“, „Danach“, „Gleich“, „Pause“, „Freistunde“, „Morgen“, „Beginn“, „Schluss“ kommen aus
`nowNext` und sind auf allen Plattformen gleich.

**Antippen.** Öffnet die App an der passenden Stelle (Deep Link, siehe jedes Widget). Knöpfe im Widget
(W4, W3/W1 Live-Knopf) lösen ihre Aktion aus, ohne die App zu öffnen.

**Einstellbar** („Widget bearbeiten“ auf iOS, Konfigurations-Activity auf Android): nur wo unten genannt.

**Freunde.** Freunde mit eigener Oberfläche haben dieselben Widgets, außer W12 (Post), das dann
„Nur für den Besitzer“ zeigt.

## Größen

| Name hier | iOS | Android (Glance) |
|---|---|---|
| klein | `systemSmall` | 2×1 oder 2×2 |
| mittel | `systemMedium` | 4×1 oder 4×2 |
| groß | `systemLarge` | 4×4 |
| extra groß | `systemExtraLarge` (nur iPad) | – |
| Sperr-Kreis | `accessoryCircular` | nur Samsung: 1×1 |
| Sperr-Rechteck | `accessoryRectangular` | nur Samsung: 2×1 |
| Sperr-Zeile | `accessoryInline` | – |

## Die Widgets

### W1 Stundenplan (vorhanden)
- **Größen:** klein, Sperr-Rechteck, Sperr-Zeile.
- **Inhalt:** Ergebnis von `nowNext()`. Oben die kleine Zeile (`eyebrow`, zum Beispiel „Jetzt · bis 09:25“),
  groß das Fach (`title`), darunter Raum und Änderung (`detail`). Läuft eine Stunde: Bernstein-Punkt.
  Ist eine Änderung: `detail` in `yellow`.
- **Sperr-Zeile:** „Mathe · A112 · bis 09:25“. **Sperr-Rechteck:** `eyebrow`, `title`, `detail`, auf iOS mit
  Countdown bis `countdownTo` (`Text(timerInterval:)`).
- **Antippen:** Heute.

### W2 Stundenplan breit (vorhanden)
- **Größen:** mittel.
- **Inhalt:** drei Blöcke in einer Zeile: jetzt bzw. als Nächstes, danach (`after`), Schulschluss mit
  `end` und der Zahl der Änderungen (`changes`) oder der restlichen Stunden (`left`). Kleine Zeilen über
  `compactEyebrow`.
- **Antippen:** Heute.

### W3 Tagesplan
- **Größen:** groß, extra groß.
- **Inhalt:** Kopf: Tag („Heute“, „Morgen“, „Mo 22.12.“) und „07:55–13:10“. Darunter alle Stunden des
  Tages als Liste wie in Heute: Nummer, Zeit, Fach, Raum, Zustand. Die laufende Stunde hat die
  Bernstein-Füllung (`nowFill`), vergangene Stunden sind `muted`. Entfall und EVA durchgestrichen,
  Vertretung und Raumwechsel mit Text in `yellow`, Klausur als eigene Zeile. Freistunden und Pausen
  über 30 Minuten als schmale Zeile „Freistunde“. Passt nicht alles hinein: die letzten Zeilen zu
  „+2 weitere“ zusammenfassen.
- **Ohne Unterricht:** Ferienname und „Wieder ab …“ (aus `day.break`) oder „Kein Unterricht“.
- **Nach Schulschluss:** zeigt den nächsten Schultag.
- **Einstellbar:** „Automatisch“ (Standard: heute, nach Schulschluss der nächste Schultag) oder „Immer morgen“.
- **Antippen:** Heute; Tippen auf eine Stunde: Heute an diesem Tag.

### W4 Hausaufgaben
- **Größen:** mittel (3 Aufgaben), groß (bis 8 Aufgaben).
- **Inhalt:** offene Aufgaben (`done == false`, `due >= heute`), sortiert nach `due`. Je Zeile: runder
  Knopf zum Abhaken, Fach (`shortSubject`), Text einzeilig gekürzt, rechts die Fälligkeit („heute“,
  „morgen“, „Do“, „22.12.“; bei `due_estimated` mit „ca.“). EVA-Aufgaben mit kleinem Tag „EVA“.
  Kopf: „Hausaufgaben · 5 offen“. Keine offenen: „Alles erledigt“.
- **Knopf:** `POST /api/homework/{id}` mit `{"done": true}`, danach das Widget neu laden. Schlägt es fehl:
  Haken wieder entfernen, Zeile bleibt. iOS: App Intent (`Button(intent:)`), Android: `actionRunCallback`.
- **Einstellbar:** Fach-Filter (alle oder ein Fach).
- **Antippen:** Aufgaben → Hausaufgaben.

### W5 Nächste Klausur
- **Größen:** klein, Sperr-Kreis, Sperr-Rechteck.
- **Inhalt:** die nächste Klausur ab heute (`next_exam` aus `/overview`, für mehrere `/exams`). Klein:
  „Klausur“, Fach groß, „in 5 Tagen“ (heute: „heute 3.–4. Std.“, morgen: „morgen“), darunter Datum und
  Uhrzeit (`start`–`end` oder Stunde). Ab 3 Tagen vorher ist die Zahl in `amber`. Sperr-Kreis: die Zahl
  der Tage groß, darunter „Tage“, heute „heute“. Sperr-Rechteck: Fach, Art (`type`), Datum.
- **Keine Klausur:** „Keine Klausur eingetragen“.
- **Antippen:** Aufgaben → Klausuren.

### W6 Bus
- **Größen:** klein, Sperr-Rechteck, Sperr-Zeile.
- **Inhalt:** `GET /api/bus`. Haltestelle (`stop`), der Text des Servers (`text`, zum Beispiel
  „Linie 123 · 07:31 · pünktlich“), Zustand als Farbe: `ontime` grün, `late` gelb, `cancelled`/`missed`
  rot, sonst `muted`. Immer mit „Stand 07:12“, weil das System Widgets nicht minütlich neu lädt.
- **Sonderfälle:** `enabled == false`: „Bus-Check aus · In den Einstellungen einschalten“.
  Kein Schultag oder außerhalb der Überwachung: der Text des Servers (er sagt dann zum Beispiel die
  nächste Fahrt). `error`: „Auskunft nicht erreichbar“.
- **Antippen:** Heute.

### W7 Änderungen
- **Größen:** mittel.
- **Inhalt:** die Änderungen (`day.changes`) von heute und vom nächsten Schultag
  (`/overview?date=following_school_day`), je Tag eine kleine Überschrift. Je Zeile: Stunde, Fach,
  Art der Änderung (Entfall, EVA, Vertretung, Raum statt …), Farbe wie in Heute. Dazu „Später los: Beginn 08:50“
  bzw. „Früher Schluss“ aus `late_start` / `early_end`. Ohne Änderungen: „Alles wie geplant“.
- **Antippen:** Heute (am Tag der Zeile).

### W8 Moodle-Fristen
- **Größen:** mittel (3), groß (bis 8).
- **Inhalt:** `deadlines[]` aus `/api/moodle`, überfällige (`overdue`) zuerst in `red`, dann nach
  `date`/`time`. Je Zeile: Name, Kurs (kurz), Frist („heute 23:59“, „morgen“, „Fr 26.12.“).
- **Sonderfälle:** Moodle nicht verbunden: „Moodle nicht verbunden · In der App anmelden“. Keine Fristen:
  „Keine offenen Fristen“.
- **Antippen:** die Aufgabe in der App (`course_id`, `cmid`), sonst Moodle → Fristen.

### W9 Woche
- **Größen:** groß, extra groß (iPad, hier mit Raum und Lehrkraft).
- **Inhalt:** Mo–Fr als Spalten der laufenden Woche (ab Freitag nach Schulschluss und am Wochenende die
  nächste), Stunden als Zeilen. Jede Zelle: Fach kurz, Raum. Änderung: Zelle mit `yellowBg`, Entfall/EVA
  durchgestrichen, Klausur mit `violetBg`. Heute: Spaltenkopf in `amber`. Ferientag: ganze Spalte mit
  dem Namen. Sieht aus wie der Woche-Reiter.
- **Antippen:** Woche.

### W10 Beginn & Schluss
- **Größen:** Sperr-Zeile, Sperr-Rechteck, klein (StandBy).
- **Inhalt:** der nächste Schultag mit Unterricht: „Heute 07:55–13:10“ bzw. „Morgen 07:55–13:10“. Bei
  `late_start`: „später los“, bei `early_end`: „früher Schluss“, bei `all_cancelled`: „alles fällt aus“,
  bei `full_leave`: „beurlaubt“. Sperr-Rechteck dazu die Zahl der Änderungen.
- **Antippen:** Heute.

### W11 Ferien-Countdown
- **Größen:** klein, Sperr-Kreis.
- **Inhalt:** aus `holidays` (`/overview`): die nächsten Ferien. „Weihnachtsferien“, groß „4“,
  darunter „Schultage“. Gezählt werden Mo–Fr ab morgen bis zum Tag vor `start`, ohne Tage, die in
  `holidays` liegen. In den Ferien (`day.break` mit `kind` ≠ `weekend`): „Noch 9 Tage frei“ bis `back`.
  Sperr-Kreis: nur die Zahl und ein kleiner Bogen für den Anteil der verbleibenden Zeit.
- **Antippen:** Woche.

### W12 Post
- **Größen:** klein.
- **Inhalt:** ungelesene Nachrichten und Briefe (`unread_messages`, `unread_letters`), darunter die
  neueste ungelesene Unterhaltung aus `/api/inbox` mit Absender und Betreff (eine Zeile). Nichts
  ungelesen: „Keine neue Post“.
- **Nur Besitzer:** bei `role == "friend"` steht dort „Nur für den Besitzer“.
- **Antippen:** die Unterhaltung, sonst Post.

### W13 Schulblick (Kombi)
- **Größen:** mittel (4 Kacheln in einer Reihe), groß (2×2 Kacheln plus die nächsten 3 Stunden darunter).
- **Inhalt:** vier Kacheln: nächste Stunde (`nowNext`: `eyebrow` + `title`), Hausaufgaben (Zahl offen,
  `open_homework`), nächste Klausur (Fach + „in 5 T.“), Post (Zahl ungelesen; bei Freunden stattdessen
  Schluss heute). Eine Kachel mit Handlungsbedarf (Änderung, Klausur ≤ 3 Tage, ungelesene Post) hat
  einen Punkt in `amber`.
- **Antippen:** jede Kachel öffnet ihren Bereich (Heute, Aufgaben, Klausuren, Post).

## Nur iOS

### Live Activity „Laufende Stunde“
- Gegenstück zur Android-Benachrichtigung „Laufende Stunde“ (`LiveLesson.kt`), gleiche Inhalte: Fach,
  Raum, nächste Stunde, Countdown bis `countdownTo`.
- Sperrbildschirm: wie W1 als Rechteck, mit Fortschrittsbalken der Stunde. Dynamic Island: kompakt
  links Fach, rechts Countdown; minimal nur der Countdown; ausgeklappt wie der Sperrbildschirm.
- **Start:** ohne Push nur aus der App heraus oder über einen Knopf mit `LiveActivityIntent` (in W1 groß,
  W3 und im Kontrollzentrum). Automatisch beim Öffnen der App, wenn in Einstellungen → Benachrichtigungen
  „Laufende Stunde“ an ist (lokale Einstellung, Standard aus) und die Zeit im Fenster liegt
  (15 Minuten vor der ersten Stunde bis Schulschluss).
- **Wechsel zur nächsten Stunde:** Der Zustand enthält die Stunden des ganzen Tages. Die App und eine
  Hintergrund-Aktualisierung (`BGAppRefreshTask`) setzen den neuen Zustand, so oft iOS das erlaubt.
  Bis dahin zeigt der Countdown `Text(timerInterval:)` weiter richtig, `staleDate` ist das Stundenende.
- **Ende:** nach der letzten Stunde (`dismissalPolicy: .after(Stundenende)`), höchstens 8 Stunden.

### Kontrollzentrum
- Ein Knopf „Laufende Stunde“ (`ControlWidget`, iOS 18+): startet die Live Activity, ist sie aktiv, beendet er sie.
- Ein Knopf „Heute“: öffnet die App auf Heute.

## Android

W1–W13 sind für den Startbildschirm gebaut. Der Live-Knopf entfällt, weil die Benachrichtigung „Laufende
Stunde“ auf Android von selbst startet, wenn sie in den Einstellungen an ist.

### Sperrbildschirm (nur Samsung)
- Auf Samsung-Handys gibt es sechs Widgets für Sperrbildschirm und Always On Display (`LockWidgets.kt`):
  2×1 Stundenplan (W1), Beginn & Schluss (W10), Nächste Klausur (W5), Bus (W6); 1×1 Klausur in Tagen (W5),
  Ferien (W11, ohne Bogen). Hinzufügen: Sperrbildschirm lange drücken, Feld unter der Uhr antippen.
- Text weiß auf durchsichtig, One UI färbt ihn passend zum Hintergrundbild. Feste Schriftgrößen, weil der Platz fest ist.
- Das Format ist nicht offiziell dokumentiert, sondern aus One UI 9 abgelesen: `widgetCategory` `0x2000` und die
  Metadaten `samsung.appwidget.monotone.info` (`res/xml/lock_info_*.xml`). Ein One-UI-Update kann es ändern.
- Andere Android-Handys zeigen diese Widgets nicht an.

### „Laufende Stunde“ als Live-Benachrichtigung
- Ab Android 16 ist sie ein Live Update: Countdown in der Statusleiste, ganzer Text auf dem Sperrbildschirm.
- **Now Bar (Samsung):** One UI zeigt dort nur Apps von Samsungs Freigabeliste. Für alle anderen muss man
  Einstellungen → Entwickleroptionen → Weitere Einstellungen (ganz unten) → Apps → „Live-Benachrichtig. für alle
  Apps“ einschalten, sonst bleibt es eine normale Benachrichtigung. Nach einem Update fragt die App einmal, ob man
  das will, und zeigt die Schritte (`NowBarGuide.kt`, später unter Einstellungen → Benachrichtigungen). Ist alles eingerichtet,
  steht dort ein Schalter: aus = normale Benachrichtigung, Samsungs eigener Schalter bleibt an. Die Now Bar zeigt keinen Countdown, darum beginnt der Text mit der Uhrzeit („bis 09:25 · A112“).
- **Wechsel:** Die Benachrichtigung läuft am Ende des Countdowns ab und löst dabei die nächste aus. Der Wecker
  allein käme bis zu 10 Minuten zu spät.

| Datei in `android/.../widget/` | Inhalt |
|---|---|
| `WidgetLogic.kt` | Reine Logik von W3–W13, mit JVM-Tests |
| `WidgetSource.kt` | `WidgetView` liest den Cache, `WidgetSource` lädt alte Antworten nach |
| `WidgetUi.kt` | Basisklassen, Farben, Rahmen, Links |
| `PlanWidgets.kt`, `TaskWidgets.kt`, `GlanceWidgets.kt` | Die Widgets |
| `WidgetConfigActivity.kt` | „Einstellungen“ von W3 und W4 (Widget lange drücken) |
| `WidgetRefresh.kt` | Wecker, Nachladen, Zeichnen. Ein neues Widget muss in die Liste `WIDGETS`. |

- **Glance-Falle:** Eine Row/Column zeigt höchstens 10 Kinder, das 11. fällt still weg. Darum sind die Listen
  in W3, W4, W7, W8 und W9 eine `LazyColumn`. Jede Zeile braucht dort ihr eigenes Antippen.
- **W3** lässt sich scrollen. Darum gibt es dort kein „+2 weitere“.
- **W13:** In der Kachel steht „Aufgaben“ statt „Hausaufgaben“, das passt bei 4 Kacheln nicht in die Breite.
