import { api } from "../api.js";
import { daysBetween, errorState, esc, icon, passwordField, query, relativeDay, skeleton, timeAgo, toast, wirePasswordToggles } from "../ui.js";

export const title = "Moodle";

const TABS = [["fristen", "Fristen"], ["kurse", "Kurse"]];
const MODULE_LABEL = {
  assign: "Aufgabe", quiz: "Test", forum: "Forum", choice: "Abstimmung", feedback: "Feedback", lesson: "Lektion",
  workshop: "Workshop", h5pactivity: "H5P", page: "Seite", url: "Link", data: "Datenbank", chat: "Chat", glossary: "Glossar",
};
const STATUS_LABEL = { new: "Noch nicht abgegeben", draft: "Entwurf, noch nicht abgegeben", submitted: "Abgegeben", reopened: "Wieder geöffnet" };

function size(bytes) {
  if (!bytes) return "";
  if (bytes < 1024 * 1024) return `${Math.max(1, Math.round(bytes / 1024))} KB`;
  return `${(bytes / 1024 / 1024).toFixed(bytes < 10 * 1024 * 1024 ? 1 : 0).replace(".", ",")} MB`;
}

const ddmm = (iso) => `${iso.slice(8, 10)}.${iso.slice(5, 7)}.`;

function dayLabel(iso, today) {
  const rel = relativeDay(iso, today);
  return /^\p{L}+$/u.test(rel) ? `${rel}, ${ddmm(iso)}` : rel; // "Mittwoch, 09.12." statt "Mittwoch · Mi 09.12."
}

function dueText(iso, today) {
  if (!iso) return "";
  return `${dayLabel(iso.slice(0, 10), today)} um ${iso.slice(11, 16)} Uhr`;
}

const host = (url) => {
  try {
    return new URL(url).hostname.replace(/^www\./, "");
  } catch {
    return "";
  }
};

const external = (url, label, cls = "btn ghost small") =>
  url ? `<a class="${cls}" href="${esc(url)}" target="_blank" rel="noopener noreferrer">${label}</a>` : "";

const assignHref = (course, cmid) => `#/moodle${query({ course, assign: cmid })}`;

// ── Verbinden ────────────────────────────────────────────────────────

function connectView(status) {
  return `
    <header class="page-head reveal"><h1 class="page-title">Moodle</h1></header>
    <div class="card pad reveal mdl-connect">
      <p>${status.needs_login
        ? "Die Moodle-Anmeldung ist abgelaufen. Bitte melde dich neu an."
        : "Verbinde dein Moodle-Konto. Danach siehst du hier deine Fristen, Kurse und Dateien."}</p>
      <form novalidate>
        <label class="field-label" for="mdl-user">Benutzername</label>
        <input class="input" id="mdl-user" name="username" autocomplete="username" autocapitalize="none" autocorrect="off" spellcheck="false" value="${esc(status.username || "")}" required />
        <label class="field-label" for="mdl-pw">Passwort</label>
        ${passwordField({ id: "mdl-pw", placeholder: "Moodle-Passwort" })}
        <p class="form-error" role="alert"></p>
        <button class="btn primary" type="submit">Verbinden</button>
      </form>
      <p class="muted">Die App speichert nur einen Zugangsschlüssel von Moodle, nicht dein Passwort. Du kannst die Verbindung jederzeit trennen.</p>
    </div>`;
}

function wireConnect(main, ctx) {
  wirePasswordToggles(main);
  const form = main.querySelector("form");
  const error = main.querySelector(".form-error");
  const button = form.querySelector("button[type=submit]");
  form.addEventListener("submit", async (event) => {
    event.preventDefault();
    const username = form.username.value.trim();
    const password = form.password.value;
    if (!username || !password) {
      error.textContent = "Bitte Benutzername und Passwort eingeben.";
      return;
    }
    button.disabled = true;
    button.textContent = "Verbinde …";
    error.textContent = "";
    try {
      await api("/moodle/connect", { method: "POST", body: { username, password } });
      toast("Moodle verbunden");
      ctx.rerender();
    } catch (err) {
      error.textContent = err.message;
      button.disabled = false;
      button.textContent = "Verbinden";
    }
  });
}

