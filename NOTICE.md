Wayside is a fork of [Layby](https://github.com/macchinina/layby), Copyright (c) 2026 The Layby authors, MIT License.

# Third-party components and media

## Libraries (Apache License 2.0)
- AndroidX: Car App Library, AppCompat, Core, Activity, Lifecycle, WebKit, WorkManager, MediaRouter
- AndroidX Media3 (ExoPlayer, HLS, UI)
- Google Play services Cast framework (Google APIs Terms of Service)

## Typeface
- [Figtree](https://github.com/erikdkennedy/figtree) by Erik Kennedy, SIL Open Font License 1.1

## Data and media used at runtime
- **F1 team radio messages** (from 4.1.0-beta10): 40 short clips made with [CMU Flite](http://www.festvox.org/flite/) and its "awb" voice (free, BSD-style licence in `app/src/main/assets/radio/FLITE_LICENSE.txt`), with a radio effect added; how they are made is in `tools/radio/`.
- **Channel logos:** looked up from the public [iptv-org database](https://github.com/iptv-org/database)
  (public domain / CC0) when your playlist doesn't provide one.
- **Website icons:** fetched from each site's own favicon through Google's favicon service.
- **Screensaver videos:** free stock clips streamed from [Mixkit](https://mixkit.co/) under the
  [Mixkit Stock Video Free License](https://mixkit.co/license/#videoFree). The clips belong to their
  creators and are not part of this repository.

If you are a rights holder and believe something here is used incorrectly, please open an issue.
