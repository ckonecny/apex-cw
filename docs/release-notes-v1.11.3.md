# APEX CW v1.11.3

Fixes from two rounds of review: Send rating, timing analysis, generator keying and the keyer settings.

## Changed
- **Send: the block percentage counts characters**, like Listen. A slip costs one character instead of the whole word; a second line shows "x of y words right at the first attempt". The Send trend starts anew.
- The key icon and the Bluetooth hint open the keyer and audio output settings on pages of their own.

## Fixed
- A keyer mode changed through the key icon now applies on every training screen. Several screens used to switch it back.
- The audio output page shows the output in use instead of "Speaker".
- Straight-key timing analysis: held keys, long pauses, words keyed on screen and an adapter recognised late no longer distort or lose the rating.
- Generated Morse: long word gaps, a stalled audio stream and stop/start in quick succession no longer drop a group or slow playback down.

## Under the hood
- One place for the native channels and engine settings, one text class for adventure and own texts (no change in behaviour).
- Android Gradle Plugin 9.5.3, Gradle 9.9.4, path_provider 2.1.7, CI action updates.