// ── Fristen ──────────────────────────────────────────────────────────

function deadlineRow(d, key, today) {
  const own = d.module === "assign" && d.cmid;
  const tone = key === "overdue" ? "red" : daysBetween(today, d.date) <= 1 ? "yellow" : "";
  const main = (action) => `
    <span class="row-icon ${tone}">${icon(d.module === "quiz" ? "exam" : "notebook")}</span>
    <div class="row-main">
      <div class="row-title">${esc(d.name)}</div>
      <div class="row-sub">${esc(d.course)} · bis ${esc(d.time)} Uhr${MODULE_LABEL[d.module] ? ` · ${MODULE_LABEL[d.module]}` : ""}</div>
      ${action}
    </div>`;
  if (own) {
    // Abgaben gehen in der App: die ganze Zeile öffnet die Aufgabe
    return `<li><a class="row mdl-link-row" href="${assignHref(d.course_id, d.cmid)}">${main(`<span class="btn small mdl-action">${esc(d.action || "Öffnen")}</span>`)}</a></li>`;
  }
  return `<li class="row">${main(external(d.url, "In Moodle öffnen", "btn ghost small mdl-action"))}</li>`;
}

function deadlinesView(data) {
  const today = data.today;
  if (!data.deadlines.length) {
    return `<div class="empty reveal"><span class="serif">Nichts offen</span>In Moodle ist gerade keine Abgabe fällig.</div>`;
  }
  const groups = new Map();
  for (const d of data.deadlines) {
    const key = d.overdue || d.date < today ? "overdue" : d.date;
    if (!groups.has(key)) groups.set(key, []);
    groups.get(key).push(d);
  }
  const order = [...groups.keys()].sort((a, b) => (a === "overdue" ? -1 : b === "overdue" ? 1 : a.localeCompare(b)));
  return order.map((key, gi) => {
    const label = key === "overdue" ? "Überfällig" : dayLabel(key, today);
    const rows = groups.get(key).map((d) => deadlineRow(d, key, today)).join("");
    return `<section class="section reveal" style="--i:${gi}"><h2 class="section-title">${esc(label)}</h2><ul class="list">${rows}</ul></section>`;
  }).join("");
}

// ── Kurse ────────────────────────────────────────────────────────────

function pinButton(course) {
  const label = course.selected ? "Nicht mehr automatisch aktualisieren" : "Automatisch aktualisieren";
  return `<button type="button" class="icon-btn mdl-pin" data-pin="${course.id}" aria-pressed="${course.selected}" aria-label="${esc(label)}: ${esc(course.name)}" title="${esc(label)}">${icon("push-pin")}</button>`;
}

function courseRow(c) {
  const sub = c.selected
    ? `${c.files ? `${c.files} Dateien offline · ` : ""}geprüft ${esc(timeAgo(c.checked_at))}`
    : esc(c.short || "");
  return `
    <li class="row">
      <a class="row-main mdl-course-link" href="#/moodle${query({ course: c.id })}">
        <div class="row-title">${esc(c.name)}</div>
        <div class="row-sub">${sub}</div>
      </a>
      ${pinButton(c)}
    </li>`;
}

