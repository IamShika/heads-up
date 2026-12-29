"""Checks what the speech model hears, using computer-made voices.

Usage: python3 tools/check_speech.py MODEL_DIR
Needs: pip install vosk, plus flite and espeak-ng.
"""
import json, re, subprocess, sys, tempfile, wave
from pathlib import Path
from vosk import KaldiRecognizer, Model, SetLogLevel

VOICES = ["flite:slt", "flite:rms", "flite:awb", "espeak:en-us", "espeak:en-gb"]
COMMANDS = ["screenshot", "take a screenshot", "go back", "go home", "scroll down", "scroll up", "wrong app"]
APPS = ["TikTok", "YouTube", "Facebook", "Messenger", "Instagram", "WhatsApp", "Spotify", "CapCut", "Shopee",
        "Lazada", "Roblox", "Discord", "Telegram", "Camera", "Chrome", "Gmail", "Netflix", "Settings"]
NOT_WAKE = ["what's up with you today", "he hit his head on the shelf", "let's head up the stairs", "heads or tails",
            "the weather is nice this morning", "I need to pick up some milk", "head over to the shop",
            "hats are on sale", "please hurry up", "can you turn the music down", "keep your head up", "what a heads up display"]
# Adding "head up" as a decoy stops some false wakes but missed the real phrase in 2 of 5 voices.
# A false wake does nothing without a command, so missing the user is worse.
WAKE = json.dumps(["heads up", "[unk]"])
FIXED = ["screenshot", "screen shot", "take a screenshot", "go back", "go home", "scroll down", "scroll up", "wrong app"]


def spoken(label):
    """TikTok can be said as one word or as two: tiktok, tik tok."""
    split = re.sub(r"(?<=[a-z])(?=[A-Z])", " ", label).lower()
    return {split, split.replace(" ", "")}


COMMAND = json.dumps(FIXED + ["open"] + [f"open {name}" for app in APPS for name in sorted(spoken(app))] + ["[unk]"])


def speak(text, voice, folder):
    engine, name = voice.split(":")
    raw, out = folder / "raw.wav", folder / "out.wav"
    if engine == "flite":
        subprocess.run(["flite", "-voice", name, "-t", text, "-o", str(raw)], check=True)
    else:
        subprocess.run(["espeak-ng", "-v", name, "-s", "150", "-w", str(raw), text], check=True)
    subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-i", str(raw), "-af", "adelay=500,apad=pad_dur=1",
                    "-ar", "16000", "-ac", "1", str(out)], check=True)
    with wave.open(str(out)) as f:
        return f.readframes(f.getnframes())


def hear(model, audio, grammar=None):
    """Returns the heard words, each with its end time in seconds."""
    recognizer = KaldiRecognizer(model, 16000, grammar) if grammar else KaldiRecognizer(model, 16000)
    recognizer.SetWords(True)
    words = []
    for i in range(0, len(audio), 3200):
        if recognizer.AcceptWaveform(audio[i:i + 3200]):
            words += json.loads(recognizer.Result()).get("result", [])
    return words + json.loads(recognizer.FinalResult()).get("result", [])


def text_of(words):
    return " ".join(w["word"] for w in words)


def hear_command(model, audio):
    """Known commands and app names first. A strange name after "open" is heard again with every word allowed."""
    words = hear(model, audio, COMMAND)
    text = text_of(words)
    if words and words[0]["word"] == "open" and (len(words) == 1 or "[unk]" in text):
        rest = audio[int(words[0]["end"] * 16000) * 2:]
        return "open ~" + text_of(hear(model, rest))
    return text


def main():
    SetLogLevel(-1)
    model = Model(sys.argv[1])
    with tempfile.TemporaryDirectory() as tmp:
        folder = Path(tmp)
        print("WAKE PHRASE")
        for v in VOICES:
            heard = text_of(hear(model, speak("heads up", v, folder), WAKE))
            print(f"  {'hit ' if 'heads up' in heard else 'MISS'} {v}: {heard!r}")
        print("ORDINARY TALK (must not wake)")
        for text in NOT_WAKE:
            bad = [v for v in VOICES if "heads up" in text_of(hear(model, speak(text, v, folder), WAKE))]
            print(f"  {'FALSE WAKE ' + str(bad) if bad else 'ok'}: {text}")
        for title, prefix, items in (("COMMANDS", "", COMMANDS), ("APPS", "open ", APPS)):
            print(title)
            for item in items:
                print(f"  {item}: {[hear_command(model, speak(prefix + item, v, folder)) for v in VOICES]}")


main()
