# Google Play — Data safety answers (Kōkua `play` flavor)

This is a working answer key for the Play Console **Data safety** form for the `play` release flavor (`com.alishahabi.kokua`, version 1.3.0). It reflects what the code actually does — see `docs/PRIVACY_POLICY.md` and the `play` flavor notes below. Play Console's wording changes over time; match each answer to the current question text and have these declarations reviewed before publishing. The form is a legally binding declaration, not just metadata.

## Which build this describes

- **`play` flavor (1.3.0):** requests **`READ_SMS` only** (no `RECEIVE_SMS`, no `SEND_SMS`, no `SmsReceiver`) to index SMS inbox/sent messages locally on-device so Kōkua can search and summarize them when the user grants Messages permission and asks about them. Notification access (`NotificationListenerService`) is separate and optional. **Play policy note:** `READ_SMS` on a non-default-SMS app needs a Play policy declaration/exception or a Play variant without SMS — see `PLAY_RELEASE.md` §6.
- **No developer server, no account, no ads, no analytics/crash SDKs.** The app has no login; the only keys are the user's own AI provider API keys, stored on-device in Android Keystore AES-GCM.
- **Data does leave the device** when the user chats, asks about messages, generates the Feed, runs proactive/memory checks, uses web search/browse, or attaches a photo: the content needed for that request — including SMS excerpts when the user asks about messages — goes directly from the phone to the AI provider the user chose with the user's own key (OpenCode Go, OpenRouter, OpenAI, Google Gemini, or a custom OpenAI-compatible endpoint the user configured), and search queries/URLs go to public search/reader services. The developer never receives it. Play's Data safety rules count this as **collection** (and, conservatively, **sharing** with third parties) even though the developer is not the recipient.

## Top-level answers

| Play Console question | Answer | Why |
|---|---|---|
| Does your app collect or share any of the required user data types? | **Yes** | Chat content, SMS excerpts (when the user asks about messages), photos, notification excerpts, memories/goals, and search queries are transmitted off-device to the user's chosen AI provider and to public search/reader services over HTTPS. |
| Is all of the user data collected by your app encrypted in transit? | **Yes** | Every AI/search/reader call uses HTTPS (OkHttp default TLS). |
| Do you provide a way for users to request that their data is deleted? | **Yes** | No developer-held server data. All app data is stored locally and can be deleted in-app (Settings → Data controls → “Disconnect & reset everything”, clear chat, clear captured notifications, forget memories) or by uninstalling. For data held by the user's AI provider, deletion is handled through that provider account. |
| Is your app's data collection optional for users? | **Optional/required differs by type** — see table | Chat/photos/web search are user-initiated; connecting a provider key is needed to use the agent. |

## Data types to declare

Suggested answers (conservative):

| Data type (Play Console category) | Collected | Shared | Optional? | Purpose(s) | Notes / what triggers it |
|---|---|---|---|---|---|
| **Messages → Other in-app messages** | Yes | Yes — with the user's chosen AI provider | Optional (user sends a chat) | **App functionality** | Chat messages the user types to Kōkua, plus conversation context needed to answer (recent turns, rolling summary). Also: notification text captured via Notification access (can include message alerts from apps like Messages, WhatsApp, Gmail). |
| **Messages → SMS or MMS** | Yes | Yes — with the user's chosen AI provider | Optional (user grants `READ_SMS` and asks about messages) | **App functionality** | Only when permission is granted and the user asks Kōkua about texts: the app reads SMS inbox/sent messages (latest 500) into a local Room index and sends matching excerpts to the user's chosen AI provider for the request. No `RECEIVE_SMS`/`SEND_SMS`; the developer never receives SMS data. |
| **Photos and videos → Photos** | Yes | Yes — with the user's chosen AI provider | Optional | **App functionality** | Only photos the user attaches with the system photo picker; sent to a vision-capable model when relevant and stored in app-private storage. |
| **App activity → Other user-generated content** | Yes | Yes — with the user's chosen AI provider | Optional | **App functionality** | Long-term memories, goals, persona (`SOUL.md`), feed instructions, notification excerpts used for proactive checks/memory scans. |
| **App activity → In-app search history** | Yes | Yes — with public search/reader services (Brave, Bing, Wikipedia, DuckDuckGo, `r.jina.ai`) | Optional | **App functionality** | Only when the user asks Kōkua to search or browse the web; the query or URL is sent without messages/memories. |
| **Device or other IDs → Other IDs** | Yes | Yes — only with OpenCode Go | Optional | **App functionality** | A random app-generated session id (`ses_…`, 12 random bytes, stored locally) sent as `x-opencode-session` to OpenCode Go only. Not a hardware, advertising or account identifier. Declare conservatively if the form asks about “other IDs”. |

