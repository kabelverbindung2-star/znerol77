"""Einfache Befehle sofort und ohne Claude (schnell und kostenlos). None = Claude soll ran."""
import re
import time
from urllib.parse import quote_plus

from . import config, desktop, youtube
from .tools import MEDIA

MUSIC = [(r"(mach\w* )?(die |das |den )?(musik |ton |lautst\w+ )?lauter", "lauter"),
         (r"(mach\w* )?(die |das |den )?(musik |ton |lautst\w+ )?leiser?", "leiser"),
         (r"(ton aus|stumm|stumm schalten)", "stumm"), (r"(musik )?paus\w*|musik (aus|stopp?)", "pause"),
         (r"(musik )?weiter|musik an", "weiter"), (r"n(ä|ae)chste[sr]? (lied|song|titel)", "naechstes"),
         (r"(vorheriges|letztes) (lied|song|titel)", "vorheriges")]
SITES = {"youtube": "https://www.youtube.com", "google": "https://www.google.de", "gmail": "https://mail.google.com",
         "wikipedia": "https://de.wikipedia.org", "netflix": "https://www.netflix.com",
         "twitch": "https://www.twitch.tv", "amazon": "https://www.amazon.de", "github": "https://github.com",
         "claude": "https://claude.ai", "google maps": "https://maps.google.de"}
SEARCH = {"youtube": "https://www.youtube.com/results?search_query=", "google": "https://www.google.de/search?q=",
          "wikipedia": "https://de.wikipedia.org/w/index.php?search=", "amazon": "https://www.amazon.de/s?k="}
WORDS = {w: i for i, w in enumerate("null eins zwei drei vier fünf sechs sieben acht neun zehn elf zwölf dreizehn "
                                    "vierzehn fünfzehn sechzehn siebzehn achtzehn neunzehn zwanzig".split())}
WORDS |= {"ein": 1, "eine": 1, "einen": 1, "einer": 1, "fünfundzwanzig": 25, "dreißig": 30, "vierzig": 40,
          "fünfundvierzig": 45, "fünfzig": 50, "sechzig": 60, "neunzig": 90}
UNITS = {"sekunde": 1, "minute": 60, "stunde": 3600}
DAYS = ["Montag", "Dienstag", "Mittwoch", "Donnerstag", "Freitag", "Samstag", "Sonntag"]
MONTHS = ["Januar", "Februar", "März", "April", "Mai", "Juni", "Juli", "August", "September", "Oktober", "November",
          "Dezember"]


class Done(str):
    """Etwas wurde gemacht, das der Nutzer selbst sieht. Darüber redet Jarvis nicht."""


def duration(t: str):
    """„fünf Minuten“ -> (300, „fünf Minuten“), sonst None"""
    if "halbe stunde" in t or "halben stunde" in t:
        return 1800, "eine halbe Stunde"
    m = re.search(r"\b(\w+) (sekunde|minute|stunde)n?\b", t)
    number = m and (int(m[1]) if m[1].isdecimal() else WORDS.get(m[1]))
    if not number:
        return None
    return number * UNITS[m[2]], f"{m[1]} {m[2].capitalize()}{'n' if number > 1 else ''}"


def quick(text: str, pc=desktop, timer=None):
    original = re.sub(r"\s+", " ", text).strip().rstrip(".!?")
    t = re.sub(r"\s+", " ", re.sub(r"[.!?,]", " ", text)).strip().lower()
    t = re.sub(r"^(bitte|kannst du( bitte)?|könntest du( bitte)?) | bitte$", "", t)
    if re.fullmatch(r"wie sp(ä|ae)t ist es|wie viel uhr ist es", t):
        now = time.localtime()
        return f"Es ist {now.tm_hour} Uhr {now.tm_min or ''}".strip() + "."
    if re.fullmatch(r"welcher tag ist heute|welches datum (ist|haben wir) heute|(was|welchen tag) haben wir heute", t):
        now = time.localtime()
        return f"Heute ist {DAYS[now.tm_wday]}, der {now.tm_mday}. {MONTHS[now.tm_mon - 1]}."

    if m := re.match(r"merk[et]? (?:dir|ihr)(?: bitte)?[,:]?(?: dass)? (.+)", original, re.I):
        config.notes(config.notes() + [m[1]])
        return Done("Gemerkt.")
    if re.fullmatch(r"was hast du dir (alles )?gemerkt", t):
        return "Gemerkt habe ich mir: " + ". ".join(config.notes()) + "." if config.notes() else "Noch nichts."
    if re.fullmatch(r"vergiss alles( was du dir gemerkt hast)?", t):
        config.notes([])
        return Done("Ich habe alles vergessen.")

    if timer and re.search(r"\b(timer|wecker|erinnere? mich)\b", t) and " um " not in t and (d := duration(t)):
        about = re.search(r"\b(?:daran )?(?:an|dass) (.+)$", original) if "erinner" in t else None
        timer(d[0], about[1] if about else "")
        return Done(f"Timer läuft: {d[1]}.")

    for pattern, action in MUSIC:
        if re.fullmatch(pattern, t):
            key, times = MEDIA[action]
            for _ in range(times):
                pc.press([key])
            return Done("Okay.")

    if video := youtube.spoken(t):
        try:
            return Done(youtube.play(pc, *video))
        except desktop.DesktopError as e:
            return str(e)

    # „such auf YouTube nach Katzen“, „google nach Katzen“, „such Katzen auf YouTube“
    m = (re.fullmatch(r"(?:suche?|schau)(?: mal)?(?: (?:auf|bei|in) (?P<s>\w+))? nach (?P<q>.+)", t)
         or re.fullmatch(r"google(?: mal)?(?: nach)? (?P<q>.+)", t))
    if m:
        site, query = m.groupdict().get("s") or "google", m["q"]
        if tail := re.fullmatch(r"(.+) (?:auf|bei) (\w+)", query):
            if tail[2] in SEARCH:
                query, site = tail[1], tail[2]
        if site in SEARCH and not re.search(r"\b(und|dann|datei\w*|ordner|computer|pc)\b", query):
            pc.open_url(SEARCH[site] + quote_plus(query), "")
            return Done(f"Ich suche auf {site.capitalize()} nach {query}.")
        return None

    m = (re.fullmatch(r"(?:öffe?ne|starte|mach)(?: mal)?(?: den| die| das)? (.+?)(?: auf)?", t)
         or re.fullmatch(r"(.+) (?:öffnen|starten)", t))
    if not m:
        return None
    if t.startswith("mach") and not t.endswith((" auf", " öffnen")):
        return None
    want = m[1]
    if b := re.fullmatch(r"(.+) (?:in|mit) (\w+)", want):
        if b[1] in SITES:
            try:
                return Done(pc.open_url(SITES[b[1]], b[2]))
            except desktop.DesktopError:
                return None
    # „öffne X und ...“ ist mehr als ein Schritt, das übernimmt Claude
    if re.search(r"\b(und|dann|auf|mit|in|im|datei|ordner)\b", want):
        return None
    try:
        return Done(pc.open_app(want))
    except desktop.DesktopError:
        if want in SITES:
            pc.open_url(SITES[want], "")
            return Done(f"{want.capitalize()} wird geöffnet.")
        return None
