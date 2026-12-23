# Schul-Briefing

Eigene Web-App (PWA) für Schulmanager Online. Sie fragt Stundenplan, Vertretungen,
Hausaufgaben, Klassenarbeiten, Elternbriefe und Nachrichten regelmäßig ab,
erkennt Änderungen und meldet sie per Push aufs Handy. Jeden Schultag kommt morgens
ein Briefing. Läuft im Docker-Container auf dem Raspberry Pi unter
`https://schule.gayjetlag.de` und aktualisiert sich über GitHub selbst.

> Schulmanager Online hat keine offizielle API. Die App nutzt dieselbe interne
> Schnittstelle wie die Website. Ändert die Schule oder der Anbieter etwas, kann ein
> Modul ausfallen. Die App läuft dann mit den übrigen Modulen weiter und zeigt den
> Fehler unter *Einstellungen → Status*.

## Funktionen

| Bereich | Was passiert |
|---|---|
| **Morgen-Briefing** | Push nur an Schultagen. Die Uhrzeit richtet sich nach der ersten planmäßigen Stunde (1. Stunde 07:00, 2. Stunde 07:20, 3. Stunde 08:00, einstellbar), ohne Unterricht gilt eine feste Uhrzeit. Inhalt: Beginn und Schluss, Ausfälle („Später los: Beginn 08:50“), EVA mit den dafür eingestellten Aufgaben, Vertretungen, fällige Hausaufgaben, nächste Klassenarbeit, ungelesene Post. |
| **Abend-Vorschau** | Optional, am Vorabend eines Schultags (auch Sonntagabend). |
| **Sofort-Meldungen** | Entfall, EVA, Vertretung, Raumänderung, „findet doch statt“, neue Hausaufgabe (bei EVA als „EVA-Aufgabe“), Klassenarbeit neu/verschoben/entfernt, neuer Elternbrief, neue Nachricht, neuer Schultermin. Jede Kategorie lässt sich einzeln abschalten. Viele Änderungen auf einmal kommen als eine Sammelnachricht. |
| **Klausur-Erinnerungen** | z. B. 7, 3 und 1 Tag vorher, Uhrzeit einstellbar. |
| **Heute** | Zeitleiste der Stunden mit laufender Stunde, Pausen und Freistunden, Kacheln für Beginn, Schluss, Änderungen, Hausaufgaben und nächste Arbeit. Nach Schulschluss springt die Ansicht auf den nächsten Schultag. |
| **Woche** | Mo–Fr mit markierten Änderungen, beliebige Wochen vor und zurück. |
| **Aufgaben** | Hausaufgaben nach Fälligkeit (nächste Stunde im jeweiligen Fach) mit Abhaken (nur lokal), Klassenarbeiten mit Countdown. |
| **Eigene Hausaufgaben** | In Aufgaben → Hausaufgaben mit „+ Eintragen“ eigene Aufgaben anlegen: Fach, Text und optional ein Fälligkeitstag. Ohne Tag gilt die nächste Stunde des Fachs im aktuellen Stundenplan, sonst der nächste Schultag. Sie lassen sich abhaken, bearbeiten und löschen, lösen aber keine Meldung aus. |
| **Bus-Check** | Einstellungen → Bus-Check: Haltestelle suchen, Linie, Abfahrt (feste Uhrzeit, X Minuten vor der 1. Stunde oder „je nach erster Stunde“: für jede mögliche erste Stunde eine Abfahrt aus der Liste der Haltestelle wählen; es gilt die erste Stunde, die wirklich stattfindet. Mit einem Ziel, z. B. der Haltestelle an der Schule, wählt man ganze Verbindungen auch mit Umstieg; der Check prüft jede Fahrt und meldet einen verpassten Anschluss), Überwachung und Meldung („nur bei Verspätung oder Ausfall“, „immer“, „keine“). Ab „Überwachen ab“ (Standard 90 Min. vor der Abfahrt) prüft die App alle 2 Minuten bis zur letzten Abfahrt der Verbindung: Verspätung, Ausfall oder verpasster Anschluss kommen sofort, danach nur bei Änderung (anderer Zustand, andere Linie, mindestens 3 Min. mehr Verspätung), dazu „Bus wieder pünktlich“. Bei „immer“ kommt zur Vorlaufzeit einmal „pünktlich“. Heute zeigt an Schultagen, ob der Bus pünktlich ist. Keine Meldungen an beurlaubten Tagen. Die Daten kommen von der öffentlichen EFA-Auskunft des VRR (Standard `https://efa.vrr.de/standard`, änderbar mit `BUS_API_URL`) und können fehlen: Dann steht dort „Auskunft nicht erreichbar“. |
| **Eigene Klausuren** | Klausuren, die nicht im Schulmanager stehen, trägt man in Aufgaben → Klausuren selbst ein (Fach, Datum, von–bis, Art, Notiz). In dieser Zeit entfällt der übrige Unterricht, die Klausur steht als eigene Zeile im Tag. Das gilt auch für Klassenarbeiten aus dem Schulmanager, sobald Uhrzeit oder Stunde bekannt sind (Heute, Woche, Briefing, Kalender-Abo und Kalender der Freunde). Trägt die Schule einen Klausurtag als „kein Unterricht“ ein, steht der Zeitraum („5/7. Stunde“) groß statt dieses Textes. Beginn, Schluss und die Briefing-Uhrzeit richten sich nach ihr. Erinnerungen, Briefing, Woche und Kalender-Abo kennen sie wie jede andere Arbeit. Die Einträge liegen in der App-Datenbank (`data/`) und werden vom Schulmanager-Abruf nie überschrieben. Trägt die Schule dieselbe Klausur später selbst ein, erscheint sie doppelt, dann den eigenen Eintrag löschen. |
| **Beurlaubung** | In Aufgaben → Beurlaubung trägt man ein, wann man von der Schule freigestellt ist: ganze Tage von–bis oder einzelne Stunden an einem Tag („3.–6. Stunde“), dazu ein optionaler Grund. Beurlaubte Stunden zählen wie Entfall. An komplett beurlaubten Tagen kommt kein Morgen-Briefing. |
| **Fehlzeiten** | Aufgaben → Fehlzeiten zeigt Fehlstunden laut Klassenbuch: Statistik je Fach und die Liste „Alle Abwesenheiten“ mit Entschuldigungsstatus (Attest, entschuldigt, genehmigt, nicht erforderlich, unentschuldigt). Unentschuldigtes steht oben und als Hinweis in Heute, neue Fehlzeiten werden gemeldet. Der Schulmanager zeigt das Schülern nur, wenn die Schule es freigibt, sonst erklärt die App das. Abgerufen wird stündlich, nach einem Fehler nur einmal am Tag. |
| **Eigener Unterricht** | Unterricht, den der Schulmanager nicht kennt (z. B. ein Kurs an einer anderen Schule), trägt man unter Einstellungen → Eigener Unterricht einmal ein: Fach, Wochentage, von–bis, Ort, optional gültig ab/bis. Er steht jede Woche in Heute, Woche, Briefing und Kalender-Abo, mit der Stundennummer aus der Uhrzeit (15:00–17:15 = „9–11“) und dem Tag „Extern“. Er zählt für den Schluss, fällt in Schulferien und an Feiertagen aus (nicht an schulfreien Tagen nur der eigenen Schule, etwa einem Lehrertag). Eine Beurlaubung betrifft ihn ebenfalls. |
| **Freunde** | Freunde an derselben Schule bekommen ihren Stundenplan als Kalender-Link. Einstellungen → Freunde → „Freund einladen“ erzeugt einen Einladungslink (einmal verwendbar, 7 Tage gültig, höchstens 5 Fehlversuche). Der Freund öffnet ihn, gibt sein Schulmanager-Login selbst ein und bekommt Link und Anleitung. Auf seiner Seite (`/freund/<geheim>`) kann er den Link erneuern, sein Login ändern und alles löschen. Du siehst nur Name, Status und letzten Abruf. Optional bietest du einem Freund eine **eigene Oberfläche** an (siehe unten). Details unter „Freunde und ihre Daten“. |
| **EVA** | Eigenverantwortliches Arbeiten führt Schulmanager als Vertretung mit Raum „EVA“. Die App erkennt es daran und behandelt es wie Entfall (kein Weg zur Schule: Beginn, Schluss und Freistunden werden ohne EVA-Stunden berechnet). Heute und Briefing zeigen pro EVA-Stunde die Aufgaben, die in der letzten Stunde des Fachs oder am EVA-Tag selbst eingestellt wurden, oder „noch keine Aufgaben eingestellt“. Ältere Aufgaben gelten nicht als fällig. |
| **Moodle** | Eigener Reiter. Unter Moodle meldet man sich einmal mit Benutzername und Passwort an. Die App speichert nur das Token von Moodle, nicht das Passwort. *Fristen* zeigt offene Abgaben, Tests und andere Aktivitäten mit Termin aus allen Kursen. Überfälliges steht oben. *Kurse* listet alle Kurse. Mit der Nadel wählt man bis zu 10 Kurse aus. Bei diesen lädt die App alle Dateien auf den Server (offline verfügbar, je Datei höchstens 50 MB, je Konto höchstens 1 GB). An Schultagen prüft sie die Kurse alle 10 Minuten, sonst stündlich. Neue Dateien werden gemeldet. „Aktualisieren“ im Kurs holt den Stand sofort, z. B. wenn ein Lehrer im Unterricht etwas freischaltet. Alle anderen Kurse lädt die App erst beim Öffnen, und Dateien kommen beim Antippen direkt aus Moodle. Neue Abgaben werden gemeldet, das Morgen-Briefing nennt Abgaben bis zum Ende des Tages. Aufgaben öffnen in der App: Aufgabentext, Material, Status, Bewertung und Feedback. Dort lassen sich Dateien (und, wenn die Aufgabe das erlaubt, Text) direkt abgeben, so wie in der Moodle-App. Vor dem Abgeben fragt die App nach. Kursinhalte zeigt die App wie in Moodle: Unterabschnitte verschachtelt, Textseiten und Hinweise als Text mit ihren Links, Links nach außen mit Adresse. Dateien aus Aufgaben, Seiten und Hinweisen werden mitgespiegelt. Jeder Freund mit eigener Oberfläche verbindet sein eigenes Moodle. Voraussetzung: `MOODLE_URL` in der `.env`. |
| **Post** | Elternbriefe und Nachrichten. Eine Nachricht öffnet in der App: Verlauf mit den neuesten 20 Nachrichten (Absender, Zeit, Text, Anhangsnamen), „Ältere Nachrichten laden“, deine eigenen Nachrichten rechts. Die Texte werden nur durchgereicht, nicht gespeichert, und der Service Worker legt sie nicht im Offline-Cache ab. Das Laden (`get-messages-by-subscription`) ändert den Gelesen-Status nicht. Erst danach markiert die App die Unterhaltung wie die Website beim Öffnen als gelesen (`set-subscription-read` bis zur neuesten angezeigten Nachricht, nur wenn etwas ungelesen ist). Das ist die einzige Schreibaktion bei den Nachrichten, Briefe markiert die App nie. **Anhänge:** Bilder erscheinen als Vorschau, PDFs öffnen im Browser, alles andere lädt man herunter. Die App holt die Datei bei Schulmanager (`get-remote-storage-url`, dann `download-file`, dafür braucht es keine Anmeldung) und reicht sie durch, nichts wird gespeichert. Der Schlüssel der Datei verlässt den Server nie. Direkt angezeigt werden nur JPEG, PNG, GIF, WebP und PDF, und nur wenn der Anfang der Datei zum Typ passt. SVG, HTML und alles Unbekannte kommt als Download, nie als Seite der App. Über 25 MB lädt die App nicht (Link „In Schulmanager öffnen“). **Antworten:** Wo Schulmanager es erlaubt (Administrator der Unterhaltung oder `allowAnswers`, wie die Website; sonst steht dort ein Hinweis), gibt es unter den Nachrichten ein Antwortfeld. **Enter macht eine neue Zeile** (auch auf dem Handy), gesendet wird mit dem Knopf oder Strg/Cmd+Enter, und immer erst nach einer Bestätigung, die Unterhaltung, Empfänger und den Text zeigt. Der Entwurf bleibt beim Neuladen erhalten (nur im Browser dieser Sitzung). Es geht nur Text (höchstens 3000 Zeichen wie bei Schulmanager), keine Anhänge, nie als dringlich. Das Senden ist mehrfach abgesichert, weil eine gesendete Nachricht nicht zurückzuholen ist: Die Rechte werden unmittelbar vor dem Senden frisch bei Schulmanager geprüft; dieselbe `request_id` sendet nie zweimal (Doppeltipp, erneutes Absenden); höchstens 6 Nachrichten pro Minute; bricht die Verbindung nach dem Senden ab, sagt die App, dass unklar ist, ob die Nachricht ankam. In der Ruhezeit der Schule lehnt Schulmanager das Senden ab (`quiet_hours_active`), die App zeigt das an und sendet nicht. Nur für den Besitzer. Der Aufruf ist `send-message` mit der Unterhaltung, so wie sie Schulmanager liefert, und dem Text. Der Push bei einer neuen Nachricht öffnet direkt die Unterhaltung. Briefe öffnen in Schulmanager. Nur für den Besitzer, Freunde haben keine Post. |
| **Verlauf** | Jede erkannte Änderung mit Zeitstempel. |
| **Kalender-Abo** | iCal-Link für den Handy-Kalender: alle Stunden von letzter Woche bis vier Wochen voraus inkl. Vertretungen, Ausfällen, EVA und Raumänderungen, dazu Klausuren, Beurlaubungen und eigener Unterricht. Die Schultermine aus dem Schulmanager-Kalender stehen nicht darin, sie gibt es als eigenen, optionalen Kalender (derselbe Link mit `?termine=1`). Die Kalender-Links der Freunde bleiben unverändert. |
| **Ferien** | NRW-Ferien und Feiertage (OpenHolidays API) plus schulfreie Tage aus dem Schulkalender. In den Ferien gibt es kein Briefing, und es wird seltener abgefragt. |
| **Offline** | Die zuletzt geladenen Daten bleiben ohne Netz sichtbar. |
| **Android-Widgets** | 13 Widgets für den Startbildschirm: Stundenplan, Stundenplan breit, Tagesplan, Hausaufgaben (mit Abhaken), Nächste Klausur, Bus, Änderungen, Moodle-Fristen, Woche, Beginn & Schluss, Ferien-Countdown, Post und Schulblick. Tagesplan und Hausaufgaben lassen sich einstellen (Widget lange drücken). Alle Einzelheiten stehen in [docs/widgets.md](docs/widgets.md). Das Widget „Stundenplan“ zeigt die laufende Stunde („Jetzt · bis 09:25“) oder die nächste („Pause · bis 09:45“, „Morgen · Beginn 07:55“) mit Raum und Änderung, breit gezogen auch die Stunde danach und die Zahl der Änderungen. Das zweite Widget „Stundenplan breit“ (4 × 1) zeigt in einer Zeile drei Blöcke: jetzt bzw. als Nächstes, danach, und Schulschluss mit der Zahl der Änderungen oder der restlichen Stunden. Lange Fachnamen werden im Widget gekürzt („Katholische Religionslehre“ → „Religion“). Entfall, EVA und Beurlaubung zählen nicht als Stunde. Es nutzt dieselben Daten wie Heute, wechselt genau zu Stundenbeginn und -ende und lädt neu, wenn die Daten älter als 30 Minuten sind oder ein Push zum Stundenplan kommt. Antippen öffnet Heute. Optional unter Einstellungen → Benachrichtigungen: **Laufende Stunde** (Standard aus, nur auf diesem Gerät) zeigt ab 15 Minuten vor der ersten Stunde bis Schulschluss eine stille, dauerhafte Benachrichtigung mit Fach, Raum, nächster Stunde und Countdown. Auf Samsung-Handys gibt es dazu sechs Widgets für den Sperrbildschirm, und die laufende Stunde kann in der Now Bar stehen (dafür in den Entwickleroptionen unter „Weitere Einstellungen“ → „Apps“ den Punkt „Live-Benachrichtig. für alle Apps“ einschalten; die App zeigt nach dem Update eine Anleitung). |

