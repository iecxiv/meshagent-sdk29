# MeshCentral Android Agent (SDK 29)

MeshCentral Android Agent connects an Android device to a
[MeshCentral](https://www.meshcentral.com) server for remote monitoring and
support. It is a native Kotlin application and is separate from the MeshCentral
agents used on Windows, Linux, macOS, and FreeBSD.

This is my unofficial, modified version for unattended remote control on
Android 10 (SDK 29) and Android TV. See [Origin and license](#origin-and-license).

Pair a device by scanning a MeshCentral QR code, opening an `mc://` pairing
link, or entering the link manually. After enrollment, the app maintains an
authenticated connection to the server and can:

- Report device, network, storage, and battery information.
- Share the device screen, and control it once the bundled accessibility
  service is enabled.
- Browse and transfer media and files available to the app.
- Receive server notifications and a limited set of console commands.
- Approve or reject MeshCentral push-based two-factor authentication requests.

Remote desktop uses Android's screen-capture consent dialog, or accessibility
screenshots on Android 11 and later. Enabling the bundled Accessibility Remote
Control service adds taps, drags, long presses, scrolling, typing and D-pad
navigation. On older Android versions, accessibility input works alongside
MediaProjection capture, which still needs local approval. Android shows a
persistent notification while a session is active, consent prompts follow the server's
policy and the app's Automatic Consent setting, and the user can deny or stop
sharing at any time.

The app also has an Android TV launcher entry. See the [TV controls and
limitations](docs/remote-desktop.md#tv-controls) before testing on Fire TV or
other Android TV devices.

## Origin and license

This repository is derived from
[Ylianst/MeshCentralAndroidAgent](https://github.com/Ylianst/MeshCentralAndroidAgent),
the MeshCentral Android agent. The unattended remote access work it builds on
comes from [Rambomst/MeshCentralAndroidAgent](https://github.com/Rambomst/MeshCentralAndroidAgent)
(`feature/unattended-remote-access`, commits by Patrick O'Connell). I made the
Android 10 changes in this repository, and they are listed below. The original
commit history is kept.

The project is licensed under the Apache License 2.0. The [LICENSE](LICENSE)
file is the same as the upstream one, and the license still applies to my
modified files. This is an independent build: it is not affiliated with or
endorsed by the MeshCentral project, and it is provided as is, without
warranty.

## Install

Download the APK of this build from the
[latest release](https://github.com/iecxiv/meshagent-sdk29/releases/latest) and
install it with `adb install meshagent-sdk29-app-<version>.apk`. Each release
also includes a `SHA256SUMS` file to check the download.

The official MeshAgent for Android is on
[Google Play](https://play.google.com/store/apps/details?id=com.meshcentral.agent2),
and the upstream project publishes its APK and AAB on the
[Ylianst releases page](https://github.com/Ylianst/MeshCentralAndroidAgent/releases/latest).
Those are not this build and do not include my Android 10 changes.

## Requirements

- Android 6.0 (API 23) or later.
- A MeshCentral server configured to enroll Android agents.
- Android Studio or JDK 17 and an Android SDK for local development.

## Build

Open the repository in Android Studio, or build and test it from the repository
root:

```powershell
.\gradlew.bat assembleDebug testDebugUnitTest lintDebug
```

The debug APK is generated under `app/build/outputs/apk/debug/`. Production
releases require a dedicated signing keystore; see the release guide below.

## Android 10 (SDK 29) and Android TV changes

I adapted the unattended-access build to Android 10 devices, such as Android
TV boxes. Accessibility screenshots need Android 11, so on Android 10 the
screen is captured with MediaProjection and the accessibility service is used
only for input. My changes:

- The "Unattended screenshots require Android 11 or later" notice is no longer
  sent to the viewer on Android 10.
- The screen-capture consent can be requested while the app is in the
  background, through an invisible translucent activity
  (`ProjectionTrampolineActivity`) started by the agent. This needs the
  `SYSTEM_ALERT_WINDOW` permission.
- On-screen keyboard navigation: Down from a single-line field enters the
  visible keyboard, and Enter and Space press keys only after that. Backspace,
  Escape and typing leave keyboard mode. A hidden keyboard window is ignored.
- Enter presses the keyboard's own action key, because `ACTION_IME_ENTER`
  needs Android 11.
- The accessibility service requests `FLAG_RETRIEVE_INTERACTIVE_WINDOWS` to see
  the keyboard window, and navigation uses the app window even while the
  keyboard is the active one.
- After `SET_TEXT`, the caret is only repositioned when it is not already at the
  end, so the field does not regain focus and bring the keyboard back.
- Session notifications do not appear on this Android 10 TV, so a toast is shown
  repeatedly while a client is connected and disappears when it disconnects.
- The accessibility and battery optimization options no longer try to open
  system screens that Android TV often lacks. They show a dialog with the adb
  command each one needs, and the unattended setup prompt uses the same dialogs.
  Once `WRITE_SECURE_SETTINGS` is granted, the accessibility option enables the
  service directly.

### One-time device setup

Run these commands once from a computer with `adb` connected to the device.
Replace `DEVICE_IP` with the device's IP address. The application ID is
`com.meshcentral.agent2` in this build; use your own ID if you change it in
`app/build.gradle`.

Screen capture:

```bash
adb -s DEVICE_IP shell appops set com.meshcentral.agent2 PROJECT_MEDIA allow
adb -s DEVICE_IP shell appops set com.meshcentral.agent2 SYSTEM_ALERT_WINDOW allow
```

- `PROJECT_MEDIA allow` skips Android's screen-capture dialog ("Start now").
  Without it, someone must accept the dialog on the device for every session.
- `SYSTEM_ALERT_WINDOW allow` lets the agent start the invisible consent
  activity from the background on Android 10. Without it, the session only
  starts while the app is in the foreground.

Accessibility service:

```bash
adb -s DEVICE_IP shell pm grant com.meshcentral.agent2 android.permission.WRITE_SECURE_SETTINGS
```

After this, open the accessibility option in the app settings and the service is
enabled. If it shows as enabled but is not bound, restart the device.

Battery optimization:

```bash
adb -s DEVICE_IP shell dumpsys deviceidle whitelist +com.meshcentral.agent2
```

To revert the `appops` commands, run them with `default` instead of `allow`. You
can check one with `adb -s DEVICE_IP shell appops get com.meshcentral.agent2 PROJECT_MEDIA`,
and the battery whitelist with
`adb -s DEVICE_IP shell dumpsys deviceidle whitelist | grep agent2`.

### Set the server link with adb

You can pair the device without scanning the QR code or typing the link. Replace
`mc://......` with your MeshCentral pairing link:

```bash
adb -s DEVICE_IP shell am start -a android.intent.action.VIEW \
  -d 'mc://......' \
  -n com.meshcentral.agent2/com.meshcentral.agent.MainActivity
```

Pairing links usually contain `$` characters. `adb shell` hands the command to a
shell on the device, and that shell expands `$` even when the link is inside
single quotes on your computer. Write a backslash before every `$` in the link,
or the part after it is silently dropped:

```bash
-d 'mc://mesh.example.com,AbC1\$dEf2\$gHi3,0123abcd'
```

The same rule applies to `hardCodedServerLink` in `MainActivity.kt`, where every
`$` must be written as `\$`.

The app reads the link when its main screen opens and asks for confirmation on
the device ("Setup to: server?"), so accept it with the remote. If the app is
already open, stop it first with
`adb -s DEVICE_IP shell am force-stop com.meshcentral.agent2`.

## Documentation

- [Documentation site](https://ylianst.github.io/MeshCentralAndroidAgent/) -
	published project documentation.
- [Documentation home](docs/index.md) - introduction, installation, key
	capabilities, and links to all project resources.
- [Repository overview](docs/overview.md) - architecture, components, project
	configuration, and development notes.
- [Testing](docs/testing.md) - portable checks, reports, and coverage limits.
- [Remote desktop](docs/remote-desktop.md) - screen-capture flow, consent,
	encoding, and Android platform limitations.
- [Tunnel authentication](docs/tunnel-authentication.md) - control-channel
	authentication, certificate pinning, and relay tunnel trust.
- [Push two-factor authentication](docs/two-factor-authentication.md) - FCM
	request validation, approval flow, and lifecycle behavior.
- [Creating a release](docs/releasing.md) - versioning, signing, GitHub Actions,
	and publishing APK and AAB artifacts.

## Community

- [MeshCentral website](https://www.meshcentral.com)
- [MeshCentral subreddit](https://www.reddit.com/r/MeshCentral/)
