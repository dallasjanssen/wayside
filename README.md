<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/brand/wayside-horizontal-reversed.svg">
  <img src="docs/brand/wayside-horizontal.svg" alt="Wayside" width="320">
</picture>

Live TV, Jellyfin and your streaming services on the Android Auto screen, for when you're parked.

> **For parked or passenger use only.** Wayside does not detect driving and does not hide anything while the car is
> moving. Never watch video while driving.

## What's in it

- **Live TV** from your own M3U or Xtream playlists, with a guide, favorites and recording
- **Cable TV import**: bring your Live TV logins, favorite channels, guide link and Jellyfin sign-in over from a Cable TV backup file
- **My media**: your Jellyfin library, with a lighter version on mobile data
- **A web browser** tile: search or type any address on the car screen
- **Streaming services** as tiles that open each service's own website. Any site can be added, with its own location and privacy settings
- **Page size buttons**: make web pages smaller or bigger on the car screen with **−** and **+**
- **Continue watching**: your streaming sites and Jellyfin in one row
- **A Home Assistant button** for a garage or door, parked or driving. See [docs/GARAGE.md](docs/GARAGE.md)
- **Videos** saved on your phone or in folders you choose, or added from Google Drive
- **Phone screen** mirrored to the car

On the phone, one screen lists your sources and sites. Everything else is under **Settings**.

## Install

Android Auto only lists apps that look like they came from Google Play, so installing takes one extra step. See
[docs/INSTALL.md](docs/INSTALL.md).

## Branding

Logo files, colours and usage rules are in [docs/brand](docs/brand/GUIDE.md).

## Build

Run `./gradlew assembleRelease` with JDK 17, or let GitHub Actions build every push to the `wayside` branch.
See [docs/RELEASING.md](docs/RELEASING.md).

## Legal

Released under the [MIT License](LICENSE), with no warranty. Credits for the original project and third-party parts are
in [NOTICE.md](NOTICE.md). Not affiliated with Google, Android Auto or any streaming service. The app contains no
channels or playlists.