Die App **liest fast nur**. Sie bestätigt keine Briefe und markiert keine Briefe als gelesen. Die einzige Schreibaktion: Wer eine Nachricht in der App öffnet, markiert die Unterhaltung in Schulmanager als gelesen, wie auf der Website.

## Aufbau

```
backend/app/
  schulmanager.py   Login (PBKDF2 + JWT), gebündelte API-Aufrufe, Token-Erneuerung
  normalize.py      Rohdaten -> stabile Strukturen
  diff.py           Vergleich zweier Stände -> Änderungen
  sync.py           Abruf, Vergleich, Verlauf, Push
  briefing.py       Tageszusammenfassung
  scheduler.py      minütlicher Taktgeber (Abruf, Briefing, Erinnerungen)
  holidays.py       Ferien/Feiertage NRW
  bell.py           Stundenraster der Schule (Uhrzeiten je Stunde)
  push.py           Web Push (VAPID-Schlüssel werden beim ersten Start erzeugt) und FCM für die Android-App
  ical.py           Kalender-Feed
  demo.py           Testdaten (DEMO_MODE=1)
  main.py           FastAPI, liefert auch das Frontend aus
frontend/           PWA ohne Build-Schritt (HTML, CSS, ES-Module, Service Worker)
deploy/             Dateien für den Pi: Compose, setup.sh, update.sh, nginx-Vorlage
.github/workflows/  Tests und Image-Build bei jedem Push
```

