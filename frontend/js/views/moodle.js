import { api } from "../api.js";
import { daysBetween, errorState, esc, icon, passwordField, query, relativeDay, shortDate, skeleton, timeAgo, toast, wirePasswordToggles } from "../ui.js";

export const title = "Moodle";

const TABS = [["fristen", "Fristen"], ["kurse", "Kurse"]];

function size(bytes) {
  if (!bytes) return "";
  if (bytes < 1024 * 1024) return `${Math.max(1, Math.round(bytes / 1024))} KB`;
  return `${(bytes / 1024 / 1024).toFixed(bytes < 10 * 1024 * 1024 ? 1 : 0).replace(".", ",")} MB`;
}

const external = (url, label, cls = "btn ghost small") =>
  url ? `<a class="${cls}" href="${esc(url)}" target="_blank" rel="noopener noreferrer">${label}</a>` : "";

// ── Verbinden ────────────────────────────────────────────────────────

function connectView(status) {
  const again = status.needs_login;
  return `
    <header class="page-head reveal"><h1 class="page-title">Moodle</h1></header>
    <div class="card pad reveal mdl-connect">
      <p>${again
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

const MODULE_LABEL = { assign: "Aufgabe", quiz: "Test", forum: "Forum", choice: "Abstimmung", feedback: "Feedback", lesson: "Lektion", workshop: "Workshop", h5pactivity: "H5P" };

function deadlinesView(data) {
  const today = data.today;
  const items = data.deadlines;
  if (!items.length) {
    return `<div class="empty reveal"><span class="serif">Nichts offen</span>In Moodle ist gerade keine Abgabe fällig.</div>`;
  }
  const groups = new Map();
  for (const d of items) {
    const key = d.overdue || d.date < today ? "overdue" : d.date;
    if (!groups.has(key)) groups.set(key, []);
    groups.get(key).push(d);
  }
  const order = [...groups.keys()].sort((a, b) => (a === "overdue" ? -1 : b === "overdue" ? 1 : a.localeCompare(b)));
  return order.map((key, gi) => {
    const label = key === "overdue" ? "Überfällig" : `${relativeDay(key, today)}${daysBetween(today, key) > 1 ? ` · ${shortDate(key)}` : ""}`;
    const rows = groups.get(key).map((d) => `
      <li class="row">
        <span class="row-icon ${key === "overdue" ? "red" : daysBetween(today, d.date) <= 1 ? "yellow" : ""}">${icon(d.module === "quiz" ? "exam" : "notebook")}</span>
        <div class="row-main">
          <div class="row-title">${esc(d.name)}</div>
          <div class="row-sub"><a href="#/moodle${query({ course: d.course_id })}">${esc(d.course)}</a> · bis ${esc(d.time)} Uhr${MODULE_LABEL[d.module] ? ` · ${MODULE_LABEL[d.module]}` : ""}</div>
          ${d.action ? `<div class="row-text">${esc(d.action)}</div>` : ""}
        </div>
        ${external(d.url, "Öffnen")}
      </li>`).join("");
    return `<section class="section reveal" style="--i:${gi}"><h2 class="section-title">${esc(label)}<span class="aside">${groups.get(key).length}</span></h2><ul class="list">${rows}</ul></section>`;
  }).join("");
}

// ── Kurse ────────────────────────────────────────────────────────────

function pinButton(course, max) {
  const label = course.selected ? "Nicht mehr automatisch aktualisieren" : "Automatisch aktualisieren";
  return `<button type="button" class="icon-btn mdl-pin" data-pin="${course.id}" aria-pressed="${course.selected}" aria-label="${esc(label)}: ${esc(course.name)}" title="${esc(label)}">${icon("push-pin")}</button>`;
}

function courseRow(c, max) {
  const sub = c.selected
    ? `${c.files ? `${c.files} Dateien offline · ` : ""}geprüft ${esc(timeAgo(c.checked_at))}`
    : esc(c.short || "");
  return `
    <li class="row">
      <a class="row-main mdl-course-link" href="#/moodle${query({ course: c.id })}">
        <div class="row-title">${esc(c.name)}</div>
        <div class="row-sub">${sub}</div>
      </a>
      ${pinButton(c, max)}
    </li>`;
}

function coursesView(data) {
  const pinned = data.courses.filter((c) => c.selected);
  const rest = data.courses.filter((c) => !c.selected);
  if (!data.courses.length) {
    return `<div class="empty reveal"><span class="serif">Keine Kurse</span>Du bist in Moodle in keinem Kurs eingeschrieben.</div>`;
  }
  const max = data.status.max_selected;
  return `
    <section class="section reveal"><h2 class="section-title">Automatisch aktualisiert<span class="aside">${pinned.length} von ${max}</span></h2>
      ${pinned.length
        ? `<ul class="list">${pinned.map((c) => courseRow(c, max)).join("")}</ul>`
        : `<p class="muted">Tippe bei einem Kurs auf die Nadel. Die App lädt dann alle Dateien des Kurses auf den Server, prüft ihn alle paar Minuten und meldet neue Dateien.</p>`}
    </section>
    ${rest.length ? `<section class="section reveal"><h2 class="section-title">Weitere Kurse<span class="aside">${rest.length}</span></h2>
      <p class="muted">Werden erst beim Öffnen geladen.</p>
      <ul class="list">${rest.map((c) => courseRow(c, max)).join("")}</ul></section>` : ""}`;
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

// ── Ein Kurs ─────────────────────────────────────────────────────────

function fileRow(courseId, f) {
  const href = `/api/moodle/files/${courseId}/${f.id}`;
  const meta = [f.folder, size(f.size), f.mtime ? shortDate(f.mtime.slice(0, 10)) : ""].filter(Boolean).join(" · ");
  return `
    <li class="row mdl-file">
      <a class="row-main" href="${href}" target="_blank" rel="noopener">
        <div class="row-title">${esc(f.name)}</div>
        <div class="row-sub">${esc(meta)}${f.stored ? ' · <span class="tag green">offline</span>' : f.skip ? ` · <span class="tag">${esc(f.skip)}</span>` : ""}</div>
      </a>
      <a class="icon-btn" href="${href}?download=1" aria-label="${esc(f.name)} speichern" title="Speichern">${icon("download-simple")}</a>
    </li>`;
}

function moduleBlock(courseId, m) {
  if (m.type === "label") {
    return `<li class="row mdl-label"><div class="row-main"><div class="row-text">${esc(m.text).replace(/\n/g, "<br />")}</div></div></li>`;
  }
  if (m.files.length) {
    const head = m.files.length > 1 || m.type === "folder"
      ? `<li class="row mdl-module-head"><div class="row-main"><div class="row-title">${esc(m.name)}</div></div></li>`
      : "";
    return head + m.files.map((f) => fileRow(courseId, f)).join("");
  }
  const link = m.link || m.url;
  const label = MODULE_LABEL[m.type] || (m.type === "url" ? "Link" : m.type === "page" ? "Seite" : m.type === "resource" ? "Datei" : "");
  return `
    <li class="row">
      <span class="row-icon">${icon(m.type === "url" ? "link" : m.type === "quiz" ? "exam" : "notebook", "sm")}</span>
      <div class="row-main"><div class="row-title">${esc(m.name)}</div>${label ? `<div class="row-sub">${esc(label)}${m.link ? "" : " · in Moodle"}</div>` : ""}</div>
      ${external(link, "Öffnen")}
    </li>`;
}

function courseView(data) {
  const c = data.course;
  const sections = data.sections.map((s, i) => `
    <section class="section reveal" style="--i:${Math.min(i, 8)}">
      ${s.name ? `<h2 class="section-title">${esc(s.name)}</h2>` : ""}
      ${s.summary ? `<p class="muted">${esc(s.summary).replace(/\n/g, "<br />")}</p>` : ""}
      ${s.modules.length ? `<ul class="list">${s.modules.map((m) => moduleBlock(c.id, m)).join("")}</ul>` : ""}
    </section>`).join("");
  return `
    <div class="thread-nav"><a class="btn ghost small" href="#/moodle${query({ tab: "kurse" })}">${icon("arrow-left", "sm")}Kurse</a></div>
    <header class="page-head reveal">
      <h1 class="page-title mdl-course-title">${esc(c.name)}</h1>
      <span class="head-actions">
        <button class="btn small" data-action="refresh-course">${icon("arrows-clockwise", "sm")} Aktualisieren</button>
        ${pinButton(c)}
      </span>
    </header>
    <p class="muted reveal">${c.selected ? "Wird automatisch aktualisiert, Dateien sind offline gespeichert." : "Nicht ausgewählt: Dateien kommen beim Antippen direkt aus Moodle."} Stand ${esc(timeAgo(data.checked_at))}.</p>
    ${sections || `<div class="empty"><span class="serif">Leer</span>In diesem Kurs ist nichts sichtbar.</div>`}`;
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
  const courseId = /^\d+$/.test(params.course || "") ? params.course : null;
  main.innerHTML = skeleton(5);
  let data;
  try {
    data = await api("/moodle");
    if (courseId && data.status.connected && !data.status.needs_login) {
      data.detail = await api(`/moodle/courses/${courseId}`);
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
    main.innerHTML = `<header class="page-head reveal"><h1 class="page-title">Moodle</h1></header>
      <div class="empty reveal"><span class="serif">Nicht eingerichtet</span>Für diese App ist kein Moodle hinterlegt (MOODLE_URL in der .env).</div>`;
    return;
  }
  if (!status.connected || status.needs_login) {
    main.innerHTML = connectView(status);
    wireConnect(main, ctx);
    return;
  }

  if (data.detail) {
    main.innerHTML = courseView(data.detail);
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
    main.innerHTML = `
      <header class="page-head reveal">
        <h1 class="page-title">Moodle</h1>
        <button class="btn small" data-action="refresh">${icon("arrows-clockwise", "sm")} Aktualisieren</button>
      </header>
      <nav class="tabs reveal" aria-label="Ansicht">
        ${TABS.map(([key, label]) => `<a href="#/moodle${key === "fristen" ? "" : query({ tab: key })}" ${tab === key ? 'aria-current="page"' : ""}>${label}${key === "fristen" && data.deadlines.length ? ` <span class="aside">${data.deadlines.length}</span>` : ""}</a>`).join("")}
      </nav>
      <div id="list">${tab === "kurse" ? coursesView(data) : deadlinesView(data)}</div>
      ${tab === "kurse" ? footer(status) : ""}`;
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
