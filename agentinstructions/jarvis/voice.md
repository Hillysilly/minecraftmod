# Push to talk

[agentinstructions](../README.md) / [jarvis](README.md) / voice

The microphone clip, how it reaches the bridge, and which recogniser turns it into text.

**Push to talk.** Hold **B** (`key.hillysillymod.jarvis_talk`, rebindable)
while wearing the reactor, with no menu open, speak, and let go.
`client/JarvisVoiceClient` opens OpenAL's capture device (the game already
ships LWJGL OpenAL, so the client needs nothing new) only while the key is
down. It records 16 kHz mono 16-bit PCM, drained every tick, capped at 30 s
per clip, and ignores taps under 0.3 s. The HUD light pulses fast (0.5 s) at
full strength while the mic is live, and the action bar says it is
listening. The clip goes to the server in 28 KB parts on
`hillysillymod:jarvis_voice` (`jarvis/JarvisVoice`, one assembly per
player). `Jarvis.hear` checks the reactor again and posts it to the
bridge's `/transcribe`. The text then goes through the same `ask` as a typed
line, echoed as `You → Jarvis (voice): ...` and sent with `voice: true`, so
the bridge prefixes it with a note that speech recognition may have misheard.

The bridge transcribes with faster-whisper if it can import it, and
otherwise with Windows' own offline recogniser (System.Speech `en-US`,
through PowerShell, which needs nothing installed). The Windows engine
**throws** at the end of a WAV instead of returning null, so the script
catches that. Measured on Windows TTS speech at 16 kHz: "Jarvis, deploy the
suit and tell me what time it is" came back as "Jarvis deployed a suit and
tell me what time it is" in 1.6 s, and silence came back empty. A harder
sentence came back as "lock onto that **salty** ... screen shot of
**lighthouse**" (zombie, my house), which is why Whisper is the upgrade:
`py -3.10 -m pip install faster-whisper`, then run the bridge with
`py -3.10` (the msys Python has no pip).

Found while testing it: Python's `HTTPServer` sets `allow_reuse_address`,
and on Windows that let a test bridge bind 8765 **beside** the user's
running one. Requests then went to either, and the old one answered the new
endpoint with 404. The bridge now binds exclusively (`SO_EXCLUSIVEADDRUSE`)
and refuses to start with "another Jarvis bridge is probably already
running". `--port` exists for testing beside a live one. **Not verified in
play:** the microphone capture itself.
