import { api } from "../api.js";
import { openSheet } from "../sheet.js";
import { addDays, daysBetween, errorState, esc, icon, inDays, isNoLessonPlaceholder, longDate, plural, query, relativeDay, shortDate, skeleton, timeAgo, toast } from "../ui.js";

export const title = "Aufgaben";

const TABS = ["hausaufgaben", "klausuren", "beurlaubung", "fehlzeiten", "eva"];
const EXAM_TYPES = ["Klausur", "Test", "Klassenarbeit"];

function readPref(key, fallback) {
  try {
    const value = localStorage.getItem(key);
    return value === null ? fallback : value === "1";
  } catch {
    return fallback;
  }
}

function writePref(key, value) {
  try {
    localStorage.setItem(key, value ? "1" : "0");
  } catch {
    // Privater Modus: Einstellung gilt nur für diese Sitzung.
  }
}

let evaPeriod = null; // gewähltes Halbjahr im EVA-Reiter, null = laufendes Halbjahr
let olderOpen = false; // bleibt aufgeklappt, wenn die Ansicht neu gezeichnet wird (z. B. "Erledigte ausblenden")

function homeworkView(data, hideDone) {
  const today = data.today;
  const items = data.items.filter((h) => h.due >= addDays(today, -14));
  const visible = items.filter((h) => !(hideDone && h.done));
  if (!visible.length) {
    return `<div class="empty reveal"><span class="serif">Nichts zu tun</span>${hideDone && items.length ? "Alles erledigt." : "Keine Hausaufgaben eingetragen."}</div>`;
  }
  const groups = new Map();
  for (const h of visible) {
    const key = h.due < today ? "older" : h.due;
    if (!groups.has(key)) groups.set(key, []);
    groups.get(key).push(h);
  }
  const order = [...groups.keys()].sort((a, b) => (a === "older" ? 1 : b === "older" ? -1 : a.localeCompare(b)));
  return order.map((key, gi) => {
    const label = key === "older" ? "Frühere" : `${relativeDay(key, today)}${daysBetween(today, key) > 1 ? ` · ${shortDate(key)}` : ""}`;
    const rows = groups.get(key).map((h) => `
      <li class="row ${h.done ? "is-done" : ""}">
        <input type="checkbox" class="check" data-hw="${esc(h.id)}" ${h.done ? "checked" : ""} aria-label="${esc(h.subject)} erledigt" />
        <div class="row-main">
          <div class="row-title">${esc(h.subject)}</div>
          <div class="row-text">${esc(h.text)}</div>
          <div class="row-sub">${h.manual ? '<span class="own-tag">selbst eingetragen</span> ' : ""}aufgegeben ${esc(shortDate(h.assigned || h.due))}${h.teacher ? ` · ${esc(h.teacher)}` : ""}${h.due_estimated ? " · Fälligkeit geschätzt" : ""}${h.eva ? ' · <span class="tag violet">EVA</span>' : ""}</div>
        </div>
        ${h.manual ? `<button class="btn ghost small" data-edit-hw="${esc(h.id)}">Bearbeiten</button>` : ""}
      </li>`).join("");
    const count = groups.get(key).length;
    // Die Älteren sind meist erledigt oder vorbei: eingeklappt, damit die offenen Aufgaben oben bleiben
    if (key === "older") {
      return `
        <details class="group section reveal" style="--i:${gi}" data-older ${olderOpen ? "open" : ""}>
          <summary>${esc(label)}<span class="group-meta"><span>${count}</span>${icon("caret-right", "sm")}</span></summary>
          <div class="group-body"><ul class="list">${rows}</ul></div>
        </details>`;
    }
    return `<section class="section reveal" style="--i:${gi}"><h2 class="section-title">${esc(label)}<span class="aside">${count}</span></h2><ul class="list">${rows}</ul></section>`;
  }).join("");
}

