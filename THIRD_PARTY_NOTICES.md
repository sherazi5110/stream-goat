# Third-party notices

Stream Goat is a GPL-3.0 project built on others' free software. Their licences and credits:

## CloudStream

Stream Goat compiles CloudStream's library sources (https://github.com/recloudstream/cloudstream), under the GPL-3.0,
and runs CloudStream extensions unchanged. Stream Goat is its own app, not made by or affiliated with the CloudStream team.

## MeeTube

The Android app's live YouTube playback ports MeeTube's `LiveDashManifestParser` (https://github.com/yashoncode/meetube,
GPL-3.0), itself from SmartTube's (https://github.com/yuliskov/SmartTube), in `android/.../yt/LiveDashParser.kt`.

## YouTube engine (YouTube and Music sections)

Stream Goat compiles MeeTube's forks of **MediaServiceCore** and **SharedModules**
(https://github.com/yashoncode/MediaServiceCore, https://github.com/yashoncode/SharedModules), fetched at a pinned commit
by `scripts/fetch-ytengine.sh`. They started as SmartTube's modules by yuliskov (https://github.com/yuliskov/SmartTube).

    MIT License — Copyright (c) 2020-present yuliskov

    Permission is hereby granted, free of charge, to any person obtaining a copy of this software and associated
    documentation files (the "Software"), to deal in the Software without restriction, including without limitation
    the rights to use, copy, modify, merge, publish, distribute, sublicense, and/or sell copies of the Software, and to
    permit persons to whom the Software is furnished to do so, subject to the following conditions:

    The above copyright notice and this permission notice shall be included in all copies or substantial portions of
    the Software.

    THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR IMPLIED, INCLUDING BUT NOT LIMITED TO THE
    WARRANTIES OF MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE AUTHORS OR
    COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR
    OTHERWISE, ARISING FROM, OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE SOFTWARE.

The bundled J2V8 library (V8 for Android, used to read YouTube's player code) is under the Eclipse Public License 1.0
(see `upstream/SharedModules/j2v8/LICENSE.txt`). On Mac, Windows and Linux the same scripts run in QuickJS
(https://github.com/quickjs-ng/quickjs, MIT) through quickjs-kt (https://github.com/dokar3/quickjs-kt, Apache-2.0).

Nuvio plugins, which people add themselves, run in the same two engines. What they find there follows the plugin runtime
of NuvioTV (https://github.com/NuvioMedia/NuvioTV, GPL-3.0). It includes
[crypto-js](https://github.com/brix/crypto-js) 4.2.0, MIT, (c) 2009-2013 Jeff Mott, (c) 2013-2016 Evan Vosberg
(`app/src/main/resources/js/nuvio/crypto-js.js`).

Synced lyrics come from LRCLIB (https://lrclib.net).

## Fonts (desktop app)

[Inter](https://github.com/rsms/inter) and, for lyrics in Urdu, Arabic and Persian,
[Vazirmatn](https://github.com/rastikerdar/vazirmatn), both under the SIL Open Font License 1.1
(`app/src/main/resources/ui/fonts/OFL.txt`).

## Other libraries

- **NewPipe Extractor** (https://github.com/TeamNewPipe/NewPipeExtractor), GPL-3.0: YouTube stream fallback.
- **libVLC** (https://www.videolan.org/vlc/libvlc.html), LGPL-2.1: the VLC player on Android, Windows, Mac and Linux.
- **AndroidX Media3 / ExoPlayer** (https://github.com/androidx/media), Apache-2.0: the ExoPlayer player.
- Podcast search and charts use Apple's public iTunes Search API; podcasts belong to their creators and play from their
  own feeds.

