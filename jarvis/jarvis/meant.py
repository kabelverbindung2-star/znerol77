"""Macht aus typischen Hörfehlern wieder das, was gemeint war: „Öffne Opa“ -> „Öffne Opera“."""
import re
from difflib import SequenceMatcher

# Kurze Befehle, die jeder sagt. Klingt etwas fast genauso, ist es wohl das.
PHRASES = ["Schließ das Fenster", "Mach die Musik leiser", "Mach die Musik lauter", "Mach lauter", "Mach leiser",
           "Musik Pause", "Musik weiter", "Nächstes Lied", "Wie spät ist es", "Welcher Tag ist heute",
           "Klick auf Anmelden", "Zeig dich", "Versteck dich", "Ton aus"]
VERBS = r"(?:öffne|starte|spiele?|mach|zock|geh in|geh zu|wechsle zu|schließe?|in|mit|auf)"
CRAFT = re.compile(r"\b(?:mein[er]?|mine|mein|mir|main|in|mit|nein|eine|neun|my|mini)[ -]?(?:die |der )?[kc]r[ae]f[td]\b", re.I)
SOUNDS = [(r"sch|ch|sh|tsch", "8"), (r"ph|f|v|w", "3"), (r"[dt]", "2"), (r"[bp]", "1"), (r"[gkqcx]", "4"),
          (r"[szß]", "8"), (r"[mn]", "6"), (r"l", "5"), (r"r", "7"), (r"[aeiouäöüyjh ]", "")]


ALIAS = {"opa": "Opera", "oma": "Opera", "opel": "Opera", "oper": "Opera", "discount": "Discord", "diskurs": "Discord",
         "steh im": "Steam", "stim": "Steam"}


def sound(text: str) -> str:
    """Grobe Lautschrift nach der Idee der Kölner Phonetik: gleich klingende Buchstaben werden gleich."""
    text = text.lower()
    for letters, code in SOUNDS:
        text = re.sub(letters, code, text)
    return re.sub(r"(\d)\1+", r"\1", text)


def alike(a: str, b: str) -> float:
    """0 = klingt anders, 1 = klingt gleich"""
    a, b = a.lower(), b.lower()
    letters = SequenceMatcher(None, a, b, autojunk=False).ratio()
    tones = SequenceMatcher(None, sound(a), sound(b), autojunk=False).ratio()
    return 0.6 * letters + 0.4 * tones


def names(apps) -> list[str]:
    """„Opera GX-Browser“ sagt man als „Opera“."""
    short = {re.split(r"[\s\-_(]+", a.strip())[0] for a in apps} | {a.strip() for a in apps}
    return sorted(n for n in short if len(n) >= 4 and not n.lower().startswith(("microsoft", "windows", "unins", "deinst")))


def correct(text: str, apps=()) -> str:
    """Nur vorsichtig ändern: Was unklar bleibt, versteht Claude aus dem Zusammenhang."""
    text = CRAFT.sub("Minecraft", text) if re.match(r"\W*" + VERBS + r"\b", text, re.I) else text
    plain = re.sub(r"[^\w\s]", "", text).lower().strip()
    if plain and len(plain.split()) <= 6:
        best = max(PHRASES, key=lambda p: alike(plain, p))
        same_length = abs(len(plain.split()) - len(best.split())) <= 1
        if plain != best.lower() and same_length and alike(plain, best) >= 0.8:
            return best
    text = re.sub(r"\b(in|mit) (umpa|umpara|opa|oper|opel|oma|oprah|operal|opera war)\b(?=\W*$)", r"\1 Opera", text, flags=re.I)
    known = names(apps)
    if m := re.fullmatch(r"(\W*(?:öffne|starte)\s+(?:mal\s+)?)([\w\- ]+?)(\W*)", text, re.I):
        want = m[2]
        if (alias := ALIAS.get(want.lower())) and any(k.lower().startswith(alias.lower()) for k in known):
            return m[1] + alias + m[3]
        said = any(re.search(rf"\b{re.escape(want)}\b", k, re.I) for k in known)
        if known and not said and len(want.split()) == 1:
            best = max(known, key=lambda k: alike(want, k))
            if alike(want, best) >= 0.74:
                return m[1] + best + m[3]
    return text
