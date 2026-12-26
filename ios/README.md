# Layby for iPhone (CarPlay) — first draft

Layby 6.0 for iPhone. This first draft is a CarPlay **audio** app: internet radio from Radio Browser
(Favourites, Top in your country, Genres) on the CarPlay screen, and the same radio plus Layby Premium
on the phone. It uses the same translations as Layby for Android (`Layby/i18n`).

Open `Layby.xcodeproj` in Xcode 16 or newer, pick an iPhone simulator, press Run. To see the car screen:
Simulator › I/O › External Displays › CarPlay.

Notes
- CarPlay needs Apple's CarPlay audio entitlement (`Config/Layby.entitlements`). The Simulator accepts it;
  a real iPhone needs the entitlement granted by Apple for the bundle id (developer.apple.com/carplay).
- Premium code entry is for development builds only: on the App Store, Premium has to be sold with
  Apple's in-app purchase.
- Build products go to `DerivedData/` next to the project (see the workspace settings).