function examTime(e) {
  if (e.hour) return `${e.hour}. Stunde`;
  if (e.start && e.end) return `${e.start}–${e.end} Uhr`;
  return e.start ? `${e.start} Uhr` : "";
}

function examsView(data) {
  const today = data.today;
  const upcoming = data.items.filter((e) => e.date >= today);
  const past = data.items.filter((e) => e.date < today).reverse().slice(0, 8);
  if (!upcoming.length && !past.length) {
    return `<div class="empty reveal"><span class="serif">Keine Arbeiten</span>Noch nichts eingetragen.</div>`;
  }
  const edit = (e) => (e.manual
    ? `<div class="exam-actions"><span class="own-tag">selbst eingetragen</span> <button class="btn ghost small" data-edit-exam="${esc(e.id)}">Bearbeiten</button></div>`
    : "");
  const card = (e, i) => {
    const days = daysBetween(today, e.date);
    const placeholder = isNoLessonPlaceholder(e) && examTime(e);
    // Platzhalter "kein Unterricht": die Zeit steht groß, das Datum klein
    const when = (placeholder ? [longDate(e.date)] : [longDate(e.date), examTime(e)]).filter(Boolean).join(", ");
    return `
      <li class="exam ${days <= 3 ? "soon" : ""} reveal" style="--i:${i}">
        <div class="exam-count" aria-hidden="true"><span class="n">${days}</span><span class="u">${days === 1 ? "Tag" : "Tage"}</span></div>
        <div>
          <div class="exam-subject">${esc(placeholder ? examTime(e) : e.subject)}</div>
          <div class="row-sub"><span class="tag ${days <= 3 ? "red" : ""}">${esc(e.type)}</span> ${esc(when)}</div>
          ${e.comment ? `<div class="row-text">${esc(e.comment)}</div>` : ""}
          <span class="visually-hidden">${esc(inDays(e.date, today))}</span>
          ${edit(e)}
        </div>
      </li>`;
  };
  const pastRows = past.map((e) => `
    <li class="row"><span class="row-icon">${icon("check", "sm")}</span>
      <div class="row-main"><div class="row-title">${esc(isNoLessonPlaceholder(e) && examTime(e) ? examTime(e) : e.subject)}</div><div class="row-sub">${esc(e.type)} · ${esc(shortDate(e.date))}</div></div>
      ${e.manual ? `<button class="btn ghost small" data-edit-exam="${esc(e.id)}">Bearbeiten</button>` : ""}</li>`).join("");
  return `
    ${upcoming.length ? `<ul class="list">${upcoming.map(card).join("")}</ul>` : `<div class="empty"><span class="serif">Nichts in Sicht</span>Keine kommenden Arbeiten.</div>`}
    ${past.length ? `<section class="section"><h2 class="section-title">Zuletzt geschrieben</h2><ul class="list">${pastRows}</ul></section>` : ""}`;
}

// ── Beurlaubungen ────────────────────────────────────────────────────

function hoursText(l) {
  if (!l.hour_from) return "";
  return l.hour_to && l.hour_to !== l.hour_from ? `${l.hour_from}.–${l.hour_to}. Stunde` : `${l.hour_from}. Stunde`;
}

function leaveDates(l) {
  return l.from === l.to ? longDate(l.from) : `${shortDate(l.from)} bis ${shortDate(l.to)}`;
}