Alle Daten liegen in `data/` (SQLite, VAPID-Schlüssel, letzte Rohantworten zur Fehlersuche).

## Lokal ausprobieren (ohne Schulmanager-Konto)

```powershell
cd backend
python -m venv .venv
.venv\Scripts\pip install -r requirements-dev.txt
$env:DEMO_MODE="1"; $env:APP_PASSWORD="test"; $env:DATA_DIR="../data-demo"
.venv\Scripts\python -m uvicorn app.main:app --port 8765
```

Dann <http://localhost:8765> öffnen. Im Demo-Modus ändert sich bei jedem Abruf
zufällig etwas, damit Änderungserkennung und Push sichtbar werden.

Tests: `.venv\Scripts\python -m pytest`

Mit dem echten Konto testen: statt `DEMO_MODE` die Variablen `SM_EMAIL` und
`SM_PASSWORD` setzen. Was die API geliefert hat, steht danach in `data/raw/*.json`.

## Installation über GitHub

So läuft es: Du pushst Code nach GitHub. GitHub testet ihn, baut das Docker-Image und
legt es privat in der GitHub Container Registry (`ghcr.io`) ab. Der Pi schaut alle
5 Minuten nach einem neuen Image und aktualisiert sich selbst. Auf dem Pi liegt kein
Code, nur `docker-compose.yml`, `.env`, zwei Skripte und der Ordner `data/`.

