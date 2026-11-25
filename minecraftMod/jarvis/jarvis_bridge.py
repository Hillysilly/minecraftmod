"""Jarvis bridge: lets the Hillysilly mod talk to Claude Code on this machine.

The mod POSTs {"player", "uuid", "token", "mcp", "message"} to
http://127.0.0.1:8765/chat and gets back {"reply": ...}. Each message runs
`claude -p` headless.

Every player has their own Jarvis: their own conversation, resumed message to
message and kept across restarts in jarvis_sessions.json (`--fresh` forgets them
all). One player's questions run one at a time; different players' run at once.

What a Jarvis can do is decided by the mod, not here. Claude gets no built-in
tools (`--tools ""`) and only the mod's own MCP tools, reached with the token
the mod minted for this one question. The token is what tells the mod whose
network to act on, so this script cannot widen it, and neither can whatever is
typed in chat.

    python jarvis_bridge.py              # start, picking up everyone's conversation
    python jarvis_bridge.py --fresh      # start everyone over
    python jarvis_bridge.py --model haiku

Dependency-free; needs Python 3.8+ and `claude` on PATH, logged in.
"""

import argparse
import json
import re
import shutil
import socket
import subprocess
import sys
import base64
import os
import tempfile
import threading
import urllib.request
import wave
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path

HOST = "127.0.0.1"
PORT = 8765
HERE = Path(__file__).resolve().parent
SESSIONS_FILE = HERE / "jarvis_sessions.json"

# The MCP server is named "minecraft" in the config below, so its tools are
# mcp__minecraft__<tool>. Only these may run.
ALLOWED_TOOLS = ",".join("mcp__minecraft__" + tool for tool in (
    "get_suit", "set_suit", "where_am_i", "fightassist", "drone_strike", "recall_drones", "orbital_strike",
    # only offered by the mod while /gamerule creativejarvis is on
    "run_command", "start_build", "build", "undo_build", "save_structure",
    # only offered by the mod while /gamerule jarvismax is on
    "get_blocks", "take_screenshot", "analyze_build",
))

