# Screenshot tools

Helpers used to take the manual's screenshots from a real phone over adb
(`ADB` / `DEVICE` env vars override the adb path and device serial).

| Script | What it does |
|---|---|
| `ui.py` | chains UI actions: `dump`, `tap <regex>` (by accessibility label), `tapxy`, `swipe`, `back`, `text`, `wait`, `shot <file>` |
| `crop.py` | strips status/gesture bar and scales to 540 px wide (`crop.py in out [y0 y1]`) |
| `key.sh` | keys Morse through the learned paddle keycodes 113/114 (`key.sh "-.-. --.- /"`), reliable at ~8 WPM only |
| `echo_loop.py` | answers a Send (Echo) block automatically, optionally wrong on chosen words; needs Echo Prompt = Both |
| `insert.py` | (re)inserts all screenshot blocks into both manuals at fixed anchor paragraphs, with DE/EN captions — idempotent |

Workflow used (2026-09-26): theme Light, language per pass, run each screen,
`crop.py` into `../img/<lang>/<name>.png`, quantize to 128 colours (keeps the
repo small), `python3 insert.py`, `../build.sh`. Note the app settings you
change on the phone (theme, language, WPM, Echo Prompt, answer speed) and put
them back afterwards. Playing blocks writes to the phone's statistics.

v1.1.0 (2026-09-27) additions:

- **Keep the user's data clean.** All settings and statistics live in
  `shared_prefs/FlutterSharedPreferences.xml`. Install a debug build of the
  same commit (same signing key, data kept), copy the prefs out with
  `adb exec-out run-as at.oe1cko.nextcwtrainer cat shared_prefs/<file>`,
  play blocks freely, then `am force-stop` and write them back with
  `adb shell "run-as … sh -c 'cat > shared_prefs/<file>'" < file`.
  Reinstall the release APK afterwards, and take `settings3.png` on the
  release build (the debug build shows `-dirty · debug`).
- **On-screen keyboard (Hören → Tippen):** `input tap` on key centres works;
  the word played is unknown, so for the "Gesendet" shot use a two-letter
  Übungsset (e.g. `SE`) and guess — gives a realistic mix of right/wrong.
- **Touch paddles:** a single `input tap` is too short to latch in the
  iambic keyer. Hold instead: `input motionevent DOWN x y; sleep …;
  input motionevent UP x y` (holding a paddle repeats the element). Set
  Gebetempo to 10 WPM first; the Einzelzeichen-üben page and Geben use it.
- Poll `ui.py dump` for status texts ("spielt …", "Geben …", "Gesendet")
  instead of fixed sleeps; `screencap` right after keying catches
  short-lived states (✓ Richtig) that a slower dump misses.

v1.7.0 (2026-10-12) additions:

- `seed_history.py <prefs.xml>` pads a copy of the prefs with ~10 earlier weeks
  of statistics, so the progress/heatmap/detail shots show 12 weeks. Push it
  with `run-as` on a debug build, restore the original afterwards.
- Landscape shots (Morse tree): `settings put system accelerometer_rotation 0`
  and `user_rotation 1`, crop rows 100..1060 of the 2424x1080 screencap, scale
  to 1080 px wide; set rotation back afterwards.
- Phone locked or Do Not Disturb shade on top: adb taps then hit the lock
  screen. Keep the screen awake and unlocked for the whole session.
- Keying via `key.sh` is only reliable for short letters; a 100 % Echo block
  (needed for `echo_result2`) has to be keyed by hand.

v1.8.0 (2026-10-21) note: `insert.py` is stale (anchors no longer match the manuals,
and it drops every screenshot block it does not list). Do not run it; add or
move screenshot blocks in the Markdown files directly. Captions changed that way
on 2026-10-21: `settings1/2/3`, `hear_trends`, `echo_trends` (both languages).

v1.11.3 (2027-01-01), Send result shot (`echo_result`):

- With the paddle learned from an adapter, `input keyevent` (key.sh) does not
  reach the keyer. Hold the on-screen paddle instead
  (`input swipe x y x y <ms>`) and let the keyer make the dits: with a
  practice set of E and S at 10 WPM, E = 80 ms, S = 560 ms, 0.45 s between
  characters.
- `echo_loop.py` reads the screen slowly: set the think time (`echoThinkTime`)
  to 15 s and the Send speed (`echoAnswerWpmMax`) to 10 for the session.
- Turn off compact top bar and blue light filter, then restore the prefs.

