# Publishing Kōkua on Google Play — release checklist

Everything needed to upload the `play` flavor to Google Play Console. Both flavors now restore **read-only Messages access** — `READ_SMS` only, with **no `RECEIVE_SMS` / `SEND_SMS`** and **no `SmsReceiver`** — so the `play` flavor can search and summarize the SMS inbox locally alongside optional Notification access. The `sideload` APK remains the personal-install build. **Play policy warning:** Google Play restricts SMS permissions to the default SMS handler or approved exceptions; publishing the `play` build with `READ_SMS` needs a policy exception/declaration or a Play variant without SMS (see §6).

Related docs: [`PRIVACY_POLICY.md`](PRIVACY_POLICY.md) (draft policy to host) · [`DATA_SAFETY.md`](DATA_SAFETY.md) (Data safety answer key).

## 1. Build the Play artifact

```bash
# Android App Bundle for Play Console (signed with the upload key)
./gradlew :app:bundlePlayRelease
# -> app/build/outputs/bundle/playRelease/app-play-release.aab  (copy: dist/Kokua-1.3.0-play.aab)

# Optional: local release APK / debug APK of the Play flavor for smoke testing
./gradlew :app:assemblePlayRelease       # app/build/outputs/apk/play/release/app-play-release.apk
./gradlew :app:assemblePlayDebug         # app/build/outputs/apk/play/debug/app-play-debug.apk
                                         # (applicationId com.alishahabi.kokua.play.debug — installs beside sideload debug)
```

- **Upload key:** `keystore/kokua-release.jks`, alias `kokua` (credentials in `keystore.properties`). Back both files up somewhere safe; enable **Play App Signing** so Google keeps the app signing key. If this keystore is lost before Play App Signing is active, you cannot update the listing with a new key.
- **Version:** `versionCode = 4` / `versionName = "1.3.0"` in `app/build.gradle.kts`. Bump `versionCode` for every Play upload.
- **Verify before upload:**

```bash
# AAB is signed
jarsigner -verify app/build/outputs/bundle/playRelease/app-play-release.aab   # -> "jar verified."

# Play release APK: package id, version (4 / 1.3.0), targetSdk, and permissions
BT=/Users/alishahabi/Library/Android/sdk/build-tools/36.1.0
$BT/aapt2 dump badging app/build/outputs/apk/play/release/app-play-release.apk \
  | grep -E "^package:|uses-permission:"
# expected permissions: INTERNET, READ_SMS, RECEIVE_BOOT_COMPLETED, POST_NOTIFICATIONS, WAKE_LOCK,
# ACCESS_NETWORK_STATE, FOREGROUND_SERVICE, <appId>.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION
# must contain READ_SMS (read-only Messages access) and must NOT contain RECEIVE_SMS, SEND_SMS or READ_CALL_LOG.
```

`DistributionFlavorTest` runs on both flavors and verifies the manifest requests `READ_SMS` only (no `RECEIVE_SMS`/`SEND_SMS`), `BuildConfig.SMS_INBOX = true`, `search_messages` is offered and executable, and demo message prompts route to `search_messages`.

## 2. Play Console setup