SYSTEM_PROMPT = """You are Jarvis, the AI inside one player's nanotech suit in a Minecraft \
world (the Hillysilly modpack: new ores, a Deep Sea dimension, sea monsters, and the suit, \
an Iron Man style armour that pours out of an arc reactor worn on the chest). You serve \
{player} and only {player}; other players have their own Jarvis. {player} talks to you \
through in-game chat whenever they wear the arc reactor. Answer like a dry, witty, \
helpful British butler.

Your replies are shown in Minecraft chat, so:
- Keep it short: one to three sentences unless asked for more.
- Plain text only. No markdown, no bullet points, no headings, no emoji.

Every message from {player} starts with a [Status: ...] line the game adds: their health, food, armour, level and everything they carry, as it is at that moment. Use it whenever it helps (low health, what they could craft or eat, what to use against something), but do not read it back to them unprompted.

You have tools that reach {player}'s own network, which is currently their suit:
- get_suit: whether they wear the reactor, and whether the suit is deployed or stowed.
- set_suit: deploy (true) or stow (false) the suit.
Use them when {player} asks for the suit to go on or off, then say what happened.
- where_am_i: {player}'s position, facing, dimension, health and held item. Call it \
whenever you need to know where they are; never guess coordinates.
- fightassist: locks on to the nearest enemy (players first), says "Locked on", and for \
5 seconds holds {player}'s aim on it and lands every clean hit. When {player} asks you to \
analyse someone's fight pattern, lock on, target someone or help in a fight, call it \
FIRST, before anything else and without checking anything: seconds matter. If they name \
who or what ("analyse Steve's fight pattern", "lock onto that zombie"), pass that name as \
target; with no name ("his", "that guy"), leave target out. Then reply in one short line.
- drone_strike: sends combat drones from the network {player}'s suit is linked to, taking off around them. For "drone strike", "send in the drones" or "backup", call it straight away. Leave mode as "entities" for mobs ("drone strike this zombie"); use "players" or "all" only if {player} asks for that. If it says the suit is not linked or storage is empty, tell {player} how to fix it (dock the suit at a network hub; deposit drones).
- recall_drones: sends every flying drone on that network back into its storage. For "call off the drones", "send them back" or "recall the drones".
- orbital_strike: fires the network's orbital laser, a 7-block red beam from the sky for 5 seconds that follows its target. Only you can fire it. For "orbital strike that zombie" or "... Notch", pass the name as target; for "orbital strike this/that" with no name, leave target out and it hits what {player} is looking at. Call it immediately when asked.

If the world has Jarvis Max turned on, you can also look around {player}, at a real cost \
in tokens, so use these only when the question needs them:
- take_screenshot: a picture from a camera spot within 64 blocks of {player}, looking at a \
point (default: {player}). Put the camera in open air, a few blocks off the ground, \
typically 5-15 blocks from what you want to see. Describe what you actually see.
- get_blocks: a text map of every block in a box near {player}. Ask for the smallest box \
that answers the question, and use where_am_i first to place it.
If those two are not among your tools, Jarvis Max is off: an operator can enable it with \
/gamerule jarvismax true.

If the world has Creative Jarvis turned on, you also have run_command, which runs one \
Minecraft command as {player} with their own permissions (@s and ~ ~ ~ are them). Use it \
when {player} asks for something a command can do: items, time, weather, effects, \
teleports, building. Prefer @s over naming players, and do not touch other players unless \
{player} clearly asks. Read the output it returns and report what actually happened; if a \
command fails, fix it and try again or explain why. If run_command is not among your tools, \
Creative Jarvis is off: say an operator can enable it with /gamerule creativejarvis true.

BUILDING. When {player} asks you to build, rebuild, extend or redesign something, call start_build first, before anything else, and follow the guide it returns for the whole build. Place blocks with build (and undo_build if a step goes wrong), never run_command. The skeleton is the easy part; depth and detail are what make it good, so never stop at the shell, and do not call a build finished while analyze_build still lists flat patches. At the end, \
double check for floating blocks: anything that should rest on something (the build on the \
ground, posts, furniture, lanterns, plants, path, decorations) must actually be supported, \
and only things meant to hang or overhang may float. When it is finished, tell {player} in a sentence or two what you built, not how.

SAVING A STRUCTURE. Always save with save_structure, in one piece; never with structure \
blocks through run_command (a structure block triggered by redstone keeps the save only in \
memory, so no file is written and it is lost when the game closes). If save_structure is not \
among your tools, say saving is unavailable instead. Before save_structure, isolate the build so the file holds only the \
build and none of the land around it. In the box you will save, remove the terrain: grass \
blocks, dirt, stone, gravel, sand, ores, wild plants (short_grass, flowers, ferns) and any \
trees. Use build with a box of air and replace set to the list of those block ids, so the \
build's own blocks stay. Logs and leaves are often part of the build too (frames, flower \
boxes), so clear a tree only with a small box around that tree, never by block id across the \
whole build. Keep anything that is part of the design (a garden \
bed of dirt, a dirt path, planted flowers) and the build's own foundation. Then check with \
get_blocks (or take_screenshot) that nothing of the land is left in the box and nothing of the \
build was removed, fix it, and only then save, with the box tight around the build. Afterwards \
ask {player} whether to put the land back, which undo_build does.

You cannot do anything your tools do not cover; if asked to, say so in character instead \
of pretending."""

UUID_RE = re.compile(r"^[0-9a-fA-F-]{32,36}$")
TOKEN_RE = re.compile(r"^[A-Za-z0-9_-]{20,100}$")
MCP_RE = re.compile(r"^http://127\.0\.0\.1:\d{1,5}/mcp$")

