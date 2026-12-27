# TávAsztal – remote desktop for Android (RDP, VNC, SFTP)

**English** · [Magyar](README.hu.md)

Remote desktop and file manager for Android that connects to Windows and Linux computers. **RDP** (Windows, xrdp, GNOME,
KDE), **VNC** and **SSH/SFTP** are in one app. It connects directly to the computer you enter: there is no cloud relay,
sign-up or telemetry. The user interface is available in English and Hungarian.

**[⬇ Download the APK](https://github.com/huser123/Remote-Desktop-Android/releases/latest)** · Android 10 or later, 64-bit ARM · free
software, GPL-3.0 or later

The main target device is the Xiaomi 11T Pro (Android 13/14, ARM64), but the app installs on any 64-bit ARM phone with
Android 10 or later. The reasons behind the choice of protocols and other decisions are in [`TERV.md`](TERV.md) (in Hungarian).

## Installing on your phone

1. Download `TavAsztal-…-arm64-v8a.apk` from the
   [latest release](https://github.com/huser123/Remote-Desktop-Android/releases/latest) to your phone. You can install it over
   an earlier version; your saved connections are kept.
2. Open it in your **file manager**. The first time, allow the file manager to install unknown apps, go back, and tap
   **Install**. Xiaomi's security check may show a warning because the app does not come from the store.
3. Allow notifications when you connect for the first time. The notification keeps a background connection alive, and you can
   disconnect from it.
4. MIUI/HyperOS tends to stop apps running in the background. If the connection drops when you switch apps, go to
   **Settings → Apps → TávAsztal → Battery saver → No restrictions**.

From a computer, with USB debugging on: `adb install TavAsztal-1.1.1-arm64-v8a.apk` (Xiaomi phones also need “Install via USB”
in the developer options).

## Preparing the remote computer

| Computer | What to turn on | Protocol, port |
| --- | --- | --- |
| Windows Pro, Enterprise, Education, Server | Settings → System → Remote Desktop | RDP, 3389 |
| Windows Home | has no built-in RDP server; install a VNC server (such as TightVNC or UltraVNC) | VNC, 5900 |
| Linux, KDE Plasma 6 | System Settings → Remote Desktop | RDP, 3389 |
| Linux, GNOME | Settings → System → Remote Desktop | RDP, 3389 |
| Linux, separate session | install and start the `xrdp` package | RDP, 3389 |
| Linux, VNC | TigerVNC, x11vnc or wayvnc, preferably with TLS | VNC, 5900+ |
| Files from any of these | OpenSSH server (an optional feature on Windows) | SSH, 22 |

**Do not expose remote desktop or VNC directly to the internet.** From outside your home network, connect through a VPN
(WireGuard, Tailscale) or an SSH tunnel; the app supports the latter.

## Using the app

### Adding a connection

**New connection** → protocol, computer name or IP address, user → **Test connection** (tells you whether the computer answers
on that port and what protection it offers) → **Save**. You can leave the password empty; the app then asks for it when
connecting.

Domain user: `DOMAIN\name`. Microsoft account: the e-mail address.

On the first connection the app shows the fingerprint of the computer's certificate or SSH key, and remembers it once you
accept it. If something else answers at the same address later, you get a red warning.

### Gestures

| Gesture | Trackpad mode (default) | Direct touch mode |
| --- | --- | --- |
| Tap | left click at the pointer | left click under your finger |
| Double tap | double click | double click |
| Drag with one finger | moves the pointer | moves the zoomed image |
| Long press, release | right click | right click |
| Long press, drag | drag | drag |
| Tap, then drag at once | drag | – |
| Two-finger tap | right click | right click |
| Two-finger drag | scroll | scroll |
| Pinch | zoom | zoom |
| Three-finger tap | middle button | middle button |
| Three fingers up / down | show / hide keyboard | show / hide keyboard |

### Toolbar

The small tab at the top opens it: keyboard, special keys (Esc, Tab, Ctrl, Alt, Win, arrows, F1–F12 and more),
trackpad/direct touch switch, full view, monitors, more actions, disconnect. Tap a modifier key once to hold it until the next
keystroke, twice to lock it. More actions include shortcuts (such as Ctrl+Alt+Del), typing the clipboard, and the connection
details. Bluetooth keyboards and mice also work. The phone then handles Caps Lock and Num Lock; the Caps button among the special
keys switches the remote computer's Caps Lock.

The phone's Back button asks before disconnecting. If you only switch to another app, the session stays alive with its
notification.

### Files

- **RDP drive:** the app's shared folder (or, if you ask for it, the phone's whole storage) appears on the remote computer as
  “Phone”. The folder is also available in the app and in the phone's Files app.
- **SFTP:** add an SSH connection and tap it to open a file manager: upload, download (folders too), new folder, rename, delete.
  Sign in with a password or a private key.
- **Sharing from other apps:** on a picture or document choose **Share → TávAsztal**, then the shared folder or an SSH
  connection as the target.

### Other features

- **Language:** Hungarian if the system language is Hungarian, English otherwise. You can also choose under
  Settings → Language; the app remembers it.
- **Clipboard:** text and images in both directions over RDP, text over VNC. Text that a password manager marks as sensitive is
  not sent automatically; use “Type the clipboard” for that.
- **Sound and microphone:** for RDP, in the connection settings.
- **Multiple monitors:** for RDP, 2–4 virtual monitors side by side; jump between them from the toolbar.
- **Printer:** when turned on, a printer called “TavAsztal” appears on the remote computer; printouts arrive on the phone as PDF.
- **Wake up (Wake-on-LAN):** enter the computer's MAC address. The packet only arrives on the local network (or over a VPN that
  forwards it), and the feature must be enabled on the computer too.