Die Schritte 1 bis 6 machst du nur ein einziges Mal.

### Schritt 1: Repo auf GitHub anlegen (Browser)

1. <https://github.com/new> öffnen.
2. *Repository name*: `schul-briefing`
3. **Private** auswählen.
4. Nichts ankreuzen (kein README, keine .gitignore, keine Lizenz).
5. *Create repository* klicken.

### Schritt 2: Code hochladen (am PC, einmalig)

Im Projektordner:

```powershell
git remote add origin https://github.com/dimahdgamer/schul-briefing.git
git push -u origin main
```

Beim ersten Push öffnet sich ein Browserfenster zur GitHub-Anmeldung.

Danach auf GitHub im Repo den Reiter **Actions** öffnen. Der Lauf *Test & Build*
dauert beim ersten Mal ca. 5 bis 10 Minuten und muss am Ende grün sein.

### Schritt 3: Token für den Pi erstellen (Browser)

Der Pi braucht ein Token, um das private Image herunterzuladen. Es darf nur lesen.

1. <https://github.com/settings/tokens/new> öffnen (*Personal access token (classic)*).
2. *Note*: `Pi schul-briefing`
3. *Expiration*: `No expiration` (oder ein Datum, dann musst du es später erneuern).
4. Nur den Haken bei **`read:packages`** setzen, sonst nichts.
5. *Generate token* klicken und das Token (`ghp_…`) kopieren. Es wird nur einmal angezeigt.

