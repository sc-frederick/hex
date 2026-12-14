# Android keyboard checks

The probe is a separate Android app with a temporary text field and no permissions.
Its instrumentation sends touchscreen events to the selected Hex keyboard. The
field starts with synthetic text and requests no personalized learning. The tests
read text and selection lengths and the bounds of the Delete key. They don't
record the screen, use the clipboard, or switch keyboards.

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
version and keyboard settings. Match **Delete words when held**, its initial delay
and acceleration across builds. Keep the phone in portrait and leave the screen
untouched during each run.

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

The tests wait for the Delete key to settle, then wait for three edits before
moving. The first edit distinguishes a character from the final word and its
space. Each subsequent edit must arrive within 350 ms for letters or 1350 ms
for words, allowing for the longest configurable word delay of 1000 ms. After
the move, the test observes at least three more edits over at least 1.4 seconds.
The longer leftward drift test continues for 5.5 seconds after the move.

Compare the stationary hold with moves below and just above Android's touch
slop, drift in both directions and a larger move past the word-slide threshold.
A slide **before** repeat starts should still select a word and delete it on
release. A tap should delete one character, including a family emoji, or remove
the selection so the next tap can delete the preceding character. Lifting or
cancelling should stop deletion.

With raw instrumentation output (`am instrument -w -r`), each `hold`
line reports the mode, horizontal movement in dp and elapsed milliseconds with
cumulative characters removed. No editor text is logged.

A stationary pass and drift failure on Preview 2675 would match
[the upstream fix](https://github.com/anomalyco/hex/pull/3364). If the current
build also stalls, record the timing, gesture and frequency before
drawing conclusions. A passing synthetic gesture cannot rule out a physical
touch cancellation or an app-specific input connection problem.
