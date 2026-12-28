"""Startet Jarvis ohne schwarzes Fenster und zeigt Startfehler an."""
import os
import sys
import traceback

os.chdir(os.path.dirname(os.path.abspath(__file__)))
sys.path.insert(0, os.getcwd())
try:
    from jarvis.app import main
    main()
except Exception:
    from tkinter import messagebox
    messagebox.showerror("Jarvis startet nicht", traceback.format_exc()[-1500:])
