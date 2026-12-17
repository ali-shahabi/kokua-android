# Privacy Policy — Kōkua for Android

**Effective date:** [EFFECTIVE DATE — e.g. December 15, 2026]
**App:** Kōkua for Android (`com.alishahabi.kokua`)
**Developer:** [DEVELOPER / PUBLISHER NAME]
**Contact:** [CONTACT EMAIL]
**Public URL of this policy:** [PRIVACY POLICY URL — host this page and paste the URL into Google Play Console]

> **Note for publishing:** replace every `[BRACKETED PLACEHOLDER]` before hosting this page and submitting it to Google Play. This document is a good-faith draft describing what the app actually does; it is not legal advice — have it reviewed if you plan a commercial release.

## 1. Summary

Kōkua is an on-device personal AI agent for Android. The app is designed so that your messages, notifications, memories and chats stay on your phone. There is **no Kōkua account, no developer-operated server, no advertising, and no analytics or crash-reporting SDK**.

To answer you, Kōkua sends only the content needed for your request directly from your phone to **the AI provider you choose and configure with your own API key**, and — only when you ask it to search or read the web — your query or URL to public search/page services. The developer never receives that data.

## 2. Data the app accesses and stores on your device

Everything below is stored in the app's private storage on your phone (local database, preferences, and app-private files) and is not uploaded to the developer:

- **Chats and content you create:** messages in your continuous chat, goals, long-term memories, your assistant persona (`SOUL.md`), feed instructions and generated feed posts, approval requests and the activity log.
- **Photos you attach:** a copy of photos you pick with the Android photo picker is saved in app-private storage so the chat can display them and send them to your AI provider when relevant. The photo picker does not require storage permission.
- **Notifications (optional):** if you grant Notification access, the app reads notification titles, text, app name/package and time from other apps, stores them locally, filters noise on-device, and uses them for notification search, proactive check-ins and memory suggestions. You can turn this off in system settings and clear captured notifications in the app.
- **SMS messages (optional, read-only):** if you grant the Messages permission (`READ_SMS`), Kōkua reads your SMS inbox and sent messages (the latest 500) and stores them in a local index on your phone so it can search and summarize them when you ask. The app never requests `RECEIVE_SMS` or `SEND_SMS`, does not intercept incoming messages, and cannot send texts.
- **Voice input (optional):** the microphone button launches your device's system speech recognizer. Kōkua does not request the `RECORD_AUDIO` permission and does not record or store audio; only the text you choose to insert into the composer is used.
- **API keys:** keys you enter for your chosen AI provider(s) are stored encrypted with Android Keystore (AES-GCM) on your device. They are sent only to that provider to authenticate your requests.
- **A random session identifier:** the app generates a random identifier (e.g. `ses_…`) and sends it only to OpenCode Go as an `x-opencode-session` request header. It is not a hardware, advertising or account identifier.

### Google Play and sideload builds

Both the Google Play build and the sideload build request the same permissions: Internet, optional Notification access, optional read-only SMS access (`READ_SMS` only), optional post-notifications, and the system photo picker / speech recognizer. Message alerts posted by messaging apps (e.g. Google Messages, WhatsApp) can also be captured as notifications through Notification access, independently of SMS permission. SMS data stays on your device except for the excerpts needed when you ask Kōkua about them.

## 3. When data leaves your device, and to whom

Kōkua sends data off your device only in these cases, always over HTTPS:

1. **Your chosen AI provider** — when you send a chat message, use a tool, generate the Feed, run a proactive check, or scan for memories. The app sends the content needed for that request: your message and recent conversation context, rolling summary, relevant long-term memories, goals, your persona text, attached photos, and the results of local tools (e.g. matching texts — including SMS excerpts stored by the app — or notifications, or a web page's text). Your API key authenticates the request. You choose the provider during onboarding (OpenCode Go, OpenRouter, OpenAI/ChatGPT, Google Gemini, or a **custom OpenAI-compatible endpoint** whose base URL you enter), and their handling of the data is governed by their own terms and privacy policies. For a custom endpoint, requests go directly to the base URL you configure — use HTTPS for remote servers; plain http is accepted only for local/LAN servers such as localhost or private-network IPs.
2. **Web search and page-reading services** — only when you ask Kōkua to search or open a web page. The search query is sent to public search endpoints (Brave Search, Bing, Wikipedia, DuckDuckGo) and, if you ask it to read a page, the page URL is fetched directly or through the `r.jina.ai` reader proxy. Kōkua does not include your messages or memories in these requests.
3. **Actions you approve** — if you approve an approval card, the app opens the relevant link or another app (browser, SMS/email composer, Maps) on your device. What you do in those apps is governed by their own policies.

The developer does not receive, sell, rent, or share your data for advertising. No analytics, crash-reporting, or advertising SDKs are included.

## 4. Permissions

- **Internet:** talk to your AI provider and web services.
- **Notifications access (`NotificationListenerService`, optional):** read notifications so Kōkua can search them, suggest memories and reach out proactively. It also captures message alerts posted by messaging apps independently of SMS access.
- **Post notifications (`POST_NOTIFICATIONS`, optional):** show Kōkua's own proactive check-in notifications.
- **Photos:** selected through the system photo picker; no storage permission required.
- **Microphone:** handled by the system speech recognizer; no `RECORD_AUDIO` permission.
- **SMS (`READ_SMS`, optional):** read-only access to your SMS inbox and sent messages so Kōkua can search and summarize them locally when you ask. Both builds request `READ_SMS` only — no `RECEIVE_SMS`, no `SEND_SMS`, no message interception or sending.

## 5. Retention and deletion

Local data remains on your phone until you delete it:

- **Settings → Data controls:** clear chat history, clear captured texts & notifications (removes the SMS index and activity feed), forget all memories, or **Disconnect & reset everything** (removes all API keys and erases all local data).
- Individual memories, goals, approvals, feed posts and attached photos can be deleted in their respective screens.
- **Uninstalling the app** removes its local database, preferences, encrypted keys and private files.

Data already sent to a third-party AI or search provider is governed by that provider's retention and deletion policies; revoke or delete your data through your provider account as needed.

## 6. Security

- All network traffic to AI and web services uses HTTPS.
- API keys are encrypted at rest with Android Keystore.
- Android backup is disabled for the app (`allowBackup=false`), so its local data is not copied to cloud backups.
- No method of transmission or storage is completely secure; use a device lock and keep your provider API key private.

## 7. Children's privacy

Kōkua is not directed to children. Do not use the app if you are below the minimum age required by the laws of your country (at least 13, or 16 in some regions). [ADD ANY ADDITIONAL LOCAL REQUIREMENTS BEFORE PUBLISHING.]

## 8. International transfers

Your AI and search providers may process data on servers in other countries, subject to their own safeguards and policies.

## 9. Changes to this policy

We may update this policy as the app changes. The effective date at the top will be revised and, for material changes, the update will be noted in the app's release notes or on this page.

## 10. Contact

Questions about this policy or your data: **[CONTACT EMAIL]**, **[DEVELOPER / PUBLISHER NAME]**.
