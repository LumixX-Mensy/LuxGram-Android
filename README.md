# LuxGram for Android

![LuxGram](TMessagesProj/src/main/res/mipmap-xxhdpi/ic_launcher.png)

[ English | [Русский](README-RU.md) ]

LuxGram is an unofficial Telegram client. Everything in it is free and can be switched on in the settings. Only Telegram Stars cost money, they belong to Telegram itself.

Other versions: [Windows](https://github.com/LumixX-Mensy/LuxGram-Desktop), [iOS](https://github.com/LumixX-Mensy/LuxGram-iOS).

## Install

1. Open [Releases](https://github.com/LumixX-Mensy/LuxGram-Android/releases/latest) on your phone and tap the `.apk` file.
2. Open the downloaded file. Android asks whether the browser may install apps: allow it.
3. Log in with your phone number like in the usual Telegram.

You can keep the usual Telegram, both apps work side by side. You need a 64-bit phone with Android 6 or newer.

## Features

**Privacy**

- Ghost mode: others do not see that you read a message, watched a story, are typing or are online. Each part has its own switch, and the ones that are on are shown as icons above the chats.
- Your phone number can be hidden inside the app, so that nobody sees it over your shoulder.
- Place and time of shooting, the phone model and the author's name are removed from photos, videos and documents before they are sent. The picture and the sound are not compressed again.
- A question before a call and before somebody else's story, so that nothing happens by accident.

**Messages**

- Deleted messages stay in the chat with a mark. Edited messages keep their earlier versions.
- Text from protected groups and channels can be copied, and messages can be forwarded with the author's name.
- The message menu is yours to arrange: tick the items you need and see at once what it will look like.
- Filters hide messages by your own rules, and sponsored messages can be hidden too.
- Folder tags in the chat list work without a subscription.
- Details of a message: size, resolution, codec, frames per second and bitrate of a video.

**Appearance**

- Ten styles: Classic, Bright day, Night, Dark blue, Arctic, Hacker, Snowfall with falling snow, Sunset, GTA 6 and Liquid glass with see-through menus and panels.
- Shape of avatars, size of stickers, emoji and font of the phone, an app icon in eight colors.

**Voice changer**

- Five voices for voice and video messages: child, girl, man, rough man and demon. The voice is chosen in the settings or with the mask button while you record.
- An artificial voice says your words, your own one isn't in the message at all, so no program can bring it back. The words, the accent and the manner of speaking stay: somebody who knows you well may guess by them.
- Everything happens on your device, the sound isn't sent anywhere for this.

**Video messages**

- The usual circle or a square with the whole frame, with a choice of size, frame rate and quality.
- While you record you see the time, the resolution, the frame rate, the bitrate, the stabilization and the approximate size of the file.
- A brightness slider removes glare during the recording, a zoom slider brings things closer.

All of this is on one page: Settings → LuxGram settings. The settings can be saved to a file and loaded on another phone. Nothing about your account gets into that file.

## Updates

The newest version is always in the branch [updates](https://github.com/LumixX-Mensy/LuxGram-Android/tree/updates).

Twice a day LuxGram looks into that branch for a new version. If there is one, a bar appears below the chats: you can read what has changed and download it. Android itself installs the update, after you agree. The check can be switched off: Settings → LuxGram settings → Other.

## Make it yours

The code is open: change whatever you want and build your own version. The easiest way needs no programs on your computer, GitHub does everything:

1. Press Fork at the top of the page. You get your own copy.
2. Get an `api_id` and `api_hash` at [my.telegram.org](https://my.telegram.org). In your copy open Settings → Secrets and variables → Actions and add them as `API_ID` and `API_HASH`.
3. Edit the files with the pencil right on the site.
4. Open Actions, switch them on, choose Build and press Run workflow. When it is ready, `LuxGram-own` with the finished APK is at the bottom of the page.

Where things are:

- `TMessagesProj/src/main/java/com/radolyn/ayugram`: almost everything that LuxGram adds to Telegram, in the files `Lux….java`
- `LuxStyles.java`, `LuxScene.java` and `LuxSnow.java` in the same folder: the styles, their colors, backgrounds and the snow
- `TMessagesProj/src/main/res/values/strings.xml`: the texts and the name of the app, `AppName`
- `TMessagesProj/src/main/res/mipmap-…`: the icon
- `gradle.properties`: `APP_PACKAGE`. With another name your version lives next to LuxGram, with the same one you have to remove LuxGram first

Such a build is signed with the public key from this repository. That is enough for yourself, but give other people only builds with your own key, see below. If you share your version, the GPL asks you to open its code too.

## Building on a computer

You need Android Studio (or only its command line tools), JDK 17, Android SDK 36, NDK 27.2.12479018 and CMake 3.22.1.

1. Get the source together with the libraries it uses:

   ```
   git clone -c core.longpaths=true --recursive --shallow-submodules https://github.com/LumixX-Mensy/LuxGram-Android.git
   ```

2. Get your own `api_id` and `api_hash` from [my.telegram.org](https://my.telegram.org) and create the file `local.properties` in the main folder:

   ```
   sdk.dir=/path/to/Android/sdk
   LUXGRAM_API_ID=...
   LUXGRAM_API_HASH=...
   ```

   There are no keys in this repository, and the build stops without them. `LUXGRAM_MAPS_KEY` is optional: it is the key of Google Maps for sending your location. `LUXGRAM_UPDATES` is optional too: it is the address of a folder with the file `update.json`, and without it the app never looks for new versions. With `LUXGRAM_CHANNEL`, a link to a channel, a tab after the folders opens that channel.

3. Replace `TMessagesProj/config/release.keystore` with your own key and write its name and password in `gradle.properties`. The key in this repository is a public one, everybody has it: an app signed with it can be replaced by a stranger's.

4. Build the app:

   ```
   ./gradlew :TMessagesProj_App:assembleAfatRelease
   ```

   `-Pluxgram.abi=arm64-v8a` makes a smaller file, only for modern phones.

`google-services.json` holds no real data. So LuxGram keeps one quiet connection to Telegram of its own, and notifications come to a closed app through it. It can be switched off in the LuxGram settings. For notifications through Google you need a project of your own in [Firebase](https://console.firebase.google.com) and its key in the settings of your app on [my.telegram.org](https://my.telegram.org): without a push key Telegram answers `APP_PUSH_APIKEY_MISSING`.

The author builds and checks the arm64 version on one phone, a Samsung with Android 17. The app itself starts from Android 6.

## Building on GitHub

GitHub builds LuxGram from these sources itself, see [build.yml](.github/workflows/build.yml). When `LUXGRAM_BUILD` in `gradle.properties` grows, the finished app appears in Releases and in the branch `updates`.

Without keys the sources are only compiled. With `API_ID` and `API_HASH` you get a build for yourself. To let your copy publish releases, add these secrets too:

- `KEY_P12`: your signing key, a PKCS12 file in Base64 with the alias `luxgram`
- `KEY_PASSWORD`: its password
- `MAPS_KEY`: the key of Google Maps, optional

Put the SHA-256 of your certificate into `.github/scripts/apk-key.txt` and raise `LUXGRAM_BUILD`.

## Based on

LuxGram is made from the open source code of [Telegram for Android](https://github.com/DrKLO/Telegram). Part of the features comes from [AyuGram for Android](https://github.com/AyuGram/AyuGram4A). The authors of these programs have nothing to do with LuxGram and are not responsible for it.

## License

The code is available under GNU GPL version 2 or later, like Telegram for Android. See [LICENSE](LICENSE).