function coursesView(data) {
  if (!data.courses.length) {
    return `<div class="empty reveal"><span class="serif">Keine Kurse</span>Du bist in Moodle in keinem Kurs eingeschrieben.</div>`;
  }
  const pinned = data.courses.filter((c) => c.selected);
  const rest = data.courses.filter((c) => !c.selected);
  return `
    <section class="section reveal"><h2 class="section-title">Automatisch aktualisiert<span class="aside">${pinned.length} von ${data.status.max_selected}</span></h2>
      ${pinned.length
        ? `<ul class="list">${pinned.map(courseRow).join("")}</ul>`
        : `<p class="muted">Tippe bei einem Kurs auf die Nadel. Die App lädt dann alle Dateien des Kurses auf den Server, prüft ihn alle paar Minuten und meldet neue Dateien.</p>`}
    </section>
    ${rest.length ? `<section class="section reveal"><h2 class="section-title">Weitere Kurse<span class="aside">${rest.length}</span></h2>
      <p class="muted">Werden erst beim Öffnen geladen.</p>
      <ul class="list">${rest.map(courseRow).join("")}</ul></section>` : ""}`;
}

function footer(status) {
  return `
    <section class="section mdl-foot">
      <p class="muted">${esc(status.user)}${status.site ? ` · ${esc(status.site)}` : ""}<br />
        Stand ${esc(timeAgo(status.last_success))}${status.last_error ? ` · Letzter Fehler: ${esc(status.last_error)}` : ""}<br />
        Offline gespeichert: ${size(status.mirror_bytes) || "nichts"}</p>
      <button type="button" class="btn ghost small" data-action="disconnect">Moodle trennen</button>
    </section>`;
}

// ── Inhalte ──────────────────────────────────────────────────────────

function fileRow(courseId, f) {
  const href = `/api/moodle/files/${courseId}/${f.id}`;
  const meta = [f.folder, size(f.size), f.mtime ? ddmm(f.mtime.slice(0, 10)) : ""].filter(Boolean).join(" · ");
  return `
    <li class="row mdl-file">
      <a class="row-main" href="${href}" target="_blank" rel="noopener">
        <div class="row-title">${esc(f.name)}</div>
        <div class="row-sub">${esc(meta)}${f.stored ? ' · <span class="tag green">offline</span>' : f.skip ? ` · <span class="tag">${esc(f.skip)}</span>` : ""}</div>
      </a>
      <a class="icon-btn" href="${href}?download=1" aria-label="${esc(f.name)} speichern" title="Speichern">${icon("download-simple")}</a>
    </li>`;
}

function linkRows(links) {
  return links.map((l) => `
    <li class="row mdl-file">
      <a class="row-main" href="${esc(l.url)}" target="_blank" rel="noopener noreferrer">
        <div class="row-title">${esc(l.label)}</div>
        <div class="row-sub">${icon("link", "sm")} ${esc(host(l.url))}</div>
      </a>
    </li>`).join("");
}

function textBlock(text, collapse) {
  if (!text) return "";
  const html = `<div class="mdl-text">${esc(text).replace(/\n/g, "<br />")}</div>`;
  return collapse && text.length > 280 ? `<details class="mdl-more"><summary>Text anzeigen</summary>${html}</details>` : html;
}

function moduleBlock(courseId, m) {
  if (m.type === "subsection") {
    return `
      <li class="mdl-sub">
        <details open>
          <summary>${esc(m.name)}</summary>
          ${m.text ? `<p class="muted">${esc(m.text)}</p>` : ""}
          <ul class="list">${(m.modules || []).map((x) => moduleBlock(courseId, x)).join("")}${linkRows(m.links || [])}</ul>
        </details>
      </li>`;
  }
  const files = m.files.map((f) => fileRow(courseId, f)).join("") + linkRows(m.links || []);
  if (m.type === "label" || m.type === "files") {
    return `${m.text ? `<li class="row mdl-label"><div class="row-main">${textBlock(m.text, false)}</div></li>` : ""}${files}`;
  }
  if (m.type === "assign") {
    const due = m.assign?.due;
    return `
      <li><a class="row mdl-link-row" href="${assignHref(courseId, m.id)}">
        <span class="row-icon">${icon("notebook", "sm")}</span>
        <div class="row-main"><div class="row-title">${esc(m.name)}</div>
          <div class="row-sub">Aufgabe${due ? ` · bis ${esc(ddmm(due.slice(0, 10)))} ${esc(due.slice(11, 16))} Uhr` : ""}</div></div>
        ${icon("caret-right", "sm")}
      </a></li>`;
  }
  if (m.type === "resource" && m.files.length === 1 && !m.text) {
    return files; // eine einzelne Datei: nur die Datei
  }
  const showHead = m.type !== "resource" || m.files.length > 1 || m.text;
  const label = MODULE_LABEL[m.type] || "";
  const open = m.link || (!m.text && !m.files.length && !(m.links || []).length ? m.url : "");
  const head = showHead ? `
    <li class="row ${m.files.length || (m.links || []).length ? "mdl-module-head" : ""}">
      <span class="row-icon">${icon(m.type === "url" ? "link" : m.type === "quiz" ? "exam" : m.type === "forum" ? "chat-circle-text" : "notebook", "sm")}</span>
      <div class="row-main">
        <div class="row-title">${esc(m.name)}</div>
        ${label || m.link ? `<div class="row-sub">${esc([label, host(m.link)].filter(Boolean).join(" · "))}${!m.link && open ? " · in Moodle" : ""}</div>` : ""}
        ${textBlock(m.text, true)}
      </div>
      ${external(open, m.link ? "Öffnen" : "In Moodle")}
    </li>` : "";
  return head + files;
}