### Schritt 4: Pi einrichten (per SSH auf dem Pi)

**4.1 Docker installieren (falls noch nicht vorhanden)**

```bash
uname -m                      # muss "aarch64" ausgeben (64-Bit-System)
curl -fsSL https://get.docker.com -o get-docker.sh
sudo sh get-docker.sh
sudo usermod -aG docker $USER # danach abmelden und neu per SSH anmelden
docker run --rm hello-world   # muss "Hello from Docker!" zeigen
docker compose version
```

Gibt `uname -m` den Wert `armv7l` aus, läuft auf dem Pi ein 32-Bit-System. Dann
muss im Workflow eine Zeile ergänzt werden.

**4.2 Bei GitHub anmelden.** Bei der Passwortabfrage das
Token aus Schritt 3 einfügen (es wird beim Einfügen nicht angezeigt):

```bash
docker login ghcr.io -u dimahdgamer
```

**4.3 Ordner anlegen und die Pi-Dateien aus dem Image holen:**

```bash
mkdir -p ~/schul-briefing && cd ~/schul-briefing
docker run --rm --user "$(id -u):$(id -g)" -v "$PWD:/out" --entrypoint sh \
  ghcr.io/dimahdgamer/schul-briefing:latest -c 'cp -r /app/deploy/. /out/'
ls -a
```

Danach liegen dort `docker-compose.yml`, `setup.sh`, `update.sh`, `.env.example` und
`schule.gayjetlag.de.conf` (die nginx-Seite für Schritt 5).

**4.4 Einrichtung starten:**

```bash
./setup.sh
```

Beim ersten Mal wird nur die Datei `.env` angelegt. Öffne sie:

```bash
nano .env
```

Und trage ein:

| Zeile | Was rein muss |
|---|---|
| `IMAGE` | ist schon richtig ausgefüllt |
| `SM_EMAIL`, `SM_PASSWORD` | dein Schulmanager-Login |
| `APP_PASSWORD` | ein neues, langes Passwort für die App |
| `VAPID_SUBJECT` | `mailto:` + deine E-Mail-Adresse |
| `PUBLIC_URL` | bleibt `https://schule.gayjetlag.de` |

Speichern mit `Strg+O`, `Enter`, `Strg+X`. Dann noch einmal:

```bash
./setup.sh
```

Am Ende muss `Die App läuft lokal auf http://127.0.0.1:8470` stehen. Das Skript hat
außerdem einen cron-Eintrag angelegt, der alle 5 Minuten `update.sh` ausführt.

### Schritt 5: Subdomain über Cloudflare Tunnel und nginx freigeben

Weg einer Anfrage: Cloudflare (HTTPS) → `cloudflared` → nginx auf Port 80 → App auf
`127.0.0.1:8470`. Das ist derselbe Weg wie bei den anderen Subdomains. HTTPS macht
Cloudflare, deshalb braucht es weder certbot noch Zertifikate.

**5.1 Tunnel-Eintrag.** Erst eine Sicherung anlegen, dann die Datei öffnen:

```bash
sudo cp /etc/cloudflared/config.yml /etc/cloudflared/config.yml.$(date +%F)
sudo nano /etc/cloudflared/config.yml
```

