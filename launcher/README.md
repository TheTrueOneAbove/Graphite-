# Ember Launcher

> **NOT AN OFFICIAL MINECRAFT PRODUCT. NOT APPROVED BY OR ASSOCIATED WITH MOJANG OR MICROSOFT.**

An independent Android launcher for Minecraft: Java Edition, written in Kotlin with Jetpack Compose and Material 3.
It contains no Minecraft files. It downloads the game from Mojang's own servers onto the user's device, for an
account that owns the game.

## What works and what does not

| Area | Status |
|---|---|
| Microsoft sign-in (device code → Xbox → Minecraft), ownership check, encrypted token storage | Implemented, unit-tested against fixtures. Not run against the live services. |
| Version list, client / libraries / assets download with SHA-1 verification | Implemented, unit-tested against fixtures. Not run against Mojang's live servers. |
| Fabric / Quilt install, Modrinth mod search, Distant Horizons compatibility checks and install | Implemented, unit-tested against fixtures. |
| Renderer choice (GL4ES, MobileGlues, Zink, plugin renderers), launch-command builder | Implemented and tested. |
| On-screen controls editor, themes, shortcuts | Implemented. UI has been compiled and linted but never run on a device. |
| **Starting the game** | **Built, never run.** The engine is PojavLauncher's open-source native bridge (LGPL-3.0, see `engine/NOTICE.md`) driven by our own Kotlin: the JVM starts inside a `:game` process, GLFW input and the surface are bridged to the game, the saved on-screen controls are drawn over it, and a failed exit shows the log tail. It compiles, the command builder and input logic are unit-tested, but **nothing has been executed on a device or emulator**. Expect first-run bugs; the game log is `Android/data/app.ember.launcher/files/ember/latestlog.txt`. Only GL4ES is exercised by the design; MobileGlues and Zink are wired through the same path but untested. No gamepad or physical-mouse capture yet. Forge / NeoForge are not installed by the launcher. |
| Java runtimes | Settings > Java runtimes downloads PojavLauncher's release APK (about 150 MB from github.com), checks its size, shows its SHA-256 and unpacks the OpenJDK 8 / 17 / 21 runtimes inside it. The file layout is taken from PojavLauncher's source and has **not been checked against the real download**. Pin the hash in `RuntimeSource.POJAV_APK_SHA256` once you have verified it. |

## Minecraft EULA and Usage Guidelines

The launcher is built to stay inside the [EULA](https://www.minecraft.net/en-us/eula) and the
[Usage Guidelines](https://www.minecraft.net/en-us/usage-guidelines):

- **No game content is distributed.** Client jars, libraries and assets are fetched from Mojang's servers at the
  user's request. Nothing from Minecraft is bundled in the APK or hosted by this project.
- **Only owners can play.** Sign-in is required, and an account is saved only after Minecraft's entitlement/profile
  check succeeds. There is deliberately no offline, guest or "cracked" account mode. Game files are only downloaded
  while a verified account is signed in.
- **First-run agreement.** `LegalGate` blocks the whole app until the user confirms they own the game and accepts the
  EULA and Usage Guidelines. The same check runs inside `LauncherViewModel`, so pinned shortcuts cannot bypass it.
  Declining closes the app. Raising `Terms.VERSION` asks everyone again.
- **Not official.** The exact disclaimer is shown on the agreement screen, the Play screen, Settings > Legal and this
  README. The app has its own name and icon and uses no Minecraft logos.
- **Publisher and contact.** The Usage Guidelines require both, and a chat or forum link is not accepted. Set
  `LAUNCHER_PUBLISHER` and `LAUNCHER_CONTACT` in `.env` before you distribute a build. Until then the app says they are
  not configured.
- **Mods** are third-party, downloaded from Modrinth under each author's licence, and shown as such.
- **Privacy.** Settings > Where your data goes lists the servers the app contacts. There is no analytics and no
  Ember server, and nothing touches the network before the agreement is accepted. `TermsTest` fails if a host written
  in the source is missing from that list. Hosts that only arrive inside server responses (for example library URLs in
  loader metadata) cannot be checked that way and are listed from the public conventions, so re-check the list when
  you change loaders or mirrors.

This is a good-faith implementation of the published terms, not legal advice. If you publish the launcher, read both
documents yourself, especially the monetisation rules.

## Building

```
cp .env.example .env     # then fill in MS_CLIENT_ID, LAUNCHER_PUBLISHER, LAUNCHER_CONTACT
launcher/engine/fetch-binaries.sh   # prebuilt LWJGL / GL4ES / OpenAL libraries and the GLFW class jar (see engine/NOTICE.md)
./gradlew :launcher:testDebugUnitTest :launcher:assembleDebug
```

The NDK (25.2.9519653) builds the native bridge for arm64-v8a. Without `fetch-binaries.sh` the app still builds, and Play
says that the engine is missing instead of failing later. The libraries we build are 16 KB page aligned; the prebuilt
ones from PojavLauncher are 4 KB aligned, so a device that only supports 16 KB pages may refuse to load them.

An opt-in harness, `./gradlew :launcher:testDebugUnitTest -PuiShots`, is meant to render the stateless screens
(Home hero, readiness checklist, dock, in light and dark) to `launcher/build/screens/*.png` with Robolectric. It is opt-in
because Robolectric's native runtime is a large download. Screens that need the ViewModel (Android Keystore) are not covered.
**It has never been run**: Maven Central kept answering 429 for that download while it was written, so the UI was implemented without being seen.

`MS_CLIENT_ID` is a public Azure application (client) ID. Register a public-client app, enable the device-code flow,
and have Mojang approve it for the Minecraft API, otherwise sign-in is refused. It can also be pasted into
Settings at runtime.

## Third-party notices

PojavLauncher's native bridge (LGPL-3.0) and prebuilt LWJGL, GL4ES, OpenAL Soft, FreeType and JNA libraries are used as
described in `engine/NOTICE.md`. ByteHook (MIT) hooks `exit()` so the exit screen can run. The Java runtimes are OpenJDK
(GPLv2 with Classpath Exception), installed on the device and never bundled in the APK. XZ for Java (public domain) reads
the runtime archives.

AndroidX / Jetpack Compose / Material 3, Kotlin, kotlinx.coroutines, kotlinx.serialization and OkHttp / Okio are used
under the Apache License 2.0. The layout is inspired by other launchers; no code, names or artwork were copied.
