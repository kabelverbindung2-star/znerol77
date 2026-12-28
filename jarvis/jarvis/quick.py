"""Einfache Befehle sofort und ohne Claude (schnell und kostenlos). None = Claude soll ran."""
import re
import time

from . import desktop
from .tools import MEDIA

MUSIC = [(r"(mach\w* )?(die |das )?(musik |lautst\w+ )?lauter", "lauter"),
         (r"(mach\w* )?(die |das )?(musik |lautst\w+ )?leiser?", "leiser"),
         (r"(ton aus|stumm|stumm schalten)", "stumm"), (r"(musik )?paus\w*|musik (aus|stopp?)", "pause"),
         (r"(musik )?weiter|musik an", "weiter"), (r"n(ä|ae)chste[sr]? (lied|song|titel)", "naechstes"),
         (r"(vorheriges|letztes) (lied|song|titel)", "vorheriges")]


def quick(text: str, pc=desktop):
    t = re.sub(r"\s+", " ", re.sub(r"[.!?,]", " ", text)).strip().lower()
    t = re.sub(r"^bitte | bitte$", "", t)
    if re.fullmatch(r"wie sp(ä|ae)t ist es|wie viel uhr ist es", t):
        return time.strftime("Es ist %H Uhr %M.").replace(" 0", " ")
    for pattern, action in MUSIC:
        if re.fullmatch(pattern, t):
            key, times = MEDIA[action]
            for _ in range(times):
                pc.press([key])
            return "Okay."
    m = (re.fullmatch(r"(?:öffne|starte)(?: mal)?(?: den| die| das)? (.+)", t)
         or re.fullmatch(r"(?:mach )?(.+) (?:öffnen|starten)", t))
    # "öffne X und ..." ist mehr als ein Schritt, das übernimmt Claude
    if m and not re.search(r"\b(und|dann|auf|mit|in|im)\b", m[1]):
        try:
            return pc.open_app(m[1])
        except desktop.DesktopError:
            return None
    return None
