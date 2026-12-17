"""PROTOTYPE (ticket 06), throwaway: does the cloud pipeline hit ~2 s with your voice?

Press Enter to start a Dictation, Enter again to stop (the stop = end of speech).
The same recording goes through every pipeline whose API key is set; each prints
its latency from stop to Cleaned Text, plus the Raw Transcript where there is one.

  pip install sounddevice numpy requests
  $env:GROQ_API_KEY="..."; $env:DEEPGRAM_API_KEY="..."; $env:GEMINI_API_KEY="..."
  python .scratch/voice-dictation/prototype-06/latency.py
"""
import base64, io, os, time, wave
import numpy as np, requests, sounddevice as sd

RATE = 16000  # 16 kHz mono is what speech models want; keeps uploads small
GROQ_STT = "whisper-large-v3-turbo"
GROQ_LLM = os.environ.get("GROQ_LLM", "llama-3.1-8b-instant")
DEEPGRAM_MODEL = "nova-3"
GEMINI_MODEL = os.environ.get("GEMINI_MODEL", "gemini-3.5-flash-lite")

CLEANUP = ("You clean up dictated speech. Remove filler words (um, uh, like, you know), "
           "false starts and repeated words; fix punctuation, capitalisation and obvious "
           "transcription errors. Keep the speaker's words and meaning; do not add, answer "
           "or summarise anything. Output only the cleaned text.")

http = requests.Session()  # keep-alive, as a real app would


def check(r):
    if not r.ok:  # show the provider's reason, e.g. "model does not exist"
        raise RuntimeError(f"{r.status_code} from {r.url}: {r.text[:500]}")


def record():
    input("\nEnter to start speaking (Ctrl+C to quit)...")
    chunks = []
    with sd.InputStream(samplerate=RATE, channels=1, dtype="int16", callback=lambda d, *_: chunks.append(d.copy())):
        input("Recording... Enter to stop.")
    audio = np.concatenate(chunks)
    print(f"Mic peak level: {np.abs(audio).max()} of 32767 (near 0 = mic captured silence)")
    buf = io.BytesIO()
    with wave.open(buf, "wb") as w:
        w.setnchannels(1); w.setsampwidth(2); w.setframerate(RATE)
        w.writeframes(audio.tobytes())
    open(os.path.join(os.path.dirname(__file__), "last-recording.wav"), "wb").write(buf.getvalue())  # listen to check the mic
    return buf.getvalue(), len(audio) / RATE


def groq_clean(raw):
    r = http.post("https://api.groq.com/openai/v1/chat/completions",
                  headers={"Authorization": f"Bearer {os.environ['GROQ_API_KEY']}"},
                  json={"model": GROQ_LLM, "temperature": 0,
                        # gpt-oss thinks before answering; keep that short, it costs latency
                        **({"reasoning_effort": "low"} if "gpt-oss" in GROQ_LLM else {}),
                        "messages": [{"role": "system", "content": CLEANUP}, {"role": "user", "content": raw}]})
    check(r)
    return r.json()["choices"][0]["message"]["content"].strip()


def groq_groq(wav):
    r = http.post("https://api.groq.com/openai/v1/audio/transcriptions",
                  headers={"Authorization": f"Bearer {os.environ['GROQ_API_KEY']}"},
                  files={"file": ("d.wav", wav, "audio/wav")},
                  data={"model": GROQ_STT, "language": "en"})
    check(r)
    raw = r.json()["text"].strip()
    print(f"  [Groq Raw] {raw}")
    return raw, groq_clean(raw)


def deepgram_groq(wav):
    r = http.post("https://api.deepgram.com/v1/listen",
                  params={"model": DEEPGRAM_MODEL, "smart_format": "true", "language": "en"},
                  headers={"Authorization": f"Token {os.environ['DEEPGRAM_API_KEY']}", "Content-Type": "audio/wav"},
                  data=wav)
    check(r)
    raw = r.json()["results"]["channels"][0]["alternatives"][0]["transcript"].strip()
    print(f"  [Deepgram Raw] {raw}")
    return raw, groq_clean(raw)


def gemini_one_call(wav):
    r = http.post(f"https://generativelanguage.googleapis.com/v1beta/models/{GEMINI_MODEL}:generateContent",
                  headers={"x-goog-api-key": os.environ["GEMINI_API_KEY"]},
                  json={"systemInstruction": {"parts": [{"text": CLEANUP + " The input is audio: transcribe it, then clean it."}]},
                        "contents": [{"parts": [{"inline_data": {"mime_type": "audio/wav",
                                                                 "data": base64.b64encode(wav).decode()}}]}],
                        "generationConfig": {"temperature": 0}})
    check(r)
    return None, r.json()["candidates"][0]["content"]["parts"][0]["text"].strip()


PIPELINES = [("Groq + Groq", groq_groq, ["GROQ_API_KEY"]),
             ("Deepgram + Groq", deepgram_groq, ["DEEPGRAM_API_KEY", "GROQ_API_KEY"]),
             ("Gemini one-call", gemini_one_call, ["GEMINI_API_KEY"])]
active = [p for p in PIPELINES if all(os.environ.get(k) for k in p[2])]
print("Pipelines:", ", ".join(p[0] for p in active) or "none: set an API key first")
times = {p[0]: [] for p in active}

try:
    while active:
        wav, secs = record()
        print(f"\n{secs:.1f} s of audio, {len(wav) // 1024} KB")
        for name, fn, _ in active:
            t = time.perf_counter()
            try:
                raw, clean = fn(wav)
            except Exception as e:
                print(f"[{name}] FAILED: {e}"); continue
            dt = time.perf_counter() - t
            times[name].append(dt)
            print(f"\n[{name}] {dt:.2f} s {'OK' if dt <= 2 else 'SLOW'}")
            if raw is not None:
                print(f"  Raw:     {raw}")
            print(f"  Cleaned: {clean}")
except KeyboardInterrupt:
    pass

print("\n\nSummary (seconds from stop to Cleaned Text; first run includes connection setup)")
for name, ts in times.items():
    if ts:
        print(f"  {name:16} runs={len(ts)}  median={sorted(ts)[len(ts) // 2]:.2f}  worst={max(ts):.2f}  all={' '.join(f'{t:.2f}' for t in ts)}")