function sectionsHtml(courseId, sections) {
  return sections.map((s, i) => `
    <section class="section reveal" style="--i:${Math.min(i, 8)}">
      ${s.name ? `<h2 class="section-title">${esc(s.name)}</h2>` : ""}
      ${s.summary ? `<div class="muted mdl-summary">${textBlock(s.summary, true)}</div>` : ""}
      <ul class="list">${s.modules.map((m) => moduleBlock(courseId, m)).join("")}${linkRows(s.links || [])}</ul>
    </section>`).join("");
}

function courseView(data) {
  const c = data.course;
  return `
    <div class="thread-nav"><a class="btn ghost small" href="#/moodle${query({ tab: "kurse" })}">${icon("arrow-left", "sm")}Kurse</a></div>
    <header class="page-head reveal">
      <h1 class="page-title mdl-course-title">${esc(c.name)}</h1>
      <span class="head-actions">
        <button class="btn small" data-action="refresh-course">${icon("arrows-clockwise", "sm")} Aktualisieren</button>
        ${pinButton(c)}
      </span>
    </header>
    <p class="muted reveal">${c.selected ? "Wird automatisch aktualisiert, Dateien sind offline gespeichert." : "Nicht ausgewählt: Dateien kommen beim Antippen direkt aus Moodle."} Stand ${esc(timeAgo(data.checked_at).replace(/\.?$/, "."))}</p>
    ${sectionsHtml(c.id, data.sections) || `<div class="empty"><span class="serif">Leer</span>In diesem Kurs ist nichts sichtbar.</div>`}`;
}

// ── Aufgabe und Abgabe ───────────────────────────────────────────────

function acceptAttr(types) {
  // Moodle-Gruppen wie "document" kennt der Browser nicht: dann keine Einschränkung im Dateidialog
  const list = types.split(/[\s,;]+/).filter((t) => t.startsWith("."));
  return list.length && list.length === types.split(/[\s,;]+/).filter(Boolean).length ? `accept="${esc(list.join(","))}"` : "";
}