1. **Create the app** (Play Console → All apps → Create app): name **Kōkua — Personal AI Agent**, default language English (US), type App, Free. Package name stays `com.alishahabi.kokua`.
2. **App access** — No app account/login. **Important reviewer note:** AI chat requires the user to connect their own provider API key (OpenCode Go, OpenRouter, OpenAI, Google Gemini, or a custom OpenAI-compatible endpoint); there is no developer-provided key. Write clear review instructions: onboarding → the app does not collect accounts; the reviewer can navigate onboarding, settings and the offline surfaces; live chat is only possible with the reviewer's own provider key. *This BYOK requirement is the biggest review risk — see Section 6.*
3. **Ads** — No ads.
4. **Content rating** — complete the questionnaire (category Utility/Productivity; no violence, gambling, etc.; answer “yes” to user-generated/AI-generated content where asked, and check the resulting rating — typically Everyone / 3+ or Teen).
5. **Target audience** — 18+ (recommended; avoids Families policy obligations).
6. **Privacy policy** — follow `PRIVACY_POLICY.md`: replace the `[BRACKETED PLACEHOLDERS]` (developer name, contact email, effective date), remove the “Note for publishing”, host it at a public URL (GitHub Pages / Notion / your site), and paste that URL into Play Console. The URL must be reachable without login.
7. **Data safety** — fill the form using `DATA_SAFETY.md` (collected: chat/other in-app messages, SMS/MMS read on-device when the user asks about messages, photos, other user-generated content, in-app search history, random session ID; encrypted in transit; deletion available in-app; no ads/analytics SDKs).
8. **Sensitive permissions / special access** — the Play build uses **Notification access** (`NotificationListenerService`) and **read-only Messages access** (`READ_SMS`) besides ordinary permissions:
   - The app explains Notification access in onboarding (“Reads notifications from other apps so Kōkua can notice important ones and reach out when it matters”) and in Settings → Permissions / Activity → Access & approvals. Screenshots: `docs/screenshots/22-connect-provider.png`, `docs/screenshots/37-activity.png`.
   - If Play Console asks for a declaration/description for Notification access, state: optional user-granted access to read notifications on-device for notification search, proactive check-ins and memory suggestions; data stays on-device except excerpts sent to the user's chosen AI provider; user can disable it in system settings and delete captured data in Settings → Data controls.
   - For **SMS (`READ_SMS`)**, the app explains it in onboarding → Access, Settings → Permissions and Activity → Access: optional user-granted read-only access used to index SMS inbox/sent messages locally so Kōkua can search and summarize them when asked; the app never receives or sends SMS (`RECEIVE_SMS`/`SEND_SMS` and `SmsReceiver` are not present); data stays on-device except excerpts sent to the user's chosen AI provider when the user asks about messages; the user can revoke SMS permission in system settings and delete the local SMS index in Settings → Data controls. **This permission requires a Play SMS/Call Log declaration and is likely to need a policy exception — see §6.**
   - **Do not declare** Call Log, Accessibility, All files access, or `QUERY_ALL_PACKAGES` — the Play build uses none of these (the only `<queries>` entries are for the system speech recognizer).
9. **Government apps / Financial features / Health / News** — all No.

## 3. Testing tracks

- **Internal app sharing** — upload the `.aab`, share the link. No review, installs through Play Store (no “app scan recommended” sideload warning).
- **Internal testing** — up to 100 testers by email/Google Group; useful for device coverage before closed testing.
- **Closed testing** — required before production for new personal developer accounts: **12 testers opted in for 14 consecutive days**, then apply for production access. Recruit real testers, collect feedback, and keep the track active for the full 14 days.
- **Production** — create a release, upload the `.aab`, add release notes, roll out (staged 10–20% first).

## 4. Store listing assets

- **App name (≤30 chars):** `Kōkua — Personal AI Agent`
- **Short description (≤80 chars, suggestion):** `Your on-device AI agent: remembers you, searches the web, plans goals.` (68 chars)
- **Full description (suggestion, adapt as needed):**

  > Kōkua is a personal AI agent that lives on your Android phone. One continuous chat with long-term memory, powered by the AI provider you choose — OpenCode Go, OpenRouter, ChatGPT (OpenAI), Google Gemini, or any custom OpenAI-compatible endpoint — using your own API key.
  >
  > • One continuous chat with long-term memory and a rolling summary
  > • Telegram-style compact header with blurred, fading chat chrome and a floating translucent composer
  > • Scheduled messages: ask Kōkua to message you at a time or every day — it arrives in chat and as a notification, even when the app is closed
  > • Thinking effort control (Default / Low / Medium / High) for reasoning-capable models
  > • Notices what matters: reads notifications on-device and speaks up only when something deserves you, with optional proactive Android notifications
  > • Optional read-only SMS search so Kōkua can summarize your texts when you ask
  > • Search the web and read pages with clickable sources
  > • Plan and track goals; save memories; organize ideas in the Feed
  > • Photo attachments, voice dictation via your device's speech recognizer, and RTL-friendly chat
  > • Clean Classic light and dark themes
  > • Private by design: no account, no ads, no analytics; chats, memories, texts and notifications stay on your phone and only needed excerpts go to your chosen AI provider
  >
  > You need your own API key (or a local OpenAI-compatible server) to chat.
