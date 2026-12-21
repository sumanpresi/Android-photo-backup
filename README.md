# Files & Images Backup

An Android app that backs up the photos on your phone (the ones Samsung Gallery shows) to a USB drive or SD card, keeping the album folders, without losing anything. It's designed for the Samsung Galaxy Z Fold: it uses one column on the cover screen and two panes on the big inner screen, and it switches between them as you fold or unfold the phone.

Google Photos is never opened or changed. The app reads the photo files stored on the phone through Android's media index, which is the same index Samsung Gallery uses.

## Install it on your phone

1. On the phone, open **https://github.com/sumanpresi/Android-photo-backup/releases/tag/latest** in Chrome or Samsung Internet.
2. Tap **files-images-backup.apk** to download it. (Before December 2026 the file was called photo-backup.apk and the app was called Photo Backup. It is the same app, and the new version installs over the old one.)
3. Open the downloaded file (from the notification or from *My Files → Downloads*).
4. Android will say the browser isn't allowed to install apps. Tap **Settings**, switch on **Allow from this source**, then go back and tap **Install**.
5. If Google Play Protect asks about an "unknown app", tap **More details → Install anyway**. This happens because the app doesn't come from the Play Store.
6. Open **Files & Images Backup** from your app list and allow access to photos, location in photos (this keeps the GPS position inside each photo) and notifications.

A new APK is built automatically each time the code on `main` changes. To update, repeat steps 1 to 4. It installs over the old version and keeps your settings.

> **If you installed an early version (before your signing key was set up):** that one was signed with the public test key. Uninstall it once, then install the new one. Android refuses to replace an app that is signed with a different key. Your backups on the drive are not affected.

The Releases page only gets the app once your private signing key is set up (next section). Every build also makes a **test version** ("Files & Images Backup (test)", signed with the public debug key) under *Actions → the run → Artifacts*. It is for testing only; don't rely on it day to day.

## Your signing key (one-time setup)

Android only installs updates that are signed with the same key, and only you should have that key. It is **never** stored in this repository. GitHub keeps it as encrypted *secrets* that only the build can use.

**1. Make the key (on a computer).** You need Java's free `keytool`. If you don't have it, install "Temurin JDK" from <https://adoptium.net>. Then open a terminal (Mac: *Terminal*; Windows: *PowerShell*) and run:

```
keytool -genkeypair -v -keystore photo-backup-release.keystore -alias photobackup -keyalg RSA -keysize 4096 -validity 36500
```

It asks for a password (choose a strong one and write it down) and your name; the other questions can be left empty. Keep `photo-backup-release.keystore` and the password somewhere safe, such as a password manager or a USB stick in a drawer. **If you lose them, future versions can't be installed as updates.** You would have to uninstall and reinstall the app; your backups on the drive are not affected.

**2. Turn the key into text** (copies it to the clipboard):

* Mac: `base64 -i photo-backup-release.keystore | pbcopy`
* Windows: `[Convert]::ToBase64String([IO.File]::ReadAllBytes("$PWD\photo-backup-release.keystore")) | Set-Clipboard`

**3. Add four secrets on GitHub.** Open <https://github.com/sumanpresi/Android-photo-backup/settings/secrets/actions> → **New repository secret**, once for each:

| Name | Value |
|---|---|
| `SIGNING_KEYSTORE_BASE64` | paste the text from step 2 |
| `SIGNING_STORE_PASSWORD` | the password you chose |
| `SIGNING_KEY_ALIAS` | `photobackup` |
| `SIGNING_KEY_PASSWORD` | the same password again |

**4. Build.** Open the **Actions** tab → *Build Files & Images Backup APK* → **Run workflow** (branch `main`). After about 5 minutes the signed app appears on the Releases page. Once it's there, you can delete the key's text from your clipboard and from any files you put it in.

The build checks that the published app is signed with your key and is not debuggable, and it refuses to publish otherwise.

## How to use it

