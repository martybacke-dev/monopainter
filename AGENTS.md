# Development workflow

After building and verifying app changes, always ask the user which device(s)
to install the updated regular app on: **Manta**, **Nomad**, or **both**. If
the user chooses **both**, install on the currently connected tablet first,
then pause and wait for the user to switch the USB cable before installing on
the second tablet. Verify which tablet is connected via `adb shell wm size`
(Manta is `1920x2560`, Nomad is `1404x1872`) before installing. Use an in-place
update (`adb install -r`) that preserves the app's drawings and settings. An
isolated test install does not replace updating the regular app.

Treat updating as a complete save, install, and resume workflow. Before replacing
the APK, let the app finish its active stroke and save its current drawing/page
and settings; record the open drawing/page when practical. Android may stop the
app during package replacement, so immediately reopen its regular launcher
activity after a successful install and verify it returns to the previous
drawing/page. Do not leave the app closed or claim its session was restored
without checking. Preserve existing app data; never uninstall or clear data as
part of a routine update.

# Building on this machine

The shell doesn't set `ANDROID_HOME`, and there is no `local.properties`, so a
plain `./gradlew` fails with "SDK location not found". The SDK is in
`~/Android/Sdk`, so build with:

```sh
ANDROID_HOME=$HOME/Android/Sdk ./gradlew :app:assembleDebug :app:assembleDebugAndroidTest
```

Over ADB the Manta also reports its model as "Supernote Nomad". Tell the tablets
apart by `adb shell wm size`: the Manta's panel is 1920x2560.

# Feature regression guard

Before installing or committing any update, always run `bash scripts/test_document.sh`
(which includes `FeatureGuardChecks` and `TooltipCatalogChecks`) to verify that no
existing tools, brushes, toolbar entries, settings controls, or device profiles
were accidentally removed or broken. When adding new permanent features, tools,
or built-in brushes, add them to `FeatureGuardChecks` so they remain protected
in future updates.

# Changelog

Record every user-facing change in `CHANGELOG.md` under **Unreleased** as part
of the change, in plain language for artists rather than developers.

# User's Guide updates

The illustrated grayscale PDF User's Guide lives under `docs/guide/` and
compiles to `app/src/main/assets/Monopainter_Users_Guide.pdf` (plus its link
metadata `app/src/main/assets/Monopainter_Users_Guide.links.json` and
`dist/Monopainter_Users_Guide.pdf`) via `python docs/guide/scripts/build_guide.py`.

Whenever user-facing features, tools, options, gestures, or UI layouts are added
or changed:
- **Always ask the user before updating the User's Guide PDF**, since updates
  are typically batched periodically rather than rebuilt on every single tweak.
- If the user chooses not to update the guide right away, record the pending
  changes in `docs/guide/PENDING_UPDATES.md` so nothing is missed for the next
  batched User's Guide update.
- When the user approves a guide update, incorporate all queued entries from
  `docs/guide/PENDING_UPDATES.md`, rebuild the PDF + link metadata, visually
  spot-check updated pages, and clear the incorporated items from the queue.

# Git commits

Keep local git current with completed changes. After finishing and verifying a
requested change (or once the user accepts it), stage and commit all related
files—including `CHANGELOG.md` and tests—to the local repository with a clear
commit message. Do not push to a remote unless the user asks.
