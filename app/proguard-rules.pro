# Rules for the shrunk release build. The libraries used here (AndroidX, WorkManager, Compose,
# Coil, coroutines) ship their own keep rules, so very little is needed.

# Keep file and line numbers in crash reports, but hide the original source file name.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# WorkManager creates the worker by its class name.
-keep class com.sumanpresi.photobackup.backup.BackupWorker { <init>(...); }

# Shizuku starts the eject helper by class name in its own process.
-keep class com.sumanpresi.photobackup.data.eject.EjectService { *; }
