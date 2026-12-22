# LockArt for Google Pixel 7a

Large Spotify album art on your lock screen. Kotlin, no server, no internet permission, no third-party libraries.

**Status:** all Kotlin code and resources compile without errors. The project has not been through a full Gradle build, packaged as an APK, or run on a phone yet. If a build shows an error, copy the red text back into the chat.

## Two display modes

| | Cover on the lock screen | Full player |
|---|---|---|
| What it is | A live wallpaper on Google's real lock screen | A screen that opens on top of the real lock screen |
| Large cover | Yes | Yes, laid out like the iPhone |
| Controls | Google's own media card | Play, pause, skip, seek |
| Clock | Google's clock | iPhone-style clock tinted by the album |
| Unlocking | Unchanged | Swipe up, then fingerprint or PIN |

You can use both. The full player opens first, and swiping down reveals the cover on the normal lock screen.

## Get the APK

### Option A: Android Studio
1. Install the latest stable Android Studio from https://developer.android.com/studio and open it once so it finishes setting up.
2. Unzip this project.
3. Choose **File > Open** and pick the `LockArt` folder (the one containing `settings.gradle.kts`).
4. Wait for the sync to finish. Accept any prompt to install a missing SDK. If it says the Android Gradle plugin is too new, update Android Studio.
5. Install it one of two ways:
   - **By cable:** on the phone, go to **Settings > About phone** and tap **Build number** seven times. Then go to **Settings > System > Developer options** and turn on **USB debugging**. Connect the phone, accept the prompt and press the green **Run** button.
   - **By file:** choose **Build > Generate App Bundles or APKs > Generate APKs**. The file is `app/build/outputs/apk/debug/app-debug.apk`. Copy it to the phone and tap it.

### Option B: GitHub builds it, nothing to install
1. Create a private repository on GitHub.
2. Upload everything inside the `LockArt` folder, including the `.github` folder (it can be hidden on a Mac).
3. Open the **Actions** tab, choose **Build APK**, and wait for the green tick.
4. Open that run, download **LockArt-apk**, unzip it and copy the APK to the phone.

Each GitHub build is signed with a new key, so uninstall the old copy before installing a newer one.

## Set up the phone
1. Open LockArt and tap **Allow notification access**, then turn it on.
   - If Android says **Restricted setting**: tap **Open App info**, tap the three dots at the top right, choose **Allow restricted settings**, then repeat this step.
2. Play a song in Spotify. LockArt should show its name at the top.
3. Adjust the cover size and height, tap **Set lock screen wallpaper**, and choose **Lock screen**.
4. Optional: tap **Choose photo for when music is off**. Android does not let apps read your current wallpaper, so pick it again here.
5. For the iPhone-style player, turn on **Open full player automatically** and allow **Display over other apps**.
6. In Android Settings, keep media controls allowed on the lock screen.

Spotify needs no setup, login, API key or Premium for this app. Skipping and seeking follow whatever your Spotify plan allows.

## Permissions
- **Notification access:** the only way Android lets an app see Spotify's current song, cover and controls. LockArt also counts your notifications. It does not read their text.
- **Display over other apps:** lets the full player open by itself. Not needed for the wallpaper.
- There is no internet permission, so nothing can be uploaded.

## What Android does not allow
- **Changing Google's media card.** Its size, shape and position belong to the system.
- **Buttons inside the wallpaper.** Controls there come from Google's card.
- **Always-On Display art.** Apps cannot draw there. Newer Android versions have a "Show lock screen wallpaper" option on some Pixels, which shows a dimmed, blurred wallpaper. If your 7a has it, whether it works with a live wallpaper is untested.
- **Weather and the exact Apple font.** Weather needs internet. The clock uses DM Serif Display, a free font with a similar feel.

## Check these on your phone
- The cover does not overlap Google's media card or the fingerprint icon. Use the sliders if it does.
- The full player appears when you wake the locked phone during playback.
- Fingerprint works after swiping up. The fingerprint icon may stay hidden while the full player is open.

## Remove it
Set another wallpaper in **Wallpaper & style**, then uninstall LockArt.

The clock font is under the SIL Open Font License; see `licenses/`.
