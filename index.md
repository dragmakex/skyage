---
title: Skyage privacy policy
permalink: /privacy/
---

# Skyage privacy policy

Sticky, the developer of Skyage for Android, does not collect, sell or retain your personal data. Skyage has no account, analytics, advertising SDK or developer-operated tracking server.

**On your phone.** The app stores the flights you follow, their routes, your Voyage log and last known aircraft positions in its private app storage. Removing a followed flight does not erase the historical Voyage entry. Clear Skyage’s storage in Android Settings to delete both. Android may include app data in backups or device transfers according to your device settings.

**Live positions.** Skyage requests aircraft positions directly from [adsb.lol](https://www.adsb.lol/)
over HTTPS, using callsign queries at `https://api.adsb.lol/v2/callsign/{callsigns}`. These requests
reveal the queried aircraft callsigns (including numeric-padding aliases), your public network IP
address and the app's User-Agent identifier to the provider. They therefore disclose which
aircraft are being queried; they are not anonymous to the provider merely because no account or
API key is used. Your private Voyage log, saved route history, airport searches and phone location
are not uploaded. Skyage does not request device location permission. Provider-side handling is
outside the developer's control; consult [adsb.lol](https://www.adsb.lol/) for its current policies.

**Questions.** Contact Sticky through the [Skyage project](https://github.com/dragmakex/skyage/issues). Do not include private flight details in a public issue.
