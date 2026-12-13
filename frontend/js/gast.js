import { api } from "./api.js";
import { esc, logo, passwordField, timeAgo, toast, wirePasswordToggles } from "./ui.js";

// Öffentliche Seiten für Freunde, ohne Anmeldung an der App:
//   /einladung/<token>  Schulmanager-Login eingeben und den Kalender einrichten
//   /freund/<token>     eigener Kalender-Link, Login ändern, alles löschen
// Der geheime Link in der Adresse ist der einzige Zugang. Er wird nirgends weitergegeben.

const root = document.getElementById("root");
const [, kind, token] = location.pathname.split("/");
const BASE = `/${encodeURIComponent(token || "")}`;

function shell(inner) {
  root.innerHTML = `
    <main class="guest">
      <div class="guest-brand">${logo(30)}Schulkalender</div>
      ${inner}
    </main>`;
  wirePasswordToggles(root);
}

function message(title, text) {
  shell(`<div class="empty reveal"><span class="serif">${esc(title)}</span>${esc(text)}</div>`);
}

function loginForm({ submit, consent }) {
  return `
    <form class="guest-form" novalidate>
      <label class="field-label" for="g-email">Benutzername oder E-Mail bei Schulmanager</label>
      <input class="input" id="g-email" name="email" autocomplete="username" autocapitalize="none" spellcheck="false" required />
      <label class="field-label" for="g-pw">Passwort bei Schulmanager</label>
      ${passwordField({ id: "g-pw" })}
      ${consent ? `<label class="guest-check"><input type="checkbox" name="consent" /><span>Ich bin damit einverstanden, dass mein Login so gespeichert und genutzt wird, wie oben beschrieben.</span></label>` : ""}
      <p class="form-error" role="alert"></p>
      <button class="btn primary" type="submit">${esc(submit)}</button>
    </form>`;
}

// Verbindet ein Login-Formular mit einer Aktion. Fehler erscheinen unter dem Formular.
function wireForm(form, action) {
  const error = form.querySelector(".form-error");
  const button = form.querySelector("button[type=submit]");
  form.addEventListener("submit", async (event) => {
    event.preventDefault();
    error.textContent = "";
    const email = form.email.value.trim();
    const password = form.password.value;
    if (!email || !password) {
      error.textContent = "Bitte Benutzername und Passwort eingeben.";
      return;
    }
    if (form.consent && !form.consent.checked) {
      error.textContent = "Bitte stimme der Speicherung zu.";
      return;
    }
    button.disabled = true;
    button.textContent = "Wird geprüft …";
    try {
      await action({ email, password, consent: form.consent ? true : undefined });
    } catch (failure) {
      error.textContent = failure.message || "Das hat nicht geklappt.";
      button.disabled = false;
      button.textContent = button.dataset.label;
      form.password.select();
    }
  });
  button.dataset.label = button.textContent;
}

// ── Einladung ────────────────────────────────────────────────────────

async function invitePage() {
  let info;
  try {
    info = await api(`/invite${BASE}`);
  } catch (error) {
    message("Link ungültig", error.message);
    return;
  }
  shell(`
    <header class="reveal">
      <p class="eyebrow">Einladung</p>
      <h1 class="display">Hallo ${esc(info.label)}.</h1>
      <p class="lede">Dein Stundenplan als Kalender im Handy, mit Vertretungen, Entfall, EVA und Klassenarbeiten.</p>
    </header>

    <section class="card pad reveal" style="--i:1">
      <h2 class="guest-h">So funktioniert es</h2>
      <ol class="guest-list">
        <li>Du gibst dein Schulmanager-Login ein, die Seite prüft es sofort.</li>
        <li>Damit werden regelmäßig Stundenplan, Klassenarbeiten und Schultermine abgerufen.</li>
        <li>Du bekommst einen Kalender-Link zum Abonnieren.</li>
      </ol>
    </section>

    <section class="notice yellow reveal" style="--i:2;flex-direction:column;gap:6px">
      <strong>Das solltest du wissen</strong>
      <ul class="guest-list">
        <li>Dein Passwort wird verschlüsselt auf dem Server gespeichert, der diese Seite betreibt. Wer ihn betreibt, kann es technisch trotzdem lesen. Gib es nur ein, wenn du ihm vertraust.</li>
        <li>Nichts anderes wird abgerufen: keine Nachrichten, Elternbriefe oder Noten.</li>
        <li>Du kannst auf deiner Seite jederzeit alles löschen, dann ist dein Login weg.</li>
        <li>Kein Angebot von Schulmanager Online und keine offizielle App.</li>
      </ul>
    </section>

    <section class="card pad reveal" style="--i:3">
      ${loginForm({ submit: "Kalender einrichten", consent: true })}
    </section>`);

  wireForm(root.querySelector("form"), async ({ email, password, consent }) => {
    const result = await api(`/invite${BASE}`, { method: "POST", body: { email, password, consent } });
    location.replace(result.manage);
  });
}

