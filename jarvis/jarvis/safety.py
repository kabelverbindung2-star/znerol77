"""Feste Sperren. Sie gelten immer, egal was Claude vorhat."""
import re

MONEY_WINDOW = re.compile(
    r"\b(online)?-?bank(ing)?\b|sparkasse|volksbank|raiffeisen|commerzbank|postbank|targobank|santander|"
    r"\b(ing|dkb|n26|comdirect|revolut|klarna|paypal|stripe|trade republic|binance|coinbase|bitpanda)\b|"
    r"\b(checkout|zur kasse|kasse|bezahlen|bezahlung|zahlung\w*|payment)\b|"
    r"\b(1password|bitwarden|keepass\w*|lastpass|dashlane|passwörter|passwords?|passwort-?manager)\b", re.I)
BUY = re.compile(r"\b(kaufen|jetzt kaufen|bestellen|kostenpflichtig|bezahlen|zahlen|überweisen|buy|purchase|"
                 r"pay|place order|checkout|zur kasse|abonnieren und|subscribe and pay)\b", re.I)
FINAL = re.compile(r"\b(\w*senden|abschicken|send|submit|posten|veröffentlichen|publish|post|tweet|löschen|delete|"
                   r"entfernen|remove|formatieren|format|deinstallieren|uninstall|zurücksetzen|reset|abmelden|"
                   r"log ?out|sign out)\b", re.I)
CHAT = {"discord.exe", "whatsapp.exe", "whatsapp.root.exe", "telegram.exe", "signal.exe", "slack.exe", "teams.exe",
        "ms-teams.exe", "outlook.exe", "olk.exe", "thunderbird.exe", "skype.exe"}
# Online-Spiele mit Anti-Cheat: Steuerung durch ein Programm kann das Konto sperren.
ONLINE_GAMES = re.compile(r"^(cs2|csgo|valorant.*|fortnite.*|r5apex.*|rustclient|robloxplayer.*|cod.*|bf\d+.*|"
                          r"overwatch|league of legends|leagueclient.*|dota2|rocketleague|gta5.*|fivem.*|"
                          r"escapefromtarkov|pubg.*|tslgame|rainbowsix.*|genshinimpact|destiny2|eafc.*|fc2\d)\.exe$", re.I)


def money_window(title: str) -> bool:
    return bool(MONEY_WINDOW.search(title or ""))