function leavesView(data) {
  const today = data.today;
  const sorted = [...data.leaves].sort((a, b) => a.from.localeCompare(b.from));
  const upcoming = sorted.filter((l) => l.to >= today);
  const past = sorted.filter((l) => l.to < today).reverse().slice(0, 8);
  if (!upcoming.length && !past.length) {
    return `<div class="empty reveal"><span class="serif">Keine Beurlaubungen</span>Trage ein, wenn die Schule dich freistellt. Dann gibt es an diesen Tagen kein Briefing.</div>`;
  }
  const row = (l, i) => `
    <li class="row reveal" style="--i:${i}">
      <span class="row-icon blue">${icon("door-open")}</span>
      <div class="row-main">
        <div class="row-title">${esc(leaveDates(l))}</div>
        <div class="row-sub">${esc([hoursText(l) || "ganztägig", l.reason].filter(Boolean).join(" · "))}</div>
      </div>
      <span class="row-aside">${l.to < today ? "" : l.from > today ? esc(inDays(l.from, today)) : "läuft"}</span>
      <button class="btn ghost small" data-edit-leave="${esc(l.id)}">Bearbeiten</button>
    </li>`;
  return `
    ${upcoming.length ? `<ul class="list">${upcoming.map(row).join("")}</ul>` : `<div class="empty"><span class="serif">Nichts geplant</span>Keine kommende Beurlaubung.</div>`}
    ${past.length ? `<section class="section"><h2 class="section-title">Vergangene</h2><ul class="list">${past.map(row).join("")}</ul></section>` : ""}`;
}

// ── Fehlzeiten aus dem Klassenbuch ───────────────────────────────────

function markTag(mark) {
  return `<span class="tag ${mark === "Unentschuldigt" ? "red" : mark === "Verspätung" ? "" : "green"}">${esc(mark)}</span>`;
}

function absenceRow(a, i) {
  return `
    <li class="row reveal" style="--i:${i}">
      <span class="row-icon ${a.unexcused ? "red" : a.late ? "" : "green"}">${icon(a.unexcused ? "warning-circle" : a.late ? "clock-counter-clockwise" : "check")}</span>
      <div class="row-main">
        <div class="row-title">${esc(shortDate(a.date))}<span class="fz-span">${esc(a.span)}</span></div>
        <div class="row-sub">${esc(a.info.join(" · "))}</div>
        <div class="fz-tags">${a.marks.map(markTag).join("")}</div>
      </div>
    </li>`;
}

function absencesView(data, onlyUnexcused) {
  if (!data.available) {
    const text = data.reason === "disabled"
      ? "Deine Schule gibt die Fehlzeiten nicht frei."
      : data.reason === "error"
        ? `Abruf fehlgeschlagen (${esc(data.error)}). Die App versucht es später erneut.`
        : "Werden beim nächsten Abruf geladen, das dauert wenige Minuten.";
    return `<div class="empty reveal"><span class="serif">Keine Fehlzeiten</span>${text}</div>`;
  }
  const totals = data.totals;
  const open = data.items.filter((a) => a.unexcused);
  const late = data.items.filter((a) => a.late && !a.unexcused);
  const done = data.items.filter((a) => !a.unexcused && !a.late);
  const parts = [];
  parts.push(`
    <div class="bento reveal">
      <div class="tile">
        <span class="tile-label">Fehlstunden</span>
        <span class="tile-value">${totals.absent}</span>
        <span class="tile-note">${totals.total ? `von ${totals.total} Stunden` : "dieses Schuljahr"}</span>
      </div>
      <div class="tile">
        <span class="tile-label">Unentschuldigt</span>
        <span class="tile-value">${totals.unexcused}</span>
        <span class="tile-note">${data.has_list ? `${plural(data.unexcused_entries, "Eintrag", "Einträge")} offen` : "Stunden"}</span>
      </div>
    </div>`);
  if (!data.has_list) {
    parts.push(`<p class="muted reveal">Deine Schule gibt nur die Statistik frei, keine Einzelliste.</p>`);
  } else if (open.length) {
    parts.push(`<section class="section"><h2 class="section-title">Noch nicht entschuldigt<span class="aside">${open.length}</span></h2>
      <ul class="list">${open.map(absenceRow).join("")}</ul></section>`);
  } else {
    parts.push(`<div class="notice green reveal">${icon("check")}<p>Alle Fehlzeiten sind entschuldigt.</p></div>`);
  }
  if (!onlyUnexcused && late.length) {
    parts.push(`<section class="section"><h2 class="section-title">Verspätungen<span class="aside">${late.length}</span></h2>
      <p class="muted">Unter 45 Minuten. Eine Verspätung lässt sich nicht entschuldigen.</p>
      <ul class="list">${late.map(absenceRow).join("")}</ul></section>`);
  }
  if (!onlyUnexcused && done.length) {
    parts.push(`<section class="section"><h2 class="section-title">Entschuldigt<span class="aside">${done.length}</span></h2>
      <ul class="list">${done.map(absenceRow).join("")}</ul></section>`);
  }
  if (data.by_subject.length) {
    parts.push(`
      <details class="card fz-subjects">
        <summary>Fehlstunden nach Fach</summary>
        <div class="fz-table"><table class="data-table"><thead><tr><th>Fach</th><th class="num">Fehlstunden</th><th class="num">unentschuldigt</th></tr></thead>
          <tbody>${data.by_subject.map((s) => `<tr><td>${esc(s.subject)}</td><td class="num">${s.absent} von ${s.total}</td><td class="num">${s.unexcused}</td></tr>`).join("")}</tbody></table></div>
      </details>`);
  }
  parts.push(`<p class="muted">Stand ${esc(timeAgo(data.fetched_at))}, laut Klassenbuch.</p>`);
  return `<div class="fz">${parts.join("")}</div>`;
}

