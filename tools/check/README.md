# Full check

One run before every commit. It takes about 10 minutes and never touches the owner's debug app
(`ch.opum.tricktrack`): it installs and starts the `qa` build (`ch.opum.tricktrack.qa`) instead.

```bash
zsh tools/check/check.sh > check.log 2>&1
grep -E "tests|FAIL|debug=|warnings=|qa=|crashes|reason=|release=" check.log
```

What a clean run shows:

| Line | Meaning |
|---|---|
| `tests N failures 0` | unit tests |
| `debug=0` | the debug build works |
| `warnings=0` | no Kotlin compiler warnings (forced compile) |
| `qa=0` | the qa build (release with R8, own package) works |
| `crashes 0`, no `reason=` lines | the qa app starts without a crash or ANR |
| `release=0` | the release build works |

The check keeps no R8 mapping (`-Ptricktrack.keepMapping=false`): only builds that are handed out need one.

There are no instrumented UI tests or monkey runs yet. Until they exist, also check every visible change by hand in
the qa app (`./gradlew :app:installQa`).

## Backing up the debug app's data

When a test really has to run in the owner's debug app, save its data first and put it back afterwards:

```bash
zsh tools/check/backup.sh
zsh tools/check/restore.sh
```

`restore.sh` removes the files added since the backup, restores the data and compares the file list (`LIST_SAME`)
and the contents (`CONTENT_SAME`) with the backup.

## Settings

All in [env.sh](env.sh) and can be set from outside: `ANDROID_SERIAL` (default `emulator-5554`), `APP` (the debug
package), `QA_APP`, `ADB`, `JAVA_HOME`, and `CHECK_DIR` for logs and the data backup (default
`~/.cache/tricktrack-check`, outside the build folders so a Gradle clean cannot remove the backup).