function assignView(a, today) {
  const info = a.assign;
  const due = a.extension || info.due;
  const closed = !a.can_edit;
  const status = STATUS_LABEL[a.status] || a.status;
  const typesNote = info.types ? `Erlaubt: ${info.types.replace(/,/g, ", ")}` : "";
  const limits = [info.max_files ? `höchstens ${info.max_files} ${info.max_files === 1 ? "Datei" : "Dateien"}` : "", info.max_bytes ? `je ${size(info.max_bytes)}` : "", typesNote].filter(Boolean).join(" · ");
  const submitted = a.submitted_files.map((f) => `
    <li class="row mdl-file">
      ${closed ? "" : `<input type="checkbox" class="check" data-keep="${esc(f.id)}" checked aria-label="${esc(f.name)} in der Abgabe behalten" />`}
      <a class="row-main" href="/api/moodle/files/${a.course.id}/${f.id}" target="_blank" rel="noopener">
        <div class="row-title">${esc(f.name)}</div><div class="row-sub">${esc(size(f.size))}</div>
      </a>
    </li>`).join("");
  const form = closed || info.nosubmissions ? "" : `
    <section class="section reveal">
      <h2 class="section-title">${a.status === "submitted" ? "Abgabe ändern" : "Abgeben"}</h2>
      <form class="card pad mdl-submit" novalidate>
        ${info.file_enabled ? `
          <label class="field-label" for="mdl-files">Dateien hinzufügen</label>
          <input class="input" id="mdl-files" type="file" multiple ${acceptAttr(info.types)} />
          <p class="field-help">${esc(limits)}</p>` : ""}
        ${info.text_enabled ? `
          <label class="field-label" for="mdl-text">Text</label>
          <textarea class="input" id="mdl-text" rows="6">${esc(a.submitted_text)}</textarea>` : ""}
        ${info.statement ? `<label class="mdl-statement"><input type="checkbox" id="mdl-accept" /> <span>${esc(info.statement)}</span></label>` : ""}
        <p class="form-error" role="alert"></p>
        <button class="btn primary" type="submit">${info.drafts ? "Abgeben" : "Speichern und abgeben"}</button>
        ${info.drafts ? '<button class="btn ghost small" type="button" data-action="save-draft">Nur als Entwurf speichern</button>' : ""}
      </form>
    </section>`;
  return `
    <div class="thread-nav"><a class="btn ghost small" href="#/moodle${query({ course: a.course.id })}">${icon("arrow-left", "sm")}${esc(a.course.name)}</a></div>
    <header class="page-head reveal"><h1 class="page-title mdl-course-title">${esc(a.name)}</h1></header>
    <div class="bento reveal">
      <div class="tile"><span class="tile-label">Fällig</span><span class="tile-value mdl-tile">${due ? esc(dueText(due, today)) : "ohne Frist"}</span>${a.extension ? '<span class="tile-note">verlängert</span>' : info.cutoff ? `<span class="tile-note">Letzte Abgabe ${esc(dueText(info.cutoff, today))}</span>` : ""}</div>
      <div class="tile"><span class="tile-label">Status</span><span class="tile-value mdl-tile">${esc(status)}</span><span class="tile-note">${a.modified ? `zuletzt ${esc(dueText(a.modified, today))}` : ""}${a.grade ? ` · Bewertung: ${esc(a.grade)}` : ""}</span></div>
    </div>
    ${a.text || a.files.length || a.links.length ? `<section class="section reveal"><h2 class="section-title">Aufgabe</h2>
      ${textBlock(a.text, false)}
      ${a.files.length || a.links.length ? `<ul class="list">${a.files.map((f) => fileRow(a.course.id, f)).join("")}${linkRows(a.links)}</ul>` : ""}</section>` : ""}
    ${a.feedback ? `<section class="section reveal"><h2 class="section-title">Feedback</h2>${textBlock(a.feedback, false)}</section>` : ""}
    ${submitted ? `<section class="section reveal"><h2 class="section-title">Deine Abgabe</h2>
      ${closed ? "" : '<p class="muted">Haken weg: die Datei wird beim nächsten Abgeben entfernt.</p>'}
      <ul class="list">${submitted}</ul></section>` : ""}
    ${a.submitted_text && closed ? `<section class="section reveal"><h2 class="section-title">Dein Text</h2>${textBlock(a.submitted_text, false)}</section>` : ""}
    ${closed ? `<p class="muted reveal">Die Abgabe lässt sich nicht mehr ändern.</p>` : form}
    ${external(a.url, "In Moodle öffnen")}`;
}