// ── EVA-Zähler ───────────────────────────────────────────────────────

const num = (value) => String(value).replace(".", ",");
const monthName = (key) => new Date(`${key}-15T12:00:00`).toLocaleDateString("de-DE", { month: "short" });

function evaBar(label, eva, percent, max) {
  const width = max ? Math.max(eva ? 3 : 0, Math.round((100 * eva) / max)) : 0;
  return `
    <li class="eva-row">
      <span class="eva-label">${esc(label)}</span>
      <span class="eva-bar" aria-hidden="true"><span style="width:${width}%"></span></span>
      <span class="eva-num">${eva} Std · ${num(percent)} %</span>
    </li>`;
}

function compareSection(compare) {
  if (!compare.enabled) {
    return `<section class="section reveal"><h2 class="section-title">Vergleich</h2>
      <p class="muted">Du kannst deine EVA-Zahlen mit anderen vergleichen. Dafür siehst du die Zahlen der anderen, die mitmachen, und sie sehen deinen Namen und deine Zahlen. Das ist freiwillig, du kannst jederzeit aufhören.</p>
      <button class="btn small" data-action="eva-compare" data-enabled="1">Mit anderen vergleichen</button></section>`;
  }
  const max = Math.max(1, ...compare.items.map((i) => i.eva_percent));
  const rows = compare.items.map((i) => `
    <li class="eva-row">
      <span class="eva-label">${esc(i.name)}${i.me ? " (du)" : ""}</span>
      <span class="eva-bar" aria-hidden="true"><span style="width:${Math.max(i.eva_hours ? 3 : 0, Math.round((100 * i.eva_percent) / max))}%"></span></span>
      <span class="eva-num">${num(i.eva_percent)} % · ${i.eva_hours} Std · Ø ${num(i.avg_per_week)}/Woche</span>
    </li>`).join("");
  return `<section class="section reveal"><h2 class="section-title">Vergleich<span class="aside">${compare.items.length}</span></h2>
    <p class="muted">Nur das laufende Halbjahr, sortiert nach Anteil der EVA. Jeder wird ab seinem eigenen Start gezählt, vor dem Start der Zählung teils hochgerechnet. Der Vergleich ist deshalb nur ungefähr.</p>
    <ul class="eva-list">${rows}</ul>
    <button class="btn ghost small" data-action="eva-compare" data-enabled="0">Nicht mehr mitmachen</button></section>`;
}

