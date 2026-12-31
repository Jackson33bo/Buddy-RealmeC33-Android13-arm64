# Vexa phone bridge (stdio)

**This needs the free Vexa app on your Android phone: [download the APK](https://github.com/Jackson33bo/vexa/actions/workflows/build.yml) or see [Vexa on GitHub](https://github.com/Jackson33bo/vexa).** Vexa lets AI agents read your screen, tap and type, and asks before anything risky. No root, no adb.

Vexa's phone tools (read the screen, tap, type, scroll, open apps, screenshots, notifications, the background browser…) are an MCP server inside the Vexa app on your Android phone. This bridge speaks MCP over stdio and passes every request on to Vexa, for any MCP client that starts servers as a command. It has no dependencies (Node 18+).

## From a computer (over Tailscale)

With the phone and the computer on the same tailnet, switch on **Settings → Phone tools in your own sessions → Phone tools on Tailscale** in Vexa. It shows the phone's address. Then:

```bash
claude mcp add -s user phone -e BUDDY_URL=http://<phone's Tailscale address>:8865 -- npx -y buddy-phone-bridge
```

On Windows (not WSL), Claude Code starts npx through cmd: `... -- cmd /c npx -y buddy-phone-bridge`.

Or in any MCP client's config:

```json
{
  "mcpServers": {
    "phone": {
      "command": "npx",
      "args": ["-y", "buddy-phone-bridge"],
      "env": { "BUDDY_URL": "http://<phone's Tailscale address>:8865" }
    }
  }
}
```

The first time the agent uses a phone tool, the phone asks you to pair this computer, on a card that names it and its Tailscale address. Approve it and the bridge keeps the key it gets in your settings folder (`~/.config/buddy-phone-bridge/keys.json`, or `%APPDATA%\buddy-phone-bridge\keys.json` on Windows), so later starts need no card. Remove the computer in Vexa's Settings and its key stops working: the next call asks to pair again.

## On the phone itself (Termux)

```bash
BUDDY_URL=http://127.0.0.1:8865 BUDDY_TOKEN=<token from Vexa's Settings> npx -y buddy-phone-bridge
```

Most agents on the phone connect to `http://127.0.0.1:8865/mcp` directly instead: Vexa's Settings give the command for Claude Code, Codex, OpenCode, Antigravity, Grok, Copilot and Pi.

## Settings

- `BUDDY_URL`: Vexa's address, with or without `/mcp`. Set it always: the package on npm is Buddy's, and without it it looks for Buddy (port 8765).
- `BUDDY_TOKEN`: a token to use instead of pairing (with or without `Bearer `).

When Vexa can't be reached, the bridge still lists the tools (from `tools.json`, a copy of Vexa's list) and each call says why it couldn't run; that's also what happens in the Dockerfile's container, which has no phone.

Vexa is an independent project, not made by or affiliated with Anthropic, OpenAI, Google or xAI.
