<p align="center">
  <img src="docs/banner.png" alt="Vexa: Claude Code, Codex, OpenCode, Antigravity, Grok, Copilot and Pi in a bubble on your Android phone" width="100%">
</p>

<p align="center">
  <img src="https://img.shields.io/badge/Android-11%2B-3DDC84?style=for-the-badge&logo=android&logoColor=white" alt="Android 11+">
  <a href="LICENSE"><img src="https://img.shields.io/badge/license-Apache_2.0-blue?style=for-the-badge" alt="License: Apache-2.0"></a>
</p>

# Vexa

**A floating chat bubble that lets Claude Code, Codex, OpenCode, Antigravity, Grok, Copilot or Pi use your Android phone.**

Type or say what you want, like "reply to Sam that I'm running late" or "add a Switch 2 to my Amazon cart". Vexa reads the screen, taps and types to get it done, and asks you before anything is sent, posted, bought or deleted.

It runs inside the app, on your own plan: [Claude Code](https://docs.claude.com/en/docs/claude-code) with your Claude plan, Codex with your ChatGPT plan, Google's [Antigravity CLI](https://antigravity.google) with your Google account, xAI's [Grok Build](https://x.ai/build) with your Google or X account, [GitHub Copilot CLI](https://github.com/github/copilot-cli) with your GitHub Copilot plan (Copilot Free works too), [Pi](https://pi.dev) with the plan or API key you connect to it, or [OpenCode](https://opencode.ai) with its free models and no account at all. No PC, no adb, no root, and no API key needed (you can add keys for other services, such as DeepSeek or OpenRouter, and use them with Claude Code, Codex or OpenCode).

<p align="center"><b>Download:</b> <a href="https://github.com/Jackson33bo/vexa/releases/latest/download/vexa-android-arm64.apk"><b>phones (ARM64)</b></a> · <a href="https://github.com/Jackson33bo/vexa/releases/latest/download/vexa-blissos-x86_64.apk"><b>BlissOS (x86_64)</b></a> · <a href="https://github.com/Jackson33bo/vexa/releases">all releases</a> · Android 11+, 64-bit</p>

> Vexa is a modified version of [Buddy](https://github.com/ghorbelhamdi/buddy-android) by Hamdi Ghorbel (Apache-2.0), tuned for the realme C33. The original project's releases and F-Droid page are Buddy, not Vexa. From 2.13.18 on, Vexa has an id of its own (`app.vexa.assistant`), so both can be on one phone. Inside, it keeps Buddy's class names and folders (`Downloads/Buddy`, `~/.buddy`).

<p align="center">
  <a href="docs/video/vexa-alarm.mp4"><img src="docs/video/vexa-alarm.gif" alt="Vexa opens the Clock, picks 7:30, adds the label Gimnasio and says it is done" width="260"></a><br>
  <sub>"Open the Clock and set an alarm for 7:30 with the label Gimnasio", in Spanish, with OpenCode's free default model.<br>
  Filmed on an Android 13 emulator, not a phone. The animation is 4× speed; <a href="docs/video/vexa-alarm.mp4">the video</a> is real speed, with only the wait after it finished cut.</sub>
</p>

<p align="center">
  <a href="docs/video/vexa-chess.mp4"><img src="docs/video/vexa-chess.gif" alt="Vexa plays White on Chess.com, drags its pieces and wins by checkmate" width="260"></a><br>
  <sub>Vexa beats Grook, a 300-rated Chess.com bot, by checkmate, with Claude Code and Opus.<br>
  Filmed on a real phone. The animation is 12× speed; <a href="docs/video/vexa-chess.mp4">the video</a> is real speed. The first two and a half minutes, getting to the game, and what follows the mate are cut, and the picture is enlarged with an upscaler.</sub>
</p>

<table>
  <tr>
    <td width="33%" align="center"><img src="docs/screens/vexa/en-guide.jpg" alt="The first-run guide: Meet Vexa"><br><sub>A short guide sets it up</sub></td>
    <td width="33%" align="center"><img src="docs/screens/vexa/en-bubble.jpg" alt="Vexa's bubble over Android's settings"><br><sub>A bubble over any app</sub></td>
    <td width="33%" align="center"><img src="docs/screens/vexa/en-settings.jpg" alt="Settings, with the setup steps"><br><sub>Settings and setup steps</sub></td>
  </tr>
  <tr>
    <td width="33%" align="center"><img src="docs/screens/vexa/en-AddConnectionActivity.jpg" alt="Add a connection: free models, plans, API keys"><br><sub>Free models or your own plan</sub></td>
    <td width="33%" align="center"><img src="docs/screens/vexa/en-ToolsActivity.jpg" alt="The phone tools, each with a switch"><br><sub>You choose what agents may use</sub></td>
    <td width="33%" align="center"><img src="docs/screens/vexa/en-settings-appearance.jpg" alt="Appearance: mode, accent, surface and look"><br><sub>Colours and look</sub></td>
  </tr>
</table>

## What it can do

| | |
|---|---|
| **Uses your apps** | Messages, shopping, smart home, settings: anything on screen. Add instructions while it works. |
| **Asks first** | Approve, Deny or Change before anything is sent, posted, bought or deleted. |
| **Shows you how** | "Show me how to turn on dark mode": it points at each step and waits for your tap. |
| **Acts on notifications** | "When a customer asks on WhatsApp, reply with our opening hours", with your OK, a countdown you can stop, or right away. |
| **Voice** | Talk to it and have replies read aloud. |
| **Works without Linux** | Add a service's key (Google AI Studio has a free tier) and Vexa works the phone itself: nothing to install, and it answers sooner. Lightning mode skips the thinking before simple taps. |
| **Simple orders at once** | Volume, music, flashlight, timers, screenshots, "open WhatsApp", "search for cats on YouTube": done on the phone, with no model and none of your plan. |
| **Follows you as you talk** | Say one thing after another and each is done as you say it. "No, not there, go into Ana" corrects a task while it runs; "stop" ends it. |
| **Your own wake word** | Say "Vexa" with the screen on, or choose another word. Checked on the phone; off until you turn it on. |
| **Memory** | "Remember that…" keeps things about you. It also remembers what worked and what failed, and does an order it has learned again without the model. View and delete all of it in Settings. |
| **Automations** | "When I connect my headphones, play this song": by time, charger, battery, headphones, Wi-Fi or an app being opened. |
| **An account of its own** | An email made only for Vexa, to register or sign in on the apps and sites you allow. The model never gets the password. Never for banks or payments. |
| **Two fingers** | Zooms, turns, pans and draws with two fingers, by the model or by voice. |
| **Background mode** | The agent works in your apps on a screen of its own that you don't see, while you keep using your phone. Set up once with the phone's own Wireless debugging, no computer; watch it live in the chat. Optional: let it run `adb shell` commands on the phone, each one approved by you. |
| **Teams** | Several agents in one chat, each on its own agent and model ("Claude Code leads, Codex builds, Pi checks"): pick a shape (leader + workers, pipeline, doer + checker), and the chat's agent leads. Or just ask: "compare this on eBay, Amazon and AliExpress" and it adds members that each work in an app on a hidden screen of their own, at the same time. Each answers in the chat in its own colour; you see every member's screen in the team panel. |
| **Background browser** | Web pages in a browser inside Vexa, without taking over your screen, even while the phone is locked. Watch and use it live in the chat; it marks what you need to do (sign in, a captcha) and never types your passwords. |
| **Routines** | "Save that as a routine": the steps of a task the agent did, run again in seconds from Settings, with blanks for what changes (a name, a time). Same checks and cards as the agent. |
| **On your computer** | Your chats, cards, files and the phone's screens in a browser on your computer, straight from the phone over Tailscale: no account, no server. Agents can also run commands on your computer over SSH, each one approved first. |
| **Files** | Browse Vexa's Linux, upload files of any size from the phone or your computer, and take out what agents made. Give a chat a project folder to work in. |
| **Builds apps** | Turn on Linux tools in a chat and "make me a calculator app" builds a real APK on the phone; the GitHub version also installs it for you. |
| **Phone tools anywhere** | The same tools as a local MCP server for your own Claude Code, Codex, OpenCode, Antigravity, Grok, Copilot or Pi sessions, or over stdio with [mcp-bridge](mcp-bridge) for clients that start servers as commands. |

<p align="center">
  <a href="docs/images/teams-setup.jpg"><img src="docs/images/teams-setup.jpg" alt="Setting up a team on one sheet: its shape, and each member's agent and model" width="250"></a>
  <a href="docs/images/teams-panel.jpg"><img src="docs/images/teams-panel.jpg" alt="The team panel: a leader and four workers, each on its own agent" width="250"></a>
  <a href="docs/images/teams-chat.jpg"><img src="docs/images/teams-chat.jpg" alt="A team chat: the team bar, four answers folded into one round, and the leader's reply" width="250"></a><br>
  <sub>A team: set it up on one sheet, see it in its shape, and work with it in the chat</sub>
</p>

<p align="center">
  <a href="docs/screens/vexa/en-OtherDevicesActivity.jpg"><img src="docs/screens/vexa/en-OtherDevicesActivity.jpg" alt="Settings, Other devices: let paired devices in, and computers agents can work on" width="250"></a><br>
  <sub>Your chats on your computer too (Settings → Other devices)</sub>
</p>

> **Status: 2.13.18, early.** It has rough edges. The original Buddy was tested most on a OnePlus 12 (Android 16); most of what Vexa adds is tested on a computer and on emulators, not yet on a realme C33. Vexa is an independent project, not made by or affiliated with Anthropic, OpenAI, Google, xAI or GitHub.

## How it works

```
Vexa app / bubble ──► Vexa's Linux (Alpine via proot): claude, codex, opencode, agy, grok, copilot or pi
        ▲                                                     │
        └──────────── streamed replies ◄──────────────────────┤
                                                              ▼
Vexa accessibility service ◄──── MCP on 127.0.0.1 (phone tools)
```

Vexa is a normal Android app with an accessibility service, the kind of permission screen readers use. The agent runs in a small Linux inside the app and uses Vexa's phone tools (read the screen, tap, type, scroll, open apps) over a local MCP server. No adb or Wireless debugging, and it works without Wi-Fi.

## Setup

You need a 64-bit Android 11+ phone, plus a Claude, ChatGPT or Google account for those agents (Grok: a Google or X account; Copilot: a GitHub account; Pi: any plan or API key it supports). OpenCode's free models need no account.

1. **Install Vexa:** download the APK from the [latest release](https://github.com/Jackson33bo/vexa/releases/latest) and open it: `vexa-android-arm64.apk` for a phone, `vexa-blissos-x86_64.apk` for BlissOS on a PC.
2. **Follow the setup guide** that opens on first launch: pick your agent, turn on the accessibility service, install and sign in, and try a first task.

**Install blocked or "Restricted setting"?** See [Setup in detail](docs/GUIDE.md#setup-in-detail).

## Local models

**On the phone itself:** Settings → Agents and models → Add a connection → **This phone**. Download Gemma 4 or Qwen3.5 (1.2–5.2 GB) and Vexa runs it with llama.cpp on the phone's NPU (Snapdragon 8 Gen 2 and newer), GPU or CPU, offline. Chats with it use lite mode: a short prompt and a dozen phone tools, more when needed. On a OnePlus 12, Gemma 4 E2B on the NPU reads about 2,000 tokens/s and writes about 24/s: fine for simple requests like the battery or a timer, not reliable for long tasks.

**Qwen4 35B-A3B on the phone:** a much bigger model on Vexa's own engine, which runs it on the phone's GPU and reads most of it from storage as it needs it. It can work through longer tasks offline, such as building and installing an app. It's a 31 GB download, tested only on a Snapdragon 8 Gen 3 with 16 GB of memory, where it reads about 41 tokens/s on average (50 at best) and writes 9 (13 at best). **[How to set it up](docs/QWEN4.md)**. (F-Droid's version of Vexa comes without it.)

**On your computer:** Run the model on your own computer and nothing goes to an AI company. Start [Ollama](https://ollama.com), LM Studio or llama.cpp's server on a PC (for Ollama, set `OLLAMA_HOST=0.0.0.0` and a context of at least 48k tokens, e.g. `OLLAMA_CONTEXT_LENGTH=49152`; OpenCode keeps a big part of the context free for the answer, and with less it fails before the first one). In Vexa, pick **Local model** in the setup guide (Settings → the setup card → *Open the step-by-step guide* opens it again later): it sets up OpenCode, asks for your server and makes it the default for OpenCode's chats. Or add it by hand: Settings → Agents and models → Add a connection → **Servers**, then **Ollama**, **LM Studio** or **llama.cpp** for a sheet with its usual address filled in (**Add a server** opens the same sheet; its Service menu switches to another). Either way, put the PC's address on your Wi-Fi instead of `localhost` and leave the key empty. Plain `http://` works on your own network and over Tailscale.

What to expect, from tests on an RTX 2060 Super (8 GB): Qwen3 8B and Qwen3 4B handle simple one-step requests, like the battery level or the phone's status. Multi-step tasks on the screen are another matter: in a calculator test the 4B tapped the wrong buttons and then said it had worked. For real tasks, use a bigger model that's good at tool calling. The first answer of a chat takes longest, since the model first reads about 13k tokens of instructions and tool descriptions.

## Updating

Install the new APK over the old one: chats, settings and sign-ins stay (don't uninstall first). **From 2.13.17 or older, once:** 2.13.18 installs beside it as a new app, and a backup moves your chats and settings. See [Updating](docs/GUIDE.md#updating).

## Security

An accessibility service is powerful, so please read this.

- **Local only.** The phone tools listen on `127.0.0.1` with a random per-install token.
- **Vexa enforces the approvals, not the agent.** Messaging, shopping and money apps start on a hard limit: Vexa itself stops on buttons like Send, Pay and Delete until you OK them.
- **Prompt injection is the main risk.** A message or web page could try to give the agent orders. On-screen text is treated as content, and the approval card is the backstop, so read it.
- **No passwords.** Vexa never types passwords, codes or payment details; it hands those to you.
- **What leaves the phone:** only what the agent sends to its provider (Anthropic, OpenAI, Google, xAI, OpenCode's service or the provider you connected) to answer you.

More in [Security in detail](docs/GUIDE.md#security-in-detail). Found a problem? Please open a private security advisory instead of a public issue.

## FAQ

**What does it cost?** Vexa is free. The agent uses your plan's limits, or nothing at all with OpenCode's free models (no account) or Antigravity's free plan (Google account).

**iPhone?** No. iOS doesn't let apps operate other apps.

**Which phones?** 64-bit Android 11 or newer. On some brands, set Vexa's battery use to *Unrestricted*.

**Does it need a computer, adb or root?** No.

## Learn more

- [User guide](docs/GUIDE.md): chats, models, voice, notification rules, the bubble, Remote Control, SSH and Linux tools
- [Benchmark](benchmark/README.md): which model uses a phone best
- [Privacy policy](docs/PRIVACY.md)

**In the press (about the original Buddy):** [ProPakistani](https://propakistani.pk/2026/10/12/this-free-android-app-lets-claude-code-use-your-phone/), [The Neutral](https://theneutral.pk/this-free-android-app-lets-ai-control-your-phone-without-a-pc/), [Trendshift](https://trendshift.io/repositories/289557) (October 2026)

## Linux Desktop (port)

This repository now also includes a native **Linux desktop** port in [`desktop/`](desktop/README.md) (GTK4/libadwaita, Python). It keeps the Vexa identity and adds desktop-oriented features: configurable chat providers/models, voice input/TTS hooks, screen capture with user authorization, an independent VisionEngine/VisionClient/VisionMemory, Linux accessibility/window context (AT-SPI/wmctrl/xprop), and user-confirmed desktop actions. Build artifacts and packaging scripts (`.deb` / AppImage) are included in `desktop/`.

## Contributing

Bug reports, ideas, translation fixes and code are welcome: see [CONTRIBUTING.md](CONTRIBUTING.md). For code, start with an issue. If Vexa is useful to you, a ⭐ helps other people find it.

## For developers

```
git clone --recurse-submodules https://github.com/Jackson33bo/vexa.git
./gradlew assembleRelease     # Android Studio / Gradle
./build.sh                    # on the phone in Termux, no Gradle → build/vexa-release.apk
```

proot and libandroid-shmem are git submodules in `third_party/` (`git submodule update --init` in an existing clone). `build.sh` needs `pkg install openjdk-17 aapt2 d8 apksigner python clang make` and android.jar from platform-36 at `~/android-sdk/android-36/android.jar`. It creates a signing key at `~/.buddy-keys/release.jks` on first run: back it up, since updates must be signed with the same key. Gradle release signing reads `BUDDY_KEYSTORE` and `BUDDY_KEYSTORE_PASSWORD` (optionally `BUDDY_KEY_ALIAS`, `BUDDY_KEY_PASSWORD`). The version lives in `BuildInfo.java`, and the project layout is in [CONTRIBUTING.md](CONTRIBUTING.md#project-layout).

## License

[Apache-2.0](LICENSE). Geist fonts: SIL Open Font License. Icons: Material Symbols (Apache-2.0). Bundled proot (GPL-2.0), talloc (LGPL-3.0) and libandroid-shmem (BSD-3-Clause): see [third_party](third_party/README.md) for licences and source.