function evaView(data) {
  const t = data.totals;
  if (!t.eva_hours) {
    return `<div class="empty reveal"><span class="serif">Noch keine EVA</span>Seit ${esc(shortDate(data.since))} gab es keine EVA-Stunde.${data.upcoming_eva ? ` Geplant: ${plural(data.upcoming_eva, "Stunde", "Stunden")}.` : ""}</div>${compareSection(data.compare)}`;
  }
  const subjectMax = Math.max(...data.by_subject.map((s) => s.eva));
  const dayMax = Math.max(...data.by_weekday.map((d) => d.eva));
  const monthMax = Math.max(...data.by_month.map((m) => m.eva));
  return `
    <div class="eva">
      <div class="bento reveal">
        <div class="tile"><span class="tile-label">EVA-Stunden</span><span class="tile-value">${t.eva_hours}</span><span class="tile-note">seit ${esc(shortDate(data.since))}</span></div>
        <div class="tile"><span class="tile-label">Anteil am Unterricht</span><span class="tile-value">${num(t.eva_percent)} %</span><span class="tile-note">von ${t.planned_hours} Stunden${data.estimated_until ? " (teils hochgerechnet)" : ""}</span></div>
        <div class="tile"><span class="tile-label">Ø pro Woche</span><span class="tile-value">${num(t.avg_per_week)}</span><span class="tile-note">in ${plural(t.weeks, "Woche", "Wochen")} mit Unterricht</span></div>
        <div class="tile"><span class="tile-label">Tage mit EVA</span><span class="tile-value">${t.eva_days}</span><span class="tile-note">von ${t.school_days} Schultagen · Ø ${num(t.avg_per_eva_day)} Std pro EVA-Tag</span></div>
      </div>
      <section class="section reveal"><h2 class="section-title">Nach Fach<span class="aside">${data.by_subject.length}</span></h2>
        <p class="muted">Prozent: Anteil der EVA an allen Stunden des Fachs.${data.estimated_until ? ` Die übrigen Stunden vor dem ${esc(shortDate(data.estimated_until))} sind aus deinem aktuellen Stundenplan hochgerechnet, weil Schulmanager alte Wochen nicht mehr liefert.` : ""}</p>
        <ul class="eva-list">${data.by_subject.map((s) => evaBar(s.subject, s.eva, s.percent_of_subject, subjectMax)).join("")}</ul>
      </section>
      <section class="section reveal"><h2 class="section-title">Nach Wochentag</h2>
        <ul class="eva-list">${data.by_weekday.map((d) => evaBar(d.label, d.eva, d.percent, dayMax)).join("")}</ul>
      </section>
      <section class="section reveal"><h2 class="section-title">Nach Monat</h2>
        <ul class="eva-list">${data.by_month.map((m) => evaBar(monthName(m.month), m.eva, m.percent, monthMax)).join("")}</ul>
      </section>
      ${compareSection(data.compare)}
      ${data.upcoming_eva ? `<p class="muted">Dazu geplant: ${plural(data.upcoming_eva, "EVA-Stunde", "EVA-Stunden")}.</p>` : ""}
    </div>`;
}

// ── Eingabe ──────────────────────────────────────────────────────────

async function loadOwn() {
  try {
    return await api("/own");
  } catch (error) {
    toast(error.message, "error");
    return null;
  }
}

function addMinutes(hhmm, minutes) {
  const [h, m] = hhmm.split(":").map(Number);
  const total = h * 60 + m + minutes;
  if (total >= 24 * 60) return "";
  return `${String(Math.floor(total / 60)).padStart(2, "0")}:${String(total % 60).padStart(2, "0")}`;
}

