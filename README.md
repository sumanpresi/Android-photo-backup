# photo-backup

An Android app that backs up the photos on your phone (the ones Samsung Gallery shows) to a USB drive or SD card, keeping the album folders, without losing anything. It's designed for the Samsung Galaxy Z Fold: it uses one column on the cover screen and two panes on the big inner screen, and it switches between them as you fold or unfold the phone.

Google Photos is never opened or changed. The app reads the photo files stored on the phone through Android's media index, which is the same index Samsung Gallery uses.

## Install it on your phone

1. On the phone, open **https://github.com/sumanpresi/Android-photo-backup/releases/tag/latest** in Chrome or Samsung Internet.
2. Tap **photo-backup.apk** to download it.
3. Open the downloaded file (from the notification or from *My Files → Downloads*).
4. Android will say the browser isn't allowed to install apps. Tap **Settings**, switch on **Allow from this source**, then go back and tap **Install**.
5. If Google Play Protect asks about an "unknown app", tap **More details → Install anyway**. This happens because the app doesn't come from the Play Store.
6. Open **photo-backup** from your app list and allow access to photos, location in photos (this keeps the GPS position inside each photo) and notifications.

A new APK is built automatically each time the code on `main` changes. To update, repeat steps 1 to 4. It installs over the old version and keeps your settings.

> Can't see a release yet? Releases appear after the first change is merged into `main`. Until then, open the repository's **Actions** tab, click the newest green run, and download **photo-backup-apk** under *Artifacts* (it's a zip, so unpack it first; you need to be signed in to GitHub).

## How to use it

| Step | What you see |
|---|---|
| Open the app | The number of photos on the phone and the number of albums. |
| Choose | **Select all photos**, **Let me pick photos**, **Select albums**, or **Dismiss**. |
| Back up | Confirm, then choose the drive. All connected USB drives and SD cards are listed with their free space. |
| First time per drive | Android shows the drive. Tap **Use this folder**, then **Allow**. |
| Choose folder | Browse the drive's folders and files, open subfolders, or create a new folder, then tap **OK – back up here**. |
| Copying | A progress screen and a notification. You can use other apps or turn the screen off and the copy keeps going. |
| After the backup | The app asks whether to delete the backed-up photos from the phone: **Move to Trash** (recoverable for 30 days), **Delete permanently**, or **No**. Android asks you to confirm once more. |
| Next time | If the drive already holds some of the photos, a popup tells you how many and copies only the new ones. |
| Browse | Home → drive → **Browse**. A photo grid that scrolls smoothly, a full-screen viewer (swipe, pinch to zoom, details with GPS position), and **Edit** to rotate or crop. Edits are saved as a new `_edited.jpg` copy, so the original is never changed. |
| Eject | Home → **Eject drive**. See the note on ejecting below. |

On the drive, the photos are arranged in the same folders as on the phone, for example:

```
<folder you chose>/DCIM/Camera/20261205_101010.jpg
<folder you chose>/Pictures/Screenshots/Screenshot_....jpg
<folder you chose>/Pictures/WhatsApp Images/...
```

## How it avoids losing data

* Each photo is copied to a hidden temporary file, flushed to the drive, then read back. The SHA-256 checksum (a fingerprint of the file's content) must match the original before the copy gets its real name. A pulled cable leaves only a temporary file, never a half-written photo.
* Nothing on the drive is ever overwritten. If a different file has the same name, the copy is saved as `name (1).jpg`.
* The original bytes are copied, including the GPS location (Android removes it unless the app has the "location in photos" permission).
* Progress is saved after every photo. If the drive is unplugged, the drive fills up, the phone restarts or you tap Stop, the backup pauses. **Resume** continues from where it stopped and never copies a photo twice.
* A record of every verified photo is kept on the drive itself in `.photo-backup/index.jsonl`. That is how the app recognises earlier backups after the drive is ejected and plugged in again, even on another phone or after reinstalling the app.
* Photos are only removed from the phone when you choose to. Even then, the app first checks again that each copy is still on the drive with the right size, and Android shows its own confirmation.

## Limitations

* **Ejecting:** Android only allows the system itself to unmount a drive, not ordinary apps (whether or not they come from the Play Store). The **Eject drive** button checks that no backup is running and then opens Android's storage settings, where unmounting is one tap: choose the drive, then **Unmount**. Every copied photo is already synced to the drive, so unplugging after a finished backup is safe.
* Only **photos** are backed up, not videos.
* Android 15 and newer limit background copying to about 6 hours a day. A very large first backup may pause and need **Resume** the next day.
* Edited copies are saved at up to 6144 pixels on the long side, so a 200 MP photo isn't loaded at full size and the phone doesn't run out of memory. The original stays at full size.

## For developers

* Kotlin + Jetpack Compose (Material 3). `minSdk 30`, `targetSdk 35`.
* `data/GalleryRepository.kt`: MediaStore scan (internal storage only)
* `data/DriveRepository.kt`: external drives through the Storage Access Framework
* `backup/BackupWorker.kt`: the copy-and-verify engine (WorkManager foreground worker, data-sync type)
* `data/BackupIndex.kt`: the on-drive record
* `ui/`: screens. `LocalWide` switches the layout between the cover screen and the inner screen.
* Build: `./gradlew assembleDebug`. CI: `.github/workflows/android-build.yml`.
* `app/debug.keystore` is the standard public Android debug key (password `android`). It's committed on purpose so that each CI build installs as an update over the previous one. It is not a secret.
* `web/` + `vercel.json`: the browser simulator from the original upload. It isn't needed for the app. Vercel can only host web pages, not install Android apps, so it's optional. You could use it as a landing page that links to the APK.