- **SSH tunnel:** choose a saved SSH connection when editing a connection. The computer's address is then seen from the SSH
  computer, so the SSH computer itself is `127.0.0.1`.
- **App lock, blocking screenshots, export/import:** in Settings. The export contains no passwords or keys.

### If something does not work

| Symptom | What to do |
| --- | --- |
| “The computer cannot be reached” | Is the server running, does the firewall let it through, and are you on the same network or VPN? |
| Broken or stuttering image | In the connection settings turn off hardware decoding, then H.264 if needed; or choose the **Slow network** quality. |
| Everything is too small | Display → Scale, for example 200%. |
| xrdp shows a black screen | The same user is also signed in at the computer; sign them out, or use KRdp or GNOME. |
| Symbols appear instead of digits, or letters open menus | A modifier (Shift, Ctrl, Alt, AltGr or Win) is stuck on the remote computer. The app releases it before typing. If someone is really holding the key down at the remote computer, it can only be released there. |
| Only upper and lower case are swapped | Caps Lock is on at the remote computer. Tap **Caps** in the row of special keys. |
| An emoji is not typed and the app shows a message | With KRdp and xrdp, emojis go through the remote clipboard, so the clipboard must be on in the connection settings. |
| An old Windows refuses the connection | Security and performance → Encryption: TLS only. |

## Versions

