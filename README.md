# photo-backup — Samsung Galaxy Z Fold 8

Native Android (Kotlin + Jetpack Compose) app + Vercel-deployable interactive Z Fold 8 simulator for backing up local Samsung Gallery photos to external USB-C storage without touching Google Photos.

## Key Features Implemented
- **Local Samsung Gallery Only**: Queries `MediaStore.VOLUME_EXTERNAL_PRIMARY` and explicitly excludes Google Photos.
- **Z Fold 8 Adaptive Display**: Dual-pane layout on the Inner Unfolded Display (`WindowWidthSizeClass.Medium+`) and single-pane layout on the Outer Cover Display.
- **Selection Workflow**: Photo count summary, Select All / Manual Selection / Select Libraries / Dismiss prompt, and Back-Up confirmation.
- **External USB-C Storage & Folder Picker**: Detects mounted external volumes, navigates folders & subfolders, and preserves the exact Samsung Gallery folder structure on external storage.
- **Background Foreground Service & Zero Data Loss**: `BackupForegroundService` (`dataSync`) copies via atomic `.tmp` staging + SHA-256 verification before renaming.
- **Remount Duplicate Detection**: Persists `.photo-backup-manifest.json` on the external drive to warn if photos are already backed up after eject/remount.
- **Safe Gallery Deletion**: Uses Android 11+ `MediaStore.createDeleteRequest()` to delete only verified backed-up photos when you choose Yes.
- **In-App Safe Eject & External Viewer/Editor**: Safe I/O flush + Android storage unmount launcher, plus smooth external photo scrolling and editing in the web simulator.

## Push to GitHub (`sumanpresi/Android-photo-backup`)
```bash
git init
git config user.name "sumanpresi"
git config user.email "sumanpresi.geology@gmail.com"
git add .
git commit -m "Initial commit: photo-backup for Samsung Galaxy Z Fold 8"
git branch -M main
git remote add origin https://github.com/sumanpresi/Android-photo-backup.git
git push -u origin main
```

## Deploy Web Companion to Vercel
1. Go to [vercel.com/new](https://vercel.com/new) and import `https://github.com/sumanpresi/Android-photo-backup`.
2. Vercel automatically detects `vercel.json` (`outputDirectory: "web"`) and deploys the interactive Z Fold 8 app.

## Build Android APK
- **GitHub Actions**: Pushing to `main` automatically runs `.github/workflows/android-build.yml` and attaches `photo-backup-debug-apk` under the **Actions** tab.
- **Android Studio**: Open the repository root in Android Studio Ladybug+ and click **Run** on your Samsung Galaxy Z Fold 8.
