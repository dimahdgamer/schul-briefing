import { api } from "../api.js";
import { currentSubscription, disablePush, enablePush, isIos, isStandalone, pushSupported } from "../push.js";
import { editCourse } from "../forms.js";
import { openSheet } from "../sheet.js";
import { errorState, esc, icon, longDate, shortDate, skeleton, timeAgo, toast } from "../ui.js";
import { LOADED_BUILD, hardReload } from "../version.js";

export const title = "Einstellungen";

const NOTIFY = [
  ["notify_lessons", "Stundenplan", "Entfall, EVA, Vertretung, Raumänderung"],
  ["notify_exams", "Klassenarbeiten", "Neu eingetragen, verschoben, entfernt"],
  ["notify_homework", "Hausaufgaben", "Neu eingetragene Aufgaben"],
  ["notify_letters", "Elternbriefe", "Neue Briefe der Schule"],
  ["notify_messages", "Nachrichten", "Neue Nachrichten im Messenger"],
  ["notify_calendar", "Termine", "Neue Einträge im Schulkalender"],
  ["notify_absences", "Fehlzeiten", "Neue Fehlzeiten im Klassenbuch, auch unentschuldigte"],
  ["notify_moodle", "Moodle", "Neue Abgaben und neue Dateien in automatisch aktualisierten Kursen"],
];

const REMINDER_DAYS = [1, 2, 3, 5, 7, 14];
const MODULE_NAMES = {
  lessons: "Stundenplan", homework: "Hausaufgaben", exams: "Klassenarbeiten",
  letters: "Elternbriefe", threads: "Nachrichten", calendar: "Kalender", absences: "Fehlzeiten",
};

function readTheme() {
  try {
    return localStorage.getItem("theme") || "system";
  } catch {
    return "system";
  }
}

function applyTheme(theme) {
  try {
    if (theme === "system") localStorage.removeItem("theme");
    else localStorage.setItem("theme", theme);
  } catch {
    // Ohne Speicher gilt die Wahl nur bis zum Neuladen.
  }
  if (theme === "system") delete document.documentElement.dataset.theme;
  else document.documentElement.dataset.theme = theme;
}

// Welche Bereiche aufgeklappt sind, merkt sich die Seite, solange die App offen ist (auch über Neuladen der Ansicht)
const openGroups = new Set(["benachrichtigungen"]);

function group(key, title, body) {
  return `
    <details class="group reveal" data-group="${key}" ${openGroups.has(key) ? "open" : ""}>
      <summary>${title}${icon("caret-right", "sm")}</summary>
      <div class="group-body">${body}</div>
    </details>`;
}

const toggle = (key, s, label) => `<input type="checkbox" class="switch" data-setting="${key}" ${s[key] ? "checked" : ""} aria-label="${esc(label)}" />`;
const time = (key, s, label) => `<input type="time" class="input" data-setting="${key}" value="${esc(s[key])}" step="300" aria-label="${esc(label)}" />`;

function busConnectionText(entry) {
  if (!entry) return '<span class="faint">keine Verbindung</span>';
  if (entry.legs?.length) return busJourneyText(entry.legs, entry.dest_name);
  const line = entry.line ? `${esc(entry.line)} ` : "";
  const direction = entry.direction ? ` → ${esc(entry.direction)}` : "";
  return `<span class="mono">${esc(entry.time)}</span> ${line}ab ${esc(entry.stop_name || "Haltestelle")}${direction}`;
}

// Verbindung mit Umstiegen: "08:33 751 ab Am Schließkothen · 08:43 728 ab D-Am Fettpott · an 08:55 D-Klemensplatz"
function busJourneyText(legs, destName) {
  const last = legs[legs.length - 1];
  return legs.map((l) => `<span class="mono">${esc(l.dep)}</span> ${esc(l.line)} ab ${esc(l.from_name)}`).join(" · ")
    + ` · an <span class="mono">${esc(last.arr)}</span> ${esc(destName || last.to_name)}`;
}

function busHourRows(s, bell) {
  return bell.hours.filter((h) => h.hour in s.briefing_by_hour).map((h) => `
    <div class="field stack" data-bus-hour="${esc(h.hour)}">
      <div class="bus-hour-head">
        <span><span class="mono">${esc(h.hour)}.</span> Stunde <span class="muted mono">${esc(h.start)}</span></span>
        <span class="btn-row">
          <button type="button" class="btn small" data-bus-pick="${esc(h.hour)}">Wählen</button>
          ${s.bus_by_hour[h.hour] ? `<button type="button" class="btn small ghost" data-bus-clear="${esc(h.hour)}" aria-label="Verbindung zur ${esc(h.hour)}. Stunde entfernen">Entfernen</button>` : ""}
        </span>
      </div>
      <div class="field-help" data-bus-text="${esc(h.hour)}">${busConnectionText(s.bus_by_hour[h.hour])}</div>
      <div class="btn-row" data-bus-choices="${esc(h.hour)}"></div>
    </div>`).join("");
}

