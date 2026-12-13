import { api } from "./api.js";
import { esc, logo } from "./ui.js";

// Öffentliche Download-Seite der Android-App (/app). Die App selbst sucht später allein nach Updates.

const root = document.getElementById("root");

function shell(inner) {
  root.innerHTML = `
    <main class="guest">
      <div class="guest-brand">${logo(30)}Schule</div>
      ${inner}
    </main>`;
}

function megabytes(bytes) {
  return `${(bytes / 1048576).toLocaleString("de-DE", { maximumFractionDigits: 1 })} MB`;
}

async function page() {
  let info;
  try {
    info = await api("/app/version");
  } catch (error) {
    shell(`<div class="empty reveal"><span class="serif">Gerade nicht verfügbar</span>${esc(error.message)}</div>`);
    return;
  }
  const isIos = /iPhone|iPad|iPod/.test(navigator.userAgent);
  shell(`
    <header class="reveal">
      <p class="eyebrow">Android-App</p>
      <h1 class="display">Schule für dein Handy.</h1>
    </header>
    <section class="card pad reveal" style="--i:1">
      <h2 class="guest-h">Version ${esc(info.versionName)}</h2>
      ${info.notes ? `<p style="margin:0 0 12px">${esc(info.notes)}</p>` : ""}
      <div class="btn-row">
        <a class="btn primary" href="${esc(info.url)}" download>Herunterladen (${megabytes(info.size)})</a>
      </div>
      ${isIos ? `<p class="field-help" style="margin-top:12px">Auf dem iPhone geht das nicht. Öffne dort die Web-App in Safari und lege sie auf den Home-Bildschirm.</p>` : ""}
    </section>
    <section class="card pad reveal" style="--i:2">
      <h2 class="guest-h">So installierst du sie</h2>
      <ol class="guest-list">
        <li>Lade die Datei herunter und öffne sie.</li>
        <li>Android fragt, ob dein Browser Apps installieren darf. Erlaube es einmal.</li>
        <li>Öffne die App und melde dich mit deinem Passwort oder Zugangscode an. Beides findest du auf deiner Freund-Seite.</li>
      </ol>
      <p class="field-help" style="margin-top:12px">Neue Versionen meldet die App selbst. Du musst nichts erneut herunterladen.</p>
    </section>`);
}

page();