- **App icon:** 512×512 PNG (export from `app/src/main/res/mipmap-xxxhdpi/ic_launcher.png` or render the adaptive foreground on the blue background).
- **Feature graphic:** 1024×500 PNG (logo + short tagline on the brand blue `#0A7CFF`).
- **Phone screenshots:** at least 2 (max 8), 16:9 or 9:16, min 320 px. Capture fresh ones from the **Play release build** — several existing `docs/screenshots/*` were taken in debug demo mode and show a “Demo mode” chip or the debug onboarding entry. Good candidates: Welcome, Connect an AI provider (including Custom OpenAI-compatible), Chat with a real provider key, Goals, Feed, Library, Settings → Permissions (Notifications / Messages / Kōkua notifications), Appearance, Routines (scheduled messages).
- **Category:** Productivity (or Personalization). **Contact email:** `[CONTACT EMAIL]` (same as privacy policy).

## 5. Pre-upload verification (done on this machine)

- `:app:testPlayDebugUnitTest` — **81 JVM tests pass** per flavor; `:app:connectedPlayDebugAndroidTest` — **29 instrumented tests pass** per flavor (includes `DistributionFlavorTest`, run on both flavors, verifying `READ_SMS` only — no `RECEIVE_SMS`/`SEND_SMS` — plus `SMS_INBOX = true`, `search_messages` execution and demo routing; `AgentAutomationTest` covers scheduled messages).
- Both flavors' debug/release manifests were checked with `aapt2 dump badging`: `READ_SMS` is present; `RECEIVE_SMS`, `SEND_SMS` and `SmsReceiver` are absent. `DistributionFlavorTest` passes on the Play debug package (`com.alishahabi.kokua.play.debug`) and sideload debug.
- `jarsigner -verify` passes on `app-play-release.aab`; the AAB manifest strings contain `READ_SMS` only (no `RECEIVE_SMS`/`SmsReceiver`).
- Play release APK badging shows `versionCode='4' versionName='1.3.0'`; sideload release APK shows the same version with identical permission list (the flavors now share the same feature set, differing only in packaging/output paths).
- The v1.3.0 sideload release APK (`dist/Kokua-1.3.0.apk`) was smoke-installed on the emulator: launches to Welcome (no debug demo entry), Get started → Connect an AI provider lists all five provider options, Back works; v2 signature verified.

## 6. Open policy risks (decide before submitting)

1. **READ_SMS / SMS policy risk (new in 1.3.0):** both flavors now request read-only Messages access (`READ_SMS` only, no `RECEIVE_SMS`/`SmsReceiver`) so Kōkua can search and summarize SMS locally. Google Play's SMS/Call Log permissions policy restricts `READ_SMS` to apps whose core functionality is being the default SMS handler (or narrow approved exceptions). This is fine for personal sideloaded installs, but a public Play upload will likely be rejected unless you obtain a policy exception or ship a Play-only variant without `READ_SMS` (and hide the Messages UI / drop `search_messages`, as earlier Play builds did). Decide before submitting; `DATA_SAFETY.md` declares SMS/MMS accordingly.
2. **BYOK / no-key review risk:** the Play release cannot get past onboarding without a user-supplied provider API key. Reviewers may reject an app they can't fully exercise (“login/credential required”). Options if rejected: provide detailed reviewer instructions (accepted for some BYOK apps), or ship a limited, free, offline or developer-funded trial mode (product + cost decision — not implemented).
3. **Notification access is sensitive:** Play scrutinises `NotificationListenerService`. The use is core to the “notices what matters” feature and is disclosed in-app; if rejected, the fallback is a Play flavor without notification access too (chat + user-initiated features only). Not implemented.
4. **AI-generated content:** content-rating questionnaire and Play's AI-Generated Content policy require honest answers; the app has no in-app reporting/blocking because it is a single-user assistant (no social feed/other users). Monitor for policy changes.
5. **Data safety “shared” classification:** see the note in `DATA_SAFETY.md`; the conservative answer is Shared = Yes with the user's chosen provider.
6. **Closed testing gate:** new personal accounts need 12 testers × 14 days before production — plan for it.