Unter `ingress:` **direkt über** der letzten Zeile `- service: http_status:404`
einfügen, mit derselben Einrückung wie die anderen Einträge (Leerzeichen, keine Tabs):

```yaml
  - hostname: schule.gayjetlag.de
    service: http://localhost:80
```

**5.2 nginx-Seite anlegen:**

```bash
sudo cp ~/schul-briefing/schule.gayjetlag.de.conf /etc/nginx/sites-available/schule
sudo ln -s /etc/nginx/sites-available/schule /etc/nginx/sites-enabled/schule
sudo nginx -t && sudo systemctl reload nginx
```

`nginx -t` muss „syntax is ok“ und „test is successful“ melden.

**5.3 Tunnel prüfen, DNS-Eintrag anlegen, neu starten:**

```bash
cloudflared tunnel --config /etc/cloudflared/config.yml ingress validate
cloudflared tunnel route dns b90155e8-758d-46a6-a77e-1f030b0fce38 schule.gayjetlag.de
sudo systemctl restart cloudflared
```

Der zweite Befehl legt bei Cloudflare den CNAME-Eintrag an. Er braucht kein `sudo`,
weil die Anmeldung (`cert.pem`) in `~/.cloudflared` liegt.

#### Test

Im Browser <https://schule.gayjetlag.de/healthz> öffnen. Läuft der Container noch
nicht, kommt **502 Bad Gateway**. Das heißt, Tunnel und nginx funktionieren, nur die
App fehlt noch. Läuft sie, steht dort `{"ok":true,…}`. Danach
<https://schule.gayjetlag.de> öffnen und mit dem `APP_PASSWORD` anmelden.

### Schritt 6: Handy einrichten

- **Android (Chrome):** Seite öffnen, anmelden, Menü → *App installieren*.
  Dann *Einstellungen → Benachrichtigungen → Aktivieren*.
- **iPhone (ab iOS 16.4):** In Safari öffnen, *Teilen → Zum Home-Bildschirm*.
  Die App **vom Home-Bildschirm** starten und dort Benachrichtigungen aktivieren.
  Im normalen Safari-Tab geht Web Push auf dem iPhone nicht.
- Danach *Testnachricht senden*. Jedes Gerät muss einmal aktiviert werden.

#### Push für die Android-App (FCM, optional)

Die native Android-App bekommt ihre Meldungen über Firebase Cloud Messaging, die
PWA (z. B. auf dem iPhone) weiter über Web Push. Beide Wege laufen nebeneinander.
Dafür braucht der Server den Schlüssel eines Firebase-Service-Accounts:

1. In der Firebase-Konsole: *Projekteinstellungen → Dienstkonten → Neuen privaten
   Schlüssel generieren*. Es kommt eine JSON-Datei.
2. Die Datei auf den Pi nach `~/schul-briefing/data/fcm-service-account.json` kopieren.
   Der Container läuft als Nutzer mit der UID 1000, die Datei muss für ihn lesbar sein:
   `chmod 600` und Besitzer UID 1000.
3. In `.env` eintragen: `FCM_SERVICE_ACCOUNT=/data/fcm-service-account.json`
   (im Container heißt `data/` einfach `/data`).
4. `cd ~/schul-briefing && docker compose up -d`. Ein bloßes `restart` liest die `.env`
   nicht neu ein.

Ohne die Variable oder ohne die Datei bleibt FCM still aus, Web Push läuft normal.
Die App meldet ihr Token mit `POST /api/push/fcm/register` an und vor dem Abmelden mit
`POST /api/push/fcm/unregister` wieder ab. Tokens, die Firebase als ungültig meldet,
löscht der Server selbst.

### Später: Änderungen und Updates

- Änderungen nach `main` pushen, fertig. Nach dem grünen *Test & Build* holt sich der
  Pi die neue Version innerhalb von 5 Minuten. Schlägt ein Test fehl, wird nichts
  ausgeliefert.
- Was der Updater gemacht hat: `cat ~/schul-briefing/update.log`
- Logs der App: `cd ~/schul-briefing && docker compose logs -f --tail 100`
- Sofort aktualisieren statt 5 Minuten warten: `~/schul-briefing/update.sh`
- Zurück auf eine ältere Version: in `.env` bei `IMAGE` statt `latest` den
  Commit-Hash aus GitHub eintragen und `docker compose up -d` ausführen.
- `.env` und `data/` werden bei Updates nie angefasst. `docker-compose.yml` und die
  Skripte dagegen schon, eigene Änderungen gehören deshalb in `.env`.

### Notlösung: direkt auf dem Pi bauen

Wenn GitHub Actions nicht baut (z. B. „The job was not acquired by Runner“), kann der
Pi das Image selbst bauen.

**Einmalig einrichten:**

