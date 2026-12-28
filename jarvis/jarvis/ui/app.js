/* Oberfläche von Jarvis: Ereignisse vom Programm anzeigen, Befehle zurückschicken.
   Alle Texte kommen von außen und landen nur über textContent auf der Seite. */
(function () {
  "use strict";
  const $ = id => document.getElementById(id), body = document.body, root = document.documentElement;
  const query = new URLSearchParams(location.search), token = query.get("t") || "";
  const calm = matchMedia("(prefers-reduced-motion: reduce)");
  const LIMIT = 200;
  const WORD = { bereit: "Bereit", hoert: "Ich höre", denkt: "Ich überlege", arbeitet: "Ich mach das", frage: "Darf ich?", spricht: "Ich rede", aus: "Mikrofon aus" };
  const EXAMPLES = ["Öffne Opera", "Spiel irgendein YouTube-Video ab in Opera", "Spiel Minecraft und pass auf mich auf", "Ich verstehe nicht, was ich machen muss. Mach du das."];
  let S = { state: "bereit", action: "", target: "" }, set = {}, question = null, visible = true, online = true, booted = false;

  if (query.get("frame") === "1") body.classList.add("framed");
  let seen = false; try { seen = sessionStorage.getItem("boot") === "1"; } catch (_) { /* egal */ }
  const wantBoot = !seen && !calm.matches;
  const core = window.JarvisCore.create($("core"), { boot: wantBoot, no3d: query.get("no3d") === "1", full: query.get("full") === "1", onframe });
  if (wantBoot) body.classList.add("booting", "boot");
  body.classList.remove("pre");
  window.jarvisStats = core.stats;

  /* ---------- Verbindung ---------- */
  async function act(action, value) {
    try {
      const r = await fetch("/do?t=" + encodeURIComponent(token), { method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify({ action, value }) });
      if (!r.ok) throw new Error(r.status);
      return true;
    } catch (_) { toast("Das kam nicht an. Läuft Jarvis noch? Probier es gleich nochmal."); return false; }
  }
  let source, lostTimer = 0, retry = 0;
  function connect() {
    source = new EventSource("/events?t=" + encodeURIComponent(token));
    source.onopen = back;
    source.onmessage = e => { let m; try { m = JSON.parse(e.data); } catch (_) { return; } back(); if (m && HANDLE[m.type]) HANDLE[m.type](m); };
    source.onerror = () => {
      if (!lostTimer && online) lostTimer = setTimeout(() => { online = false; core.state("aus"); paint(); }, 3000);
      if (source.readyState === 2) { clearTimeout(retry); retry = setTimeout(connect, 2000); }   // nach einem Fehlercode verbindet der Browser nicht selbst
    };
  }
  function back() { clearTimeout(lostTimer); lostTimer = 0; if (!online) { online = true; paint(); } }

  const HANDLE = {
    snapshot(m) {
      set = m.settings || {}; S = Object.assign({ state: "bereit", action: "", target: "" }, m.state);
      $("log").textContent = ""; (m.log || []).slice(-LIMIT).forEach(e => entry(e, true)); toEnd(true);
      heard(m.heard || ""); progress(m.progress || null); question = null;
      if (m.question) ask(m.question); else closeAsk(true);
      settings(); paint();
    },
    state(m) { S = { state: WORD[m.state] ? m.state : "bereit", action: m.action || "", target: m.target || "" }; paint(); },
    level(m) { if (visible) { core.mic(m.mic); level(+m.mic || 0); } },
    heard(m) { heard(m.text || ""); },
    log(m) { if (m.entry) entry(m.entry); },
    question(m) { ask(m); },
    question_closed(m) { if (question && question.id === m.id) { question = null; closeAsk(); } },
    settings(m) { set = m.settings || {}; settings(); paint(); },
    progress(m) { progress(m.progress); },
    visible(m) { show(m.visible !== false); },
  };

  /* ---------- Zustand ---------- */
  let wordNow = "", subNow = "", whereNow = "";
  function word(text) {
    if (text === wordNow) return; wordNow = text;
    const h = $("word"); h.textContent = "";
    [...text].forEach((c, i) => { const s = document.createElement("i"); s.textContent = c; s.style.setProperty("--i", i); h.append(s); });
  }
  function restart(el, cls) { el.classList.remove(cls); void el.offsetWidth; el.classList.add(cls); }
  function capital(t) { return t.charAt(0).toUpperCase() + t.slice(1); }
  function describe() {
    if (!online) return "Ich versuche es gleich wieder.";
    if (S.action) return capital(S.action);
    switch (S.state) {
      case "bereit": return set.mic === false ? "Tipp einfach, was ich machen soll." : set.speech === "laedt" ? "Tippen geht schon. Zuhören kommt gleich." : set.speech === "fehler" || set.speech === "stumm" ? "Tipp einfach, was ich machen soll." : "Sag „Jarvis“ oder tipp etwas.";
      case "hoert": return "Sag, was ich machen soll.";
      case "aus": return "Tippen geht trotzdem.";
      case "frage": return "Schau kurz drüber.";
      case "denkt": return "Einen Moment.";
      case "spricht": return "Mit Stopp bin ich sofort still.";
      default: return "";
    }
  }
  function paint() {
    const st = online ? S.state : "aus", busy = online && ["denkt", "arbeitet", "spricht", "frage"].includes(st);
    body.dataset.state = st; body.toggleAttribute("data-busy", busy); $("stop").tabIndex = busy ? 0 : -1;
    core.state(st);
    const w = online ? WORD[st] : "Getrennt"; word(w);
    const sub = describe(); if (sub !== subNow) { subNow = sub; $("sub").textContent = sub; restart($("sub"), "in"); }
    const target = online && ["denkt", "arbeitet", "spricht", "frage"].includes(st) ? S.target : "";
    if (target !== whereNow) {
      whereNow = target; $("where").hidden = !target; $("where-text").textContent = target; $("where-text").title = target;
      const m = /(?:monitor|bildschirm)\s*(\d)/i.exec(target), box = $("screens"); box.textContent = ""; box.hidden = !m;
      if (m) for (let i = 1; i <= Math.min(6, Math.max(1, +m[1])); i++) { const s = document.createElement("i"); if (i === +m[1]) s.className = "on"; box.append(s); }
    }
    const say = [w, sub, target].filter(Boolean).join(". "); if ($("sr-state").textContent !== say) $("sr-state").textContent = say;
    liveStep(); notice();
  }

  /* ---------- Mikrofonpegel ---------- */
  let shown = -1;
  const bars = [...document.querySelectorAll(".bars i")], SHAPE = [.5, .85, 1, .7, .42];
  function level(v) {
    v = Math.round(Math.max(0, Math.min(1, v)) * 50) / 50; if (v === shown) return; shown = v;
    $("mic").style.setProperty("--v", v); if (body.hasAttribute("data-settings")) $("meter").style.setProperty("--v", v);
    bars.forEach((b, i) => b.style.setProperty("--h", Math.max(.16, v * SHAPE[i]).toFixed(2)));
  }
  let stretched = -1;
  function onframe(mic, voice, state) {                               // die große Schrift dehnt sich mit der Stimme
    const v = calm.matches ? 0 : Math.round((state === "hoert" ? mic : state === "spricht" ? voice * .7 : 0) * 24) / 24;
    if (v !== stretched) { stretched = v; $("word").style.setProperty("--v", v); }
  }
  let heardTimer = 0;
  function heard(text) {
    clearTimeout(heardTimer); const h = $("heard");
    if (!text) return h.classList.remove("on");
    $("heard-text").textContent = "Gehört: „" + text + "“"; $("heard-text").title = text; restart($("heard-text"), "in"); h.classList.add("on");
    heardTimer = setTimeout(() => h.classList.remove("on"), 9000);
  }

  /* ---------- Verlauf ---------- */
  const log = $("log"); let stick = true;
  const NAME = { du: "Du", jarvis: "Jarvis", fehler: "Fehler", schritt: "Schritt" };
  function entry(e, quiet) {
    const who = NAME[e.who] ? e.who : "jarvis", id = String(e.id);
    let el = [...log.children].reverse().find(x => x.dataset.id === id);
    if (el) { const t = el.querySelector(".tx"); if (t.textContent !== e.text) { t.textContent = e.text; restart(el, "swap"); } if (!el.classList.contains(who)) { el.classList.remove(...Object.keys(NAME)); el.classList.add(who); } }
    else {
      el = document.createElement("div"); el.className = "e " + who + (quiet ? "" : " new"); el.dataset.id = id;
      const sr = document.createElement("span"); sr.className = "sr"; sr.textContent = NAME[who] + ": ";
      const tx = document.createElement("span"); tx.className = "tx"; tx.textContent = e.text == null ? "" : e.text; el.append(sr, tx);
      if (who === "du" && e.time) { const t = document.createElement("time"); t.textContent = e.time; el.append(t); }
      log.append(el); while (log.children.length > LIMIT) log.firstChild.remove();
      if (!quiet && who === "du") stick = true;
    }
    empty(); liveStep(); place();
    if (!quiet) { if (stick) toEnd(); else $("to-end").hidden = false; }
  }
  function liveStep() {
    const old = log.querySelector(".live"), last = log.lastElementChild, now = last && last.classList.contains("schritt") && ["denkt", "arbeitet", "frage"].includes(body.dataset.state) ? last : null;
    if (old && old !== now) old.classList.remove("live"); if (now) now.classList.add("live");
  }
  function toEnd(jump) { stick = true; if (log.scrollHeight - log.scrollTop > log.clientHeight * 2.5) jump = true; $("to-end").hidden = true; log.scrollTo({ top: log.scrollHeight, behavior: jump || calm.matches || !visible ? "instant" : "smooth" }); }
  log.addEventListener("scroll", () => { const near = log.scrollHeight - log.scrollTop - log.clientHeight < 40; if (near) { stick = true; $("to-end").hidden = true; } }, { passive: true });
  for (const n of ["wheel", "touchmove", "pointerdown", "keydown"]) log.addEventListener(n, () => requestAnimationFrame(() => { stick = log.scrollHeight - log.scrollTop - log.clientHeight < 40; }), { passive: true });
  new ResizeObserver(() => { if (stick) toEnd(true); }).observe(log);
  $("to-end").onclick = () => toEnd();
  function empty() { const v = log.children.length ? "0" : "1"; if (body.dataset.empty !== v) { body.dataset.empty = v; place(); } }

  /* ---------- Frage ---------- */
  let askAt = 0, before = null;
  function visibleText(t) {                                           // unsichtbare Steuerzeichen sichtbar machen, sie könnten einen Befehl verfälscht zeigen
    const out = document.createDocumentFragment(), re = /[\u0000-\u0008\u000b-\u001f\u007f-\u009f\u00ad\u061c\u115f\u1160\u180e\u200b-\u200f\u2028-\u202e\u2060-\u206f\u3164\ufe00-\ufe0f\ufeff\uffa0]|[\u{e0000}-\u{e007f}]/gu; let at = 0;
    t = t.replace(/\r\n/g, "\n");
    for (const m of t.matchAll(re)) { out.append(t.slice(at, m.index)); const k = document.createElement("mark"); k.textContent = "U+" + m[0].codePointAt(0).toString(16).toUpperCase().padStart(4, "0"); k.title = "Unsichtbares Zeichen"; out.append(k); at = m.index + m[0].length; }
    out.append(t.slice(at)); return out;
  }
  function ask(q) {
    const el = $("ask"), again = question && question.id === q.id; question = q;
    clearTimeout(byeTimer); el.classList.remove("bye");
    $("ask-text").replaceChildren(visibleText(q.text || "Darf ich das machen?")); $("ask-detail").replaceChildren(visibleText(q.detail || ""));
    $("detail-wrap").hidden = !q.detail; $("always").hidden = q.always !== true;
    lock(false); if (body.hasAttribute("data-settings")) openSettings(false);
    body.setAttribute("data-ask", ""); el.hidden = false;
    if (!again) { askAt = performance.now(); el.style.animation = "none"; void el.offsetWidth; el.style.animation = ""; core.kick(.9); before = document.activeElement; }
    $("ask-detail").scrollTop = 0; place(); more();
    // Nicht auf „Erlauben“ springen: wer gerade tippt, würde sonst mit Enter aus Versehen zustimmen
    if (!again && !$("text").value) el.focus({ preventScroll: true });
  }
  let byeTimer = 0;
  function closeAsk(fast) {
    const el = $("ask"), inside = el.contains(document.activeElement); if (el.hidden) return;
    clearTimeout(byeTimer); const done = () => { el.hidden = true; el.classList.remove("bye"); body.removeAttribute("data-ask"); place(); toEnd(true); if (inside) $("text").focus(); };
    if (fast || calm.matches || !visible) return done();
    el.classList.add("bye"); byeTimer = setTimeout(done, 190);
  }
  function lock(on) { for (const id of ["yes", "no", "always"]) $(id).disabled = on; }
  function more() {
    const d = $("ask-detail"), left = Math.round((d.scrollHeight - d.scrollTop - d.clientHeight) / 20), over = d.scrollHeight > d.clientHeight + 4;
    $("ask-more").textContent = !over ? "" : left > 0 ? `Weiter scrollen: noch ${left} ${left === 1 ? "Zeile" : "Zeilen"}` : "Das war alles.";
  }
  $("ask-detail").addEventListener("scroll", more, { passive: true }); new ResizeObserver(more).observe($("ask-detail"));
  async function answer(ok, always) {
    if (!question) return;
    if (performance.now() - askAt < 450) return $("ask").focus({ preventScroll: true });   // Klick, der schon unterwegs war: zählt nicht, und Enter soll danach nicht zustimmen
    const id = question.id; lock(true); if (ok) core.kick(.6);
    if (!await act("answer", { id, ok, always })) { lock(false); return; }
    setTimeout(() => { if (question && question.id === id) lock(false); }, 4000);
  }
  $("yes").onclick = () => answer(true, false); $("no").onclick = () => answer(false, false); $("always").onclick = () => answer(true, true);

  /* ---------- Fortschritt und Hinweise ---------- */
  function progress(p) {
    const el = $("progress"); el.hidden = !p; place();
    if (!p) return core.progress(null);
    const known = typeof p.percent === "number", v = known ? Math.max(0, Math.min(100, p.percent)) : 0;
    $("pg-text").textContent = p.text || ""; $("pg-num").textContent = known ? Math.round(v) + " %" : ""; el.classList.toggle("open", !known);
    $("pg-fill").style.transform = known ? `scaleX(${v / 100})` : ""; el.setAttribute("aria-label", p.text || "Fortschritt");
    known ? el.setAttribute("aria-valuenow", Math.round(v)) : el.removeAttribute("aria-valuenow"); core.progress(known ? v / 100 : null);
  }
  let noticeDo = null;
  function notice() {
    let n = null;
    if (!online) n = ["Verbindung getrennt. Ich verbinde neu, sobald Jarvis antwortet.", "", null, true];
    else if (question) n = null;
    else if (set.claude === "getrennt") n = ["Für schwierige Sachen brauche ich Claude.", "Verbinden", () => act("claude_connect")];
    else if (set.claude === "laeuft") n = ["Melde dich im Browser bei Claude an. Dann geht es hier weiter.", "", null, true];
    else if (set.mic && set.speech === "stumm") n = [set.speech_text || "Vom Mikrofon kommt kein Ton.", "Ändern", () => openSettings(true)];
    else if (set.mic && set.speech === "fehler") n = [set.speech_text || "Die Spracherkennung geht gerade nicht.", "Ändern", () => openSettings(true)];
    const el = $("notice"), key = n ? n[0] + n[1] : ""; if (el.dataset.key === key) return; el.dataset.key = key;
    el.hidden = !n; if (n) { $("notice-text").textContent = n[0]; $("notice-btn").textContent = n[1]; $("notice-btn").hidden = !n[1]; noticeDo = n[2]; el.classList.toggle("calm", !!n[3]); } place();
  }
  $("notice-btn").onclick = () => noticeDo && noticeDo();
  let toastTimer = 0;
  function toast(t) { const el = $("toast"); el.textContent = t; el.classList.add("on"); clearTimeout(toastTimer); toastTimer = setTimeout(() => el.classList.remove("on"), 4500); }

  /* ---------- Einstellungen ---------- */
  const waiting = new Map();
  function pend(el) { el.setAttribute("aria-busy", "true"); clearTimeout(waiting.get(el)); waiting.set(el, setTimeout(() => settle(el), 4000)); }
  function settle(el) { clearTimeout(waiting.get(el)); waiting.delete(el); el.removeAttribute("aria-busy"); }
  const switches = [...document.querySelectorAll("[data-set]")];
  function settings() {
    for (const b of switches) { const v = String(!!set[b.dataset.set]); if (b.getAttribute("aria-checked") !== v) settle(b); b.setAttribute("aria-checked", v); }
    const mic = $("mic"), on = set.mic !== false; if (mic.getAttribute("aria-pressed") !== String(on)) settle(mic); mic.setAttribute("aria-pressed", on);
    mic.setAttribute("aria-label", "Mikrofon"); mic.title = on ? "Mikrofon ist an. Klick zum Ausschalten." : "Mikrofon ist aus. Klick zum Einschalten."; if (!on) { level(0); core.mic(0); }
    const pick = $("mics"), names = Array.isArray(set.mics) ? set.mics : [], want = JSON.stringify([names, set.mic_name || ""]);
    if (pick.dataset.key !== want) {
      pick.dataset.key = want; pick.textContent = ""; pick.append(new Option("Das normale von Windows", ""));
      for (const n of names) pick.append(new Option(n, n)); if (set.mic_name && !names.includes(set.mic_name)) pick.append(new Option(set.mic_name + " (nicht angesteckt)", set.mic_name));
    }
    pick.value = set.mic_name || "";
    const sp = $("speech-text"); sp.textContent = set.speech_text || (set.speech === "laedt" ? "Die Spracherkennung lädt noch." : ""); sp.classList.toggle("bad", set.speech === "fehler" || set.speech === "stumm");
    $("claude-text").textContent = { verbunden: "Verbunden. Alles bereit.", getrennt: "Nicht verbunden. Du brauchst es für schwierige Sachen.", laeuft: "Melde dich gerade im Browser an.", prueft: "Ich schaue kurz nach." }[set.claude] || "";
    const cb = $("claude-btn"); cb.hidden = set.claude === "verbunden" || set.claude === "prueft"; cb.disabled = false; cb.textContent = set.claude === "laeuft" ? "Nochmal öffnen" : "Verbinden";
    const model = $("model"); model.dataset.model = set.model || ""; let any = false;
    for (const b of model.querySelectorAll("button")) { const v = b.dataset.model === set.model; any = any || v; b.setAttribute("aria-checked", v); b.tabIndex = v ? 0 : -1; settle(b); } if (!any) model.querySelector("button").tabIndex = 0;
    $("version").textContent = set.version ? "Version " + set.version : "";
  }
  for (const b of switches) b.onclick = () => { if (b.hasAttribute("aria-busy")) return; pend(b); act(b.dataset.set, b.getAttribute("aria-checked") !== "true").then(ok => ok || settle(b)); };
  $("mic").onclick = () => { const b = $("mic"); if (b.hasAttribute("aria-busy")) return; pend(b); act("mic", set.mic === false).then(ok => ok || settle(b)); };
  $("mics").onchange = async e => { if (!await act("mic_name", e.target.value)) e.target.value = set.mic_name || ""; };
  $("model").addEventListener("click", e => { const b = e.target.closest("button"); if (b && b.dataset.model !== set.model) { pend(b); act("model", b.dataset.model); } });
  $("model").addEventListener("keydown", e => { if (!/^Arrow/.test(e.key)) return; e.preventDefault(); const all = [...$("model").querySelectorAll("button")], b = all[(all.indexOf(document.activeElement) + 1) % all.length]; b.focus(); b.click(); });
  for (const b of document.querySelectorAll("[data-do]")) b.onclick = () => { act(b.dataset.do); if (b.dataset.close) openSettings(false); };
  const quit = $("quit"); let sure = 0;
  quit.onclick = () => { if (sure) { clearTimeout(sure); sure = 0; act("quit"); return calmQuit(); } quit.textContent = "Wirklich beenden?"; quit.classList.add("sure"); sure = setTimeout(calmQuit, 4000); };
  function calmQuit() { sure = 0; quit.textContent = "Jarvis beenden"; quit.classList.remove("sure"); }
  document.querySelectorAll(".set-body section").forEach((s, i) => s.style.setProperty("--i", i));

  function openSettings(on) {
    if (on === body.hasAttribute("data-settings")) return;
    const g = $("open-settings").getBoundingClientRect(), p = $("settings");
    if (innerWidth < 860 || innerWidth < innerHeight) p.style.setProperty("--gx", g.left + g.width / 2 + "px"); else p.style.removeProperty("--gx");
    body.toggleAttribute("data-settings", on); p.inert = !on; $("main").inert = on; $("open-settings").setAttribute("aria-expanded", on);
    if (on) { $("set-body").scrollTop = 0; shown = -1; $("close-settings").focus({ preventScroll: true }); } else if (!question) $("text").focus({ preventScroll: true }); calmQuit();
    core.place(...spot());
  }
  $("open-settings").onclick = () => openSettings(!body.hasAttribute("data-settings")); $("close-settings").onclick = $("scrim").onclick = () => openSettings(false);

  /* ---------- Eingabe ---------- */
  const text = $("text"), history = []; let hist = -1;
  function typed() { $("send").disabled = !text.value.trim(); }
  text.addEventListener("input", () => { typed(); hist = -1; core.kick(.05); });
  text.addEventListener("keydown", e => {
    if ((e.key === "ArrowUp" || e.key === "ArrowDown") && history.length && (hist >= 0 || !text.value || e.key === "ArrowUp" && !text.value)) {
      e.preventDefault(); hist = Math.max(-1, Math.min(history.length - 1, hist + (e.key === "ArrowUp" ? 1 : -1))); text.value = hist < 0 ? "" : history[hist]; typed();
    }
  });
  async function send(value, from) {
    value = value.trim(); if (!value) return;
    if (history[0] !== value) history.unshift(value); history.length = Math.min(history.length, 30); hist = -1;
    absorb(value, from); stick = true;
    if (!await act("send", value) && !text.value) { text.value = value; typed(); }
  }
  $("dock").onsubmit = e => { e.preventDefault(); const v = text.value; if (!v.trim()) return; text.value = ""; typed(); send(v, text.getBoundingClientRect()); };
  /* Der Text fliegt in den Kern, der Kern schluckt ihn */
  function absorb(value, r) {
    if (calm.matches || !visible) return core.kick(.8);
    const f = $("fly"), [x, y] = spot(); f.textContent = value; const w = Math.min(f.offsetWidth, innerWidth * .8), x0 = r.left + 10, y0 = r.top + r.height / 2 - 12;
    f.animate([{ transform: `translate(${x0}px,${y0}px)`, opacity: 1, filter: "blur(0)" }, { transform: `translate(${(x0 + x - w / 2) / 2}px,${(y0 + y) / 2 - 30}px) scale(.9)`, opacity: 1, filter: "blur(.5px)", offset: .5 }, { transform: `translate(${x - w / 2}px,${y - 12}px) scale(.05)`, opacity: .3, filter: "blur(5px)" }], { duration: 480, easing: "cubic-bezier(.5,0,.75,.4)" });
    setTimeout(() => core.kick(1), 430);
  }
  EXAMPLES.forEach((t, i) => {
    const li = document.createElement("li"), b = document.createElement("button"), s = document.createElement("span"); li.style.setProperty("--i", i); s.textContent = t; b.append(s, icon("i-go"));
    b.onclick = () => { send(t, b.getBoundingClientRect()); text.focus(); }; li.append(b); $("examples").append(li);
  });
  function icon(id) { const n = "http://www.w3.org/2000/svg", s = document.createElementNS(n, "svg"), u = document.createElementNS(n, "use"); u.setAttribute("href", "#" + id); s.setAttribute("aria-hidden", "true"); s.append(u); return s; }
  $("stop").onclick = () => { act("stop"); text.focus(); };
  addEventListener("keydown", e => {
    if (body.classList.contains("booting")) endBoot();
    if (e.key === "Escape") { if (body.hasAttribute("data-settings")) { e.preventDefault(); openSettings(false); } return; }
    // Einfach lostippen: Buchstaben landen immer im Textfeld
    if (e.key.length === 1 && e.key !== " " && !e.ctrlKey && !e.metaKey && !e.altKey && !body.hasAttribute("data-settings") && document.activeElement !== text) text.focus();
    if (e.key === "Tab" && body.hasAttribute("data-settings")) trap(e);
  });
  function trap(e) { const f = [...$("settings").querySelectorAll("button,select")].filter(x => !x.hidden && !x.disabled && x.tabIndex >= 0), a = document.activeElement; if (e.shiftKey && (a === f[0] || !$("settings").contains(a))) { e.preventDefault(); f[f.length - 1].focus(); } else if (!e.shiftKey && (a === f[f.length - 1] || !$("settings").contains(a))) { e.preventDefault(); f[0].focus(); } }
  $("anchor").onclick = () => { core.kick(.8); text.focus(); };

  /* ---------- Platz für den Kern ---------- */
  function spot() {
    const r = $("anchor").getBoundingClientRect(), m = $("main").getBoundingClientRect(), wide = m.width > r.width * 1.5;
    const h = Math.max(40, r.height), R = Math.min(r.width * (wide ? .30 : .33), h * (wide ? .36 : .42), 330);
    return [r.left + r.width / 2, r.top + h * (wide ? .53 : .5), R];
  }
  let placing = 0;
  const nowBox = document.querySelector(".now"); let nowTop = null, wideNow = null;
  function place() {
    if (placing) return; placing = 1;
    queueMicrotask(() => {
      placing = 0; core.place(...spot());
      const top = nowBox.offsetTop, w = innerWidth;                    // rutscht die Zeile, gleitet sie statt zu springen
      if (nowTop !== null && wideNow === w && Math.abs(top - nowTop) > 2 && visible && !calm.matches) nowBox.animate([{ transform: `translateY(${nowTop - top}px)` }, { transform: "none" }], { duration: 600, easing: getComputedStyle(root).getPropertyValue("--glide"), composite: "add" });
      nowTop = top; wideNow = w;
    });
  }
  new ResizeObserver(place).observe($("anchor")); addEventListener("resize", place); if (document.fonts) document.fonts.ready.then(place);

  /* ---------- Sichtbarkeit und Hochfahren ---------- */
  function show(on) {
    if (on === visible) return; visible = on; body.classList.toggle("off", !on); root.classList.toggle("off", !on); core.visible(on && !document.hidden);
    if (on) { shown = -1; if (!booted) boot(); else if (!calm.matches) { restart(body, "wake"); core.kick(.7); setTimeout(() => body.classList.remove("wake"), 600); } toEnd(true); place(); if (!question && !body.hasAttribute("data-settings")) text.focus({ preventScroll: true }); }
    else { heard(""); level(0); core.mic(0); }
  }
  document.addEventListener("visibilitychange", () => { body.classList.toggle("off", document.hidden || !visible); });
  addEventListener("focus", () => { if (!question && !body.hasAttribute("data-settings") && document.activeElement === body) text.focus({ preventScroll: true }); });

  let title = null, bootTimers = [];
  function boot() {
    if (booted) return; booted = true; if (!wantBoot) return;
    try { sessionStorage.setItem("boot", "1"); } catch (_) { /* egal */ }
    core.boot();
    // Der Schriftzug zieht sich zusammen und fliegt an seinen Platz oben links
    title = document.createElement("div"); title.id = "title"; title.setAttribute("aria-hidden", "true"); const mark = $("mark").cloneNode(true); mark.removeAttribute("id"); title.append(mark); body.append(title);
    const to = $("mark").getBoundingClientRect(), from = mark.getBoundingClientRect(), k = Math.min(5.2, innerWidth * .8 / from.width), y0 = innerHeight * .2;
    [...mark.children].forEach((c, i) => c.animate([{ opacity: 0, filter: "blur(8px)", transform: `translateX(${(i - 2.5) * 26}px) scaleX(2.4)` }, { opacity: 1, filter: "blur(0)", transform: "none" }], { duration: 620, delay: 160 + Math.abs(i - 2.5) * 45, easing: "cubic-bezier(.1,.8,.2,1)", fill: "both" }));
    const c0 = `translate(0,${y0}px) scale(${k})`, c1 = `translate(${to.left + to.width / 2 - innerWidth / 2}px,${to.top + to.height / 2 - innerHeight / 2}px)`;
    if (body.classList.contains("framed")) mark.animate([{ transform: c0, opacity: 1 }, { transform: c0, opacity: 0 }], { duration: 350, delay: 1050, fill: "both" });
    else mark.animate([{ transform: c0 }, { transform: c1 }], { duration: 560, delay: 980, easing: "cubic-bezier(.7,0,.15,1)", fill: "both" });
    bootTimers = [setTimeout(reveal, 1080), setTimeout(() => endBoot(true), 1600)];
  }
  function reveal() { if (!body.classList.contains("booting")) return; body.classList.remove("booting"); body.classList.add("booted"); }
  function endBoot(done) { bootTimers.forEach(clearTimeout); reveal(); if (title) { title.remove(); title = null; } body.classList.remove("boot"); if (!done) { core.skip(); body.classList.remove("booted"); } else setTimeout(() => body.classList.remove("booted"), 1000); }
  addEventListener("pointerdown", () => { if (title) endBoot(); }, true);

  typed(); settings(); paint(); connect(); text.focus({ preventScroll: true });
  const first = () => { if (visible && !document.hidden) boot(); };
  (document.fonts ? Promise.race([document.fonts.load("800 20px Anybody"), new Promise(r => setTimeout(r, 500))]) : Promise.resolve()).then(first, first);
  document.addEventListener("visibilitychange", first);
})();