// ── Seite eines Freundes ─────────────────────────────────────────────

function statusBlock(info) {
  const account = info.account || {};
  const who = [account.name, account.class ? `Klasse ${account.class}` : ""].filter(Boolean).join(" · ");
  if (info.state === "needs_login") {
    return `<div class="notice red reveal"><p><strong>Dein Login funktioniert nicht mehr.</strong> Hast du dein Passwort geändert? Gib es unten neu ein, bis dahin bleibt der Kalender auf dem letzten Stand.</p></div>`;
  }
  if (info.state === "waiting") {
    return `<div class="notice blue reveal"><p><strong>Der erste Abruf steht noch aus.</strong> Der Kalender füllt sich in wenigen Minuten.</p></div>`;
  }
  return `<p class="muted reveal">${who ? `${esc(who)} · ` : ""}zuletzt aktualisiert ${esc(timeAgo(info.last_success))}</p>`;
}

function calendarBlock(info) {
  return `
    <section class="card pad reveal" style="--i:2">
      <h2 class="guest-h">Kalender abonnieren</h2>
      <div class="btn-row" style="margin-bottom:12px">
        <a class="btn primary" href="${esc(info.webcal)}">Im Kalender abonnieren</a>
      </div>
      <div class="copy-field">
        <input class="input" readonly value="${esc(info.url)}" aria-label="Kalender-Link" id="g-url" />
        <button class="btn small" type="button" data-action="copy">Kopieren</button>
      </div>
      <details class="guest-help">
        <summary>Anleitung für iPhone und Android</summary>
        <p><strong>iPhone:</strong> Auf „Im Kalender abonnieren“ tippen und bestätigen. Oder: Einstellungen → Kalender → Accounts → Account hinzufügen → Andere → Kalenderabo hinzufügen, dort den Link einfügen.</p>
        <p><strong>Android:</strong> Die Google-Kalender-App kann Abos nicht direkt hinzufügen. Am Computer calendar.google.com öffnen, links bei „Weitere Kalender“ auf + und „Per URL“ wählen, den Link einfügen. Danach erscheint der Kalender auch auf dem Handy.</p>
        <p>Kalender-Apps laden Abos je nach App alle paar Stunden bis zu einmal am Tag neu. Änderungen im Stundenplan kommen deshalb nicht sofort an.</p>
      </details>
    </section>`;
}

