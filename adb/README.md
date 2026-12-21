# ADB client (third-party sources)

The built-in eject talks to the phone's own ADB service (Wireless debugging), so the app can run
Android's `sm unmount` without Shizuku. These sources are copied unchanged from:

| Folder | Project | Commit | License |
|---|---|---|---|
| `io/github/muntashirakon/adb` | [libadb-android](https://github.com/MuntashirAkon/libadb-android) | 5c2acd4a0b9f6dbca6d10160334ddab8ea2cbd8b | Apache-2.0 (dual GPL-3.0-or-later OR Apache-2.0; used under Apache-2.0) |
| `io/github/muntashirakon/crypto` | [spake2-java](https://github.com/MuntashirAkon/spake2-java) (`java` module) | 39dc3b803874bebbaf0237bc9d6bba2ea0b3f31b | LGPL-3.0 |

License texts are in `licenses/`. To replace either library, swap its folder for another version of the same project.
