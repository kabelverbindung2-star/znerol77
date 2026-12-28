"""Fenster und Ablauf."""
import math
import queue
import re
import subprocess
import sys
import threading
import time
import tkinter as tk

from . import background, brain, config, desktop, hotkey, update
from .brain import Brain, BrainError
from .mcp_server import serve
from .minecraft import Minecraft, MinecraftError, spoken
from .quick import quick
from .tools import Denied, Toolbox

BG, PANEL, FG, DIM = "#07121c", "#0d1f2e", "#d8f3ff", "#6f93a6"
ACTIONS = {"programm_oeffnen": "öffne ein Programm", "webseite_oeffnen": "öffne eine Webseite", "youtube_abspielen": "suche ein Video",
           "bildschirm_ansehen": "schaue auf den Bildschirm", "elemente_lesen": "lese das Fenster",
           "element_klicken": "klicke", "klicken": "klicke", "tippen": "tippe", "tasten": "drücke Tasten",
           "scrollen": "scrolle", "spiel_tasten": "spiele", "minecraft": "spiele Minecraft", "powershell": "führe einen Befehl aus"}
DEFAULT_MIC = "Standard-Mikrofon"
COLORS = {"bereit": "#2fb8e6", "höre zu": "#46e6a8", "denke": "#f2b84b", "spreche": "#7fd8ff", "frage": "#ff7a59"}


