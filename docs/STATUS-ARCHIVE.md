# Status archive

Finished items moved out of `docs/STATUS.md`, kept for history. Nothing is
deleted; newest work is mostly near the top of each part. Rule: when an
item in `STATUS.md` is done, move it here (CLAUDE.md rule 13). Open feature
ideas and deferred bugs are GitHub issues (rule 12), not listed here.

## Done

- Release v1.11.2 preparation, moved 2026-11-23 (tagged and GitHub release 2026-11-10, PR #195): docs consistency check, `/code-review high` (deferred findings: issues #191–#194; Adventure word-gap clamp and two manual rows fixed), `/security-review` (no findings), GitHub Security tab empty, CI green, `flutter analyze` clean, 1167 tests pass. Play "What's new" text in `docs/PLAY-LISTING.md`. Remaining steps stay in `STATUS.md`.
- Beta v1.11.3-beta1 gate, 2026-11-23 (PR #200): docs consistency check (STATUS caught up with the v1.11.2 tag), `/code-review high` on PR #199 (one finding fixed, three left as they are, see DECISIONS.md), `/security-review` (no findings), GitHub Security tab empty, CI green, 1175 tests pass, debug build checked on the test phone.
- Training goals, 2026-10-31 (PR #165): ordered goals per training (new characters, character/word spacing, group length, speed), one suggestion step after a block (Apply / Not now 15 min / undo), "On the way to" card with goal bar and readiness bar (status word, numbers on tap), weak characters and mix-ups in one card, thresholds separate per training (Geben falls back to Hören), goal list in each ⚙ sheet, migration for existing installs, manual DE+EN. Concept with Sia, decisions in DECISIONS.md "Training goals". Checked on the test phone by the user. Screenshots: see "Manual: pending for next release" in `STATUS.md`.
- Goal settings: description texts always left-aligned, 2026-10-27 (PR #162, merged into `main`, installed on the test phone): a one-line text was centered by the `SettingsCard` Column, only multi-line ones looked left-aligned, so it depended on phone width/font size. Reported by Sia. Same PR: "÷" in the sessions text (read as "+") now spelled out, "Eine Übung", reminder text (app and manual) no longer mentions delays/on-device.
- v1.8.0 status block, moved 2026-10-25 (superseded by the v1.9.0 release): Notes: `docs/release-notes-v1.8.0.md` (1.7.1 maintenance folded in). Next: test the beta, then the release (`tools/build_release.sh v1.8.0`, APK + AAB; manual HTML/PDF and screenshots only then). Engine config per screen: `android/test/engine_config_test.dart`; shared config helper: issue #18.
- CI and security pipeline finished, 2026-10-12 (PRs #64, #74, #75, #88, #89): CI (analyze-test, build-debug, native-test as required checks), one CodeQL job for Kotlin and C++ with a single build, OSV scan with checksum, Dependabot (pub, gradle weekly, actions monthly), third-party actions pinned by hash, ruleset, Secret Protection and private vulnerability reporting, e-mail notifications for security alerts. First Dependabot round merged group by group (#76–#87); `audio_session` 0.2.4 tried alone on the test phone first. Decisions in DECISIONS.md.
- Fidelity audit of all native/engine modules against firmware V9.0, 2026-10-12 (#67, #73; tried on the test phone, OK 2026-10-12): keyer #67, generator #68, echo evaluation #69, JNI tone engine #70, audio decoder #71. Findings per module in DECISIONS ("Keyer audit", "Generator audit", ...). Koch prosign extension is issue #72.
- CI and security automation, 2026-10-12 (PR #64, merged): `ci.yml` (analyze, test, debug build), `codeql.yml` (Kotlin, C++), `osv-scan.yml`, `dependabot.yml`; first runs on GitHub all green (CI 2 min / 5 min, CodeQL both languages). Details in DECISIONS.md "CI and automated security checks". GitHub settings and `main` ruleset set up by the user the same day.
- Hören typing mode: doubled last key (#62, closed 2026-10-11, merged into `main`): `ABCC` for `ABC` repeated the group and showed a yellow/red dot while the statistics said 0 errors. `isTypedRight()` in `copy_grading.dart` now accepts the word plus repetitions of its last char; other extras stay wrong. Details in DECISIONS.md "Hören: typing mode". Reported by Sia.
- Weak characters on the Listen start page, 2026-10-09 (merged into `main`): the list was computed once in `initState` while the parent still passed the default Koch level 5, so only the first five characters counted (and were boosted). Fixed with `didUpdateWidget` in `adaptive_copy_body.dart`; test `test/weak_chars_start_test.dart`.
- Exam simulation (#42, closed 2026-10-09): receive + send, AT/DE/UK/NZ/IN/US profiles, custom profile, retries, pass forecast. Not done: KA/SK, weak chars into statistics, source verification of UK/NZ/IN/ARRL. Details in DECISIONS.md "Exam simulation".
- Weighted word lists (#53, closed), 2026-10-09: EN 3500 / DE 2500 frequency-ranked words, word language and pool size, long press on the Koch / Words chip opens its settings; merged into `main`. Details in DECISIONS.md.
- Weak characters follow the upper threshold (#51, closed), 2026-10-08: merged, in beta3.
- Decoder Chars (#52) and Learn from the mistake (#50), 2026-10-09: merged, closed, in beta4. Screenshots are on the pending list in `STATUS.md`.
- README update, 2026-10-07 (PR #45, on `main`): new features described (exam simulation, single-character practice, practice time, swapped paddles, Learn section, feature table rows); README already showed Sia's new app icon.
- Morse tree fixes, 2026-10-06 (merged into `main`): plays Ä Ö Ü and CH, CH footnote (`----` obsolete), path falls back to level 4 when leaving "Ziffern und Zeichen"; manual DE+EN updated. Retake `tree_letters.png` at release only if CH/umlauts should show. Details in DECISIONS.md.
- **v1.6.0 release (2026-10-05).** Version 1.6.0+6, tag `v1.6.0` (45fe7e4), APK + AAB via `tools/build_release.sh`, installed on the test phone. Since v1.5.0: Head copy (Sentences, #7), Q-groups (#41), Mini QSO (#40), break hint, manual beginner chapter. Manual screenshots retaken DE+EN (home, games, understand, headcopy_*, qgroups_*, miniqso_*, settings1-3, achievements), HTML/PDF built, landing page text and screenshots refreshed.
- Mini-QSO stage (#40, closed), 2026-10-05: two-station on-air dialogue (two pitches), 3 levels, questions in order of appearance, callsigns from the QSO-bot generator; the three listening modes now sit behind one games card "Verstehen" and the games list has a visible scroll bar. Concept in DECISIONS.md; screenshots are on the pending list in `STATUS.md`.
- Q-groups mode (#41, closed), 2026-10-05: 24 groups in three levels, hear a group and pick its meaning, cheat sheet, manual DE+EN, concept in DECISIONS.md. Follow-up #40 (mini-QSO) can reuse the groups and `qgTails`. Screenshots are on the pending list in `STATUS.md`.
- Bluetooth latency hint above all paddles (#9), tappable to Settings → Audio output, setting + manual DE+EN. The optional Echo-deadline shift by output latency was deliberately dropped: Bluetooth latency varies by device and AAudio doesn't report it reliably on A2DP, so a shift would be a guess, not a correction; the hint above the keys covers the real problem.
- Daily goal series (#3, closed): #30 practice log, #31 goal card and achievements page, #32 reminder, #33 spaced sessions, #34 achievements, #35 weekly review; merged into `main` (follow-up #36 open).
- Game ports (#13–#15): Trailblazer, Fox Hunt, Fight the Pileup, Radio Cave; merged and pushed 2026-10-03.
- Own texts: share from other apps (#24), 2026-10-03.
- **Interference simulation (issue #6, 2026-10-02/03).** Noise (SNR), noise
  colour, receiver filter, QRM, QSB, pitch drift and timing jitter on the other
  station's signal; settings card, presets, app bar icon (tap = on/off, long
  press = settings), manual DE+EN. Design and open question (reference screens
  also get it) in `docs/DECISIONS.md`. Built on branch
  `feature/interference-simulation`, not committed yet.
- **v1.3.0 release (2026-10-01).** Version 1.3.0+3, tag `v1.3.0` (fab962b),
  `tools/build_release.sh` → APK + AAB, installed over the debug build on the
  test phone (same upload key, data kept). Contents since v1.2.2: learning
  resources (Morse tree, character chart, links), grouped start screen
  ("Freie Modi"), statistics with detail sheet and progress tab (#16),
  adaptive straight key (#17), own texts (#8, File Player port), analyzer
  clean-up and part-file refactors. Manual: ~30 new/retaken screenshots DE+EN
  (`insert.py` extended, `.shots.wide` for landscape), HTML/PDF built for
  v1.3.0; store raw shots retaken. Own texts: pasting from the real clipboard
  and a text near the 20,000-character limit were not tried on the phone;
  follow-ups #21–#24.
- **Adaptive straight key, issue #17 (2026-10-01, stages 1-7 installed and
  checked on the test phone, not committed).** `StraightKeyDecoder.kt`
  (firmware decoder port) in `CwKeyer.tickStraight`; setting "Starttempo
  Handtaste"; measured WPM over `cw_straight_wpm` shown as disabled WPM
  controls in Keyer, WiFi Trx, Echo, Adventure, Morsel, Invaders, Char
  Practice, QSO Bot; Trx packets and Echo stats use it; Echo suggestions
  without Gebe-Tempo/spacing for Straight; manual DE+EN updated.
- **Hören: Koch unlock kept when leaving from the result screen
  (2026-09-29, installed and checked on the test phone).** Bug: an unlock earned in
  the last block was only applied by "Next block"/"Finish", not by the back
  button from the result screen. `AdaptiveCopyBody._resetToIdle` now applies
  the pending proposals when the phase is `result` (leaving = accepting what
  is shown, respecting the per-item toggles). Manual unchanged.
- **Learning resources: Morse tree + links (2026-09-29, installed and checked
  on the test phone, not committed).** Home tile "Lernressourcen" (own group
  "Lernen") → hub → interactive Morse tree (tap = plays at the set pitch and
  Listen wpm, path lights element by element; dit edges dotted, dah edges
  thick solid; landscape allowed on this screen only; "Ziffern und Zeichen" adds
  level 5, centred, scrolls sideways) and a links page (Heinz playlist, LCWO,
  VBand, Morserino; opens in the browser, checked: YouTube app opens). New
  dependency `url_launcher` (BSD-3). Manual chapter "Lernressourcen/Learning
  resources" (DE+EN) and home table updated. Analyze clean, tests pass. The
  home screen now scrolls on the test phone (8 cards). Character chart added as the
  second tile (installed and checked on the test phone: tiles, lit elements). Debug APK on the phone is re-signed with the upload key
  (apksigner from Android Studio's JDK), like before.
- **v1.2.2 release (2026-09-28).** Nav bar fix (below). First release
  signed with the upload key: `build_release.sh` now ran end-to-end (APK +
  AAB); it had to get its own Gradle home outside `$HOME` because the AAB
  recorded Gradle-cache paths (DECISIONS "Play Store preparation"). Doesn't
  install over v1.0.0–v1.2.1 (debug key) — uninstall first; release notes
  say so. No screenshots retaken (none pending); manual rebuilt for v1.2.2.
  Test phone migrated with its data: backup via `run-as` (shared_prefs +
  files/adventure), uninstall, debug APK re-signed with the upload key
  (apksigner), restore via `run-as`, v1.2.2 installed over it.
- **Nav bar overlap fix (2026-09-28, installed on the test phone).** Report
  from a Fairphone 6 (Android 16 / /e/OS, 3-button navigation): the nav bar
  covered the bottom row (Hören start buttons). Android 15+ forces
  edge-to-edge; most screens didn't keep clear of the bottom inset. Fixed
  once for all routes in `main.dart` (see DECISIONS "System bar insets").
  The 3-button case was confirmed working (user).
- **Positioning + store graphics (2026-09-28).** README and manual intro
  (DE+EN) rewritten: app first, Morserino-32 credited after (see DECISIONS
  "Positioning"). Play graphics generated by `store/make_graphics.py`
  (icon, feature graphic, 7 framed screenshots per language from
  `store/raw/`, dark theme).
- **Play Store prep, code side (2026-09-28, debug build installed on the
  test phone, starts fine).** Upload-key signing via gitignored
  `key.properties`, `build_release.sh` builds APK + AAB, 32-bit ARM dropped
  (was shipped without libcw_audio → crash), targetSdk 36 and 16 KB
  alignment verified. Manual: Android 8.0+ / 64-bit requirement (DE+EN).
  See DECISIONS "Play Store preparation". `build_release.sh` ran end-to-end for v1.2.2.
- **Repo public (2026-09-28, user request).** Needed for GPL-3.0: APK
  recipients must be able to get the source; the licence page links to the
  repo. Checked without login: repo, LICENSE, v1.2.1 release page, APK, PDFs
  and source zip reachable. History scanned for credentials/keys before: none.
- **v1.2.1 release (2026-09-28).** Author credits and "Danke" row in
  Settings → Info, GPL-3.0 licence page (Lizenzen), licence guard test,
  custom Koch default credited. APK built with `tools/build_release.sh`;
  only `settings3.png` (DE+EN) retaken, the one screen that changed. Manual
  release steps rewritten in `manual/README.md` (screenshots from the tagged
  build; `build.sh` no longer counts `img/` changes as dirty).
- **Author credits (2026-09-28, installed on the test phone).**
  Settings → Info: "Entwickelt von: Christian Konecny, OE1CKO" and a
  "Danke" row (Morserino-32 OE1WKL, icon Sia OE1LMR, Zork Infocom). Manual:
  author on the title page, edition block and PDF metadata, one sentence in
  "Woher die App kommt"; Info table updated (DE+EN). README: byline and
  credits.
- **Licence guard (2026-09-28, installed on the test phone).** CLAUDE.md
  rule 11 (check every outside thing against GPL-3.0-or-later, warn the user
  if incompatible, keep licence references current) and
  `test/license_compat_test.dart` (pub packages, assets, Gradle libraries).
  SoLoud (zlib) added to the licence page, README and manual (DE+EN).
- **No local identifiers online (2026-09-28).** Device serial removed from
  all tracked files (now in gitignored `CLAUDE.local.md`); local git hooks
  block serial, home path and user name (`tools/githooks/`); release APKs are
  built with `tools/build_release.sh` from a clone under /tmp, so they carry
  no Mac path. v1.1.0 and v1.2.0 APK assets rebuilt that way and replaced on
  GitHub; the v0.1.0 debug APK asset (Mac/pub-cache paths) deleted.
- **Licence: GPL-3.0 (2026-09-28, installed on the test phone).** Root
  `LICENSE` (GPL-3.0 text, identical to the firmware's), README "License"
  section, Settings → Info → "Lizenzen/Licences" opens Flutter's licence
  page with the app's GPL (+ Morserino-32 credit), Zork MIT licence plus a
  trademark/non-affiliation note, and the OFL texts of both fonts
  (`lib/licenses.dart`, `test/licenses_test.dart`). Manual Info section
  (DE+EN) explains it. Licence page chrome is English (no Material
  localisations in the app).
- **Custom Koch default credited (2026-09-28, docs only).** The default
  custom sequence is the order of the YouTube course by "Heinz – just me";
  named with the playlist link in the manual's Koch-sequence section (DE+EN),
  README credits and DECISIONS.
- **v1.2.0 release (2026-09-28).** New app icon (design by Sia, the user's
  friend; adaptive + legacy icons built by `android/tool/icon/make_icon.py`,
  checked in the phone's app drawer). Games page order: Morse Invaders,
  Text-Adventure, Morsel, Memory Chain (home tile subtitle follows). All
  screenshots on the pending list retaken DE+EN, new adventure shots
  (selection, game, map ×3, help, settings ×2, saves) added via
  `manual/tools/insert.py`; manual HTML/PDF rebuilt.
- **Text adventure follow-ups (2026-09-28, user requests), user-tested OK.** Help sheet ends with "Worum es geht" (story, goal, points,
  moves, death per part); Text (eye) button toggles and hides the answer
  again for a replay; "Stopp" → Pause / Weiter (resumes at the word); whole
  map warns every time with "Nicht mehr fragen", switch back on in
  Einstellungen → Karte. Nochmal: tap = sentence, hold = whole
  answer; tapping a word plays only that word; sentence/word end paused (help section "Abspielen"). Tests + manual DE+EN updated.
- **Text adventure step 5 (2026-09-28): Zork II / III solution tests and
  maps, built and installed on the test phone; user-tested OK.** `zork2_walkthrough.txt`
  (400/400) and `zork3_walkthrough.txt` (Treasury, 7/7) in
  `zmachine_test.dart`. Found and fixed an interpreter crash in Zork II
  (Wizard's "Fantasize" writes into static memory → writes outside dynamic
  memory are dropped, see DECISIONS). Maps for Parts II (86 rooms) and III
  (89 rooms, museum copies labelled 948/776/777); map tests now cover all
  three parts. Manual DE+EN updated.
- **Text adventure step 4: map for Zork I (2026-09-27), user-tested OK.** 🗺 in the game
  screen's title bar → map page: "Besucht" (visited rooms + walked paths,
  default) and "Ganze Karte ⚠" (all 110 rooms, unvisited grey, warning once
  per part); pinch-zoom, starts on the current room, ⌖ recenters; dashed =
  up/down, arrow = one way, blue notes for distant links. Layout
  `assets/zork/zork1_map.json`, checked with `tool/zmap_svg.dart`
  (SVG render). Walked paths saved with every save, undone with ↶. Tests in
  `test/zmachine/adventure_map_test.dart` + two widget tests. Zork II/III:
  no map button until their layouts exist (step 5).
- **Text adventure step 3: keying commands (2026-09-27), built and
  installed on the test phone, user-tested OK.** Touch paddles / straight key (keyer mode
  from the keyer settings) or hardware paddle; decoder line with the
  character being keyed in orange; word end 2 × IC + 1 + IW/8 dits at the
  new "Geben" speed (default "like listening"); `<AR>` sends, optional K
  as its own word, or button only (setting "Abschicken mit"); `<ERR>` and
  "⌫ Wort" delete the last word, "✕ Zeile" clears; keying stops playback;
  setting "Eingabe" Paddle (default) / Tastatur. Widget tests cover the
  keyer config, `<AR>`, K, `<ERR>`, button-only and a 360×640 @1.3 layout.
  Manual DE+EN updated.
- **Text adventure Zork I–III, steps 1+2 (2026-09-27), built and installed
  on the test phone, user-tested OK.**
  Concept + mockups (private artifact):
  https://claude.ai/artifact/72w1sXjGBDmTx6TG4a4qVa; decisions in
  DECISIONS.md ("Text adventure"). Story files from historicalsource
  (MIT, `android/assets/zork/`). Own Z-machine v3 interpreter
  (`lib/zmachine/`); `test/zmachine/zmachine_test.dart` plays a full Zork I
  solution to 350/350 plus save/restore/undo/restart; Zork II/III start
  and take commands. Games hub card "Text-Adventure" → selection
  (continue / saved games / new) → game screen: status line, transcript,
  CW output of the newest answer with word highlight and follow-scroll,
  banner shown but not played, ↻ Nochmal (long press: sentence), tap a
  word to play from there, Stopp, Text, ↶ Zug (20), speed strip + sheet
  (10–60 WPM, 3–45 / 6–105 dits, first values from the Hören profile), ⚙
  CW-Umfang / Text zeigen / Raumbeschreibungen, ? command overview,
  autosave + own saves (menu, in-game SAVE/RESTORE), restart, end panel.
  Input: on-screen keyboard only (␣ = space). Manual DE+EN section
  "Text-Adventure". Checked on device: new game (banner muted, words appear
  after playing), command I, undo button, menu save, saved-games list.
- **System font size capped at 1.3 + layout fixes for large fonts
  (2026-09-27), user-tested OK.** User
  report: at Pixel font step 5 the "Nächster Block" button text overflowed,
  the typing view broke, the Gesendet overview hid that it scrolls, and the
  "Auf dem Weg zu" lists overflowed. Fix: global cap (DECISIONS.md "System
  font size: capped at 1.3"), `NoTextScale` for keyboard/Koch tiles,
  fixed heights × `textScaleOf`, shrink-to-fit `AppButton`, `ScrollHint`
  (scrollbar + fade) on overview/result/home, home cards scroll when too
  tight, "Auf dem Weg zu" as chips (sorted, max 10 per list, "+N weitere").
  New test `test/text_scale_test.dart`. User-checked OK at font steps 4
  and 5. Follow-up: Android "Anzeigegröße" (display size) is now ignored
  (density pinned to the device default in `MainActivity`) — installed on
  the test phone, user-tested OK (phone runs display size 356 dpi vs.
  stock 420, so the app now looks larger than before).
- **Fix: practice-set "N eindeutige Zeichen erkannt" lagged one edit behind
  (2026-09-27), built on top of 6e18eb7 and installed on the test phone,
  user-tested OK.** The Hören
  and Geben start pages (`generator_screen.dart`, `echo_trainer_screen.dart`)
  updated `_practiceChars` in `onPracticeCharsChanged` without `setState`, so
  the `CharsetHeader` count label only refreshed on some later unrelated
  rebuild. Now wrapped in `setState`. The ⚙ sheet
  (`training_settings_sheet.dart`) already did this and was fine. To check
  on device: Übungsset, type/delete characters, the count follows every
  keystroke.
- **Hören typing: steady layout (2026-09-27), built and installed on
  the test phone, user-tested OK:** the middle of the typing view no
  longer jumps when a group's result appears — progress dots sit in fixed
  16×16 cells (the bigger "current" dot used to shrink the row), the
  earlier-attempts slot has one fixed height sized for the solution list
  (18 px × attempts per word), and the cursor keeps its 2 px slot (transparent)
  in the result states.
- **Koch unlock preview + Invaders hint (2026-09-27), built and installed
  on the test phone, user-tested OK:** the 🔊 on the result screen's
  "Neues Zeichen freigeschaltet" row now opens the same tile as tapping a
  Koch character (character + code lighting up, played three times at the
  Hören WPM, tap cancels) via `showCharPlayback`/`playCharThrice`, instead
  of playing it twice without visuals. AdaptiveCopyBody drops its own
  `_genSub` meanwhile so the tile's shared `cwGenEvents` listener gets the
  element events. Morse Invaders Koch hint: "(Echo Trainer)" removed, EN
  "The Send lesson". Manual DE+EN updated.
- **Release v1.1.0 (2026-09-27):** tag `v1.1.0` on 117027c (versionName
  1.1.0, Build 51); release APK built from the tag and installed on
  the test phone. Manual screenshots retaken per the pending list, both
  languages (light theme), plus new `hear_type`, `hear_type_retry`,
  `hear_type_sent`, `char_practice`; `insert.py` synced with the current
  captions/anchors; HTML/PDF rebuilt. The phone's own prefs/statistics were
  backed up before and restored after (see `manual/tools/README.md`).
- **Hören typing mode (2026-09-27): built and installed on the test phone,
  user-tested OK (incl. correct answer and result page).** Concept + mockups (private artifact):
  https://claude.ai/artifact/733FKS7KDyoeJyiu1nmctd; decisions in
  DECISIONS.md ("Hören: typing mode ..."). Two start buttons Papier/Tippen
  (`generator_screen.dart`, last used highlighted, profile `copyMode`);
  `CwKeyboard` (`lib/ui/widgets/cw_keyboard.dart`); per-word flow, retry,
  pass, pre-marked "Gesendet" in `adaptive_copy_body.dart`; grading
  `lib/content/copy_grading.dart` (+ unit tests); ⚙ Ablauf: Versuche pro
  Wort (1–3, default 2), Vibration; spacing suggestions change only the char
  gap in this mode. Manual DE + EN updated. Checked on the device: keyboard
  with active/inactive keys, typing during playback, wrong → replay with
  "Versuch 2 von 2", pass during playback → solution, "Gesendet" with typed
  attempts, back to start. Correct answer (✓) and result page confirmed by
  the user.
- Hören + Geben: listening speed also starts at 10 WPM (was 5); stored
  lower values are raised. Verified on the test phone (Geben Hören slider
  leftmost = 10). Keyer/Trx/QSO Bot/games unchanged (5–60).
  Speed sliders (Hören page, Geben Hören/Geben) drawn without step dots and
  with equal value-column width, so both Geben rows look the same.
- Geben: Gebetempo (answer speed cap) now starts at 10 WPM instead of 5
  (start page slider, ⚙ sheet, result stepper); leftmost notch = "wie
  Hören"; old values below 10 are raised. Manuals updated. Verified on
  the test phone (start page slider: leftmost = wie Hören, next notch = 10).
- Geben: the answer's word end now follows the Geben profile's spacing, as in
  the firmware (2·IC + 1 + IW/8 dits; straight key IW + 1), instead of a fixed
  6 dits. User report: group length 2 scored after the first character.
  Settings hint and both manuals updated. Built and installed on
  the test phone (2026-09-27); user confirmed it works.
- CW Keyer: all 5 modes, decode-to-text, CurtisB timing, AutoChar Spacing.
- CW Generator + Koch Trainer: all content modes, LICW Carousel, Random
  Groups, Practice Set/Boost, weighted callsign generator.
- Echo Trainer: standalone + Koch-nested, adaptive speed, repeat/reveal flow,
  Max # of Words.
- Settings: WPM, pitch/softness/shift, spacing, Koch sequences, DE/EN UI,
  theme, pinch-zoom text size.
- Native engine (Kotlin CwGenerator/CwKeyer + C++ AAudio sidetone) is a
  shared singleton synced from each screen's own entry point.
- Audio output device handling: auto-detects USB/Bluetooth connect and
  disconnect while running (no more app restart needed to pick up the new
  device), plus a manual Auto/Speaker/Wired-USB/Bluetooth picker in Settings.
- README + docs/PORTING-MAP.md keep the firmware comparison; canvas artifact
  has the full per-preference audit (not duplicated here).
- **Project renamed "Morserino Mobile" → "Next CW Trainer" (2026-09-23):**
  app label/title, Dart package (`morserino_mobile` → `next_cw_trainer`),
  Android package/applicationId (`at.oe1wkl.morserino_mobile` →
  `at.oe1cko.nextcwtrainer`, incl. JNI symbol names and MethodChannel/
  EventChannel names), GitHub repo (`ckonecny/morserino_mobile` →
  `ckonecny/next_cw_trainer`), and local project folder (`~/morserino_mobile`
  → `~/next_cw_trainer`) all updated. README/CLAUDE.md/docs now spell out
  that this project has no connection to Willi Kraml/OE1WKL beyond reusing
  algorithms/training logic read out of the firmware source. Old app
  (`at.oe1wkl.morserino_mobile`) uninstalled from the test phone, new one
  built and installed successfully.

- **WiFi Trx (2026-09-23), first version, installed on the test phone, later
  tested against real servers (see below):** new home card "WiFi Trx". One
  endpoint (name or IP, default `cq.morserino.info`, empty = broadcast),
  connect/disconnect, receive (word-by-word playback at the sender's WPM +
  RX/TX log), send via keyer/touch paddles (per word) or typed text, macros
  CQ / Call+Name / `:usr`. New prefs in Settings > WiFi Trx: Callsign, Name.
  Uses system WLAN/mobile data (no SSID/password). See DECISIONS.md.
  *(2026-09-25: the macros no longer exist in `wifi_trx_screen.dart`, and
  Callsign/Name were never read anywhere, so both prefs and the Settings >
  WiFi Trx section were removed; see "Dead-code cleanup" below.)*
  Next: test against cq.morserino.info (registration "hi" @20 WPM assumed
  from the chatserver README, not verified against that exact server),
  multiple endpoints (add/edit/delete), maybe a foreground service.

- **User manual (2026-09-26):** `manual/` with German and English manual
  (Markdown sources, built HTML + PDF via `manual/build.sh`, ~38 pages each),
  written from the current code: all trainings, games, settings with
  ranges/defaults, and a full chapter on how the adaptive mode decides.
  CLAUDE.md rule 10 added: keep both languages current with every
  user-visible change. Screenshots added 2026-09-26 (32 per language,
  light theme, taken on the test phone via `manual/tools/`); manual now ~45
  pages. Three text corrections found while shooting (Send speed sliders,
  Memory Chain's own Koch lesson, decoder settings icon).

- **Koch character tap → playback tile (2026-09-27), installed and checked
  on the test phone, user-tested OK:** Sia's suggestion. Tap on a Koch
  character in Hören/Geben plays it 3× with a centered tile (screen dimmed)
  showing the character and its code; each element lights up while it
  sounds, reset per repetition, tile closes itself; a tap anywhere or Back
  cancels at once (native `stopOne`, which unlike `stop` leaves the keyer
  alone). Long press opens the
  echo drill. The Anhören/Mit Echo üben bottom sheet is gone. Native
  generator now emits `elementOn`/`elementOff` events per dit/dah (see
  DECISIONS.md "Element events"). Verified on device: sync, auto-close,
  long press, tap/Back cancel, replay after cancel, and a Hören block
  started afterwards still advances. The row now shows the whole Koch
  sequence; characters beyond the lesson are dimmed but still tappable /
  long-pressable (user request, verified on device).
  Long press now opens a new `CharPracticeScreen` instead of the Echo
  Trainer's fixedTarget drill: same tile, replays in a loop after a pause
  set via the gear icon (own pref, 1–20 s, default 4 s); keying back is optional with right/wrong
  feedback, silence just replays, no counting, no statistics (user request).
  Verified on device: correct/wrong feedback, replay after answer, replay
  after silence (2 s pause measured as ~3.2 s cycle incl. playback), locked
  character, gear sheet. The Echo Trainer's old `fixedTarget` mode was
  removed; a Geben session was re-checked on device afterwards.

- **UI terminology pass (2026-09-27), installed on the test phone, user-tested OK:** triggered by Sia's feedback ("Gruppen-Länge" vs "Wörter pro
  Block" for the same unit). Glossary + style rules in DECISIONS.md ("UI
  terminology glossary"). Firmware menu names are now translated instead of
  copied (Interchar Spc → Zeichenabstand/Character spacing, Random Groups →
  Zeichen für Gruppen/Group characters, Echo Prompt → Vorgabe/Prompt, Boost
  Practice → Übungsset bevorzugen, Koch Sequence, Output Case, Length Calls,
  Calls Region, Theme, Forever …); manuals got a "Morserino-Begriffe" /
  "Morserino terms" mapping table instead. Counters and settings say
  Gruppe/group for Random content and Wort/word otherwise (Hören block
  counter + marking title, Echo counter, "… pro Block", "Nach jeder
  Gruppe/jedem Wort anhalten"). Unified: Gebetempo/sending speed, Hörtempo,
  Bestenliste, "8 Dits" (was "8 Punkte"), call sign spelling, English
  sentence case, American spelling. Hard-coded English removed from WiFi
  Trx (dialogs, status, buttons), QSO Bot Start/Stop, Echo/Hören START/STOP,
  Invaders GAME OVER, touch KEY. Stale "Adapt. Rand."/"Adaptive Copy"/"Koch
  Trainer" mentions in the statistics texts rewritten. Memory Chain showed
  "NEUE BESTZEIT" although it scores chain length; now a neutral "neu in der
  Bestenliste – Platz n" shared by all three games (Invaders now shows the
  rank too). Both manuals updated.

## Working / verified on device
Everything above, tested on the test phone.

## Next steps — text adventure (user go-ahead 2026-09-27, one per session)
1. ~~Step 3: keying commands~~ done 2026-09-27 (see Done).
2. ~~Step 4: map~~ done for Zork I 2026-09-27 (see Done).
3. ~~Step 5: Zork II / III solution tests + maps~~ done 2026-09-28.
4. **User testing** of steps 3–5 (keying, maps); then commit.

## Next steps — requested by user (2026-09-23), to be done one per session
1. ~~Output Case lower/UPPER setting not applied in Adaptive Copy mode.~~
   **Done, user-confirmed working on-device (2026-09-23).**
2. ~~Change default Custom Koch Sequence.~~ **Done, user-confirmed working
   on-device (2026-09-23)** — needed a second fix, see below.
3. ~~Change InterCharSpc/InterWordSpc defaults to 28/40.~~ **Done,
   user-confirmed working on-device (2026-09-23).**
4. ~~Couple the InterCharSpc/InterWordSpc sliders.~~ **Done, user-confirmed
   working on-device (2026-09-23).**
5. **Simplify the Adaptive Copy error-marking flow after a block.** Currently
   fiddly; user wants: tap the word that had an error → that word's
   characters are shown individually → tap the wrong character(s) in it →
   back out to the block overview, which then shows the marked/wrong
   characters highlighted in place. Needs a new per-word drill-down screen/
   state in `adaptive_copy_body.dart`'s result/marking flow, replacing
   however errors are currently selected there. **Done/obsolete, user-confirmed 2026-09-25.**
6. ~~Weak-character boost after a single miss is far too aggressive.~~
   **Done (2026-09-23), installed on-device, user-tested OK.**

**2026-09-23, follow-up to item 1 — user-confirmed working on-device:**
lower/UPPER Output Case now also applies to raw-character chip displays it
had missed — the Koch Trainer/Echo Trainer start screens' active-sequence
row, the Koch Trainer weak-characters chips, the Koch level preview in
Settings, and the Preview Char picker sheet. Fixed: `generator_screen.dart`
gained its own `_displayChar()` helper (mirroring `AdaptiveCopyBody`'s)
applied to its weak-chars chips and `_PreviewCharSheet`; `_KochCharsRow`
(duplicated in `generator_screen.dart` and `echo_trainer_screen.dart`) and
`_KochLevelPreview` (`settings_screen.dart`) each gained an `outputCase`
param threaded from their screen's own `_outputCase` field.

**2026-09-23 session: items 1, 2, 3, 4, 6 implemented, `flutter build apk
--debug` succeeded and installed on the test phone.** User confirmed on
first on-device check: output case (1), InterChar/InterWord defaults +
coupling (3, 4) all working. Custom Koch Sequence default (2) was **not**
visible — Settings field stayed empty and Koch Trainer's Custom set still
drew what looked like a random sequence. Root cause: the `??` fallback only
fires on `null`, but this already-installed app had persisted the *old*
default (`''`) as a real stored value in an earlier session, so the new
code default was unreachable. Fixed by treating an empty stored string the
same as absent in all three load sites — see docs/DECISIONS.md "Changing a
`?? default` doesn't reach a pref already persisted as ''" — rebuilt,
reinstalled. Details of the original
changes:
1. `AdaptiveCopyBody` now loads the `outputCase` pref (same key Settings/
   Generator use) and applies it via a new `_displayChar()` helper to every
   place a raw character reaches the screen: the revealed-groups tiles, the
   marking grid, the weak-characters chips, and the Koch-unlock suggestion
   label. Underlying data (comparisons, `charTypeColor`, wrong-position
   keys) stays uppercase internally — display-only change.
2. Default Custom Koch Sequence changed from `''` to
   `esno0tqr5ucd9al8ix1myj7h4gvkfz3b.6/w2p?` in all three places it's loaded
   (`settings_screen.dart`, `generator_screen.dart`,
   `echo_trainer_screen.dart`) plus their field initializers.
3. `_interCharSpace`/`_interWordSpace` defaults changed from 3/7 to 28/40 in
   `settings_screen.dart` and `generator_screen.dart` (field initializers +
   `getInt(...) ?? ...` fallbacks). Left the native `CwGenerator.kt`/
   `MainActivity.kt` 3/7 fallbacks alone — those mirror the firmware's own
   documented defaults (`MorsePreferences.cpp` comment) and are always
   overridden by whichever screen pushes its config on entry anyway (rule
   2), so changing them would be a fidelity regression, not a UI default.
4. `settings_screen.dart`'s Interchar Spc / InterWord Spc sliders now cross-
   clamp each other's `onChanged`: raising Interchar Spc above the current
   InterWord Spc carries InterWord Spc up with it; lowering InterWord Spc
   clamps it at the current Interchar Spc instead of going below. Kept as
   two separate sliders (not a single `RangeSlider` like the threshold pair)
   since their min/max/units genuinely differ (3–45 vs 6–105 dits).
6. `AdaptiveCopyBody._startBlock()`'s auto-boost for weak characters now
   pushes `boostLevel` 1 (Moderate, 3 draw attempts) instead of 2 (Strong, 8
   attempts) — see `docs/DECISIONS.md` for the reasoning. Scoped to Adaptive
   Copy's automatic boost only; `generator_screen.dart`'s manual Koch
   weak-chars panel (Classic mode) still uses Strong, unchanged, since that
   wasn't part of this request.

## In progress: Trainings-Umbau Hören/Echo/Einstellungen (2026-09-23)
Phased rollout, one phase at a time: spec → user approval → implement →
install → user test → next phase. **Entry point for every session on this:
`docs/archive/training/README.md`** (phase table + status + spec template); target
picture: `docs/archive/TRAINING-CONCEPT.md`. Current: **Phases 1 and 2 done and device-tested 2026-09-25; Phase 3 done and device-tested (3a–3e); Phase 4 (char stats split hear/echo, 📊 in each training) done and device-tested; Phase 5 (block flow + result page in Echo, display only; `docs/archive/training/P5-echo-bloecke.md`) done (5a–5c device-checked stepwise; no full testplan, user decision 2026-10-01); Phase 6 (adaptive suggestions in Echo block flow; `docs/archive/training/P6-echo-vorschlaege.md`) done, 6a–6d device-checked stepwise, no full testplan; Phase 7 (Koch as char set, start page with Hören/Geben, classic flow removed, unified practice view; `docs/archive/training/P7-zeichenvorrat-startseite.md`) implemented 7a–7g and device-checked stepwise, no full testplan); next: Phase 8 (extras: Reaktionszeit, Trend, Verwechslungspaare, paddle choice Wiederholen/Weiter in the Hören block view) (P2 spec: `docs/archive/training/P2-trainingsprofile.md`)
approval** (`docs/archive/training/P1-echo-grundlagen.md`): fixes Echo Trainer never
pushing spacing/Practice Set/Boost to the generator and never setting the
keyer WPM (rule 2), adds a firmware-style answer speed cap ("Gebe-Tempo"),
(Adaptive Speed deliberately untouched until phases 5/6).

## In design: Adaptive Copy Mode
New listen-and-copy-on-paper mode with per-character stats driving
speed/spacing/Koch-level adaptation. Not a firmware port — net-new concept.
Design decisions, build order, and open points: see `docs/ADAPTIVE-COPY.md`.
Done so far: `char_stats.dart` (shared per-character stats store, Echo
Trainer's "Adapt. Rand." runs on it), the Koch Trainer UI skeleton
(Classic/Adaptiv toggle + send→reveal→mark→result flow, tested on device),
`adaptive_copy_engine.dart` (pure-Dart EMA-based tempo/unlock decision
logic, unit tested), the "Adaptive Mode" settings section in
`settings_screen.dart` (4 threshold sliders, persisted), and wiring the
engine into `AdaptiveCopyBody._finishBlock()` (spacing/char-speed steps and
Koch-level unlock computed after each block), and a result-screen override
UI (`_SuggestionRow`) letting the user accept/reject/adjust each proposal
before it's applied on "Finish"/"Next Block", rather than it landing
automatically. Built and installed on the test phone.
**Run through a real multi-block session on-device and confirmed working**
(unlock, tempo/spacing step, override controls). Since then, fixed a unlock-
threshold trap (100% high threshold was unreachable), a "spacing widened:
X→X" no-op notice, switched the "weak characters" display from this-block-
only to the character's lifetime EMA, and added the ability to tap weak
characters on the result screen to include/exclude them from a boosted draw
in the next block (reuses the existing Practice Set/Boost mechanism). See
docs/ADAPTIVE-COPY.md "Flagged TODOs" for details on each.

**This session (2026-09-22):** brainstormed two more on-device reports with
the user, agreed on an approach for each, then implemented and installed
both (see docs/DECISIONS.md for the reasoning behind each choice):
1. Spacing-tighten/char-speed-up proposals no longer fire off a single good
   block (`AdaptiveCopyEngine.recordBlock()` now needs
   `spacingUpConsecutiveBlocks` = 2 consecutive high-EMA blocks,
   `adaptive_copy_engine.dart`), and are suppressed entirely while
   `kochLevel < activeKochChars.length` (still working through the Koch
   sequence), not just in the single block that unlocks a character
   (`AdaptiveCopyBody._finishBlock()`). Spacing-down (widen) and the manual
   +/− spacing stepper are both unaffected — no new Settings toggle.
2. The Koch-unlock suggestion row now has a "hear it" speaker icon
   (`_previewNewChar()` in `adaptive_copy_body.dart`) that plays the
   just-unlocked character in place, twice, without leaving Adaptive Copy.
3. Ported the firmware's Koch character weighting (`Koch::getRandomChar()`,
   "last third of chars learned a bit more often") into
   `CwGenerator.kt randomKochChars()`, which had been drawing uniformly — a
   genuine fidelity gap. This also means the newest/least-practiced
   character now naturally comes up more often, addressing the user's
   request for that without any Adaptive-Copy-specific boost code. Affects
   Koch generation generally, not just Adaptive Copy.

Engine test updated for the new hysteresis behavior + two new hysteresis
tests (`adaptive_copy_engine_test.dart`), all passing. `flutter build apk
--debug` + install succeeded on the test phone. **Confirmed working
on-device** through a real session — user reported "funktioniert super".

**Previous session (2026-09-21):** two more on-device reports acted on — (1) a
manual "ABSTAND ANPASSEN" spacing control (−/+ steppers on
`interCharSpace`/`interWordSpace`, independent of the engine's own
suggestions) now always shows on the idle/start screen and every result
screen, not just when the engine happens to propose a spacing change; (2) a
block that unlocks a new Koch character no longer also proposes a spacing-
tighten/char-speed-up in that same block (`_finishBlock()` in
`adaptive_copy_body.dart`) — a new character alone is enough to absorb at
once, per user feedback ("wird mir das zu schnell"). Both built/installed on
the test phone, exercised through a real session since. Also confirmed
(not a bug): a block with 2 errors can still trigger a spacing-tighten
suggestion — intended EMA-smoothing behavior, not a bug; see
docs/ADAPTIVE-COPY.md "Also investigated this session, not a bug" for the
full explanation and an open (declined-so-far) offer to add a stricter
no-speedup-after-error rule.

## Koch Trainer / CW Generator GUI cleanup (this round)
Implemented the setup-screen decluttering flagged below, plus a round of
requested layout/readability fixes to `generator_screen.dart` and
`adaptive_copy_body.dart`:
- **Setup-screen declutter:** content-mode selector (Random/Abbrevs/Words/
  Mixed), Learn New/Preview/Practice Echo, and the Classic/Adaptiv toggle
  are now hidden while a block/session is actively running (Classic:
  `_running`; Adaptiv: `AdaptiveCopyBody` reports its own idle-vs-active
  phase back via a new `onActiveChanged` callback, since that state lives
  inside the child widget).
- **Back button during practice:** the app bar back arrow now goes through
  `PopScope`/`Navigator.maybePop`; while a block/session is active it
  returns to this same screen's setup/start state (Classic: stops the
  session; Adaptiv: resets `AdaptiveCopyBody` to idle via a new
  `AdaptiveCopyController`) instead of leaving the screen. Only pops for
  real when nothing is running.
- **1s "get ready" pause:** both Classic's Start button and Adaptiv's
  "Start Block" now wait one second (declutter already applied, so the
  screen is already calm) before anything actually plays.
- **Koch Trainer start-screen weak characters:** the (otherwise empty)
  output box on the Koch Trainer's start screen now shows the lifetime-weak
  characters (same `weakCharsLifetime()` helper in `char_stats.dart`, now
  shared with `AdaptiveCopyBody`) with tap-to-exclude chips; the resulting
  set is pushed as `practiceChars`/`boostLevel` when Start is pressed, and
  restored to the Settings-persisted values on dispose (shared-singleton
  rule).
- **Revealed-groups layout:** `AdaptiveCopyBody`'s "Sent" review screen
  replaced a single left-stuck column with a centered, wrapping grid of
  fixed-width tiles that uses the whole middle area, still scrollable if it
  overflows.
- **Character-type coloring:** letters/digits/other (punctuation, prosign
  tokens) are now colored with three distinct theme colors (`accent`/
  `info`/`accentPurple`, via a new `charTypeColor()` helper in
  `util/char_color.dart`) in the Classic log display, the Adaptiv review
  grid, and the marking screen (correct chars only — wrong stays red).
Built and installed on the test phone earlier this session; exercised
live on-device through several Koch Trainer/Adaptiv sessions during this
session's debugging with no problems noticed —
user said it "sieht gut aus bis hier her" (looks good so far). Not a
per-change checklist verification, just general confirmation nothing broke.

## UI polish: dark-theme contrast, effective WPM, Koch coloring, Character Statistics screen (2026-09-23)
Series of on-device UI reports acted on this session, all built and
installed on the test phone, user-confirmed working:
1. **Dark-theme contrast fix:** Adaptive Copy's status line and "Abstand
   anpassen" spacing block were using `c.textDisabled` (near-invisible on
   dark background) for text meant to be read. Swapped to `c.textMuted`
   everywhere this pattern showed up (status line, spacing control, weak-
   chars section, Koch Trainer panels) — see docs/DECISIONS.md.
2. **Effective (Farnsworth) WPM:** new `{ewpm}` figure derived from char WPM
   + inter-char/inter-word spacing (`50 * charWPM / (31 + 4*ic + iw)`),
   shown next to the raw WPM in the shared status-line strings
   (`gen_status_line`/`ac_status_line`) on the Adaptive Copy result + idle
   screens and both Koch Trainer start-screen variants (Classic and
   Adaptiv). Net-new feature, no `reference/` equivalent — see
   docs/DECISIONS.md.
3. **Larger text on the Adaptive Copy result screen** (status line,
   suggestions, spacing control, weak-chars section all bumped, big "100%"
   left as-is) via a new `scale` parameter on the shared widget-builders,
   reused for the Koch Trainer's Classic and Adaptiv start screens once
   those needed the same treatment.
4. **Koch-sequence digit coloring:** the active-characters row (`_KochCharsRow`,
   duplicated in `generator_screen.dart` and `echo_trainer_screen.dart`) now
   colors digits differently from letters via the existing `charTypeColor()`
   helper, matching the rest of the app instead of a flat single color.
5. **New Character Statistics screen** (`lib/ui/char_stats_screen.dart`,
   linked from Settings → Adaptive Mode → "Zeichen-Statistik anzeigen"):
   lists every active Koch character's attempts/occurrences floor, lifetime
   error rate, and unlock-readiness, sorted least-ready-first. Added after
   diagnosing a user report ("next character never unlocks despite lots of
   correct reps") that turned out not to be a bug — see docs/DECISIONS.md
   "Adaptive Copy's per-character unlock gate" and docs/ADAPTIVE-COPY.md
   "Also investigated this session, not a bug (2026-09-23)" for the full
   on-device diagnosis (pulled `charStats` off the test phone directly).
6. **Dark-theme Switch styling:** the Settings screen's toggle switches had
   a near-white off-state thumb and track outline that didn't follow the
   theme (Material 3 defaults, not previously overridden). Added
   `inactiveThumbColor`/`trackOutlineColor` to `_ToggleRow`'s `Switch` — see
   docs/DECISIONS.md.

## Backlog (leftover: TODOs from writing the manual)
### TODOs from writing the manual (2026-09-26), handled separately
- [x] **Listen "Words per block" default mismatch (bug):** *(fixed
  2026-09-26: `_blockSize` now `maxWords == 0 ? 10 : clamp(1, 50)`, same as
  Geben; built and installed — no device connected)* the ⚙ sheet shows
  10 when nothing is stored (`maxWords` 0), Send uses 10, but
  `AdaptiveCopyBody._blockSize` falls back to 5. A fresh install plays 5
  groups in Listen while the slider says 10; the manual documents 10.
  Fix: fall back to 10 in `_blockSize` (one line).
- [x] **Merge "Boost Practice" with the weak-character boost:** *(done
  2026-09-26, variant a: union of both lists, higher level; see
  DECISIONS.md; both manuals updated; built and installed)* Original note: during a Listen block the weak-char auto-boost
  overwrites practiceChars/boostLevel for random content, and other contents
  aren't boosted, so the profile's Boost Practice never applies in Listen
  (it does in Send · All · Random). User wants the two combined; exactly how
  is still open — ask before implementing. Update both manuals afterwards
  (sections "Practice Set" and "Weak characters").
- [x] **Listen result page overflows (bug, found taking screenshots):**
  *(fixed 2026-09-26: middle part wrapped in a SingleChildScrollView;
  built and installed)* with
  weak characters + progress card + a suggestion row, the page (a
  non-scrolling centred Column in `AdaptiveCopyBody._buildResult`) runs
  under the Finish / Next Block buttons; the suggestion row is overlapped and
  hard to tap. Make the middle part scrollable (as the Send result page is).
- [x] **Home card subtitle keeps the old language:** *(fixed 2026-09-26:
  HomeScreen keeps the profiles/trend and builds the subtitles inside the
  Strings.lang builder; built and installed)* after switching the
  language, the Listen/Send cards still say "Lesson 15" until the app is
  restarted (`HomeScreen._loadInfo()` builds the string once). Rebuild it on
  `Strings.lang` changes.

## Character statistics — detail sheet (user, 2026-09-30)
Step 1 done, user-tested OK: tap a row → sheet with overall vs.
moving rate + trend arrow, last-30 strip, last practised, draw weight, unlock
gap (both tracks), mix-ups of that char (Send), "Anhören". New per-char fields
`h` (history) and `t` (timestamp) in `charStats.<track>`; they fill from now
on, no back-fill. The long-term progress view is issue #16.

## Open questions

- ~~Play: which app signing key?~~ Decided 2026-09-28: our own key (see DECISIONS).

- ~~QSO Bot: port all QSO types, or SOTA-only first?~~ All three firmware
  types (SOTA/POTA, Standard, Contest) ported 2026-09-25.
- ~~Dead prototype files `tone_synth.dart`, `paddle_input.dart`, `iambic_keyer.dart`~~ deleted 2026-09-25.
- WiFi Trx: tested against several servers, works (user-confirmed 2026-09-25). Adaptive Copy leftovers (settings visibility, block log, stricter no-speedup rule) closed by the user 2026-09-25.

- WiFi Trx v2: multiple services (add/edit/delete, dropdown), per-service persisted log (long-press to clear), WPM slider, no automatic "hi", quick chips removed. Verified on device.
- Keyer/WiFi Trx word gap now follows InterWord Spc (was fixed 6 dits). Verified on device.

- WiFi Trx tested on device against cq.morserino.info (send + receive OK), service add/edit/delete OK.


## Trainings-Umbau Phase 8 (2026-09-25)
Done (installed, partly user-confirmed): Paddle choice per group (Hören), block trend, think-time fix, Echo confirm tones, speed controls, 2 s wait, attempt indicator, stale-text fix. Reaktionszeit dropped. The Phase 5–8 testplans are dropped (user decision 2026-10-01: risk accepted, issues surface in normal use). See docs/archive/training/P8-extras.md.
Verwechslungspaare done (Geben stats + result page). Benannte Presets dropped (user, 2026-10-01).

## Dead-code cleanup (2026-09-25), installed on the test phone, user-tested OK
Removed code that nothing uses:
- Settings > WiFi Trx (Callsign/Name) plus `_TextPrefField`, which was used
  only there. The stored prefs `callsign`/`opName` are left orphaned on
  existing installs, which does no harm.
- `genModeNames()` (cw_content.dart), `_dispCodeAndDisp` (echo trainer), and
  8 unused l10n keys (`opt_unlimited`, `opt_by_char`, `opt_by_word`,
  `settings_default_wpm`, `settings_level_includes_chars`, `ac_start_block`,
  `ac_result_title`, `ac_status_line`).
- Native channel handlers that Dart never calls: generator `pause`/`resume`/
  `choosePaddle`/`getKochChars`, tone `keyOn`/`keyOff`/`dispose`, plus
  `CwGenerator.pause()/resume()` and the `paused` wait loop. The paddle
  choice still runs internally via `generator.choosePaddle()` from the
  keyer callback in MainActivity.
flutter analyze: no warnings. flutter test: all 42 pass. Next: install on
the test phone and do a quick check of Settings, Echo, the Koch generator
with Stop<Next>Rep, and WiFi Trx.

## Upstream check (2026-09-25)
Compared firmware commits V9.0..origin/master (V9.0.1 + 9.1 beta):
- f98a409 (Echo Think T.) has already been ported.
- 9aae6f6 (the eeee error sign no longer fires on valid e's): not applicable
  yet, because the error-sign reset of the echo answer (8 dits or "eeee"
  clears the answer) was never ported. Done 2026-09-25 with Morsel, using the
  fixed logic.
- Everything else (settings pause, Koch menu nav, TFT repaint, Pocket click)
  does not apply to the app.


## CW Keyer / WiFi Trx word gap, seconds display (2026-09-25), installed on the test phone, user-tested OK
- CW Keyer: status chips at the top removed.
- CW Keyer and WiFi Trx: ⚙ in the app bar with their own InterWord Spc
  (`profile.keyer|trx.interWordSpace`, default 7 dits instead of the Echo
  value 40). InterChar Spc deliberately not offered: the firmware does not
  use it when keying (see DECISIONS.md).
- Every place where InterChar/InterWord can be set (⚙ sheets of Hören/Geben/
  Keyer/Trx, adaptive suggestion rows) now shows the time in seconds at the
  current WPM next to the dits (`ditsToSeconds`, dit = 1.2/wpm).
- Echo ⚙: hint text says the spacing applies to the played word (and the
  start deadline for the answer), not to the answer itself.
- Open: none new. Upstream item (echo error-sign reset) still open.

## Startseite neu gestaltet, Variante A (2026-09-25)

`home_screen.dart`: ruhige Karten ohne farbige Rahmen (Icon-Chip, neutrale Fläche), Abschnitte "Üben" (Hören, Geben) und "Frei" (CW Keyer, WiFi Trx als Mini-Kacheln). Untertitel zeigt Lektion, Tempo und bei Geben den Trend (aus den Profilen bzw. `BlockHistory`), Aktualisierung nach Rückkehr. WiFi Trx in Amber statt Rot (Rot wirkt wie ein Fehler). Installiert, getestet. Nicht committet.

## Optik der übrigen Screens angeglichen (2026-09-25)

Neu: `widgets/app_ui.dart` (`AppCard`, `AppButton`, `appBarTitle`). Alle App-Bars flach in Hintergrundfarbe mit Space-Grotesk-Titel. Hören (`adaptive_copy_body.dart`): Karten für Abstand und Schwachzeichen, solide Buttons in Blau, Vorschlagszeilen abgerundet, Quote in Space Grotesk. Geben (`echo_trainer_screen.dart`): Start/Stop und Ergebnis-Buttons solide in Violett, Ergebnisliste als Karte. Keyer und Paddles (`paddle_widgets.dart`): Kartenoptik ohne Rahmen. Schwachzeichen in Amber statt Rot. Nicht umgesetzt aus den Mockups: Fortschrittsbalken, Pegelanimation, Dauer-Kachel. Installiert, getestet, nicht committet.

### Nachtrag Optik (2026-09-25)

Geben-Titel heißt jetzt "Geben"/"Send" (statt "Echo Trainer"). Buttons einheitlich dezent (getönte Fläche, keine Umrandung, `AppButton`), Hören und Geben beide Teal; Keyer Violett, WiFi Trx Amber. Startseite: Space-Grotesk-Titel, Hinweiszeile je Kachel.

## Morsel (backlog #1) + games tile (2026-09-25), installed on the test phone, user-tested OK

- New "Spielen" section on the start page -> `GamesScreen` -> `MorselScreen`.
- Morsel single player per `MorseMorsel.cpp`: 10 words, clue 48 WPM -5 per
  miss (floor 18), reveal letter, green/red/grey boxes, +5 s per guess, skip
  +60 s, idle replay 12 s / back to lobby 60 s, 7-entry high-score table,
  word length options and suggested Koch minimum. Deviations: DECISIONS.md.
- `<err>` (7+ dits) in `MorseDecoder`; Echo Trainer now clears the answer on
  `<err>` and on "eeee" (with the 9aae6f6 fix) — the upstream check's open item.
- New native method `getWordLists` (generator channel).
- Fix: `getWordLists` first sat on the settings channel (Morsel hung on load).
- Added: clue start speed slider in the lobby (10..48 WPM), see DECISIONS.md.
- To test: clue audio, submit pause, `<err>` in Morsel and Echo, skip,
  results/high scores, back button during play, start page layout with 5 cards.
- Fixed separately (see next section): `playWord()` merged prosign letter pairs.

## Fix: prosign merging in generated text (2026-09-25), user-tested OK

- `playWord()` used to play any letter pair equal to a prosign mnemonic as
  that prosign: START as S T <ar> T, the word AS and abbrev BK as prosigns,
  Koch groups like KAS as <ka> S. Affected CW Generator/Koch Trainer, Echo
  targets and previews (WiFi Trx and Morsel use `playPatterns`, unaffected).
- Now a prosign is played only for an explicit `<XX>` token. Random Groups
  (Pro options) generate `<AS>`, `<KA>`, `<KN>`, `<SK>`, `<VE>`, `<BK>`.
- Echo compares/grades against the target without brackets (decoder emits
  "KA"); the target display shows `<ka>` like the firmware. Adaptive Copy
  strips the brackets (per-character display), so a Pro group there now plays
  K A as letters, consistent with how it is shown and graded.
- To test: Words/Abbrevs with START, PARTY, AS, BK; Random Groups "Pro" in
  CW Generator and Echo (prosign audible, Echo accepts keyed prosign).

## Morse Invaders (backlog #4, 2026-09-25), user-tested OK

- Done out of backlog order at the user's request. Second tile in `GamesScreen`
  -> `InvadersScreen` (`lib/ui/invaders_screen.dart`).
- Koch lesson = the sending lesson (`profile.echo.kochLevel`), read-only in the
  game menu (firmware: `kochFilter`, also not changeable there). Keying speed =
  global `wpm` (firmware: `MorsePreferences::wpm`), +/- in menu and in game.
- Game logic 1:1 from `MorseGame.cpp` in firmware units (33 ms frames, 170 px
  field, y 24..262): spawn interval, speeds, max invaders, lane blocking,
  lowest-match rule, score formula (wpm/10 x urgency x streak), extra life
  every 1000, 10 hits per level, +5 per invader cleared at level up, 5 high
  scores (score, Koch, level, wpm). Start level 1..50 (persisted here).
- Sound effects via new `cw_tone` methods `playEffect`/`stopEffect`
  (`CwTonePlugin.kt`); keying cancels a running effect.
- Pause via the app bar or the back button, also when the app goes to the
  background.
- To test: fall speed/feel at level 1 and higher levels, sound effects vs.
  keying, hit detection with the touch paddles, prosign `<AR>` (+) invaders,
  high score table.

## QSO Bot (backlog #7, 2026-09-25), user-tested OK

- New home tile "QSO Bot" under the free section, next to WiFi Trx ->
  `QsoBotScreen` (`lib/ui/qso_bot_screen.dart`). Frontend = the WiFi Trx
  layout (type dropdown instead of the service, Start/Stop instead of Connect,
  status line, WPM slider, RX/TX log, text input, touch paddles).
- Engine `lib/content/qso_bot.dart`: 1:1 port of `MorseQsoBot.cpp` (state
  machine, the three descriptors SOTA/POTA, Standard, Contest), the matcher of
  `MorseQsoBotMatch.h` and the content pools of `qso_content.h`. Difficulty
  (Beginner/Intermediate/Advanced), contest type (CQ WW / WPX-Sprint), own
  call (empty = OE1XXX) in the gear sheet.
- Bot calls: new `randomCallInfo` on the generator channel;
  `CallsignData.kt` now carries the CQ zone per prefix (table re-extracted by
  script from `callsign_prefixes.h`, 973 entries, the old three fields
  verified identical). Region/common-only from the generator's call prefs.
- `MorseDecoder` takes an `unknown` char (QSO Bot: `*` -> `U`, as the
  firmware), so an undecodable char is not a keyed `?` (= repeat request).
- Engine tests: `test/qso_bot_test.dart` (8 simulated QSOs incl. repeat,
  recovery, `<err>`, contest loop).
- To test: full QSOs of all three types keyed with paddles, the 5 s CQ
  opening, word-gap/over-end timing at your speed, agn/rpt/qrs/qrq, bot speed
  mismatch on Intermediate/Advanced, the typed-text input.


## Memory Chain (backlog #2, 2026-09-25), user-tested OK

- Third card in the games hub -> `MemoryChainScreen`
  (`lib/ui/memory_chain_screen.dart`), 1:1 port of `MorseMemoryChain.cpp`:
  one new character per round, key the whole chain from memory, boxes as the
  only feedback (no OK/ERR sounds), 12 boxes per row, cap 48 = "Perfect!".
- Modes Characters (Koch lesson, prosigns filtered out, no immediate
  repeat, one tolerated error per round) and Call Signs (random call via
  `randomCallInfo`, revealed letter by letter, completed call shown green
  for 900 ms, any error ends). Prompt Display (big character until the first
  answer) or Sound (at the keyer speed, pitch shifted by Tone Shift like the
  firmware). Pauses 600/900 ms as in the firmware.
- Game-over reveal (fatal box red, rest of the call dimmed), high scores per
  mode (7 rows, rank by primary then secondary), same fields as the firmware.
- Home games tile subtitle now lists Morsel · Invaders · Memory Chain.
- To test: both modes and both prompts, tolerated error vs. second error,
  call with "/", high-score tables, keying during a Sound prompt is ignored.

## Home tiles without hint line (2026-09-25), user-tested OK

- The small grey hint line under each home tile is removed (plus its
  `home_*_hint` strings); with six tiles the column overflowed by ~10 px.
  Tiles show title + subtitle only.

## Ausblick auf das nächste Zeichen (Hören, Ergebnis-Seite)
Neue Karte "Auf dem Weg zu X" mit Fortschrittsbalken und den Zeichen, die noch fehlen (Anzahl Übungen bzw. Trefferquote unter Schwelle). Balken = Summe der bisherigen Übungen / geforderte Übungen, nur über Zeichen mit fehlenden Wiederholungen (User-Feedback: Gesamtdurchschnitt war irreführend); fehlt nur die Quote, zeigt er die Quote des schwächsten Zeichens gegen die Schwelle. Spiegelt `shouldUnlockNextChar`. Nur bei Koch und noch nicht freigeschaltet. Installiert, getestet.

## CW decoder via microphone (backlog #8, 2026-09-25), user-tested OK

- New home tile "CW-Decoder" (after CW Keyer) -> `DecoderScreen`
  (`lib/ui/decoder_screen.dart`). Home icon boxes 56 -> 48 px so seven
  tiles fit without overflow.
- `lib/keyer/cw_audio_decoder.dart`: 1:1 port of `goertzel.cpp`
  (`GoertzelDetector`: block Goertzel, automatic magnitude limit, 0.6
  factor) and the `Decoder` class of `MorseDecoder.cpp` (`AudioCwDecoder`:
  noise blanker, LOW/HIGH/INTERELEMENT/INTERCHAR state machine, ditAvg/dahAvg
  adaptation incl. C integer arithmetic, d_wpm, the CWtree with ä/ö/ü/<ch>/
  <err>/<bk>/`*`). Runs on sample time, not the wall clock.
- Native: `MicInput.kt` (AudioRecord 16 kHz mono PCM16, source UNPROCESSED >
  VOICE_RECOGNITION > MIC, 20 ms chunks) on `cw_mic` (hasPermission /
  requestPermission / start / stop) + EventChannel `cw_mic_pcm`;
  RECORD_AUDIO permission requested at runtime; `cw_tone` got `setPlaying`
  for the monitor tone.
- Screen: tone LED, decoded WPM, level meter (level, automatic threshold,
  floor), scrolling uppercase text, clear, Start/Stop. Settings sheet:
  Bandwidth Wide/Narrow (firmware option), pitch 300–1200 Hz (default 698),
  threshold floor -65…-10 dBFS (default -40), monitor tone (off; headphones
  only). Keyer stopped on entry; mic stops when the app goes to background.
- Tests: `test/cw_audio_decoder_test.dart` (synthesized CW: 12/20/30 WPM,
  wide/narrow, noise, below-floor, other pitch, <ka>/<err>).
- To test: a CW signal from a radio/other phone at ~700 Hz, threshold vs.
  room noise, narrow vs. wide, speed display, monitor with headphones,
  permission denial message, home screen fits.

## Fix: CW Keyer output limited to ~4 lines (2026-09-25), user-tested OK

- Cause: `keyer_screen.dart` kept only the last 80 decoded characters, so at
  the default 28 pt font the text started shifting after ~4 lines even with
  free space in the output box.
- Fix: buffer capped at 4000 chars (memory bound only); output is now a
  `SingleChildScrollView(reverse: true)` — bottom-anchored, newest text
  always visible, older lines scrollable back.
- Follow-up audit of all other text outputs (Decoder, WiFi Trx, QSO Bot,
  Echo, Hören/Adaptive Copy, games): no other display-size truncation found.
  Decoder caps at 3000 chars and scrolls; WiFi Trx/QSO Bot cap the number
  of segments (200/300) and scroll; the others show one word/block at a time.

## README updated (2026-09-25)
README rewritten to reflect the current app: start page groups (Practice/Free/Play), Listen and Send trainings with block flow and adaptive suggestions, separate stats, CW Decoder, WiFi Trx, QSO Bot, games, new feature-status table and build commands. Docs only, nothing to install. Not committed.

## Version display + v1.0.0 release (2026-09-26)
Settings → Info (bottom) shows Version `1.0.0 (Build N)`, Commit (short git
SHA, `-dirty` if built with uncommitted changes, build type if not release)
and build time. Build number = git commit count, stamped in by
`android/app/build.gradle.kts` via BuildConfig, so every handed-out APK maps
to an exact commit. Tagged `v1.0.0`; release APK built from the tag and
installed on the connected phone.

## v1.4.0 release (2026-10-03)
Version 1.4.0+4, tag `v1.4.0` (3f687f4). Manual HTML/PDF built; screenshots retaken (DE+EN) for the interference icon, "Morse key" wording, #26/#28/#29 (home, free modes, games, Listen/Send flows, statistics, QSO, WiFi, own player, tree, settings, adventure game/settings). Adventure map shots unchanged (app bar not affected); Adventure game shot shows a short new game (keying long commands over adb is unreliable).

## Trailblazer + Fox Hunt (issue #13, 2026-10-03), user-tested OK
Shared grid engine (`grid_engine.dart`, `grid_score.dart`), one screen for both
games (`maze_game_screen.dart`), two hub cards, high scores per game, manual
DE+EN, unit tests. Deviations in DECISIONS.md. Fox Hunt rules text got a worked
example and an in-game hint after a user misread "key the direction".

## 2026-10-03: Fight the Pileup (#15)
Single-player port on branch `feature/pileup`: `pileup_engine.dart` (unit-tested rules), `pileup_screen.dart`, hub card, manual DE+EN. Deviations in DECISIONS.md. User-tested OK.

## Radio Cave (2026-10-03, #14)
Port of `MorseRadioCave.cpp` on branch `feature/radio-cave`: tested engine (17 tests incl. a full walkthrough), screen with mini-map, keyed commands, CW clues, auto-save, manual DE+EN, deviations in DECISIONS.

## Layout overflow #38/#39 (2026-10-04)
ToggleRow/_ActionButton/goals/decoder rows, morse-tree row, CharsetHeader cap, Echo idle scroll; `test/screen_overflow_test.dart` covers all no-argument screens.

## Head copy / comprehension (#7), merged into main 2026-10-04
Engine (tagged blocks DE+EN, question chain, levels 1-3), screen in the Games
hub (own spacing, effective WPM, speed 10-60), hit-rate log, manual DE+EN.
Details: DECISIONS.md "Head copy / comprehension". Follow-ups: #40 (mini-QSO),
#41 (Q-groups).

- **Landing page refreshed (2026-10-08, feature/update-site):** new name, all
  `site/img/{de,en}_*.webp` retaken on the test phone (dark, no blue-light
  filter, status bar cropped; app prefs backed up and restored afterwards),
  new "Exam simulation" section with two shots (`*_exam.webp`,
  `*_examcustom.webp`), single-character practice in the Learn list, exam
  moved out of the resources card, mobile overflow of two-phone rows fixed.

## Release v1.7.0 (2026-10-12)
Tag `v1.7.0` = 4fffaa4 (Version 1.7.0+7). Done and archived with it: the "Manual: pending for next release" list (Amber and other dark themes, interference presets editable, learn from the mistake #50, Decoder Chars #52, word language #53, rename to APEX CW, Head copy under Practice, Listen tile trend, weak characters in the outlook card, WebSDR link, outlook card on the Listen start, online-manual row, break hint sensitivity #48, navy-mist light theme + blue light filter, char practice sliders #44, DM Sans, swapped paddles, #37 keyer text, char detail curves, exam simulation #42, focus mode #55, adapter links #59, key tip #58). All manual screenshots retaken for v1.7.0 in DE+EN; `echo_result2` and the decoder shot are the known exceptions (see STATUS).

## Done 2026-10-18 (merged before 1.8.0-beta1)
#102 mix-up practice suggestion (PR #106), #107 Send start view (PR #108), #109 compact boost row (PR #110), spaced goal credit (PR #113), 1.7.1 maintenance (folded into 1.8.0). Details: DECISIONS.

## Manual 1.8.0 (2026-10-21)
All screenshots retaken (light theme, DE+EN), `settings3` from Store build 437 (commit 039560f); manual HTML/PDF built (`APEXCW_Handbuch_v1.8.0.*`, `APEXCW_Manual_v1.8.0.*`), READMEs linked. Closed test: build 437 published to Sia and the developer; app language now follows the phone.

## Fist analyzer (#164) and Timing index in the Geben result (#166)
Both merged to main (PR #168, PR #169, 2026-10-31). Fist analyzer: rhythm panel for the straight key in the CW Keyer. Geben result: "Timing" card with the index and breakdown for a straight key on an adapter. Details: `docs/DECISIONS.md`.

## Timing history (#167)
Merged to main (PR #170, 2026-10-31), checked on the test phone: a record per Geben block with a straight key on an adapter, "Timing" card in the Geben progress tab. Details: `docs/DECISIONS.md`.

## Play Store steps up to production (done 2026-11-08)
Play listing's website set to the Pages URL by the user (reported 2026-11-08). Moved from STATUS.md once the app was live; the plan as it stood:

Done: upload key and signing, privacy policy, store texts and graphics
(`docs/PLAY-LISTING.md`, `docs/DECISIONS.md` "Play Store preparation"); store
raw shots and graphics rebuilt 2026-10-08 (dark, DE+EN, beta 1.6.1); AAB `releases/apex-cw-v1.7.0.aab` built.
1. User: developer account (identity check passed).
2. Store raw shots, graphics and the landing page retaken 2026-10-21 on beta 1.8.0 (`store/capture/README.md`; `python3 store/make_graphics.py` writes `store/out/`). Still to do: update the listing texts and "What's new" for 1.8.0 and upload (AAB with the release); closed test: 12 testers × 14 days. If the beta changes a shown screen, retake with the same scripts.
3. Production.

## Sample-accurate generator keying (PR #190, done; released in 1.11.2)
Installed on the test phone (debug, 2026-11-09) and measured in the Hören block flow (`playOne`): element, character and word gaps exact over Bluetooth (2 ms audio blocks) and the speaker. Also run through on the test phone without errors (flow and log, tone lengths not measured): Verstehen, Geben, Audio trainer (also screen off), QSO Bot, chart, Morsel. Own texts with the screen off: generator position in real time, 3 runs with a probe; one earlier series after a long test session advanced too slowly and could not be reproduced. Confirmed by OE3RLV, who reported it, on the Android 12 phone it was reported on, over Bluetooth with beta1 (2026-11-10): no more wobble, sounds clean, measured OK. Not checked on a phone: WiFi Trx playback. Known: if the audio stream stays dead, playback continues silently about 10-15x too slowly (stop still works). `start()` has no caller in the app. Since beta1 (2026-11-10, same PR, not in a beta yet): the word gap can't be set below Interchar Spc + 4 (DECISIONS.md), checked on the test phone. Reason and details: `docs/DECISIONS.md`.

## Moved from STATUS.md at v1.11.3 (2027-01-01)

Latest tagged: v1.11.2 (pubspec 1.11.2+16, 2026-11-10, notes `docs/release-notes-v1.11.2.md`): sample-accurate generator keying and word gap ≥ character gap + 4 (PR #190), F-Droid preparation. Beta `v1.11.3-beta1` (pubspec 1.11.3+17, GitHub pre-release only): Geben block rate per character (PR #199), AGP 9.5.2 and Gradle 9.9.2 (#197, #198). PR #201 (merged): Keyer and Audio output as pages of their own for the shortcuts (DECISIONS.md, 2026-11-24). PR #202 (merged): timing review fixes #179–#183 and #194 (2026-11-24, DECISIONS.md), all five hand-tested OK on the test phone (straight key on an adapter). PR #203 (merged): generator keying edge cases #191–#193 (2026-11-24, DECISIONS.md): unit- and native-tested, hand-tested OK on the test phone. PR #204 (merged): refactor #18, channels and tone/keyer config in one place, behavior-neutral (engine traces identical, DECISIONS.md), listening check OK on the test phone. PR #205 (#23): one `Passage` for text adventure and own texts, behavior-neutral (old/new compared on generated texts and by driving both screens, DECISIONS.md); spot-checked on the test phone. Previous: v1.11.1/v1.11.0 (2026-10-31), v1.10.0 (2026-10-25); older versions in `docs/STATUS-ARCHIVE.md`. Play texts in `docs/PLAY-LISTING.md`.

### Release v1.11.2: open steps
Tagged and GitHub release published 2026-11-10 (APK only). Not confirmed here: manual PDFs on the GitHub release (`manual/build.sh`, manual PR), AAB in the Play Console, F-Droid draft finalised (`fdroid/at.oe1cko.apexcw.yml` still has versionCode 0; the count at v1.11.2 is 540), MR to fdroiddata.

### Launcher shortcuts (#151, merged #153, beta `v1.10.0-beta1`)
Built: dynamic shortcuts, user's choice and order in Settings → Appearance → App shortcuts (8 on offer, 4 on by default), manual DE+EN, tests. First version (fixed five) checked on the test phone: works, launcher shows four. Settings screen checked on the test phone (2026-10-25).

- 2027-01-02: v1.11.3 (versionCode 585, uploaded 2027-01-01) is live on Google Play.
