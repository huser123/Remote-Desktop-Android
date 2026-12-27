# Changelog

Released packages: [Releases](https://github.com/huser123/Remote-Desktop-Android/releases).

## 1.1.1 (27 December 2026)

**The first public release.** Changes since the 1.1.0 preview:

**Limits of 1.1.0 that are gone**

- **Stuck Alt, AltGr and Win** are now released automatically, like Shift and Ctrl (before typing, after a new connection or
  switching apps, and after a 10-second pause), over both RDP and VNC. Alt pressed alone would jump to the menu bar and Win would open
  the Start menu, so Ctrl is pressed during the release as well: that way neither counts as pressed alone.
- **Pause key over RDP:** the app sent the wrong code. KRdp and Windows/xrdp expect different ones; each now gets its own.
- **Emojis on KRdp:** the app sent them correctly, but KRdp splits characters longer than 16 bits (`a��b` instead of `a😀b`). The app
  now pastes them through the remote clipboard and then restores the original content. On xrdp, characters missing from the session's
  keyboard layout go the same way; they used to disappear without a trace.

**Bugs found and fixed during the review**

- Keyboard: on a Hungarian computer Ctrl+Z became Ctrl+Y over RDP; over VNC, `ő` and `ű` after a capital letter arrived as capitals
  (TigerVNC switched Caps Lock on); on an external keyboard Caps Lock cancelled itself out, the decimal point of the numeric keypad
  deleted, Ctrl+numpad plus was lost, and dead keys did not work.
- Connection: RDP did not reconnect through an SSH tunnel; the new size was lost if the phone was rotated while connecting; taps made
  during reconnection were all played back at once afterwards; IPv6 addresses; slow “Cancel”; endless retries when the VNC server had
  blocked the client after many wrong passwords; the user name entered at the prompt was not saved with the remembered password.
- Security: automatic RDP protection no longer accepts old encryption that does not verify the computer; VNC does not send a password
  to a computer that used to identify itself with a certificate but no longer does; neither keystrokes nor the clipboard reach the
  remote computer from a locked app.
- Files: a running SFTP transfer finishes even if you leave the connection or close the app (you can stop it from the notification);
  after two quick switches the list of the wrong computer could appear; files with the same name overwrote each other; names that are
  too long.
- Crashes: very large remote clipboard or image, duplicate connection in an imported file, full storage.
- Other: locking the app no longer discards unfinished edits; the microphone also works in the background; printouts of simultaneous
  sessions are not mixed up; jump during three-finger gestures.

---

The two versions below were made before the public release and have no downloadable package.

## 1.1.0 (25 December 2026)

- **Fixed: only capital letters arrived, and symbols instead of digits** (reported from a Xiaomi 11T Pro). This is exactly what happens
  when Shift is stuck on the remote computer. KDE's remote desktop (KRdp, KWin) keeps this state across connections, and only a full
  Shift keystroke clears it. The app sends text as characters, without Shift, so the problem did not go away by itself. The new version
  presses and releases Shift and Ctrl before typing: at the first keystroke, after a new connection or switching apps, and after a
  10-second pause, over both RDP and VNC.
- **Fixed:** if you switched to another app while holding a key on an external keyboard, the key stayed pressed on the remote computer.
- **New: English and Hungarian user interface.** It follows the system language and can also be set in Settings.

## 1.0.0 (25 December 2026)

The first finished version.
