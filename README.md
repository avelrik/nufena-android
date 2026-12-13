# Nufena for Android

A native Android app for Nufena. Kotlin and Jetpack Compose: the chat, the steps, the code a run
writes, the files it leaves, the vault and the machine screen are all drawn by the app.

It does not load the site. There is no WebView in the chat: every screen talks to the same worker
the site talks to, over the same HTTP and JSON (`https://nufena-agent.kodeai.workers.dev`), so a
change to the site's HTML cannot break it.

The one WebView left is for pages a provider hosts and the app cannot draw: Google's sign-in page
and the vault page.

## Install

https://github.com/avelrik/nufena-android/releases/latest/download/nufena.apk

## Build

Actions -> build-and-prove -> Run workflow. It builds the APK, publishes it as the release asset
above, then boots a real Android 11 emulator, installs the APK, drives it and uploads a
screenshot of each step.

The release is signed with the key in the repository's secrets (`KEYSTORE_BASE64`,
`KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`), so an update installs over the previous one.
Without those secrets the build falls back to the debug key, which is fine for testing and not
fine for updates.
