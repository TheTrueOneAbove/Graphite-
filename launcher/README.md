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
| **Starting the game** | **Not implemented.** It needs a native engine: an Android build of OpenJDK, patched LWJGL, a GLFW-to-EGL bridge and the renderer `.so` files. `EngineLocator.find()` returns `null`, so Play ends in a "native engine missing" state instead of pretending to launch. |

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
./gradlew :launcher:testDebugUnitTest :launcher:assembleDebug
```

`MS_CLIENT_ID` is a public Azure application (client) ID. Register a public-client app, enable the device-code flow,
and have Mojang approve it for the Minecraft API, otherwise sign-in is refused. It can also be pasted into
Settings at runtime.

## Third-party notices

AndroidX / Jetpack Compose / Material 3, Kotlin, kotlinx.coroutines, kotlinx.serialization and OkHttp / Okio are used
under the Apache License 2.0. The layout is inspired by other launchers; no code, names or artwork were copied.