function uiBlock(info) {
  if (info.ui === "offered") {
    return `
      <section class="card pad reveal" style="--i:3">
        <h2 class="guest-h">App-Oberfläche für dich</h2>
        <p style="margin:0 0 10px">Dein Freund bietet dir seine App an: Stundenplan mit Vertretungen, Hausaufgaben, Klausuren und Fehlzeiten, dazu Morgen-Briefing und Benachrichtigungen auf dem Handy.</p>
        <ul class="guest-list">
          <li>Dafür ruft die App zusätzlich deine Hausaufgaben, deine Nachrichten und Elternbriefe und, wenn die Schule sie freigibt, deine Fehlzeiten ab. Sie liegen wie alles andere auf dem Server deines Freundes. Du kannst in der App auf Nachrichten antworten.</li>
          <li>Du wählst danach ein eigenes Passwort und meldest dich damit in der App an.</li>
          <li>Dein Kalender-Link bleibt, wie er ist.</li>
          <li>Du kannst die Oberfläche hier jederzeit abschalten, die zusätzlichen Daten werden dann gelöscht.</li>
        </ul>
        <div class="btn-row" style="margin-top:14px"><button class="btn primary" type="button" data-action="ui-activate">Oberfläche aktivieren</button></div>
      </section>`;
  }
  if (info.ui === "on") {
    const hasPassword = Boolean(info.has_password);
    const passwordForm = `
      <form class="guest-form" id="g-setpw" novalidate>
        <label class="field-label" for="g-newpw">${hasPassword ? "Neues Passwort" : "Dein eigenes Passwort"}</label>
        ${passwordField({ id: "g-newpw", name: "password", autocomplete: "new-password" })}
        <p class="field-help">Mindestens 8 Zeichen. Es darf weder dem Passwort des Besitzers noch dem eines anderen Freundes gleichen.</p>
        <p class="form-error" role="alert"></p>
        <button class="btn primary" type="submit">${hasPassword ? "Passwort ändern" : "Passwort speichern"}</button>
      </form>`;
    const codeBlock = hasPassword || !info.code ? "" : `
        <p style="margin:0 0 10px">Bis du ein eigenes Passwort gewählt hast, kannst du dich mit diesem Zugangscode anmelden.</p>
        <div class="field-label">Zugangscode</div>
        <div class="copy-field" style="margin:6px 0 12px">
          <input class="input" readonly value="${esc(info.code)}" aria-label="Zugangscode" id="g-code" style="letter-spacing:0.08em" />
          <button class="btn small" type="button" data-action="copy" data-target="g-code">Kopieren</button>
        </div>`;
    return `
      <section class="card pad reveal" style="--i:3">
        <h2 class="guest-h">Deine App</h2>
        <p style="margin:0 0 10px">${hasPassword
          ? "Öffne die App und melde dich mit deinem eigenen Passwort an."
          : "Wähle ein eigenes Passwort. Damit meldest du dich in der App an."}</p>
        ${codeBlock}
        ${passwordForm}
        <div class="btn-row" style="margin-top:14px">
          <a class="btn ${hasPassword ? "primary" : ""}" href="${esc(info.app_url)}">App öffnen</a>
          ${info.android_url ? `<a class="btn" href="${esc(info.android_url)}">Android-App</a>` : ""}
          ${hasPassword ? "" : `<button class="btn small" type="button" data-action="ui-newcode">Neuen Code erzeugen</button>`}
          <button class="btn small" type="button" data-action="ui-off">Oberfläche abschalten</button>
        </div>
        <details class="guest-help">
          <summary>Auf den Home-Bildschirm legen</summary>
          <p><strong>iPhone:</strong> App-Adresse in Safari öffnen, Teilen, „Zum Home-Bildschirm“. Danach die App von dort öffnen und den Code eingeben (ab iOS 16.4 gibt es dann auch Benachrichtigungen).</p>
          <p><strong>Android:</strong> ${info.android_url ? "Am besten die Android-App über den Knopf oben installieren. Oder die" : "Die"} App-Adresse in Chrome öffnen, Menü, „App installieren“.</p>
        </details>
      </section>`;
  }
  return "";
}

function manageBlock(info) {
  const needsLogin = info.state === "needs_login";
  return `
    <section class="card pad reveal" style="--i:3">
      <h2 class="guest-h">${needsLogin ? "Login erneuern" : "Verwalten"}</h2>
      ${needsLogin ? loginForm({ submit: "Login speichern" }) : `
        <div class="btn-row">
          <button class="btn small" type="button" data-action="toggle-login">Login ändern</button>
          <button class="btn small" type="button" data-action="new-link">Neuen Link erzeugen</button>
          <button class="btn small" type="button" data-action="delete">Alles löschen</button>
        </div>
        <div id="g-login" hidden style="margin-top:14px">${loginForm({ submit: "Login speichern" })}</div>`}
      <p class="field-help" style="margin-top:12px">Speichere diese Seite als Lesezeichen, sie ist dein Zugang. Wer den Link kennt, kann deine Daten ändern oder löschen.</p>
    </section>`;
}

