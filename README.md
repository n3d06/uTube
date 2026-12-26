<div align="center">

<img src=".github/assets/icon.png" width="112" height="112" alt="uTube icon">

# uTube

An unofficial YouTube client for Android phones and tablets.

[![Android 7.0+](https://img.shields.io/badge/Android-7.0%2B-1E2A78?style=flat-square)](#install)
[![License: MIT](https://img.shields.io/badge/license-MIT-1E2A78?style=flat-square)](LICENSE)

</div>

> [!NOTE]
> uTube is an independent fork of [NewTube](https://github.com/aleixrodriala/newtube) by
> [@aleixrodriala](https://github.com/aleixrodriala), which turned
> [SmartTube](https://github.com/yuliskov/SmartTube) by [@yuliskov](https://github.com/yuliskov) into a
> phone app. The engine, the sign-in and most of the player are their work. Neither project endorses uTube:
> please don't report its bugs to them.

## Features

- **Your account:** sign in once with a code, the way a TV does. No microG, root or patched app. Optional.
- **Keeps playing:** background playback, picture-in-picture and a mini-player.
- **Offline:** save a video up to 1080p, or only its audio.
- **Channels:** videos, live streams, playlists and posts in tabs you can swipe between; comments on
  videos and posts.
- **Subscriptions:** a row of channels that filters the feed.
- **Less noise:** SponsorBlock, DeArrow and Return YouTube Dislike. No Shorts.
- **On the TV:** pair with SmartTube, cast to a Chromecast, or use the TV's own YouTube app.
- English, Spanish and Vietnamese.

## Install

There are no releases yet: build the app yourself, see [docs/BUILDING.md](docs/BUILDING.md).

uTube still has NewTube's package name (`io.github.aleixrodriala.arc`), so a release build can't be
installed next to NewTube. A debug build has an ID of its own and can.

## Sign-in and privacy

You type your password into Google's own page, never into uTube. The login token stays on your phone,
and you can revoke it at [myaccount.google.com/security](https://myaccount.google.com/security).
What the app connects to is in [PRIVACY.md](PRIVACY.md).

## Contributing

- Build instructions: [docs/BUILDING.md](docs/BUILDING.md)
- Translations: [TRANSLATING.md](TRANSLATING.md)
- The [changelog](CHANGELOG.md) covers NewTube's releases, up to the point where uTube began.

## Credits

| Project | By | Used for |
|:--|:--|:--|
| [NewTube](https://github.com/aleixrodriala/newtube) | [@aleixrodriala](https://github.com/aleixrodriala) and contributors | The phone app uTube started from |
| [SmartTube](https://github.com/yuliskov/SmartTube) | [@yuliskov](https://github.com/yuliskov) and contributors | The engine, accounts and integrations |
| [SponsorBlock](https://sponsor.ajay.app) · [DeArrow](https://dearrow.ajay.app) | Ajay Ramachandran and contributors | Segment and title data (CC BY-NC-SA 4.0) |
| [Return YouTube Dislike](https://returnyoutubedislike.com) | RYD contributors | Dislike counts |
| [androidx Media3](https://developer.android.com/media/media3) | Google (Apache-2.0) | Playback |

Full notices are in [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).

## License

[MIT](LICENSE), the same as SmartTube and NewTube.

---

*uTube is not affiliated with, funded, authorized or endorsed by Google LLC or YouTube, and it hosts no
content. Save only what the law and the platform's terms allow you to. YouTube, Android and Google are
trademarks of Google LLC.*
