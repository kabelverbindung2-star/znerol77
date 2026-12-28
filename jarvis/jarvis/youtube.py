"""„Spiel irgendein YouTube-Video in Opera“: sucht ein Video und öffnet es direkt. Ohne Claude, ohne Konto."""
import json
import random
import re
import urllib.request
from urllib.parse import quote_plus

SEARCH = "https://www.youtube.com/results?search_query="
ANY = ["lustige Tiere", "Minecraft Bauen", "Natur Doku", "Weltraum Doku", "Lifehacks", "Domino Rekord",
       "unglaubliche Maschinen", "lustige Katzen", "Experimente", "Achterbahn Fahrt"]
VIDEO = re.compile(r'"videoRenderer":\{"videoId":"([\w-]{11})".{0,3000}?"title":\{"runs":\[\{"text":("(?:[^"\\]|\\.)*")',
                   re.S)
FILLER = (r"\b(jetzt|mal|bitte|mir|uns|doch|einfach|irgend\w*|ein|eine|einen|jeden|das|den|die|der|von|vom|über|zu|zum|ab|an|"
          r"auf|bei|aus|video|videos|youtube|youtube-video|youtubevideo|abspielen|computer|meinem|random|zufälliges)\b")


def parse(html: str) -> list[tuple[str, str]]:
    return [(m[1], json.loads(m[2])) for m in VIDEO.finditer(html)]


def search(query: str) -> list[tuple[str, str]]:
    request = urllib.request.Request(SEARCH + quote_plus(query), headers={
        "User-Agent": "Mozilla/5.0 (Windows NT 10.0; Win64; x64)", "Accept-Language": "de",
        "Cookie": "SOCS=CAI"})  # sonst kommt in Europa nur die Cookie-Seite
    with urllib.request.urlopen(request, timeout=8) as r:
        return parse(r.read(3_000_000).decode("utf-8", "replace"))


def play(pc, query="", browser="", find=search) -> str:
    """Öffnet ein passendes Video, ohne Suchwort irgendeins."""
    wanted = query.strip() or random.choice(ANY)
    try:
        videos = find(wanted)
    except (OSError, ValueError):
        videos = []
    if not videos:
        pc.open_url(SEARCH + quote_plus(wanted), browser)
        return f"Ich konnte kein Video direkt starten, deshalb ist die Suche nach {wanted} offen."
    video, title = videos[0] if query.strip() else random.choice(videos[:8])
    pc.open_url(f"https://www.youtube.com/watch?v={video}", browser)
    return f"Ich spiele: {title}"


def spoken(t: str) -> tuple[str, str] | None:
    """Kleingeschriebener Satz ohne Satzzeichen -> (Suchwort, Browser), sonst None."""
    t = re.sub(r"\byou ?tube?\b", "youtube", t.replace("-", " "))
    if not re.match(r"(spiele?|mach|starte|zeige?|öffe?ne)\b", t) or not re.search(r"video|youtube", t):
        return None
    if re.search(r"\b(und|dann|danach|such\w*|aus|kanal|pausier\w*|leiser|lauter|kleiner|größer)\b", t):
        return None
    if re.fullmatch(r"(öffe?ne|starte)( mal)? youtube( in \w+)?", t):
        return None
    browser = ""
    if m := re.search(r"\b(?:in|im|mit) (?:dem )?(opera(?: gx)?|chrome|google chrome|edge|firefox|brave|vivaldi)\b", t):
        browser, t = m[1], t[:m.start()] + t[m.end():]
    t = re.sub(r"^\w+ ", "", t)
    return re.sub(r"\s+", " ", re.sub(FILLER, " ", t)).strip(), browser
