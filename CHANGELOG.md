# Changelog

This repo has no carried-over git history (see root [README](README.md)), so this file tracks project-wide status and decisions going forward rather than a commit-by-commit history. Each app may additionally document its own development history in its own `README.md`.

## Unreleased

### The first setup as an app, on a phone that is already in use (2026-12-26)

Checked in CI on an emulator, not yet on a real phone.

- **An icon on the home screen:** when Setup is installed on a phone that is already in use, it gets an icon and opens like any app, from "hello" to the home screen, as often as you like. Nothing is saved there: the language, the name, the look, the text size and the home screen of the phone stay. Back and the home key always lead out.
- **A real transfer works there too:** only then Android asks for permissions, and only for the way that was chosen. A refusal ends in a clear screen, or skips that kind.
- **A phone that is sold has not changed:** the setup opens by itself on the first start, saves the answers, and has no icon.
- **From the update list:** Settings can now install one new app, Setup, by name. The list still can't bring any other new app.
- **Smoother:** the pictures of the setup are read before they are needed, its films reuse their memory, and Android is told which code to prepare while the phone charges. Right after an install the first walk can still stutter; `cmd package compile` with a cable prepares it at once.
- **English and Russian:** letters like g and y were cut at the bottom of the titles, and a large text size cut the example sentence.

### Chat without a permanent notification, and a touch build to try it (2026-12-25)

Checked in CI between two emulators, not yet on real phones.

- **No permanent notification:** FutureOS has no Google services, so Messages has to hold a connection open for the chat. That was a foreground service, which must show a notification. Now FutureUI (or FutureSystemUI), which always runs, holds it. Messages also pulls its queue every 30 minutes, in case the connection dropped silently.
- **Update both apps:** the old FutureUI does not hold the connection. The ROM needs `aosp/tree/vendor/futureos/config/futureos-power.xml`, which the build scripts now add, so the chat works in deep sleep without root.
- **Turning the chat on with keys:** the down key was swallowed by the number field, so "verify" could not be reached. Fixed.
- **Touch build:** `apps/Messages/touch` is the same chat for an ordinary Android 12+ phone, for trying it between two devices (see [its README](apps/Messages/touch/README.md)). It is never part of the sold phone, the ROM or the phones' update list.
- **First messages after turning the chat on:** a screen that was open while the chat was being turned on did not start to listen, so messages came only after leaving and coming back. It also starts again after a listening error.
- **The chat no longer stops after about 15 messages:** on Android 12 every message that was decrypted took a place in Android's key service and never gave it back, until the chat, and anything else that uses keys, waited for a restart. The decryption key is now kept encrypted by a key that never leaves the key service. Whoever already turned the chat on turns it on once more.
- **Opening a conversation from a notification:** when Messages was open on another screen, it sometimes stayed there.
- **Finding a contact who joined later:** a number that was not in the chat was asked about again only after a day. Now it is 6 hours, as intended.

### First setup and both transfer apps: new design (2026-12-26)

Checked in CI on two emulators and an iPhone simulator, not yet on real phones.

- **First setup:** drawn again from scratch as one bright 3D studio. The phone wakes up in the dark, light opens from its middle key, the old phones turn to the person, and what moves is seen flying between the two phones. At the end the camera flies into the phone's screen and that is the home screen. One question on a screen, answered with the arrows and the middle key.
- **Old phones:** four to choose from: Android, iPhone, Nokia and Navi C1. Galaxy and Xiaomi are part of Android.
- **Android app and iPhone app:** the same studio: big numbers on tiles, a camera screen for the code, and the things flying into the new phone. Much less text.
- **Pictures:** all rendered from the case model (v3.5) and replaced by one script.

### Flash kit: newest apps, first setup and updates (2026-12-25)

Checked on emulators in CI with the real releases, not with the GSI and not on a phone. Nothing was flashed.

- **Newest apps:** `aosp/rom-repack/fetch_apps.py` takes every app from the GitHub release `apks`, the Assistant too, and checks size, SHA-256, signing certificate, package and version. A missing, old or mismatched app stops the kit with a reason. The kit used to copy the apps from a phone backup.
- **Updates:** the kit no longer signs apps again. It signed seven of them, Settings included, with the public AOSP test key. Settings accepts only updates signed like itself, so after flashing no app would have been updated, and the apps could not have shared the theme and keyboard settings. `aosp/tree` had the same problem and now keeps the release signature too.
- **First setup:** the launcher opens it also when the kit installed it, once, on a phone the kit marked as new. It used to require a system app.
- **Defaults:** the kit sets the FutureOS keyboard, dialer, messages, home screen and status bar itself. It used to replay the settings of the old phone.
- **Platform key:** the options are in `aosp/keys/README.md`. The scripts for a private key are ready and do nothing until the owner creates one.

### First setup and moving from the old phone (2026-12-25)

New: `apps/Setup` and `apps/Transfer` (see [its README](apps/Transfer/README.md) for what moves from which phone). Checked in CI on two emulators and an iPhone simulator, not yet on real phones.

- **First setup:** language, name, moving from the old phone, dark or light and text size. The launcher opens it on the first start, and it doesn't come back once finished or skipped. Settings has a new row for moving later.
- **Android app and iPhone app** for the old phone, encrypted and direct between the phones.
- **Without an app:** USB-C cable (files), Bluetooth (contacts, calls, messages), SIM, contact cards. Instructions for iPhone, Galaxy, Xiaomi, Nokia and Navi C1 are inside the setup.
- **ROM:** `aosp/tree/apps.tsv` has the new app, platform-signed, in place of Android's own Provision.

### Improvement round (2026-12-24)

Found by reading the code. Built, unit-tested and run on the emulator in CI, not yet tried on the phone.

- **Closed phone:** app packages (apk, apks, xapk, apkm) no longer open from Files ("open in another app") or from Bluetooth. A sold phone also blocks work profiles, and the launcher code that shows hidden apps does nothing on it. The voice assistant opens only the apps the home screen shows. On a sold phone, QR links, the web search tile and the app details screen no longer open a browser or hidden system apps.
- **Lock screen:** the call key on the PIN screen opens the emergency dialer. The phone locks again when the call or the dialer ends. An action chosen while unlocking no longer runs if the phone locked again meanwhile.
- **Status bar speed:** the accessibility service waited 500 ms after every window change, and started over on each new event. The delay is gone, so the bar colour and the lock after a call react at once.
- **Messages:** replies go out from the SIM that received the message. A slow load of one conversation no longer shows inside another. "Read" is sent only when the conversation is visible and the phone unlocked. A message stuck on "sending" is marked failed after 15 minutes. A chat message that could not be stored stays on the server. Resending no longer loses the original when it fails.
- **Clock:** the alarm keeps the processor awake and vibrates in silent mode. A one-time alarm that passed while the phone was off no longer rings a day later.
- **Dialer:** the end key also ends a call that is still dialing or on hold.
- **Settings:** choosing a SIM for data, calls or messages takes effect at once. Focus or sleep hours that ended while the phone was off no longer leave it silent.
- **Calendar:** editing an event of several days keeps its length. The editor stays open if saving fails.
- **Files:** the PDF viewer no longer crashes when closed while drawing a page, or on very large pages.
- **Music:** a song that cannot play is skipped. Play works after the queue ends. The playing position is saved without rewriting all playlists every five seconds.
- **Fitness:** a GPS workout keeps measuring with the screen off (foreground service). It also starts measuring when location is turned on after the workout began.
- **Assistant, Navigation:** the microphone and the speech model are freed when the keyboard closes during dictation. Losing the network no longer gives the phone a new navigation identity.
- **Notes, Recorder, Camera, Gallery, Keyboard:** an unfinished list item is kept on exit. A recording is saved when the phone shuts down. A video stopped by a call or a full storage is kept, and the camera comes back after another app used it. The gallery refreshes on return. The dictionary copy survives a sudden shutdown.

### Bright status bar over dark apps (2026-12-23)

Found in emulator recordings (Clock, Calendar, Notes). Reproduced and checked on the emulator in CI, not on the phone.

- **Cause:** FutureUI colours the status bar from a screenshot taken when a window opens. Apps on a light window theme showed a white starting window, and the bar kept that colour until a key was pressed.
- **Fix:** the bar samples again 1.2, 3 and 6 seconds after a window opens, and the apps start on a black window like Dialer and Settings already did.
- **Grey strip:** apps that do not draw under the status bar (such as Notes) showed Android's default grey there, which the bar picked up. Their window now colours it black.

### Wi-Fi icon redrawn (2026-12-23)

Reported from the phone. Checked by rendering the paths and by CI, not yet on the phone.

- **Icon:** the dot sat apart from two flat arcs, on a different line from the signal bars. The dot and arcs now share one centre, with equal gaps and the same bottom line as the bars.
- **Status bar (FutureUI, FutureSystemUI):** the arcs light by signal level, and a "!" shows when the Wi-Fi network has no internet.
- **Control Center (FutureUI):** the Wi-Fi toggle shows a crossed-out icon while Wi-Fi is off.
- **Keyboard over Settings:** the search field took the first focus when Settings opened, and the keyboard stayed over the menu. The field takes focus only after the menu has it, and in every app the keyboard now closes when the focus leaves a text field.

### Scrolling up in contacts and calls (2026-12-23)

Reported from the phone. Checked on the emulator in CI, not yet on the phone.

- **Contacts, Dialer (contacts and call log):** on the way up, the focus stayed a quarter of the way down the list and the rows slid into it, so it looked as if the list could not go higher. Now the focus moves between the rows, and the list scrolls only near the top and bottom edges.

### Focus rings and cards that were cut off (2026-12-22)

System UI items are in FutureUI, SystemUI and FutureSystemUI. Checked on the phone, except the lock screen cards (screenshots are blocked there), the Calendar and wallpaper stops, and the items marked below.

- **Notification center:** the focus ring of a notification is complete. The card grows slightly on focus, and both its own size animation and the list cut the ring off. In the options of a notification, the arrows move in the direction they point in Hebrew, and buttons that do not fit wrap to a second row.
- **Lock screen:** only notification cards that fit completely are shown, starting with the focused one. Three were always shown, so the lowest one was cut and pushed the bottom row off the screen.
- **Control Center:** the focus ring of the music card is no longer cut off.
- **Power menu:** all six rows fit on the screen.

- **Recent apps:** the focused card has a ring in the accent color, and a card no longer shows a picture of another app.
- **Going back:** the focus returns to the row that was left. A row opened earlier and placed higher in the list used to take it (seen in Tools, Remote and Fitness; the fix is in SharedKeypadNav, so it reaches every app).
- **Long text:** in shared rows and menus, text that does not fit scrolls while the row is focused.
- **Calendar, Settings, Files:** items that needed two presses to pass now take one. The second stop had no visible focus on color circles and wallpapers.
- **Scrolling to the focus:** connected in the wrong order in menus and several screens, so a focused row could stay off screen.
- **Settings:** the Wi-Fi page shows the real state at once, screen time shows app names, and the battery and storage headers have a rounded focus.
- **Files:** the focus stays visible after the recent files load, and the storage line is no longer cut.
- **Power menu:** the icons of the Android status bar no longer show through ours while the menu is open (not yet checked on the phone).
- **Settings:** the Wi-Fi page says "checking" until the network is known, instead of "not connected", and the white color circle has an outline (not yet checked on the phone).

### Bug pass across the suite (2026-12-22)

Found by reading the code and the CI lint reports. Built and unit-tested in CI only, not yet checked on the phone.

- **Clock:** changing the time or days of an alarm that is off turns it on. It stayed off, so it did not ring.
- **Clock:** the full alarm screen opens while the phone is in use. Android showed only a pop-up notification, which the keys cannot reach (found on the phone).
- **Clock:** the alarm time picker shows hours on the left and minutes on the right. In Hebrew 22:35 was shown as 35:22.
- **Recent apps:** closing Clock or Tasks (or "close all") no longer cancels their alarms and reminders. Apps that restore work after a restart are closed with `am kill` instead of `am force-stop`; one that is still in the foreground stays open. "Clean memory" in Settings uses `am kill` too.
- **Clock:** an alarm that is pushed aside by another alarm or a timer is now snoozed; before, it disappeared. World clock cities are saved by a language-independent key, so switching the language no longer empties the list or the widget.
- **Phone:** when one of two calls ends, the remaining call gets its notification back. A call recording that fails to save is deleted and reported as failed instead of "saved".
- **Messages:** picture messages (MMS) now update the conversation list, and a thread with only a sent picture appears in it. A failure to store an incoming SMS no longer crashes the app, and the notification is still shown. An RCS timeout no longer turns RCS off for that contact for a day.
- **Keyboard:** delete and BACK remove the selected text; after "select all" they did nothing or left the screen.
- **Assistant:** a full battery is no longer reported as "not charging".
- **Fitness:** run tracking asks for precise and approximate location together. Android 12 may ignore a request for precise location alone.
- **Remote:** the swing button now works for the Electra protocol; it was never sent. Midea and LG still ignore it.
- **Files, Recorder:** renaming only the letter case of a name works. Recorder reports a recording that could not be saved.
- **Calculator:** repeated squaring ends in an error instead of running out of memory (limit 10^9999).
- **Tasks:** clearing an existing task and pressing BACK or Save asks whether to delete it; before, nothing happened.
- **Notes:** the microphone is released when a voice note fails to start.
- **Tools:** skipping a Pomodoro focus round no longer gives a long break. **Music:** the default equalizer preset name is translated.
- **Control Center** (FutureUI, FutureSystemUI, SystemUI): media buttons follow a restarted player instead of its dead session.

### Bug fixes: crashes, calls, calendar, notes, home screen (2026-12-22)

Found by reading the code. Built and tested in CI only, not yet checked on the phone.

- **Calendar:** on a phone with no account there is no writable calendar, so no event could be saved. A local "FutureOS" calendar is now created on the first save.
- **Flashlight / Recorder:** turning on the torch when the camera is busy, or recording with almost no free space, crashed the app (service stopped before `startForeground`).
- **Messages:** a failed delivery report was shown as delivered.
- **Notes:** leaving a new note right after typing could save it twice.
- **Home screen:** icons sit higher (top padding 30dp to 12dp), and on a short screen the row gap shrinks so the fourth row fits.
- **Clock:** a pending snooze is kept across a reboot and rings after the phone starts again.
- **Messages:** a reply typed in a notification that could not be sent is no longer dismissed silently; the notification shows it as not sent.
- **Contacts:** opening the app or switching tabs could leave no row focused, so digits and left/right did nothing until an arrow was pressed.
- **Settings:** a BACK press whose key-down arrived before anything was focused is no longer swallowed.

### Home focus and moving, Control Center self-repair, tidier Security screen (2026-12-07)

From a device report. Built in CI only, not yet checked on the phone.