### About “Shared” for the AI provider

Play defines *sharing* as transferring data to a third party; service providers acting on the developer's behalf are not “sharing”. Here the provider is chosen and keyed by the user, not by the developer, so the conservative answer is **Shared: Yes** (with the recipient being the AI/search provider the user selected). If you use a different reading, document the rationale in your records — do not mark it “not shared” without checking Play's current definitions and, preferably, legal advice. In either case the data is **Collected: Yes** because it leaves the device.

### Types to mark “not collected” (and why)

| Type | Why not |
|---|---|
| Name, email address, phone number, address, user IDs | No account or sign-in. The assistant name is a local setting. Personal details a user chooses to type into chat are covered by the messages/user-generated-content rows. |
| Financial info | The app does not process payments or read card numbers. Approval cards can show a user-supplied amount and open a merchant link in the browser; the transaction happens outside the app. |
| Location | No location permission or API use. Maps launches via an intent with a user-typed query. |
| Contacts, Calendar, Health & fitness | Not accessed. |
| Emails | The app cannot read email (no email permission); email actions only open the user's email composer after approval. SMS/MMS are declared above (`READ_SMS`, optional). |
| Audio / Voice | The microphone button hands off to the system speech recognizer; the app does not request `RECORD_AUDIO` and never receives audio. |
| Web browsing history | The app opens links in the browser but cannot read browser history. Only in-app search queries are declared. |
| Installed apps | The notification listener sees the package name of the app that posted a notification (stored locally as app name/package). The app does not enumerate installed apps or send this list anywhere except as part of notification excerpts if the user asks about them. |
| App info & performance / Diagnostics | No analytics, crash reporting or telemetry SDK. |
| Advertising / device advertising ID | No ads, no ad ID. |

## Data handling details to keep consistent

- **Encryption in transit:** Yes (HTTPS) for all remote AI/search services; `normalizeCustomBaseUrl` rejects plain `http://` for remote custom endpoints and accepts it only for local/LAN servers (localhost, `10.0.2.2`, private network IPs) that the user explicitly configures.
- **Ephemeral processing:** **No** — chats, notifications, memories and photos persist locally until deleted; do not tick “ephemeral”.
- **Third-party SDKs / libraries:** OkHttp, Room, WorkManager, Jetpack Compose / AndroidX only — no analytics, ads, crash or tracking SDKs. Network calls go directly to the user-selected provider/search endpoints listed above. No other parties receive data.
- **Account deletion URL:** not applicable (no accounts). The deletion question is satisfied by the in-app “Disconnect & reset everything” + uninstall explanation.
- **Children / Families:** not directed to children; do not declare a Families self-certified app.
- **Ads:** No ads.

## Keep these in sync if the app changes

Re-run the Data safety review whenever you add a provider, an SDK, crash reporting, a backend, a document/attachment type, or a new data type. Re-check the manifest before every upload — `aapt2 dump badging app/build/outputs/apk/play/release/app-play-release.apk | grep uses-permission` (or inspect the AAB) must contain `READ_SMS` and must not contain `RECEIVE_SMS`, `SEND_SMS` or `READ_CALL_LOG`. Also re-check the **Messages → SMS or MMS** declaration whenever SMS behavior changes, and revisit the Play SMS-policy risk in `PLAY_RELEASE.md` §6.
