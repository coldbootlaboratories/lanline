# LANline

**LANline** is a fast, private, native Android chat client built for your own self-hosted AI servers like **LM Studio** and **Hermes Agent** (plus **Ollama**, **llama.cpp**, **vLLM**, or any OpenAI-compatible gateway) over home Wi-Fi or remotely via an embedded **Tailscale (`tsnet`)** client that **doesn't take up Android's VPN slot**.

Zero ads. Zero analytics. Zero cloud logins. Zero bundled on-device LLM bloat. I just vibe coded something I couldn't find.

---

## Screenshots

| Chat & `<think>` Reasoning | Multi-Session Sidebar | Servers, Tailscale & Wake-on-LAN |
| :---: | :---: | :---: |
| <img src="docs/screenshots/chat-markdown.png" width="250" alt="LANline chat with Markdown, code block, and collapsible thinking card" /> | <img src="docs/screenshots/sidebar-active.png" width="250" alt="LANline sidebar showing Active Now concurrent chats, folders, and live status" /> | <img src="docs/screenshots/servers-tailscale.png" width="250" alt="LANline Server Nodes screen with Embedded Tailscale, dual Wi-Fi/Tailscale pairing, and Wake-on-LAN" /> |

---

## Download

- **GitHub Releases (Free & Open Source):** Download the latest signed `arm64-v8a` APK (Android 8.0+) from the [Releases](https://github.com/coldbootlaboratories/lanline/releases) page (contains zero Google Play SDKs).
- **Automatic Updates with Obtainium:** Android users can install and auto-update LANline directly from GitHub Releases using [Obtainium](https://obtainium.imranr.dev/) — just add `https://github.com/coldbootlaboratories/lanline`.
- **Google Play:** *(Coming soon)*

---

## Features

- **Multi-Node OpenAI-Compatible Support & Quick Presets:** One-tap presets for **LM Studio** (`:1234/v1`), **Hermes Agent** (`:8642/v1`), **Ollama**, **LiteLLM Proxy**, **OpenRouter**, and **OpenAI API** — plus any custom OpenAI-compatible endpoint (`llama.cpp`, `vLLM`, etc.) — with optional per-server Bearer API keys encrypted via Android Keystore (AES-256-GCM).
- **Direct Wi-Fi + Built-In Tailscale (`tsnet`) Auto-Switching:**
  - Uses direct LAN speed when you're on home Wi-Fi.
  - Seamlessly switches to an embedded Go `tsnet` WireGuard tunnel when you leave the house, leaving Android's system VPN slot completely free for another VPN.
  - Includes a built-in Tailscale peer picker to discover machines on your tailnet, plus an optional *"Prefer Home Wi-Fi"* toggle so untrusted hotel/café Wi-Fi doesn't hijack your route.
- **Wake-on-LAN & Remote Wake Webhooks:** Wake a sleeping home AI PC straight from LANline using a local Wi-Fi Wake-on-LAN magic packet or an optional remote Wake Webhook (over LAN or Tailscale), and wait automatically until the server comes online.
- **Concurrent Multi-Session Command Center:**
  - Stream multiple chats in parallel across different servers with an **Active Now** sidebar quick-switcher and multi-session background notifications.
  - **Queue Next** or **Stop & Steer** while a model or agent is still replying.
  - Switch servers or models mid-conversation without starting over.
- **Live Health Dots, LM Studio VRAM Status & Context Meter:** Foreground-only reachability pings with Online / Checking / Offline dots, LM Studio loaded-model indicators and `"Loading model…"` status, reply speed (`tok/s`), visual context-window usage bar, and a one-tap **Continue** button when a reply hits the token limit.
- **Project Folders & Pinning:** Organize chats into color-coded collapsible folders in the sidebar, pin important chats or folders to the top, keep per-chat unsent drafts automatically, and search across all conversations with fast local SQLite search.
- **Smooth Streaming & Reasoning/Tool Cards:** Real-time W3C SSE streaming with Markdown rendering, syntax-friendly code blocks, collapsible `<think>` reasoning cards, and graceful support for Hermes Agent's custom tool-progress SSE events.
- **Multimodal Attachments & Offline PDF Reading:** Attach photos (gallery or system camera), text/code files, or PDFs (text extracted 100% locally on-device with PDFBox). Also supports Android's system **"Share to LANline"** sheet.
- **Hands-Free Voice & Default Phone Assistant:** Built-in voice dictation, chunked Read-Aloud (TTS), a continuous **Hands-Free Voice** conversation loop (speak → hear answer → auto-listen), and **Android Default Digital Assistant** support so LANline is one gesture away.
- **Power-User Chat Tools:**
  - Per-server and per-chat tuning (System Prompt, Temperature, Max Tokens)
  - Regenerate, Edit & Resend, and **Conversation Branching** from any message
  - Reusable **Prompt Shortcuts**
  - **Background Replies & "Reply Ready" Notifications** so long responses keep streaming when you switch apps
  - Markdown chat export & portable offline `.zip` Backup / Restore (API keys and Tailscale auth are never included in backups)
- **Only one Easter Egg:** Didn't want to bloat it too much.

---

## Custom Themes & Open Source

The GitHub release (`oss` flavor) is the **full, 100% unlocked LANline experience** out of the box — zero paywalls, zero compile flags, and zero Google Play SDKs:
- **Built-in Custom Themes** (including Castle Keep and the hidden retro Easter Egg)
- **Theme Studio** (create, edit, and share `.json` theme packs)
- **AI Theme Generator** (one-tap prompt to let your own LLM design a custom theme JSON)

A future **Google Play** listing may offer an optional supporter add-on to help fund ongoing development without ads or subscriptions, while the GitHub open-source release stays completely free and unlocked.

---

## Building from Source

### Prerequisites
- **JDK 17 or 21**
- **Android SDK** (API 36)
- *(Optional, only if rebuilding the Go Tailscale bridge)* **Go 1.27+**, `gomobile`, and Android NDK

### Build Commands

| Target | Command | Notes |
| --- | --- | --- |
| **GitHub Open-Source Release APK** | `./gradlew assembleOssRelease` | Slim `arm64-v8a` APK, fully unlocked, zero Google Play SDKs |
| **Google Play Release Bundle** | `./gradlew bundlePlayRelease` | `.aab` with Play Billing for `lanline_theme_pack` |
| **Unit Tests (All Flavors)** | `./gradlew testOssDebugUnitTest testPlayDebugUnitTest` | Pure JVM unit test suite |

On Windows PowerShell, replace `./gradlew` with `.\gradlew.bat`.

### Custom Release Signing (Optional)
Create a gitignored `keystore.properties` file in the repository root:

```properties
storeFile=path/to/your-release.keystore
storePassword=your-store-password
keyAlias=your-key-alias
keyPassword=your-key-password
```

If `keystore.properties` is omitted, release builds fall back to the local Android debug keystore for personal sideloading.

### Rebuilding `tsnet-bridge.aar` (Optional)
The prebuilt Go `tsnet` bridge lives in `app/libs/tsnet-bridge.aar` with full source in `tsnet-bridge/`. To rebuild it yourself:

- **Windows PowerShell:** `.\tsnet-bridge\build_aar.ps1`
- **macOS / Linux:**
  ```bash
  cd tsnet-bridge
  gomobile bind -v -trimpath -target="android/arm64,android/amd64" -androidapi=26 -tags="ts_omit_logtail" -ldflags="-s -w -buildid=" -o ../app/libs/tsnet-bridge.aar .
  ```

---

## Privacy & Security

- LANline communicates **only** with the server endpoints and optional wake targets you explicitly configure (and Tailscale's coordination servers only if you choose to enable and sign in to the built-in Tailscale feature).
- Per-server API keys are encrypted using Android Keystore (AES-256-GCM) and excluded from Android cloud backups, phone-to-phone transfers, and local `.zip` backups.
- The `oss` flavor contains zero Google Play dependencies, zero analytics, and zero crash-reporting SDKs.
- See [PRIVACY.md](PRIVACY.md) for the full Privacy Policy.

---

## License

LANline is licensed under the **GNU General Public License v3.0 (GPL-3.0)** — see [LICENSE](LICENSE) for details.
