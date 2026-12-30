# Pilote

An Android app that lets Claude use your phone. You ask for something, it reads the screen, opens apps, taps and types for you.

Everything runs on the phone: no PC, no root, no Pilote account.

Personal project, not affiliated with Anthropic. [Version française](README.fr.md)

## Read this first

**Your Pilote link gives control of your phone to whoever has it.** Don't share it, don't show it in a screenshot or a video. If it leaks, tap "Changer le code secret" in the app.

- Pilote does nothing until you tap Démarrer (Start).
- Apps on the protected list are invisible and untouchable for Claude. Add your bank and your password manager to it.
- What Claude reads on the screen goes into your Claude conversation.

## Install

Android 8 or later. Screenshots need Android 11 or later. The app itself is in French for now.

1. Download `pilote.apk` from [Releases](../../releases/latest) and install it.
2. Open Pilote and tap "Activer l'accessibilité". If Android blocks it: app info, three dots at the top, "Allow restricted settings".
3. Pick "Lien rapide", tap Démarrer, copy the link.
4. In Claude: Customize, Connectors, Add custom connector, paste the link.

Claude's free plan allows one custom connector, so it works there too.

Play Protect may warn you about an unknown developer, because the app isn't on the Play Store. The code is here if you want to check it or build it yourself.

### Keep the same link

The quick link changes every time you start. For a fixed one, create a free ngrok account, paste Pilote's SSH key at https://dashboard.ngrok.com/ssh-keys, then enter your domain in the app.

### With Claude Code, on the same Wi-Fi

    claude mcp add --transport http pilote http://IP:8765/CODE/mcp

## What Claude can do

| Tool | What it does |
|---|---|
| `phone_observe` | Read the screen as text, with a screenshot if needed |
| `phone_act` | Run several gestures in a row: tap, type, scroll, open an app, wait |
| `phone_apps` | List installed apps |

## Build

    ./build.sh

On Debian or Ubuntu, without Android Studio. The packages are listed at the top of the script. It creates your own signing key the first time: keep it private, and uninstall the official build before installing yours.

## The code

- `src/.../core/`: MCP server, HTTP, SSH tunnel
- `PilotService`: accessibility, gestures, screenshots, safeguards
- `Screen`: turns the screen into text
- `lib/jsch-src`: JSch 0.1.55, patched for RSA SHA-2 signatures
- `stubs/`: recent Android signatures, compile only

## License

MIT. JSch keeps its BSD license, in `lib/JSCH-LICENSE.txt`.