| Step | What you see |
|---|---|
| Open the app | A dark home screen with three tabs: **Phone Gallery** (photos grouped by album, with tick boxes), **External Storage** (connected drives with used/free space, Browse and Eject) and **Integrity & Logs** (backup status, records on each drive, activity log). On the unfolded inner screen the album list and drive list sit beside the grid; on the cover screen they stack. |
| Choose | **Select all photos**, **Let me pick photos**, **Select albums**, or **Dismiss**. |
| Back up | Confirm, then choose the drive. All connected USB drives and SD cards are listed with their free space. |
| First time per drive | Android shows the drive. Tap **Use this folder**, then **Allow**. |
| Choose folder | Browse the drive's folders and files, open subfolders, or create a new folder, then tap **OK – back up here**. |
| Copying | A progress screen and a notification. You can use other apps or turn the screen off and the copy keeps going. |
| If some photos fail | The finished screen lists each photo that could not be copied (it stays on the phone) with the reason in plain words, and **Try again (N)** copies only those photos again. |
| After the backup | The app asks whether to delete the backed-up photos from the phone: **Move to Trash** (recoverable for 30 days), **Delete permanently**, or **No**. Android asks you to confirm once more. |
| Next time | If the drive already holds some of the photos, a popup tells you how many. Each one is skipped only after its SHA-256 fingerprint is checked on the drive and on the phone; anything that doesn't match is copied again. |
| Browse | External Storage tab → **Browse**. A photo grid that scrolls smoothly, a full-screen viewer (swipe, pinch to zoom, details with GPS position), and **Edit** to rotate or crop. Edits are saved as a new `_edited.jpg` copy, so the original is never changed. |
| Eject | External Storage tab → **Eject**. See the note on ejecting below. |
| Format a drive | External Storage tab → **Format**. Pick exFAT or FAT32 (tap the red **i** to see what each one means), type a volume label, choose Quick Format, tick the warning box and press **Start**. Allow USB access when Android asks, confirm the last step, and the app formats the drive. Then unplug it and plug it back in. |

On the drive, the photos are arranged in the same folders as on the phone, for example:

```
<folder you chose>/DCIM/Camera/20261205_101010.jpg
<folder you chose>/Pictures/Screenshots/Screenshot_....jpg
<folder you chose>/Pictures/WhatsApp Images/...
```

## How it avoids losing data

* Each photo is copied to a hidden temporary file, flushed to the drive, then read back. The SHA-256 checksum (a fingerprint of the file's content) must match the original before the copy gets its real name. A pulled cable leaves only a temporary file, never a half-written photo. (Android may answer that first read-back from its memory cache rather than the drive itself, so it proves the copy was written correctly. The full check against the drive happens on every later backup and right before anything is deleted, as described below.)
* Nothing on the drive is ever overwritten. If a different file has the same name, the copy is saved as `name (1).jpg`.
* The original bytes are copied, including the GPS location (Android removes it unless the app has the "location in photos" permission).
* A drive that stops answering (pulled out mid-copy, or a failing card) can't freeze the app. Every drive access has a watchdog (`data/StallGuard.kt`): if nothing moves for 60 seconds, the backup pauses with a message, and a check gives up with nothing deleted.
* Progress is saved after every photo. If the drive is unplugged, the drive fills up, the phone restarts or you tap Stop, the backup pauses. **Resume** continues from where it stopped and never copies a photo twice.
* A record of every verified photo is kept on the drive itself in `.photo-backup/index.jsonl`. That is how the app recognises earlier backups after the drive is ejected and plugged in again, even on another phone or after reinstalling the app. The record is only ever added to. On the rare drive that can't add to a file, the app writes a complete new copy first and swaps it in only after it is safely on the drive, so a pulled cable never wipes the record.
* A photo is skipped as "already backed up" only after its SHA-256 fingerprint is re-checked on the drive **and** on the phone against the recorded one. Matching name and size alone is never enough.
* Very large selections (over 1,000 photos) are removed in batches of 1,000, and Android asks you to confirm each batch. If you cancel one, the photos in it and in later batches stay on the phone.
* Photos are only removed from the phone when you choose to, and only the selected photos whose copies were verified. Deleting has two steps. **Step 1, the re-check:** the app reads every photo again, on the drive and on the phone, and shows its progress ("Re-checking the drive before deleting… photo 12 of 40"). The copy must still be on the drive with the recorded size, and both SHA-256 fingerprints must match the recorded one. The result is shown ("✓ 38 identical, ✗ 2 kept on the phone") and written to the activity log. **Step 2:** only the photos that passed go to Android's own delete confirmation. Deleting a single photo from the viewer re-checks it the same way and says whether a connected drive really holds an identical copy. Code: `recheckOnDrive` in `ui/AppViewModel.kt` and the rules in `data/PreDeleteCheck.kt`.
* Before trusting the app with irreplaceable photos, run through the [hardware test checklist](docs/TESTING.md) once on your phone and drive.

## Limitations

* **Ejecting:** Android only lets the system (or the ADB shell) unmount a drive, not ordinary apps. **One-tap Eject** gets that right without any other app: set it up once from the Eject dialog by pairing the app with Android's **Wireless debugging** (Developer options → Wireless debugging → Pair device with pairing code; type the code into the app's notification or the setup dialog). During pairing the app gives itself the right to switch Wireless debugging on and off (`pm grant … WRITE_SECURE_SETTINGS`). From then on, **Eject** checks that no backup is running, flushes writes, switches Wireless debugging on for a moment, runs Android's `sm unmount` over the phone's own ADB service, waits until Android reports the drive unmounted, and switches Wireless debugging off again. It keeps working after restarts; Wi-Fi must be connected (Android only runs Wireless debugging on Wi-Fi), and the first time on a new network Android may ask to allow it. If one-tap Eject can't run and the **Shizuku** app happens to be running, the app uses Shizuku instead; otherwise it opens Android's storage settings, where unmounting is one tap. The app's internet permission is used only for this connection to the phone itself. The ADB client is open source (`adb/`, see `adb/README.md`).
* **Formatting:** the app formats USB sticks, SSDs and USB card readers itself, as exFAT or FAT32, by talking to the drive directly over USB (the same way a computer does). Before formatting, the app asks you to eject the drive in Android's storage settings, so no app is still using it. The in-use check runs inside the code that takes the drive (`UsbMassStorage.open`, rules in `data/format/DriveInUse.kt`), immediately before Android loses it: if the drive is still mounted, or a backup is running, nothing is taken and nothing is written. If the app can't tell which mounted drive is the one being formatted, it treats every mounted removable drive as possibly this one. (You can still format without ejecting after a clear warning, but never while a backup is running.) Unplug and replug the drive afterwards. NTFS can only be made on a computer, and a memory card in the phone's own slot can only be formatted from the phone's storage settings; the app shows the steps for both. Drives bigger than 2 TB get a GPT partition table (as Windows does) and must use exFAT; FAT32 is only offered up to 2 TB. If a drive stops answering during a format (for example, it was unplugged), the app stops with a message instead of waiting forever.
* **Photos and videos** are both backed up. Videos of 4 GB or more need a drive formatted as exFAT (FAT32 cannot hold them); the app plays videos in the phone's own player.
* Android 15 and newer limit background copying to about 6 hours a day. A very large first backup may pause; the app then says so, and opening it and tapping **Resume** continues.
* Edited copies are saved at up to 6144 pixels on the long side, so a 200 MP photo isn't loaded at full size and the phone doesn't run out of memory. The original stays at full size.