export async function editHomework(existingId, ctx) {
  const own = await loadOwn();
  if (!own) return;
  const existing = existingId ? own.homework.find((h) => h.id === existingId) : null;
  openSheet({
    title: existing ? "Hausaufgabe bearbeiten" : "Hausaufgabe eintragen",
    fields: [
      { name: "subject", label: "Fach", required: true, list: own.subjects, maxlength: 60, placeholder: "z. B. Mathematik" },
      { name: "text", label: "Aufgabe", required: true, maxlength: 500, placeholder: "z. B. Seite 42, Nr. 3" },
      { name: "due", label: "Fällig am (optional)", type: "date", help: "Leer lassen: fällig in der nächsten Stunde des Fachs." },
    ],
    values: existing || { assigned: own.today },
    submitLabel: existing ? "Speichern" : "Eintragen",
    onSubmit: async (values) => {
      const body = { ...values, assigned: existing?.assigned || own.today };
      await api(existing ? `/own/homework/${existing.id}` : "/own/homework", { method: existing ? "PUT" : "POST", body });
      toast(existing ? "Hausaufgabe gespeichert" : "Hausaufgabe eingetragen");
      ctx.rerender();
    },
    onDelete: existing
      ? async () => {
        await api(`/own/homework/${existing.id}`, { method: "DELETE" });
        toast("Hausaufgabe gelöscht");
        ctx.rerender();
      }
      : undefined,
  });
}

export async function editExam(existing, ctx) {
  const own = await loadOwn();
  if (!own) return;
  let endTouched = Boolean(existing);
  openSheet({
    title: existing ? "Klausur bearbeiten" : "Klausur eintragen",
    fields: [
      { name: "subject", label: "Fach", required: true, list: own.subjects, maxlength: 60, placeholder: "z. B. Mathematik" },
      { name: "date", label: "Datum", type: "date", required: true },
      { name: "start", label: "Von", type: "time", required: true, half: true },
      { name: "end", label: "Bis", type: "time", required: true, half: true },
      { name: "type", label: "Art", list: EXAM_TYPES, maxlength: 30 },
      { name: "comment", label: "Notiz (optional)", maxlength: 200, placeholder: "z. B. Raum" },
    ],
    values: existing || { date: own.today, type: "Klausur" },
    submitLabel: existing ? "Speichern" : "Eintragen",
    onChange: ({ name, values, set }) => {
      if (name === "end") endTouched = true;
      // Klausuren dauern meist zwei Stunden: das Ende vorschlagen, solange man es nicht selbst ändert
      if (name === "start" && !endTouched && values.start) set("end", addMinutes(values.start, 90));
    },
    onSubmit: async (values) => {
      await api(existing ? `/own/exams/${existing.id}` : "/own/exams", { method: existing ? "PUT" : "POST", body: values });
      toast(existing ? "Klausur gespeichert" : "Klausur eingetragen");
      ctx.rerender();
    },
    onDelete: existing
      ? async () => {
        await api(`/own/exams/${existing.id}`, { method: "DELETE" });
        toast("Klausur gelöscht");
        ctx.rerender();
      }
      : undefined,
  });
}