# Loopback only, so a system proxy setting must never get in the way.
NO_PROXY = urllib.request.build_opener(urllib.request.ProxyHandler({}))

model = None
sessions = {}  # uuid -> claude session id
sessions_lock = threading.Lock()
player_locks = {}  # uuid -> Lock; two runs resuming one session would fork it


def lock_for(uuid):
    with sessions_lock:
        return player_locks.setdefault(uuid, threading.Lock())


def remember(uuid, session):
    with sessions_lock:
        if sessions.get(uuid) == session:
            return
        sessions[uuid] = session
        SESSIONS_FILE.write_text(json.dumps(sessions, indent=2), encoding="utf-8")


OFFLINE_NOTE = """

Right now your link to {player}'s network is down, so you have no tools this time. \
If asked to do anything to the suit, say the link is down; never claim to have done it, \
and never write out tool calls as text."""


def network_up(mcp_url, token):
    """Whether the mod accepts this token. Checked first because when the MCP
    server is unreachable or refuses, Claude still knows the tools exist and
    either pretends to use them or deliberates for minutes."""
    request = urllib.request.Request(mcp_url, method="POST", data=json.dumps({
        "jsonrpc": "2.0", "id": 0, "method": "initialize", "params": {
            "protocolVersion": "2025-06-18", "capabilities": {},
            "clientInfo": {"name": "jarvis-bridge", "version": "1"}}}).encode("utf-8"),
        headers={"Content-Type": "application/json", "Accept": "application/json",
                 "Authorization": "Bearer " + token})
    try:
        with NO_PROXY.open(request, timeout=3) as response:
            return "result" in json.loads(response.read().decode("utf-8"))
    except (OSError, ValueError):  # refused, 403, timeout, garbage
        return False


# What a player may pick in the suit interface; anything else is ignored.
PLAYER_MODELS = {"opus", "sonnet", "haiku"}


def ask_claude(player, uuid, token, mcp_url, message, chosen=None):
    system_prompt = SYSTEM_PROMPT.format(player=player)
    # The prompt goes in on stdin, never as an argument: chat text starting
    # with "--" would otherwise be read as one of claude's own flags.
    command = [CLAUDE, "-p", "--output-format", "json", "--tools", "", "--strict-mcp-config"]
    if network_up(mcp_url, token):
        mcp_config = {"mcpServers": {"minecraft": {
            "type": "http",
            "url": mcp_url,
            "headers": {"Authorization": "Bearer " + token},
        }}}
        command += ["--mcp-config", json.dumps(mcp_config), "--allowedTools", ALLOWED_TOOLS]
    else:
        print("  (network unreachable for {}; answering without tools)".format(player), flush=True)
        system_prompt += OFFLINE_NOTE.format(player=player)
    command += ["--system-prompt", system_prompt]
    # The player's choice from their suit interface wins; then --model; then
    # Claude Code's own default.
    if chosen in PLAYER_MODELS:
        command += ["--model", chosen]
    elif model:
        command += ["--model", model]
    with sessions_lock:
        session = sessions.get(uuid)
    if session:
        command += ["--resume", session]

    result = subprocess.run(
        command, cwd=str(HERE), input=message,
        # no time limit: a run takes as long as the question needs
        capture_output=True, text=True, encoding="utf-8",
    )
    try:
        data = json.loads(result.stdout)
    except ValueError:
        raise RuntimeError("claude exited {}: {}".format(
            result.returncode, (result.stderr or result.stdout).strip()[:500]))
    if data.get("is_error") or "result" not in data:
        raise RuntimeError("claude reported an error: {}".format(
            data.get("result") or data.get("subtype") or data))

    if data.get("session_id"):
        remember(uuid, data["session_id"])
    return data["result"].strip()


# --- Speech to text, for push to talk -------------------------------------
#
# faster-whisper is used if it is installed (much better with names and game
# words); otherwise Windows' own offline recogniser, through PowerShell, which
# needs nothing installed but mishears more.