1. Auf dem Pi einen Schlüssel erzeugen, der nur dieses Repo lesen darf:
   ```bash
   ssh-keygen -t ed25519 -N "" -C "pi schul-briefing" -f ~/.ssh/schul-briefing
   cat ~/.ssh/schul-briefing.pub
   ```
2. Die ausgegebene Zeile (beginnt mit `ssh-ed25519`) kopieren. Auf GitHub im Repo
   *Settings → Deploy keys → Add deploy key* öffnen, als Titel `Pi` eintragen, die
   Zeile einfügen und **„Allow write access“ nicht anhaken**. Mit *Add key* speichern.
3. Auf dem Pi festlegen, dass GitHub diesen Schlüssel bekommt, und den Code holen:
   ```bash
   cat >> ~/.ssh/config <<'CONF'
   Host github-schul
     HostName github.com
     User git
     IdentityFile ~/.ssh/schul-briefing
     IdentitiesOnly yes
   CONF
   git clone github-schul:dimahdgamer/schul-briefing.git ~/schul-briefing-src
   ```
   Bei der Frage `Are you sure you want to continue connecting` mit `yes` bestätigen.

**Bauen und starten** (geht jederzeit wieder, holt immer den neuesten Code):

```bash
~/schul-briefing-src/deploy/build-local.sh
```

Danach pausiert das automatische Update, bis GitHub denselben Stand gebaut hat. Dann
läuft es von selbst weiter, und in `update.log` steht ein Hinweis. Wenn du stattdessen
sofort wieder zur Version von GitHub wechseln willst:

```bash
rm ~/schul-briefing/.local-build && ~/schul-briefing/update.sh
```

## Wie oft wird abgefragt?

An Schultagen standardmäßig alle 15 Minuten zwischen 06:00 und 21:30 Uhr, am
Wochenende und in den Ferien stündlich. Jeder Abruf ist **ein** HTTP-Request, alle
Module sind darin gebündelt. Nach einem fehlgeschlagenen Login pausiert die App
6 Stunden, damit das Konto nicht gesperrt wird, und meldet das per Push.

Freunde werden gestaffelt abgerufen, höchstens einer pro Minute: an Schultagen etwa
stündlich, am Wochenende und in den Ferien alle vier Stunden. Stimmt das Passwort eines
Freundes nicht mehr, hört die App für ihn auf zu probieren (sonst sperrt Schulmanager das
Konto), du bekommst einen Push, und der Freund sieht auf seiner Seite „Login erneuern“.

## Freunde und ihre Daten

- **Getrennt:** Jeder Freund hat eigene Daten unter `data/accounts/<id>/` und einen eigenen
  Abruf. Dein eigenes Konto und die App bleiben davon unberührt.
- **Nur der Kalender:** Ohne Oberfläche werden Stundenplan, Klassenarbeiten und Schultermine abgerufen.
  Nachrichten, Elternbriefe und Noten werden bei Freunden nie angefragt, Hausaufgaben und Fehlzeiten nur mit Oberfläche.
  Rohantworten werden nicht gespeichert, Freunde bekommen keine eigenen Meldungen.
- **Passwort:** Es liegt verschlüsselt (Fernet) in deiner Datenbank, der Schlüssel in
  `data/accounts.key`. Das schützt, wenn jemand nur die Datenbank-Datei bekommt. Wer vollen
  Zugriff auf den Pi hat, kann die Zugangsdaten trotzdem lesen. Geht `accounts.key` verloren,
  müssen die Freunde ihr Login auf ihrer Seite neu eingeben. Sichere die Datei zusammen mit `data/`.
- **Zustimmung:** Die Einladungsseite sagt klar, was gespeichert und abgerufen wird und dass der
  Betreiber es technisch lesen könnte. Der Freund muss es bestätigen.
- **Löschen:** Der Freund kann auf seiner Seite alles löschen, du kannst ihn in den
  Einstellungen entfernen. Beides löscht Passwort, Datenbank und Kalender-Link.
- **Grenzen:** Gleiche Schule (die Stundenzeiten stehen fest in `bell.py`) und kein Zwei-Faktor-Login.
  Höchstens 10 Freunde einschließlich offener Einladungen.

### Eigene Oberfläche für Freunde

- **Angebot und Zustimmung:** Der Besitzer bietet sie in Einstellungen → Freunde an („Oberfläche anbieten“).
  Aktiv wird sie erst, wenn der Freund auf seiner Seite zustimmt. Vorher wird nichts zusätzlich abgerufen,
  denn bei der Einladung wurde ihm nur Stundenplan, Klassenarbeiten und Schultermine zugesagt.