function busSection(s, bell) {
  const options = (values, current, format) => values
    .map((v) => `<option value="${v}" ${current === v ? "selected" : ""}>${format(v)}</option>`).join("");
  const byHour = s.bus_mode === "by_hour";
  return `
    <div class="card">
      <div class="field"><div><div class="field-label">Bus-Check</div><div class="field-help">Zeigt in Heute, ob dein Bus pünktlich ist, und meldet sich vor der Abfahrt</div></div>${toggle("bus_enabled", s, "Bus-Check")}</div>
      <div class="field stack">
        <div class="field-label">Haltestelle: <span id="bus-stop-name">${esc(s.bus_stop_name || "keine gewählt")}</span></div>
        <div class="copy-field">
          <input class="input" id="bus-q" placeholder="Haltestelle suchen" maxlength="60" aria-label="Haltestelle suchen" />
          <button class="btn small" data-action="bus-search">Suchen</button>
        </div>
        <div id="bus-results" class="btn-row"></div>
      </div>
      <div class="field stack">
        <div class="bus-hour-head"><div class="field-label">Ziel: <span id="bus-dest-name">${esc(s.bus_dest_name || "keins")}</span></div>
          <button type="button" class="btn small ghost" data-action="bus-dest-clear" ${s.bus_dest_id ? "" : "hidden"}>Ziel entfernen</button></div>
        <div class="field-help">Optional. Mit Ziel wählst du bei „je nach erster Stunde“ ganze Verbindungen, auch mit Umstieg.</div>
        <div class="copy-field">
          <input class="input" id="bus-dest-q" placeholder="Ziel suchen, z. B. Klemensplatz" maxlength="60" aria-label="Ziel suchen" />
          <button class="btn small" data-action="bus-dest-search">Suchen</button>
        </div>
        <div id="bus-dest-results" class="btn-row"></div>
      </div>
      <div class="field"><div class="field-label">Abfahrt</div>
        <select class="input" data-setting="bus_mode" aria-label="Abfahrt bestimmen">
          <option value="by_hour" ${byHour ? "selected" : ""}>je nach erster Stunde</option>
          <option value="fixed" ${s.bus_mode === "fixed" ? "selected" : ""}>feste Uhrzeit</option>
          <option value="auto" ${s.bus_mode === "auto" ? "selected" : ""}>vor der 1. Stunde</option>
        </select></div>
      <div data-bus-only="by_hour" ${byHour ? "" : "hidden"}>
        <div class="field"><div class="field-help">Für jede Stunde, mit der dein Tag beginnen kann, eine Abfahrt wählen. Die Liste zeigt die Abfahrten der Haltestelle oben vor Beginn der Stunde, mit Ziel die Verbindungen dorthin (auch mit Umstieg). Es gilt die erste Stunde, die wirklich stattfindet.</div></div>
        ${busHourRows(s, bell)}
      </div>
      <div data-bus-only="single" ${byHour ? "hidden" : ""}>
        <div class="field"><div><div class="field-label">Linie</div><div class="field-help">z. B. 7 oder SB 15. Leer: jede Linie</div></div>
          <input class="input" data-setting="bus_line" value="${esc(s.bus_line)}" maxlength="40" aria-label="Linie" /></div>
        <div class="field"><div class="field-label">Uhrzeit der Abfahrt</div>${time("bus_time", s, "Uhrzeit der Abfahrt")}</div>
        <div class="field"><div><div class="field-label">Abfahrt vor Schulbeginn</div><div class="field-help">Nur bei „vor der 1. Stunde“</div></div>
          <select class="input" data-setting="bus_offset" aria-label="Minuten vor Schulbeginn">${options([20, 30, 40, 50, 60, 75, 90], s.bus_offset, (v) => `${v} Min.`)}</select></div>
      </div>
      <div class="field"><div><div class="field-label">Überwachen ab</div><div class="field-help">Ab dann prüft die App alle 2 Minuten. Verspätung, Ausfall oder verpasster Anschluss kommen sofort.</div></div>
        <select class="input" data-setting="bus_watch" aria-label="Überwachen ab Minuten vor der Abfahrt">${options([30, 45, 60, 90, 120, 180], s.bus_watch, (v) => `${v} Min. vorher`)}</select></div>
      <div class="field"><div><div class="field-label">„Pünktlich“ melden</div><div class="field-help">Nur bei Meldung „immer“</div></div>
        <select class="input" data-setting="bus_lead" aria-label="Minuten vor der Abfahrt">${options([5, 10, 15, 20, 30, 45, 60], s.bus_lead, (v) => `${v} Min. vorher`)}</select></div>
      <div class="field"><div class="field-label">Meldung</div>
        <select class="input" data-setting="bus_push" aria-label="Wann melden">
          <option value="problems" ${s.bus_push === "problems" ? "selected" : ""}>nur bei Verspätung oder Ausfall</option>
          <option value="always" ${s.bus_push === "always" ? "selected" : ""}>immer</option>
          <option value="off" ${s.bus_push === "off" ? "selected" : ""}>keine</option>
        </select></div>
      <div class="field"><div class="field-help">Die Fahrplandaten kommen von einer öffentlichen Auskunft und können fehlen.</div>
        <button class="btn small ghost" data-action="bus-test">Jetzt testen</button></div>
    </div>`;
}

function pushSection(state) {
  let body;
  if (!pushSupported()) {
    body = isIos() && !isStandalone()
      ? `<div class="notice yellow">${icon("push-pin")}<p><strong>Auf dem iPhone:</strong> Unten auf <kbd>Teilen</kbd> tippen, dann <kbd>Zum Home-Bildschirm</kbd>. Die App von dort öffnen und hier Benachrichtigungen aktivieren (ab iOS 16.4).</p></div>`
      : `<div class="notice">${icon("warning-circle")}<p>Dieser Browser unterstützt keine Push-Benachrichtigungen.</p></div>`;
    return `<div class="card pad">${body}</div>`;
  }
  const active = Boolean(state.subscription) && Notification.permission === "granted";
  const denied = Notification.permission === "denied";
  return `
    <div class="card">
      <div class="field">
        <div>
          <div class="field-label">${active ? "Auf diesem Gerät aktiv" : "Auf diesem Gerät aus"}</div>
          <div class="field-help">${denied ? "Im Browser blockiert. Bitte in den Website- bzw. Systemeinstellungen erlauben." : `${state.devices} ${state.devices === 1 ? "Gerät" : "Geräte"} registriert`}</div>
        </div>
        <button class="btn ${active ? "" : "primary"} small" data-action="${active ? "push-off" : "push-on"}" ${denied ? "disabled" : ""}>${active ? "Deaktivieren" : "Aktivieren"}</button>
      </div>
      <div class="field">
        <div><div class="field-label">Testnachricht</div><div class="field-help">An alle Geräte</div></div>
        <button class="btn small" data-action="push-test">${icon("bell-ringing", "sm")}Senden</button>
      </div>
    </div>`;
}

function nextBriefingText(next, enabled) {
  if (!enabled) return "Das Morgen-Briefing ist ausgeschaltet.";
  if (!next) return "";
  const why = next.mode === "auto"
    ? ` (erste Stunde: ${esc(next.first_hour)}.)`
    : next.mode === "auto-fallback" ? " (kein Unterricht eingetragen, deshalb die feste Uhrzeit)" : "";
  return `Nächstes Briefing: ${esc(longDate(next.date))} um <span class="mono">${esc(next.time)}</span>${why}`;
}

