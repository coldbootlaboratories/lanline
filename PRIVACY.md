# Privacy Policy — LANline

**Effective Date:** December 3, 2026  
**Developer:** Cold Boot Laboratories  
**Contact:** d@coldbootlabs.dev

LANline is built to be a private, local-first Android client for your own self-hosted AI servers. **Cold Boot Laboratories does not collect, store, sell, or share any of your personal data, chat history, prompts, files, or server credentials.**

---

## 1. Data Stored on Your Device

Everything you create or configure in LANline stays locally on your Android device:

- **Chats, folders, messages, drafts, and prompt shortcuts:** Stored locally in an on-device SQLite (Room) database.
- **Attachments (images, documents, PDFs):** Copied into LANline's private app storage so they can be sent to the server you choose. PDF text extraction happens 100% locally on your phone.
- **Server addresses, optional wake settings, and preferences:** Stored locally on-device.
- **Server API keys:** Encrypted at rest using the Android Keystore (AES-256-GCM) and excluded from Android cloud backups, phone-to-phone transfers, and local `.zip` exports.
- **Tailscale device keys (optional):** If you choose to sign in to the built-in Tailscale feature, Tailscale session state is stored in Android's `noBackupFilesDir` (excluded from Android cloud backups and phone-to-phone transfers) and deleted immediately if you sign out.

## 2. Network Connections

LANline has **no** developer backend, **no** telemetry, **no** crash reporting, and **no** advertising SDKs. The app only sends network traffic to:

1. **The server endpoints you explicitly add** — your own self-hosted AI servers (e.g., LM Studio, Hermes Agent, Ollama, llama.cpp, or vLLM over home Wi-Fi or your Tailscale network) or any third-party OpenAI-compatible API endpoint you choose to configure (e.g., OpenRouter, OpenAI, or LiteLLM). Any prompts, images, or files you send go directly to the endpoint you choose.
2. **Wake-on-LAN & optional Wake Webhooks** — *only* if you tap **Wake** for a server you configured with a MAC address (sends a local-network UDP magic packet on your Wi-Fi) or an optional Wake Webhook URL (sends a request directly to the URL you entered over LAN or your Tailscale network).
3. **Tailscale's coordination and DERP relay servers** — *only* if you explicitly choose to enable and sign in to the optional built-in Tailscale (`tsnet`) integration. Use of Tailscale is subject to Tailscale's own privacy policy.
4. **Google Play Billing** — *only* in the Google Play build (`play` flavor) if you choose to purchase or restore the optional Supporter Theme Pack. Payment processing is handled entirely by Google Play; Cold Boot Laboratories never receives your payment card details. The open-source GitHub build (`oss` flavor) contains zero Google Play SDKs.
5. **Android's system speech recognition & text-to-speech services** — *only* if you use optional voice dictation, Read-Aloud, or Hands-Free Voice conversation. Depending on your Android device settings, your system speech recognizer may process audio locally on-device or via your chosen OS speech provider.

## 3. Permissions Used

LANline only requests Android permissions when you use a feature that needs them:

- **Internet / Network State:** To connect to your configured servers, send optional Wake-on-LAN / wake signals, and detect Wi-Fi vs. cellular transitions.
- **Microphone / Record Audio (optional):** Only if you tap voice dictation or start Hands-Free Voice conversation (delegated to Android's system speech recognition service).
- **Notifications, Foreground Service & Wake Lock (optional):** Only to show active background reply progress, keep ongoing replies streaming briefly when you switch apps, and show "Reply Ready" alerts.

*(Taking a photo for an attachment launches Android's system camera app, so LANline does not request the Camera permission.)*

## 4. Local Backups & Data Deletion

- You can export your chats, folders, attachments, and server list to a local `.zip` archive at any time from **Server Nodes → Backup & Restore**. API keys and Tailscale credentials are never included in backups.
- You can delete individual chats, folders, servers, or uninstall LANline at any time to permanently erase all local app data.

## 5. Children's Privacy

LANline does not collect personal information from anyone, including children under 13 (or the applicable minimum age in your jurisdiction).

## 6. Changes & Contact

If this policy is updated in a future version of LANline, the updated version will be published in this repository with a revised effective date. Questions or privacy requests can be sent to **d@coldbootlabs.dev**.
