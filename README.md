# KtProto

Kotlin/Android MTProto client library with an Android sample application.

## Contents

- `ktproto`: transport, authentication, encrypted sessions, RPC helpers, updates,
  media transfers, peer caching, and session serialization.
- `sample`: a small bot-login and `getMe` demonstration.
- Library tests cover crypto, TL encoding, session handling, and peer caching.
  Live integration tests are opt-in and may send messages or upload/download files.

## Build and test

Use JDK 21 and an Android SDK containing platform 36. Set `ANDROID_HOME` to the
SDK directory, or configure `sdk.dir` in an untracked `local.properties` file.

```powershell
$env:KTPROTO_LIVE = "0"
.\gradlew.bat :ktproto:testDebugUnitTest :sample:assembleDebug
```

On Linux/macOS, use `./gradlew` with the same tasks.

## Credentials

No credentials or authenticated sessions are included. Supply your own Telegram
application credentials and bot token through environment variables:

```powershell
$env:KTPROTO_API_ID = "YOUR_API_ID"
$env:KTPROTO_API_HASH = "YOUR_API_HASH"
$env:KTPROTO_BOT_TOKEN = "YOUR_BOT_TOKEN"
.\gradlew.bat :sample:assembleDebug
```

The sample embeds these values in its APK for local demonstration only. Do not
distribute a credential-bearing APK. Rebuild after changing credentials.

Live tests additionally require `KTPROTO_LIVE=1`. Run selected tests deliberately,
not as part of a routine offline build. Some target fixed Telegram channels or
messages; availability and access are not guaranteed. Tests can store an
authenticated session in `ktproto-live-session.txt` in the system temporary
directory. Treat that file as a secret and remove it when no longer needed.

## Source snapshot

This repository preserves the standalone `D:\KtProto` project, including its
sample and tests. The older standalone copy has fewer features and no test suite.
The separate Popil-embedded module has divergent integration changes (including
DC options and media-pool code); those changes are not silently merged here.

Build outputs, local SDK settings, logs, credentials, and sessions are excluded.