function wireAssign(main, a, ctx) {
  const form = main.querySelector(".mdl-submit");
  if (!form) return;
  const error = form.querySelector(".form-error");
  const info = a.assign;
  const send = async (final) => {
    const input = form.querySelector("#mdl-files");
    const files = input ? [...input.files] : [];
    const keep = [...main.querySelectorAll("[data-keep]")].filter((box) => box.checked).map((box) => box.dataset.keep);
    const textField = form.querySelector("#mdl-text");
    const text = textField ? textField.value : null;
    error.textContent = "";
    if (info.max_files && files.length + keep.length > info.max_files) {
      error.textContent = `Höchstens ${info.max_files} ${info.max_files === 1 ? "Datei" : "Dateien"} erlaubt.`;
      return;
    }
    if (info.max_bytes && files.some((f) => f.size > info.max_bytes)) {
      error.textContent = `Eine Datei ist größer als ${size(info.max_bytes)}.`;
      return;
    }
    if (!files.length && !keep.length && !(text && text.trim())) {
      error.textContent = info.file_enabled ? "Bitte mindestens eine Datei auswählen." : "Bitte einen Text eingeben.";
      return;
    }
    if (form.querySelector("#mdl-accept") && !form.querySelector("#mdl-accept").checked && final) {
      error.textContent = "Bitte die Erklärung bestätigen.";
      return;
    }
    const names = [...a.submitted_files.filter((f) => keep.includes(f.id)).map((f) => f.name), ...files.map((f) => f.name)];
    const removed = a.submitted_files.filter((f) => !keep.includes(f.id)).map((f) => f.name);
    const question = [
      `${final ? "Jetzt abgeben" : "Als Entwurf speichern"}: „${a.name}“?`,
      names.length ? `\nDateien:\n${names.map((n) => `• ${n}`).join("\n")}` : "",
      removed.length ? `\nWird entfernt:\n${removed.map((n) => `• ${n}`).join("\n")}` : "",
    ].join("");
    if (!confirm(question)) return;
    const buttons = form.querySelectorAll("button");
    buttons.forEach((b) => { b.disabled = true; });
    const primary = form.querySelector("button[type=submit]");
    const label = primary.textContent;
    try {
      let draft = 0;
      for (const [index, file] of files.entries()) {
        primary.textContent = `Lade hoch ${index + 1}/${files.length} …`;
        const response = await fetch(`/api/moodle/assign/${a.course.id}/${a.cmid}/upload${query({ name: file.name, draft })}`, {
          method: "POST", credentials: "same-origin", body: file,
        });
        const body = await response.json().catch(() => ({}));
        if (!response.ok) {
          const tooBig = response.status === 413 ? `${file.name} ist zu groß zum Hochladen.` : "";
          throw new Error(body.detail || tooBig || `Hochladen fehlgeschlagen (${response.status})`);
        }
        draft = body.draft;
      }
      primary.textContent = "Gebe ab …";
      await api(`/moodle/assign/${a.course.id}/${a.cmid}/submit`, {
        method: "POST",
        body: { draft, keep, text, final, accept: Boolean(form.querySelector("#mdl-accept")?.checked) },
      });
      toast(final ? "Abgegeben" : "Entwurf gespeichert");
      ctx.rerender();
    } catch (err) {
      error.textContent = err.message;
      primary.textContent = label;
      buttons.forEach((b) => { b.disabled = false; });
    }
  };
  form.addEventListener("submit", (event) => {
    event.preventDefault();
    send(true);
  });
  form.querySelector("[data-action=save-draft]")?.addEventListener("click", () => send(false));
}

// ── Seite ────────────────────────────────────────────────────────────

async function togglePin(button, ctx) {
  const selected = button.getAttribute("aria-pressed") !== "true";
  button.disabled = true;
  if (selected) toast("Kurs wird geladen …");
  try {
    await api(`/moodle/courses/${button.dataset.pin}`, { method: "PUT", body: { selected } });
    toast(selected ? "Wird jetzt automatisch aktualisiert" : "Offline-Dateien entfernt");
  } catch (error) {
    toast(error.message, "error");
  }
  ctx.rerender();
}

