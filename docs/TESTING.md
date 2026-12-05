# Hardware test checklist

Automated tests cover the logic: fingerprint rules, the on-drive record, name clashes and crop maths. The things below depend on a real phone, drive and Android version, so test them by hand once, ideally with a **spare** drive and a **test album** of 20–50 photos (take a few new pictures, or copy some into a new folder). Tick each one.

Before you start, copy the test album somewhere else as well (for example to a computer), so nothing can be lost even if a test fails.

## Basic backup
- [ ] The app shows the same number of photos as Samsung Gallery (Gallery → Pictures; videos aren't counted).
- [ ] Select albums → pick the test album → Back up → choose the drive → make a new folder → OK.
- [ ] On a computer, the drive has `<your folder>/<phone folder path>/` (for example `DCIM/Camera`) with all the photos, and they open.
- [ ] A photo's details on the computer still show the GPS location.

## Interruptions (the important ones)
- [ ] **Unplug the drive in the middle of a backup.** The app should say "paused". Plug it back in → Resume. Afterwards: no broken photos, no duplicates, and the count matches.
- [ ] **Full drive:** use a nearly full stick. The app should warn before starting or pause with "drive is full". Nothing half-written should remain (hidden `.pbtmp-…` files are cleaned up on the next run).
- [ ] **Fold/unfold and switch apps** during a backup. It keeps going, and the notification shows progress.
- [ ] **Restart the phone** during a backup. Open the app → "Unfinished backup" → Resume completes it.
- [ ] **Take away the permission** (Settings → Apps → photo-backup → Permissions → Photos → Don't allow) while it runs, then allow again. The app must not delete anything, and Resume finishes the backup.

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
- [ ] Photos that were not selected for the backup are never offered for deletion.

## Viewer and editing
- [ ] Browse the drive: the grid scrolls smoothly through a folder with 1,000+ photos.
- [ ] Rotate + crop a photo → Save copy. A new `_edited.jpg` appears and the original is unchanged.

## Format (use a spare USB stick with nothing you need on it)
- [ ] External Storage → Format: tapping each red **i** shows what the file system means.
- [ ] Start stays disabled until "I understand" is ticked, and while a backup is running.
- [ ] Start → Android asks to allow USB access → the "Erase this drive now?" step names the right stick.
- [ ] Quick format as exFAT finishes in seconds; after unplug/replug the phone shows the drive with the new label and it is empty.
- [ ] Repeat as FAT32. The drive also opens on a Windows PC or Mac.
- [ ] Full format (Quick Format unticked) shows progress; "Stop wiping" ends early and the drive still works.
- [ ] Back up a few photos to the freshly formatted drive and check them in Browse.