The first public release is **1.1.1**. See [`CHANGELOG.md`](CHANGELOG.md) for the changes and
[Releases](https://github.com/huser123/Remote-Desktop-Android/releases) for the packages.

Version numbers have three parts: major change that is incompatible with earlier versions; new feature; bug fix. Every release has
a git tag such as `V1.1.1`, so the exact source of each package can be found.

## What works and what does not

Tested on an Android 14 emulator with real servers running locally: KRdp and KWin 6.8.2, xrdp 0.10.6, FreeRDP shadow (NLA),
TigerVNC Xvnc 1.16.2, OpenSSH. For 1.1.1, the keyboard, clipboard, reconnection, rotation, SFTP upload, app lock and updating were
tested again with the release build (shrunk with R8); the other tests were done with 1.0.0.

**Works, tested**

- RDP: NLA and TLS sign-in, certificate prompt, H.264 (software decoding), mouse, scrolling, keys, two virtual monitors, resizing
  when the phone is rotated (also while connecting), drive redirection in both directions, clipboard (text and images) in both
  directions, sound and microphone, connecting through an SSH tunnel, reconnecting after a dropped connection (with a tunnel too,
  whether SSH or only the RDP leg drops).
- Stuck modifiers: with Alt, AltGr and Win stuck on the remote computer, text typed with 1.1.0 was garbled or did not arrive; with
  1.1.1 it is correct on KRdp and TigerVNC, without opening a menu or the Start menu. On xrdp, releasing Shift, Ctrl, Alt, Win and
  AltGr was measured from a separate client.
- Pause arrives on KRdp, xrdp and VNC. Ctrl+Z, Ctrl+Y, Ctrl+A and Ctrl+X are in the right place with a Hungarian layout too.
- Emojis: on KRdp (in a text field and in Konsole), xrdp and VNC; combined emojis and flags, in the right order even when typing
  fast, and the original clipboard is restored afterwards.
- Language: with English, Hungarian and German system languages, with manual selection and after a restart; saved connections and
  the password survive an update (from both 1.0.0 and 1.1.0).
- VNC: unencrypted (with a warning) and TLS connections, password, mouse, keyboard, resizing the remote screen, reconnecting,
  warning about a changed or missing certificate.
- SFTP: sign-in with a password and with a passphrase-protected key, listing, download and upload, downloading folders, handling
  name conflicts, new folder, rename, delete, upload from another app's Share menu, also after the app is closed.
- Connections: adding, editing, testing, export and import; encrypted password storage; app lock; background session with a
  notification.

**Limits proven to be outside the app**

- **KRdp and emojis:** the server converts Unicode events one 16-bit unit at a time (`InputHandler::unicodeKeyboardEvent`), so
  characters sent as a pair become two broken ones. The app sends them correctly: a separate FreeRDP client that sends only these two
  events gives the same result. The app works around it through the clipboard; if the clipboard is off for the connection, the
  character cannot be sent, and the app says so.
- **Clipboard after pasting:** the app puts back the text or image. If the remote clipboard held formatted text, only the plain text
  remains. In terminals where Shift+Insert pastes the selection instead of the clipboard (such as xterm), the emoji does not appear.
- **Caps Lock on the remote computer:** KRdp does not report its state and also swaps the case of characters because of it, so the
  app cannot notice it by itself. The **Caps** button turns it off.
- **PrtSc on KDE:** the key arrives, but Plasma uses it itself and opens its screenshot tool.
- **Faint coloured edge on xrdp:** without H.264, xrdp's RemoteFX encoder leaves it on the right and bottom edges of the image; the
  FreeRDP desktop client shows the same.

**Left out**

- USB, serial and smart card redirection: not realistic on a phone without root, or there is no device for it.
- Copying files through the clipboard: use the “Phone” drive or SFTP instead.
- VNC sound and VNC file transfer: there is no common standard; use SFTP for files.
- SPICE and RustDesk-like protocols: the reasons are in [`TERV.md`](TERV.md) (in Hungarian).
- Access through a cloud: left out on purpose.

**Could not be tested**

No bugs are known in these, but they are not verified either, for lack of a device or server:

- Version 1.1.1 on a real phone: 1.0.0 has run and connected on a Xiaomi 11T Pro. There is no data on real-world speed, battery use
  or how HyperOS treats the app in the background.
- Real Windows and GNOME servers. Handling of Pause and the modifiers there is based on the protocol specification and on GNOME's
  source code.
- Bluetooth keyboard and mouse (the keyboard was tested with the emulator's hardware keyboard), and a real touchscreen (multi-finger
  gestures were tested with simulated touches).
- Hardware H.264 decoding on a Snapdragon decoder: it gives a good image with the emulator's decoder, but is off by default.
- Printing from start to finish: the app offers the printer, and Android's print dialog opens for an incoming PDF, but the xrdp used
  for testing does not support printing.
- Some fixes in 1.1.1 that were only checked in the code or with unit tests: IPv6 addresses, full storage, printers of two
  simultaneous sessions, microphone in the background, dead keys on an external keyboard.
- Remote Desktop Gateway, running a single remote program, load balancer: they can be configured, and FreeRDP supports them.
- Wake-on-LAN with a real computer: the packet is sent and its content is correct (checked by capturing it).

## Building from source

You need Linux, a JDK (the release was built with version 25), the Android SDK (platform 37.2, build-tools 37.0.0, NDK 29, CMake), and
`git`, `curl`, `perl`, `make`, `pkg-config`. The scripts use the `.tools/` directory inside the project; if your SDK is elsewhere, set
`ANDROID_HOME`.

```bash
source scripts/env.sh                  # ANDROID_HOME, GRADLE_USER_HOME, PATH
scripts/fetch-sources.sh               # native sources, verified with SHA-256
scripts/build-native.sh arm64-v8a      # FreeRDP, libvncclient, OpenSSL, FFmpeg …
scripts/build-native.sh x86_64         # only for the emulator
./gradlew :app:testDebugUnitTest :app:lintDebug
./gradlew :app:connectedDebugAndroidTest   # language switching, on a connected device or emulator
./gradlew :app:assembleRelease         # app/build/outputs/apk/release/
```

Release signing needs a `keystore.properties` file in the project root (`storeFile`, `storePassword`, `keyAlias`, `keyPassword`).
Without it, the package is signed with the debug key. The keystore and its password are not in the repository; the phone only accepts
updates signed with the same key.

### Making a new release

1. In `app/build.gradle.kts`, increase `versionCode` by one and set `versionName` to the new version. Add an entry at the top of
   `CHANGELOG.md`. Keep `README.md` and `README.hu.md` in step.
2. Run the tests, then `assembleRelease` with the release key. Name the APK `TavAsztal-<version>-arm64-v8a.apk` and run
   `sha256sum TavAsztal-<version>-arm64-v8a.apk > SHA256SUMS` next to it.
3. Commit, tag and upload:

```bash
git tag -a V1.1.2 -m "TávAsztal 1.1.2" && git push origin main V1.1.2
gh release create V1.1.2 --verify-tag --title "TávAsztal 1.1.2" --notes-file <notes.md> <apk> SHA256SUMS
```

### About the git history

Before publication the whole history was checked for passwords, keys, tokens, signing keys, internal addresses and personal data. No
secrets were found. The e-mail address in the commits was replaced with GitHub's “noreply” address, and the name of an internal folder
in `.gitignore` with a generic entry; the rest of the history, including the order and dates of the commits, is unchanged.

## License

GPL-3.0 or later ([`LICENSE`](LICENSE)). The libraries used and their licenses: [`LICENCEK.md`](LICENCEK.md) (in Hungarian).