export async function render(main, params, ctx) {
  const show = (html) => {
    main.innerHTML = `<div class="mdl-view">${html}</div>`;
  };
  const courseId = /^\d+$/.test(params.course || "") ? params.course : null;
  const cmid = courseId && /^\d+$/.test(params.assign || "") ? params.assign : null;
  main.innerHTML = skeleton(5);
  let data;
  try {
    data = await api("/moodle");
    if (courseId && data.status.connected && !data.status.needs_login) {
      if (cmid) data.assign = await api(`/moodle/assign/${courseId}/${cmid}`);
      else data.detail = await api(`/moodle/courses/${courseId}`);
    }
  } catch (error) {
    if (!ctx.isCurrent()) return;
    main.innerHTML = errorState(error);
    main.querySelector("[data-action=retry]")?.addEventListener("click", () => ctx.rerender());
    return;
  }
  if (!ctx.isCurrent()) return;

  const status = data.status;
  if (!status.available) {
    show(`<header class="page-head reveal"><h1 class="page-title">Moodle</h1></header>
      <div class="empty reveal"><span class="serif">Nicht eingerichtet</span>Für diese App ist kein Moodle hinterlegt (MOODLE_URL in der .env).</div>`);
    return;
  }
  if (!status.connected || status.needs_login) {
    show(connectView(status));
    wireConnect(main, ctx);
    return;
  }

  if (data.assign) {
    show(assignView(data.assign, data.today));
    wireAssign(main, data.assign, ctx);
    return;
  }
  if (data.detail) {
    show(courseView(data.detail));
    main.querySelector("[data-action=refresh-course]")?.addEventListener("click", async (event) => {
      const button = event.currentTarget;
      button.disabled = true;
      try {
        await api(`/moodle/courses/${courseId}?refresh=1`);
        if (!ctx.isCurrent()) return;
        toast("Kurs aktualisiert");
        ctx.rerender();
      } catch (error) {
        toast(error.message, "error");
        button.disabled = false;
      }
    });
  } else {
    const tab = TABS.some(([key]) => key === params.tab) ? params.tab : "fristen";
    const count = (key) => (key === "fristen" && data.deadlines.length ? `<span class="tab-count">${data.deadlines.length}</span>` : "");
    show(`
      <header class="page-head reveal">
        <h1 class="page-title">Moodle</h1>
        <button class="btn small" data-action="refresh">${icon("arrows-clockwise", "sm")} Aktualisieren</button>
      </header>
      <nav class="tabs reveal" aria-label="Ansicht">
        ${TABS.map(([key, label]) => `<a href="#/moodle${key === "fristen" ? "" : query({ tab: key })}" ${tab === key ? 'aria-current="page"' : ""}>${label}${count(key)}</a>`).join("")}
      </nav>
      <div id="list">${tab === "kurse" ? coursesView(data) : deadlinesView(data)}</div>
      ${tab === "kurse" ? footer(status) : ""}`);
    main.querySelector("[data-action=refresh]")?.addEventListener("click", async (event) => {
      event.currentTarget.disabled = true;
      try {
        await api("/moodle/refresh", { method: "POST" });
        toast("Moodle aktualisiert");
      } catch (error) {
        toast(error.message, "error");
      }
      ctx.rerender();
    });
    main.querySelector("[data-action=disconnect]")?.addEventListener("click", async () => {
      if (!confirm("Moodle trennen? Die Auswahl und alle offline gespeicherten Dateien werden gelöscht.")) return;
      try {
        await api("/moodle/disconnect", { method: "POST" });
        toast("Moodle getrennt");
      } catch (error) {
        toast(error.message, "error");
      }
      ctx.rerender();
    });
  }
  main.querySelectorAll("[data-pin]").forEach((button) => button.addEventListener("click", () => togglePin(button, ctx)));
}
