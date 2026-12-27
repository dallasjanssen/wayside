# Wayside

Live TV, Jellyfin and your streaming services on the Android Auto screen, for when you're parked.

**Wayside is a toned-down fork of [Layby](https://github.com/macchinina/layby) by macchinina.** The hard work is
theirs. If you like this app, [support the original author](https://ko-fi.com/macchinina), and try Layby if you want
the full version with games, Spotify lyrics, radio, podcasts, cockpits and a VPN.

> **Parked use only.** Video and web pages are hidden while the car is moving and the sound keeps playing. This relies
> on the car sharing its speed with Android Auto, or on the phone's GPS. If neither gives a speed, the app can only warn
> you. Never watch video while driving.

## What's in it

- **Live TV** from your own M3U or Xtream playlists, with a guide, favorites and recording
- **My media**: Jellyfin, Plex, Emby and Kodi. Jellyfin and Emby send a lighter version on mobile data
- **Streaming services** as tiles that open each service's own website. Any site can be added, with its own location and privacy settings
- **Continue watching**: your streaming sites and media servers in one row
- **A Home Assistant button** for a garage or door, parked or driving. See [docs/GARAGE.md](docs/GARAGE.md)
- **Phone videos** and **music files** saved on your phone
- **Audiobooks** from LibriVox, with the text following along
- **Phone screen** mirrored to the car

Cockpits, the screensaver, the break timer and sports schedules are included but turned off. Turn them on in
*Settings > Sections*.

## What was removed from Layby

Games and the retro console, Spotify lyrics, radio, podcasts, the built-in VPN, fuel prices, film search, usage
statistics, Premium, and every call to Layby's own server.

## Install

Android Auto only lists apps that look like they came from Google Play, so installing takes one extra step. See
[docs/INSTALL.md](docs/INSTALL.md).

## Build

Run `./gradlew assembleRelease` with JDK 17, or let GitHub Actions build every push to the `wayside` branch.
See [docs/RELEASING.md](docs/RELEASING.md).

## Following Layby

The code keeps Layby's `app.layby` package and its original wording, and swaps the name when text is shown. That keeps
merges from new Layby releases small. The app ID is `com.dallas.wayside`, so both apps can be installed together.

```bash
git remote add upstream https://github.com/macchinina/layby
git fetch upstream --tags
git merge v5.1.0    # a stable Layby release
```

## Legal

Released under the [MIT License](LICENSE), as Layby is, with no warranty. Third-party parts are listed in
[NOTICE.md](NOTICE.md). Not affiliated with Google, Android Auto or any streaming service. The app contains no channels
or playlists.