async function friendPage(preloaded) {
  let info = preloaded;
  try {
    info = info || await api(`/friend${BASE}`);
  } catch (error) {
    message("Link ungültig", error.message);
    return;
  }
  shell(`
    <header class="reveal">
      <p class="eyebrow">Dein Schulkalender</p>
      <h1 class="display">Hallo ${esc(info.label)}.</h1>
    </header>
    ${statusBlock(info)}
    ${calendarBlock(info)}
    ${uiBlock(info)}
    ${manageBlock(info)}`);

  const redraw = (fresh) => friendPage(fresh);
  root.querySelectorAll("form:not(#g-setpw)").forEach((form) => {
    wireForm(form, async ({ email, password }) => {
      const fresh = await api(`/friend${BASE}/login`, { method: "POST", body: { email, password } });
      toast("Login gespeichert");
      redraw(fresh);
    });
  });
  root.querySelector("#g-setpw")?.addEventListener("submit", async (event) => {
    event.preventDefault();
    const form = event.currentTarget;
    const error = form.querySelector(".form-error");
    error.textContent = "";
    try {
      const fresh = await api(`/friend${BASE}/ui`, { method: "POST", body: { action: "set-password", password: form.password.value } });
      toast("Passwort gespeichert");
      redraw(fresh);
    } catch (failure) {
      error.textContent = failure.message || "Das hat nicht geklappt.";
      form.password.select();
    }
  });
  const on = (action, handler) => root.querySelector(`[data-action="${action}"]`)?.addEventListener("click", handler);
  root.querySelectorAll('[data-action="copy"]').forEach((button) => {
    button.addEventListener("click", async () => {
      const field = root.querySelector(`#${button.dataset.target || "g-url"}`);
      try {
        await navigator.clipboard.writeText(field.value);
        toast("Kopiert");
      } catch {
        field.select();
        toast("Bitte manuell kopieren", "error");
      }
    });
  });
  const ui = (action, message, confirmText) => async () => {
    if (confirmText && !confirm(confirmText)) return;
    try {
      redraw(await api(`/friend${BASE}/ui`, { method: "POST", body: { action } }));
      toast(message);
    } catch (error) {
      toast(error.message, "error");
    }
  };
  on("ui-activate", ui("activate", "Oberfläche aktiviert"));
  on("ui-newcode", ui("new-code", "Neuer Zugangscode erzeugt", "Der alte Zugangscode funktioniert danach nicht mehr, du musst dich in der App neu anmelden. Fortfahren?"));
  on("ui-off", ui("deactivate", "Oberfläche abgeschaltet", "Die Oberfläche abschalten? Dein Zugangscode wird ungültig, und die zusätzlich abgerufenen Daten (Hausaufgaben, Fehlzeiten) sowie Geräte für Benachrichtigungen werden gelöscht. Dein Kalender-Link bleibt."));
  on("toggle-login", () => {
    const box = root.querySelector("#g-login");
    box.hidden = !box.hidden;
  });
  on("new-link", async () => {
    if (!confirm("Der alte Kalender-Link funktioniert danach nicht mehr, du musst den neuen im Handy eintragen. Fortfahren?")) return;
    try {
      redraw(await api(`/friend${BASE}/regenerate`, { method: "POST" }));
      toast("Neuer Link erzeugt");
    } catch (error) {
      toast(error.message, "error");
    }
  });
  on("delete", async () => {
    if (!confirm("Dein gespeichertes Login und alle abgerufenen Daten werden gelöscht, der Kalender-Link hört auf zu funktionieren. Wirklich alles löschen?")) return;
    try {
      await api(`/friend${BASE}`, { method: "DELETE" });
      message("Alles gelöscht", "Dein Login und deine Daten sind entfernt. Der Kalender-Link funktioniert nicht mehr. Du kannst den Kalender im Handy jetzt löschen.");
    } catch (error) {
      toast(error.message, "error");
    }
  });
}

if (kind === "einladung") invitePage();
else if (kind === "freund") friendPage();
else message("Seite nicht gefunden", "Bitte den Link aus der Einladung verwenden.");
