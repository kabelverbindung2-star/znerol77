"""Zuhören und Sprechen. Läuft komplett auf diesem PC, kein Ton geht ins Internet."""
import collections
import queue
import re
import threading
import time
from pathlib import Path

import numpy as np
import sherpa_onnx

from . import models

RATE = 16000
PATIENCE = 5
# So schreibt die Spracherkennung "Jarvis": Javis, Yavis, Chavis, Travis, Dervis, Graves, Charis, Hayabis ...
GREETING = r"(?:(?:hey|hei|hi|hai|high|heid|halt|hallo|ok|okay)\W+)?"
WAKE = re.compile(r"^\W*" + GREETING + r"(?:(?:ha)?(?:d?sch|t?sch|schl|sh|dj|ch|th|tr|gr|gl|kl|cl|d|g|j|t|y)[ae]r?"
                  r"(?:v|w|bb?)(?:ie|i|e)[sz]|(?:sch|ch|kl|cl)aris|charles)\b[\s,.!?:;-]*", re.I)
# Zu alltäglich, um sie als "Jarvis" anzulernen
COMMON = {"ja", "yeah", "klar", "nein", "glaube", "glaub", "ich", "das", "der", "die", "und", "hallo", "there", "the",
          "okay", "aber", "also", "was", "wie", "schau", "danke", "bitte"}
YES = re.compile(r"\b(erlaub\w*|ja\W+(mach|bitte|klar|okay))\b", re.I)
NO = re.compile(r"\b(nein|nicht|nee|stop+|abbrechen|abbruch)\b", re.I)


def learnable(text: str) -> str:
    """Wie "Jarvis" bei diesem Nutzer ankommt, oder "" wenn das zu alltäglich oder zu lang ist."""
    words = re.sub(r"[^\w\s]", " ", text.lower()).split()
    if not 1 <= len(words) <= 3 or len("".join(words)) < 4 or words[0] in COMMON or words[-1] in COMMON:
        return ""
    return " ".join(words)


def split_wake(text: str, learned=()):
    """(wurde Jarvis gerufen?, restlicher Befehl)"""
    m = WAKE.match(text)
    for name in learned:
        m = m or re.match(r"\W*" + r"\W+".join(map(re.escape, name.split())) + r"\b[\s,.!?:;-]*", text, re.I)
    return (True, text[m.end():].strip()) if m else (False, text.strip())


def yes_no(text: str):
    """True/False bei klarer Antwort, sonst None. Ein Nein gewinnt immer."""
    if NO.search(text):
        return False
    return True if YES.search(text) else None


def speakable(text: str) -> str:
    text = re.sub(r"```.*?```", " ", text, flags=re.S)
    text = re.sub(r"\[([^\]]+)\]\([^)]+\)", r"\1", text)
    text = re.sub(r"https?://\S+", "", text)
    text = re.sub(r"[*_#`>|]|[\u2190-\u2bff\ufe0f\u200d\U0001f000-\U0001faff]", "", text)  # auch keine Emojis
    return re.sub(r"\s+", " ", text).strip()


# Dieser Satz steht unhörbar vor jedem Befehl. Er stellt die Erkennung auf Deutsch und auf Befehle ein: Ohne ihn wird
# aus „Schließ das Fenster“ leicht „Please the scenes“, weil ihr bei zwei Sekunden Ton der Zusammenhang fehlt.
LEAD = Path(__file__).with_name("vorsatz.npy")


def trimmed(samples, top=0.3):
    """Gleiche Lautstärke für jeden Satz, egal wie leise das Mikrofon ist."""
    peak = float(np.abs(samples).max(initial=0))
    return (samples * min(60.0, top / peak)).astype(np.float32) if peak > 1e-4 else samples


