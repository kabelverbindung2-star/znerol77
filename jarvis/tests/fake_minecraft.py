"""Nachgebautes Minecraft-Fenster für den Windows-Test. Startet im Pausenmenü wie nach einem Fensterwechsel."""
import sys
import tkinter as tk

root = tk.Tk()
root.title("Minecraft* 26.2 - Einzelspieler")
root.geometry("900x600+0+0")
root.update()
root.event_generate("<Motion>", warp=True, x=450, y=300)
state = {"modus": "pause", "text": ""}


def log(text):
    with open(sys.argv[1], "a", encoding="utf-8") as f:
        f.write(f"[12:00:00] [Render thread/INFO]: [System] [CHAT] [Hol-Bot] {text}\n")


def switch(mode):
    state["modus"] = mode
    root.config(cursor="none" if mode == "spiel" else "arrow")
    root.update_idletasks()
    # Minecraft fängt die Maus ein und versteckt sie sofort. Tk tut das erst bei einer Bewegung.
    import ctypes
    x, y = root.winfo_rootx() + 300, root.winfo_rooty() + 200
    ctypes.windll.user32.SetCursorPos(x, y)
    root.after(50, lambda: ctypes.windll.user32.SetCursorPos(x + 3, y + 3))
    print("Spiel-Modus:", mode, flush=True)


def key(e):
    print("Spiel bekommt Taste:", e.keysym, flush=True)
    if state["modus"] == "chat":
        if e.keysym == "Return":
            log("Auftrag: " + state["text"])
            root.after(2500, lambda: log("Fertig: Eisenrüstung ist im Inventar."))
            state["text"] = ""
            switch("spiel")
        elif e.char and e.char.isprintable():
            state["text"] += e.char
    elif e.keysym == "Escape":
        switch("spiel" if state["modus"] == "pause" else "pause")
    elif e.keysym == "t" and state["modus"] == "spiel":
        switch("chat")


root.bind("<Key>", key)
root.mainloop()
