# Future Transfer: moving from the old phone

Three programs over one encrypted conversation. Nothing goes through a server, and nothing is deleted from the old phone.

| Folder | What | Runs on |
|---|---|---|
| `protocol/` | pairing, encryption, messages, file checks, Bluetooth and USB formats (pure Kotlin, tested without a phone) | both sides |
| `android/` | the companion app for the old phone (`com.future.transfer`, Android 7 and up) | any Android phone |
| `ios/` | the same for an iPhone (iOS 16 and up) | iPhone |
| [`../Setup/`](../Setup/) | the first setup of Future Phone, and the receiving side. Opened by the launcher on first start, and later from Settings | Future Phone |

The companion apps are not part of the phone: they are three levels deep, so `build.yml` and `release-apks.yml` don't pick them up.

## What moves

Yes = by itself. Hand = the person does a step, described in the setup. No = the old phone gives no way.

| | Android with the app | iPhone | Nokia, Navi C1 |
|---|---|---|---|
| Contacts | Yes | Yes (app or Bluetooth) | Bluetooth; Hand: SIM, or sending contact cards |
| Call history | Yes | Bluetooth | Bluetooth, if the phone shares it |
| Messages | Yes, with pictures | Bluetooth, what the phone shares | Bluetooth, if the phone shares them |
| Calendar | Yes, with repeats and alerts | Yes | No |
| Photos, videos | Yes | Yes (app, or cable) | Cable, if the phone shares files (MTP) |
| Music | Yes | Songs saved on the phone, not Apple Music | Cable, same |
| Documents | Yes | Hand: chosen in the app | Cable, same |
| Display, text size, brightness, screen timeout | Yes | Dark mode, text size, brightness | No |
| Volumes, silent/vibrate, key sounds | Yes | No | No |
| Time zone, 24-hour clock | Yes | Yes | No |
| Ringtone, message and alarm sound | Yes | No | No |
| Wallpaper | Yes (Android 13+: with the all-files permission) | No | No |
| Alarms, Wi-Fi passwords, app data, accounts | No (Android keeps them from other apps) | No | No |

Language and name are chosen in the setup itself.

The setup asks about four kinds of phones: Android, iPhone, Nokia and Navi C1.

## The look

One bright studio for the setup and both apps: one thing on a screen, large Heebo letters, and red only for light and progress. The pictures of the phones are renders of the case model, not photos, and are replaced all together: `phone-transfer/design/src` in the project files holds the scenes and the two scripts (`jobs.py` renders, `app_assets.py` cuts the pictures to size, puts them in the three apps and writes `ui/Art.kt` with their places). Nothing else has to change when the model does.

The setup is drawn in the pixels of the phone's screen (640 by 960) and takes the keys itself (`ui/Stage.kt`): arrows change the answer, the middle key gives it, back returns.

## Ways to connect

- **Wi-Fi:** both phones on one network, or a network the new phone opens for the move (no internet, random name and password, closes at the end).
- **USB-C with the Android app:** the new phone takes the computer's place (Android Open Accessory). Everything moves.
- **USB-C without an app:** MTP, and PTP on an iPhone. Photos, videos, music, documents and exported `.vcf` files.
- **Bluetooth without an app:** the car profiles, PBAP (contacts, calls) and MAP (messages).
- **SIM** and **contact cards** (`.vcf`) that were sent over Bluetooth.

## Safety

- The code on the screen is 80 random bits, new for every move. It is mixed into a one-time P-256 key exchange, so without it nobody can join, listen or stand in the middle. Records are AES-256-GCM with a counter.
- The receiving side accepts only known kinds of files, and checks their content and not only their name. An APK, dex or library is refused, also when it is renamed or glued to the end of a photo (`FileGuard.kt`). The transfer can't be used to bring in apps.
- It only adds. Contacts, calls, messages, events and files that are already on the phone are skipped, so a move that was cut goes on from the same place.

## Tests (GitHub Actions only, `transfer.yml`)

- `:protocol:test`: encryption, wrong code, resume, disguised apps, vCards, OBEX, USB packets.
- Two emulators, `.github/scripts/transfer_e2e.py`: first start, the whole setup with keys, a wrong code, a full move, and a comparison of the databases on both sides.
- iPhone simulator, `.github/scripts/transfer-iphone.sh`: the app against the new phone's own code.

Only real phones can show: the cable (does the phone's USB port act as a host, and what each iPhone allows), Bluetooth with an iPhone, a Nokia and a Navi C1, joining the new phone's network, and scanning the code with a camera.

## Before publishing the companion apps

- **Google Play:** a developer account, an upload key, and declarations for the SMS and call log permissions (exception: device migration) and for all-files access (same).
- **App Store:** a paid Apple developer account, a team set in the Xcode project, and a build signed and uploaded from a Mac or from CI.
- The setup tells people to look for "Future Transfer" in the stores, so both have to be there before phones are sold.