class Recognizer:
    def __init__(self):
        p = models.ensure() / models.STT
        self.lead = np.load(LEAD).astype(np.float32) / 32767
        self.start = len(self.lead) / RATE - 0.3  # erst ab hier zählt der Text
        self.engine = sherpa_onnx.OfflineRecognizer.from_transducer(
            encoder=str(p / "encoder.int8.onnx"), decoder=str(p / "decoder.int8.onnx"),
            joiner=str(p / "joiner.int8.onnx"), tokens=str(p / "tokens.txt"),
            model_type="nemo_transducer", num_threads=4)

    def text(self, samples) -> str:
        stream = self.engine.create_stream()
        stream.accept_waveform(RATE, np.concatenate([self.lead, trimmed(samples), np.zeros(RATE // 2, np.float32)]))
        self.engine.decode_stream(stream)
        r = stream.result
        text = "".join(t for t, at in zip(r.tokens, r.timestamps) if at >= self.start)
        return text.strip().lstrip(".,!? ")


def make_vad():
    cfg = sherpa_onnx.VadModelConfig()
    cfg.silero_vad.model = str(models.ensure() / "silero_vad.onnx")
    cfg.silero_vad.threshold = 0.5
    cfg.silero_vad.min_silence_duration = 0.6
    cfg.silero_vad.min_speech_duration = 0.25
    cfg.silero_vad.max_speech_duration = 20
    cfg.sample_rate = RATE
    return sherpa_onnx.VoiceActivityDetector(cfg, buffer_size_in_seconds=60)


class Voice:
    def __init__(self, speed=1.0):
        p = models.ensure() / models.TTS
        self.speed = speed
        self.engine = sherpa_onnx.OfflineTts(sherpa_onnx.OfflineTtsConfig(
            model=sherpa_onnx.OfflineTtsModelConfig(
                vits=sherpa_onnx.OfflineTtsVitsModelConfig(
                    model=str(next(p.glob("*.onnx"))), tokens=str(p / "tokens.txt"),
                    data_dir=str(p / "espeak-ng-data")),
                num_threads=2)))
        self.speaking = threading.Event()
        self._stop = threading.Event()
        self._one = threading.Lock()  # Timer und Antwort nie gleichzeitig

    def generate(self, text: str):
        audio = self.engine.generate(text, sid=0, speed=self.speed)
        return np.array(audio.samples, dtype=np.float32), audio.sample_rate

    def say(self, text: str):
        import sounddevice as sd
        text = speakable(text)
        if not text:
            return
        with self._one:
            self._say(text, sd)

    def _say(self, text, sd):
        self._stop.clear()
        self.speaking.set()
        try:
            for sentence in re.split(r"(?<=[.!?])\s+", text):
                if self._stop.is_set():
                    break
                samples, rate = self.generate(sentence)
                if len(samples):
                    sd.play(samples, rate)
                    while sd.get_stream().active and not self._stop.wait(0.05):
                        pass
                    sd.stop()
        finally:
            time.sleep(0.2)  # Nachhall nicht als neuen Befehl hören
            self.speaking.clear()

    def stop(self):
        self._stop.set()


def microphones(sd) -> dict[str, int]:
    """Mikrofone der Windows-Standard-Schnittstelle: Name -> Nummer."""
    api = sd.query_hostapis(sd.default.hostapi if sd.default.hostapi is not None else 0)
    return {sd.query_devices(i)["name"]: i for i in api["devices"] if sd.query_devices(i)["max_input_channels"] > 0}


class Gain:
    """Macht leise Mikrofone lauter, damit die Spracherkennung etwas versteht."""

    def __init__(self):
        self.peak = 0.02  # empfindlich anfangen: das erste „Jarvis“ darf nicht verloren gehen

    def __call__(self, chunk):
        loud = float(np.abs(chunk).max(initial=0))
        # Stille unter 0.002 zählt nicht, sonst würde nur das Rauschen verstärkt
        if loud > self.peak:
            self.peak = loud
        elif loud > 0.002:
            self.peak = max(0.02, self.peak * 0.995, loud)  # langsam, sonst wird die Pause nach dem Satz laut
        return np.clip(chunk * min(15.0, max(1.0, 0.3 / self.peak)), -1, 1).astype(np.float32)


class Listener(threading.Thread):
    """Mikrofon -> Sprachpausen erkennen -> Text -> on_text(text)."""

    def __init__(self, on_text, muted, on_error, device=""):
        super().__init__(daemon=True)
        self.on_text, self.muted, self.on_error, self.device = on_text, muted, on_error, device
        self.enabled = threading.Event()
        self.recognizer = None
        self.level, self.state, self.names, self.talking = 0.0, "lädt", [], False
        self.changed = threading.Event()

    def use(self, name):
        self.device = name
        self.changed.set()

    def run(self):
        import sounddevice as sd
        failed = 0
        while True:
            try:
                self._listen(sd)
                failed = 0
            except Exception as e:  # z. B. kein Mikrofon: Tippen geht trotzdem weiter
                self.level, self.state = 0.0, "fehler"
                failed += 1
                if failed == 2:
                    print("Mikrofon:", type(e).__name__, e)
                    self.on_error("Ich finde kein Mikrofon, das geht. Steck eins an oder wähl in den Einstellungen ein "
                                  "anderes. Ich versuche es von selbst weiter.")
                self.changed.wait(5 if failed < 12 else 60)
                if not self.muted():  # nie, während gerade gesprochen wird
                    sd._terminate()  # Geräteliste neu lesen, sonst wird ein neues Mikrofon nie gefunden
                    sd._initialize()

    def _listen(self, sd):
        """Läuft, bis ein anderes Mikrofon gewählt wird."""
        if not self.recognizer:
            self.recognizer = Recognizer()
        self.changed.clear()
        devices = microphones(sd)
        self.names = list(devices)
        recognizer, vad, gain = self.recognizer, make_vad(), Gain()
        chunks = queue.Queue()

        def callback(data, *_):
            chunks.put(data[:, 0].copy())

        with sd.InputStream(samplerate=RATE, channels=1, dtype="float32", blocksize=512, callback=callback,
                            device=devices.get(self.device)):
            quiet_since = time.monotonic()
            past, heard = collections.deque(maxlen=RATE * 24 // 512), 0  # Ton der letzten 24 Sekunden, unverändert
            self.state = "ok"
            while not self.changed.is_set():
                chunk = chunks.get(timeout=PATIENCE)  # kein Ton mehr: Mikrofon wurde abgezogen
                peak = float(np.abs(chunk).max(initial=0))
                self.level = max(peak, self.level * 0.9)
                if peak > 0.0005:
                    quiet_since = time.monotonic()
                # Ein echtes Mikrofon rauscht immer. Völlige Stille heißt gesperrt, stumm oder falsches Gerät.
                self.state = "stumm" if time.monotonic() - quiet_since > 6 else "ok"
                if not self.enabled.is_set() or self.muted():
                    vad.reset()
                    past.clear()
                    heard, self.talking = 0, False
                    continue
                vad.accept_waveform(gain(chunk))
                past.append(chunk)
                heard += len(chunk)
                self.talking = vad.is_speech_detected()
                while not vad.empty():
                    start, length = vad.front.start, len(vad.front.samples)
                    vad.pop()
                    # Der Pausenfinder schneidet den ersten Laut gern ab. Deshalb etwas früher und aus dem Original.
                    sound, first = np.concatenate(past), heard - len(past) * 512
                    begin = max(0, start - first - RATE * 3 // 10)
                    samples = sound[begin:start - first + length + RATE // 10]
                    if text := recognizer.text(samples):
                        self.on_text(text)