export async function editLeave(existing, ctx) {
  const own = await loadOwn();
  if (!own) return;
  const singleDay = (v) => !v.to || v.to === v.from;
  openSheet({
    title: existing ? "Beurlaubung bearbeiten" : "Beurlaubung eintragen",
    fields: [
      { name: "from", label: "Von", type: "date", required: true, half: true },
      { name: "to", label: "Bis", type: "date", half: true, help: "Leer lassen für einen einzelnen Tag" },
      {
        name: "hour_from", label: "Ab", type: "select", half: true, visible: singleDay,
        options: [["", "Ganzer Tag"], ...own.hours.map((h) => [h.hour, `${h.hour}. Stunde`])],
      },
      {
        name: "hour_to", label: "Bis einschließlich", type: "select", half: true,
        visible: (v) => singleDay(v) && Boolean(v.hour_from),
        options: own.hours.map((h) => [h.hour, `${h.hour}. Stunde`]),
      },
      { name: "reason", label: "Grund (optional)", maxlength: 200, placeholder: "z. B. Arzttermin" },
    ],
    values: existing
      ? { ...existing, to: existing.to === existing.from ? "" : existing.to }
      : { from: own.today, to: "", hour_from: "", hour_to: "1" },
    submitLabel: existing ? "Speichern" : "Eintragen",
    onChange: ({ name, values, set }) => {
      // Beginnt die Beurlaubung in einer Stunde, soll sie nicht davor enden
      if (name === "hour_from" && values.hour_from && (!values.hour_to || Number(values.hour_to) < Number(values.hour_from))) {
        set("hour_to", values.hour_from);
      }
    },
    onSubmit: async (values) => {
      await api(existing ? `/own/leaves/${existing.id}` : "/own/leaves", { method: existing ? "PUT" : "POST", body: values });
      toast(existing ? "Beurlaubung gespeichert" : "Beurlaubung eingetragen");
      ctx.rerender();
    },
    onDelete: existing
      ? async () => {
        await api(`/own/leaves/${existing.id}`, { method: "DELETE" });
        toast("Beurlaubung gelöscht");
        ctx.rerender();
      }
      : undefined,
  });
}

// ── Seite ────────────────────────────────────────────────────────────

const LABELS = { hausaufgaben: "Hausaufgaben", klausuren: "Klausuren", beurlaubung: "Beurlaubung", fehlzeiten: "Fehlzeiten", eva: "EVA" };