- **Anmeldung:** Der Freund wählt auf seiner Seite ein eigenes Passwort (mindestens 8 Zeichen) und gibt es im
  Anmeldefeld der App ein, wo sonst das App-Passwort des Besitzers steht. Das Passwort wird nur als Hash gespeichert.
  Es darf weder dem Besitzer-Passwort noch dem eines anderen Freundes gleichen. Bis der Freund ein Passwort gesetzt hat,
  gilt der generierte Zugangscode weiter. Danach ist er ungültig. Ändern kann der Freund das Passwort jederzeit.
  Hat der Freund es vergessen, setzt du in Einstellungen → Freunde „Zugang zurücksetzen“. Das Passwort fällt weg, alle
  offenen Sitzungen enden, und der Freund holt sich auf seiner Seite einen neuen Zugangscode. Du siehst den Code nie.
- **Was er bekommt:** Heute, Woche, Aufgaben (Hausaufgaben, Klausuren, Beurlaubung, Fehlzeiten), Verlauf und
  Einstellungen mit eigenem Briefing, eigenen Push-Geräten und eigenen Einträgen. Es gibt weder Post (Briefe und
  Nachrichten werden nie abgerufen) noch die Verwaltung der Freunde.
- **Getrennt:** Jedes Konto hat seine Datenbank, seinen Push-Schlüssel und seinen Takt. Ein Freund sieht nie Daten
  des Besitzers oder anderer Freunde, und Besitzer-Funktionen antworten ihm mit 403.
- **Abschalten:** Der Besitzer oder der Freund kann die Oberfläche jederzeit abschalten. Der Code und alle Sitzungen
  gelten sofort nicht mehr, Hausaufgaben, Fehlzeiten und Push-Geräte werden gelöscht. Was der Freund selbst eingetragen
  hat, bleibt. Der Kalender-Link ändert sich dabei nie.
- **Kalender-Links bleiben:** Die Links der Freunde und ihr Inhalt (Stunden, Klassenarbeiten, Schultermine) sind mit
  und ohne Oberfläche identisch. Eigene Einträge des Freundes stehen nur in seiner App.

## Fehlersuche

| Problem | Lösung |
|---|---|
| Login schlägt fehl | Zugangsdaten in `.env` prüfen. Hat das Konto mehrere Profile, statt der E-Mail den Benutzernamen verwenden. 2FA wird nicht unterstützt. |
| Ein Modul fehlt | *Einstellungen → Status* zeigt, welches Modul nicht verfügbar oder bei der Schule nicht freigeschaltet ist. Die Rohantwort steht unter `/api/debug/raw/<modul>` (nach Anmeldung), z. B. `lessons` oder `homework`. |
| Falsche Uhrzeiten | Schulmanager liefert nur Stundennummern. Die Uhrzeiten stehen in `backend/app/bell.py` und müssen bei einem neuen Stundenraster dort angepasst werden. |
| 502 Bad Gateway | Container läuft nicht: `cd ~/schul-briefing && docker compose ps` und `docker compose logs --tail 50`. |
| Keine Push-Nachrichten | Testnachricht senden. Auf dem iPhone muss die App vom Home-Bildschirm gestartet sein. Bei Android den Akku-Sparmodus für Chrome prüfen. |
| Ferien falsch | `HOLIDAY_SUBDIVISION` in `.env` prüfen (NRW = `DE-NW`). |

## Sicherheit

- Zugangsdaten stehen nur in `.env` auf dem Pi und werden nie ans Frontend geschickt.
- Das Dashboard ist durch `APP_PASSWORD` geschützt, mit Sperre nach 5 Fehlversuchen
  und einem Session-Cookie, das 180 Tage gültig ist.
- Der Kalender-Link enthält ein geheimes Token und lässt sich jederzeit neu erzeugen.
- Die Seiten für Freunde (`/einladung/…`, `/freund/…`) sind öffentlich erreichbar und nur durch
  ihren geheimen Link geschützt. Fehlversuche werden je Besucher gezählt (Cloudflare-Adresse,
  nicht das vom Besucher gesendete `X-Forwarded-For`) und führen nach 12 zu einer Sperre von 15 Minuten.
  Die Seiten werden nicht zwischengespeichert und sind für Suchmaschinen gesperrt.
- Moodle: Gespeichert wird nur das Token, nie das Passwort. Moodle-Adressen und Token gehen nie an den Browser,
  die App kennt nur eigene Datei-Kennungen. Das Token geht nur an die Adresse aus `MOODLE_URL`. PDFs und Bilder
  lassen sich in der App ansehen. Alles andere (HTML, SVG, Office) kommt nur als Download, damit nichts davon im
  Kontext der App läuft. Nach 5 falschen Passwörtern in 15 Minuten nimmt die App keine Versuche mehr an, damit Moodle
  das Konto nicht sperrt. Ist das Token abgelaufen, meldet die App das und meldet sich nicht selbst neu an.
- Der Container läuft als normaler Benutzer und ist nur über Cloudflare bzw. nginx erreichbar.
- Das Token auf dem Pi darf nur Images lesen (`read:packages`).
