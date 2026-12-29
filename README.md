# KLIQ Lite App — development branch

Modified Briar client, not an official release. See [KLIQ distribution and credits](docs/KLIQ_DISTRIBUTION.md) and [architecture](docs/KLIQ_PROTOCOL_ARCHITECTURE.md). Downloads and policies below refer to upstream Briar, not KLIQ.

---

# Briar

Briar is a messaging app designed for activists, journalists, and anyone else who needs a safe, easy and robust way to communicate.

Unlike traditional messaging apps, Briar doesn't rely on a central server - messages are synchronized directly between the users' devices.

If the Internet's down, Briar can sync via Bluetooth or Wi-Fi, keeping information flowing in a crisis. If the Internet's up, Briar can sync via the Tor network, protecting users and their relationships from surveillance.

---

## Experimental fork: low-bandwidth & cellular-aware communication

> **Independent research / experimental changes — not an official Briar release and not endorsed by the upstream project.**

This fork explores ways to make peer-to-peer communication more usable under weak or constrained mobile connectivity, with an emphasis on cellular-aware transfer behavior and Android.

### Focus areas

- Cellular-aware and low-bandwidth transfer-policy experiments
- Android communication and voice-message improvements
- ML-KEM-768 cryptographic primitive integration foundation (not a complete hybrid protocol integration)
- Test notes, technical documentation, and upstream-oriented proposals

### Reported 2G device test

The developer reports a two-Android-device test in which the modified build exchanged:

| Content | Reported outcome |
|---|---|
| Text messages | Successfully exchanged |
| Images / files | Transfer reportedly succeeded |
| Audio recordings | Transfer reportedly succeeded |

This is **qualitative, developer-reported evidence**, not a benchmark or independently reproduced result. The test record currently lacks full device/OS and carrier details, verified radio-mode evidence, payload sizes, elapsed times, trial counts, transfer logs, and APK/build identifiers. No comparative claim against upstream Briar is made.

### Experiment documentation

- [Experiment overview](docs/low-bandwidth-experiment/README.md)
- [Technical case study](docs/low-bandwidth-experiment/TECHNICAL_CASE_STUDY.md)
- [Test report & reproducibility checklist](docs/low-bandwidth-experiment/TEST_REPORT.md)
- [Experimental changelog](docs/low-bandwidth-experiment/CHANGELOG_EXPERIMENTAL.md)
- [Draft upstream proposal](docs/low-bandwidth-experiment/UPSTREAM_PROPOSAL.md)

### Project status

The work is experimental and ongoing. Changes may be incomplete, may not be suitable for production, and are not guaranteed to preserve upstream behavior. Please review the relevant branches/commits and test carefully before using.

---

## KLIQ downloads and source

KLIQ is a modified version of Briar and is not an official Briar release.

- [KLIQ releases](https://github.com/xxxxx-man99999/KLIQ/releases)
- [KLIQ source code](https://github.com/xxxxx-man99999/KLIQ)
- [Upstream Briar source](https://code.briarproject.org/briar/briar)

Licensed under GPL-3.0-or-later. See [LICENSE.txt](LICENSE.txt).