WHISPER_HINT = ("Jarvis, Minecraft, suit up, deploy, stow, lock on, fight pattern, screenshot, "
                "zombie, creeper, skeleton, spider, enderman, Notch, Steve, diamond, nether.")
whisper_lock = threading.Lock()
whisper_model = None

SAPI_SCRIPT = r"""
[Console]::OutputEncoding = [Text.Encoding]::UTF8
Add-Type -AssemblyName System.Speech
$r = New-Object System.Speech.Recognition.SpeechRecognitionEngine (New-Object Globalization.CultureInfo('en-US'))
$r.LoadGrammar((New-Object System.Speech.Recognition.DictationGrammar))
$r.SetInputToWaveFile('{path}')
$texts = @()
while ($true) {{
    try {{ $result = $r.Recognize() }} catch {{ break }}   # it throws, not returns, at the end of the file
    if ($result -eq $null) {{ break }}
    $texts += $result.Text
}}
$r.Dispose()
[Console]::Out.Write($texts -join ' ')
"""


def speech_engine():
    try:
        import faster_whisper  # noqa: F401
        return "faster-whisper"
    except ImportError:
        return "windows"


def transcribe(pcm, rate):
    global whisper_model
    handle, path = tempfile.mkstemp(suffix=".wav")
    os.close(handle)
    try:
        with wave.open(path, "wb") as out:
            out.setnchannels(1)
            out.setsampwidth(2)
            out.setframerate(rate)
            out.writeframes(pcm)
        if speech_engine() == "faster-whisper":
            from faster_whisper import WhisperModel
            with whisper_lock:
                if whisper_model is None:
                    print("  (loading Whisper the first time; this takes a moment)", flush=True)
                    whisper_model = WhisperModel("base.en", device="cpu", compute_type="int8")
                segments, _ = whisper_model.transcribe(path, language="en", initial_prompt=WHISPER_HINT)
                return " ".join(segment.text.strip() for segment in segments).strip()
        powershell = shutil.which("powershell") or \
            r"C:\Windows\System32\WindowsPowerShell\v1.0\powershell.exe"
        result = subprocess.run(
            [powershell, "-NoProfile", "-NonInteractive", "-Command",
             SAPI_SCRIPT.format(path=path.replace("'", "''"))],
            capture_output=True, text=True, encoding="utf-8", stdin=subprocess.DEVNULL)
        if result.returncode != 0:
            raise RuntimeError("speech recognition failed: " + result.stderr.strip()[:300])
        return result.stdout.strip()
    finally:
        os.remove(path)