function briefingSection(s, status, bell) {
  const auto = s.briefing_mode === "auto";
  const hours = bell.hours.filter((h) => h.hour in s.briefing_by_hour);
  return `
    <div class="card">
      <div class="field">
        <div><div class="field-label">Briefing am Morgen</div><div class="field-help">Nur an Schultagen</div></div>
        ${toggle("briefing_enabled", s, "Briefing am Morgen")}
      </div>
      <div class="field wrap">
        <div class="field-label">Uhrzeit</div>
        <div class="segmented" role="group" aria-label="Uhrzeit des Briefings">
          <button type="button" data-mode="auto" aria-pressed="${auto}">Nach erster Stunde</button>
          <button type="button" data-mode="fixed" aria-pressed="${!auto}">Fest</button>
        </div>
      </div>
      <div class="field stack" id="briefing-auto" ${auto ? "" : "hidden"}>
        <div class="field-help">Je nach erster Stunde laut Plan. Fällt sie aus, gilt trotzdem ihre Uhrzeit. Ohne eingetragenen Unterricht gilt die feste Uhrzeit.</div>
        <div class="hour-grid">
          ${hours.map((h) => `
            <label class="hour-cell">
              <span><span class="mono">${esc(h.hour)}.</span> Stunde <span class="muted mono">${esc(h.start)}</span></span>
              <input type="time" class="input" data-hour="${esc(h.hour)}" value="${esc(s.briefing_by_hour[h.hour])}" step="300" aria-label="Briefing bei Beginn zur ${esc(h.hour)}. Stunde" />
            </label>`).join("")}
        </div>
      </div>
      <div class="field" id="briefing-fixed">
        <div class="field-label">${auto ? "Feste Uhrzeit (Ersatz)" : "Feste Uhrzeit"}</div>
        ${time("briefing_time", s, "Feste Uhrzeit Morgen-Briefing")}
      </div>
      <div class="field"><div class="field-help" id="next-briefing">${nextBriefingText(status.next_briefing, s.briefing_enabled)}</div></div>
      <div class="field">
        <div><div class="field-label">Abend-Vorschau</div><div class="field-help">Am Vorabend eines Schultags</div></div>
        ${toggle("evening_enabled", s, "Abend-Vorschau")}
      </div>
      <div class="field"><div class="field-label">Uhrzeit</div>${time("evening_time", s, "Uhrzeit Abend-Vorschau")}</div>
      <div class="field stack">
        <div class="btn-row">
          <button class="btn small" data-action="preview" data-kind="morning">Vorschau Morgen</button>
          <button class="btn small" data-action="preview" data-kind="evening">Vorschau Abend</button>
          <button class="btn small ghost" data-action="send-briefing">${icon("bell-ringing", "sm")}Briefing jetzt senden</button>
        </div>
        <div id="preview"></div>
      </div>
    </div>`;
}

function courseValidity(c) {
  if (c.from && c.to) return `${shortDate(c.from)} bis ${shortDate(c.to)}`;
  if (c.from) return `ab ${shortDate(c.from)}`;
  if (c.to) return `bis ${shortDate(c.to)}`;
  return "";
}

function coursesSection(own) {
  const rows = own.courses.map((c) => `
    <div class="field">
      <div>
        <div class="field-label">${esc(c.subject)} <span class="tag">Extern</span></div>
        <div class="field-help">${esc([c.label, c.place, courseValidity(c)].filter(Boolean).join(" · "))}</div>
        <div class="field-help">${c.next
          ? `Nächster Termin: <strong>${esc(shortDate(c.next))}</strong>`
          : "Kein Termin in den nächsten vier Monaten. Bitte Wochentag, Gültigkeit und Ferien prüfen."}</div>
      </div>
      <button class="btn small" data-edit-course="${esc(c.id)}">Bearbeiten</button>
    </div>`).join("");
  return `
    <div class="card">
      <div class="field stack">
        <div class="field-help">Unterricht, den der Schulmanager nicht kennt, z. B. ein Kurs an einer anderen Schule. Er steht jede Woche im Plan und zählt für den Schluss. In Ferien und an Feiertagen fällt er aus, eine Beurlaubung gilt auch für ihn.</div>
      </div>
      ${rows}
      <div class="field"><button class="btn small" data-action="add-course">+ Eigenen Unterricht eintragen</button></div>
    </div>`;
}

const FRIEND_UI = {
  offered: '<span class="tag yellow">Oberfläche angeboten</span>',
  on: '<span class="tag blue">Oberfläche aktiv</span>',
};

const FRIEND_STATE = {
  ok: '<span class="tag green">aktiv</span>',
  waiting: '<span class="tag yellow">wartet</span>',
  needs_login: '<span class="tag red">Login erneuern</span>',
};

