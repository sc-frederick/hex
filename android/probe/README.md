# Android keyboard checks

The probe is a separate Android app with a temporary text field and no permissions.
Its instrumentation sends touchscreen events to the selected Hex keyboard. The
field starts with synthetic text and requests no personalized learning. The tests
read its length and the keyboard's Delete key bounds. They don't record the
screen, use the clipboard, or switch keyboards.

## Build on the host

Use the [Android build prerequisites](../README.md#build-and-run). From `android/` run

```sh
./gradlew :app:testDebugUnitTest :app:assembleQa :probe:assembleDebug :probe:assembleDebugAndroidTest
```

The unit tests drive the real keyboard engine with a simulated editor. They cover
delayed cursor reports, grapheme clusters and whole-word deletion. They cannot
test Android touch dispatch or the repeat timer.

Hex QA (`ly.anoma.hex.qa`) uses debug signing, its own app data and the same
keyboard code as the checkout. It has diagnostics enabled and feedback disabled.
It can coexist with Play and Preview. Use it for testing only.

## Compare two builds on an ARM64 phone

Use one unlocked test device. Record the original keyboard, app version, Android
version and keyboard settings. Keep the phone in portrait, leave **Delete words
when held** off, and leave the screen untouched during each run.

1. Select the installed Hex keyboard. Run the probe from `android/`, setting
   `keyboard` to `ly.anoma.hex` for Play or `ly.anoma.hex.preview` for Preview.
2. Install the QA build with `./gradlew :app:installQa`, enable and select Hex QA,
   match the settings and repeat with `keyboard=ly.anoma.hex.qa`.
3. Restore the original keyboard and settings after testing.

```sh
./gradlew :probe:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.keyboard=ly.anoma.hex.preview
```

Results are in `probe/build/reports/androidTests/connected/`. Save each run before
the next one. The probe fails before pressing if it cannot locate Delete in the
specified keyboard or the synthetic field lacks focus.

## Interpreting a stall

The hold tests wait for three deletions before moving. They require at least two
more deletions in each of four 350 ms intervals. This allows scheduling jitter
while catching a cancelled repeat. Compare the stationary control with left and
right drift and a larger move past the word-slide threshold. A slide **before**
repeat starts should still select a word and delete it on release. A tap should
delete one character. Lifting or cancelling should stop deletion.

A stationary pass and drift failure on Preview 2675 would match
[the upstream fix](https://github.com/anomalyco/hex/pull/3364). If the current
build also stalls, record the failing interval, gesture and frequency before
drawing conclusions. A passing synthetic gesture cannot rule out a physical
touch cancellation or an app-specific input connection problem.