- **Launcher focus:** the shared focus cursor (`FocusGlideStyle`) gets an optional `outsetPx` (default 0, other apps unchanged). On the home screen the cursor now surrounds the tile with a 4dp margin, a 3dp ring and the design system's 14% accent fill. The focused icon grows 8% instead of 15%, so the tile's clip no longer cuts it.
- **Launcher move mode:** new `moveItem()` replaces neighbour swaps. An icon jumps over a widget to the next free cell instead of getting stuck, and widgets can move right and down (the neighbour cell used to be the widget's own). Moving to another page only scrolls and moves focus when the move worked; before, a blocked move left focus on the wrong page.
- **Control Center:** on the phone the Control Center accessibility service was off while the status bar was on, so long-press * did nothing. The status bar service now turns the Control Center and Notification Center services back on (root) every time it starts.
- **Settings > Security:** lock screen, biometrics and unlock attempts are one "Phone lock" section at the top. Scan, malware database update and history moved to their own "Protection tools" section. Find My Device shows only when installed, and Private Space only on Android 15+ (on this Android 12 phone both rows only showed an error).

Device state found, not changed: the default phone app (DIALER role) is Google Phone, so incoming calls never reach FutureOS Phone; the default keyboard is Gboard and the FutureOS keyboard is not enabled; the default home is `bitpit.launcher`.

### ROM: GSI kit without WSL (`gsi_kit.sh`, 2026-12-01)

This PC has no WSL and no D: drive, so the debugfs-based GSI mode cannot run here. `gsi_kit.sh` builds the same result in Git Bash alone. It flashes the GSI (TrebleDroid v416 vanilla, Android 12.1) unchanged, then installs the FutureOS apps over adb after the first boot. The platform apps are signed with the AOSP test key, and as /data apps they get the same signature permissions as priv-apps.

- **Test-key check:** the script loop-mounts the GSI read-only on the rooted phone and compares the certificate of `framework-res.apk`.
- **Defaults:** the current launcher, dialer, SMS, keyboard and accessibility settings are recorded from the phone, and `install_apps.bat` replays them after the wipe.
- **Kit:** `C:\futureos-rom\FutureOS-gsi-kit` holds `flash_gsi.bat`, `install_apps.bat` and `restore_stock.bat`. Restoring flashes straight from the read-only phone backup, which is now in `C:\futureos-rom\backup`.
- **Stage 2:** making FutureSystemUI the SystemUI is planned as a Magisk module that adds the overlay. It is not written yet.

### ROM: GSI mode, an AOSP base without building AOSP (2026-12-01)

A full AOSP build needs 300GB+ and there is no free way to run one here. `update_rom.sh` can now take a ready-made Android 12 GSI as the base instead of the stock `system_a`: `GSI=<image> bash aosp/rom-repack/update_rom.sh`. Not run yet (no GSI or backup on this PC), nothing flashed.

- The GSI is signed with the public AOSP test keys, so `gsi_prepare.sh` re-signs the six platform apps from `aosp/tree/apps.tsv` with the same key. FutureSystemUI then gets the real SystemUI permissions without root and without the Duoqin key. The script stops if the GSI's `framework-res.apk` is not on that key.
- Two stages: `GSI_SYSTEMUI=aosp` first (does the phone boot, does VoLTE work with the stock vendor), then `GSI_SYSTEMUI=future`, which adds the `FutureOSSystemOverlay` RRO. CI builds that overlay (artifact `gsi-overlay`).
- Separate kit `D:\futureos-rom\FutureOS-gsi-flash`. Switching to a GSI needs a data wipe, and flashing still waits for the user's approval.

### AOSP: one device/vendor tree for LineageOS 19.1 (2026-12-01)

The four AOSP workstreams (platform-core, security-privacy, ui-a11y-l10n, updates-dev-docs) had overlays but no device tree, so there was nothing to `lunch`. `aosp/tree/` joins them into one tree. Not built (there is no AOSP checkout and this PC can't build one) and not tested on the device.

- **Device tree** `device/qin/f22pro`: `lineage_f22pro` product, `BoardConfig.mk` (MT6768, prebuilt kernel, A/B + Virtual A/B, stock vendor as a prebuilt image). Values not yet measured are marked `TODO(M0)`.
- **`vendor/futureos`**: one entry point `futureos.mk`. Every app is a priv-app generated from `apps.tsv`, six of them platform-signed, replacing Lineage apps through `overrides`. The `FutureOSSystemOverlay` RRO makes FutureSystemUI the SystemUI and sets the default dialer and SMS app.
- **`assemble.sh`** copies everything into a Lineage checkout and fails if one file comes from two sources. **`tree.py check`** fails on bad XML, on a resource set twice with different values, and on `apps/` drifting from `apps.tsv`. CI runs it as the "AOSP tree check" job.
- **Fixed conflict:** automatic brightness was `false` in platform-core and `true` in ui-a11y-l10n. It is now set only in ui-a11y-l10n and stays off until the light sensor is calibrated.
- **Known gaps** (in `aosp/tree/README.md`): FutureSystemUI has no KeyguardService; files that platform-core copies to vendor don't reach a prebuilt vendor image.

### Recovered audit work from the old checkout (2026-11-30)

The old `FutureOS-master` folder held a September audit pass that was never committed. Most of it was since redone on `main` in another form (task reminders, recorder speed, tuner tunings, alarm service, widgets), so only what was still missing was carried over. Not compiled here (CI only) and not tested on the device.

- **Messages:** reply and "mark as read" straight from the incoming-SMS notification (`NotificationActionReceiver`); the SIM an SMS arrived on is saved; chat sync after a push runs in WorkManager (`ChatSyncWorker`, retries, no 20 s FCM limit); `singleTop` so links don't stack screens.
- **Tools:** sensors, microphone and location stop when the app leaves the foreground (`rememberIsResumed`); the tuner and noise meter kept the mic open in the background.
- **Camera:** refuses to start a video with less than 200 MB free.
- **Recorder:** recording durations are cached across launches.
- **Keyboard:** `allowBackup="false"`.
- **Shared:** `ScreenHeader` replaces the header duplicated in Clock and Tools; Dialer uses `ContactLookup`.
- **Tests:** Room schemas exported (Notes, Tasks); new `SmsTargetTest`.
- **CI:** Android Lint runs for every app and uploads its report (not failing the build yet).
- **Hardware:** F22 Pro case STL files (`hardware/print/f22pro_*.stl`).

### Legal review fixes (2026-11-25)

- **Navigation**: both maps (live navigation and the home preview) now always show "© OpenStreetMap · OpenFreeMap". The ODbL license requires visible attribution, and MapLibre's "i" button can't be pressed on a keypad device.
- **Remote**: the comments in `ElectraEncoder.kt` / `AcProtocols.kt` named IRremoteESP8266 as MIT. It is LGPL-2.1. The comments are corrected and say no code may be copied from it.
- **Promo video** (`S09Privacy`): the "בלי שירותי Google" claim is removed. It was false, because Messages, Navigation, Tools and Translate use Firebase / ML Kit.
- **Landing page**: the signup form needs an explicit opt-in checkbox before it sends (Communications Law §30A). `server.py` rejects signups without consent and records it in `signups.csv`. `fonts/OFL.txt` is added for Heebo and Frank Ruhl Libre.
- Still open, not code: licenses for the Piper "shaul" voice (CC BY-NC), renikud and the knowledge TSVs, the Hspell (AGPL) derived keyboard dictionary, a root LICENSE, a privacy policy and terms of use, and Open-Meteo / HERE / Nominatim commercial terms.

### Assistant: faster wake-word response (2026-11-24)

- On the device the wake word did fire ("היי סיוצר", "עוזר"), but only after 0.6 s of silence plus a 1.7-2.3 s Whisper check, and the mic stopped listening during the check, so a second try was lost.
- Capture and transcription now run on separate threads. The mic keeps listening while a segment is checked, and only the latest segment waits in the queue.
- End of segment is 400 ms of silence instead of 600 ms, and trailing silence is trimmed before the check (shorter encoder window).
- As soon as the wake word is found: vibrate and show "מתמלל" right away, before the command after it is fully transcribed.
- A segment can be up to 5 s long instead of 3.5 s, so "היי פיוטר" plus a short command is no longer thrown away.

### Camera: advanced settings, BACK exits directly (2026-11-24)

- New "מתקדם" section in camera settings: exposure compensation (-2..+2 EV), JPEG quality (70/85/95), burst length (3/5/10), shutter sound on/off, AE/AWB lock, and a reset row.
- BACK no longer needs an extra press after a manual focus point: it closes settings/viewer/filters, cancels a countdown, stops a recording, otherwise exits.
- Flashlight already uses the design-system round capsule (`FutureRoundCapsule`, Capsule.jsx `round`); no code change.

### Assistant: wake word back on Whisper small, fuzzy "היי פיוטר" (2026-11-24)

- Whisper tiny was fast (~0.6 s) but garbled Hebrew: on the device "היי פיוטר" came out as "היף יוצא", so the wake word never fired. Tiny is removed (the APK is 43 MB smaller, and any leftover copy is deleted from app storage). The wake check runs on small again, in fast mode with an 8-token cap.
- `WakeWord` also accepts near-misses at the start of the sentence: the first one or two words joined are compared with "היפיוטר" by edit distance (≤ 2). Ordinary phrases ("היום יוצא", "היא יוצאת", "זה עוזר לי") still do not wake it, and tests cover both.
- The "google result … after end of speech" timing log no longer prints a stale value.

### CI: the Assistant release APK includes the speech model (2026-11-22)

- `release-apks.yml` did not fetch Git LFS, so `Assistant-release.apk` contained a 134-byte pointer instead of Whisper small (264 MB). It worked on the phone only because an older copy was still in the app's storage; a clean install would have had no offline recognition. The Assistant build now runs `git lfs pull` (with `.git/lfs` cached so quota is not spent on every run), and fails if the model is still a pointer.

### Assistant: overall speed (2026-11-22)

- Device timing showed three slow steps: the first answer waited ~6 s for the knowledge base to load, every general question scanned all ~100,000 trivia phrasings (~1.4 s), and the wake word ran Whisper small (2-5 s per segment).
- Trivia phrasings are now indexed by their first word, so only phrasings that can appear in the sentence are checked.
- The knowledge base and chat topics start loading in `MainActivity.onCreate`, alongside the speech model.
- The wake word uses Whisper tiny (`ggml-tiny-q8_0.bin`, 43 MB, a regular git file because CI does not fetch LFS) with a 12-token cap. Small is used only when a command follows the wake word. If tiny cannot load, it falls back to small.

### Assistant: faster wake word (2026-11-22)

- The wake word was heard but took 5-7 s to transcribe (device log: `heard='היי future' wake=true in 7083ms`), so it looked like it did not work. Wake segments now go through a fast Whisper mode (`fast = true`: audio window sized to the clip + 128 frames instead of the 768-frame floor, and few tokens). When a command follows the wake word, that segment is transcribed again in full mode for accuracy. Wake segments are capped at 3.5 s, and the log shows the clip length next to the time.

### Assistant: wake word, end-of-speech detection, faster chat matching (2026-11-17)

- No more listening again on its own after a reply. Instead, while the assistant window is open and idle it waits for a wake word: "היי פיוטר", "פיוטר", "עוזר", "היי עוזר" (`WakeWordListener` + `WakeWord`). Detection is on the device: an energy VAD cuts short speech segments (up to 4 s) and the shared Whisper model transcribes them; only the start of the sentence is checked, so "זה עוזר לי" does not wake it. "היי פיוטר מה השעה" runs the command right away; the wake word alone opens listening, with a short vibration. The mic is released before listening to a command, while speaking, and when the window closes. Raw wake transcripts are logged under `Assistant/Wake` so the spelling list can be tuned.
- End of speech: the Whisper path now stops by itself after ~0.8 s of quiet following speech (6 s with no speech at all), no OK needed. Google's silence window went from 1.5 s to 1.0 s.
- Chat matching no longer scans all ~35,000 phrasings twice per sentence: word lists and prefix forms are precomputed and indexed by word.
- Timing logs (`Assistant/Timing`, `Assistant/HybridSpeech`): end of speech to text, `process()` duration, and time to first TTS audio.

### Assistant: real back-and-forth conversation (2026-11-17)

- Conversation mode (3 minutes after the last chat reply): "למה" / "ספר לי עוד" / "באמת" continue the same topic from a new follow-up column in `chat.tsv`. An unrecognized sentence mid-conversation gets a keep-going reply instead of "לא הבנתי". Closing words or a device action end the conversation.
- `chat.tsv` grew from ~1,780 to ~5,570 topics (~30,000 new phrasings): feelings, daily routine, school, work and money, family, friends and love, hobbies, food, books and music, travel, weather, the assistant itself, deep questions, humor, advice, health, Jewish life and holidays, kids and games.
- Loose matching strips Hebrew prefix letters (ו/ה/ב/ל/ש/מ/כ), so "היה לי יום ממש קשה בעבודה" matches the "יום קשה בעבודה" topic.
### FutureSystemUI: a status bar with the real device state (2026-11-16)

Not compiled here (the session has no Android SDK) and not tested on the device.

- **Cellular**: signal bars by level (`TelephonyCallback`, 0-4), network type (5G / 4G+ / 4G / H+ / H / 3G / E / G) only while mobile data is up and Wi-Fi isn't, a no-SIM icon, and empty bars when there is no service. Before: one icon whenever a cellular network existed.
- **Wi-Fi**: shown only while connected, with its level from the RSSI (`NetworkCallback`). Before: shown whenever Wi-Fi was switched on.
- **Notifications**: nothing ever set the notification count, so the bell never appeared. The bar now shows the small icon of each app with a waiting notification (newest first, 3 + "+N"). Ongoing notifications aren't counted.
- **Indicators that no longer exist without stock SystemUI**: camera / microphone / location in use (AppOps active ops, new `WATCH_APPOPS` permission; camera/audio callbacks as a fallback), airplane mode, silent/vibrate, Do Not Disturb, alarm, Bluetooth on/connected, wired headset, battery saver (warning-coloured battery frame), and a call pill with the running time from off-hook.
- **Tone from the app, not from screenshots**: `onSystemBarAttributesChanged` (APPEARANCE_LIGHT_STATUS_BARS) gives a light bar with dark ink or a black bar with white ink; low profile dims the bar. `SharedKeypadNav` `StatusBarInset` now declares that appearance from the FutureOS theme in every app (apps must be rebuilt to pick it up).
- **State at startup**: the `RegisterStatusBarResult` from `registerStatusBar()` (icons, disable flags, appearance, transient bars) was dropped. It is now applied.
- **Immersive reveal**: a revealed bar is hidden again after 2.25s (`hideTransientBars`), as stock SystemUI does.
- No AM/PM next to the clock; optional status glyphs capped at 5 so the clock is never pushed out; content descriptions on every indicator.
### Control Center: icon grid cleanup and new controls (2026-11-16)

- The grid catalog went from 51 controls to 26, and the grid holds up to 15 (3 rows of 5, down from 50). Removed: controls that duplicate a pill or the media card (battery saver, night light, play/next/previous), "Clear memory" (`am kill-all` hurt more than it helped), set-once settings (auto time/sync, heads-up, haptics, key/dial tones, ring vibration, accessibility toggles, animations, stay awake), regular apps already on the home screen and most settings pages. Saved grids drop removed ids by themselves, and only the first 15 are kept.
- New controls: ringer mode (one button cycles ring/vibrate/silent, replacing "silent" and "vibrate"), hotspot (shows the state, opens the tethering screen), keypad lock (FutureUI lock screen, or screen off when the lock screen is disabled), 5-minute timer, quick record, new note, screen record (root `screenrecord`, up to 3 minutes, saved to `Movies/ScreenRecords`), next alarm (shows the time, opens Clock), sleep mode (DND + extra dim + dark theme; turning it off restores the previous state) and text size (cycles 1.0/1.15/1.3).
- Controls can now change their label and icon by state (`GridControlManager.labelOf/iconOf`).
- In edit mode, the "Add buttons" list is grouped by category (Sound, Display, Quick tools, Actions, Apps, System) and shows how many are used (x/15).
- Clock accepts `com.future.clock.START_TIMER_SECONDS`, Recorder accepts `com.future.recorder.AUTO_START`, Notes accepts the `com.future.notes.NEW_NOTE` action.

### Assistant: conversation, device actions, ~80,000 more phrasings (2026-11-15)

- Conversation: new `ChatBase` + `assets/knowledge/chat.tsv` (~1,780 topics, ~4,700 phrasings, several replies each). Matching is exact (longest phrase) first, then word overlap. After a conversation reply the assistant listens again on its own, with no OK press. Short small-talk intents ("שלום") give way to a longer conversation match.
- Distress phrases ("אני רוצה למות" and similar) are checked before anything else. The reply is calm and points to ERAN 1201 and MDA 101.
- Device actions (~2,000 phrasings, `DevicePhrasings.kt`): Wi-Fi, Bluetooth, location, display/brightness, sound, ringtone volume, vibrate/normal ringer, Do Not Disturb, airplane mode, mobile network/hotspot, date/time, device info, Android version, battery saver, storage, accessibility, language, app management and settings pages. Also camera photo/video, recorder, notes, add contact, contacts, call log, messages, media next/previous/pause/play, and current volume. "תפתח את הגדרות הוויפיי" / "תעבור למצב טיסה" reach the action too. "השיר הבא" now skips the track instead of opening the music app.
- SMS by voice: "תשלח הודעה לאמא שאני מאחרת" finds the contact and opens a message with the text filled in.
- Trivia: ~80,000 new phrasings added to existing questions (most questions now have 11+ ways to ask). Phrasings were de-duplicated and kept only if they mention the question's subject.
- New `DevicePhrasingsTest` checks that every device phrasing reaches its own action and that no existing phrasing is stolen.

### Assistant: ~11,100 more offline commands (2026-11-15)

- Added by Haiku agents, data only (no code change): ~7,000 trivia Q&A (`trivia.tsv`, 26 topics: Israel, Judaism, science, geography, history, tech, sports, arts, food, vehicles, civics and more), ~1,580 Hebrew-English dictionary words, ~240 opposite pairs, ~430 people. Rows were validated and de-duplicated against existing data. Facts were written from model memory and not independently verified.
### All settings in the Settings app; one focus ring (2026-11-13, afternoon)

- **Control Center / Notification Center focus ring**: a single 2dp line in the accent color (`--fos-focus-border-control`) instead of a dark band plus a white line. When the accent would not show on the panel (white on the light glass) the ring uses the text color.
- **Status bar settings**: "Hide the original Android status bar" moved to Settings > Status bar and wallpaper. FutureUI's own "Customize" screen (`SettingsActivity`) and the Settings row that opened it were removed.
- **Lock screen settings moved to Settings** (`Settings/.../ui/LockScreenSettings.kt`): code, auto-lock, face unlock, notifications, clock, widgets, shortcuts, owner message and "Lock now". Values are still stored in FutureUI (the code and face template are under its Keystore key) and reached through `SystemUiSettingsProvider.call` (`LockRemote`), which checks the signature permission. When a code is set, the current code is needed first; it returns a short-lived in-memory token, and leaving Settings ends it.
- Only face capture still opens in FutureUI (camera and template belong to it): `LockSettingsActivity` now shows enrollment only and requires a valid token.

### Round of UI fixes from the user's notes (2026-11-13)

- **Focus scroll context** (`SharedKeypadNav/.../focus/FocusScrollContext.kt`): every scrolling list keeps a quarter of the viewport above the focused item (an eighth below), so moving up to the first item also brings the screen title back into view. Provided by `FutureMaterialTheme`, `ScreenScaffold` and `AnimatedScreenHost`.
- **Focus motion**: focus color/size transitions use the design-system `--fos-transition-focus` (200ms) instead of 90ms; Files hosts the shared focus glide.
- **Control Center / Notification Center**: the focus ring is drawn inside the control (it was clipped), no double rings on cards and buttons, a fixed label line under the grid instead of a label that pushed the grid, softer media focus.
- **Heads-up notification** rebuilt to the design-system `HeadsUpNotification` spec (#1C1C1E at 90%, 28dp radius, hairline border, three lines, drop-in spring).
- **Status bar**: in auto/transparent mode the bar takes the dominant color sampled under it (white, black or the app's header color); dark mode is always black.
- **Clock alarms**: each alarm now has a label, ringtone, vibration on/off, snooze length (5-30 minutes) and gradual volume. Old saved alarms keep ringing exactly as before.
- **Calculator**: bottom nav bar removed; standard/scientific stays in the Options menu.
- **Flashlight**: the power button uses the design-system flashlight icons and the default round capsule size.
- **Files**: multi-select from the item menu ("Select") or `#`, "Select all", and copy/move/share/delete for all selected items.
- **Frixa removed** from the repo, with its translation strings and code/doc references. Older entries below that mention it are kept as history.

### security-center: sideload checks, heuristics, signed list updates, tamper-evident state, audit log (2026-11-13)

Same branch. Root and network updates are QA-only for now; the path to
AOSP system APIs is in [docs/security-protection.md](docs/security-protection.md).

1. **Sideloaded installs.** An app installed by anything other than a known
   store is a `SIDELOADED` finding with an alert. If it also matches the
   malware list, or is a new suspicious combination, it is suspended
   (`pm suspend`) right after install, before its first launch, until the
   user approves it. Checking *before* the install finishes needs a package
   verification agent on AOSP; not built yet.
2. **Suspicious combinations** (`SUSPICIOUS`). Scored in
   `ThreatScanner.suspicion`: accessibility 3, notification listener / SMS /
   device admin / no launcher icon / sideloaded 2, overlay / install apps 1.
   Flagged with INTERNET + two takeover capabilities + score 5, or sideloaded
   + hidden + one takeover capability. Blocking one means suspending the app.
3. **Signed malware-list updates.** `security/malware-db/update.sh` rebuilds
   `stalkerware.tsv` from Echap's `ioc.yaml` and signs it with ECDSA P-256 /
   SHA-256 (Android 12 has no platform Ed25519). The private key stays at
   `~/.futureos/malware-db-signing-key.pem`, outside the repo. Settings
   downloads the list from `main` once a day (and on demand); FutureUI checks
   the signature, that the date is newer, and the size, and re-verifies on
   every load.
4. **Tamper-evident guard state.** The seen / baseline / allowed / blocked
   sets and the auto-block switch are HMAC-SHA256 signed with a Keystore key.
   A mismatch wipes allowed and baseline (fail closed), logs `TAMPER` and
   alerts. `/data/system` was not used: FutureUI is not a system app here.
5. **Encrypted audit log** (`SecurityAudit`, AES-256-GCM Keystore key):
   blocks, holds, restores, approvals, new findings, sideloads, list updates
   and rejections, with the previous state. Shown in Settings > Security >
   Security history. A file that fails authentication starts a new log
   (`LOG_RESET`).
6. **Caller checks everywhere.** New `SharedKeypadNav/.../CallerCheck.kt`.
   `threats`, `threat_log`, `security` and every `call()` accept only
   `com.future.settings` (FutureOS-signed), the provider's own process or
   root. The status-bar settings, `ThemeProvider` and the keyboard provider
   accept any FutureOS-signed app. Apps not rebuilt since `SameSigner` keep
   their old checks until their next build; they do not get the security API.
7. SystemUI gets the same security package, the audit log and `CallerCheck`
   (it hosts only the watcher, not the threats API).

### security-center: auto-blocking, known-malware list, real signature checks (2026-11-13)

Same branch. Closes the gaps listed at the end of the previous entry.

1. **The previous scan was wrong on this phone.** On this ROM,
   `PackageManager.checkSignatures` returns `SIGNATURE_MATCH` for any pair of
   apps. A Play app checked against FutureUI matched even though the
   certificates differ. So every app counted as "ours", and the scan
   reported "no threats". The phone actually had a foreign accessibility
   service (Swipe to Back) and three foreign notification listeners (Niagara
   Launcher, Mi Fitness, Link to Windows).
   - New `SharedKeypadNav/.../security/SameSigner.kt` compares the SHA-256 of
     the actual signing certificates (`signingInfo.apkContentsSigners`). It
     answers "no" when the certificates can't be read.
   - Every `checkSignatures` call is replaced: `TrustedProviders`,
     `FutureShare`, Keyboard, Messages (dictation, send to Notes), Translate
     and `ThreatScanner`.
   - It is not verified whether the system's signature-permission check uses
     the same broken comparison; the cause of the always-match is unknown. So
     the FutureUI and SystemUI settings providers now also check the caller
     themselves on query, update and call. They allow only a FutureOS-signed
     app, the provider's own process, or root. `ThemeProvider` and the
     keyboard's provider don't have this guard yet.
   - Only FutureUI, Settings, SystemUI, Keyboard, Messages and Translate were
     rebuilt. The other apps keep the old check until their next build.
2. **The scan fails closed.** A source that can't be read is reported as "not
   checked" in the `_unchecked` rows and in Settings. It is not reported as
   clean. The sources are accessibility, notification access, device admins,
   the app list, our own signatures, certificates and the malware list.
3. **Known malware.** `FutureUI/app/src/main/assets/stalkerware.tsv` is a
   snapshot of Echap's public stalkerware-indicators `ioc.yaml` (commit
   4261561, 2026-10-20, CC BY 4.0).
   - It covers 149 families: 615 package names and 473 signing-certificate
     SHA-1s.
   - Matching runs entirely on the phone. A match is a new critical finding,
     `KNOWN_MALWARE`.
   - Settings shows the date of the list.
4. **Auto-block** (`ThreatGuard`, `ThreatBlocker`). It is on by default and
   can be switched off in Settings > Security.
   - It blocks the capability, never the app. It doesn't uninstall or
     disable anything:
     - accessibility: removes only that app's components from the setting,
       never ours;
     - notification access: `cmd notification disallow_listener`;
     - SMS: `pm revoke`;
     - overlay and install-apps: `appops ... ignore`;
     - a global proxy is reset to `:0`.
   - Each block stores what it needs to be undone exactly.
   - Not auto-blockable, alert only: device admin, user CA, VPN, ADB over
     Wi-Fi and USB debugging.
   - Baseline: whatever was already active the first time the new version ran
     is not blocked. Here that was 13 findings. A scan with a source it could not
     read changes nothing (no pruning, no blocking), so a failed read can't
     turn an existing grant into a "new" one. They wait for the user to
     decide. A known-malware app is blocked even if it was in the baseline.
   - In Settings, clicking a finding blocks it. Clicking a blocked finding
     restores it and marks it trusted. Trusted findings don't lower the
     security level.
5. **Alerts for every new finding,** at any severity, in one grouped
   notification. The first run posts one "waiting for your decision"
   notification for the baseline. Installs and updates now rescan with the
   app-ops (root) check, so new overlay and install-apps grants are caught
   too.
6. **SystemUI** gets the security package, the asset, the watcher hook and
   the provider caller check. A full sync wasn't done, because SystemUI has
   its own QA fixes (d008b7b9) that `sync-from-futureui.sh` would overwrite.
   The watcher runs only in the active system UI: FutureUI, or SystemUI when
   FutureUI's services are off.

### security-center: protection against cyber attacks (2026-11-12)

Same branch. Detects the takeover steps Android malware actually uses. It is
not an antivirus and has no malware signatures: it flags dangerous
capabilities held by a foreign app, meaning one that is neither a system app
nor signed with the FutureOS key. Trust is by signature, not by package name.

1. **Threat scanner** (`FutureUI/.../security/ThreatScanner.kt`). It runs in
   FutureUI because only FutureUI holds `QUERY_ALL_PACKAGES`; a scan from
   Settings would see a filtered app list and report "clean". Severity:
   - Critical: a foreign accessibility service is enabled. It reads the
     screen and the keys, including the PIN.
   - High: a foreign notification listener (reads OTP codes) or device admin,
     a user-installed CA certificate (HTTPS interception), a global HTTP
     proxy, ADB over Wi-Fi.
   - Needs review: an app granted SMS read, draw-over-apps (fake login
     screens), install-other-apps, or an active VPN.

   Android blocks reading another app's app-ops, so those two checks fall
   back to one root session per scan. Package names go through `isSafeToken`
   and `RootShell.quote`. Without root the scan says the checks were skipped.
2. **Real-time protection** (`ThreatWatcher`). It starts with the status-bar
   service and rescans on the triggers below. A new high or critical finding
   posts a notification and a toast; the notification opens Settings >
   Security. Each finding is reported once and again if it comes back. The
   watcher never changes anything itself. Triggers:
   - accessibility, notification-listener, proxy and adb-wifi setting changes;
   - app installs;
   - trust-store changes;
   - screen on, which catches device admins and VPNs, since they have no event.
3. **Security center.** New "Protection against attacks" section with the
   findings. Each finding opens the screen that fixes it (accessibility,
   notification access, device admins, trusted credentials, VPN, per-app
   overlay or unknown-sources), with app info as the fallback. A global
   proxy is cleared with a fixed root command. Rules:
   - A high finding forces the level to "low"; a needs-review finding blocks
     "high".
   - The scan runs off the main thread on every return to the screen.
   - An older FutureUI without the `threats` path shows "scan unavailable"
     and does not affect the lock checks.

   The limits card now also shows the Android security patch date, with a
   warning when it is over a year old, and whether the suite is signed with
   the debug key (no `keystore.properties`).
4. Read-only `content://com.future.futureui.systemui/threats` path, behind the
   existing signature permission. FutureUI gains `ACCESS_NETWORK_STATE` for
   VPN detection.

### security-center: upgraded security system (2026-11-12)

Branch `security-center`, on top of `os-updates-feedback`. FutureUI and
Settings build (`assembleRelease`), `security-check.py` passes. Not installed
(no device was connected) and not pushed. Items 375, 376 and 529 from the OS
checklist triage.

1. **Camera and microphone indicators** (FutureUI status bar, all four bar
   styles). Green camera glyph while any app has a camera open
   (`CameraManager.AvailabilityCallback`), orange mic glyph while anything
   records (`AudioRecordingCallback`). Both are events, no polling, no new
   permission. Android's own indicators sit under FutureUI's bar and were
   hidden. Face unlock opens the camera too, so the green glyph shows during
   a face scan - on purpose.
2. **PIN policy.** A new PIN is rejected when it is one repeated digit, a
   run (1234 / 4321), a repeated block (1212, 123123), a year 1940-2039, or
   a common code (2580 - the middle keypad column - 1004, 6969 ...).
   Applied only when choosing a new PIN: an existing weak PIN keeps working.
3. **Failed-unlock log.** Every wrong PIN (lock screen and the lock-settings
   gate) is logged with its time only, in a separate prefs file
   (`security_log`) - `PinStore`, its keys and the lockout are untouched.
   After the next unlock the owner sees "N wrong unlock attempts since last
   time · last at 14:32".
4. **Security center in Settings** (Settings > Security). Security level,
   four checks with a direct fix (PIN on, auto-lock up to 30 s, notification
   content hidden on the lock screen, USB debugging off), wrong attempts this
   week and the current lockout, and an honest "limits" row: the FutureOS
   lock is a UI layer that adb or safe mode bypass. The old top card read the
   Android keyguard and said "not secured" even with a FutureOS PIN set.
   Data comes from a new read-only `content://com.future.futureui.systemui/security`
   path (signature permission, flags and counters only - never the PIN, its
   HMAC or its length).

Not done: SystemUI (`com.android.sistemui`) is not synced - its sources
already differ from FutureUI, so `sync-from-futureui.sh` would overwrite
them. Not built on purpose: remote wipe / wipe after N failures, PIN reset
(530), intruder photo, and a per-app permission-usage history.

### os-updates-feedback: update engine and feedback / bug-report engine (2026-11-12)

Branch `os-updates-feedback`, on top of `v2-improvements`. Not installed, not
pushed, no server deployed and no accounts opened. Design:
[docs/update-feedback-design.md](docs/update-feedback-design.md).

1. **Feedback engine brought in from `feedback-server`** (October): the local
   Cloudflare Worker (`server/feedback`), Gemini triage with a mock, GitHub
   issue opening, and the "Send feedback" screen in Settings with a preview of
   exactly what is sent and an offline queue.
2. **Update engine, server.** Per-app APK releases (design 2.5, approved
   2026-10-16): signed manifest (ECDSA P-256, bound to the device, valid one
   hour), channels dev/beta/stable, stable per-device bucket for rollout %,
   download only of a release offered to that device, install events,
   automatic pause on failures, and "fixed in version X" sent automatically
   when a device reports the fixing version installed. Admin API for
   create / upload / rollout / pause. `kind: ota` is reserved for the future
   FutureUpdater.
3. **Update engine, Settings.** New "Software updates" screen (main menu and
   search): check now, list of updates with notes and size, install per app,
   installed versions, automatic check toggle. Every APK is checked for
   SHA-256, size, package, versionCode and signing certificate (must equal the
   installed app and Settings) before `PackageInstaller`, which always shows
   Android's confirmation screen.
4. **Background sync.** `FutureServerSyncJob` (JobScheduler, every 6 hours,
   with network): registration, queued feedback, replies to feedback with a
   notification, update check with a notification. It never downloads or
   installs on its own. Not scheduled when the build has no server address.
5. **Crash capture in every app.** `SharedKeypadNav` installs an uncaught
   exception handler through a library provider, so no app code changed. The
   report goes to Settings over a signature-protected broadcast, is redacted,
   stored on the phone, and shown as a notification "X closed because of a
   fault". Tapping it opens "Send feedback" with the report attached. Nothing
   leaves the phone without the preview and "Send".
6. **"Report a bug" tile in the FutureUI control center** opens feedback about
   the app that was in front. `FeedbackMenuRow` in SharedKeypadNav lets an app
   add "Send feedback" to its main options menu.

Not built: full-system OTA. There is no AOSP tree yet and the A/B decision
(M0 in `aosp-port-plan.md`) is open, so an `update_engine` client could not be
compiled or tested.

### v2-improvements: a separate version line (2026-11-11)

Branch `v2-improvements`, worktree `FutureOS-v2`. Base: `qa-install` (8d1cc60,
the build on the phone) with `main` merged in (the 20 alternative bodies under
`hardware/`). Not installed on the device and not pushed.

1. **Long list titles scroll when focused (S37).** `FutureListItem` in
   SharedKeypadNav now scrolls the focused row's title instead of cutting it
   with an ellipsis. Applies to every list in every app that uses the shared
   row (book names in Sfarim, contacts, settings, files).
2. **Long screen titles scroll (M-48).** `ScreenTopBar` scrolls a title that
   does not fit the 640 px width (artist name, folder name). A title that
   fits does not move.
3. **Root command quoting, FutureUI.** `policy_control` is written through
   `RootShell.quote()`; `security-check.py` now passes with 0 problems (it
   reported 2).
4. **Root command quoting, SystemUI.** Same fix in the SystemUI copy.
5. **Messages: no forced NullPointerException in chat receive.** A message
   whose sender could not be stored is dropped by an explicit check. The
   outcome for the user is unchanged (it was dropped before too).
6. **Settings: a failed brightness write is logged** with a tag instead of
   `printStackTrace()`.
7. **Control Center media time, FutureUI:** formatted with a fixed locale, so
   the digits stay Western under any system language.
8. **Control Center media time, SystemUI:** same fix.

9. **Settings: Focus and Sleep hours restore the previous ringer mode
   (SET-03).** Ending Focus or Sleep hours used to switch to "sound" always,
   cancelling a manual mute and cancelling the other mode if it was still
   running. The mode from before the first silence is now saved and restored
   only when neither mode is active. Turning Sleep hours off in the middle of
   the window also restores it.

Items 3-4 and 7-8 are one fix applied to two copies of the same code, so
this is 7 distinct changes. Compiled: Settings, Messages, FutureUI, SystemUI.
Nothing here was checked on the device.

Not included: Navigation is still the `qa-install` copy; the 7 Navigation
commits on `navigation-no-gms` (the build on the phone) are not merged.
The large assets are Git LFS pointers in this worktree: run `git lfs pull`
before a release build of Assistant, Keyboard or Sfarim.

Also not included: the uncommitted changes in the local `FutureOS--main` folder
(about 500 files that differ from both `main` and `qa-install`).

### Focus transitions everywhere, 6 October

Every place where the focus mark still jumped in one frame now fades and
springs like the shared components. Not verified on the device yet.

- **Shared:** `animateFocusColor` / `animateFocusDp` / `animateFocusFloat` and
  `Modifier.focusScale(focused)` (`focus/FocusAnimations.kt`) for hand-built
  items with their own `isFocused`. `ScreenTopBar`'s ring and the action-bar
  label now fade too.
- **FutureUI:** `focusEffect` (control center, notification center, power
  menu, share sheet, recents, FutureUI settings) fades the two-tone ring in and
  springs the control up (1.04, 1.02 on full-width rows) instead of drawing it
  instantly; the duplicate rings drawn next to it were removed. Media buttons,
  notification actions, recents cards and the "clear all" button, share
  targets, the lock-screen notification card and edit frames (dashed ↔ solid
  cross-fade).
- **Launcher:** the edit-mode home/trash/plus icons spring and fade instead of
  jumping to 1.2×; an empty cell fades in; folder and app-picker cells.
- **Apps:** Calendar (all-day/repeat rows, day cells pop), Camera (icon
  buttons, thumbnail, mode segments), Clock (time wheels), Files (viewer back
  chip), Fitness (inner fills), Gallery (editor sliders), Messages (compose
  buttons), Music (now-playing buttons), Settings (sound modes, color and SIM
  swatches), Sfarim (reader rows), Tools (round buttons, range fields).
- **Keyboard:** moving the selection with the arrows (candidates,
  punctuation, language, clipboard) pops the selected item (0.86 → 1,
  overshoot, `DurationFast`); typing still rebuilds the row without motion.

### QA report fixes, 5 October

From the manual QA report on the F22 Pro (`QA-REPORT.md`, section 0 lists
what to re-check on the device). None of these is verified on the device yet.

- **Shared: first OK did nothing.** `FutureButton`, `TopBarIconButton` and the
  Messages compose buttons had `.focusable()` in front of `.clickable()` - two
  nested focus targets, so the first OK only entered the inner one (and BACK
  needed two presses after a click). `clickable` is now the only focus target.
- **Shared: delete dialogs start on Cancel.** `ConfirmDialog` focused the red
  button first, so a stray OK deleted.
- **Clock: alarms and timers ring.** Android 12 blocks the receiver from
  starting the ring screen ("Abort background activity starts"), so alarms
  passed in silence. `AlarmRingService` is a foreground service (exact alarms
  may start one) that plays the sound and vibration and posts a full-screen
  notification with Stop / Snooze; the ring screen only controls it. Alarms
  can now be turned off and deleted from the Options menu of the focused alarm
  (the switch was display-only and the row's trash button was unreachable).
- **Recorder: recording no longer crashes.** `start()` inside
  `MediaRecorder(this).apply { }` resolved to `RecorderService.start()` -
  infinite recursion, `StackOverflowError` on every recording.
- **Launcher: icons match their names.** `rememberAppIcon` kept the previous
  app's icon when a slot changed apps (`produceState` keeps its value across
  keys); it now uses `remember(key)`, the grid keys items by id, and the icon
  cache is keyed by package/activity. Removing an app from home, or a page
  that still has apps on it, asks first.
- **\* and # in Dialer, Navigation and Tools** now come from FutureUI's
  broadcast (`onStarKeyPress` / `onPoundKeyPress`): USSD codes and DTMF in the
  dialer, zoom in the map, field switching, decimal point and minus sign in
  the finance calculator, random number, unit converter and tip calculator.
  In those tools BACK deletes a digit and leaves only when the field is empty;
  VAT starts at 18%. The time-zone list is focusable, so all 11 cities scroll.
- **Keyboard (T9).** OK commits the composing word without a space; up/down
  commit it and move on instead of cycling candidates (left/right still do),
  so a composing word no longer traps focus in a field (notes could not be
  left). A composing word is kept when input finishes. Abc mode doesn't
  capitalize in URI and email fields.
- **Terminal.** The command field is a URI field without capitalization or
  autocorrect, so `ls` no longer becomes `Ls`.
- **Notes.** A note emptied to nothing is deleted on exit.
- **BiDi.** Passwords, "19 dB", "333 lux" and contact phone numbers render
  left to right (and numbers are formatted consistently).
- **Flashlight.** The title no longer sits under the status bar.
- **FutureUI / SystemUI: status bar crash.** The battery icon's maximum fill
  width went negative when the icon was narrow (mid-animation), and
  `coerceIn(0f, negative)` crashed the draw phase; FutureUI then fell back to
  the stock grey status bar until restart. The width is now floored at 0.
- **Assistant.** Better Hebrew recognition: a wider audio window (the short
  `audio_ctx` hurt accuracy outside English), the `VOICE_RECOGNITION` source,
  level normalization and a short Hebrew initial prompt. Focus lands on the
  microphone once it is on screen. A rotating design-system gradient glows
  around the screen edges while listening, transcribing and speaking, driven
  by frame time so reduced motion doesn't hide it.
- **Calendar.** Up from the first row goes to the buttons instead of jumping
  to the previous month (the blank cells before the 1st counted as a row);
  the day view's time range reads left to right.
- **Tip calculator.** Amounts always show two decimals, and the typed bill is
  grouped by thousands.
- **Navigation.** Up from the home/work tiles and down from the search field
  reach the drive/transit tabs (explicit focus properties; the screen-wide
  text-field focus trap's geometric search skipped them).
- **Keyboard.** BACK in an empty field goes straight to the app instead of
  only hiding the keyboard bar.
- **More QA items.** Camera's top controls sit below the status bar; file
  path, 12-hour sample and map coordinates read left to right; OK in the
  Terminal field runs the command; app options open on Close; Settings,
  Messages and the launcher have Hebrew names; the dialer and Messages
  default-app prompts name the app; OK on a time wheel goes to Sunday; the
  calculator keeps "12 + 3 =" above the result; Translate returns focus to
  the capsule whose picker was opened; note actions come first in Notes'
  Options; Sfarim focuses "continue reading" once it loads and doesn't repeat
  the book name; deleting a random-picker option asks first; Fitness retries
  initial focus until the first item is drawn. README: Wallpapers in the app
  table, lock-screen note corrected.
- **Smaller QA items.** Pomodoro starts on Start and Skip no longer counts as
  a completed cycle; Files sorts names with a Hebrew ICU collator; Music
  leaves out clips under 10 s and WhatsApp / Recordings folders; the remote's
  "other model" hint only shows when the brand has other models; a new task
  starts in the title field; BACK on Gallery's Albums tab returns to All.
- **Launcher edit mode.** Left from the left "+" goes to the next page and
  right from the right "+" to the previous one (the arrows only toggled
  between the two buttons); adding a page scrolls to it.
- **Wallpapers.** OK in the preview asks before replacing the wallpaper.
- **Calendar.** Options opens a general menu (new event, today, settings) in
  every view; the top buttons no longer sit under the status bar.
- **Camera.** Photos and videos are saved to `DCIM/Camera` (they went to
  `Pictures/Camera` and `Movies/Camera`); the preview still shows older
  photos from `Pictures/Camera`.


### Motion system: Elastic Focus, Icon Bloom, animated system panels

- **Elastic Focus.** One focus marker per screen and dialog glides and
  stretches from the item that lost focus to the one that gained it, instead
  of every row fading its own fill. Also on the launcher grid. See
  `SharedKeypadNav/README.md` (Motion).
- **Larger, spring-driven motion, same durations.** Screens enter a quarter
  of the width with a spring and the previous one recedes with parallax;
  dialogs pop from 0.85; OK presses rows and buttons to 0.94 and springs back;
  the switch thumb springs (drawn via offset, no relayout).
- **Icon Bloom.** Apps open out of the focused icon (ClipReveal); the home
  screen recedes behind them and receives the app back with an icon pulse.
  Page changes use a spring.
- **System panels keep their design but animate both ways.** The Control
  Center, Notification Center, Recents and volume overlay used to be removed
  in the same frame they were closed, so their exit animation never ran; the
  window is now removed when the exit ends. Control Center and Notification
  Center switch sideways at the same depth; their sections and items enter in
  a short wave.
- **Heads-up notification** grows out of the status bar, swaps content in
  place when another notification arrives, and sits on frosted glass made
  from one screenshot of the strip under it (window blur is off on the device).
- **Lock screen.** Unlocking zooms through the glass instead of sliding up
  over a black opaque window for 300ms; a wrong PIN shakes on a spring.

### Fix pass, 1 October: 12 apps, real widgets, blurred system panels
### Fix pass, 1 October: 11 apps and real widgets

- **Assistant.** Whisper no longer repeats the same sentence over and over:
  one segment per command, no carried context, non-speech tokens suppressed, a
  token cap scaled to the recording length, and a text filter that collapses
  any repeated run of words that still gets through. The JNI layer returns
  bytes instead of a jstring, so a cut-off Hebrew character can't crash the
  process. The speech model starts loading in `onCreate`, recording starts
  immediately and transcription waits for the model, and the TTS models load
  once per process instead of on every open. The assistant is now a floating
  card at the bottom of the screen (translucent window over the current app)
  in design-system type, colors and button, with Siri-style waves that follow
  the microphone level while listening and the playback level while speaking.
  New commands: beatbox (synthesized on device: kick, snare, hi-hat, lip snare),
  and swearing gets "לא לנבל את הפה!".
- **Bluetooth.** Every action reports its result: pairing started / paired /
  pairing failed, connecting / connected / connection failed, Bluetooth on/off,
  calls and media profile changes, and how many devices a scan found.
- **Calculator.** Scientific keys are design-system ActionGrid cells, with
  inverse trig, nth root, 10ˣ, eˣ, ∛, x³, |x|, ±, mod and a DEG/RAD switch.
  The standard-mode legend above the D-pad is ActionGrid cells (operation +
  physical key). A bottom bar switches between standard and scientific (the
  Options menu, or right from the edge of the scientific grid). The home-screen
  widget shows the last result.
- **Calendar.** Recurring events: none / daily / weekly / monthly / yearly,
  saved as an RRULE with DURATION (no DTEND), as the provider requires.
- **Camera.** It was slow because the camera was unbound and re-bound on every
  recomposition (each second of recording, each zoom step, each focus change).
  Binding now runs only when the lens, mode, aspect or scene actually changes.
  Photo default is fast capture. Shutter sound and flash at the moment of the
  press, and feedback for flash, lens, focus and mode changes. Long OK focuses
  and locks at the center (digits 1-9 still pick a focus point), with a
  message when the camera can't focus. The preview viewer shows only this
  session's photos and videos, newest first, right = older. New: 8 live
  filters (applied to the preview and the saved photo) and capture modes:
  photo, video, burst (5), square, document.
- **Clock.** The alarm time picker is two wheels instead of four arrow
  buttons: up/down change the focused wheel, digits type the time directly,
  OK moves on. It fits the screen. The design-system TimePicker is updated to
  match.
- **Contacts.** Blocking, setting a photo and saving a contact all failed
  silently because WRITE_CONTACTS was never requested (only READ). Every write
  now asks for it first. Sorting is a "sort by" menu with first name, last
  name, recently updated and favorites first.
- **Files.** No video support and no APK installs (REQUEST_INSTALL_PACKAGES
  removed). Without developer mode, technical folders and files (Android,
  backups, package-named folders, xml/log/apk, videos) are hidden. Images open
  in the Gallery (OK in the viewer, or "פתח בגלריה"). Text and code files can
  be edited; code is shown and edited left-to-right in monospace with line
  numbers. Sort, view and new folder are buttons in the top bar. Also restores
  sorting and copy progress/cancel, which `MainActivity` already used but were
  never committed (Files did not compile).
- **Flashlight.** A round on/off toggle (the design system's round capsule)
  instead of the wide button.
- **Frixa** is no longer part of the system: not in the launcher's built-in
  list, no page in the Guide, no FutureOS signature permissions.
- **Launcher widgets.** Every FutureOS widget now shows real content through a
  shared `FutureContentWidget` (clock + next alarm, Hebrew date + next event,
  last call, unread messages, last result, favorites, free storage, photo
  count, last song, top note, battery and radios, daily Tehillim, uptime,
  tools, keyboard state, tip of the day). The launcher refreshes the widgets on
  screen when it comes back. Wallpapers with people in them were removed from
  the built-in catalog (Wallpapers and Settings).
- **`*` and `#` in Calculator, Camera and Files.** FutureUI consumes both keys
  system-wide (long press opens the control / notification center) and sends a
  short press only as a broadcast, so `KEYCODE_STAR`/`KEYCODE_POUND` handlers
  never ran on the device. These screens now use `onStarKeyPress` /
  `onPoundKeyPress`. Calculator: `*` = decimal point, `#` = percent, C moved to
  the Options menu (a long press can't reach an app). Camera: `*` = capture mode,
  `#` = flash. Files: `#` selects the focused item.
- **Shared library.** Restores `FutureUIActions.PERMISSION_SYSTEM`, which
  `KeyPressBroadcasts` used but was never committed (nothing compiled), and
  Messages' `FutureChat.syncBlocking`, which `ChatPushService` calls.
- **Design system.** Widget, ActionGrid glyph cells and the non-focusable key
  legend, and the TimePicker as two wheels; manifest, bundle and adherence rules
  updated.

### New lock screen: PIN, face unlock, One UI / iOS style customisation

- **Security.** A 4-8 digit PIN, stored only as an HMAC in an Android
  Keystore key (never the PIN itself), compared in constant time, with an
  escalating lockout after 5 wrong tries (30 s doubling up to 15 min).
  Auto-lock immediately or after 5 s / 30 s / 1 min / 5 min. The lock
  settings screen asks for the current PIN and is FLAG_SECURE.
- **Face unlock, fully on-device.** Camera2 front camera from the status bar
  accessibility service, Android's built-in FaceDetector for the eyes, a
  64x64 aligned patch and uniform-LBP histograms compared by chi-square.
  Enrolment takes 12 samples and self-calibrates the threshold; two frames in
  a row must match. Templates (never images) are AES-GCM encrypted with a
  Keystore key. After a failed scan followed by the right PIN, a near-miss
  sample is learned (up to 10). The PIN is still required after a reboot,
  after 48 hours and after 5 failed face scans. This is "basic" face unlock
  (no depth sensor): a good photo may pass, and the settings say so.
- **Customisation.** Five clock styles (classic, thin, stacked, analog,
  side), six clock colours from the accent presets, four backgrounds, three
  widget slots (battery, next alarm, Hebrew date, music, notification count),
  two shortcuts (flashlight works without unlocking), and an owner message.
  Long-press Menu on the lock screen opens a quick editor after unlocking.
- **Notifications** are listed on the lock screen (up to 4) with a privacy
  setting: show all, content only after face/PIN, or never. Heads-up banners,
  Control Center and Notification Center are blocked while locked. Incoming
  calls and the alarm screen show over the lock; it returns afterwards.

### Audit pass: bug fixes across Clock, Messages, Recorder and five other apps

- **Clock: the timer rings with the screen off.** It used to live only in the
  screen's coroutine, so it went silent when the CPU slept or the user left
  the screen. It is now scheduled in AlarmManager, rings on the alarm screen
  (with no snooze button), and the screen resumes a running countdown.
- **Clock: alarms after a time or timezone change.** The receiver now also
  reschedules on `TIME_SET`, `TIMEZONE_CHANGED` and `MY_PACKAGE_REPLACED`, so
  a 07:00 alarm no longer rings at 06:00 or 08:00 after a clock change.
  Deleted alarms (and their snooze) are cancelled in AlarmManager, and alarms
  use `setAlarmClock` so the system knows about the next one.
- **Messages opens the conversation from `sms:`/`smsto:`.** "Send message"
  from Contacts, Dialer and the in-call screen used to open the list and drop
  the number. It now opens that conversation (creating it if needed) with the
  text as a draft. Tapping an incoming-SMS notification opens the sender's
  conversation too.
- **Recorder:** playback pauses when the app goes to the background, and the
  file being recorded no longer shows in the list, so it can't be played or
  deleted while it is still being written.
- **Calculator:** long results switch to scientific notation (170! used to be
  307 digits and 10^-20 twenty zeros, far wider than the screen).
- **Bluetooth:** leaving the app no longer crashes when the scan permission
  was denied.
- **Music:** unplugging headphones pauses playback instead of moving it to the
  loudspeaker.
- **Camera:** leaving the screen mid-video closes the recording.
- **Files:** a new folder name with `/` no longer creates nested folders.

### Recorder app, tuner, location compass, screenshots in recents, back keeps focus

- **New app: Recorder (רשמקול, `com.future.recorder`).** Records AAC/m4a in a
  foreground service, so it keeps going with the screen off or in another app,
  with a stop action in its notification. Live level bars, pause/resume, a
  list of recordings (date and length), a player (OK play/pause, arrows 5s,
  4/6 half a minute) and rename/share/delete from the Options menu. Added to
  the launcher's default apps.
- **Tools: guitar tuner.** YIN pitch detection from the microphone, auto mode
  (nearest string) or a chosen string (keys 1-6 = string number, 0 = auto),
  a ±50 cent meter and "tighten/loosen" guidance.
- **Tools: removed "voice transcription" and "quick list".**
- **Tools: the compass uses location.** With a GPS/network fix it shows true
  north (magnetic heading plus the local declination), coordinates and
  accuracy, the course from GPS while moving, and a marker toward Jerusalem.
  Without location it falls back to magnetic north as before.
- **Recents shows each app's last screen.** The status bar service takes a
  screenshot of the app in front (`AccessibilityService.takeScreenshot`, new
  `canTakeScreenshot` config for that service only) shortly after it opens,
  after the user stops pressing keys, and right before recents opens; the
  cards show it, cropped from the top. The close-all X now floats over the
  cards instead of taking its own row.
- **Back returns to the same place, system-wide.** `FocusMemory` already
  restored the last focused item, but a screen's own "focus the first row"
  request that arrived after the restore won, so it only worked on some
  screens. For a short moment after a restore, focus that jumps elsewhere is
  now sent back. Apps without AnimatedScreenHost/NavHost share one memory, so
  it now also keeps a history of the last item of every screen left behind.

### System pass: share window, recents, power menu, widgets

- **One share window for the whole system.** `FutureShare` (SharedKeypadNav)
  already pointed every app at `com.future.futureui.ACTION_SHARE`, but the
  window had been reverted, so every share fell back to Android's chooser.
  FutureUI has a `ShareActivity` again, in FutureUI's own look: a bottom sheet
  with what is being shared, a "copy" chip for text, and a 4-column grid of the
  apps that accept it, most recently used first. Settings' Bluetooth fallback
  now uses it too.
- **Gallery viewer: action bar instead of the soft-key bar.** New shared
  component `FutureActionBar` (not in the design system before): share, edit,
  details, delete. Down arrow from the photo enters it, left/right move, Up or
  BACK return to the photo.
- **Recents shows only apps you opened, laid out like Redmi.** The list used to
  come from three days of UsageStats, so apps that only surfaced briefly showed
  up. The status bar service now records each window that comes to the front
  and keeps it only if it is a real activity of a launchable app. Two-column
  cards (icon and name above, app-colored card), free memory at the top, a round
  X to close everything; Options closes the focused app, 0 closes all.
- **Power menu.** Holding the power key opened Android's dialog; the status bar
  service now recognises it, closes it and opens FutureUI's menu instead. The
  Control Center power button opens the same menu. Power off and restart ask
  for a second OK; airplane mode, silent mode and screenshot were added.
- **Control Center sliders**: dark track, near-opaque white fill, percentage
  shown. The old light-gray-on-gray was barely readable.
- **Notifications are a little larger** (heads-up and Notification Center):
  more padding, bigger icon, text on two lines.
- **Launcher widgets are sized by the widget.** Every widget used to go into a
  single 1x1 cell on the home page. Now the span comes from the provider
  (`targetCellWidth/Height`, else the classic `(dp + 30) / 70`), it goes to the
  first free area that fits on the page you are on, the provider is told its
  real size, and OK on a focused widget clicks it.
- **Launcher edit mode: the apps window is a window.** Instead of a full-screen
  list, a window in the Options-menu shell with all apps in a 4-column grid.
- **Settings > Sounds.** Sound / vibrate / mute had two focus targets each (one
  invisible, one that ignored OK); now one. Volume sliders could not go up: the
  5% step was truncated to the same stream level (and 7/15*15 came out as
  6.9999). Levels are rounded, and a press always moves at least one level.
- **Guide**: Clock, Calculator, Flashlight, Fricasse and Wallpapers showed a
  glyph instead of their icon, because they were missing from `<queries>`.
- **SystemUI is a mirror of FutureUI.** `SystemUI/sync-from-futureui.sh` copies
  every source file, the manifest and the non-icon resources, renaming only the
  package. SystemUI's own DND schedules and low-battery overlay were not in
  FutureUI and are gone from SystemUI with this (they are in git history).

### Stability pass: package visibility, recents, commentaries

Found by reading the device's own crash/ANR history (`dumpsys dropbox`) and
logcat. The R8 crashes there (Translate ML Kit, Sfarim JNI) and the Dialer ANRs
were already fixed; these are the remaining real faults.

- **Apps lost sight of the keyboard and FutureUI (package visibility).**
  targetSdk 31 hides other packages unless they are declared. FutureUI saw the
  keyboard's settings provider only by accident (while it was the IME, or right
  after it touched FutureUI); after a keyboard reinstall with Gboard as the IME
  the Control Center logged "Failed to find provider info" every 15 seconds and
  its predictive-text pill showed a default for an hour. `<queries>` for
  `com.future.futureui` and `com.future.keyboard` now sit in the SharedKeypadNav
  manifest, so every app gets them on its next build.
- **FutureUI recents showed only a handful of apps.** It could see about ten
  packages, so Dialer, Contacts, Settings, Camera and every third-party app were
  missing from recents, and notification labels/icons fell back. FutureUI (and
  SystemUI) now hold `QUERY_ALL_PACKAGES`, as a system UI does. Recents also
  skips the current home app, whichever launcher that is, and loads icons only
  for the 15 apps it shows: it runs on the main thread of the service that
  filters every key press, and used to load an icon for every app used in three
  days.
- **Sfarim: opening commentaries is faster.** Each "X on Y" book was scanned
  from its first segment to find the verse. Simple books now narrow to the one
  chapter through `idx_segments_book_chapter` (`top_index` is `path[0]` there);
  complex books keep the old query. Same results, 2-4x faster on the real
  database even cold.
- **Settings: the keyboard languages screen no longer freezes on open.** It
  queried the keyboard's provider (another process, sometimes cold) on the main
  thread during composition; it now loads on IO.

### Control Center grid and lock screen removal

- **FutureUI: the Control Center icon grid has a new set of controls.** The
  18 old grid controls are gone and the grid starts empty. In edit mode,
  Options on the grid opens the add list; up to 50 controls, from a new
  catalog of 50 (`controlcenter/logic/GridControls.kt`): 24 real toggles with
  state read from the system (dark theme, battery saver, data saver,
  silent/vibrate, night light, extra dim, font size, grayscale, invert
  colours, animations, and more - written through root `settings`/`cmd`,
  falling back to the public API), 6 actions (screenshot, screen off, media
  play/pause/next/previous, clear memory), 13 FutureOS app shortcuts and 7
  system settings pages. The fixed pill rows (Wi-Fi/Bluetooth,
  airplane/DND) stay as they were. (2c8a22f had applied this to the pills by
  mistake; a section order saved with `pills` migrates back.)
- **The lock screen is deleted from FutureUI and SystemUI.** Its service,
  screen, layout manager, PIN store and PIN screens are gone, as are the lock
  screen rows in "התאמה אישית" and the clock style row in the Settings app
  (`clock_style` is no longer in the SystemUI settings provider). The lock
  screen service also handled non-lock-screen work: foreground-app tracking,
  CALL/ENDCALL for a ringing call, opening the call screen over the home
  screen, and double-OK for Assistant. All of that moved to
  `StatusBarAccessibilityService`, which is always enabled.

### Performance: release builds, a quieter system shell, draw-phase focus

A pass over the whole system for speed and smoothness. Nothing here changes
how anything looks or behaves.

- **The device runs release builds now, compiled ahead of time.** Every app
  was installed as a debuggable debug build: no R8, and `debuggable` turns off
  ART's ahead-of-time compilation, so all of Compose ran interpreted/JIT
  (`dumpsys package dexopt` showed `run-from-apk` for every app). Release is
  now signed with the local debug key when there is no `keystore.properties`,
  so it installs over the existing debug install without losing data, and
  every install is followed by `cmd package compile -m speed`. The build
  picker and `build-all.sh --install` do both; CLAUDE.md has the new commands.
  The shared R8 rules also kept every `@Composable` method in every class,
  which stopped R8 from optimizing any UI code at all — removed. Release lint
  skips `ExpiredTargetSdkVersion`, a Google Play rule (targetSdk is 31 on
  purpose, for the Android 12 device).
- **Calls (dialer): dialing, incoming calls and tab keys fixed.** The main
  activity had an `ACTION_CALL` intent-filter, so every call it placed (and
  every `ACTION_CALL` from Messages) resolved back to the dialer itself and
  never reached Telecom. The filter is gone and calls go through
  `TelecomManager.placeCall`. A ringing call now brings the call screen up
  directly (an InCallService is exempt from background-start limits); before,
  it was only a heads-up notification, which this device has no system bar to
  show. The activity is `singleTop`, so the call screen and `ACTION_DIAL`
  reuse the open dialer instead of rebuilding it. Left/right on a tab with
  nothing focused (empty favorites, or a lazy list not yet laid out) now
  still switches tabs, and the first row of a lazy list is focused once it is
  attached.
- **Calls (dialer): the call log is a lazy list.** The log tab built every
  call on the phone at once (500+ rows, each a focusable row with its own
  animations) on every visit to the tab. It is now a `LazyColumn` with one
  item per day, so the same day header + card are built only when on screen.
  Day grouping and the row texts are computed once per load in the
  ViewModel on `Dispatchers.Default`; the call log query asks for the six
  columns it shows instead of all of them; overlapping refreshes (init,
  resume, call ended) no longer run duplicate queries; the dialpad's contact
  match runs off the main thread; the caller-name lookup (a ContentProvider
  query) moved out of composition to IO; and the search screen's contact list
  is loaded when search opens instead of at app start.
- **FutureUI's accessibility services no longer receive every event on the
  phone.** All four shared one config with `typeAllMask`, so every scroll,
  content change and text change in every app was delivered four times to
  FutureUI's main thread — the same thread that filters every key press.
  Three of them had an empty `onAccessibilityEvent`; the lock screen only
  reads `TYPE_WINDOW_STATE_CHANGED`. Each now subscribes to exactly that one
  event (`accessibility_service_keys.xml` / `accessibility_service_config.xml`).
- **System state is read off the main thread.** `ControlManager.updateStates`
  (a dozen binder calls, two reflection lookups and a ContentProvider query to
  the keyboard) ran on the main thread every 500ms while the control center was
  open and every 15s in the status bar. It now reads on `Dispatchers.IO`,
  coalesces overlapping refreshes, and caches the reflection lookups; the media
  controller lookup moved off the main thread too. The status bar clock and
  battery are driven by `TIME_TICK` / `BATTERY_CHANGED` instead of the poll, so
  the clock also changes exactly on the minute.
- **Focus animations are drawn, not recomposed.** Every focus component in
  SharedKeypadNav read its animated colours during composition, so each frame
  of the 90ms focus animation recomposed the row it was on — two rows per key
  press, continuously while an arrow key is held. `FocusableItem`,
  `dpadFocusBorder`, `cardRowFocus`, `FutureSettingItem`, `FutureButton`,
  `FutureOptionsMenu`, `FutureTabRow`, `FutureTextField`, `ScreenTopBar`,
  `FutureBottomNav`, `FutureSwitch`/`Chip`/`DayChip`/`Checkbox` and the
  capsules now read them in the draw phase (`animatedFocusSurface`,
  `animatedFill`, and a lambda overload of `cardRowFocus`), and Settings' own
  rows use the same overload.
- **Keyboard.** The T9 index for a language was built on the IME's main thread
  when the engine was created — for English (~370,000 words) that froze the
  keyboard for seconds on the first switch. It now builds on a background
  thread (typing falls back to multi-tap until it is ready), `digitsFor` uses a
  letter→digit table instead of scanning every key string per letter, the
  in-memory Hebrew index is only built if the SQLite dictionary is not ready,
  Hebrew lookups are cached (LRU, 256 sequences), and the key legend is no
  longer rebuilt from new views on every key press.
- **Launcher icons** are decoded on a background thread and preloaded together
  with the app list, instead of `loadIcon().toBitmap()` inside composition on
  the first frame of the home screen.

### Card focus, the calls redesign, Bluetooth, and a translation app

Three UI kits that shipped with the design system but had no code behind them
(`ui_kits/calls`, `ui_kits/bluetooth`, `ui_kits/translate`) are now built.

- **The focus of a row inside a card** follows `SettingItem.jsx`: it fills the
  full width of the card, the first row keeps the card's top corners, the last
  row its bottom corners, and a middle row has none — instead of a rounded
  pill floating inside the card with a gap on each side. A row finds where it
  sits by measuring itself against the card (`FutureCard` + the new
  `Modifier.cardRowFocus`), the way `Card.jsx` finds its rows through wrapper
  elements, so nothing has to be counted by hand at the call site. Settings,
  Clock's alarms, the call log and the new screens all pick it up.
- **Calls** (`dialer`) was rebuilt on the kit: three tabs — יומן / מקלדת /
  מועדפים — a keypad tab with the number, the matching contact and the 3×4
  key grid, a contact screen with actions and the history for that number, a
  search screen, and incoming / active / ended call screens (avatar, timer,
  2-column control tiles, "התקשר שוב"). The options menu carries חיפוש,
  אנשי קשר, הגדרות and נקה יומן. A digit pressed in the log or in favourites
  jumps to the keypad with that digit, like any feature phone. Hold
  (`Call.hold`) is a real control now, and the quick-reply list answers a
  ringing call with a message and rejects it.
- **Bluetooth** was rebuilt on its kit: the radio and the device name in one
  card, paired devices with their state (`מחובר · 80%` / `מתחבר` / `מותאם`),
  a scanning section for nearby devices, and a device screen with a hero
  glyph, per-profile switches (שיחות ואודיו / מדיה), rename, connect and
  forget. Connecting a paired device and switching its profiles are not public
  Android APIs; they are attempted through the profile proxies and, on a
  device that refuses them (`BLUETOOTH_PRIVILEGED`), the app opens the
  system's own Bluetooth screen instead of failing silently.
- **Translate** (`com.future.translate`, new app) — the 29th app. Translation
  runs on the device through ML Kit: a language bar with the two capsules and
  a swap button, an input card, a result card with השמע · העתק · שתף · שמור,
  history with a שמורים tab, a conversation mode that speaks each side's
  translation out loud, per-language download for offline use, and settings.
  Each language model downloads once (~30MB); after that there is no network
  in the loop. On a device with no speech recogniser the conversation mode
  falls back to typing.
- New shared components for all of the above: `FutureCapsule` /
  `FutureRoundCapsule` (`Capsule.jsx`), `FutureSnackbar` + host
  (`Snackbar.jsx`), and an indeterminate `FutureProgressBar` for a scan or a
  download. `FutureSettingItem` now takes a null `onClick` for a display-only
  row (the call history), because a row that cannot be activated must not take
  focus.

### Design-system update: corners, list rows, buttons, avatar, compose bar

`design/FutureOS Design System` was updated; the code now follows it.

- **Corners** (`tokens/shape.css`: "no tight corners anywhere"). 12dp is the
  floor: `radiusXs`/`radiusSm` 4/8dp to 12dp. Text fields, tabs and chips move
  to 16dp. List rows get their own token, `radiusRow` = 20dp
  (`--fos-radius-row`), which is now `FocusableItem`'s default; hand-built rows
  in Calendar, Contact, Frixa, Fitness, Sfarim, Tools and Recents use it too.
- **List rows** are 65dp tall (`--fos-row-list` 130px, was 56dp).
- **Buttons** are one shape: a pill at a fixed 44dp, 16sp for every variant,
  focus ring inside the box. The quiet variant is used where the time picker
  spec calls for it.
- **Avatar** has its own fill, `avatarFillColor` (#3A3A3C dark / #D3D3DC
  light), and its initials/icon are in the full text color.
- **Spinner** is a round-capped arc over 26% of the circle.
- **ActionGrid**: new `FutureActionCell`; the glyph is 44% of the cell height
  (20-40dp). The dialer's call controls and Sfarim's home shortcuts use it.
- **Time picker** (Clock): the arrows, values and colon sit on one grid
  (52/20/52dp) instead of two stacked columns, the arrows are accent-colored,
  and cancel is the quiet button.
- **Message compose bar** (new template `templates/message-compose`): recipient
  line, a pill field on the surface with attach and dictation buttons inside
  (dictation only when the device has a speech recognizer), a 48dp accent send
  circle, 20dp bubbles with a 6dp tail, and a status line under each message
  (sending / sent at a time / not sent in red).
- Music, dialer, Sfarim and Bluetooth rows moved from hand-built rows onto
  `FutureListItem` + `FutureAvatar` (accent-tinted icon circles removed).

### Design-system audit: every app moved onto the shared components

A suite-wide audit against `design/FutureOS Design System` found that most
screens used the token values but not the components: each app had its own
options menu, dialog, dialog button, text field, list row, tab chip and icon
button, each slightly off the spec (22dp dialogs instead of 20dp, 16sp menu
labels instead of 15sp, `Color.Black` text on the accent, a light-grey focus
ring in the system shell, Material `OutlinedTextField`/`AlertDialog`/`Switch`
with their own geometry).

#### Added to SharedKeypadNav

`FutureOptionsMenu`/`FutureMenuRow`, `FutureDialog`, `InputDialog`,
`FutureTextField`, `FutureFormField`, `FutureListItem`, `FutureAvatar`,
`FutureBadge`, `FutureTabRow`/`FutureTabItem`, `FutureCheckbox`,
`FutureSpinner`, `FutureAccents`. See `SharedKeypadNav/README.md`.

#### Fixed in SharedKeypadNav

- `FocusableItem` defaults to 8dp corners again - `--fos-radius-item` is the
  list-row radius; 16dp is the card radius.
- `FutureSwitch` follows `Switch.jsx`: the thumb was fixed white, which with
  the default white accent is the white-on-white switch the DS calls a defect.
- `ConfirmDialog` uses the DS button (20dp radius) instead of a pill button
  that existed nowhere else, and 20dp dialog padding.
- `FutureChip` tracks its own focus; `FutureButton` and `TopBarIconButton`
  gained `enabled` (not focusable when they cannot act).

#### Per app

- **No blur, no protection gradients** (DS: "there is no blur in this
  system", "no protection gradients"): FutureUI control/notification center,
  lock screen edit mode, dialer call screen, Gallery crop overlay, Camera.
- **Accent means focus or selection only**: decorative accent (icon circles,
  headings, value text, filled banners) replaced with neutral tokens in
  Navigation, Fitness, Tools, Messages, Music, Guide, Frixa, dialer.
- **Readable accent**: selected/primary fills use `readableAccentColor` with
  matching ink, instead of the raw accent with `Color.Black`/`onAccentColor`.
- **Private palettes removed**: Fitness "Kinetic Obsidian" (24dp corners,
  lerped surfaces), Settings `ThemeConfig` hex copy, Keyboard setup
  ColorScheme, Pomodoro/Navigation/Launcher/Status-bar hex colors, Set PIN's
  fixed cyan accent, Navigation's blue default accent.
- **Copy**: no emoji (Calendar weather now uses icons), no ellipses in UI
  strings. The hidden Settings easter eggs are left as they are.
- Filled Material icons in notes and Navigation -> Rounded.

#### Not changed

- `SystemUI/` (the parallel, uninstalled System UI implementation) was not
  migrated.
- Wallpaper presets in Settings keep their gradients - they are wallpaper
  content, not interface.
- Clock faces and the camera countdown keep sizes above `hero`; the DS
  treats them as graphics.

### Reconciled the shared tokens with the FutureOS Design System

`design/futureos-ds/` (extracted from `design/FutureOS Design System.zip`) is now
the source of truth for the token layer. It was derived from this codebase
through a Figma-export pipeline, so most values already agreed; the entries
below are the places where they did not. Everything here is in `SharedKeypadNav`,
so all 28 apps pick it up without an app-side change.

#### Fixed

- **The divider was inverted between themes.** `dividerColor` was white at 10%
  in dark and black at 12% in light. `tokens/colors.css` and
  `guidelines/colors-alpha-ladder.html` both put the divider at **12% dark /
  10% light**. Every card hairline in the suite was one step off in both modes.
- **`Clock`'s world-clock row did not compile.** An earlier find/replace turned
  `androidx.compose.foundation.shape.RoundedCornerShape(12.dp)` into
  `androidx.compose.foundation.shape.FutureShapes.md`, which is not a real name.
  Restored to `FutureShapes.md` and moved its off-ladder 5% background onto
  `idleChipColor` (6%).

#### Added

- **Three radius steps that were being collapsed.** `radiusTextField` (10dp),
  `radiusChip` (14dp) and `radiusDialog` (20dp). Code asking for them landed on
  the neighbouring step, so a text field rounded like a key, a chip like a
  button, and a dialog like the glass surface. `snap()` now routes each to its
  own step, and `ConfirmDialog` uses the 20dp it was specified at rather than 22.
- **The full text alpha ladder**, as `textAlpha(percent)` plus the named roles
  `guidelines/colors-alpha-ladder.html` assigns: `secondaryTextColor` (70%),
  `sectionHeaderColor` (55%), `chevronColor` (30%), the focus and idle
  backgrounds (`focusFillIconColor`, `focusFillSettingColor`, `focusFillMenuColor`,
  `focusFillChipColor`, `idleChipColor`, `idleFieldColor`), and the fixed
  heads-up and switch-track colors. Depth in this system is alpha over the text
  color, and the ladder is a closed table rather than a per-screen choice.
- **Both focus border widths.** `guidelines/focus-spec.html` separates them on
  purpose: **1.5dp on a list row, 2dp on a control**. They had been unified to
  2dp. `focusBorderWidth` stays as an alias for the control width, so no call
  site broke, and `FocusableItem` now defaults to the list width.
- **Focus row heights** (`rowHeightList` 56dp, `rowHeightSetting` 54dp,
  `rowHeightMenu` 50dp, `rowHeightDialogButton` 44dp, `rowHeightTopBarButton`
  36dp), the `focusScale` constant (1.02), and the fixed screen size
  (320×480dp = 640×960px at density 2.0). There is no touch here, so Material's
  48dp rule does not apply; what applies is that the focused row is unmistakable.
- **`FutureElevation`** — the six levels, of which only the card carries a real
  shadow (4dp dark / 1dp light). Glass is tone with no shadow and dialogs are
  separated by the scrim, which is what the code already did without saying so.
- **Type tokens the scale was missing**: `dialog` (15sp) and `badge` (10sp),
  plus weight, line-height (1.3) and section letter-spacing (1sp) tokens.

#### Changed

- **`dialogFontSize` is 15sp again.** It had been folded into `bodyLarge` (16sp)
  as an orphan value; `tokens/typography.css` counts it as one of the seven
  sizes, carrying dialog content, menu rows and fields.
- **`mutedTextColor` is the text color at 60%**, not a fixed `#B0B0B0`/`#444444`.
  Both remain above the AA threshold on their surfaces.
- **`scrimColor` is 60% black in both themes**, not 62%/42%. The design system
  states it as a theme-independent value.
- **The top-bar icon button is focused by a 30% accent fill and no border.** It
  was 22% plus a border; the focus spec gives it the stronger fill precisely so
  it needs no ring. `raisedSurfaceColor`'s light value moved to `#D1D1D6` to
  match the token.

#### Not changed, and why

- **Motion.** `tokens/motion.css` proposes 0/150/200/300/450ms and the four
  stock Android easing curves. `FutureMotion` is 90/140/200/280ms with three
  custom curves, and the reason is written into it: on a keypad device every
  transition is a key press, and animation time accumulates into lag. The two
  agree on the one that matters most (200ms standard). The design system labels
  its own scale "the proposed unification", so this is a live decision rather
  than a deviation, and it would change the feel of all 28 apps.
- **The component gap.** The design system documents 25 components;
  `SharedKeypadNav` ships 8. `ListItem`, `SettingItem`, `Switch`, `Slider`,
  `TextField`, `Chip`, `TimePicker`, `OptionsMenu`, `BottomNav`, `TabRow`,
  `Badge`, `ProgressBar`, `HeadsUpNotification`, `Card`, `SectionHeader`,
  `Divider` and `Button` are still re-implemented per app.
- **`SystemUI` is outside the design system.** It depends on `SharedKeypadNav`
  for navigation and actions but never imports `com.future.sharednav.theme`:
  40 hand-written colors, 23 literal radii and 61 literal font sizes. Its
  control centre, power menu and lock screen therefore do not respond to
  dark/light mode or to the user's accent color. `Frixa` has a smaller version
  of the same problem (14/4/20).

### Design system completion and system-wide motion

The suite had partial tokens that almost nothing used, and no motion. A survey
before this change found 18 different corner radii, 29 different font sizes,
20 hand-written animation durations, 119 raw hex colors, seven separately
maintained Material themes, and screen changes that swapped content in a single
frame in every app except `Settings` (a 120ms fade). Everything below lives in
`SharedKeypadNav` and is documented in its README.

#### Tokens

- **`FutureShapes`** — six radius steps (4/8/12/16/22/28dp) plus `pill`. 16, 8
  and 22 were already `FutureDimens` tokens and the 22 is in
  `design/keyboard-panel/Tokens.dc.html`; the others are the clusters the code
  already used. `FutureDimens`' radius names are now aliases onto this scale.
- **`FutureTypography`** — ten size roles (11/12/13/14/16/17/20/24/34/48sp).
  13, 17, 20 and 34 are the sizes already approved on the device in `Settings`,
  so those screens don't move. `FutureType(multiplier)` is now the same scale
  times the font-size slider, with its old property names kept. Sizes above 48sp
  (clock faces, calculator display) stay literal.
- **Color roles** — `mutedTextColor`, `subtleTextColor`, `dividerColor`,
  `elevatedSurfaceColor`, `raisedSurfaceColor`, `focusFillColor`,
  `readableAccentColor`, `onAccentColor`, `onReadableAccentColor`, `scrimColor`,
  as extension properties so `FutureTheme`'s constructor is unchanged.
- **`FutureContrast`** — the WCAG math that fixed the keyboard's white-on-white
  candidate, moved out of `Keyboard` (`KeyboardPalette` now delegates to it and
  its tests still pass) because the same bug class existed everywhere.
- **Spacing** — a 4dp-based `spacingXxs`…`spacingXxl` scale and one
  `focusBorderWidth` (2dp; it was 1.5dp in `FocusableItem` and 2dp elsewhere).
- **`FutureMotion`** — four durations (90/140/200/280ms), three easings, focus
  color/scale specs and a list-placement spec. Deliberately shorter than Material
  defaults, following the reasoning already written in `Settings`: on a keypad
  every screen change is a key press, and animation time accumulates into lag.
- **`FutureTransitions`** — `forward`/`backward` (RTL: inward slides in from the
  left), `fadeThrough` for same-level tabs, `appear`, dialog enter/exit, and the
  same motion as `NavHost` values.

#### One Material theme

`FutureMaterialTheme(theme)` maps the tokens onto `ColorScheme`, `Typography`
and `Shapes`. `DialerTheme`, `MessagesTheme`, `NotesTheme`, `NavigationTheme`,
`SettingsTheme`, `FutureLauncherTheme` and `FutureUITheme` are now thin wrappers
around it, so stock Material components look the same in every app. Two of them
had been disconnected from the shared theme entirely: **`FutureUI` — the system
shell itself — ran on dynamic Material You colors from `isSystemInDarkTheme`**,
ignoring the dark/light mode and accent the user picks inside that same shell,
and `Settings` defaulted to a hardcoded iOS blue. The Launcher stays dark (it
draws over the wallpaper) but now takes the user's accent.

`rememberFutureTheme()` replaces the `ThemeClient.getTheme` + `ON_RESUME`
observer block copied into ~20 activities with a `ContentObserver` on
`ThemeProvider`, which already called `notifyChange`. The old block only
refreshed when returning to an app, so a mode change from the control center,
opened over the app without pausing it, didn't show until leaving and coming back.

#### Motion

- **Screen transitions in 19 apps.** `AnimatedScreenHost` / `AnimatedBackStackHost`
  replace the `when (route)` switches in `Tools`, `Clock`, `Frixa`, `Guide`,
  `Remote`, `Gallery`, `Contact`, `Tasks` (list ↔ editor), `Files` (viewer ↔ list),
  `Calendar` (settings), `Messages`, `Music`, `Sfarim`, `Fitness` and `FutureUI`'s
  settings; `Settings`,
  `notes`, `Navigation` and `dialer` got the shared `NavHost` transitions (dialer
  fades between its two tabs and slides only into the call screen). Screens are
  handed to the host as a snapshot, so an outgoing screen keeps drawing its own
  photo/contact/conversation while it animates out.
- **Focus and press.** `FocusableItem`, `dpadFocusBorder`, `TopBarIconButton` and
  the `ConfirmDialog` buttons share one motion: the fill *and* the ring fade in
  (the ring used to pop in), the item scales up on focus with a spring (so a held
  arrow key doesn't restart it on each row), and shrinks briefly on OK — the only
  press feedback a device with no touchscreen has. `clickable` already turns
  DPAD_CENTER into a `PressInteraction`, so no key handling changed.
- **Dialogs** open with a short scale-and-fade (`AppDialog`), **empty states**
  stagger in, **top-bar titles** crossfade when they change, and
  `KeypadLazyColumn` animates insert/delete when given keys and staggers its
  first rows in when the list opens.
- **Opening and closing apps.** Every app used to inherit the ROM's window
  animation, so launching an app looked nothing like moving inside it.
  `@style/FutureActivityAnimation` (SharedKeypadNav `res/values/future_motion.xml`)
  applies the same motion as `forward`/`backward`: the incoming app slides in from
  1/8 of the width on the left and fades in over 200ms, a closing app slides left
  and fades out over 140ms, and the window underneath stays put so no black edge
  shows. It covers activity, task and wallpaper (home screen) transitions and is set
  in the `themes.xml` of 26 apps; `FutureUI` and `SystemUI` are left out because the
  lock screen and control center are overlay windows with their own motion.

#### Migration across the apps

A scripted pass over 157 files in 26 apps replaced 252 corner radii and 641 font
sizes with the nearest token, moved 27 animation durations in `FutureUI` and
`Gallery` onto `FutureMotion` (deliberate effects — the coin spin, the pulsing
mic, the call-timer pulse, the easter eggs — kept their own timing), and replaced
36 places that drew `Color.Black` or the background color on top of the accent
with `onAccentColor`. `SystemUI` was excluded, as in earlier passes.

#### Bugs fixed on the way

- `ConfirmDialog` in light mode wrote black text on its black-70% cancel button
  and drew a white focus ring on a white dialog.
- The bottom-bar indicator in `Clock` and `Frixa` drew a fixed black icon on the
  accent; with a dark accent the selected tab's icon was invisible.
- `TopBarIconButton` marked focus only with a 30%-accent fill, invisible in light
  mode with the default white accent.

#### Visible changes to check

Snapping to the scale moves some values by a step: list rows that used the old
8dp `FocusableItem` default (dialer, Sfarim) are now 16dp; the control-center and
notification tiles went from 35dp to 28dp; 15sp text (69 places) is now 16sp;
dialog text is 16sp instead of 15sp.

Fixes for the findings raised in the 2026-09-08 system review. Every app touched
below compiles (`compileDebugKotlin`, run per app); `:sharedkeypadnav` unit tests
pass; `Tasks` also produced a minified release APK end to end. Nothing here has
been run on the `F22 Pro` device yet.

#### Blocking

- **`Messages` read the entire SMS inbox on the main thread.** `getConversations()`
  scans all of `content://sms` and then ran `resolveContact()` — another
  `ContentResolver` query — once per conversation (N+1). All three call sites
  (`LaunchedEffect`, the conversation-click callback, the `BackHandler`) were on
  the main dispatcher, which is a guaranteed ANR on an inbox of a few thousand
  messages. Every provider call in the app now goes through `Dispatchers.IO` with
  only the state assignment back on main, and `SmsRepository` memoizes contact
  lookups in a `ConcurrentHashMap` (cleared through `clearContactCache()`), which
  removes the N+1 entirely. The conversation list also distinguishes "loading"
  from "empty" for the first time.
- **`DefaultApps.PACKAGES` named a package that does not exist.** It listed
  `com.future.acremote` while the remote app's real `applicationId` is
  `com.future.remote`, so with home-screen restriction on, the remote could never
  be added to the home screen and failed silently. `com.future.assistant`,
  `com.future.flashlight` and `com.future.frixa` were missing from the same list
  and were added.
- **Text fields trapped keyboard focus across eleven apps.** Compose text fields
  consume DPAD up/down internally for cursor movement, so on a device with no
  touchscreen a user who arrowed into a field could not leave it. `Fitness` had
  solved this locally in `ui/components/FocusUtils.kt`; that modifier moved to
  `com.future.sharednav.focus.escapeTextFieldFocusTrap` and is now applied in
  `Tasks`, `notes`, `Tools`, `Remote`, `Files`, `Contact`, `Calendar`, `Messages`,
  `Music` and `Terminal`. Four apps (`dialer`, `Navigation`, `Settings`, `Sfarim`)
  each carried a down-only copy of the same hack inline; all four now call the
  shared modifier, which also handles up — so it is possible to get back *to* the
  search field from the results, not only away from it. Applied at the text field
  rather than at the screen root wherever the screen has its own arrow-key
  handling (`Calendar`'s month grid, `Contact`'s list), so nothing is intercepted
  in the capture phase that a screen was already handling.
- **`targetSdk` was 37 on 25 apps and 31 on `FutureUI` and `Settings`** — two
  different system behaviors on the same Android 12 device. All 28 are now on
  `targetSdk = 31` (`compileSdk` stays 37), matching the hardware and what
  `README.md` and `DEVICE_SETUP.md` already describe. Raising the whole suite to
  37 instead would mean opting every app into edge-to-edge, foreground-service
  and broadcast behaviors that have never been tested on this ROM.

#### Reliability and security

- **The lock-screen PIN was `SHA-256(salt + pin)` in a plain preferences file,
  with no attempt limiting and a `==` comparison.** Four digits is 10,000
  possibilities and a single hash round breaks offline instantly. New `PinStore`
  signs the PIN with an HMAC key generated in the Android Keystore and marked
  non-exportable, so the file alone is useless without the device's hardware;
  comparison is `MessageDigest.isEqual`; five failures start a lockout that
  doubles from 30s to a 5-minute ceiling, surfaced on the lock screen as a
  countdown rather than a silently rejected correct code. Existing PINs keep
  working and are upgraded to the new scheme on the next successful unlock.
- **Two root-shell implementations, one of which always reported success.**
  `FutureUI/ControlManager.executeRoot` wrote to a long-lived pipe and returned
  `true` unconditionally — no wait, no exit code, and `stdout`/`stderr` never
  read, so the pipe could fill and block the process; every toggle showed "on"
  even when the command failed. `Settings/SystemInteractor` returned a real
  success flag but its fallback ran `Runtime.exec(cmd)` with no shell, splitting
  the command on spaces. Both now call one shared `com.future.sharednav.root.RootShell`,
  which drains both pipes on parallel threads (the deadlock `Terminal/ShellSession`
  already avoided), enforces a timeout, returns a real exit code, and falls back
  through `sh -c` so quoting and pipes survive. `ControlManager`'s toggles moved
  onto its IO scope since the call now blocks, and the accessibility services use
  a new non-blocking `runRootCommandAsync`.
- **A failed dictionary copy took down the whole IME.** `HebrewDictionaryDb`'s
  345MB `assets` copy ran in a bare `Thread` with no `try/catch`, so a full disk
  or a corrupt asset killed the input method process — on a device with no
  touchscreen, that is the loss of all text input. The copy now writes to a temp
  file and renames only on completion (an interrupted copy no longer leaves a
  file that looks valid and fails forever after), and the caller catches, logs,
  and shows a message in the candidate row while prediction falls back to the
  small built-in dictionary.
- **The font-size slider in `Settings` affected only the settings screen.**
  `FutureType` existed in the shared module but no shared component used it —
  `ScreenTopBar` hardcoded `20.sp`, `EmptyState` `17.sp`, `ConfirmDialog` `15.sp`.
  The multiplier now lives in `ThemeProvider` alongside the rest of the theme,
  `ThemeClient` reads and writes it, and the shared components resolve it through
  `rememberFutureType()`; `ScreenScaffold` provides it once per screen so nested
  components do not each query the provider. Old `FutureUI` builds that do not
  return the column degrade to 1.0 rather than throwing.

#### Consistency and hardening

- **Three `ContentProvider`s were `exported` with no permission.** `ThemeProvider`,
  `SystemUiSettingsProvider` and `KeyboardSettingsProvider` let any installed APK
  change the system theme, the status-bar configuration and the prediction toggle.
  `FutureUI` and `Keyboard` now each declare a `signature`-level permission and
  guard their own providers with it; all 28 manifests request both.
- **There was no release build path.** All 28 apps disabled R8, no
  `proguard-rules.pro` existed anywhere, and no app had a `signingConfig` — there
  was no way to produce a shrunk, signed APK for a device whose storage is already
  under pressure. R8 and resource shrinking are now on for `release`, each app has
  a `proguard-rules.pro` (crash-report line numbers, manifest-instantiated
  components, Room, Compose), and signing reads `keystore.properties` from the
  repo root (gitignored) or CI environment, falling back to an unsigned build
  rather than a failed one. **Release builds have not been run on the device and
  the minified output is unverified beyond assembling.**
- **`keypadListNav(horizontal = true)` mapped the arrows backwards for RTL.** It
  bound right to "next", but the whole system forces `LayoutDirection.Rtl`, where
  the next item is to the left. There is still no caller, which is exactly why it
  was worth fixing now.
- **Holding an arrow key made list scrolling stall.** `rememberFocusListState` ran
  `animateScrollToItem` on every index change, and Android's key repeat cancelled
  each animation to start another. A single press still animates; a repeat within
  150ms scrolls instantly, so a held key tracks the focus in real time.
- **29 empty `catch` blocks, now 54 across 19 files, all log.** Silent failure is
  the one thing that cannot be diagnosed from the device on a system built on `su`
  and non-public APIs. `SystemUI` was left alone deliberately — it is the parallel
  implementation that is not installed on the test device.
- **`Navigation` re-queried Nominatim for repeated searches.** Its usage policy
  allows one request per second; T9 typing regenerates the same query constantly.
  Added a 50-entry LRU cache and a log on failure where the result was previously
  an empty list with no explanation.

#### Experience

- **`MarqueeText` had zero users.** Wired into `Files`' file names and `Messages`'
  conversation previews, the two places where a 640px row cuts text with no way to
  read the rest.
- **Five delete paths had no confirmation.** `ConfirmDialog` now guards alarm
  deletion in `Clock`, custom workouts in `Fitness`, events in `Calendar` (both the
  options menu and the edit dialog, through one shared confirmation) and messages
  in `Messages`. `notes` already had one.
- **`digitForKey` existed in seven byte-identical copies** (`Calculator`, `Clock`,
  `Contact`, `Fitness`, `Music`, `Sfarim`, `Tools`), plus a private copy in
  `FutureUI`'s lock screen. One shared `com.future.sharednav.nav.digitForKey`, the
  seven files deleted, with a unit test covering both key rows.
- **Touch language on a device with no touchscreen.** "הקישו על +", "הקש כדי
  לשכוח", "לחץ כאן" and five more now name the OK key and the navigation that
  actually exists.
- **The guide covered 15 topics for 28 apps** and described a Contact feature that
  does not exist (jump-to-letter; `Contact` filters by T9 digits). Added tasks,
  bluetooth, navigation, camera, fitness, remote and assistant, and corrected the
  contact instructions.
- **`Music` registered its own `BroadcastReceiver` for the Options key** instead of
  the shared `onOptionsKeyPress`, duplicating the logic in the one place the shared
  constant was meant to centralize.
- **`Sfarim`'s reader font size reset on every book.** It is now persisted.

#### Known gaps from the same review

Not addressed here, and still open: 3,347 hardcoded Hebrew strings versus empty
`strings.xml` files; the 21 apps holding state in `remember` rather than a
`ViewModel`; the four accessibility services' parallel polling loops; the 394MB of
`.idea/` and debug output in git history; and the 127 uncommitted files in the
working tree, 60 of them `ic_launcher*.webp` changes that contradict the explicit
rule in `CLAUDE.md` — that one needs a decision, not a patch.

### Keyboard panel and Settings main screen redesign

Both screens were rebuilt to the designs in `design/keyboard-panel` (the four panel states in `Panel.dc.html`, the measurement and color table in `Tokens.dc.html`). Verified on the `F22 Pro` device, all four panel states and the new Settings sections captured live.

- **`Keyboard`: the IME input view is now a real panel instead of a hint line and a chip row.** `KeyboardService.onCreateInputView` built one `TextView` of status text plus a candidate row, and every mode (punctuation grid, language list, voice) reused that same hint line for a sentence of instructions — the language menu's was "בחירת שפה - חצים למעלה/למטה, מרכז לבחירה, חזור לביטול". The panel now has four built-once states swapped by visibility (`showOnly`), each with a title rail, a content area and a key legend along the bottom: typing shows the language badge, the mode tag, the digit sequence and a `1/9` candidate counter; punctuation shows the selected symbol, a `3/34` counter and the 6-column grid; the language list shows each mode's full name, dictionary scope and short code; voice shows a mic ring, the recognition language and a level meter. The legend replaces the instruction sentences with the keys themselves — the only place the bindings are visible on a device with no on-screen keyboard.
- **`Keyboard`: the selected candidate could be invisible.** The text on a selected item was hardcoded `Color.WHITE` while its background was the system accent, and `ThemeClient`'s accent defaults to `Color.WHITE` — so on a default install the selected word was white on white, and the accent was also unreadable against the light theme's own light panel. New `KeyboardPalette` (unit-tested, pure `Int` math so it runs without a device) derives the ink from the background's WCAG luminance, and falls back to the theme's text color when the accent has less than 1.6:1 contrast against the panel. The four accent colors in the design's contrast table are covered by `KeyboardPaletteTest`.
- **`Keyboard`: releasing `0` now ends voice transcription**, which is what the panel's legend says it does ("שחרר את המקש כדי לסיים"). `onKeyUp` previously only cleared the long-press latch and left the recognizer running until it timed out on its own. It now calls `SpeechRecognizer.stopListening()`, which transcribes what was captured — as opposed to the service's own `stopListening()`, which destroys the recognizer and discards the result. `onRmsChanged`, previously an empty override, drives the level meter.
- **`Keyboard`: `*` and `#` never reached the keyboard at all on the device.** `ControlCenterAccessibilityService` (STAR) and `NotificationCenterAccessibilityService` (POUND) each return `true` for every event on their key — DOWN, UP and repeats — so both keys are consumed system-wide, and their own comment says no short-press action is defined. A long press opens the control center / notification center; a short press did nothing anywhere. The punctuation menu and the language switch were therefore unreachable with real hardware keys, which the new panel legend made obvious by advertising them. Both services now broadcast the short press (`ACTION_STAR_SHORT_PRESS` / `ACTION_POUND_SHORT_PRESS`, added to `FutureUIActions`), exactly as `StatusBarAccessibilityService` already does for the Options key, and `KeyboardService` listens for both. The long presses are untouched. Mirrored into the `SystemUI` copies of both services so the two implementations don't drift. Verified on the device: the broadcast opens and closes the punctuation menu and steps the input mode. Note this explains a class of bug beyond the keyboard — `dialer`, `Calculator`, `Sfarim`, `Tools` and `Navigation` all bind `KEYCODE_STAR`/`KEYCODE_POUND` as key events and are subject to the same interception.
- **`Settings`: rows were drawn as separate filled pills inside a shared card.** Each `SettingItem` painted its own 6%-fill rounded rectangle, so one card holding three rows read as three cards and the dividers between them were lost in the gaps. Rows are now transparent on the card with the divider doing the separating, and the focus state carries the fill plus the ring — matching the design.
- **`Settings`: the main screen is grouped into named sections.** It was six anonymous cards whose grouping was never stated, so "חיבורים" sat alone in one card while "צלילים" and "תצוגה" shared the next. Now: עיקרי (connections, sounds, display), מכשיר (lock screen, battery, storage, performance), שימוש (notifications, screen time), מערכת (general, apps, about). Only the first two names come from the design image; the other two are ours. The three subtitles in the design were also shortened to keep every row one line high — a two-line row is twice as tall and pushes items off a 960px screen.
- **`Settings`: the disclosure chevron pointed the wrong way.** `SettingItem` used `Icons.AutoMirrored.Rounded.KeyboardArrowLeft`, and the auto-mirrored variant flips to point *right* under the app's RTL layout — away from where tapping the row goes. Now the plain `Icons.Rounded.KeyboardArrowLeft`. Affects every settings row in the app.
- **`Settings`: section headers are no longer painted in the accent color.** `SettingHeader` used `theme.primaryColor`, which made the label above a card louder than the items inside it; it is now muted text, as in the design. Affects the sub-screens that already used it as well as the new main-screen sections.
- **`Settings`: "שורת מצב, מסך נעילה ורקע" is now "מסך נעילה ורקע"** on the main screen, in the search catalog and in its own screen title, with "שורת מצב" moved into the subtitle and kept as a search keyword.

### Added
- `Keyboard/README.md` — documents the previously-unlisted `Keyboard` app (system-wide T9 predictive IME) and registers it in the root README's app table.
- This `CHANGELOG.md`.
- **`Keyboard`: hold-0 voice transcription.** `KeyboardService.onKeyDown` now treats a long-press on `0` (the same `repeatCount` threshold already used for `*`'s long-press language toggle) as a trigger to start `android.speech.SpeechRecognizer` in the IME's current language (Hebrew/English) and commit the recognized text at the cursor; the candidate bar shows a listening indicator while active. Since an `InputMethodService` cannot request runtime permissions itself, `Keyboard/MainActivity`'s setup screen now also offers a button to grant `RECORD_AUDIO`; holding `0` before that's granted (or on a device with no speech-recognition service) shows an inline message in the candidate bar instead of crashing.
- **`FutureUI`: a small green phone icon in the status bar** while `TelecomManager.isInCall()` is true (polled on the same ~15s loop as the other indicators) — previously there was no way to tell a call was still running once you'd left `dialer`'s own screens for another app. Requires the newly-added `READ_PHONE_STATE` permission; degrades silently (icon just doesn't show) if it's ever missing.
- **`Keyboard`: a visible "prediction button."** The single plain `TextView` candidate strip is now a themed (light/dark, via a new `Keyboard/theme/ThemeClient.kt` mirroring `dialer`'s) row of candidate chips with the active suggestion highlighted, plus a `▸ *` hint chip making the existing-but-undiscoverable short-press-`*`-to-cycle gesture visible for the first time. `T9Engine`'s built-in dictionaries grew from ~60 to ~250 words per language, and a new per-language word-frequency map (persisted in the existing `t9_keyboard_prefs`, bumped on every dictionary-word commit) now biases candidate ordering toward words the user actually types, so predictions improve with use instead of being fixed at install time.
- **Extracted the duplicated keypad-nav/T9 stack into a shared module, `SharedKeypadNav/sharedkeypadnav/`** (an `com.android.library` Gradle module, package `com.future.sharednav`, living as a sibling top-level folder — wired into each consumer via cross-directory `include(":sharedkeypadnav")` + a `projectDir` override in that app's own `settings.gradle.kts`; each app remains a fully independent, individually-buildable Gradle/Android Studio project, just with one extra module dependency, no `rootProject.name` changes, no multi-project merge):
  - `T9DigitMap` — the single canonical Hebrew+English T9 digit map, now used by `dialer`'s and `Music`'s `T9Search.kt` and `Keyboard`'s `T9Engine.kt` instead of three hand-rolled copies. Fixed a real drift bug in the process: `Music`'s own Hebrew T9 map was missing the final-form letters (ךםןףץ) on key 9 that `Keyboard`'s copy already had correctly — Hebrew T9 search in Music was silently incomplete for any word ending in a final letter.
  - `FocusableItem` and `ScreenTopBar` — unified into the shared module with primitive `Color`/`Dp`/`Boolean` parameters instead of any app's own `FutureTheme` type, preserving each app's exact prior visual behavior (border width, corner radius, scale-vs-no-scale focus animation, background alpha) as explicit parameter values. `dialer` (which only ever used `MaterialTheme` directly, no custom theme type) was fully migrated to call the shared composables directly — its own `FocusableItem.kt` deleted, all 6 call sites updated. `Music` and `Sfarim` each keep a small app-local wrapper file (`FocusableItem(theme: FutureTheme, ...)`, `ScreenTopBar(theme: FutureTheme, ...)`) that adapts their own theme's colors onto the shared components' parameters, so none of their existing screen-level call sites needed to change while still removing 100% of the duplicated implementation logic.
  - By the end of that migration, 16 of the (then-23) apps depended on `:sharedkeypadnav` — not the 4 (`dialer`, `Music`, `Sfarim`, `Keyboard`) an earlier draft of this entry named; the migration continued past what was recorded here at the time. See the "system-wide design unification" entry below for where that number stands now.
- **Sfarim's `sefaria.db` rebuilt from scratch** (~1.55GB, 6,211 books / ~1.75M segments / 1,258 categories) via `Sfarim/tools/build_library.py` (Sefaria API + Sefaria-Export GCS bucket) + `add_root_category.py` + `add_fulltext_search.py`. The old split/reassemble plan (`reassemble_sefaria_db.sh`) is superseded — see `Sfarim/README.md` for the rebuild command. Integrity-checked (`PRAGMA integrity_check` = ok); one book (`Penei Moshe on Jerusalem Talmud Sanhedrin`) failed on the first pass due to a network error and succeeded on retry (the script is resumable/idempotent by design).

### Fixed
- **CI never built 5 of the 28 apps, so a break in any of them could land on `main` with every job green.** `.github/workflows/build.yml`'s `build-app` matrix carried a hardcoded 23-name list; `Bluetooth`, `Flashlight`, `Frixa`, `SystemUI` and `Tasks` were missing from it. This is the third instance of the same hardcoded-app-list drift found in one pass (after `build-all.sh` and `DEVICE_SETUP.md`) and by far the most damaging, since CI is the one place specifically meant to catch regressions. Fixed by generating the matrix at run time: a new `discover-apps` job finds every top-level directory containing a `settings.gradle.kts`, emits the list as JSON, and `build-app` consumes it via `fromJSON(needs.discover-apps.outputs.apps)`, so a newly added app gets a CI job with no workflow edit. The discovery job also fails loudly if it finds zero apps, so a future layout change surfaces as a red build instead of silently shrinking the matrix to nothing. Verified: the `find`/`jq` pipeline emits all 28 app names as a valid JSON array, and the workflow parses as valid YAML.
- **`Settings`: removed an unused `detectDragGestures` import.** Dead code — it was the only mention of the symbol in the file, and nothing in the app uses drag gestures (correctly so, since this is a keypad-only device with no touchscreen). Confirmed `Settings` still compiles after removal.
- **`build-all.sh` silently skipped 3 of the 28 apps.** The script carried a hardcoded 25-name `APPS` array, and while the repo grew to 28 standalone Gradle projects, `Flashlight`, `Frixa` and `SystemUI` were never added to it — so "builds all apps" quietly meant 25, with no error and no missing-folder warning (the script's existing `-d` guard only fires for a *listed* app whose folder is gone, which is the opposite failure). This is the same drift the script's own header comment was written to complain about in `DEVICE_SETUP.md` §5/§6. Fixed by deriving the list from the filesystem instead: every top-level directory containing a `settings.gradle.kts` is a standalone Gradle project and is therefore an app, so a newly added app is picked up automatically and the list cannot go stale again. `SharedKeypadNav` is correctly excluded by that criterion — it is a `com.android.library` module with no `settings.gradle.kts` of its own.
- **`build-all.sh --install` would fail only after every build had finished.** `adb` is not on `PATH` in Git Bash on Windows (the usual shell for this repo), so the first `adb install -r` failed, and it failed once per app rather than up front. The script now resolves `adb` once before the build loop — via `ANDROID_HOME`, `ANDROID_SDK_ROOT`, and the default SDK locations for Windows, macOS and Linux — and exits immediately with an actionable message if `--install` was requested and no `adb` can be found.
- **The root `README.md` app table was missing `Flashlight`, `Frixa` and `SystemUI`**, and still said `SharedKeypadNav` is depended on by "all 25" apps. Verified by grep that all 28 apps do depend on it; the table now lists all 28 and the count is corrected.
- **`README.md` did not record that `FutureUI` and `SystemUI` are two implementations of the same role.** Both declare the same six services (`StatusBarAccessibilityService`, `LockScreenAccessibilityService`, `NotificationCenterAccessibilityService`, `ControlCenterAccessibilityService`, `MediaControlService`, `HeadsUpNotificationService`) under different application ids — `com.future.futureui` and `com.android.sistemui`, the latter spelled "sistemui" because `com.android.systemui` is a reserved system package that cannot be installed. Enabling both sets of `AccessibilityService`s would put two overlay stacks in competition for the same key events, and since the status bar service swallows `KEYCODE_MENU`/`KEYCODE_SETTINGS` system-wide, a duplicate would break the Options key everywhere. Confirmed against the `F22 Pro` test device: only `com.future.futureui` is installed and only its four overlay services are in `enabled_accessibility_services`. Documented as a note in the README; **which of the two is meant to win long-term is still not recorded anywhere in this repo.**
- **`DEVICE_SETUP.md` said "23 apps" in four places** (the JDK requirement in §2, the `SharedKeypadNav` warning in §5, and the `build-all.sh` description and its code comment) — now 28, matching reality. Its Java 21 list was also incomplete: it named `Fitness`, `Music`, `Navigation` and `notes`, but `Tasks` also sets `sourceCompatibility`/`jvmTarget` to 21, so a JDK-17-only machine would fail on `Tasks` without the doc explaining why. Verified by reading `jvmTarget`/`sourceCompatibility` out of all 28 apps' `build.gradle.kts`: those 5 are on Java 21, the other 23 on Java 11.
- **Verified that all 28 apps build end to end** — `./gradlew assembleDebug` per app, run for real, one app at a time, each confirmed to have produced an `app/build/outputs/apk/debug/app-debug.apk`. This covers resource merging, manifest merging, dexing and packaging, not just Kotlin compilation, so it is the real check that `compileDebugKotlin` alone would not have given. All 5 apps that have real unit tests (`Clock`, `dialer`, `Fitness`, `Keyboard`, plus `:sharedkeypadnav` via `Terminal`) also pass `testDebugUnitTest`. No app is broken; the stale build list, the stale CI matrix and the stale docs above were the actual defects.
- **`dialer`: incoming calls were completely invisible unless the app was already open.** `CallService.onCallAdded`/`onStateChanged` only ever updated in-memory `StateFlow`s — nothing launched an `Activity`, turned the screen on, or asked `FutureUI`'s custom lock-screen overlay to step aside. Fixed by: `CallService` now starts `MainActivity` (`FLAG_ACTIVITY_NEW_TASK`) the moment a call reaches `STATE_RINGING`; `MainActivity.onCreate` calls `setShowWhenLocked(true)`/`setTurnScreenOn(true)` so it can actually appear over a locked/asleep screen; and `CallService` broadcasts new `com.future.futureui.ACTION_CALL_RINGING`/`ACTION_CALL_ENDED` actions (added to `FutureUIActions`) that `FutureUI`'s `LockScreenAccessibilityService` now listens for, hiding its own overlay (and skipping its next `ACTION_SCREEN_ON`-triggered show) while a call is ringing — otherwise that overlay, being the topmost focusable window, would keep grabbing key input away from the in-call screen underneath it even after `dialer`'s side was fixed. All broadcasts are best-effort/try-caught since `FutureUI` isn't guaranteed to be installed in every build.
- **`dialer`: the in-call "keypad" toggle showed a passive digit readout with nothing to actually press.** `InCallScreen` now renders a real 3x4 DTMF grid (0-9, `*`, `#`) of focusable keys above the readout, wired to the existing `onDtmfDigitPressed`/`onDtmfDigitReleased`.
- **`dialer`: a failed call recording looked identical to a successful one.** `InCallViewModel.toggleRecording` now surfaces `CallService.startRecording`'s failure return value as a `Toast` instead of discarding it silently.
- **`FutureUI`: the heads-up notification banner ignored theme entirely**, hardcoding `Color.White`/`Color.Black`/`Color.DarkGray`. Now reads `MaterialTheme.colorScheme` (already available — the screen was already wrapped in `FutureUITheme{}`), so it follows system dark mode instead of always rendering as light glass. Note: `FutureUITheme` itself still isn't wired to the cross-app `shared_theme_prefs`/`ThemeProvider` toggle (only to `isSystemInDarkTheme()`/Material You) — that remains a separate, larger change.
- **`Keyboard`: backspace could silently do nothing once a word was already committed** (cursor past any composing text) — `KEYCODE_DEL` now explicitly falls back to `currentInputConnection.deleteSurroundingText(1, 0)` in that case instead of relying on an unverified default.
- **`FutureLauncher`: double-click on the physical Options key never entered edit mode.** Root cause: `FutureUI`'s `StatusBarAccessibilityService` swallows `KEYCODE_MENU`/`KEYCODE_SETTINGS` system-wide and only ever re-broadcasts a short-press event (`com.future.futureui.ACTION_OPTIONS_SHORT_PRESS`) — the raw key event never reaches any foreground app (this is documented in `Music`'s equivalent code, which already listens for the broadcast correctly). `FutureLauncher/MainActivity.kt` was instead listening for the raw `KEYCODE_MENU` via Compose `onKeyEvent`, which could never fire. Replaced with a `BroadcastReceiver` for `ACTION_OPTIONS_SHORT_PRESS`, mirroring `Music/MusicNavHost.kt`'s pattern; the existing double-click/single-click timing logic (350ms window) is preserved, now driven by broadcast arrivals instead of raw key up/down events.

### System-wide design + infrastructure unification, Clock alarm engine rewrite
Large cross-app pass, verified with real `./gradlew compileDebugKotlin`/`assembleDebug` builds per app (not just code review) and, for the alarm work, a live device (`F22 Pro`).

- **Unified `FutureTheme`/`ThemeClient` into `SharedKeypadNav`.** 17 hand-copied, independently-drifting `FutureTheme.kt` files and 22 hand-copied `ThemeClient.kt` files (three different feature levels: full read/write, read-only, and a trimmed read-only variant) are now one canonical copy each in `com.future.sharednav.theme`, with the app-specific extensions (Calculator's button colors, Terminal's input/output-bar colors, Contact's favorite-star color) exposed as extension properties instead of being duplicated per app. Also added, alongside the theme: `FutureDimens`/`FutureType` (spacing and the font-size-multiplier-aware type scale that previously only existed inside `Settings/ThemeConfig`, so the Settings font-size slider now has somewhere else to apply to), `FutureScreen` (the 640×960 constant that previously existed only as prose in four separate comments), `FocusListState`/`KeypadLazyColumn`/`keypadListNav`/`numericShortcuts` (D-pad list-navigation primitives — see below), `ScreenScaffold`/`EmptyState`/`ConfirmDialog`/`MarqueeText`, and the cross-app broadcast-action constants (`FutureUIActions`, moved out of `FutureUI` with a backward-compatible alias left behind). All new shared code has unit tests (`T9DigitMapTest`, `FocusListStateTest`) — previously the module had none.
- **All 23 apps now depend on `:sharedkeypadnav`** (up from 16) — the 7 that didn't (`Assistant`, `Calculator`, `Camera`, `Clock`, `notes`, `Remote`, `Settings`) are wired in the same way as the others. Wiring in a `com.android.library` module alongside a `com.android.application` module in the same build requires declaring **both** plugins in the root `build.gradle.kts` (`alias(libs.plugins.android.library) apply false`) — omitting it produces an opaque "plugin already on the classpath with an unknown version" failure at the shared module, not at the app that's missing the declaration. All 7 needed this plus a missing `android-library` catalog alias added to their `libs.versions.toml`.
- **`notes` needed a real compatibility fix, not just wiring.** It's the one app that sets `android.builtInKotlin=false` (a workaround for a KSP/Room conflict) — since that Gradle property is global to the whole build tree including cross-directory included modules, it silently left `:sharedkeypadnav` with no Kotlin compilation task at all when built from `notes` (no `compileDebugKotlin` task registered → `Unresolved reference` on every shared symbol). Fixed in the shared module's own `build.gradle.kts`: conditionally `apply(plugin = "org.jetbrains.kotlin.android")` only when that property is `"false"`, plus an explicit `jvmTarget = 11` via `tasks.withType<KotlinCompile>` (the classic plugin's default `jvmTarget` otherwise follows the *consuming* app — 21 for `notes` — instead of the shared module's own `compileOptions`, breaking the other 21 apps' assumption of Java 11 there). This is exactly the class of cross-consumer compatibility gap the previous entry in this file flagged as unverified for `dialer`/`Keyboard`; here it was real, for a different app, and is now fixed and confirmed by a passing build.
- **Deleted the Android Studio default `Color.kt`/`Type.kt`/`Theme.kt` trio in `Calendar`, `Contact`, `Files`, `Gallery`, `Terminal`, `Tools`** after confirming (by grep, not assumption) that none of them ever actually invoke their own generated `XxxTheme{}` wrapper — all six apps theme exclusively through `FutureTheme`/`ThemeClient`. The same-looking trio in `FutureUI`, `Settings`, `dialer`, `FutureLauncher`, `Messages`, `Navigation`, and `notes` is genuinely used (confirmed by the same check) and was left alone.
- **`notes`: deleted `ui/components/FocusUtils.kt`**, a file whose own doc comment said it duplicated the shared `FocusableItem`. Its `Modifier.dpadFocusBorder(isFocused, shape)` is a `Modifier`-extension, not a content-wrapping composable like `FocusableItem` — the two aren't drop-in replacements for `notes`'s 9 call sites (`OutlinedTextField`, `Card`, `FloatingActionButton`, `IconButton`, each already using `onFocusChanged` + a local `isFocused` var), so rather than force a riskier rewrite of `EditorScreen`/`ListScreen`, the same `Modifier` extension moved into the shared module (`com.future.sharednav.focus.dpadFocusBorder`) verbatim — a pure import swap at every call site.
- **`Clock`: the alarm clock did not actually work.** `AlarmLogic.scheduleAlarm` never read `Alarm.days`, so every alarm — including ones a future UI might mark as recurring — was scheduled as a one-shot for the next occurrence of its time and, on top of that, `AlarmReceiver` never rescheduled anything after firing, so even that one-shot never repeated. Separately, the receiver was also registered for `BOOT_COMPLETED` but never checked `intent.action`, so every device reboot made the phone vibrate and show a "the alarm is ringing" toast for no reason, while real alarms were *not* rescheduled after that same reboot (`AlarmManager` doesn't persist alarms across reboots on its own). Fixed:
  - `AlarmLogic.nextTriggerMillis` now honors `days` (weekly recurrence, computed against the real device calendar/timezone) with `days.isEmpty()` meaning one-shot, matching the field's original intent.
  - `AlarmReceiver` branches on `intent.action`: `ACTION_BOOT_COMPLETED` reschedules every enabled alarm from storage; a new explicit `com.future.clock.ACTION_ALARM_FIRED` (set on the `PendingIntent`, not inferred) handles an alarm actually firing.
  - Firing reschedules just that one alarm to its next occurrence (recurring) or disables it (one-shot, so it doesn't silently vanish from the list without explanation) — not a full re-scan/re-schedule of every alarm on every fire.
  - `AlarmManager.canScheduleExactAlarms()` is checked before `setExactAndAllowWhileIdle`, falling back to inexact scheduling instead of crashing with `SecurityException` if the user has revoked the permission (revocable at any time on API 31+).
  - A new `AlarmRingActivity` (`showWhenLocked`/`turnScreenOn`, keypad-only: OK dismisses, any other key snoozes 5 minutes via a second, independent `PendingIntent`) replaces the previous `Toast`-only "ringing" experience, which had no sound, no way to actually dismiss it, and no snooze.
  - `AlarmScreen`'s time editor gained a 7-day repeat picker (`א`-`ש`) — previously `days` had no UI path to ever become non-empty, so recurrence was unreachable regardless of the scheduling logic.
  - Safe JSON parsing (`getAlarms` no longer throws on a corrupted `alarms_prefs` entry) and `Calendar.MILLISECOND` is now zeroed alongside `SECOND` when computing trigger times.
  - Verified on a physical device: a two-day recurring alarm (Thu+Sat) scheduled from a Friday correctly resolved to the nearer Saturday (`dumpsys alarm` `origWhen`), `exactAllowReason=permission` confirms the exact-alarm path, and re-firing the same alarm id repeatedly updates its single `PendingIntent` in place rather than accumulating duplicates.
- Root README and `DEVICE_SETUP.md` updated to match the state above: the app table now lists `Calculator`, `Clock`, and `Fitness` (previously present in the repo but missing from the table); `DEVICE_SETUP.md`'s build/install loops now cover all 23 apps instead of 19; its JDK requirement now mentions the 4 apps needing Java 21; its `SharedKeypadNav` dependency warning now says "all 23 apps," not "`dialer`, `Music`, `Sfarim`, `Keyboard`"; and it now points at `hardware/openscad/qin_f22_pro_case_keyboard.scad` instead of saying no device model is documented.

### Known issues / open work
- **`FutureUI`, `Settings` and `SystemUI` sit at `targetSdk = 31` while the other 25 apps are at 37, and nothing records whether that is deliberate.** `compileSdk = 37` and `minSdk = 31` are uniform across all 28 apps, so `targetSdk` is the only axis that diverges — and it diverges on exactly the three apps that do the most privileged work (accessibility overlays, system-settings writes, root operations). That is consistent with a deliberate choice to stay below the API 33/34 behavior changes those apps would be subject to: the runtime notification permission, restricted context-registered receivers, mandatory foreground-service types, and restricted implicit intents. It is equally consistent with the three simply having been missed by the "align build config" pass. There is no comment in any of the three `build.gradle.kts` files either way. **Left unchanged deliberately** — bumping the system shell's `targetSdk` on a guess could break the overlays that the whole OS depends on, and the test device is API 31 so the higher target buys nothing today. Needs a decision, and once made, a comment in those three files so the next config-alignment pass does not silently "fix" it.
- **Two packages are installed on the `F22 Pro` test device with no corresponding folder in this repo: `com.future.gotitdone` and `com.future.mikdash`.** Neither appears in `enabled_accessibility_services`, so they are inert leftovers rather than active components, but they most likely still occupy launcher entries. They look like apps that were renamed or dropped during the repo consolidation (`gotitdone` plausibly predates `Tasks`). Not uninstalled — that is a device-state change, and it is worth confirming they hold no data worth keeping first.
- **Test coverage is still thin — 8 real test files across 4 of 28 apps.** `Fitness` (`HeartRateMonitorTest`, `WorkoutTemplateMappingTest`, `WorkoutStoreCalculationsTest`), `Keyboard` (`T9EngineTest`), `Clock` (`AlarmLogicTest`) and `dialer` (`T9SearchTest`), plus the shared module's `FocusListStateTest` and `T9DigitMapTest`. The other 24 apps still ship only the Android Studio default `ExampleUnitTest`/`ExampleInstrumentedTest` boilerplate. CI now exists (`.github/workflows/build.yml`) and runs `testDebugUnitTest` on every app, so those 24 apps' CI test steps pass without asserting anything real.
- **The 28 debug APKs total about 2.0GB installed**, on a feature phone. Four apps dominate: `Assistant` (189MB, the native speech/TTS libraries), `Keyboard` (173MB, the bundled dictionaries), `Tools` (129MB) and `Navigation` (117MB); the other 24 sit near a ~60MB floor, which is itself high for apps this small and points at unstripped native ABIs and the un-minified Compose runtime being packaged whole. Release builds would be smaller, but with R8 off everywhere (next item) that gap is currently unrealised, and no app sets `abiFilters` or an ABI split.
- **R8/minify is off in all 28 apps' release builds**, and there is no `proguard-rules.pro` anywhere in the repo. Note the mechanism: `isMinifyEnabled` is not set to `false` in any app, it is absent entirely, so all 28 rely on the AGP default. Turning it on would need real keep rules per app — reflection-driven code (Room entities, `AccessibilityService` subclasses named in XML, the `KeyboardService` IME) is exactly what R8 strips without them.
- `dialer`'s and `Terminal`'s theme choices (a Material3 alpha-based `surface` tonal system in `dialer`, a green `accentColor` default in `Terminal`) look like coherent, self-consistent design decisions on inspection, not drift — left as-is rather than force-aligned to the majority's flat colors, per this project's "don't invent new designs" rule.

## History (reconstructed from existing docs)

- **Settings** — most recent significant work was a "V7 Full Activation" effort (root-permission auto-grant, real-time sync of toggles to system state), documented in `Settings/implementation_plan.artifact.md`, `Settings/task.artifact.md`, and `Settings/walkthrough.artifact.md`. All tracked tasks in that effort are complete.
- **Sfarim** — architecture (manual backstack `Route`, `T9Search`, `FocusableItem`, `ScreenTopBar`) was established here first and explicitly used as the template for Music's implementation (see `Sfarim/README.md`).
- **Repo consolidation** — this repo is a fresh consolidation of previously-separate per-app projects; no prior git history was carried over (see root README).
