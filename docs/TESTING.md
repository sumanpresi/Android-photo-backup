# Hardware test checklist

Automated tests cover the logic: fingerprint rules, the on-drive record, name clashes and crop maths. The things below depend on a real phone, drive and Android version, so test them by hand once, ideally with a **spare** drive and a **test album** of 20–50 photos (take a few new pictures, or copy some into a new folder). Tick each one.

Before you start, copy the test album somewhere else as well (for example to a computer), so nothing can be lost even if a test fails.

## Basic backup
- [ ] The app shows the same number of items as Samsung Gallery, photos and videos together. Videos have a play mark on their thumbnail.
- [ ] Back up a few videos, including one over 4 GB on a FAT32 drive: the big one is listed as "Too big for this drive", the rest copy and verify. Tapping a video in the viewer plays it in the phone's player.
- [ ] Android 15: start a backup that takes hours. If Android stops it at its 6-hour limit, the app shows "Backup paused" with a Resume button, and Resume continues it.
- [ ] Select albums → pick the test album → Back up → choose the drive → make a new folder → OK.
- [ ] On a computer, the drive has `<your folder>/<phone folder path>/` (for example `DCIM/Camera`) with all the photos, and they open.
- [ ] A photo's details on the computer still show the GPS location.

## Interruptions (the important ones)
- [ ] **Unplug the drive in the middle of a backup.** The app should say "paused" (at the latest about a minute later, if the drive stops answering instead of failing). Plug it back in → Resume. Afterwards: no broken photos, no duplicates, and the count matches.
- [ ] **Full drive:** use a nearly full stick. The app should warn before starting or pause with "drive is full". Nothing half-written should remain (hidden `.pbtmp-…` files are cleaned up on the next run).
- [ ] **Fold/unfold and switch apps** during a backup. It keeps going, and the notification shows progress.
- [ ] **Restart the phone** during a backup. Open the app → "Unfinished backup" → Resume completes it.
- [ ] **Failed photos:** make one photo fail (for example, unplug and replug the drive quickly mid-copy, or use a stick that is write-protected for one folder). The finished screen lists it with a reason; **Try again (1)** copies only that photo, and the count of copied photos does not double.
- [ ] **Take away the permission** (Settings → Apps → Files & Images Backup → Permissions → Photos → Don't allow) while it runs, then allow again. The app must not delete anything, and Resume finishes the backup.

## Drive formats
- [ ] A FAT32 USB stick.
- [ ] An exFAT USB stick or SSD (the most common type for large drives).
- [ ] An SD card, if your phone or adapter has a slot.

## Earlier backups
- [ ] Eject (Home → Eject drive → Unmount in Settings), unplug, plug in again, back up the same album. A popup says the photos are already there, and the result shows them under "Already on the drive".
- [ ] On a computer, change one backed-up photo on the drive (for example rotate it in an editor and save), then back up again. That photo must be **copied again** (saved as `name (1).jpg`), not skipped.

## Deleting from the phone (test album only!)
- [ ] After a backup, choose "Move to Trash". Android asks to confirm. Only the test album's photos go, and they can be restored from Gallery → Trash.
- [ ] Unplug the drive, then try "Free up phone space…". It must refuse and delete nothing.
- [ ] Delete after a backup: the app first shows "Re-checking the drive before deleting… photo N of M", then a "Re-check finished" result with how many are identical. Only after you confirm there does Android ask.
- [ ] In the viewer, tap Delete on a backed-up photo with the drive plugged in: it says "Checked just now: … identical copy". Unplug the drive and try again: it says the photo is NOT backed up.
- [ ] Photos that were not selected for the backup are never offered for deletion.
- [ ] Back up a test album of more than 1,000 photos (copies of the same few pictures are fine), then choose "Move to Trash". Android asks to confirm once per batch of 1,000. Cancel the second batch: only the first 1,000 go, and the app says how many were removed.

## Viewer and editing
- [ ] Browse the drive: the grid scrolls smoothly through a folder with 1,000+ photos.
- [ ] Rotate + crop a photo → Save copy. A new `_edited.jpg` appears and the original is unchanged.

## Format (use a spare USB stick with nothing you need on it)
- [ ] External Storage → Format: tapping each red **i** shows what the file system means.
- [ ] Start stays disabled until "I understand" is ticked, and while a backup is running.
- [ ] Start → the app asks you to eject the drive first. Tap "I've ejected it" without ejecting: it says the drive is still in use. Eject it in Settings (Unmount, don't unplug), come back, tap "I've ejected it" → Android asks to allow USB access → the "Erase this drive now?" step names the right stick.
- [ ] Quick format as exFAT finishes in seconds; after unplug/replug the phone shows the drive with the new label and it is empty.
- [ ] Repeat as FAT32. The drive also opens on a Windows PC or Mac.
- [ ] Full format (Quick Format unticked) shows progress; "Stop wiping" ends early and the drive still works.
- [ ] Back up a few photos to the freshly formatted drive and check them in Browse.
- [ ] If you have a drive bigger than 2 TB: format it as exFAT. It should show up on the phone and on a computer afterwards. Choosing FAT32 should be refused with a message.
- [ ] Unplug a stick in the middle of a full format. Within about a minute the app should say it lost the connection, not hang.

## Photo viewers and selection mode

1. Gallery opens in normal mode: tap a photo → the full-screen viewer opens. Swipe or use the arrows; check the filmstrip follows.
2. Zoom pill: `−` / `+` step the zoom, `Reset` returns to 100%. Pinch and double-tap also zoom; while zoomed, drag moves the photo instead of swiping.
3. Play (▶) starts a 3-second slideshow; tap again to pause.
4. Info (ⓘ) shows Photo Details: file name, gallery path, date, size and resolution, camera, GPS (Open in Maps), SHA-256 and backup status.
5. Edit opens Samsung Gallery's editor (or a chooser). Select for Backup ticks the photo. Delete warns if it is not backed up, then Android asks to confirm moving it to Trash.
6. Pop-Up View (in the viewer, or the small button on each tile) opens the floating viewer over the gallery. Drag it by its title bar; try ‹ ›, 1x/2x/3x, heart, Opacity, enlarge, full screen and ✕. Back closes it.
7. Hearts: tap on a tile or in a viewer; the Favourites chip filters to them. Favourites are kept by this app only.
8. Selection Options (or long-press a photo) switches to selection mode: album tick boxes and month dots appear, tapping ticks photos, and the header shows "N selected", Select All, Clear, Done Selecting and Back Up Selected. Back leaves selection mode.
9. The strip under the title shows "Samsung Gallery Only • Google Photos Untouched", the number of USB drives and the battery %.