## For developers

* Kotlin + Jetpack Compose (Material 3). `minSdk 30`, `targetSdk 35`, `compileSdk 36`. Android Gradle plugin 8.13, Kotlin 2.3.
* `data/GalleryRepository.kt`: MediaStore scan (internal storage only)
* `data/DriveRepository.kt`: external drives through the Storage Access Framework
* `backup/BackupWorker.kt`: the copy-and-verify engine (WorkManager foreground worker, data-sync type)
* `data/BackupIndex.kt`: the on-drive record
* `ui/`: screens. `MainScreen.kt` is the shell (navigation, top bar); each tab has its own file (`GalleryTab.kt`, `PhotoGrid.kt`, `StorageTab.kt`, `IntegrityTab.kt`). `LocalWide` switches the layout between the cover screen and the inner screen.
* `data/PreDeleteCheck.kt`: the rules that decide which photos may be removed from the phone.
* Build: `./gradlew assembleDebug`. CI: `.github/workflows/android-build.yml`.
* `app/debug.keystore` is the standard public Android debug key (password `android`). It signs **test builds only** (`com.sumanpresi.photobackup.debug`, shown as "Files & Images Backup (test)"). The release build is signed with the private key from GitHub secrets (`SIGNING_*` environment variables, see `app/build.gradle.kts`) and is not debuggable.
* Unit tests: `./gradlew testDebugUnitTest` (fingerprint rules, the pre-delete check, the saved job used by Resume and Try again (Robolectric), on-drive index format and damaged lines, delete batches, crop/rotate maths, name clashes). Device behaviour is covered by the manual checklist in `docs/TESTING.md`.
* `web/` + `vercel.json`: the browser simulator from the original upload. It isn't needed for the app. Vercel can only host web pages, not install Android apps, so it's optional. You could use it as a landing page that links to the APK.