function friendsSection(data) {
  const share = typeof navigator.share === "function";
  const uiHelp = {
    off: "Nur der Kalender-Link.",
    offered: "Angeboten. Wird aktiv, sobald dein Freund zustimmt.",
    on: "Nutzt die eigene App mit eigenem Zugangscode.",
  };
  const friends = data.friends.map((f) => `
    <div class="field stack">
      <div>
        <div class="field-label">${esc(f.label)} ${FRIEND_STATE[f.state] || ""} ${FRIEND_UI[f.ui] || ""}</div>
        <div class="field-help">${f.state === "needs_login"
          ? "Das Login stimmt nicht mehr, dein Freund muss es auf seiner Seite erneuern."
          : `zuletzt aktualisiert ${esc(timeAgo(f.last_success))}${f.last_error ? ` · ${esc(f.last_error)}` : ""}`}</div>
        <div class="field-help">${esc(uiHelp[f.ui] || uiHelp.off)}${f.ui === "on" ? (f.has_password ? " Eigenes Passwort gesetzt." : " Noch kein eigenes Passwort, der Zugangscode gilt.") : ""}</div>
      </div>
      <div class="btn-row">
        <button class="btn small" data-friend-ui="${esc(f.id)}" data-offered="${f.ui === "off" ? "1" : "0"}" data-state="${esc(f.ui)}" data-label="${esc(f.label)}">${f.ui === "off" ? "Oberfläche anbieten" : "Oberfläche zurückziehen"}</button>
        ${f.ui === "on" ? `<button class="btn small" data-friend-reset="${esc(f.id)}" data-label="${esc(f.label)}">Zugang zurücksetzen</button>` : ""}
        <button class="btn small" data-friend-link="${esc(f.id)}">Seiten-Link kopieren</button>
        <button class="btn small" data-friend-sync="${esc(f.id)}" ${f.state === "needs_login" ? "disabled" : ""}>Abrufen</button>
        <button class="btn small ghost" data-friend-remove="${esc(f.id)}" data-label="${esc(f.label)}">Entfernen</button>
      </div>
    </div>`).join("");
  const invites = data.invites.map((i) => `
    <div class="field">
      <div>
        <div class="field-label">${esc(i.label)} <span class="tag">Einladung offen</span></div>
        <div class="field-help">gültig bis ${esc(longDate(i.expires.slice(0, 10)))}</div>
      </div>
      <div class="btn-row">
        <button class="btn small" data-invite-send="${esc(i.url)}" data-label="${esc(i.label)}">${share ? "Teilen" : "Link kopieren"}</button>
        <button class="btn small ghost" data-invite-revoke="${esc(i.token)}">Widerrufen</button>
      </div>
    </div>`).join("");
  return `
    <div class="card">
      <div class="field stack">
        <div class="field-help">Freunde bekommen ihren Stundenplan als Kalender-Link. Über deinen Einladungslink geben sie ihr Schulmanager-Login selbst ein, du siehst es nie. Abgerufen werden Stundenplan, Klassenarbeiten und Schultermine, etwa stündlich. Eine eigene App-Oberfläche kannst du anbieten, sie wird erst aktiv, wenn dein Freund zustimmt, und ruft dann auch Hausaufgaben und Fehlzeiten ab.</div>
      </div>
      ${friends}${invites}
      ${!friends && !invites ? '<div class="field"><div class="field-help">Noch niemand eingeladen.</div></div>' : ""}
      <div class="field"><button class="btn small" data-action="invite">+ Freund einladen</button></div>
    </div>`;
}

function appSection(me) {
  const outdated = me.build && LOADED_BUILD && me.build !== LOADED_BUILD;
  const version = me.commit ? `Version <span class="mono">${esc(me.commit)}</span>` : "Version";
  return `
    <div class="card">
      <div class="field">
        <div>
          <div class="field-label">${version} ${outdated ? '<span class="tag yellow">Update verfügbar</span>' : '<span class="tag green">aktuell</span>'}</div>
          <div class="field-help">Auf dem Server: <span class="mono">${esc(me.build || "–")}</span> · Auf diesem Gerät: <span class="mono">${esc(LOADED_BUILD || "–")}</span></div>
        </div>
        <button class="btn small ${outdated ? "primary" : ""}" data-action="hard-reload">${icon("arrows-clockwise", "sm")}App aktualisieren</button>
      </div>
      <div class="field"><div class="field-help">Leert den Zwischenspeicher dieses Geräts und lädt neu. Anmeldung und Einstellungen bleiben.</div></div>
    </div>`;
}

// Abruf-Auslöser, wie der Server sie speichert, auf Deutsch
const TRIGGER_LABEL = { schedule: "Zeitplan", manual: "Von Hand", setup: "Einrichtung", startup: "Serverstart", briefing: "Morgen-Briefing", evening: "Abend" };

function statusSection(status) {
  const account = status.account || {};
  const moduleErrors = Object.entries(status.module_errors || {});
  const syncs = (status.syncs || []).slice(0, 5).map((s) => `
    <tr><td class="d">${esc(timeAgo(s.started_at))}</td><td>${esc(TRIGGER_LABEL[s.trigger] || s.trigger || "")}</td>
    <td class="num">${s.ok ? `${s.changes} Änd.` : '<span class="tag red">Fehler</span>'}</td></tr>`).join("");
  return `
    <div class="card">
      <div class="field">
        <div><div class="field-label">${esc(account.name || "Schulmanager-Konto")}${status.demo ? ' <span class="tag yellow">Demo</span>' : ""}</div>
        <div class="field-help">${account.class ? `Klasse ${esc(account.class)} · ` : ""}zuletzt erfolgreich ${esc(timeAgo(status.last_success))}</div></div>
        <button class="btn small" data-action="sync">${icon("arrows-clockwise", "sm")}Abrufen</button>
      </div>
      ${status.last_error ? `<div class="field"><div class="notice red" style="width:100%">${icon("warning-circle")}<p>${esc(status.last_error)}</p></div></div>` : ""}
      ${(status.disabled_modules || []).length ? `<div class="field"><div class="field-help">Bei deiner Schule nicht freigeschaltet: ${status.disabled_modules.map((k) => esc(MODULE_NAMES[k] || k)).join(", ")}</div></div>` : ""}
      ${moduleErrors.length ? `<div class="field"><div class="field-help">Nicht verfügbar: ${moduleErrors.map(([k, v]) => `${esc(MODULE_NAMES[k] || k)} (${esc(v)})`).join(", ")}</div></div>` : ""}
      ${syncs ? `<div class="field stack"><table class="data-table"><thead><tr><th>Abruf</th><th>Auslöser</th><th class="num">Ergebnis</th></tr></thead><tbody>${syncs}</tbody></table></div>` : ""}
    </div>`;
}

