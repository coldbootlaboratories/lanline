# LANline

**LANline** is a fast, private, native Android chat client built exclusively for your own self-hosted AI servers — like **LM Studio** and **Hermes Agent** — over home Wi-Fi or remotely via an embedded **Tailscale (`tsnet`)** client that **doesn't take up Android's VPN slot**.

Zero ads. Zero analytics. Zero cloud logins. Zero bundled on-device LLM bloat. Just a clean, native Jetpack Compose interface talking directly to your own hardware.

---

## Download

- **GitHub Releases (Free & Open Source):** Download the latest signed `arm64-v8a` APK from the [Releases](https://github.com/coldbootlaboratories/lanline/releases) page (contains zero Google Play SDKs).
- **Google Play:** *(Coming soon)*

---

## Features

- **Multi-Node OpenAI-Compatible Support:** Save as many self-hosted endpoints as you like (LM Studio `:1234/v1`, Hermes Agent `:8642/v1`, llama.cpp server, vLLM, Ollama `/v1`, etc.) with optional per-server Bearer API keys encrypted via Android Keystore (AES-256-GCM).
- **Direct Wi-Fi + Built-In Tailscale (`tsnet`) Auto-Switching:**
  - Uses direct LAN speed when you're on home Wi-Fi.
  - Seamlessly switches to an embedded Go `tsnet` WireGuard tunnel when you leave the house — leaving Android's system VPN slot completely free for another VPN.
  - Includes a built-in Tailscale peer picker to discover machines on your tailnet.
- **Live Server Health Checks:** Foreground-only reachability pings with fresh non-keep-alive connections, transient glitch confirmation, and automatic Tailscale Doze recovery so your server dots accurately show Online / Checking / Offline without battery drain.
- **Project Folders & Pinning:** Organize chats into color-coded collapsible folders in the sidebar, pin important chats or folders to the top, and search across all conversations with fast local SQLite search.
- **Smooth Streaming & Reasoning/Tool Cards:** Real-time W3C SSE streaming with Markdown rendering, syntax-friendly code blocks, collapsible `<think>` reasoning cards, and graceful support for Hermes Agent's custom tool-progress SSE events.
- **Multimodal Attachments & Offline PDF Reading:** Attach photos (gallery or camera), text/code files, or PDFs (text extracted locally on-device with PDFBox). Also supports Android's system **"Share to LANline"** sheet.
- **Voice & Read-Aloud:** Built-in voice dictation and chunked Read-Aloud (TTS).
- **Power-User Chat Tools:**
  - Per-server and per-chat tuning (System Prompt, Temperature, Max Tokens)
  - Regenerate, Edit & Resend, and **Conversation Branching** from any message
  - Reusable **Prompt Shortcuts**
  - **Background Replies & "Reply Ready" Notifications** so long responses keep streaming when you switch apps
  - Markdown chat export & portable offline `.zip` Backup / Restore (API keys and Tailscale auth are never included in backups)
- **Retro Easter Egg:** Tap the retro LANline badge on the welcome screen or drawer — there's a hidden 1998 surprise waiting if you're persistent.

---

## Support LANline & Custom Themes (The Honor System)

All core LANline features — including embedded Tailscale, folders, pinning, live health checks, multimodal attachments, PDFs, voice, background replies, backups, shortcuts, branching, and the hidden retro Easter Egg — are **100% free and open source**.

To help support ongoing development without ads, subscriptions, or crippling the app, the **Google Play** version offers an optional one-time **$2.99 Supporter Theme Pack** unlocking:
- **Castle Keep** (built-in stone, crimson & parchment theme)
- **Theme Studio** (create, edit, and share `.json` theme packs)
- **AI Theme Generator** (one-tap prompt to let your own LLM design a custom theme JSON)

### Want to skip the $2.99 and compile Custom Themes yourself?
Totally fair — LANline runs on the honor system! Clone this repo and pass `-PunlockThemes=true` when building the `oss` flavor:

```bash
./gradlew assembleOssRelease -PunlockThemes=true
```

No Google Play Billing SDK is ever included in the `oss` flavor.

---

## Building from Source

### Prerequisites
- **JDK 17 or 21**
- **Android SDK** (API 35)
- *(Optional, only if rebuilding the Go Tailscale bridge)* **Go 1.23+**, `gomobile`, and Android NDK

### Build Commands

| Target | Command | Notes |
| --- | --- | --- |
| **GitHub Open-Source Release APK** | `./gradlew assembleOssRelease` | Slim `arm64-v8a` APK, zero Google Play SDKs |
| **Open-Source APK + DIY Themes** | `./gradlew assembleOssRelease -PunlockThemes=true` | Unlocks Custom Themes, Castle Keep & Theme Studio |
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

- LANline communicates **only** with the server endpoints you explicitly configure (and Tailscale's coordination servers only if you choose to enable and sign in to the built-in Tailscale feature).
- Per-server API keys are encrypted using Android Keystore (AES-256-GCM) and excluded from local `.zip` backups.
- The `oss` flavor contains zero Google Play dependencies, zero analytics, and zero crash-reporting SDKs.
- See [PRIVACY.md](PRIVACY.md) for the full Privacy Policy.

---

## License

LANline is licensed under the **GNU General Public License v3.0 (GPL-3.0)** — see [LICENSE](LICENSE) for details.
