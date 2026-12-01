# Privacy Policy — LANline

**Effective Date:** December 1, 2026  
**Developer:** Cold Boot Laboratories  
**Contact:** d@coldbootlabs.dev

LANline is built to be a private, local-first Android client for your own self-hosted AI servers. **Cold Boot Laboratories does not collect, store, sell, or share any of your personal data, chat history, prompts, files, or server credentials.**

---

## 1. Data Stored on Your Device

Everything you create or configure in LANline stays locally on your Android device:

- **Chats, folders, messages, and prompt shortcuts:** Stored locally in an on-device SQLite (Room) database.
- **Attachments (images, documents, PDFs):** Copied into LANline's private app storage so they can be sent to the server you choose. PDF text extraction happens 100% locally on your phone.
- **Server addresses and preferences:** Stored locally on-device.
- **Server API keys:** Encrypted at rest using the Android Keystore (AES-256-GCM) and excluded from Android cloud backups and local `.zip` exports.
- **Tailscale device keys (optional):** If you choose to sign in to the built-in Tailscale feature, Tailscale session state is stored in Android's `noBackupFilesDir` (excluded from Android cloud backups) and deleted immediately if you sign out.

## 2. Network Connections

LANline has **no** developer backend, **no** telemetry, **no** crash reporting, and **no** advertising SDKs. The app only sends network traffic to:

1. **The self-hosted server endpoints you explicitly add** (e.g., your LM Studio or Hermes Agent server over home Wi-Fi or your Tailscale network). Any prompts, images, or files you send go directly to your own server.
2. **Tailscale's coordination/DERP servers** — *only* if you explicitly choose to enable and sign in to the optional built-in Tailscale (`tsnet`) integration.
3. **Google Play Billing** — *only* in the Google Play build (`play` flavor) if you choose to purchase or restore the optional Supporter Theme Pack. The open-source GitHub build (`oss` flavor) contains zero Google Play SDKs.

## 3. Permissions Used

LANline only requests Android permissions when you use a feature that needs them:

- **Internet / Network State:** To connect to your configured self-hosted servers and detect Wi-Fi vs. cellular transitions.
- **Camera (optional):** Only if you choose to take a photo inside the chat attachment picker.
- **Microphone / Record Audio (optional):** Only if you tap the voice dictation button.
- **Notifications (optional):** Only to show active background reply progress and "Reply Ready" alerts when you switch apps while a server is responding.

## 4. Local Backups & Data Deletion

- You can export your chats, folders, attachments, and server list to a local `.zip` archive at any time from **Server Nodes → Backup & Restore**. API keys and Tailscale credentials are never included in backups.
- You can delete individual chats, folders, servers, or uninstall LANline at any time to permanently erase all local app data.

## 5. Children's Privacy

LANline does not collect personal information from anyone, including children under 13.

## 6. Changes & Contact

If this policy is updated in a future version of LANline, the updated version will be published in this repository with a revised effective date. Questions or privacy requests can be sent to **d@coldbootlabs.dev**.