export async function render(main, params, ctx) {
  main.innerHTML = skeleton(6);
  let settings, status, ical, subscription, devices, bell, me, friends, own;
  try {
    [settings, status, ical, subscription, devices, bell, me, own] = await Promise.all([
      api("/settings"),
      api("/status"),
      api("/ical"),
      currentSubscription().catch(() => null),
      api("/push/devices").then((d) => d.devices.length),
      api("/bell"),
      api("/me"),
      api("/own"),
    ]);
    // Die Verwaltung der Freunde gibt es nur für den Besitzer, ein Freund mit Oberfläche hat sie nicht
    friends = me.role === "owner" ? await api("/friends") : null;
  } catch (error) {
    if (!ctx.isCurrent()) return;
    main.innerHTML = errorState(error);
    main.querySelector("[data-action=retry]")?.addEventListener("click", () => ctx.rerender());
    return;
  }
  if (!ctx.isCurrent()) return;
  const s = settings;
  const theme = readTheme();

  const notifyRows = NOTIFY
    .filter(([key]) => me.role === "owner" || !["notify_letters", "notify_messages"].includes(key))
    .map(([key, label, help]) => `<div class="field"><div><div class="field-label">${label}</div><div class="field-help">${help}</div></div>${toggle(key, s, label)}</div>`)
    .join("");

  const reminders = `
    <div class="card">
      <div class="field"><div class="field-label">Erinnern</div>${toggle("reminder_enabled", s, "Klausur-Erinnerungen")}</div>
      <div class="field"><div class="field-label">Uhrzeit</div>${time("reminder_time", s, "Uhrzeit Klausur-Erinnerung")}</div>
      <div class="field stack">
        <div class="field-label">Tage vorher</div>
        <div class="chips" role="group" aria-label="Tage vorher">
          ${REMINDER_DAYS.map((d) => `<button class="chip" type="button" data-day="${d}" aria-pressed="${s.reminder_days.includes(d)}">${d}</button>`).join("")}
        </div>
      </div>
    </div>`;

  // Fächer zum Auswählen: die aus dem Stundenplan plus die schon gewählten (auch wenn sie dort nicht mehr vorkommen)
  const written = s.written_subjects || [];
  const subjectChoices = [...new Set([...(own.subjects || []), ...written])].sort((a, b) => a.localeCompare(b, "de"));
  const writtenCard = `
    <div class="card">
      <div class="field stack">
        <div class="field-help">Wähle die Fächer, in denen du Klausuren schreibst. Klassenarbeiten aus Schulmanager in allen anderen Fächern werden dann ausgeblendet, auch bei Erinnerungen und Meldungen. Nichts gewählt: alle werden gezeigt. Eigene Klausuren bleiben immer sichtbar.</div>
        <div class="chips" role="group" aria-label="Schriftliche Fächer">
          ${subjectChoices.map((name) => `<button class="chip" type="button" data-written="${esc(name)}" aria-pressed="${written.includes(name)}">${esc(name)}</button>`).join("") || '<span class="field-help">Noch keine Fächer bekannt, sie erscheinen nach dem ersten Abruf.</span>'}
        </div>
      </div>
    </div>`;

  main.innerHTML = `
    <header class="page-head reveal">
      <h1 class="page-title">Einstellungen</h1>
    </header>

    ${group("benachrichtigungen", "Benachrichtigungen", `
      ${pushSection({ subscription, devices })}
      <div class="card"><p class="group-label">Sofort melden bei</p>${notifyRows}</div>`)}

    ${group("briefing", "Morgen-Briefing", briefingSection(s, status, bell))}

    ${group("bus", "Bus-Check", busSection(s, bell))}

    ${group("schriftlich", "Schriftliche Fächer", writtenCard)}

    ${group("erinnerungen", "Klausur-Erinnerungen", reminders)}

    ${group("abruf", "Abruf", `
      <div class="card">
        <div class="field">
          <div><div class="field-label">Intervall an Schultagen</div><div class="field-help">Wie oft Schulmanager abgefragt wird</div></div>
          <select class="input" data-setting="poll_interval">
            ${[10, 15, 20, 30, 60].map((m) => `<option value="${m}" ${s.poll_interval === m ? "selected" : ""}>alle ${m} Min.</option>`).join("")}
          </select>
        </div>
        <div class="field">
          <div><div class="field-label">Intervall Wochenende & Ferien</div></div>
          <select class="input" data-setting="weekend_poll_interval">
            ${[30, 60, 120, 240].map((m) => `<option value="${m}" ${s.weekend_poll_interval === m ? "selected" : ""}>alle ${m >= 60 ? `${m / 60} Std.` : `${m} Min.`}</option>`).join("")}
          </select>
        </div>
        <div class="field"><div><div class="field-label">Abrufen ab</div><div class="field-help">Nachts wird nicht abgefragt</div></div>${time("poll_start", s, "Abrufen ab")}</div>
        <div class="field"><div class="field-label">Abrufen bis</div>${time("poll_end", s, "Abrufen bis")}</div>
      </div>`)}

    ${group("kalender", "Kalender-Abo", `
      <div class="card">
        <div class="field stack">
          <div class="field-help">Stundenplan mit Vertretungen, Entfall, EVA, Klausuren und Beurlaubungen im Handy-Kalender. Der Link ist geheim, wer ihn kennt, sieht den Plan.</div>
          <div class="copy-field">
            <input class="input" readonly value="${esc(ical.url)}" aria-label="Kalender-Link" id="ical-url" />
            <button class="btn small" data-action="copy" data-target="ical-url">${icon("copy", "sm")}Kopieren</button>
          </div>
          <div class="btn-row">
            <a class="btn small" href="${esc(ical.webcal)}">${icon("calendar-dots", "sm")}Im Kalender öffnen</a>
            <button class="btn small ghost" data-action="ical-new">Neuen Link erzeugen</button>
          </div>
        </div>
        ${ical.events_url ? `<div class="field stack">
          <div class="field-label">Schultermine (optional, eigener Kalender)</div>
          <div class="field-help">Elternsprechtag, Wandertag … getrennt vom Stundenplan. Ein neuer Link oben erneuert auch diesen.</div>
          <div class="copy-field">
            <input class="input" readonly value="${esc(ical.events_url)}" aria-label="Link Schultermine" id="ical-events-url" />
            <button class="btn small" data-action="copy" data-target="ical-events-url">${icon("copy", "sm")}Kopieren</button>
          </div>
          <div class="btn-row">
            <a class="btn small" href="${esc(ical.events_webcal)}">${icon("calendar-dots", "sm")}Im Kalender öffnen</a>
          </div>
        </div>` : ""}
      </div>`)}

    ${group("unterricht", "Eigener Unterricht", coursesSection(own))}

    ${friends ? group("freunde", "Freunde", friendsSection(friends)) : ""}

    ${group("darstellung", "Darstellung", `
      <div class="card">
        <div class="field wrap">
          <div class="field-label">Farbschema</div>
          <div class="segmented" role="group" aria-label="Farbschema">
            ${[["system", "System"], ["light", "Hell"], ["dark", "Dunkel"]].map(([v, l]) => `<button type="button" data-theme="${v}" aria-pressed="${theme === v}">${l}</button>`).join("")}
          </div>
        </div>
      </div>`)}

    ${group("konto", "Konto und App", `${statusSection(status)}${appSection(me)}`)}

    <div class="btn-row reveal" style="margin-top:28px;justify-content:center">
      <button class="btn ghost" data-action="logout">${icon("sign-out", "sm")}Abmelden</button>
    </div>`;

  main.querySelectorAll("[data-group]").forEach((el) => {
    el.addEventListener("toggle", () => {
      if (el.open) openGroups.add(el.dataset.group);
      else openGroups.delete(el.dataset.group);
    });
  });

  // ── Einstellungen speichern ──
  let saveTimer = null;
  const pending = {};
  const flush = async () => {
    clearTimeout(saveTimer);
    const body = { ...pending };
    Object.keys(pending).forEach((k) => delete pending[k]);
    if (!Object.keys(body).length) return;
    try {
      Object.assign(s, await api("/settings", { method: "PUT", body }));
      toast("Gespeichert");
      refreshNext();
    } catch (error) {
      toast(error.message, "error");
    }
  };
  const refreshNext = async () => {
    try {
      const fresh = await api("/status");
      const el = main.querySelector("#next-briefing");
      if (el) el.innerHTML = nextBriefingText(fresh.next_briefing, s.briefing_enabled);
    } catch {
      // Nur eine Anzeige, Fehler hier sind egal.
    }
  };
  const save = (patch) => {
    if (patch.briefing_by_hour) {
      patch = { ...patch, briefing_by_hour: { ...(pending.briefing_by_hour || {}), ...patch.briefing_by_hour } };
    }
    Object.assign(pending, patch);
    clearTimeout(saveTimer);
    saveTimer = setTimeout(flush, 400);
  };

  main.querySelectorAll("[data-setting]").forEach((input) => {
    input.addEventListener("change", () => {
      const key = input.dataset.setting;
      let value = input.type === "checkbox" ? input.checked : input.value;
      if (input.tagName === "SELECT" && /^\d+$/.test(value)) value = Number(value);
      if (input.type === "time" && !value) return;
      save({ [key]: value });
    });
  });

  main.querySelectorAll("[data-hour]").forEach((input) => {
    input.addEventListener("change", () => {
      if (input.value) save({ briefing_by_hour: { [input.dataset.hour]: input.value } });
    });
  });

  main.querySelectorAll("[data-mode]").forEach((button) => {
    button.addEventListener("click", () => {
      const mode = button.dataset.mode;
      main.querySelectorAll("[data-mode]").forEach((b) => b.setAttribute("aria-pressed", String(b === button)));
      main.querySelector("#briefing-auto").hidden = mode !== "auto";
      main.querySelector("#briefing-fixed .field-label").textContent = mode === "auto" ? "Feste Uhrzeit (Ersatz)" : "Feste Uhrzeit";
      save({ briefing_mode: mode });
    });
  });

  main.querySelectorAll("[data-day]").forEach((chip) => {
    chip.addEventListener("click", () => {
      const pressed = chip.getAttribute("aria-pressed") !== "true";
      chip.setAttribute("aria-pressed", String(pressed));
      const days = [...main.querySelectorAll("[data-day]")]
        .filter((c) => c.getAttribute("aria-pressed") === "true")
        .map((c) => Number(c.dataset.day));
      save({ reminder_days: days });
    });
  });

  main.querySelectorAll("[data-written]").forEach((chip) => {
    chip.addEventListener("click", () => {
      chip.setAttribute("aria-pressed", String(chip.getAttribute("aria-pressed") !== "true"));
      save({
        written_subjects: [...main.querySelectorAll("[data-written]")]
          .filter((c) => c.getAttribute("aria-pressed") === "true")
          .map((c) => c.dataset.written),
      });
    });
  });

  main.querySelectorAll("[data-theme]").forEach((button) => {
    button.addEventListener("click", () => {
      applyTheme(button.dataset.theme);
      main.querySelectorAll("[data-theme]").forEach((b) => b.setAttribute("aria-pressed", String(b === button)));
    });
  });

  // ── Aktionen ──
  const on = (action, handler) => main.querySelectorAll(`[data-action="${action}"]`).forEach((el) => el.addEventListener("click", handler));

  on("push-on", async () => {
    try {
      await enablePush();
      toast("Benachrichtigungen aktiviert");
      ctx.rerender();
    } catch (error) {
      toast(error.message, "error", 5000);
    }
  });
  on("push-off", async () => {
    await disablePush();
    toast("Benachrichtigungen auf diesem Gerät deaktiviert");
    ctx.rerender();
  });
  on("push-test", async () => {
    try {
      const { delivered } = await api("/push/test", { method: "POST" });
      toast(delivered ? `An ${delivered} ${delivered === 1 ? "Gerät" : "Geräte"} gesendet` : "Kein Gerät registriert", delivered ? "info" : "error");
    } catch (error) {
      toast(error.message, "error");
    }
  });
  on("preview", async (event) => {
    const kind = event.currentTarget.dataset.kind;
    try {
      const result = await api(`/briefing/${kind}`);
      main.querySelector("#preview").innerHTML = `
        <div class="notice" style="margin-top:12px;flex-direction:column;gap:4px">
          <strong>${esc(result.push.title)}</strong>
          <span style="white-space:pre-line">${esc(result.push.body)}</span>
        </div>`;
    } catch (error) {
      toast(error.message, "error");
    }
  });
  // Haltestelle (Start) und Ziel suchen: gleiche Suche, anderes Feld
  const stopSearch = (action, input, results, label, onPick) => {
    main.querySelector(`[data-action="${action}"]`)?.addEventListener("click", async () => {
      const q = main.querySelector(input).value;
      const box = main.querySelector(results);
      try {
        const { items } = await api(`/bus/stops?q=${encodeURIComponent(q)}`);
        box.innerHTML = items.length
          ? items.map((i) => `<button class="btn small ghost" data-bus-stop="${esc(i.id)}" data-name="${esc(i.name)}">${esc(i.name)}</button>`).join("")
          : "<span class=\"field-help\">Nichts gefunden.</span>";
        box.querySelectorAll("[data-bus-stop]").forEach((b) => b.addEventListener("click", () => {
          main.querySelector(label).textContent = b.dataset.name;
          box.innerHTML = "";
          onPick({ id: b.dataset.busStop, name: b.dataset.name });
        }));
      } catch (error) {
        toast(error.message, "error");
      }
    });
  };
  stopSearch("bus-search", "#bus-q", "#bus-results", "#bus-stop-name", (stop) => {
    busStop = stop;
    save({ bus_stop_id: stop.id, bus_stop_name: stop.name });
  });
  const destClear = main.querySelector('[data-action="bus-dest-clear"]');
  stopSearch("bus-dest-search", "#bus-dest-q", "#bus-dest-results", "#bus-dest-name", (stop) => {
    busDest = stop;
    if (destClear) destClear.hidden = false;
    save({ bus_dest_id: stop.id, bus_dest_name: stop.name });
  });
  destClear?.addEventListener("click", () => {
    busDest = { id: "", name: "" };
    main.querySelector("#bus-dest-name").textContent = "keins";
    destClear.hidden = true;
    save({ bus_dest_id: "", bus_dest_name: "" });
  });
  // Bus-Verbindung je erster Stunde: Abfahrten der gewählten Haltestelle laden und eine antippen
  let busStop = { id: s.bus_stop_id, name: s.bus_stop_name };
  let busDest = { id: s.bus_dest_id, name: s.bus_dest_name };
  main.querySelector('[data-setting="bus_mode"]')?.addEventListener("change", (event) => {
    const byHour = event.target.value === "by_hour";
    main.querySelector('[data-bus-only="by_hour"]').hidden = !byHour;
    main.querySelector('[data-bus-only="single"]').hidden = byHour;
  });
  const saveConnection = async (hour, entry) => {
    try {
      const fresh = await api("/settings", { method: "PUT", body: { bus_by_hour: { [hour]: entry } } });
      Object.assign(s, fresh);
      const row = main.querySelector(`[data-bus-hour="${hour}"]`);
      row.querySelector(`[data-bus-text="${hour}"]`).innerHTML = busConnectionText(fresh.bus_by_hour[hour]);
      row.querySelector(`[data-bus-choices="${hour}"]`).innerHTML = "";
      const buttons = row.querySelector(".bus-hour-head .btn-row");
      buttons.querySelector("[data-bus-clear]")?.remove();
      if (entry) {
        buttons.insertAdjacentHTML("beforeend", `<button type="button" class="btn small ghost" data-bus-clear="${esc(hour)}" aria-label="Verbindung zur ${esc(hour)}. Stunde entfernen">Entfernen</button>`);
        buttons.querySelector("[data-bus-clear]").addEventListener("click", () => saveConnection(hour, null));
      }
      toast(entry ? `Verbindung für die ${hour}. Stunde gespeichert` : "Verbindung entfernt");
    } catch (error) {
      toast(error.message, "error");
    }
  };
  main.querySelectorAll("[data-bus-clear]").forEach((b) => b.addEventListener("click", () => saveConnection(b.dataset.busClear, null)));
  main.querySelectorAll("[data-bus-pick]").forEach((button) => button.addEventListener("click", async () => {
    const hour = button.dataset.busPick;
    const box = main.querySelector(`[data-bus-choices="${hour}"]`);
    if (!busStop.id) {
      toast("Bitte zuerst oben eine Haltestelle suchen und wählen", "error");
      return;
    }
    box.innerHTML = '<span class="field-help">Abfahrten werden geladen …</span>';
    try {
      const dest = busDest.id ? `&dest=${encodeURIComponent(busDest.id)}` : "";
      const data = await api(`/bus/choices?stop=${encodeURIComponent(busStop.id)}&hour=${encodeURIComponent(hour)}${dest}`);
      if (!data.items.length) {
        box.innerHTML = `<span class="field-help">${data.journeys ? `Keine Verbindung ab ${esc(busStop.name)} nach ${esc(busDest.name)} vor ${esc(data.start)} gefunden.` : `Keine Abfahrten ab ${esc(busStop.name)} vor ${esc(data.start)} gefunden.`}</span>`;
        return;
      }
      const intro = data.journeys
        ? `Verbindungen ${esc(busStop.name)} → ${esc(busDest.name)} am ${esc(shortDate(data.date))}:`
        : `Abfahrten ab ${esc(busStop.name)} am ${esc(shortDate(data.date))}:`;
      box.innerHTML = `<span class="field-help" style="flex-basis:100%">${intro}</span>`
        + data.items.map((item, i) => data.journeys
          ? `<button type="button" class="btn small ghost bus-journey" data-choice="${i}"><span class="mono">${esc(item.time)} → ${esc(item.arrival)}</span>&nbsp;${esc(item.legs.map((l) => l.line).join(" › "))}${item.changes ? ` · ${item.changes}× umsteigen in ${esc(item.legs.slice(1).map((l) => l.from_name).join(", "))}` : " · direkt"}</button>`
          : `<button type="button" class="btn small ghost" data-choice="${i}"><span class="mono">${esc(item.time)}</span>&nbsp;${esc(item.line)} → ${esc(item.direction)}</button>`).join("");
      box.querySelectorAll("[data-choice]").forEach((b) => b.addEventListener("click", () => {
        const item = data.items[Number(b.dataset.choice)];
        const entry = data.journeys
          ? { stop_id: busStop.id, stop_name: busStop.name, line: item.legs[0].line, direction: item.legs[0].direction,
            time: item.time, legs: item.legs, dest_name: busDest.name }
          : { stop_id: busStop.id, stop_name: busStop.name, line: item.line, direction: item.direction, time: item.time };
        saveConnection(hour, entry);
      }));
    } catch (error) {
      box.innerHTML = "";
      toast(error.message, "error");
    }
  }));
  on("bus-test", async () => {
    try {
      const r = await api("/bus/test", { method: "POST" });
      toast(r.sent ? (r.delivered ? "Bus-Meldung gesendet" : "Kein Gerät registriert") : r.text || "Nichts zu melden", r.delivered ? "info" : "error");
    } catch (error) {
      toast(error.message, "error");
    }
  });
  on("send-briefing", async () => {
    try {
      const { delivered } = await api("/briefing/morning/send", { method: "POST" });
      toast(delivered ? "Briefing gesendet" : "Kein Gerät registriert", delivered ? "info" : "error");
    } catch (error) {
      toast(error.message, "error");
    }
  });
  main.querySelectorAll('[data-action="copy"]').forEach((button) => {
    button.addEventListener("click", async () => {
      const field = main.querySelector(`#${button.dataset.target}`);
      try {
        await navigator.clipboard.writeText(field.value);
        toast("Link kopiert");
      } catch {
        field.select();
        toast("Bitte manuell kopieren", "error");
      }
    });
  });
  on("ical-new", async () => {
    if (!confirm("Der alte Link funktioniert danach nicht mehr. Fortfahren?")) return;
    const fresh = await api("/ical/regenerate", { method: "POST" });
    main.querySelector("#ical-url").value = fresh.url;
    main.querySelector("#ical-events-url").value = fresh.events_url;
    toast("Neuer Link erzeugt");
  });
  // ── Eigener Unterricht ──
  on("add-course", () => editCourse(null, ctx));
  main.querySelectorAll("[data-edit-course]").forEach((button) => {
    button.addEventListener("click", () => editCourse(own.courses.find((c) => c.id === button.dataset.editCourse), ctx));
  });

  // ── Freunde ──
  on("invite", () => openSheet({
    title: "Freund einladen",
    fields: [{ name: "label", label: "Name (nur für dich sichtbar)", required: true, maxlength: 40, placeholder: "z. B. Max" }],
    submitLabel: "Einladung erzeugen",
    onSubmit: async (values) => {
      await api("/friends/invite", { method: "POST", body: values });
      toast("Einladung erzeugt, jetzt teilen");
      ctx.rerender();
    },
  }));
  main.querySelectorAll("[data-invite-send]").forEach((button) => {
    button.addEventListener("click", async () => {
      const url = button.dataset.inviteSend;
      try {
        if (typeof navigator.share === "function") {
          await navigator.share({ title: "Schulkalender", text: "Hier kannst du deinen Stundenplan als Kalender einrichten:", url });
        } else {
          await navigator.clipboard.writeText(url);
          toast("Einladungslink kopiert");
        }
      } catch (error) {
        if (error && error.name === "AbortError") return; // Teilen abgebrochen
        window.prompt("Bitte den Link manuell kopieren:", url);
      }
    });
  });
  main.querySelectorAll("[data-invite-revoke]").forEach((button) => {
    button.addEventListener("click", async () => {
      if (!confirm("Die Einladung widerrufen? Der Link funktioniert dann nicht mehr.")) return;
      try {
        await api(`/friends/invite/${encodeURIComponent(button.dataset.inviteRevoke)}`, { method: "DELETE" });
        ctx.rerender();
      } catch (error) {
        toast(error.message, "error");
      }
    });
  });
  main.querySelectorAll("[data-friend-ui]").forEach((button) => {
    button.addEventListener("click", async () => {
      const offered = button.dataset.offered === "1";
      const withdraw = !offered && button.dataset.state === "on"
        ? `Die Oberfläche von ${button.dataset.label} abschalten? Der Zugangscode wird sofort ungültig, die zusätzlich abgerufenen Daten (Hausaufgaben, Fehlzeiten) und die Geräte für Benachrichtigungen werden gelöscht. Der Kalender-Link bleibt.`
        : null;
      if (withdraw && !confirm(withdraw)) return;
      try {
        await api(`/friends/${encodeURIComponent(button.dataset.friendUi)}/ui`, { method: "POST", body: { offered } });
        toast(offered ? "Angeboten: dein Freund muss auf seiner Seite zustimmen" : "Zurückgezogen");
        ctx.rerender();
      } catch (error) {
        toast(error.message, "error");
      }
    });
  });
  main.querySelectorAll("[data-friend-link]").forEach((button) => {
    button.addEventListener("click", async () => {
      try {
        const { url } = await api(`/friends/${encodeURIComponent(button.dataset.friendLink)}/page-link`);
        await navigator.clipboard.writeText(url);
        toast("Seiten-Link kopiert. Schick ihn deinem Freund, er ist sein Zugang.");
      } catch (error) {
        toast(error.message || "Kopieren hat nicht geklappt", "error");
      }
    });
  });
  main.querySelectorAll("[data-friend-reset]").forEach((button) => {
    button.addEventListener("click", async () => {
      if (!confirm(`Zugang von ${button.dataset.label} zurücksetzen? Das Passwort wird gelöscht, alle offenen Sitzungen enden. ${button.dataset.label} sieht auf seiner Seite einen neuen Zugangscode und kann ein neues Passwort wählen.`)) return;
      try {
        await api(`/friends/${encodeURIComponent(button.dataset.friendReset)}/reset-access`, { method: "POST" });
        toast("Zurückgesetzt: dein Freund holt sich den neuen Code auf seiner Seite");
        ctx.rerender();
      } catch (error) {
        toast(error.message, "error");
      }
    });
  });
  main.querySelectorAll("[data-friend-sync]").forEach((button) => {
    button.addEventListener("click", async () => {
      button.disabled = true;
      try {
        const result = await api(`/friends/${encodeURIComponent(button.dataset.friendSync)}/sync`, { method: "POST" });
        toast(result.ok ? "Abgerufen" : result.error || "Abruf fehlgeschlagen", result.ok ? "info" : "error");
        ctx.rerender();
      } catch (error) {
        toast(error.message, "error");
        button.disabled = false;
      }
    });
  });
  main.querySelectorAll("[data-friend-remove]").forEach((button) => {
    button.addEventListener("click", async () => {
      if (!confirm(`${button.dataset.label} entfernen? Gespeichertes Login und alle Daten werden gelöscht, der Kalender-Link hört auf zu funktionieren.`)) return;
      try {
        await api(`/friends/${encodeURIComponent(button.dataset.friendRemove)}`, { method: "DELETE" });
        toast("Entfernt");
        ctx.rerender();
      } catch (error) {
        toast(error.message, "error");
      }
    });
  });
  on("sync", async (event) => {
    const button = event.currentTarget;
    button.disabled = true;
    try {
      const result = await api("/sync", { method: "POST" });
      toast(result.ok ? `Abruf fertig: ${result.changes} Änderungen` : result.error, result.ok ? "info" : "error");
      ctx.rerender();
    } catch (error) {
      toast(error.message, "error");
      button.disabled = false;
    }
  });
  on("hard-reload", async (event) => {
    event.currentTarget.disabled = true;
    await hardReload();
  });
  on("logout", async () => {
    await api("/logout", { method: "POST" }).catch(() => {});
    location.replace("/#/login");
    location.reload();
  });

  return () => {
    flush();
  };
}