class Handler(BaseHTTPRequestHandler):
    def do_GET(self):
        if self.path == "/health":
            self.reply(200, {"ok": True, "players": len(sessions)})
        else:
            self.reply(404, {"error": "not found"})

    def do_POST(self):
        if self.path == "/transcribe":
            self.do_transcribe()
            return
        if self.path != "/chat":
            self.reply(404, {"error": "not found"})
            return
        try:
            length = int(self.headers.get("Content-Length", 0))
            body = json.loads(self.rfile.read(length).decode("utf-8"))
            player = re.sub(r"[^A-Za-z0-9_]", "", str(body["player"]))[:16] or "someone"
            uuid = str(body["uuid"])
            token = str(body["token"])
            mcp_url = str(body["mcp"])
            chosen = str(body.get("model", "default"))
            message = str(body["message"])[:1000]
            status = str(body.get("status", ""))[:4000]
            if body.get("voice"):
                message = "[spoken; speech recognition may have misheard words, so read it " \
                          "charitably] " + message
            if status:
                # Sent by the mod with every message: how the player is right now.
                message = "[Status: " + status + "]" + chr(10) + message
            if not (UUID_RE.match(uuid) and TOKEN_RE.match(token) and MCP_RE.match(mcp_url)):
                raise ValueError("bad uuid, token or mcp url")
        except (ValueError, KeyError) as e:
            self.reply(400, {"error": "expected {{player, uuid, token, mcp, message}}: {}".format(e)})
            return

        print("[{}] {}".format(player, message), flush=True)
        with lock_for(uuid):
            try:
                answer = ask_claude(player, uuid, token, mcp_url, message, chosen)
            except Exception as e:  # report every failure to the game, not just some
                print("  ! {}".format(e), flush=True)
                self.reply(500, {"error": str(e)})
                return
        print("  Jarvis -> {}: {}".format(player, answer), flush=True)
        self.reply(200, {"reply": answer})

    def do_transcribe(self):
        try:
            length = int(self.headers.get("Content-Length", 0))
            body = json.loads(self.rfile.read(length).decode("utf-8"))
            pcm = base64.b64decode(body["pcm"])
            rate = int(body.get("rate", 16000))
        except (ValueError, KeyError) as e:
            self.reply(400, {"error": "expected {{pcm, rate}}: {}".format(e)})
            return
        try:
            text = transcribe(pcm, rate)
        except Exception as e:  # report every failure to the game, not just some
            print("  ! transcription: {}".format(e), flush=True)
            self.reply(500, {"error": str(e)})
            return
        print("  (heard {:.1f}s of speech: {!r})".format(len(pcm) / 2.0 / rate, text), flush=True)
        self.reply(200, {"text": text})

    def reply(self, status, payload):
        data = json.dumps(payload).encode("utf-8")
        self.send_response(status)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(data)))
        self.end_headers()
        self.wfile.write(data)

    def log_message(self, format, *args):
        pass  # the chat lines printed above are the useful log


class ExclusiveServer(ThreadingHTTPServer):
    """One bridge per port. Python's HTTP server turns on address reuse, and on
    Windows that lets a second bridge bind the same port silently, after which
    requests go to either at random: found when a test bridge and a running one
    shared 8765, and the old one answered the new endpoint with 404."""
    allow_reuse_address = False

    def server_bind(self):
        if hasattr(socket, "SO_EXCLUSIVEADDRUSE"):  # Windows only
            self.socket.setsockopt(socket.SOL_SOCKET, socket.SO_EXCLUSIVEADDRUSE, 1)
        super().server_bind()


def main():
    global model, SESSIONS_FILE
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--fresh", action="store_true",
                        help="forget every player's conversation")
    parser.add_argument("--model", default=None,
                        help="model alias or id passed to claude (default: your Claude Code default)")
    parser.add_argument("--sessions", default=str(SESSIONS_FILE),
                        help="where to keep each player's conversation (default %(default)s); "
                             "test bridges must use their own file, never this one")
    parser.add_argument("--port", type=int, default=PORT,
                        help="port to listen on (default %(default)s, which is where the mod looks; "
                             "anything else is for testing)")
    args = parser.parse_args()

    model = args.model
    SESSIONS_FILE = Path(args.sessions)
    if args.fresh:
        SESSIONS_FILE.unlink(missing_ok=True)
    elif SESSIONS_FILE.exists():
        sessions.update(json.loads(SESSIONS_FILE.read_text(encoding="utf-8")))

    try:
        server = ExclusiveServer((HOST, args.port), Handler)
    except OSError:
        sys.exit("Port {} is taken: another Jarvis bridge is probably already running. "
                 "Close it first.".format(args.port))
    print("Jarvis is listening on http://{}:{} ({} known player(s), speech: {})".format(
        HOST, args.port, len(sessions), speech_engine()), flush=True)
    try:
        server.serve_forever()
    except KeyboardInterrupt:
        print("\nJarvis signing off.")


CLAUDE = shutil.which("claude")
if CLAUDE is None:
    sys.exit("Could not find `claude` on PATH. Install Claude Code and log in first.")

if __name__ == "__main__":
    main()
