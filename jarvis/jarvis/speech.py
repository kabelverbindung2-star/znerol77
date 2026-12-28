"""Zuhören und Sprechen. Läuft komplett auf diesem PC, kein Ton geht ins Internet."""
import queue
import re
import threading
import time

import numpy as np
import sherpa_onnx

from . import models

RATE = 16000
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


class Recognizer:
    def __init__(self):
        p = models.ensure() / models.STT
        self.engine = sherpa_onnx.OfflineRecognizer.from_transducer(
            encoder=str(p / "encoder.int8.onnx"), decoder=str(p / "decoder.int8.onnx"),
            joiner=str(p / "joiner.int8.onnx"), tokens=str(p / "tokens.txt"),
            model_type="nemo_transducer", num_threads=4)

    def text(self, samples) -> str:
        stream = self.engine.create_stream()
        stream.accept_waveform(RATE, samples)
        self.engine.decode_stream(stream)
        return stream.result.text.strip()


def make_vad():
    cfg = sherpa_onnx.VadModelConfig()
    cfg.silero_vad.model = str(models.ensure() / "silero_vad.onnx")
    cfg.silero_vad.threshold = 0.5
    cfg.silero_vad.min_silence_duration = 0.7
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


class Listener(threading.Thread):
    """Mikrofon -> Sprachpausen erkennen -> Text -> on_text(text)."""

    def __init__(self, on_text, muted, on_error):
        super().__init__(daemon=True)
        self.on_text, self.muted, self.on_error = on_text, muted, on_error
        self.enabled = threading.Event()
        self.recognizer = None

    def run(self):
        import sounddevice as sd
        failed = 0
        while True:
            try:
                self._listen(sd)
            except Exception as e:  # z. B. kein Mikrofon: Tippen geht trotzdem weiter
                failed += 1
                if failed == 3:
                    self.on_error(f"Mikrofon geht nicht, ich versuche es weiter: {e}")
                time.sleep(5 if failed < 12 else 60)
                if not self.muted():  # nie, während gerade gesprochen wird
                    sd._terminate()  # Geräteliste neu lesen, sonst wird ein neues Mikrofon nie gefunden
                    sd._initialize()

    def _listen(self, sd):
        if not self.recognizer:
            self.recognizer = Recognizer()
        recognizer, vad = self.recognizer, make_vad()
        chunks = queue.Queue()

        def callback(data, *_):
            chunks.put(data[:, 0].copy())

        with sd.InputStream(samplerate=RATE, channels=1, dtype="float32", blocksize=512, callback=callback):
            while True:
                chunk = chunks.get(timeout=5)  # kein Ton mehr: Mikrofon wurde abgezogen
                if not self.enabled.is_set() or self.muted():
                    vad.reset()
                    continue
                vad.accept_waveform(chunk)
                while not vad.empty():
                    samples = np.array(vad.front.samples, dtype=np.float32)
                    vad.pop()
                    if text := recognizer.text(samples):
                        self.on_text(text)
