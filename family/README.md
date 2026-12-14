# Family TV · 儿童英语

This Android TV edition opens a native, offline grid of 40 English lessons from the [Ms Rachel playlist](https://www.youtube.com/playlist?list=PLEeIyWKd-HQ5v6REj7_NqRzhkYBJJMX6b). The second tab opens the YouTube TV interface. Both use a single Cobalt activity. This is an independent modification, unaffiliated with the channel or YouTube.

## Using the remote

- Move with the D-pad. The grid has four columns and scrolls one row at a time. Press OK to start a video in playlist context.
- From the top row press Up, Right, then OK to enter YouTube. Press Menu to return to the lessons.
- To toggle automatic subtitles for the whole app, go to the top row and press Up, Right twice, then OK. The app remembers the setting locally. Turning it off leaves captions under the player’s control.
- Recent selections move to the front. The original episode numbers remain visible. The list records selections submitted to the player, not viewing history from a Google account.
- On first use, video previews and the extension welcome message are off. When captions are available, the app requests YouTube's default track. Sign-in and profile controls remain with YouTube. This is not a parental lock.

## Building

Use the dev branch. The Android runtime is pinned to [TizenTube Cobalt 2.0.3](https://github.com/reisxd/TizenTubeCobalt/releases/tag/v2.0.3). The build checks the runtime and Apktool downloads against SHA-256 digests. It compiles the family activity and packages it with the original DEX files, native libraries and browser resources. It does not rebuild Chromium. The API declarations under `api/` supply compile-time signatures only. Upstream software, video metadata and artwork retain their respective licenses and ownership.

Run from `family/` with Bash, JDK 17, Python 3, Node.js 20+, curl, shasum, cwebp, Android SDK platform 36 and build-tools 37.0.0. Set ANDROID_HOME to the SDK directory. The first build fetches public thumbnails and converts them to WebP. No videos, player binaries or signing keys are stored in this repository.

Use a private PKCS12 keystore at `~/.android/keystores/kidsenglish-release.jks` with alias `kidsenglish`. Use the same password for the store and key. Put a single storePassword property in the adjacent `kidsenglish-release.properties` and restrict both files to the local user.

```sh
node --test tests/defaults.test.cjs
./build.sh arm64 test
./build.sh arm release
```

The test package ends in `.familytest`. The release package ends in `.family` and can coexist with upstream. Build the ABI appropriate for the device. The output is written to `dist/`. Keep the same signer to update in place.

## Verification

The build checks APK signature, alignment, five banner densities, five launcher icons, all episode IDs in order, cover headers and the hashes of the bundled upstream runtime files. Test cold selection, the second tab, Menu return, subtitles, and next-episode playback on a TV. Network access, available subtitle tracks, account state and hardware decoding support affect playback. The TV page's internal command interface can change independently of this app.
