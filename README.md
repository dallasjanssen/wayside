# Wayside

Live TV, Jellyfin and your streaming services on the Android Auto screen, for when you're parked.

> **Parked use only.** Video and web pages are hidden while the car is moving and the sound keeps playing. This relies
> on the car sharing its speed with Android Auto, or on the phone's GPS. If neither gives a speed, the app can only warn
> you. Never watch video while driving.

## What's in it

- **Live TV** from your own M3U or Xtream playlists, with a guide, favorites and recording
- **My media**: your Jellyfin library, with a lighter version on mobile data
- **A web browser** tile: search or type any address on the car screen
- **Streaming services** as tiles that open each service's own website. Any site can be added, with its own location and privacy settings
- **Continue watching**: your streaming sites and Jellyfin in one row
- **A Home Assistant button** for a garage or door, parked or driving. See [docs/GARAGE.md](docs/GARAGE.md)
- **Phone videos** and **music files** saved on your phone
- **Audiobooks** from LibriVox, with the text following along
- **Phone screen** mirrored to the car

Cockpits, the screensaver, the break timer and sports schedules are included but turned off. Turn them on in
*Settings > Sections*.

## Install

Android Auto only lists apps that look like they came from Google Play, so installing takes one extra step. See
[docs/INSTALL.md](docs/INSTALL.md).

## Build

Run `./gradlew assembleRelease` with JDK 17, or let GitHub Actions build every push to the `wayside` branch.
See [docs/RELEASING.md](docs/RELEASING.md).

## Legal

Released under the [MIT License](LICENSE), with no warranty. Credits for the original project and third-party parts are
in [NOTICE.md](NOTICE.md). Not affiliated with Google, Android Auto or any streaming service. The app contains no
channels or playlists.