class App:
    def __init__(self, root: tk.Tk, cfg: dict, speech=True, hidden=False, single=None):
        self.root, self.cfg = root, cfg
        self.ui = queue.Queue()                 # andere Threads fassen tkinter nie direkt an
        self.jobs = queue.Queue()
        self.state, self.busy, self.follow_until = "bereit", False, 0.0
        self.closed = False
        self.pending = None                     # offene Frage: (Event, [Antwort])
        self.voice = self.listener = None
        self.action = ""
        self.box = Toolbox(self.ask, on_action=self.set_action, game=Minecraft(self.announce))
        self.server, mcp = serve(self.box)
        self.brain = Brain(mcp, cfg["modell"])
        self._build()
        threading.Thread(target=self._worker, daemon=True).start()
        if speech:
            threading.Thread(target=self._start_speech, daemon=True).start()
        hotkey.start(lambda: self.ui.put(self.talk_key), lambda e: self.show(e, "fehler"))
        self.single, self.hidden = single, False
        self.tray = background.tray(lambda: self.ui.put(self.reveal), lambda: self.ui.put(self.toggle_mic), self.mic_on,
                                    lambda: self.ui.put(self.quit))
        # Mit Symbol neben der Uhr schließt X nur das Fenster, Jarvis hört weiter zu
        root.protocol("WM_DELETE_WINDOW", self.hide if self.tray else self.quit)
        self.greet = hidden
        if hidden and self.tray:
            self.hide()
        self.timers = self.training = 0
        self.root.after(30_000, update.confirm)  # 30 Sekunden ohne Absturz: Update ist gut
        threading.Thread(target=self._check_claude, daemon=True).start()
        threading.Thread(target=self._update_loop, daemon=True).start()
        self._tick()

    # ---------- Fenster ----------
    def _build(self):
        r = self.root
        r.title("Jarvis")
        r.configure(bg=BG)
        r.option_add("*highlightThickness", 0)
        r.option_add("*borderWidth", 0)
        r.geometry("400x680")
        r.minsize(380, 580)
        r.attributes("-topmost", True)
        self.canvas = tk.Canvas(r, height=190, bg=BG, highlightthickness=0)
        self.canvas.pack(fill="x")
        self.status = tk.Label(r, bg=BG, fg=DIM, font=("Segoe UI", 11), text="Starte ...")
        self.status.pack()
        self.heard_text = tk.Label(r, bg=BG, fg=DIM, font=("Segoe UI", 9), wraplength=370)
        self.heard_text.pack()
        bottom = tk.Frame(r, bg=BG)
        bottom.pack(side="bottom", fill="x", padx=12, pady=12)
        self.entry = tk.Entry(bottom, bg=PANEL, fg=FG, insertbackground=FG, relief="flat", font=("Segoe UI", 11))
        self.entry.pack(fill="x", ipady=8)
        self.entry.bind("<Return>", self._typed)
        row = tk.Frame(bottom, bg=BG)
        row.pack(fill="x", pady=(8, 0))
        self.mic = self._button(row, "Mikrofon: aus", self.toggle_mic)
        self.mic.pack(side="left")
        self.claude = self._button(row, "Claude ...", self.connect_claude)
        self.claude.pack(side="left", padx=6)
        self._button(row, "Stopp", self.stop, "#7a2b2b").pack(side="right")
        options = tk.Frame(bottom, bg=BG)
        options.pack(fill="x", pady=(8, 0))
        self._check(options, "Vorlesen", self.cfg["stimme"], self.set_voice)
        self._check(options, "Mit Windows starten", config.autostart(), config.autostart)
        self._check(options, "Updates", self.cfg["updates"], self.set_updates)
        extra = tk.Frame(bottom, bg=BG)
        extra.pack(fill="x", pady=(6, 0))
        self._button(extra, "Stimme anlernen", self.train).pack(side="left")
        mics = tk.Frame(bottom, bg=BG)
        mics.pack(fill="x", pady=(8, 0))
        self.level = tk.Canvas(mics, height=8, bg=PANEL)
        self.level.pack(fill="x", pady=(0, 6))
        self.mic_name = tk.StringVar(value=self.cfg["mikrofon_name"] or DEFAULT_MIC)
        self.mic_menu = tk.OptionMenu(mics, self.mic_name, DEFAULT_MIC)
        self.mic_menu.config(bg=PANEL, fg=FG, activebackground=PANEL, activeforeground=FG, font=("Segoe UI", 9),
                             anchor="w")
        self.mic_menu.pack(side="left", fill="x", expand=True)
        self._button(mics, "Windows-Einstellung", self.mic_settings).pack(side="right", padx=(6, 0))
        self.mic_shown, self.warned = None, False
        tk.Label(extra, text="Strg+Alt+J", bg=BG, fg=DIM, font=("Segoe UI", 9)).pack(side="right")
        self.question = tk.Frame(r, bg="#3a2018", padx=12, pady=10)
        self.q_text = tk.Label(self.question, bg="#3a2018", fg="white", font=("Segoe UI", 11, "bold"),
                               wraplength=340, justify="left", anchor="w")
        self.q_text.pack(fill="x")
        self.q_detail = tk.Text(self.question, height=5, bg="#24130e", fg="#ffd9cc", relief="flat", wrap="char",
                                font=("Consolas", 10))
        self.q_detail.pack(fill="x", pady=8)
        qrow = tk.Frame(self.question, bg="#3a2018")
        qrow.pack(fill="x")
        self._button(qrow, "Erlauben", lambda: self.answer(True), "#1f6b4a").pack(side="left")
        self._button(qrow, "Nein", lambda: self.answer(False), "#7a2b2b").pack(side="right")
        self.log = tk.Text(r, bg=BG, fg=FG, relief="flat", wrap="word", state="disabled", font=("Segoe UI", 11),
                           padx=14, pady=8, height=5)
        self.log.pack(fill="both", expand=True)
        self.log.tag_config("du", foreground=DIM)
        self.log.tag_config("fehler", foreground="#ff8f73")

    def _button(self, parent, text, command, color=PANEL):
        return tk.Button(parent, text=text, command=command, bg=color, fg=FG, activebackground=color,
                         activeforeground="white", relief="flat", padx=14, pady=6, font=("Segoe UI", 10))

    def _check(self, parent, text, value, command):
        var = tk.BooleanVar(value=value)
        tk.Checkbutton(parent, text=text, variable=var, command=lambda: command(var.get()), bg=BG, fg=DIM,
                       selectcolor=PANEL, activebackground=BG, activeforeground=FG,
                       font=("Segoe UI", 9)).pack(side="left")

    def set_voice(self, on):
        self.cfg["stimme"] = on
        config.save(self.cfg)

    def set_action(self, name):
        self.action = ACTIONS.get(name, "")

    # ---------- unsichtbar ----------
    def hide(self):
        self.hidden = True
        self.root.withdraw()

    def reveal(self):
        self.hidden = False
        self.root.deiconify()
        self.root.lift()

    def mic_on(self):
        return bool(self.listener and self.listener.enabled.is_set())

    # ---------- Updates ----------
    def _update_loop(self):
        time.sleep(60)
        while True:
            if self.cfg["updates"]:
                try:
                    self.fetch_update()
                except Exception as e:  # kein Internet o. Ä.: beim nächsten Mal
                    print("Update:", e)
            time.sleep(1800)

    def fetch_update(self) -> bool:
        """Lädt eine neue Version und plant den Neustart. False = schon aktuell."""
        if not update.possible():
            return False
        sha = update.latest()
        if not sha:
            return False
        update.download(sha)
        self.show("Neue Version geladen. Ich starte gleich neu.")
        self.ui.put(self._restart_when_idle)
        return True

    def _restart_when_idle(self):
        """Nie mitten in einem Auftrag, Gespräch, Timer oder Minecraft-Auftrag neu starten."""
        speaking = self.voice and self.voice.speaking.is_set()
        if (self.busy or self.pending or speaking or self.timers or self.box.game.watching.is_set()
                or self.training or time.monotonic() < self.follow_until or self.entry.get()):
            self.root.after(3000, self._restart_when_idle)
            return
        args = [sys.executable, str(update.ROOT / "start.pyw"), "--neustart", "--aktualisiert"]
        subprocess.Popen(args + (["--versteckt"] if self.hidden else []), cwd=update.ROOT)
        self.quit()

    def set_updates(self, on):
        self.cfg["updates"] = on
        config.save(self.cfg)

    # ---------- Claude-Konto ----------
    def _check_claude(self):
        ok = brain.connected()
        self.ui.put(lambda: self._claude_label(ok))
        if not ok:
            self.show("Claude ist noch nicht verbunden. Einfache Befehle gehen trotzdem. Drück „Claude verbinden“ und "
                      "melde dich mit deinem Claude-Konto an, ein API-Schlüssel ist nicht nötig.", "fehler")

    def _claude_label(self, ok):
        self.claude.config(text="Claude: verbunden" if ok else "Claude verbinden", fg="#46e6a8" if ok else "#ff8f73")

    def connect_claude(self):
        self.claude.config(text="Anmeldung läuft ...")

        def run():
            try:
                brain.login()
            except Exception as e:
                self.show(f"Anmeldung ging nicht: {e}", "fehler")
            self._check_claude()
        threading.Thread(target=run, daemon=True).start()

    def talk_key(self):
        """Strg+Alt+J: arbeitet er, dann Stopp. Sonst zuhören, ohne dass „Jarvis“ nötig ist."""
        if self.busy:
            return self.stop()
        if self.listener:
            self.listener.enabled.set()
            self._mic_label()
            self.follow_until = time.monotonic() + self.cfg["nachfrage_sekunden"]
            if self.hidden:
                threading.Thread(target=self.say, args=("Ja?",), daemon=True).start()

    def timer(self, seconds, about):
        text = f"Ich soll dich erinnern: {about}." if about else "Dein Timer ist abgelaufen."

        def ring():
            self.timers -= 1
            self.root.bell()
            self.announce(text)
        self.timers += 1
        self.ui.put(lambda: self.root.after(int(seconds * 1000), ring))

    def announce(self, text):
        """Von selbst etwas melden (Timer, Minecraft-Bot)."""
        self.show(f"Jarvis: {text}")
        threading.Thread(target=self.say, args=(text,), daemon=True).start()

    def minecraft(self, text):
        command = spoken(text)
        if not command:
            return None
        self.action = ACTIONS["minecraft"]
        try:
            with self.box.lock:
                return self.box.play_minecraft(command)
        except Denied:
            return "Okay, dann nicht."
        except MinecraftError as e:
            return str(e)

    def _tick(self):
        while True:
            try:
                self.ui.get_nowait()()
            except queue.Empty:
                break
        if self.closed:
            self.root.destroy()
            return
        if self.single and self.single.show_requested():
            self.reveal()
        if not self.hidden:
            self._draw()
        self.root.after(40, self._tick)

    def _draw(self):
        c, t = self.canvas, time.monotonic()
        state = "frage" if self.pending else self.state
        if state == "bereit" and t < self.follow_until:
            state = "höre zu"
        color, x, y = COLORS[state], max(c.winfo_width(), 340) / 2, 98
        speed = {"denke": 170, "spreche": 90}.get(state, 28)
        pulse = 5 * math.sin(t * (9 if state == "spreche" else 2))
        c.delete("all")
        for i, (radius, span, width) in enumerate([(80, 70, 2), (68, 110, 4), (54, 50, 2)]):
            for k in range(3 if i != 1 else 2):
                start = (t * speed * (-1) ** i + k * 360 / (3 if i != 1 else 2)) % 360
                c.create_arc(x - radius, y - radius, x + radius, y + radius, start=start, extent=span,
                             style="arc", outline=color, width=width)
        q = 34 + pulse
        c.create_oval(x - q, y - q, x + q, y + q, outline=color, width=2, fill=PANEL)
        c.create_text(x, y, text="J", fill=color, font=("Segoe UI", 26, "bold"))
        hint = {"bereit": "Sag „Jarvis“ oder tippe", "höre zu": "Ich höre zu", "denke": f"Ich {self.action or 'denke nach'} ...",
                "spreche": "Ich spreche", "frage": "Ich brauche deine Erlaubnis"}[state]
        self.status.config(text=hint)

        self._draw_mic()

    def _draw_mic(self):
        """Pegel und Mikrofon-Liste: So sieht man sofort, ob überhaupt Ton ankommt."""
        listener = self.listener
        if not listener:
            return
        width = max(self.level.winfo_width(), 100)
        self.level.delete("all")
        share = min(1.0, listener.level ** 0.5 * 1.3)  # Wurzel: leise Töne bleiben sichtbar
        self.level.create_rectangle(0, 0, width * share, 8, width=0,
                                    fill="#46e6a8" if listener.enabled.is_set() else DIM)
        if listener.names != self.mic_shown:
            self.mic_shown = list(listener.names)
            menu = self.mic_menu["menu"]
            menu.delete(0, "end")
            for name in [DEFAULT_MIC, *self.mic_shown]:
                menu.add_command(label=name, command=lambda n=name: self.choose_mic(n))
        if listener.state == "stumm" and not self.warned:
            self.warned = True
            self.show("Vom Mikrofon kommt gar kein Ton. Wähle unten ein anderes Mikrofon. Hilft das nicht, drück "
                      "„Windows-Einstellung“ und erlaube „Desktop-Apps den Zugriff auf Ihr Mikrofon“. Prüf auch, ob es "
                      "am Headset stumm ist.", "fehler")
        elif listener.state == "ok":
            self.warned = False

    def choose_mic(self, name):
        self.mic_name.set(name)
        self.cfg["mikrofon_name"] = "" if name == DEFAULT_MIC else name
        config.save(self.cfg)
        self.warned = False
        self.listener.use(self.cfg["mikrofon_name"])

    def mic_settings(self):
        if sys.platform == "win32":
            import os
            os.startfile("ms-settings:privacy-microphone")

    def show(self, text, tag=""):
        def add():
            self.log.config(state="normal")
            self.log.insert("end", text + "\n\n", tag)
            self.log.config(state="disabled")
            self.log.see("end")
        self.ui.put(add)

    # ---------- Erlaubnis ----------
    def ask(self, question, detail=""):
        event, reply = threading.Event(), [False]

        def open_question():
            self.pending = (event, reply)
            self.q_text.config(text=question)
            self.q_detail.config(state="normal")
            self.q_detail.delete("1.0", "end")
            self.q_detail.insert("1.0", detail)
            self.q_detail.config(state="disabled")
            self.question.pack(fill="x", padx=12, before=self.log)
            self.root.deiconify()
            self.root.lift()

        self.ui.put(open_question)
        self.say(question)
        event.wait(90)  # keine Antwort = Nein
        self.ui.put(self._close_question)
        return reply[0]

    def answer(self, ok: bool):
        if self.pending:
            event, reply = self.pending
            reply[0] = ok
            self.pending = None
            event.set()

    def _close_question(self):
        self.pending = None
        self.question.pack_forget()
        if self.hidden:
            self.root.withdraw()  # nach der Antwort wieder verschwinden

    # ---------- Sprache ----------
    def _start_speech(self):
        try:
            from .speech import Listener, Voice
            self.voice = Voice(self.cfg["sprechtempo"])
            self.listener = Listener(self.heard, self.voice.speaking.is_set, lambda e: self.show(e, "fehler"),
                                     self.cfg["mikrofon_name"])
            if self.cfg["mikrofon"]:
                self.listener.enabled.set()
            self.listener.start()
            self.ui.put(self._mic_label)
            if "--aktualisiert" in sys.argv:
                self.announce("Ich habe mich aktualisiert.")
            elif self.greet:
                self.say("Ich bin bereit.")
        except Exception as e:
            self.show(f"Sprache geht nicht, Tippen schon: {e}", "fehler")

    def _mic_label(self):
        on = self.mic_on()
        self.mic.config(text=f"Mikrofon: {'an' if on else 'aus'}")

    def toggle_mic(self):
        if self.listener:
            e = self.listener.enabled
            e.clear() if e.is_set() else e.set()
            self._mic_label()

    # ---------- Stimme anlernen ----------
    def train(self):
        if not self.mic_on():
            return self.show("Mach zuerst das Mikrofon an.", "fehler")
        self.cfg["rufname"], self.training = [], 3
        self.announce("Sag jetzt dreimal nur Jarvis, mit einer kurzen Pause dazwischen.")
        self.root.after(45_000, self._train_timeout)

    def _train_timeout(self):
        if self.training:
            self._train_done()

    def _learn(self, text):
        from .speech import learnable, split_wake
        name = learnable(text)
        self.show(f"Gehört: {text}", "du")
        if name and not split_wake(text)[0] and name not in self.cfg["rufname"]:
            self.cfg["rufname"].append(name)
        self.training -= 1
        if not self.training:
            self._train_done()

    def _train_done(self):
        self.training = 0
        config.save(self.cfg)
        self.announce("Danke, ich habe mir gemerkt, wie du mich rufst.")

    def say(self, text):
        if self.voice and self.cfg["stimme"]:
            self.voice.say(text)

    def heard(self, text):
        """Text vom Mikrofon. Ohne „Jarvis“ wird er nur kurz angezeigt."""
        from .speech import split_wake, yes_no
        self.ui.put(lambda: self.heard_text.config(text=f"Verstanden: {text[:120]}"))  # nur Anzeige, nicht gespeichert
        if self.training:
            return self._learn(text)
        called, command = split_wake(text, self.cfg["rufname"])
        if self.pending:
            decision = yes_no(command)
            if decision is not None:
                self.ui.put(lambda: self.answer(decision))
            return
        if self.busy:
            if called and command.lower().startswith(("stop", "abbrech", "halt")):
                self.stop()
            return
        if not called and time.monotonic() > self.follow_until:
            return
        if command:
            self.submit(command)
        elif called:
            self.follow_until = time.monotonic() + self.cfg["nachfrage_sekunden"]
            threading.Thread(target=self._ask_back, daemon=True).start()

    def _ask_back(self):
        """„Ja?“ nur, wenn der Nutzer nicht schon weiterredet: Beim Sprechen ist das Mikrofon taub."""
        until = self.follow_until
        time.sleep(0.8)
        if not (self.busy or self.follow_until != until or self.listener and self.listener.talking):
            self.say("Ja?")

    # ---------- Ablauf ----------
    def _typed(self, _):
        text = self.entry.get().strip()
        if text and not self.busy:
            self.entry.delete(0, "end")
            self.submit(text)

    def submit(self, text):
        self.busy = True
        self.show(f"Du: {text}", "du")
        self.jobs.put(text)

    def _worker(self):
        while True:
            text = self.jobs.get()
            self.state, self.action = "denke", ""
            window = re.fullmatch(r"(?:zeig|versteck)e? dich\W*", text.strip().lower())
            if window:
                self.ui.put(self.reveal if text.lower().startswith("zeig") else self.hide)
                self.state, self.busy = "bereit", False
                continue
            self.box.new_task()
            try:
                if re.fullmatch(r"(update|aktualisiere?) dich( jetzt)?|(gibt es|hast du|such nach|mach) (ein(em)? )?updates?",
                                re.sub(r"[.!?,]", "", text).strip().lower()):
                    if not self.fetch_update():
                        self.show("Jarvis: Ich bin schon auf dem neuesten Stand.")
                        self.say("Ich bin schon auf dem neuesten Stand.")
                    continue
                # Mitten im Gespräch gehört "ja, mach das" zu Claude, einfache Befehle gehen trotzdem direkt.
                reply = self.minecraft(text) or quick(text, self.box.pc, self.timer) or self.brain.ask(text, config.notes())
                if reply:
                    self.show(f"Jarvis: {reply}")
                    self.state = "spreche"
                    self.say(reply)
            except BrainError as e:
                self.show(str(e), "fehler")
            except Exception as e:
                self.show(f"Fehler: {type(e).__name__}: {e}", "fehler")
            finally:
                self.state, self.busy = "bereit", False
                self.follow_until = time.monotonic() + self.cfg["nachfrage_sekunden"]

    def stop(self):
        self.box.stopped.set()
        self.answer(False)
        if self.voice:
            self.voice.stop()
        threading.Thread(target=self.brain.stop, daemon=True).start()

    def quit(self):
        self.box.stopped.set()
        self.answer(False)
        self.brain.cleanup()
        if self.tray:
            self.tray.stop()
        self.server.shutdown()
        self.closed = True  # _tick räumt das Fenster weg


def main(single):
    desktop.init_dpi()
    root = tk.Tk()
    App(root, config.load(), speech="--ohne-sprache" not in sys.argv, hidden="--versteckt" in sys.argv, single=single)
    root.mainloop()
