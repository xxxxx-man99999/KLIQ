# KLIQ Lite App

KLIQ is an experimental Android messenger built on [Briar](https://briarproject.org/). Messages are synchronised directly between devices, with no central message server.

> **Status: in development, not released.** KLIQ is not an official Briar release, is not endorsed by the Briar project, and has not had an independent security audit. Do not rely on it for high-risk communication.

## Where the code is

The KLIQ app is developed on the [`kliq/cometchat-ui`](https://github.com/xxxxx-man99999/KLIQ/tree/kliq/cometchat-ui) branch. The `master` branch is still the Briar-based fork and does **not** contain the KLIQ app.

The features below describe `kliq/cometchat-ui`.

## Features

- **Messaging:** private chats, private groups (including photos), forums and blogs, plus voice messages.
- **Stories:** photos, videos and music that expire after 24 hours, with private replies. Online music search uses Audius through Tor.
- **Blogs:** image, video and music posts, with likes, comments and sharing.
- **Transports:** Tor over the internet, or Bluetooth and Wi-Fi nearby.
- **Slow networks:** Tor timing adapts to slow cellular connections, and online music downloads can resume.
- **Post-quantum pairing:** hybrid ML-KEM-768 for nearby pairing, with an optional strict mode. Adding a contact by link or introduction uses classical cryptography only.
- **Design:** KLIO visual identity, with English and Arabic strings for the new features.

## Compatibility with Briar

KLIQ installs alongside Briar (application ID `app.kliq.lite`) and uses its own `kliq://` contact links. It is intended to be a separate network: do not expect KLIQ and Briar users to be able to connect. Much of the protocol and code is still derived from Briar.

## Build

Requires Java 17 and Android SDK 37. Android 5.0 (API 21) or newer is needed to run the app.

```bash
git clone --recursive -b kliq/cometchat-ui https://github.com/xxxxx-man99999/KLIQ.git
cd KLIQ
./gradlew :briar-android:assembleOfficialDebug
```

The APK is written to `briar-android/build/outputs/apk/official/debug/`.

## Documentation

- [Protocol architecture](https://github.com/xxxxx-man99999/KLIQ/blob/kliq/cometchat-ui/docs/KLIQ_PROTOCOL_ARCHITECTURE.md) (design record, not an audit)
- [Distribution record and credits](https://github.com/xxxxx-man99999/KLIQ/blob/kliq/cometchat-ui/docs/KLIQ_DISTRIBUTION.md)
- [Earlier low-bandwidth experiment](docs/low-bandwidth-experiment/README.md)

## Testing on 2G

An earlier experimental build was reported by the developer to exchange text, images, files and audio between two Android devices on 2G. This has not been independently reproduced or benchmarked, and it was not a test of the current KLIQ app. See the [test report](docs/low-bandwidth-experiment/TEST_REPORT.md).

## Credits and licence

KLIQ is derived from [Briar](https://code.briarproject.org/briar/briar). See [LICENSE.txt](LICENSE.txt) for the licence (GPL-3.0-or-later) and copyright notices.