export async function render(main, params, ctx) {
  const tab = TABS.includes(params.tab) ? params.tab : "hausaufgaben";
  main.innerHTML = skeleton(4);
  let data;
  try {
    data = tab === "eva"
      ? Object.assign(await api("/eva"), { compare: await api("/eva/compare") })
      : await api({ klausuren: "/exams", beurlaubung: "/own", fehlzeiten: "/absences" }[tab] || "/homework");
  } catch (error) {
    if (!ctx.isCurrent()) return;
    main.innerHTML = errorState(error);
    main.querySelector("[data-action=retry]")?.addEventListener("click", () => ctx.rerender());
    return;
  }
  if (!ctx.isCurrent()) return;

  if (tab === "eva") {
    // Oben stehen die Zahlen des laufenden Halbjahres, periods enthält die anderen Zeiträume
    const chosen = data.periods?.find((p) => p.id === evaPeriod);
    if (!chosen) evaPeriod = null;
    if (chosen) data = Object.assign({}, chosen.stats, { compare: data.compare, periods: data.periods, period: data.period });
  }
  const hideDone = readPref("hideDone", false);
  const onlyUnexcused = readPref("onlyUnexcused", false);
  const actions = {
    hausaufgaben: `<span class="head-actions"><button type="button" class="icon-btn framed" data-action="add-hw" aria-label="Hausaufgabe eintragen" title="Hausaufgabe eintragen">${icon("plus")}</button><button type="button" class="icon-btn framed" data-action="toggle-done" aria-pressed="${hideDone}" aria-label="${hideDone ? "Erledigte zeigen" : "Erledigte ausblenden"}" title="${hideDone ? "Erledigte zeigen" : "Erledigte ausblenden"}">${icon(hideDone ? "eye" : "eye-slash")}</button></span>`,
    klausuren: `<button type="button" class="icon-btn framed" data-action="add-exam" aria-label="Klausur eintragen" title="Klausur eintragen">${icon("plus")}</button>`,
    beurlaubung: `<button type="button" class="icon-btn framed" data-action="add-leave" aria-label="Beurlaubung eintragen" title="Beurlaubung eintragen">${icon("plus")}</button>`,
    fehlzeiten: data.available && data.has_list
      ? `<div class="segmented" role="group" aria-label="Anzeige">
          <button type="button" data-filter="all" aria-pressed="${!onlyUnexcused}">Alle</button>
          <button type="button" data-filter="open" aria-pressed="${onlyUnexcused}">Offene</button>
        </div>`
      : "",
    eva: data.periods?.length
      ? `<div class="segmented" role="group" aria-label="Zeitraum">
          ${data.periods.map((p) => `<button type="button" data-period="${esc(p.id)}" aria-pressed="${p.id === (evaPeriod ?? data.period)}">${esc(p.label)}</button>`).join("")}
        </div>`
      : "",
  };
  const body = {
    klausuren: () => examsView(data),
    beurlaubung: () => leavesView(data),
    fehlzeiten: () => absencesView(data, onlyUnexcused),
    eva: () => evaView(data),
  }[tab]?.() ?? homeworkView(data, hideDone);

  main.innerHTML = `
    <header class="page-head reveal">
      <h1 class="page-title">Aufgaben</h1>
      ${actions[tab] ?? ""}
    </header>
    <nav class="tabs reveal" aria-label="Ansicht">
      ${TABS.map((t) => `<a href="#/aufgaben${t === "hausaufgaben" ? "" : query({ tab: t })}" ${tab === t ? 'aria-current="page"' : ""}>${LABELS[t]}</a>`).join("")}
    </nav>
    <div id="list">${body}</div>`;
  main.querySelector('.tabs [aria-current="page"]')?.scrollIntoView({ block: "nearest", inline: "center" });
  main.querySelector("[data-older]")?.addEventListener("toggle", (event) => {
    olderOpen = event.currentTarget.open;
  });

  main.querySelector("[data-action=eva-compare]")?.addEventListener("click", async (event) => {
    try {
      await api("/eva/compare", { method: "PUT", body: { enabled: event.currentTarget.dataset.enabled === "1" } });
    } catch (error) {
      toast(error.message, "error");
    }
    ctx.rerender();
  });
  main.querySelector("[data-action=toggle-done]")?.addEventListener("click", () => {
    writePref("hideDone", !hideDone);
    ctx.rerender();
  });
  main.querySelectorAll("[data-period]").forEach((button) => {
    button.addEventListener("click", () => {
      evaPeriod = button.dataset.period === data.period ? null : button.dataset.period;
      ctx.rerender();
    });
  });
  main.querySelectorAll("[data-filter]").forEach((button) => {
    button.addEventListener("click", () => {
      writePref("onlyUnexcused", button.dataset.filter === "open");
      ctx.rerender();
    });
  });
  main.querySelector("[data-action=add-hw]")?.addEventListener("click", () => editHomework(null, ctx));
  main.querySelectorAll("[data-edit-hw]").forEach((button) => {
    button.addEventListener("click", () => editHomework(button.dataset.editHw, ctx));
  });
  main.querySelector("[data-action=add-exam]")?.addEventListener("click", () => editExam(null, ctx));
  main.querySelector("[data-action=add-leave]")?.addEventListener("click", () => editLeave(null, ctx));
  main.querySelectorAll("[data-edit-exam]").forEach((button) => {
    button.addEventListener("click", () => editExam(data.items.find((e) => e.id === button.dataset.editExam), ctx));
  });
  main.querySelectorAll("[data-edit-leave]").forEach((button) => {
    button.addEventListener("click", () => editLeave(data.leaves.find((l) => l.id === button.dataset.editLeave), ctx));
  });

  main.querySelectorAll("[data-hw]").forEach((box) => {
    box.addEventListener("change", async () => {
      box.closest(".row").classList.toggle("is-done", box.checked);
      const item = data.items.find((h) => h.id === box.dataset.hw);
      if (item) item.done = box.checked;
      try {
        await api(`/homework/${encodeURIComponent(box.dataset.hw)}`, { method: "POST", body: { done: box.checked } });
        if (hideDone && box.checked) setTimeout(() => box.closest("li")?.remove(), 450);
      } catch (error) {
        toast(error.message, "error");
      }
    });
  });
}
