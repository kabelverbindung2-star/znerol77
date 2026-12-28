"""Nachgebautes Minecraft für den Windows-Test, mit GLFW wie das echte Spiel. Startet im Pausenmenü."""
import sys
import threading

import glfw

glfw.init()
glfw.window_hint(glfw.CLIENT_API, glfw.NO_API)  # ohne Grafikkarte
win = glfw.create_window(900, 600, "Minecraft* 26.2 - Einzelspieler", None, None)
state = {"modus": "pause", "text": ""}


def log(text):
    with open(sys.argv[1], "a", encoding="utf-8") as f:
        f.write(f"[12:00:00] [Render thread/INFO]: [System] [CHAT] [Hol-Bot] {text}\n")


def switch(mode):
    state["modus"] = mode
    glfw.set_input_mode(win, glfw.CURSOR, glfw.CURSOR_DISABLED if mode == "spiel" else glfw.CURSOR_NORMAL)
    print("Spiel-Modus:", mode, flush=True)


def key(_, code, scancode, action, mods):
    if action != glfw.PRESS:
        return
    if state["modus"] == "chat":
        if code == glfw.KEY_ENTER:
            log("Auftrag: " + state["text"])
            threading.Timer(2.5, log, ["Fertig: Eisenrüstung ist im Inventar."]).start()
            state["text"] = ""
            switch("spiel")
    elif code == glfw.KEY_ESCAPE:
        switch("spiel" if state["modus"] == "pause" else "pause")
    elif code == glfw.KEY_T and state["modus"] == "spiel":
        switch("chat")
        state["neu"] = True  # wie im echten Spiel: das t selbst landet nicht im Chat


def char(_, codepoint):
    if state["modus"] == "chat":
        if state.pop("neu", False) and codepoint == ord("t"):
            return
        state["text"] += chr(codepoint)


glfw.set_key_callback(win, key)
glfw.set_char_callback(win, char)
while not glfw.window_should_close(win):
    glfw.wait_events_timeout(0.02)
