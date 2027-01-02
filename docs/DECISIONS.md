# Architecture Decisions

Short log of the non-obvious calls made so far, newest first within each
topic isn't tracked — this is a flat reference, not a changelog.

## Engine split: Flutter UI, Kotlin/C++ for timing-critical code
CW keying/generation needs sub-ms timing precision that Dart's UI-thread
timers can't reliably guarantee. `CwKeyer.kt`/`CwGenerator.kt` run on
dedicated 1ms-tick threads; `cw_tone_jni.cpp` uses AAudio directly for the
lowest achievable audio latency. Flutter (Dart) owns everything else: all
screens, content tables, i18n, decode-to-text logic.

## Shared singleton native engine, not per-screen instances
`CwGenerator`/`CwKeyer` are single instances reused across screens via
MethodChannel, mirroring the firmware's one global generator/keyer. Trade-off:
every screen must explicitly re-sync wpm/pitch/mode/etc. on entry, since nothing
else does it automatically — this exact bug (stale value left by whichever
screen ran last) has been hit and fixed repeatedly (wpm, spacing, pitch,
keyer mode, CurtisB timing).

## Prosigns as two-character mnemonic keys, not the firmware's case trick
The firmware distinguishes prosigns from letters by case (single uppercase
letter = prosign). `playWord()` here uppercases all text before parsing, so
that trick isn't available; prosigns are instead keyed as two-letter mnemonics
("KA", "KN", "SK", "AS", "VE", "BK") recognized via lookahead in `morseTable`.

**Changed 2026-09-25:** the bare two-letter lookahead also matched ordinary
letter pairs (START played as S T <ar> T; the word AS and abbrev BK as
prosigns). In text passed to `playWord()`, a prosign must now be an explicit
`<KA>` token — the firmware's own display form (`cleanUpProSigns()` in
m32_v6.ino). The mnemonic keys stay as they are in `morseTable` and the
decoder (which still emits "KA"); Echo strips the brackets before comparing.

## Generation-token counter to kill stale async callbacks
`CwGenerator.generation` is bumped on every `stop()`; every callback checks it
before firing. Root-fix for a race where a just-stopped generator thread's
delayed 'done' event arrived during the next session's start marker and
corrupted it — found via live logcat, not by static reading.

## Custom lightweight i18n instead of `intl`
`Strings` is a static map + `ValueNotifier<int>`, no codegen. Chosen
deliberately over the full `intl` package for now; a later switch to `intl`
stays open if translation needs grow.

## Per-screen `ValueListenableBuilder` for instant language switching
`Strings.t()` is a plain function call with no InheritedWidget, so only a
screen that explicitly wraps its own `build()` in a `ValueListenableBuilder`
reacts immediately (matches how Theme already works). A single top-level
wrapper around `MaterialApp` does not reach already-pushed routes.

## Echo Trainer as one continuous scrolling log, not a flashcard UI
Rewritten to match the CW Generator's log pattern (colored role spans,
auto-scroll) instead of a big-target/big-input flashcard screen, mirroring
the real device (no separate "big" UI there either) and per explicit request
to keep the two screens' output concept consistent.

## Paddle presets removed in favor of Learn Paddle Keys only
The vband/Arduino quick-select preset rows in Settings were redundant once
on-device paddle-key learning exists (it covers any adapter's key mapping
already); removed rather than kept as a shortcut.

## Firmware version pinned and recorded (v9.0.0)
The port targets a specific firmware snapshot rather than "whatever's
current" — recorded in the README so future firmware changes are a known,
reviewable diff rather than silent drift.

## Audio output tracked by device category, not AAudio device id
`AudioRouteManager.kt` persists the user's output preference (Auto/Speaker/
Wired-USB/Bluetooth) as a category, not as an `AudioDeviceInfo.id` — Android
reassigns ids each time a device is plugged in or paired, so an id captured
once would go stale on the very next reconnect. AAudio also does not
re-route an already-open stream when the active output changes; a real
`AAUDIO_ERROR_DISCONNECTED` (or any other stream error) requires closing and
reopening a fresh stream, which the old `errorCallback` in `cw_tone_jni.cpp`
didn't do (it tried to restart the same, now-dead handle) — root cause of the
"unplug USB/Bluetooth, sidetone goes silent until app restart" bug.
`AudioDeviceCallback` in `AudioRouteManager` drives that reopen automatically
on every device add/remove, in addition to the manual Settings picker.

## Native (not Dart) engine, iOS reuse deferred as an open question
Given the sub-ms timing requirement above, porting to iOS means either a
Swift rewrite of the engine or moving that logic into Dart and accepting
unverified Dart-timer precision — deliberately not decided yet (see
STATUS.md).

## Adaptive Copy: spacing-up hysteresis, and no new Adaptive-mode toggle
**Superseded 2026-10-29** by "Training goals" (bottom): no block EMA, no consecutive-blocks rule, no Koch ramp-up lock any more.

2026-09-22 user feedback: the spacing-tighten proposal fired too readily
relative to the Koch-unlock proposal (unlock needs ~20 occurrences/char;
spacing-up only needed one block's EMA crossing `highThreshold`), and it
piled onto an already-stressful ramp-up through Koch lessons. Explicitly
declined a per-mode enable/disable preference for this ("das müsste man
dann spiegelgleich auch für das lernen von neuen zeichen machen" — mirroring
it for the unlock side too would bloat the settings). Fixed structurally
instead, in two parts:
- `AdaptiveCopyEngine.recordBlock()` (`adaptive_copy_engine.dart`) now
  requires `spacingUpConsecutiveBlocks` (default 2) consecutive high-EMA
  blocks before proposing spacing-up/char-speed-up — an internal engine
  constant, not a Settings-exposed value. Spacing-down (widen, the safety
  net for a struggling block) stays single-block-reactive, unaffected.
- `AdaptiveCopyBody._finishBlock()` additionally suppresses spacing-up/
  char-speed-up proposals for the whole time `kochLevel < activeKochChars
  .length` (still working through the sequence), not just the single block
  that unlocks a character (existing `!unlocked` guard) — generalizing that
  guard's own reasoning to the whole ramp-up phase. The manual spacing +/−
  stepper (`_buildSpacingControl`) is untouched — independent of the
  engine's proposals by design, so the user can still tighten by hand any
  time without being pushed.

## Adaptive Copy: new-char preview stays in-flow, doesn't reuse Learn New Chr
Same 2026-09-22 feedback: engine-driven Koch unlocks happen mid-Adaptive-
Copy-session, before the user has ever heard the new character — unlike the
manual Classic flow, where Learn New Chr (`_openLearnNewChar()`,
`generator_screen.dart`) is used before advancing the Koch level by hand.
Considered routing the accepted-unlock case through that same
`EchoTrainerScreen(fixedTarget: ...)` screen, but explicitly declined — user
wants to stay "im Lern-Flow", not navigate out of Adaptive Copy. Instead
added a "hear it" speaker icon directly on the unlock suggestion row
(`_previewNewChar()` in `adaptive_copy_body.dart`), playing the new
character in place via the same `_genChannel`/done-event plumbing
`_startBlock()` already uses — no new native surface, no screen change.

## Koch character draw weighting ported from firmware (was uniform)
`CwGenerator.kt randomKochChars()` drew uniformly from the active Koch set —
a divergence from `Koch::getRandomChar()` (`MorsePreferences.cpp`), which
draws from the last third of the active set 1-in-3 times (comment there:
"generate the last third of the chars learned a bit more often"). Ported
literally as `weightedKochChar()` rather than inventing a new "boost the
newest character" mechanism, since the firmware's existing weighting already
gives the newest, least-practiced character disproportionate representation
(it always sits in that last third) without any Adaptive-Copy-specific code.
Affects Koch generation generally (Classic and Adaptiv), not just Adaptive
Copy — intentional, since this is a fidelity fix (CLAUDE.md rule 1), not an
Adaptive-Copy-only behavior.

## No local identifiers online (2026-09-28)
The device serial of the test phone had been written into STATUS.md,
ADAPTIVE-COPY.md and CLAUDE.md on every "installed on …" line, and every
release APK contained this Mac's home path: Flutter compiles the absolute path
of `.dart_tool/flutter_build/dart_plugin_registrant.dart` into `libapp.so`
(the old v0.1.0 debug APK even every pub-cache path). `--obfuscate
--split-debug-info` does not remove it (tested). Now:
- Docs say "the test phone"; the serial lives in the gitignored
  `CLAUDE.local.md`.
- `tools/githooks/` (install per clone with `tools/githooks/install.sh`):
  pre-commit, commit-msg and pre-push hooks reject any string listed in
  `.git/info/forbidden-strings` (local, never pushed, so the list itself
  doesn't leak). Currently: the serial, the home path, the user name.
- `tools/build_release.sh vX.Y.Z` clones the tag to `/tmp/nct-release`, builds
  there (the path in the APK becomes `/private/tmp/nct-release/...`), and
  refuses the result if the APK contains `$HOME`, the user name or a forbidden
  string. v1.1.0 and v1.2.0 APKs on GitHub were rebuilt this way from their
  tags (same versionCode) and replaced.
- Not rewritten: git history still has the serial in old commits (harmless
  identifier; a rewrite needs a force-push).

## Licence: GPL-3.0
2026-09-28. The Morserino-32 firmware is GPL-3.0-or-later (header of
`m32_v6.ino`, `reference/Software/LICENSE`). The app ports not just ideas but
data tables (word lists, abbreviations, call sign prefixes, QSO texts) and
closely follows the code, so it is treated as a derivative work and released
under GPL-3.0-or-later too; the repo had no licence before. Consequences:
source stays public (repo made public on GitHub 2026-09-28, before that
the licence page linked to a private repo — the one gap), every APK carries the licence texts (Settings → Info →
Licences via `showLicensePage`, entries registered in `lib/licenses.dart`).
The GPL text is bundled as `assets/licenses/GPL-3.0.txt`, a copy of the root
`LICENSE` (a test keeps them identical — Flutter assets can't live outside
`android/`). Third-party parts keep their own licences: Zork story files MIT
(Microsoft 2025), fonts SIL OFL 1.1 (texts from google/fonts), Flutter packages
MIT/BSD/Apache — all GPL-compatible. "Zork" is a trademark not covered by the
MIT licence: used only descriptively, never in app name/icon/store title, with
a non-affiliation note.

Guard (2026-09-28, user request: warn before anything that contradicts the
licence, keep all licence references current): CLAUDE.md rule 11 plus
`test/license_compat_test.dart`, which runs with every `flutter test`:
- each pub package's LICENSE (Flutter SDK packages: the SDK's) must match a
  GPL-compatible licence (MIT, BSD, Apache-2.0, zlib, ISC, MPL-2.0, LGPL,
  GPL-3.0, OFL-1.1, Unlicense) and contain no incompatible terms (Commons
  Clause, BSL, SSPL, Elastic, non-commercial, "Good, not Evil", CC-ND);
- every file under `assets/` must sit under a prefix mapped to a licence
  entry registered in `lib/licenses.dart`;
- Gradle `implementation(...)`-style libraries must be on an allow-list
  (empty today).
Text heuristics, so the test is a tripwire, not a legal review: a pass
doesn't replace reading the licence when adding something. Bundled
sub-libraries a package's LICENSE doesn't mention are checked by hand and get
their own entry on the licence page (none today).

## flutter_soloud removed (2026-10-19)
The package was in `pubspec.yaml` but imported nowhere (the sound comes from the native engine), yet it built its native audio library into the app and dependabot proposed a major bump (3.5.4 → 5.2.1: Xiph and AAC decoders, build hooks). Removed with its licence entry (README, licence page, manual DE+EN). Same for `provider`, `cupertino_icons` and `audio_session` (declared, never imported; the latter only registered an Android plugin that nothing called). Rule: no dependency without a use; the ones in use are kept current.

## Default custom Koch sequence: "Heinz – just me" course order
The Custom Koch Sequence default `esno0tqr5ucd9al8ix1myj7h4gvkfz3b.6/w2p?` is
the order of the YouTube Morse course by "Heinz – just me"
(https://www.youtube.com/watch?v=WhjCvgC0iHg&list=PLZjVloEmSdLgGGT_exNDoXzmnV-q0zmET),
chosen by the author. Credited in both manuals (Koch sequence section) and the
README credits (2026-09-28).

## Changing a `?? default` doesn't reach a pref already persisted as ''
2026-09-23: after changing the Custom Koch Sequence's code default from `''`
to a real sequence, the Settings field still showed empty and the Koch
Trainer's Custom set still drew a "random"-looking (actually
uniform-over-empty-falls-back-elsewhere) sequence on-device. Root cause:
`p.getString('customKochChars') ?? '<new default>'` only substitutes on
`null`, but every prior session had already called `save()`/`_saveLive()`
at least once, persisting the *old* default (`''`) as an actual stored
value — so the lookup never returned `null` again, and the new code default
was permanently unreachable for this already-installed app. Fixed in all
three load sites (`settings_screen.dart`, `generator_screen.dart`,
`echo_trainer_screen.dart`) by treating an empty stored string the same as
absent: `(p.getString('customKochChars') ?? '').isNotEmpty ? ... : '<new
default>'`. General lesson: a persisted-preference default change needs to
survive an already-populated value that matches the *old* default, not just
a missing key — `??` alone only covers a fresh install.

## Adaptive Copy's auto-boost dialed back from Strong to Moderate
2026-09-23 user report: in a 9-character Koch lesson, marking one character
wrong once made it ~80% of the very next block — far too extreme a spike.
Root cause: `AdaptiveCopyBody._startBlock()` always pushed `boostLevel` 2
("Strong", `CwGenerator.kt boostAttempts()` = 8 rejection-sampling draws)
whenever there was any accepted weak character. `boostAttempts()` itself is
a faithful firmware port (`practiceBoostAttempts()` in
`MorsePreferences.cpp`, `{Off,Moderate,Strong} -> {1,3,8}`) and stays
untouched — Off/Moderate/Strong is a user-facing Settings choice elsewhere
(CW Generator's own "Practice Set"/Boost) and changing the table itself
would be a fidelity regression (rule 1). What's app-specific, not firmware,
is Adaptive Copy automatically picking Strong every time — so only that
call site was changed to push level 1 (Moderate, 3 attempts) instead.
Weak characters already stay boosted across every block until their
lifetime EMA error rate drops below threshold or the user un-taps them (not
cleared after one block), so a gentler per-block rate integrates to a
sustained-but-not-overwhelming boost across that whole stretch, matching
what the user asked for ("über die nächsten paar Blöcke etwas häufiger als
sonst, aber nicht so extrem"). `generator_screen.dart`'s Classic-mode weak-
chars panel keeps pushing Strong, unaffected — not part of this request.

## Project renamed to "Next CW Trainer"; package namespace dropped oe1wkl
User request: the "Morserino Mobile" name and the `at.oe1wkl.*` package
namespace overstated a connection to Willi Kraml/OE1WKL that doesn't exist —
this project only reuses algorithms/training logic read out of his firmware
source, nothing more. Renamed everywhere: app label/title, Dart package
(`morserino_mobile` → `next_cw_trainer`), Android package/applicationId
(`at.oe1wkl.morserino_mobile` → `at.oe1cko.nextcwtrainer`, `oe1cko` being the
user's own callsign), JNI exported symbol names in `cw_tone_jni.cpp`
(`Java_at_oe1wkl_morserino_1mobile_*` → `Java_at_oe1cko_nextcwtrainer_*`),
MethodChannel/EventChannel name strings (must match on both the Dart and
Kotlin sides), GitHub repo, and local folder. Left untouched: `reference/`
submodule (still the real `oe1wkl/Morserino-32` firmware, pinned per rule 6),
and all README/docs attribution language crediting Willi Kraml/OE1WKL for
the original design/curriculum — that credit is accurate and stays, it's
only the implied *project* affiliation that was misleading.

## `textDisabled` reserved for actually-disabled UI, not secondary text
`AppColors.textDisabled` (`#3A4A60` dark) is nearly invisible against
`background` (`#111827`) — fine for a genuinely disabled control, unreadable
for informational secondary text. Several places (Adaptive Copy's status
line, spacing control, weak-chars section, Koch Trainer panels) had been
using it for text that's always meant to be read. Systematically switched
those to `textMuted` (`#7A8FB5` dark) instead, which is the theme's actual
"secondary but legible" token. Rule of thumb going forward: `textDisabled`
only for controls/values that are truly inactive right now, `textMuted` for
anything the user is expected to read.

## Effective (Farnsworth) WPM shown alongside character WPM
Users set character speed and inter-char/inter-word spacing independently,
but only the character speed number was ever shown — the actual net word
rate (what matters for real-world copy) was invisible. Added
`effWPM = 50 * charWPM / (31 + 4*interCharSpace + interWordSpace)` (PARIS at
standard timing = 50 dit units/word, of which 31 are the marks themselves;
swap in the real spacing counts to get the true word rate). Reduces to
exactly `charWPM` at standard spacing (31+12+7=50), so it's a strict
generalization, not a separate approximation. Shown as "(eff. {ewpm})" next
to the raw WPM everywhere a status line already exists (Adaptive Copy result
+ idle screens, Koch Trainer Classic + Adaptiv start screens) via one shared
`gen_status_line` / `ac_status_line` string pair — no new formula duplicated
per screen. Not present in `reference/` firmware — confirmed via grep before
adding, so this is a net-new app feature, not a porting-fidelity gap.

## `scale` parameter on shared widget-builders instead of forking them
The Adaptive Copy result screen needed larger text than other screens that
reuse the same `_buildSpacingControl()`/`_buildWeakCharsSection()` methods.
Rather than duplicating the widgets or adding a screen-specific font-size
constant, both methods took an optional `double scale = 1` multiplying every
internal `fontSize`; call sites that want the bump pass `scale: 1.2`,
everyone else is unaffected by default. Reused verbatim for the Koch
Trainer's Classic and Adaptiv start screens once those needed the same
treatment — one pattern, three call sites, no drift between them.

## Adaptive Copy's per-character unlock gate: all active chars, not just the newest
`AdaptiveCopyEngine.shouldUnlockNextChar()` requires *every* character in
`kochActiveChars(kochLevel, activeKochChars)` — i.e. every character learned
so far, not just the most recently added one — to individually clear the
occurrences floor and error-rate threshold before the next Koch character
unlocks. This is intentional (docs/ADAPTIVE-COPY.md, "N=20 for character
unlock"), but easy to misread as "stuck"/buggy once the active set gets
large: content selection is a uniform draw over all active chars, so at
Koch level 12 each character gets on average 1/12 of a block's draws, and
the slowest of 12 to individually clear a 20-occurrence floor can
legitimately take many blocks (see docs/ADAPTIVE-COPY.md, "Also investigated
this session, not a bug", 2026-09-23, for a real on-device case diagnosed by
pulling `charStats` off the device). Rather than changing the gate itself
(no evidence it's wrong), added a read-only **Character Statistics screen**
(`lib/ui/char_stats_screen.dart`, linked from Settings → Adaptive Mode) that
lists every active character's attempts/error-rate/ready-state, sorted
least-ready-first, so the actual blocker is visible in-app instead of
requiring a manual SharedPreferences pull to diagnose.

## Switch: Material defaults need explicit theme overrides, not just `activeColor`
Flutter's Material 3 `Switch` has three separately-themed layers — thumb,
track fill, and track outline — and only the thumb dims by default when
disabled; the *off-state* thumb and the track outline both default to a
near-white neutral that doesn't adapt to dark backgrounds on its own.
Setting `activeColor`/`inactiveTrackColor` alone (already in place) left the
off-thumb and the outline still near-white — reported twice by the user
before the outline layer was found. Fixed by also setting
`inactiveThumbColor` and `trackOutlineColor` (the latter via
`WidgetStateProperty.resolveWith`, since the outline needs its own
active/inactive color pair, not a single value) to theme tokens. Worth
remembering for any future `Switch`/`Checkbox`/`Radio` usage in dark theme —
Material's "off" state is not automatically theme-aware just because the
"on" state is.

## WiFi Trx: networking in Dart, MOPP ported from cwForTx, "hi" registration
- **UDP lives in Dart** (`dart:io` `RawDatagramSocket`), not in Kotlin: no
  native code needed, and the engine singleton is untouched except for one
  new generator call `playPatterns`. One socket bound to port 7373 both
  sends and receives (as `audp` does in the firmware), so NAT mappings and
  server replies line up; falls back to an ephemeral port if 7373 is taken.
- **Encoder is a literal port of `cwForTx()`** (m32_v6.ino), including the
  end-of-word-overwrites-end-of-char step-back and `strlen` trimming;
  decoder rejects what the firmware rejects (version != 01, WPM outside
  5..60, first element 00). Unit-tested against the PARIS@16 example in the
  protocol doc (`test/mopp_test.dart`).
- **Playback uses raw patterns, not text** (`CwGenerator.playPatterns`):
  going through text would turn K+A into the prosign KA (mnemonic
  convention, see rule 3).
- **Deviation:** the firmware sends the keyer-decoder's measured WPM for
  straight key; we send the configured WPM.
- **Registration:** per the Morse-Code-over-IP chatserver README, a client
  registers by sending "hi" at 20 WPM; the server sends empty keepalives
  every 10 s and ":bye" when dropping a client. Taken from a web summary of
  that README, not from the firmware — verify against cq.morserino.info.
- **`INTERNET` permission** added to the main manifest (previously only
  present via Flutter's debug/profile manifests).
- Connection only lives while the WiFi Trx screen is open (no foreground
  service yet).


### WiFi Trx: no automatic registration packet
The automatic "hi" on connect was removed: other services use other commands. Users type what their service expects. Services and logs are stored in prefs (`trxServices`, `trxLog_<id>`); WPM in `trxWpm`.

### Keyer word gap follows the InterWord Spc pref
Firmware keyer/Trx modes end a word (m32_v6.ino interWordTimer) (InterWord Spc − 1) dits after a character ends. The app hard-coded 6 dits. `CwKeyer.wordGapDits` is now set via `setInterWordSpace` (KeyerScreen, WiFi Trx; Echo Trainer pushes 7 = old behaviour). Straight key path unchanged (7 dits from key-up; firmware uses the decoder there). Note: app default for `interWordSpace` is 40, firmware default is 7.


### Echo Trainer: Gebe-Tempo (Echo Speed Max) and self-synced prompt config
Training rollout Phase 1 (`docs/archive/training/P1-echo-grundlagen.md`). The answer is expected at min(prompt WPM, `echoAnswerWpmMax`); 0 = same as prompt. Firmware semantics (`m32_v6.ino` 2553-2561, 3166-3171) but 1 WPM steps and a new pref key, so the old `echoSpeedMax` (cap for Adaptive Speed) is not reinterpreted. The keyer WPM is now set per answer (`_applyAnswerConfig`), and the generator's WPM/spacing/Practice Set/Boost per prompt (`_applyPromptConfig`) — the Echo screen previously inherited them from whichever screen ran last (rule 2). Adaptive Speed is intentionally untouched until phases 5/6 (block-based like Adaptive Copy, own profile).


### Training profiles: separate settings for Hören (`hear`) and Geben (`echo`)
Training rollout Phase 2 (`docs/archive/training/P2-trainingsprofile.md`). Per-training values (wpm, kochLevel, groupLength, randomOption, maxWords, wordLengthMax, abbrevLengthMax, interCharSpace, interWordSpace, practiceChars, boostLevel) are stored as `profile.<hear|echo>.<field>` (`lib/content/training_profile.dart`). One-time migration (`profileVersion=1`) copies the old globals into both profiles; the globals stay in prefs untouched (rollback) but are no longer read by the trainings. Keyer and WiFi Trx keep the global `wpm`. Koch sequence stays global, only the lesson is per profile; spacing is per profile. Settings screen has a temporary Hören|Geben switch for the profile-backed fields (to be removed in Phase 3 when settings move into the training screens). Auto-detected weak chars (`CharStatsStore`) are still shared until Phase 4.


### Training settings live in a shared ⚙ sheet on each training screen
Training rollout Phase 3 (`docs/archive/training/P3-einstellungen-in-screens.md`). One `TrainingSettingsSheet` (`lib/ui/widgets/training_settings_sheet.dart`) serves Generator/Koch, Adaptive Copy (hear profile) and Echo (echo profile); it saves immediately to the profile/global prefs and the screen reloads them on close (native pushing stays in the screens, rule 2). ⚙ only in the setup state. The temporary Hören|Geben switch and all moved sections are gone from the global Settings; adaptive thresholds stay global keys but are edited in the Adaptive Copy sheet; character stats view/reset stays global. Practice Set groups are capped by the word-length setting; Echo now passes word/group length to the engine.


### Character statistics: separate tracks for Hören and Geben, shown inside each training
Training rollout Phase 4 (`docs/archive/training/P4-zeichenstatistik.md`). `CharStatsStore(track)` persists to `charStats.hear` / `charStats.echo`. One-time migration in `load`: the old single `charStats` (or the even older `adaptiveWeights`) becomes the hear track; the echo track starts empty (its data would be hearing weaknesses). Adaptive Copy and the Koch generator use hear, the Echo Trainer ("Adapt. Rand.") uses echo; echo still records only in that mode. `CharStatsScreen(track)` is opened via 📊 in the Koch generator / Koch echo title bar (no tabs, no entry in global Settings), with a per-track reset. The echo view has no unlock display (weakest characters first).


### Echo Trainer: optional block flow with result page (display only)
Training rollout Phase 5 (`docs/archive/training/P5-echo-bloecke.md`). Profile field `profile.echo.blockFlow` (0 = classic, default; 1 = blocks), chosen in the Echo ⚙ sheet. Block size is the profile's `maxWords` (0 → 10, sheet label "Wörter pro Block", 1..50); learn/preview targets (`fixedTarget`) never use blocks. Per word the screen records `WordResult` (target, first attempt, attempts, outcome first/afterRepeat/failed, first wrong index). The result page shows the first-try rate only (● counts, ◐ "right after repeat" is shown separately and not folded into the percentage — whether it becomes a half hit is decided in Phase 6; failed/revealed words count as wrong). `+` is played at block end; stopping mid-block discards the block. No suggestions, trend or stats changes yet.


### Classic flow is retired: adaptive becomes the default
User decision 2026-09-25 (training rollout, before Phase 6). The classic (firmware-style endless) flow gets no more work. From Phase 6 on, new features (suggestions, stats weighting) apply to the block flow only. Phase 7 removes the classic flow in all sections (Echo, Generator, settings, Adaptive Speed pref) and makes the adaptive/block flow the default. Until then classic stays as is.


### Echo Trainer: adaptive suggestions on the block result page
Training rollout Phase 6 (`docs/archive/training/P6-echo-vorschlaege.md`). Block flow only. Stats "Geben" are booked once per word after the first attempt in all echo contents except learn/preview (`CharStatsStore.recordWord`: first wrong char +4, neighbours +2, right word -1 per char, weights 1..20; chars before the error count right, after it not counted). Suggestions come from `evaluateEchoBlock` on top of `AdaptiveCopyEngine`, using the first-try rate only (right-after-repeat is not a hit) and the shared global adaptive thresholds: new Koch char, spacing tighter/wider, Hör-WPM +1, Gebe-Tempo +1 (only with a cap below Hör-Tempo, default unticked), weak-char chips (boost for one block). Tempo rises are blocked while Koch chars are still open and in the block that adds a char; widening is not. Block EMA is stored globally as `echoBlockEma`. Accepted values are applied on "Nächster Block"/"Beenden".


### Training: Koch is a character set, start page has Hören and Geben, classic flow removed
Training rollout Phase 7 (`docs/archive/training/P7-zeichenvorrat-startseite.md`, approved 2026-09-25). Hören (CW Generator) and Geben (Echo Trainer) each choose a character set (Koch lesson / all characters / practice set) and a content (random, words, abbreviations, call signs, mixed), stored per profile as `charset` and `content`; "Koch Trainer" is no longer a start card and Echo's "Adapt. Rand." is no longer a content (Koch + random always weights by weak chars in the block flow). Firmware basis: `kochActive` is only a character filter plus weighting. Koch sequence stays global, lesson per profile. Tapping a Koch char offers "Anhören"/"Mit Echo üben" (replaces Learn New/Preview buttons). Settings sheet shows only sliders that fit the chosen content. Classic flow is removed in Hören and Geben (incl. Adaptive Speed pref, display modes, each-word-twice, stop-after-word); the per-word echo flow stays. The paddle choice repeat/next is dropped for now and to be re-offered in the Hören block flow in Phase 8. Adaptive Hören for "all characters"/practice set has no unlock/boost/tempo lock (Koch only).


### Echo Think Time: grace period for starting the answer only (firmware fix 2026-09-15)
Training rollout Phase 8. Reference for this spot is `origin/master` commit `f98a409` ("Echo Think T. no longer delays the next prompt"), which is newer than the pinned V9.0; the submodule stays pinned. Before, the app restarted a silence timer of the full think time after every symbol, so every answer was followed by the think time again. Now (`echo_trainer_screen.dart`): the answer must begin within 1400 ms + inter-char + inter-word/3 (at the prompt speed) + think time after the prompt ends; without a first symbol the word is evaluated (wrong). Once the answer has begun, think time no longer applies: the word is evaluated when the keyer reports the word gap (`"  "`), with a fallback timer of max(3 s, 20 dits at the answer speed). Paddle choice repeat/next in the Hören block follows the firmware `Stop<Next>Rep` per group (profile field `stopEach`, default off); the Geben block has none, as in the firmware. Block trend (`blockHistory.<track>`): mean of the last 5 block rates against the 5 before, ▲/▼ from ±3 points, shown from 6 blocks on.


### Reaktionszeit dropped from Phase 8
User decision 2026-09-25: no reaction-time measurement. Depends on too many unrelated factors, no firmware equivalent, and the think time already covers slow starts. Echo also shows "Versuch n von max" from the second attempt and clears stale word/attempt text when a block starts.

## 2026-09-25: Firmware games are in scope (single player)
User decision: the games get ported, which reverses the earlier "out of scope"
in PORTING-MAP.md. They train the same skills (hearing, keying, Koch set),
and most of them build on parts the app already has: word lists, the Koch
set, the keyer, the decoder. Their multiplayer runs over ESP-NOW, which does
not exist on a phone, so it is left out. A replacement via our own server
would be a separate project. High scores go to SharedPreferences instead of
NVS. Open ports: GitHub issues #13–#15.

## 2026-09-25: Practice Stats are not ported
The firmware's `MorsePracticeStats` (listen/send statistics) is not ported,
and it stays that way. The app has its own statistics, built for the block
flows: per-character stats for Hören/Geben with firmware weighting (Phase 6),
block result, block trend and confusion pairs (Phase 8). In this form they
fit the app better. A second, firmware-like stats layer would duplicate them
without adding anything.

## 2026-09-25: CW Keyer and WiFi Trx get their own word gap

CW Keyer and WiFi Trx each keep a `profile.keyer|trx.interWordSpace` (⚙ in
the app bar, section `wordSpacing`), default 7 dits (firmware default). The
Echo/Hear value no longer leaks into them (it was 40, i.e. ~2 s at 20 WPM).
Only the word gap is offered: the firmware keys with
`interWordTimer = (InterWord Spc - 1) * dit` (m32_v6.ino:1857) and never uses
InterChar Spc when keying; Trx playback spacing derives from the received
speed. The status chips at the top of the CW Keyer were removed.

## 2026-09-25: Einheitliche Optik (Startseite Variante A)

Flache Karten ohne Rahmen, getönte Buttons (`widgets/app_ui.dart`), Space-Grotesk nur für Titel (OFL, `assets/fonts/SpaceGrotesk.ttf`), Monospace für Inhalte. Farben: Hören/Geben Teal, Keyer Violett, WiFi Trx Amber. Rot bleibt Fehlern vorbehalten (Grund: Rot wirkt wie ein Fehler).

## 2026-09-25: Morsel port — deviations from MorseMorsel.cpp

- **Games hub:** the start page gets a "Spielen" section with one "Spiele"
  tile leading to `GamesScreen`; each ported game is a card there.
- **Koch lesson:** starts at the Geben (echo profile) lesson; changes in the
  lobby apply to this visit only, like the firmware restoring `kochFilter`
  on exit. Koch sequence is the global one.
- **Word pool:** only words of letters/digits (a guess can hold nothing else),
  otherwise the same length and Koch filter.
- **Clue audio:** sent as per-letter patterns (`playPatterns`), not text:
  `playWord()` reads letter pairs such as AR/KN/AS inside a word as prosigns
  and drops the letter gap. The keyer is off while the clue plays (shared
  sidetone), so keying cannot cut the clue short as on the device.
- **Submit pause:** max(1200 ms, (keyer word gap + 1) dits at the keyer speed),
  the firmware's `interWordSpace + ditLength`, floor 1200 ms.
- **`<err>`:** the app decoder now emits `MorseDecoder.err` for 7+ dits, as in
  the firmware tree (`MorseDecoder.h` nodes 65/66). Morsel deletes the last
  letter; the Echo Trainer clears the answer, and a fourth "e" in a row counts
  as `<err>` unless it still continues the target (upstream fix 9aae6f6).
- **Controls:** encoder speed/volume -> -/+ for the keyer speed (saved as the
  global `wpm`), volume via the phone. Click = Skip button, long press = back.
- **High scores:** 7 entries in SharedPreferences `morselHi` (JSON), word
  length in `morselWlen`.
- **Clue start speed (app only):** the firmware fixes it at 48 WPM
  (`MSL_START_WPM`). The user found that far too fast, so the lobby has a
  start-speed slider 10..48 (default 48, `morselStartWpm`). Schedule stays
  -5 WPM per miss down to 18; a start below 18 stays at the start speed.
  High-score rows store the start speed and show it as a WPM column.

## 2026-09-25: Morse Invaders port — deviations from MorseGame.cpp

- Koch lesson: the sending lesson (Echo Trainer profile), since the game is
  pure keying (user's call). The firmware has only one global `kochFilter`.
- Extra life: the firmware keeps `nextLifeAt` in a function-static that is
  never reset, so later games in one session earn their first extra life
  late. Reset per game here.
- Start level is persisted; the firmware resets it to 1 on every entry.
- No character rotation option (`posInvaderOrient`): it exists for holding
  the Pocket sideways, irrelevant on a phone.
- Drawing is scaled: x from the 170 px width, y maps the fall path onto the
  available height, so fall times match the device. Game logic keeps the
  firmware units.
- Sound effects: new `playEffect` on the tone channel; keying cancels them in
  `CwTonePlugin.setPlaying`, like `updateSound()` dropping the effect when the
  keyer leaves IDLE.
- Game over offers "Play again" / "To menu"; exiting the whole game is the
  normal back navigation from the menu.

## 2026-09-25: QSO Bot port — deviations from MorseQsoBot.cpp

- Frontend is the WiFi Trx screen layout (user's call), not the firmware's
  keyer scroll display: bot overs are RX lines (shown one character ahead of
  the audio, like `emitNextBotChar`), keying is TX, status texts are info
  lines.
- Engine is UI-free Dart driven by a 20 ms timer (firmware: main loop with
  `delay(2)`). Timeouts, retry budgets and difficulty scaling are unchanged.
- Decoded input is converted to the firmware's `encodeProSigns()` form before
  the matcher: letters lowercase, prosigns as uppercase codes (`<sk>` -> K,
  `<err>` -> R, unknown -> U). Needed because the matcher tells `<err>` from
  the letter r by case.
- Sign-off `K` (uppercase = `<sk>` in the firmware) is written as `<sk>` in
  the templates (CLAUDE.md rule 3). All other template texts are verbatim.
- Bot playback via the generator's `playOne` at the bot's speed; no
  Farnsworth (the app's generator has none in `playOne`). The user's keying
  is not blocked while the bot sends; audio overlaps instead of the firmware
  pausing the bot's tick-driven playback while a paddle element is keyed.
- Own call: new pref `qsoMyCall` (the firmware reads `playerCall`, set in Fight
  the Pileup, which is not ported yet). WPM: own `qsoBotWpm` (default global
  `wpm`), like WiFi Trx's `trxWpm`. Word gap: the CW Keyer's
  (`profile.keyer.interWordSpace`), as the firmware uses the global value.
- Extra: a text field feeds typed words to the bot as if keyed (no audio),
  kept from the WiFi Trx frontend.
- Bot callsigns come from a small prefetched pool (native call is async);
  if it is empty, a plain random EU call is used.


## 2026-09-25: Memory Chain port — deviations from MorseMemoryChain.cpp

- Koch lesson starts at the Geben (echo profile) lesson; lobby changes apply
  to this visit only, like Morsel (the firmware writes `kochFilter` back).
- Lobby uses chips and a Start button instead of encoder/FN and the
  "key to start" gesture; speed is a +/- in the play screen (firmware:
  encoder). No in-game volume control (system volume).
- Sound prompt: the keyer is stopped while the prompt plays and restarted on
  the generator's 'done' (shared sidetone), which also discards keying during
  playback like the firmware's `clearPaddleLatches()`.
- Settings persisted as `memChainOpt` (bit 0 calls, bit 1 sound, as the
  firmware's `mcopt`); high scores as JSON in `memChainHi` /
  `memChainHiCalls`.
- Undecodable patterns and `<err>` count as a wrong answer (any keyed
  character is judged, as in the firmware).

## 2026-09-25: CW decoder via microphone — deviations from goertzel.cpp / MorseDecoder.cpp

- **Split:** Kotlin only captures PCM (`MicInput.kt`); Goertzel and the
  decoder run in Dart on sample time, so they are unit-testable with
  synthesized audio and behave the same live and in tests.
- **Sample rate 16 kHz** instead of 11905 Hz; block length chosen to keep the
  firmware bandwidths (Wide ~700 Hz = 23 samples, Narrow ~175 Hz = 91).
- **Adjustable pitch** (firmware: fixed 698 Hz, the line input is tuned to
  it). The Goertzel uses the exact frequency, not the nearest integer bin.
- **Normalized magnitudes + user threshold:** the firmware's fixed ADC-scale
  `magnitudelimit_low` becomes a floor in dBFS (default -40) with a level
  meter; a phone microphone's level varies far more than the device's line
  input. The automatic limit itself is unchanged, so with constant noise
  above the floor it follows the noise (as on the device).
- **Monitor tone default off:** the device always plays the decoded tone on
  its speaker; on a phone the microphone would pick it up again (feedback).
- **Audio decoder only:** the firmware's decoder mode also decodes a straight
  key on the paddle jack (keyDecoder); not ported, the keyer is stopped on
  this screen. Output is always uppercase (the app's convention), prosigns
  as the tree shows them (`<KA>`), `<err>` is shown, not applied.

## Build identification (2026-09-26)

The app now goes to other users, so each APK must be traceable to a source
state. `app/build.gradle.kts` runs git at build time and stamps
`BuildConfig.GIT_SHA`, `GIT_DIRTY` and `BUILD_TIME`; `versionCode` is the git
commit count (monotonic without manual bumping; falls back to the pubspec
build number outside a git checkout). `versionName` still comes from
`pubspec.yaml` and is bumped by hand per release, with a matching `vX.Y.Z`
git tag. Shown in Settings → Info via the settings channel (`getAppVersion`).
Builds meant for others: `tools/build_release.sh vX.Y.Z` (since 2026-09-28,
see "No local identifiers online"), which builds the tag from a clean clone
(Commit must not show `-dirty`). ~~Release builds are still signed with
this machine's debug key~~ — superseded 2026-09-28 by "Play Store
preparation" (upload key).

## User manual: Markdown sources, both languages, built like the firmware's (2026-09-26)

The app now reaches other users, so it gets an end-user manual in `manual/`,
modelled on the Morserino-32's own (`reference/Documentation/User Manual/`):
Markdown sources per language (`manual_de.md`, `manual_en.md`), built with
pandoc → HTML → weasyprint → PDF by `manual/build.sh`, and the built HTML/PDF
committed so they can be handed out next to the APK. EPUB is available from
the script but not committed. The title page is stamped with the pubspec
versionName and the git commit, the same identifiers Settings → Info shows,
so a manual can be matched to an APK.

Written from the code, not from the firmware manual (no text copied from it;
it is CC BY 4.0 but the app's behavior differs in many places). Detail level
follows the firmware manual: every setting with range and default; the
adaptive mode is spelled out with its actual formulas and constants (per-char
EMA α = 0.2, block EMA with the user's α, 70/90 % thresholds, 2-block
hysteresis, 20 occurrences, weak = ≥ 8 attempts and ≥ 12 %, no tighten/speed-up
while Koch chars are still open), so users can see why a suggestion appears.

Rule (CLAUDE.md rule 10): every user-visible change updates both languages in
the same change and rebuilds; `build.sh` fails on broken internal links so a
renamed heading can't silently break cross-references. Headings that pandoc
can't turn into a clean ID (e.g. containing ⚙) carry an explicit `{#id}`.

**Screenshots (2026-09-26):** separate DE and EN screenshots (the UI text
differs), light theme (reads better in print), status bar cropped, 540 px
wide, quantized to 128 colours so the 64 images stay ~2 MB in git. Single
screenshots float beside the text, 2–3 related ones sit side by side with a
caption. Taken from the real app on the phone via adb (`manual/tools/`):
accessibility labels for navigation, the learned paddle keycodes (113/114)
for keying. `input keyevent` jitter makes keying reliable only at ~8 WPM, and
the `monkey --port` server does not work on this phone. The HTML embeds the
images (`--embed-resources`) so it stays a single file to hand out.

## Listen: Boost Practice merged with the weak-character boost (2026-09-26)

Before, a Listen block overwrote the generator's practiceChars/boostLevel with
the weak chars (level 1, or 0 when there were none), so the profile's Practice
Set + Boost Practice never applied in Listen. Now `AdaptiveCopyBody` pushes the
**union** of the profile's practice chars and the included weak chars, at
`max(ownLevel, weak ? 1 : 0)`, where ownLevel counts only if the practice set
is non-empty (a level without chars must not push weak chars to Strong on its
own — Strong was too extreme per 2026-09-23 feedback).

Chosen over "practice set first, weak chars only if room" (the native boost is
a re-draw weighting with no slots, so "room" has no meaning) and over a profile
switch picking one of the two (extra setting, and the two don't conflict).
Trade-off: a larger combined list dilutes the boost per char; weak chars can
still be tapped out. Words/abbreviations stay unboosted, as in the generator.

## Manual: HTML/PDF and screenshots only per release (2026-09-27)

Rebuilding HTML/PDF (~3 MB PDFs per language in git) and retaking
screenshots via adb on every user-visible change was too much overhead per
the user. Rule 10 now splits it: the Markdown sources (`manual_de.md`,
`manual_en.md`) are still updated in the same change, both languages; the
build (`manual/build.sh`) and the screenshot retakes happen only when an
official `vX.Y.Z` is cut. Screens that changed in between are tracked in
`docs/STATUS.md` → "Manual: pending for next release", so nothing is
forgotten at release time. Side effect: the committed HTML/PDF always match
the last release (their title page already names version + commit), which
is what gets handed out next to the release APK anyway. Broken internal links
are now caught at release build instead of per change.

## UI terminology glossary (2026-09-27)

Prompted by outside feedback (Sia): the Word selection card said
"Gruppen-Länge" and "Wörter pro Block" for the same unit, and a sweep found
the same kind of drift across the app (three words for sending speed, two for
high scores, "Punkte" meaning both dits and score, ~40 hard-coded English
labels showing in the German UI). This glossary is binding for new UI text
and for `manual/manual_{de,en}.md`; check it before adding a string.

**Firmware menu names are translated, not copied** (user-confirmed
2026-09-27 over "all English" and "translated label + firmware name as
hint"). Supersedes the earlier
convention (manual intro) of showing Morserino menu names like `Interchar
Spc`, `Random Groups`, `Echo Prompt` verbatim in English: it was applied to
only half the settings (`Tone Shift`, `Max # of Words`, `Echo Repeats`,
`Length Rnd Gr` were already translated), which is exactly what made the UI
inconsistent. The firmware name now appears once in the manual's mapping
table (`Morserino-Begriffe` / `Morserino terms`), so M32 users can still
find their way. Exceptions kept verbatim because they are proper names:
keyer modes (Iambic A/B, Ultimatic, Non-Squeeze, Straight), Koch sequence
names (M32, LCWO, CW Academy, LICW), CurtisB, product/screen names (CW
Keyer, Echo Trainer, QSO Bot, WiFi Trx, Morsel, Morse Invaders, Memory
Chain, vband), WPM, Koch, prosign mnemonics.

| Concept | Deutsch | English | Not |
|---|---|---|---|
| Unit between two word gaps | Wort | word | — |
| …when content is purely random characters | Gruppe | group | "Wort" for random groups |
| Label counting those units | „Gruppen pro Block“ (Zufall) / „Wörter pro Block“ (sonst) | Groups / Words per block | fixed "Wörter" |
| Length of a random group | Gruppenlänge | Group length | Gruppen-Länge, "(Zufall)" suffix |
| Receiving training area / activity | Hören | Listen (area), listening (noun) | hearing |
| Sending training area / activity | Geben | Send (area), sending (noun), key (verb, paddle action) | Senden (DE) |
| Speed of your own sending | Gebetempo | sending speed | Gebe-Tempo, Geben-Tempo, answer/keying speed |
| Speed of what is played | Tempo / Hörtempo | speed / listening speed | Hör-Tempo |
| Time unit | Dit (Pl. Dits), Dit-Länge | dit(s) | Punkte |
| Pause between characters | Zeichenabstand | character spacing | Interchar Spc |
| Pause between words | Wortabstand | word spacing | InterWord Spc, Wortpause (as a setting name) |
| The call sign | Rufzeichen | call sign (label: "Call signs"; "Calls" only in compact game tables) | Callsigns, Call Signs |
| Adaptive block flow | adaptiver Modus | adaptive mode | Adaptive Copy, Adaptiv, Adapt. Rand. |
| Own character selection | Übungsset | practice set | Practice Set (DE) |
| Weighting it up | Übungsset bevorzugen: Aus/Mäßig/Stark | Boost practice set: Off/Moderate/Strong | Boost Practice |
| Order of Koch characters | Koch-Reihenfolge | Koch sequence | — |
| Echo prompt mode | Vorgabe: Ton/Anzeige/Beides | Prompt: Sound/Display/Both | Echo Prompt |
| Characters used in random groups | Zeichen für Gruppen | Group characters | Random Groups |
| Game score list | Bestenliste | High scores | Highscores (DE) |
| Start/stop buttons | Start / Stopp | Start / Stop | English in DE UI |

**Style rules.**
- German compounds without hyphen (Gruppenlänge, Gebetempo, Tonversatz),
  hyphen only next to abbreviations/foreign parts/names (Koch-Lektion,
  Dit-Länge, CW-Decoder, Paddle-Tasten, Start-Level). "z. B." with space.
- English: sentence case for all labels, buttons and section headers
  ("Next block", "Tone softness"); ALL CAPS only where the design uses it
  on purpose (status lines, big buttons). American spelling ("practice" as
  verb too).
- No redundant scope suffixes like "(Zufall)", "(nur Wörter)", "(Echo)" when
  the surrounding section or "Gilt für" hint already says it.
- All user-visible text goes through `Strings.t()`; a literal in a widget is
  only OK for the proper names listed above.

## Koch character tap: playback tile, long press for echo (2026-09-27)

Replaces the Anhören / Mit Echo üben bottom sheet (P7 decision 6), per Sia's
suggestion, user-confirmed: tap plays the character 3× with an overlay tile
(character + code, elements light up in sync); long press opens the echo
drill directly. The tile closes after the last repetition; a tap anywhere
or Back cancels at once (user-requested). Cancel uses a new generator method
`stopOne` (generator.stop() only), because the existing `stop` also
restarts the keyer, which the Geben start screen keeps stopped.

The row shows the whole Koch sequence; characters beyond the lesson are
dimmed but tap/long press still work (user request), so one can listen ahead.
Only the display changed: content generation still uses kochActiveChars().

**Long press → CharPracticeScreen** (user request, replaces the Echo
Trainer's fixedTarget drill, i.e. the port of Learn New Chr / Preview Char).
The character replays in a loop (user-corrected: no tap-to-replay). After
each play a pause runs, its own setting `charPracticePause` (1–20 s, default
4 s, gear icon on the page). First tried with the Echo Trainer's start
deadline (1400 ms + inter-char + inter-word/3 + Echo Think Time), but that is
~12 s at the defaults, too long here, and needs vary per person (user
feedback); a separate key keeps Geben's think time untouched. Keying back
within the pause is optional. A keyed character gets right/wrong feedback (and the confirm tone
if enabled), then replays after 1.2 s / 1.5 s as in the Echo Trainer;
silence replays after 400 ms, like the firmware's KOCH_LEARN/KOCH_PREVIEW
empty-answer branch. Nothing is counted or written to CharStatsStore/block
history. The keyer is stopped
while the prompt plays so prompt and keying never overlap. Settings come
from the Geben profile (wpm, answer speed cap) and the global keyer/tone
prefs, pushed on entry (rule 2).

**Element events.** `CwGenerator.playChar()` fires `onElement(idx, on)` at
each element's key-down/key-up; MainActivity forwards them on the generator
event channel as `elementOn`/`elementOff` (value = element index within the
character). The display is driven by these rather than by Dart-side timing,
so it cannot drift from the audio. Emitted in every mode; existing
listeners ignore unknown types.

**One stream per channel.** A second `receiveBroadcastStream()` on the same
EventChannel replaces the first one's platform message handler, so only the
newest subscriber receives events. `char_playback_overlay.dart` therefore
shares one stream between the tile and `playCharThrice()` (found on device:
the tile stayed grey).


## Echo answer word end follows the spacing settings (2026-09-27)

User report: with group length 2 the answer was scored after the first
character when pausing briefly. Cause: the Echo Trainer pushed a fixed
`setInterWordSpace 7` (6 dits after character end, ~0.4 s at 18 WPM), far
tighter than the firmware. Firmware, `m32_v6.ino` keyer IDLE path, echo
branch: `interWordTimer = 2*interCharacterSpace + ditLength +
interWordSpace/8`, with `interWordSpace = max(IW, IC+4)` from
`updateTimings()`; its comment says this is meant to allow longer pauses
between characters "like in listening". Straight key goes through
`MorseDecoder.cpp` (INTERCHAR_), where echo mode uses `lacktime = IW + 1`
dits from key-up.

The app now does the same with the Geben profile's IC/IW:
`_answerEndDits = round(2·IC + 1 + max(IW, IC+4)/8)` for the paddle keyer
and `IW + 1` for the straight key, pushed in `_applyAnswerConfig()` before
every answer (an accepted spacing suggestion changes IC/IW mid-session).
Dits are at the answer speed (the firmware has only one speed; the keyer
measures in its own dits). No separate setting: the existing spacing
sliders now also govern the answer, and adaptive spacing makes the answer
stricter over time. The answer safety timer is raised to that gap + 20 dits
(min 3 s) so it never fires first.

`CwKeyer.straightWordGapDits` (was hard-coded 7) is new, set via
`setStraightWordGap`. `setInterWordSpace` resets it to 7, and the Echo
Trainer pushes `setInterWordSpace 7` on dispose, so other screens don't
inherit the long echo gaps (rule 2). Supersedes the "Echo Trainer pushes 7 =
old behaviour" note in the keyer word-gap entry above.

## Gebetempo floor 10 WPM (2026-09-27)

User request: 5 WPM as the lowest answer speed is uselessly slow. The
Gebetempo cap (`echoAnswerWpmMax`, 0 = same as Hören) now starts at
`kGiveWpmMin = 10` (lib/content/echo_suggestions.dart) on the Geben start
page slider, the ⚙-sheet slider and the −/+ stepper on the result page. The
sliders' leftmost notch (9) stands for "same as Hören". Stored values 1–9
are raised to 10 on load (`kGiveWpmCap`). App-only setting, no firmware
counterpart to check against.

Extended the same day (user request): the listening speed of Hören and Geben
also starts at 10 (`TrainingProfile.minWpm`, `clampWpm()` on load; also the
home tiles, CharPracticeScreen and the ⚙ sheet's seconds display);
`kGiveWpmMin` now refers to it. CW Keyer, WiFi Trx, QSO Bot and the games
keep 5–60.

## Hören: typing mode with an own on-screen keyboard (2026-09-27)

App-only extension, no firmware counterpart. Concept + mockups:
https://claude.ai/artifact/733FKS7KDyoeJyiu1nmctd (private). All points
confirmed by the user on 2026-09-27:

- **Mode choice:** the Hören start page gets two start buttons, **Papier**
  (today's flow, unchanged) and **Tippen**; the last used one is filled.
  "Nächster Block" stays in the current mode; switching only via the start
  page.
- **Flow:** one word/group per step (same mechanism as "Nach jeder Gruppe
  anhalten"). Typing is accepted from the first tone; the check runs after
  the word has finished: automatically once the input has the word's length
  (+0.4 s in which ⌫ cancels) or earlier with ⏎. Right: ✓, next after ~1 s.
  Wrong: the word is replayed at once, empty field, first attempt shown
  small and struck through (no hint where the error was). After the last
  attempt or **Passen**: solution 2 s, then next. Timings as in Geben.
- **Attempts per word:** ⚙-sheet setting 1–3, default 2 (1 = no retry).
- **Passen** is a fixed key bottom left, available in every attempt (in the
  first attempt = "nothing recognised"); ⏎ wide bottom right. No confirm
  dialog. No "hear again" button; the replay is the second attempt.
- **Keyboard:** own widget, not the system keyboard. QWERTY + digit row, all
  keys always at their fixed position; keys outside the charset are drawn
  inactive (outline, faint label, no action, no vibration). Punctuation row
  (`. , : - / = ? @ +`) only if the charset has punctuation; prosigns
  (AS KA KN SK VE BK, one key each, ⌫ deletes as a whole) in the bottom row
  only if the charset has prosigns. No space key. Key preview bubble. No key
  click sound (would clash with the CW tone), short vibration (switchable).
  The vibration is native (`keyHaptic` in MainActivity: composition
  primitive CLICK, ~45 ms, usage TOUCH; fallbacks HEAVY_CLICK / 12 ms pulse),
  not Flutter's `HapticFeedback.selectionClick()`, which became a barely
  perceptible tick on Android 17. THUD (257 ms) felt like rumbling, a
  one-shot buzz like shaking; CLICK feels like a knock (tested on the test phone).
  Portrait only for now; landscape maybe later.
- **No time pressure:** no think-time limit after the word.
- **Statistics:** same Hören statistics as the paper mode (shared profile,
  shared weak chars, block EMA, trend, Koch unlock). Only the **first**
  attempt counts (as in Geben); passing in the first attempt = every char of
  the word wrong. Per-char grading via Levenshtein alignment with backtrace:
  substitution/deletion = that played char wrong; extra typed chars are
  ignored (a char that was not played cannot be wrong).
- **Trailing double key (issue #62, 2026-10-11):** the live check no longer
  needs an exact match: the played word followed only by repetitions of its
  last character (`ABCC` for `ABC`) counts as right (`isTypedRight()` in
  `copy_grading.dart`) — no ✗, no repeat, green dot. Before, the group was
  repeated (yellow/red dot) while the per-char statistics ignored the extra
  key (0 errors): the two disagreed. Every other extra character (`ABCE`,
  `AABC`) stays wrong. Side effect: for a group ending in a doubled char
  (`ABB`), `ABBB` is accepted too.
- **Word gap in typing mode (one rule, 2026-10-14):** the app waits for the
  user after every word, so the inter-word gap has no effect there. Only the
  **inter-character** gap counts, in four places: (1) the adaptive spacing
  suggestions only change the char gap (`_stepPendingSpacing`, suggestion row);
  (2) the tempo/spacing card shows only the char gap once a typing block has
  started (`typing:` in `TempoSpacingSection`; the stored word gap stays
  untouched, never below the char gap); (3) the ⚙ sheet is shared by both
  modes and opened before the mode is chosen, so its word-gap slider stays and
  a note below the sliders says it applies to paper only
  (`settings_word_spacing_hear_note`); (4) the `eff.` value uses the char gap
  only, with the word gap fixed at the normal 7 dits so it equals the WPM at
  char gap 3 (`effectiveWpm(..., typing: true)` in `content/effective_wpm.dart`,
  tested). Paper mode and the start screen (mode not chosen yet, two start
  buttons) count both gaps.
- **Send: "Answer pause" instead of "Word spacing" (2026-10-17):** in Send
  (profile `echo`) one word is played at a time, so the word gap is never
  heard; it only sets the answer window (start deadline: IW/3, end of the
  answer: IW/8, straight key: IW + 1, see `echo_timing.dart`) and feeds the
  spacing suggestions. The slider is therefore called "Antwortpause"/"Answer
  pause" and lives only in the ⚙ sheet, section "Echo Trainer", right after
  the think time, each with a help line (what they do, which phase). The
  practice screen shows only character spacing and the two speeds
  (`TempoSpacingSection(showWordGap: false)`; `eff.` counts the gap at the
  normal 7, like typing mode). **Decoupled from the character spacing
  (2026-10-17):** no "never below char gap" lock and no pulling along in Send;
  the paddle path still uses `max(pause, IC + 4)` inside (firmware), the
  straight key uses pause + 1 directly. Adaptive suggestions in Send change
  only the character spacing (`EchoSuggestions.newInterWord` is gone);
  "spacing at char speed" (the WPM may rise) now means char gap <= 3 alone.
  The key `interWordSpace` and the timing formulas are unchanged. Think time
  slider now starts at 0 (firmware range 0-20; the 1 was an unrecorded port
  deviation).
- **Tempo + spacing block, one component (2026-10-14):** `TempoSpacingSection`
  (`widgets/tempo_spacing_section.dart`, inside a `SettingsCard`) is the one
  look for speed and pauses: "Tempo" slider with the effective speed in
  brackets behind the WPM (`20 WPM (eff. 7)`, replaces the separate "Effektiv:"
  line), then −/+ rows for Zeichenabstand and Wortabstand ("Dits · s" sub
  line). Used by the Sätze, Mini-QSO and Q-Groups setup screens (copies of the
  old block removed) and by Hören. In Hören and Geben it is `compact` (denser
  sliders and rows, no undo snackbar that would cover the buttons) because
  height is short; the "Dits · s" sub line stays so the block looks the same
  everywhere (the touch paddles are gone from the start screen, which pays for
  it); on screens lower than 700 dp the compact variant drops the sub line. Placement in Hören: at the bottom of the scrolling start area (above the
  start buttons when there is room, scrolling with the content on small phones
  — the fixed variant overflowed the 360×640 / scale 1.3 overflow test) and
  directly above the buttons on the result screen (`_controls()` in `generator_screen.dart`, rendered by the body via
  `AdaptiveCopyBody.controls`). It is **not** shown while a block runs (paper:
  the slider was disabled anyway, typing: keyboard on screen), not on
  "Gesendet" (unimportant at that point) and not on the word-marking screen. Practice area keeps "auf dem Weg
  zu", weak characters and hit rate. Geben (Echo trainer) uses the same block
  with a give-speed slider on top (`leading` slot, `speedLabel` "Hören"): the
  spacing rows follow the Hören slider directly because they belong to the
  prompt speed, not to the give speed (leftmost notch "wie Hören"; straight
  key: disabled slider showing the measured speed). It replaces the two start
  sliders and the small −/+ tempo switches of the result page; the result
  buttons stand side by side like in Hören (Beenden left, Nächster Block
  right). The touch paddles are only shown while a block runs (no function on
  start and result screens) and are then the last element at the bottom like in
  Keyer, WiFi Trx, QSO bot and the games; Stop moves to the app bar while a
  block runs (replacing the stats and settings icons, which are hidden then;
  precedent: the QSO bot has Start/Stop at the top; the back arrow also
  stops), Start stays the big button at the bottom of the start screen; hiding them when an external key interface is
  detected is issue #95. A manual spacing change overrides the matching
  suggestion (`_setSpacing`). Not yet converted to this block: the ⚙ sheet
  sliders, Adventure sheets.
- **After the block:** the usual "Gesendet" page, errors pre-marked from the
  first attempts, typed text under each group; marks can be removed by
  tapping (typos). Then the **unchanged** result page (no ●◐○ split, no
  confusion list).

## System font size: capped at 1.3 (2026-09-27)

- The Android font-size setting is honoured, but clamped to **1.3×**
  (`kMaxTextScale` in `widgets/app_ui.dart`, applied app-wide via
  `MediaQuery.withClampedTextScaling` in `main.dart`'s `MaterialApp.builder`).
  Pixel offers 7 steps (≈0.85 … 2.0); 1.3 is step 4. Beyond that the
  training screens (fixed-height typing view, half-width buttons, 7 home
  cards) stop fitting. Fully ignoring the setting was rejected: many users
  are older and set large fonts on purpose.
- **Fixed-geometry elements ignore it** (`NoTextScale`): the CW keyboard and
  the Koch character tiles in `CharsetHeader` — their labels are already
  sized for the box.
- **Fixed heights that hold text** (kept fixed so the layout doesn't jump
  between states) are multiplied by `textScaleOf(context)` instead of being
  literal pixels: typing-mode slots, Einzelzeichen-üben feedback line,
  Memory Chain prompt box.
- `AppButton` labels are one line and shrink to fit (`FittedBox`) instead of
  clipping; horizontal padding reduced to 12.
- Long scroll areas use `ScrollHint` (scrollbar only while scrolling + bottom
  fade while there is more, 2026-10-14): Hören "Gesendet" overview, Hören result page, and the
  home screen, which switches from 7 height-sharing cards to fixed-height
  cards in a scroll view when the screen is too short for them.
- **Android "Display size" (Anzeigegröße) is ignored entirely**:
  `MainActivity.attachBaseContext` overrides `densityDpi` with
  `DisplayMetrics.DENSITY_DEVICE_STABLE`, so FlutterView always gets the
  stock devicePixelRatio. It scales everything (not just text), so there is
  nothing to cap sensibly; enlarged, the fixed-geometry screens break.
- Test: `android/test/text_scale_test.dart` pumps the home screen at scales
  0.85–2.0 on two phone sizes and fails on any overflow.

## Text adventure: Zork I–III in CW (2026-09-27)
App-only feature, no firmware counterpart (the firmware's own text adventure
"Radio Cave" is unrelated, see GitHub issue #14). Concept with mockups (private
artifact): https://claude.ai/artifact/72w1sXjGBDmTx6TG4a4qVa.

- **Source and license.** Microsoft released Zork I–III under the MIT License
  (Nov 2025, historicalsource/zork1–3). The compiled story files in each
  repo's `COMPILED/` are used unmodified (`android/assets/zork/`, provenance
  in its README); no ZIL compiler needed. The license covers the code, not
  the "Zork" trademark (Microsoft says so explicitly), so the card and the
  game screen say "Text-Adventure" / "Teil I–III"; the works' titles appear
  only in the selection list and the credits, with a non-affiliation note.
  No logo or box art.
- **Own interpreter in Dart** (`lib/zmachine/zmachine.dart`, Z-machine v3
  only — all three story files are v3). Not Frotz: GPL, and an NDK bridge for
  something with no timing needs. Pure Dart, no audio/UI; testable headless.
  Proof: `test/zmachine/zmachine_test.dart` plays a complete Zork I solution
  (`zork1_walkthrough.txt`, route after eristic.net, fights as `!until`
  loops) and requires 350/350 points. Fixed seed; `tool/zplay.dart` is the
  dev player for writing/fixing walkthroughs.
- **Own snapshot format ("NCWZ"), not Quetzal.** Autosave, save slots and
  undo are taken *between* commands (machine sitting in `sread`), which
  Quetzal can't express portably; export was declined by the user, so
  portability buys nothing. In-game SAVE hands a snapshot to the host (new
  slot, named "room · score"); in-game RESTORE pauses the machine until the
  host picks a slot (`completeRestore`).
- **Audio-only character replacement** (`lib/adventure/cw_text.dart`): the
  screen shows the game's text unchanged; for `playOne()` `' " ( ) [ ] *`
  etc. are dropped, `!` → `.`, `;` → `,`, `&` → AND, paragraphs get a double
  word gap. `CwGenerator.kt`'s table is not extended (user decision).
- **Playback = one `playOne()` per answer**, word highlight by counting the
  generator's `char` events against the words' played lengths. This only
  works because the audio string contains nothing but playable characters
  (unknown ones would be skipped silently and desync the count).
- **CW scope** "Room / message": the first line equals the status-line room
  → room name only; otherwise first sentence. "First sentence" includes a
  leading room-name line.
- **Settings**: own prefs `adv.*` for all three games (wpm, one spacing pair
  — user decision, same ranges/coupling as the Geben sheet; scope; show
  text; verbosity). First visit copies wpm/spacing from the Hören profile.
  Pushed to the generator on entry and before every play (rule 2).
  Verbosity is applied by sending BRIEF/SUPERBRIEF/VERBOSE silently — checked
  in all three games that these cost no move.
- **Undo**: 20 snapshots in memory, not persisted (the original has none;
  user approved).
- **Input** (step 2): the Hören `CwKeyboard`, pass key = space. Paddle input
  (step 3) will use `<AR>` / K / button to send and `<ERR>` = delete last
  word (user decision).
- **Keying** (step 3): shared `CwKeyer` + `MorseDecoder` (unknown = `*`),
  like the QSO Bot; the keyer runs for the whole screen, so a hardware
  paddle also works with Input = Keyboard. Keyer mode / CurtisB / ACS from
  the keyer prefs, speed = own "Geben" value (`adv.giveWpm`, 0 = like
  listening). Word end = the Geben learn mode's rule on the adventure's
  spacing pair: 2 × IC + 1 + max(IW, IC + 4) / 8 dits (straight key
  IW + 1), pushed with every speed/spacing change; dispose resets the
  keyer's word gap to 7 (rule 2). `<AR>` decodes as `+` (same code; no game
  uses `+`) and sends at once; "K" only counts when it is a whole word at a
  word gap (no word K in the three dictionaries). Other prosigns are
  dropped. Input is ignored unless the game waits for a command and the
  screen is the top route (sheets, saves page). The first keyed element
  stops playback (`stopOne`, which leaves the keyer running). Default input
  = paddle (concept order).
- **Map** (step 4, `lib/adventure/adventure_map.dart`,
  `lib/ui/adventure_map_screen.dart`): rooms = children of the start room's
  parent; exits = direction properties 31..19 (N E W S NE NW SE SW U D IN
  OUT LAND, from `<DIRECTIONS …>` in 1dungeon.zil), by length: 1 = UEXIT,
  4 = CEXIT, 5 = DEXIT → drawn; 2 = NEXIT, 3 = FEXIT → not (routine). Room
  positions are hand-placed per game in `assets/zork/<id>_map.json`
  (Zork I: 110 rooms), which also holds the TOUCHBIT attribute number (Zork I
  3, Zork II 2, Zork III 9 — found by checking which attribute only the start
  room has), FEXIT targets from the source ("extra": maze diodes, trap door,
  grating, chimney) and "jumps": pairs too far apart for a line, drawn as a
  note under both rooms. No images from Infocom/fan maps (not MIT).
  "Visited" = TOUCHBIT rooms + walked paths; a path is recorded only when
  one command moves between rooms the map connects (teleports and "N. N"
  don't draw false paths). Walked paths are saved with every save (auto and
  slots, key `walked`), truncated on undo, cleared on restart (menu and the
  game's RESTART). "Whole map" asks every time (user request 2026-09-28;
  first built as once per part), until "Don't ask again" in the dialog sets
  `adv.mapWarn` = false; back on in the adventure settings (section Map).
  Parts without a layout file show no map button. Tests: every room placed,
  no overlaps, no line through another room, and every direction step of
  the full Zork I solution walks a connected pair.
- **Step 5 (2026-09-28)**: solution scripts for Zork II (400/400) and Zork
  III (7/7, reaches the Treasury) at seed 1, written from the eristic.net
  walkthroughs; random parts use `!until` (carousel/low room via "w. se",
  wait-outs via `diagnose` until "perfect health"; the diamond maze was
  stepped by the window's glow per DIAMOND-MOTION in 2actions.zil).
  **Interpreter change:** storew/storeb (and word writes) outside dynamic memory are
  now dropped. Zork II's PICK-ONE on the FANTASIES table (the Wizard's
  "Fantasize") has no counter word, prints a garbage string and writes into
  static memory; keeping the write corrupted code and crashed the game
  (illegal opcode). Infocom's paging interpreters lost such writes. The
  garbage line itself is the original's behaviour and stays.
- **Maps II/III**: layout files add `"directions": 14` (CROSS = 18, not a
  direction in Zork I), TOUCHBIT 2 / 9, and `labels` (free text; Zork III's
  three museum copies 948/776/777). Routine exits from the ZIL: Zork II
  balloon levels, bucket in the well, cage, cake sizes (Tea/Posts Room),
  bank walls (Depository ↔ Small Room/Vault); Zork III viewing-table
  visions, Beam Room → Hallway, mirror box in/out, Royal Puzzle, prison
  cell rotation. Mirror box, table visions, viewing-room exits, ledge jumps
  and the diamond stairway are notes, not lines. The map test's path check
  skips Zork II's diamond maze (DIAMOND-LOSS drops you in a random room).
- **Playback and help follow-ups (2026-09-28, user request)**: "Stopp"
  became **Pause / Weiter**; resume replays from the start of the word that
  was playing (the generator's `stopOne` can't hold mid-word; a word is the
  unit the display and `_heard` already track). The **Text** (eye) button
  toggles: hiding clears `_heard`, so the words reappear as they are played
  again — in every "Show text" mode, including "Always" (which now starts an
  answer with `_revealed` = true). Replay (user decision): **Nochmal tap =
  the sentence** playing (during the gap right after a word: its sentence;
  stopped: the paused/last word's), **hold = whole answer** (like `?`),
  **tap a word = only that word**. Sentence and word end paused with Weiter
  at the next word, so listening goes on where it was. The help
  sheet explains this under "Abspielen". The command
  sheet ends with "What it's about" per part: goal and scoring (Zork I 350,
  II 400, III 7 "potential"), moves (MOVES counts parsed commands; Zork I/II
  skip CLOCKER for SCORE/SAVE/BRIEF etc. — gmain.zil; Zork III's main.zil
  counts all) and death (I/II: SCORE-UPD −10 and RANDOMIZE-OBJECTS; Zork I
  ends at the third death, Zork III at the fourth) — from the historicalsource
  ZIL, not from memory.
- **App icon (2026-09-28, v1.2.0)**: design by Sia, OE1LMR (the user's friend),
  delivered as a finished rounded-square JPEG (`android/tool/icon/
  icon_source.jpg`). Launchers mask icons themselves, so
  `tool/icon/make_icon.py` rebuilds the blue panel full bleed (a colour
  plane fitted to the panel outside the logo) and lifts the logo with its
  shadow off by its difference from that plane. Adaptive icon (API 26+):
  opaque foreground with the logo at 56 % of the 108 dp layer, background
  colour `#5874A8`; legacy `ic_launcher.png`: rounded square, logo at 78 %.
  Re-run the script after changing the source.
- **New app logo (2026-10-06)**: Sia, OE1LMR, redesigned the logo (teal "C"
  ring around a purple-to-orange "W", flat navy panel). Same pipeline: new
  `icon_source.jpg` (1280 px), `make_icon.py` adapted (panel bounds, corner
  radius, alpha threshold; legacy icon logo at 70 %, was 78 %, the larger
  "C" touched the edge), adaptive background colour `#122241`. Also
  replaced: README icon (`icon_rounded.png`), landing page
  `site/img/icon.png`. `android/tool/icon/social_preview.png` (1280x640) is
  for GitHub's social preview (Settings, manual upload; no API). Play
  graphics and manual still carry the old look: see "pending" in STATUS.md.
- **Games order (2026-09-28, user request)**: Morse Invaders, Text-Adventure,
  Morsel, Memory Chain — on the games page and in the home tile subtitle.
- **Manual file names carry the version (2026-09-28, user request)**:
  `manual/build.sh` writes `NextCWTrainer_Handbuch_v<version>.{html,pdf}` /
  `NextCWTrainer_Manual_v<version>.*` (version from `android/pubspec.yaml`),
  so a PDF passed around on its own still shows which release it belongs to.
  Only the current release's build stays in `manual/` (the script deletes
  the others; older ones live on their GitHub releases), and the script
  rewrites the links in `README.md` and `manual/README.md`. The v1.2.0 files
  were renamed accordingly. Release assets use the same versioned names.
- **Author credits (2026-09-28, user request)**: Christian Konecny, OE1CKO,
  as developer in Settings → Info (first row, with a "Danke" row for
  Morserino-32/OE1WKL, the icon by Sia/OE1LMR and Zork/Infocom), on the
  manual title page, in its edition block and PDF author metadata, and in
  the README. Deliberately not on the home screen, and no contact address
  (an e-mail in a handed-out PDF would be public; the repo is public too
  since 2026-09-28).


## Play Store preparation: upload key, AAB, 64-bit only (2026-09-28)

Goal: publish on Google Play (user request). Code side:
- **Signing:** release builds use the Play **upload key** from
  `android/android/key.properties` (gitignored, like the `*.jks` keystore,
  which lives outside the repo). Without that file, release builds fall back
  to the debug key so `flutter run --release` keeps working;
  `tools/build_release.sh` refuses to run without it and copies it into its
  /tmp clone. Play App Signing holds the actual app signing key.
  Consequence: APKs from the next release on are signed with a different key
  than v1.0.0–v1.2.1 (debug key) — sideloaded installs must uninstall once
  (settings/stats lost). Whether GitHub APKs keep the upload key (then they
  can't update a Play install, and vice versa) or Play is told to use our own
  key as app signing key is still open (STATUS).
- **App Bundle:** `build_release.sh` now builds APK **and** AAB and scans
  both for local identifiers. First real run (v1.2.2) found the home path in
  the AAB's `base/resources.pb` (source paths of every resource, from
  `~/.gradle/caches/.../transformed/`); the APK was clean. Fix: the script
  sets `GRADLE_USER_HOME=/tmp/nct-gradle-home` (kept between runs).
- **ABIs: arm64-v8a + x86_64 only.** `libcw_audio` was only ever built for
  those (CMake `abiFilters`), but Flutter's Gradle plugin overwrites
  `defaultConfig.ndk.abiFilters` with its own list incl. armeabi-v7a, so every
  APK so far also shipped 32-bit ARM without `libcw_audio.so` — a 32-bit
  device would crash at `System.loadLibrary`. Now `ndk.abiFilters` lists the
  two ABIs and `disable-abi-filtering=true` in `gradle.properties` keeps
  Flutter from re-adding armeabi-v7a; Play then won't offer the app to
  32-bit-only devices. (Adding 32-bit support would mean building
  libcw_audio for armeabi-v7a — not worth it, no 32-bit-only user known.)
- **Checked, no change needed:** targetSdk/compileSdk 36 (Flutter 3.47
  default; meets Play's current requirement); every `.so` is 16 KB
  page-aligned (LOAD alignment 0x4000 or 0x10000; NDK 28).
- **`INTERNET` permission stays** (WiFi Trx); Play's data-safety form must
  say it only connects to servers the user enters. `RECORD_AUDIO` (decoder)
  requires a privacy policy URL.
- **App signing key = our own key (user decision 2026-09-28).** At the first
  Play upload, choose "export and upload a key from a Java keystore" (PEPK)
  with `nct-upload.jks`, instead of a Google-generated key. Reason: GitHub
  APKs and Play installs then share one signature, so users can switch
  channels without losing data (phones without Google services, existing
  sideload users). Cost: losing keystore or password means no more updates
  ever — keystore backed up (NAS + offsite), password in the user's password
  manager. Play allows one later upgrade to a Google-managed key if needed.

## Positioning: a CW trainer in its own right (2026-09-28, user decision)
Public texts and graphics (Play listing, feature graphic, README, manual
introduction) lead with what the app does — not "the Morserino-32 training
modes on your phone". The Morserino-32 and Willi Kraml, OE1WKL, are credited
as the source of many ideas and much of the training logic, with thanks and
the non-affiliation note, after the description. Reason: the user doesn't
want to sell the app as the Morserino's mobile counterpart, and thinks Willi
wouldn't like that either. Dropped with it: the "build or buy a Morserino-32,
this app is not a replacement" paragraph. Factual references stay (Koch
sequence "M32", the Morserino-terms table, firmware notes in DECISIONS/
PORTING-MAP).

## System bar insets: one SafeArea for all routes (2026-09-28)
With targetSdk 35+ Android 15+ forces edge-to-edge, so the navigation bar
draws over the app. Most screens only padded the top (AppBar), so on a
Fairphone 6 with 3-button navigation the Hören start buttons sat under the
nav bar. Fix: `MaterialApp.builder` wraps every route in
`SafeArea(top: false)` on a `ColoredBox` with the page background — not per
screen, because per-screen fixes get forgotten (same lesson as the shared
engine config). Screens that already added `padding.bottom` themselves
(CW keyboard, adventure) now see 0 there and are unchanged. Cost: the
keyboard's darker surface no longer extends behind the nav bar.

## Learning resources: Morse tree and links (2026-09-29, user request)
New home tile "Lernressourcen" (own group "Lernen") opens a hub with tiles,
built like the games hub (the tile widget is now the shared `HubCard` in
`widgets/app_ui.dart`). Entries: interactive **Morse tree**,
**Character chart** and **Links**.
- **Tree is drawn from `MorseDecoder.table`**, not from a picture: the
  dichotomic tree is a mathematical structure, and neither the cryptomuseum
  PDF nor the Wikipedia SVG (own licence per file, CC BY-SA possible) is
  copied or embedded. Levels 1–4 letters; "Ziffern und Zeichen" adds level 5
  (digits, `/ = +`, KA KN AS VE). Codes longer than five elements (some
  punctuation, BK, SK) are not in the tree.
- **Playback via the shared generator** (rule 2): the screen pushes pitch,
  tone softness and wpm on entry and stops the keyer; wpm starts from the
  Listen profile, ±1 on the screen is local and not saved. Path lighting is
  driven by the generator's elementOn/elementOff events, like the tap tile.
  Prosigns are played as `<XX>` (rule 3).
- **Ä Ö Ü and CH are playable** (2026-10-06, found by Sia): the generator's
  `morseTable` got `Ä Ö Ü` and `CH` (`----`, only as `<CH>`); before, the tree
  played nothing for umlauts and CH as C+H (8 elements, wrong lighting). Own
  Text still flattens ä→AE before the generator. Selecting CH shows a footnote:
  `----` is obsolete, send CH as C + H. Leaving "Ziffern und Zeichen" shortens
  a level-5 path to its level-4 ancestor (or clears it).
- **Dit/dah edges look different** (user request 2026-09-29): a dit edge is
  a row of dots, a dah edge one thick solid line; lit ones in the accent
  colour, unlit ones in `textFaint`.
- **Landscape allowed on the tree screen only** (user request 2026-09-29,
  exception to the portrait lock in `main.dart`/manifest): `initState` calls
  `setPreferredOrientations` with portrait + both landscapes, `dispose` locks
  portrait again. Flutter's call overrides the manifest's `screenOrientation`
  at run time. Landscape layout: one slim control row on top, tree fills the
  rest; the deep tree (32 slots at ≥ 24 dp) fits without scrolling.
- **Links open in the external browser** (`url_launcher`, BSD-3-Clause,
  GPL-compatible; the licence guard test passes). Names as text only, no
  logos, plus a non-affiliation note. The app already had INTERNET
  (MOPP/WiFi Trx).
- **Character chart is own drawing** (`morse_chart_screen.dart`): a tile grid
  (letters, digits, punctuation, prosigns) built from `MorseDecoder.table`,
  code as dots and bars; the cryptomuseum PDF is not copied. Playback and
  lighting as in the tree (rule 2 config push, `<XX>` for prosigns, elementOn/
  Off events). Portrait only (no landscape exception needed). Tile order is
  fixed in the screen; the codes come from the table, so they cannot diverge.
  Section "Umlauts and CH" (Ä Ö Ü CH) added so every character of the Morse
  tree is in the chart (CH shows the tree's obsolete-note). ; ! " ' stay out:
  not in the tree and the generator has no codes for them.

## Home: free modes grouped one level down (2026-09-29, user request)
The home screen scrolled with its eight cards and the scroll bar was
unwanted. CW Keyer, CW Decoder, WiFi Trx and QSO Bot moved into a hub
(`free_screen.dart`, "Freie Modi") built from `HubCard` like the games hub.
Home now has five cards in four groups; the fit formula in `home_screen.dart`
counts five cards, and the scroll fallback stays for huge system fonts.

## Debug builds signed with the upload key (2026-09-29)
The test phone runs an app signed with the Play upload key (migrated
2026-09-28), so a default debug-key APK failed with
INSTALL_FAILED_UPDATE_INCOMPATIBLE and had to be re-signed by hand with
apksigner. `app/build.gradle.kts` now signs the `debug` build type with the
`upload` config whenever `android/key.properties` exists; without it (other
machines) the normal debug key is used. Plain `flutter build apk --debug` +
`adb install -r` works again.
- **Done 2026-09-29:** the console had already generated a Google key when
  the app was created (before any upload); replaced via App-Signatur →
  "Schlüssel ändern" → "Java KeyStore exportieren und hochladen" (PEPK).
  App signing key SHA-256 now 98:D9:CD:80:…:47:BD:F2:72 = `nct-upload.jks`,
  which is also the upload key.

## Statistics: detail sheet, per-char history and timestamp (2026-09-30, user request)
- Tap on a row in "Statistik Hören/Geben" opens a bottom sheet
  (`ui/widgets/char_stat_sheet.dart`). The row itself now spells out why a
  Hören character is still not ready ("noch k nötig", "unter X %"), the
  percent is labelled "aktuell" (it is the moving average, α = 0.2, that the
  unlock rule uses — not an overall rate).
- `CharStat` got two fields, both written only when present so old data loads
  unchanged: `h` = last 30 results as a '1'/'0' string, `t` = epoch ms of the
  last attempt. **No back-fill:** they fill from the next practice on. Chosen
  over `lastBlock` for "last practised" because the block counter restarts
  every session. `t` is also the groundwork for the long-term progress view
  the user wants (dated aggregates would still have to be added).
- "Right answers in a row until the threshold" is computed from the EMA step
  itself (`CharStat.correctsToReach`), capped at 100 (→ null).
- Hearing mix-ups are **not** available: Adaptive Copy only marks positions
  as wrong, it never sees what the user heard. Only the Send track records
  confusion pairs; the sheet says so instead of showing an empty list.
- The sheet's "Anhören" pushes wpm/spacing/sidetone itself before playing
  (rule 2) — wpm and spacing from the track's own profile.

### Correction (2026-09-30): Send has an unlock too, the statistics now show it
The 2026-09-30 sheet first treated Send as "no unlock" — copied from the old
P4 note ("The echo view has no unlock display") without checking.
`evaluateEchoBlock` (`echo_suggestions.dart`) does unlock the next Koch
character on the Send track with the same rule (occurrences floor + hit rate
≥ threshold on every active char; Koch + random content only). The statistics
screen and the detail sheet now show ready/hourglass, the "x of y ready" box,
the reasons and the unlock gap on **both** tracks. Sort order differs on
purpose: Listen = not-ready first, Send = weakest first. Only the mix-ups
stay Send-only (Listen has no typed character to compare).

## Progress view over time: decisions and data collection (2026-10-01, user request)
Issue #16, merged with #4. Decided with the user:
- **Dropped:** CSV export and backup/restore (not wanted at all). #4 closed.
- **Data (done):** per-day aggregates, separate per track (Hören/Geben), kept
  in `CharStatsStore.days` (`charStats.<track>.days`): attempts, errors,
  wpm sum (average) and day maximum, and per character [attempts, errors].
  Booked in `record` / `recordWord`, the same single place as the history
  strip. wpm is set by the screen before recording (hear: block wpm, send:
  hearing wpm). **No back-fill**; a statistics reset wipes the days too.
  Storage is one JSON string per track, rewritten on every save (~0.5 KB per
  active day, a few hundred KB after years at most).
- **View (next, after a mockup is approved):** overall rate, speed, curve per
  character (in the detail sheet), overview of all characters, practice
  time/days. Lives behind the existing statistics icon of Hören and Geben.
  Charts drawn with `CustomPaint`, no package (no licence check needed).
- **Later, own issues:** per-character speed/reaction time (#19), mix-ups over
  time (#20).

### Progress view: UI as built (2026-10-01, approved mockup)
- Stats screen gets a switch "Zeichen | Verlauf" (`SegmentedButton`); the
  Verlauf tab is `ui/progress_view.dart`, series logic in
  `content/progress_series.dart` (pure Dart, tested).
- Range 4 weeks / 12 weeks / All. Buckets: day / week (Monday start) / month;
  "All" turns to months beyond 26 weeks. Empty buckets stay gaps in the curves.
- KPIs = latest bucket **with practice**, weighted by attempts (rate, wpm; wpm
  ignores attempts without a wpm), arrow vs. the previous bucket with practice
  (±3 points flat band). Days practised = "d/t", t counted from the start of
  the range (All: from the first practice day). No practice time (not stored).
- Heatmap: weekly (4-week range uses 7-day blocks), cell colour only from 5
  attempts, red (≤ 60 %) → amber → accent (≥ 90 %); characters and header stay,
  cells scroll; "Weakest first" sort; tap opens the detail sheet. No
  "stays weak" verdict text (no criterion defined).
- Detail sheet: "Trefferquote pro Woche" (12 weeks) with tabs Hits | Attempts,
  threshold dashed. Not the moving average, not the overall rate.
- Charts: `ui/widgets/progress_charts.dart` (`CustomPaint`, no package).


### Progress view: effective wpm (2026-10-25, user request)
- The wpm in the statistics is the **character speed**. Added the **effective
  wpm** with the gaps: `effectiveWpm` in `content/char_stats.dart`,
  `wpm · 50 / (31 + 4·interChar + wordGap)` (PARIS: 31 dits of elements, 4
  character gaps, 1 word gap), gaps in total dits as in the generator, word gap
  at least interChar + 4. 3 / 7 gives the character speed.
- **Hören on paper:** both gaps count. **Hören typing and Geben:** the sender
  stops after every word, so only the character gap counts; the word gap is
  fixed at the standard 7 dits.
- Stored per day as `we` (sum, double) and `wn` (attempts that carry one) in
  `DayStat`; no back-fill, older days have no value (gap in the curve, "–" in
  the KPI). Geben with the straight key uses the measured speed with the
  profile's character gap (the real gaps of the operator are not measured).
- View: extra KPI "WPM eff." and a second speed curve.

## 2026-10-01: Straight key gets its own adaptive decoder (issue #17)
`StraightKeyDecoder.kt` ports the firmware decoder (`MorseDecoder.cpp`, V9.0 "Version 6 and newer": running `ditAvg`/`dahAvg`, dit/dah threshold = sqrt(ditAvg*dahAvg), character gap 2.2/2.3/2.4 and word gap 5/5.5/6 dits by speed, echo word gap IW+1 only up to 30 WPM as in the firmware). It is pure logic and used only by the straight-key branch of `CwKeyer`; paddle modes are not touched on purpose (well tested, kept strictly separate). Differences from the firmware: no noise blanker (touch input does not bounce), and the start speed is the screen's WPM (later: one start value in the general settings) instead of the fixed 20 WPM-equivalent values. The firmware never reads the configured WPM for the straight key (keyer/Trx show and send the measured WPM). The measurement restarts when WPM or mode is set. A word gap is only reported after a real character (filtered glitches produce none). Also different, and kept (user, 2027-01-02): the firmware divides `dahAvg / ditAvg` as integers before the square root of the dit/dah threshold (ratio 2.9: 1.41 dits), the app divides with decimals (1.70 dits).

Follow-up decisions (stages 2–6): one general setting "Starttempo Handtaste" (`straightStartWpm`, 5–40, default 15) is the initial estimate for every screen; AutoChar Spc is hidden for Straight (it is a paddle aid). The measurement restarts when the mode is pushed (screen entry), but not on keyer stop/start (the Echo Trainer restarts the keyer per word). The measured WPM is display and timing only: it goes over its own EventChannel (`cw_straight_wpm`), never into the saved `wpm`, and the symbol stream stays unchanged. Screens show their WPM control disabled and following the measured value; WiFi Trx packets carry it (firmware behaviour); Echo statistics record it; Echo block suggestions drop Gebe-Tempo +1 and spacing for Straight (Hör-WPM +1 and Koch unlock stay). The firmware threshold for the character gap (2.2 dits) is kept on purpose, although a very slow beginner can get a slow S read as three E before the measurement has adapted; the start speed is the remedy.

## 2026-10-01: Own texts (File Player), issue #8
Replaces the firmware's File Player (`MorseFilePlayer`-style: one uploaded file, up to 16 `$` parts, remembers the position, wraps at the end, optional "Randomize File"). App-only differences, decided with the user: texts come in through the **clipboard** (no file picker, so no format question and no storage permission); any number of texts, each with a title, no editing (paste a corrected copy instead; the 16 parts are replaced by several texts); max 20,000 characters per text; stored in the app support directory `owntexts/` (`index.json` + `<id>.txt`). Position (word index) is saved per text, opening a started text asks Continue / Start over; the end wraps to the start (firmware behaviour). "Randomize File" is not ported (follow-up if wanted).

Audio flattening (`owntexts/text_passage.dart`), screen text stays original: Ä Ö Ü ß → AE OE UE SS, other accents dropped, `!`→`.`, `;`→`,`, `&`→AND, dashes→`-` (a lone dash between spaces is skipped), unknown characters dropped (as in the firmware). Prosigns as `<KA>` or `[KA]` (the firmware accepts both; rule 3), `<CT>` = KA; they count as one engine char event.

Playback reuses the Zork scheme (`playOne` of a word range, `char`/`done` events mapped back to words) at first with its own `TextPassage` class so the working Zork code stayed untouched; since #23 both use one `Passage` (see "Passages: one class for text adventure and own texts"). Tempo and spacing are read by the engine per element, so changing them during playback needs no restart. Own profile `own.*` (wpm, spacing, show), seeded from the Hören profile on first use; the screen pushes pitch/softness/speed on entry (rule 2). Tap on a word = play from there (also in "after playing" mode, unlike Zork where hidden words are not tappable). The screen stays awake while a text is open; playback with the screen off and lock-screen/Bluetooth controls are issues #21 and #22, sharing from other apps #24 (done, see "Share text into Own texts").


## 2026-10-02: Interference simulation (issue #6)
Noise, QRM, QSB, pitch drift and timing jitter ("bad fist") on the **other station's** signal, to practise under poor conditions. Decided with the user: **synthetic**, generated in the audio callback (no recordings: no licence questions, no size, every mix possible); QRM starts as random patterns (a real second text can replace them later); only the other station is affected, the user's own sidetone stays clean; **no statistics integration** (runs with interference are not marked).

- **Where.** `interference.h` is pure DSP (host-testable, no Android includes) used by the single oscillator callback in `cw_tone_jni.cpp`; parameters are atomics, `beginBlock()` once per block, `process()` per sample on the audio thread. Timing jitter lives in Kotlin (`CwGenerator`: random factors on elements and gaps, `CwTonePlugin.jitter`), because the timing is made there.
- **Deviation from rule 2 (deliberate).** The interference profile is a *global user setting*, pushed to the engine at app start (`InterferenceProfile.pushSaved()`) and on every change, not by each screen on entry. Gating is done by an **rx flag** (`CwAudioNative.setRx`) that `CwGenerator` sets while it plays the other station (`playOne`, `playPatterns`, `start`) and clears in the finally blocks (guarded by the generation counter) and in `stop()`. The user's keying never passes through the interference path. Side effect: every screen that plays through `CwGenerator` gets the interference, including the reference screens (character practice, chart, tree). The user wanted exactly that (and the app bar icon there too), see the "Ambient" entry below.
- **Receiver filter and noise.** One slider "Receiver filter" (RBJ band-pass at the sidetone pitch, Q 1.5..20, double precision). Noise and crackle pass **two** identical stages (12 dB/oct; one stage let audible hiss through at 2-5 kHz), the tone passes **one** stage with Q capped at 3 (two high-Q stages made every key-down/up ring), QRM one stage with Q capped at 6 (so the filter can cut it but not remove it). A fixed treble roll-off (two one-pole low-passes, 800..3200 Hz, slider "Noise colour") sits before the band-passes.
- **SNR semantics.** The noise slider is an SNR in a fixed **2.4 kHz reference bandwidth** (+20 dB at 0 %, -10 dB at 100 %), computed from the power gain of the whole noise chain (sum of the squared impulse response, cached per pitch/Q/colour). A narrower filter therefore really improves the SNR, as at a real receiver. (First version normalised the noise to a constant level *after* the filter: a narrow filter then turned the tone into "mush" because the remaining narrow-band noise was as loud as the tone.) Mild AGC (`1/sqrt(1+0.25 r^2)`) plus a `tanh` soft limiter instead of hard clipping, which crackled at SNR below about 0 dB.
- **Realism details** (all from listening tests on the test phone): slowly wandering noise level, rare short crackle bursts smeared by the filter; QSB two sines, frequency random walk 0.008..0.03 Hz, depth up to about 8 dB; drift = mean-reverting random walk (tau 4 s, +-15 Hz typical, +-30 Hz at most); the rx level fades over 50 ms so nothing jumps when the station starts or stops.
- **QRM.** Second keyed oscillator in the callback: overs of 3..12 characters at 12..28 WPM, frequency 100..350 Hz above/below the tone, random dit/dah patterns, 1..4 s pause between overs, 5 ms keying edges.
- **UI.** Settings card "Störungen" (switch, presets Light / HF evening / Pile-up / Custom, sliders, "Try it"); app bar icon `graphic_eq` (`ui/widgets/interference_button.dart`) on the screens that play another station: grey = off, accent = on, tap toggles, long press opens the settings page. Prefs `interfOn`, `interfPreset`, `interfNoise|Qrm|Qsb|Drift|Jitter|Filter|Color`. "Try it" uses the Hören profile's wpm and spacing and random character groups: a known phrase ("CQ CQ DE ...") is much easier to read through noise and gave a misleadingly clean impression.
- Tests: `test/interference_profile_test.dart` (profile, presets, engine levels). The DSP itself was tuned by ear; no automated audio test.

## 2026-10-03: Interference "ambient" (constant noise), follow-up to issue #6
Wish: the noise should not only sound while the other station is played but stand permanently while an exercise is active, and for lessons for the whole block (not during the result page / corrections). More realistic but more tiring, so it is a **separate setting** "Constant noise" (`interfAmbient`, default off = old behaviour).

- **Engine.** `Interference` has a second flag `setAmbient` (`CwAudioNative.setAmbient`, plugin method `setAmbient`) next to the rx flag, with its own fade level. The *bed* (noise, crackle, QRM) follows `ambient || rx`; the tone processing (QSB, filter, drift) still only follows `rx`. So the own sidetone stays clean even when the noise runs under the user's keying (the user wanted the noise to stand while keying, e.g. in the echo trainer). With both flags equal the output is the same as before.
- **Who asks.** Screens request it with `InterferenceProfile.requestAmbient(this)` / `releaseAmbient(this)`. It counts owners (a Set) instead of one flag, because screens stack (e.g. character practice opened from a result page). The native flag is `owners.isNotEmpty && enabled && ambient`; `push()` re-evaluates it when the profile changes (app bar icon, settings). Again global, not pushed per screen (deviation from rule 2, see above) but screens must release it on every exit path, including `dispose`.
- **Scope.** Hören and Echo: from block start to the result page (not during the result page, corrections, boost choice). Morsel / Memory Chain: from game start to results / game over. QSO Bot: session (start until done/abort). WiFi Trx: while connected. Own texts: while playing, not while paused. Adventure, character practice, Morse chart, Morse tree: while the screen is open. Not affected: the one-off character playback from statistics/result pages (`playCharThrice`, still through the rx flag only) and Morse Invaders (no other station, no icon).

## 2026-10-02: "Paddle" becomes "Morse key" in all user-visible text (issue #25)
EN generic term "Morse key", DE "Morsetaste" (matches the home screen subtitle). Where the two sides of the keyer must be told apart: "dit key" / "dah key" (DE "Dit-Taste" / "Dah-Taste", "linke/rechte Taste"), not "lever/Hebel" and not "paddle". The single-lever key stays "straight key" / "Handtaste". On-screen: "touch keyer" / "Touch-Keyer". Manual heading "Paddle und Morsetaste" is now "Morsetaste" (anchor `#morsetaste` / `#morse-key`), "Learning the paddle keys" is "Learning the dit and dah keys". Settings section header: "vband Morse Key". Internal identifiers (`paddle_widgets.dart`, string keys like `ac_paddle_hint`, native method names `setPaddleChoice`, `startLearnPaddle`, ...) are deliberately **not** renamed: not user-visible, and the Dart/Kotlin channel names must change together (rule 2); a rename would be its own change.

## 2026-10-03: Practice log (issue #30, part of #3)
Foundation for the daily goal / streak (#31), spaced sessions (#33) and the
achievements (#34). Nothing user-visible yet. Code: `content/practice_log.dart`
(models, JSON, storage), `util/practice_clock.dart` (the clock), tests in
`test/practice_clock_test.dart`.
- **Active time, not screen time.** The clock runs only while a training
  screen is open (`PracticeClock.enter(mode)` / `leave()`, placed next to the
  `KeepScreenOn` calls), the app is in the foreground, and the user is active:
  a touch (global pointer route) or a key symbol within 20 s, or audio playing
  (`audioPlaying`, set by Hören and Eigene Texte; each start also touches, so
  the short gaps between words don't break it). One tick per second, a step is
  at most 2 s (a sleeping device must not credit the gap).
- **Counted modes:** Hören (`hear`: generator, adaptive copy, character
  practice), Geben (`echo`), games (`game`), adventure, QSO bot, own texts,
  Morse key (`keyer`). **Not counted:** CW decoder and WiFi Trx (tools, not
  training), reference screens (chart, tree).
- **Sessions:** a session ends after 5 min without credited time. Stored as
  `{start ms, seconds, first mode}`, the last 300 kept. Per day: seconds,
  sessions started, sessions that reached 5 min ("long", for #33).
- **Day = 04:00 to 04:00 local time** (`practiceDayKey`), so practice after
  midnight counts for the evening before. The per-character statistics keep
  plain calendar days; the two are not mixed in one figure.
- **Milestones** `{day, kind, value}`: `koch.hear|echo` (character count, only
  when an adaptive unlock suggestion is accepted — not when the level is set by
  hand, so exploring doesn't count) and `wpm.hear|echo` (records only, accepted
  speed suggestions). Identical kind+value is logged once; two Koch charsets
  with the same count therefore share one entry (accepted). Counting starts
  with this version, no back-fill.
- **Off switch:** `practice.enabled` (default on; the settings UI comes with
  #31/#34, in the general settings). While off nothing is recorded or
  logged; stored data is kept (`reset` keeps the flag too). When switched on
  again the streak has a gap for the time off.
- **Storage:** SharedPreferences `practice.days|sessions|milestones` (JSON),
  saved every 30 s of credited time, on leaving the screen and when the app
  goes to the background. Local only; PRIVACY.md already covers it
  ("Trainingsfortschritt, Statistiken").
- **Known limit:** Bluetooth/paddle key presses count as activity only on the
  screens that listen to the symbol stream (echo, keyer, adventure, character
  practice, games); QSO bot and memory chain rely on touches and playback.

## 2026-10-03: Daily goal and streak (issue #31, part of #3)
- **Logic** in `content/daily_goal.dart` (pure Dart, tested): goal 5/10/15/20/30/60
  min (default 10, `goal.minutes`), grace day on/off (`goal.grace`, default on).
- **Streak:** consecutive practice days (04:00 rollover) with seconds ≥ goal.
  Today never breaks it while open; once met it adds one. A missed day is
  bridged by the grace day, once per Mon–Sun week, only if an older goal day
  follows (a leading miss is not counted); never before the first logged day.
  Frozen days add nothing. A second miss in a week ends the streak.
- **Home card** on top, tap opens `GoalsScreen` (minimal until #34: today, week,
  gear → `GoalSettingsScreen`). Layout: tiles share the height as before; the
  card is full (100·scale, scale floored at 1 because the ring doesn't shrink),
  compact (56·scale) when the full one would not fit, and only then the page
  scrolls. Hidden entirely when `practice.enabled` is off.
- **Switch** "Show daily goal and achievements" in both the goal settings
  (hiding returns to home) and the general settings (the way back); it is
  `practice.enabled`, so it also stops recording.
- Week dots: filled = met, dashed-in-ring = grace day, ring = open/missed.

## 2026-10-03: Reminder (issue #32, part of #3)
- **Own native implementation instead of `flutter_local_notifications`.** The
  package needs core library desugaring (`desugar_jdk_libs`, GPL-2.0 with
  Classpath Exception) in Gradle; per rule 11 that was put to the user, who
  chose "no new library". `Reminder.kt`: AlarmManager + broadcast receiver +
  notification, ~80 lines, no new licence.
- **Scheduling:** Dart (`util/reminder.dart`) computes the next 7 fire times at
  the chosen time of day, skipping today's if the goal of the current practice
  day is already met, and hands them with the text to native. Native stores
  them, arms one inexact alarm (`setAndAllowWhileIdle`, no exact-alarm
  permission, may be a few minutes late) for the earliest, shows the
  notification, arms the next. Boot receiver re-arms after reboot.
- **Re-planning** (`Reminder.refresh`): at app start, when the last training
  screen is left or the app goes to the background (`PracticeClock.onIdle`),
  and after changing reminder/goal/show settings. If the goal is met after the
  app is killed without a pause, that day's reminder may still fire (accepted).
  Text is stored in the language of the last refresh.
- Off by default; `POST_NOTIFICATIONS` is requested only when switching on
  (refusal keeps it off). Off with the goal feature (`practice.enabled`).
- Notification: dit-dah status icon, friendly text, no streak threats.

## 2026-10-03: Spaced sessions (issue #33, part of #3)

- **Setting** `goal.sessions` = 0 (off, default) / 3 / 5. Not a separate goal:
  the day is met when the minutes goal is reached **and** that many sessions
  counted. This keeps one number per day for streak, week dots and reminder
  (`GoalStatus.met`).
- **A session counts** (`countedSessions`) if it has at least
  `kLongSessionSeconds` (5 min) and starts at least `kSessionPause` (15 min)
  after the end of the previous *counted* one. Sessions that are too close are
  skipped, not merged: their time still adds to the total.
- **Session end** is now stored (`PracticeSession.end`, JSON key `e`, set at
  every credited step) because pauses of up to 5 min inside a session make
  start + seconds too early. Old entries without it fall back to start + seconds.
- **Past days** need their session entries. The log keeps 300 sessions; a past
  day without entries counts by time alone, so old days stay valid.
- **Card:** ring shows counted sessions ("1 of 3") and the arc is the lesser of
  time and session progress; subtitle names when the next session counts. The
  "next in N min" text updates when the card is rebuilt, not by a timer.

## 2026-10-03: Achievements (issue #34, part of #3)

- **Computed, not stored.** `achievements(log)` derives all ten from the
  practice log each time the page opens (no per-award state), so a changed rule
  applies to the whole history. Each award keeps every day the rule was met
  (`Achievement.days`); the list shows the first, a tap opens a sheet with the
  meaning, first, last and count. What is counted: characters, weeks with 3,
  4-week runs, days, 5-day sets, weeks, 3-block runs, blocks, records,
  comebacks (a run or set is counted once when reached). Shown on the Achievements page below today/week; no pop-ups.
- **New data:** `PracticeLog.blocks` (`practice.blocks`, max 200): day, track,
  correct share in permille, whether the interference simulation was on
  (`interfOn`). Written next to `BlockHistory.record` in Listen and Send via
  `PracticeClock.block`; off while the feature is off. Block awards therefore
  start with blocks played after this change.
- **Rules:** new character = Koch milestones (#30); "three in a week" counts per
  training and week, the better one counts; weekly series needs 4 consecutive
  Mon–Sun weeks; spread day = 3 counted sessions (`countedSessions`, #33)
  independent of the setting; better week = lower mean error than the week before,
  both with at least 3 blocks (Listen and Send mixed); under 5 % three blocks in a
  row; interference = flag on and under 10 % errors; speed = any WPM record;
  comeback = practice after more than 7 days between two practice days.
- **Left out** (needs data the log lacks): weakest character improved, graded
  interference steps — issue #36.

## 2026-10-03: Weekly review (issue #35, part of #3)

- **Where:** a card on the Achievements page (not the home screen, which stays
  quiet), between today/week and the awards. Hidden for a week without practice.
- **Which week:** Sunday shows the running Mon–Sun week, every other day the last
  finished one (`weeklyReview`). "Once a week" is therefore a matter of when the
  user looks, no extra notification.
- **Figures:** practice time, practice days, new characters (the training that
  went furthest counts, like the awards) and mean error rate of the week's
  blocks (needs `kReviewBlocks` = 3, Listen and Send mixed), each next to the
  week before. No arrows or judgement, "no ranking, no pressure".
- Computed from the practice log on opening, nothing stored. Same switch as the
  rest of the feature.

## 2026-10-03: Trailblazer and Fox Hunt (issue #13) — deviations from MorseGridEngine/Trailblazer/FoxHunt/GridScore.cpp

- **Shared pure-Dart engine** (`lib/content/grid_engine.dart`, scoring in
  `grid_score.dart`), one screen for both games (`maze_game_screen.dart`,
  `MazeGame` enum). 12×4 grid, path, legend, 5 s penalty and CPM formula as in
  the firmware; unit-tested with seeded `Random`.
- **No prosigns in the grid.** The firmware's pool can contain the prosign
  codes S/A/N/K/E/B/+; this app's Koch sets have no prosign characters (see
  `licwCarouselChars`), so cells are single characters and the "keep the
  prosign, reroll the plainer twin" rule is dropped.
- **Neighbour de-duplication runs until stable** (up to 12 passes) instead of
  exactly 3. With 3 passes a clash could be left behind (about 1 in 400 mazes
  with a 6-letter pool); with a very small pool (≤ 4 characters) it stays
  unavoidable, as in the firmware.
- **Fox Hunt clue and keyer.** The keyer is stopped while the one-letter clue
  plays (it shares the sidetone) and restarted on the generator's `done`;
  keying during that fraction of a second is discarded. The firmware cancels
  the clue when the keyer becomes active instead. Auto-replay after 5.5 s
  idle additionally waits 1.5 s after the last keyed element, so it never
  cuts into a letter being keyed. OK pause before the next clue is 600 ms
  (OK tone ≈ 290 ms + the firmware's 300 ms breath).
- **OK/ERR tones** are the firmware's `soundSignalOK`/`soundSignalERR` note
  pairs through the shared `playEffect`; dropped while a touch paddle is held.
- **UI:** Start button instead of the "key to start" gesture, replay button
  instead of the black-button click, +/- speed in the play screen (as Memory
  Chain); Koch lesson for the visit only. High scores as JSON in
  `trailblazerHi` / `foxHuntHi` (7 rows, ranked by CPM; an all-zero CPM never
  ranks). Multiplayer (`MorseGridNet`) is out of scope (ESP-NOW).

## 2026-10-03: Fight the Pileup (issue #15) — deviations from `MorsePileup.cpp`

- **Scope:** single player only (ESP-NOW lobby, beacons, roster, `/ftp/`
  packets, winner announcement are not ported). The firmware's "attack" step
  stays: after a correct defend the pileup pauses and one shown call sign must
  be keyed for +50; with no other players it only scores (literal 50 in
  `handleAttackSubmit`).
- **Rules** are in `lib/content/pileup_engine.dart` with an explicit clock, so
  they are unit-tested (`test/content/pileup_engine_test.dart`): difficulty
  table, 3 lives, `dropsPerLife`, timeout counted from activation, queue
  patience (`queuedSince`, shifted by the attack pause), spawn interval
  shortening with the streak (cap 20), scores 100 + 10 x streak / -25 / +50.
- **No call sign / name entry** (firmware `stateNameEntry`, `FTP_CODE_CHALLENGE`
  entry code): the identity only matters for multiplayer, and the code
  challenge is the firmware's paddle warm-up. Both are left out.
- **No high scores:** the firmware keeps none for the pileup (the game-over
  screen shows the run only), so none are added.
- **Call signs:** `getRandomCall(0)` via the existing `randomCallInfo`, with
  the call-sign preferences (region, common only), prefetched 4 deep.
- **Playback:** the active caller loops through the generator (`playOne`) at
  the player's keyer speed, pitch x 15/18 (the firmware's attack pitch), gap =
  word space + 3 dits (`MorseCwEngine` inter-loop gap). The keyer stays on;
  the first keyed element stops the playback (`stopOne`) and the pitch is put
  back. Playback resumes when the input is clear and 2 s after a submit.
- **Auto-submit:** after max(1200 ms, interWord x dit + dit) of silence, as the
  firmware; additionally a Send button for touch (no encoder click).
- **Sounds:** the firmware effect durations (15–40 ms) are tripled, they are
  clicks otherwise on a phone speaker.
- **Flash text** stays 0.7 s (400 ms in the firmware) and is localised.
- A wrong answer shows only "WRONG" (the firmware shows `typed!=expected` as a
  debug aid, which would give the answer away).

## 2026-10-03: Radio Cave (issue #14) — port and deviations
Ported from `MorseRadioCave.cpp` (V9.0): rooms, items, descriptions, all
commands, puzzles, the two death traps, the grounded-antenna trap, QSO phrases
and CW clues. Game logic in `lib/content/radio_cave_engine.dart` (pure Dart,
tested), UI in `lib/ui/radio_cave_screen.dart`.
- **Same as the firmware, including quirks:** inventory limit is 2 (the header,
  not the comment in the .cpp); `NEW` always asks for confirmation (the firmware's
  "Already a fresh game" check runs after the step counter went up and can never
  apply); a pending `NEW` confirmation survives movement commands and cancels the
  next command that reaches that check; `JN78DH` shows the refreshed room text
  instead of the keyed message; instant dispatch only for lower-case `s e w i h`
  (and `y` while confirming), so an AS prosign (`S`) waits for the timeout.
- **Prosigns:** the decoder gives multi-letter names; they are mapped to the
  firmware's single upper-case buffer letters (SK->K, AS->S, KA->A, KN->N,
  VE->E, BK->B). The error sign (not `R` as in the firmware, whose decoder
  cannot tell it from R) clears the input; so do four E in a row.
- **Clues** are played with the generator at the clue's own WPM and 696 Hz
  (restored afterwards); prosigns written `<SK>` (CLAUDE.md rule 3). Keying is
  muted while a clue plays, as in the firmware; the touch paddles are disabled.
- **Save:** one JSON string in SharedPreferences (`radioCaveSave`, version 1),
  written after every command, removed on win/death. The firmware writes an NVS
  blob; the content is the same state.
- **Not ported:** encoder modes (speed/volume/scroll): speed is -/+, the text
  scrolls by touch; the protocol "has save" report.
- **Added:** lobby with Continue / New game (the firmware auto-resumes), a
  mini-map drawn from the firmware's room rectangles, a back-to-overview button
  on the end pages. No sound effects (the firmware has none either).

## 2026-10-03: Share text into Own texts, issue #24
`MainActivity` has an `ACTION_SEND` / `text/plain` intent filter. `captureShared` keeps `EXTRA_TEXT` in `pendingShared` (from `onCreate` and `onNewIntent`; an intent replayed from the recents list, `FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY`, is ignored). Dart takes it over the channel `…/share` (`take`): once after the first frame (cold start) and whenever native sends `shared` (app already running). `ShareIntake` (`util/share_intake.dart`, global `navigatorKey`) then goes back to Home (`pushAndRemoveUntil`, so no training screen keeps the engine busy) and opens `OwnTextsScreen(sharedText:)`, which runs the same `_import` as the clipboard button: same limit, same "nothing to send" check, same title dialog. Nothing is stored before the user confirms. Only plain text is accepted; no file shares (same as #8: no storage permission).

## 2026-10-03: Break reminder (issue #5), reworked 2026-10-08 (issue #48)

- **Unit = answered characters, not blocks (#48).** Block size is the user's
  choice (5 groups of 3 vs 10 of 5 characters), so "6 blocks" meant 90 to 300
  characters and the old rule (first 3 vs last 3 blocks, >= 6 blocks, drop
  >= 15 pp) fired far too late for long blocks and on noise for short ones.
  `BreakWatch.add` now takes one right/wrong entry per character. Hören knows
  the errors only after the user marked them, so both rules run at block end.
  Geben: one entry per target character of a word, right up to the first wrong
  one of the first attempt, a word without a first try fully wrong.
- **Two rules, whichever fires first (`BreakSensitivity`).** *Cluster:* >= k
  wrong within any 20 consecutive characters (windows may span blocks, only
  windows ending in the new block are checked). *Drift:* wrong share of the
  last L characters of the run exceeds that of the first L by >= d points,
  needs 2L characters (integer maths: `(last - first) * 100 >= d * L`).
  A "wrong N in a row" rule was dropped: one passed or lost group (5 wrong in a
  row) would fire it alone.
- **Three steps instead of free thresholds:** early k=7, L=40, d=12; normal
  k=9, L=60, d=15 (default); late k=11, L=80, d=20 (setting `breakHintLevel`).
  Free sliders were rejected as too complex for users. Chosen by simulation
  (random errors, 8x5 blocks, 6 blocks): false alarm at a constant 10 % error
  rate: early 24 %, normal 2 %, late 0 %; after one fully missed group of five
  at 10 %: 84 / 24 / 1 %. The values are a first set, to be tuned on real
  sessions. The fatigue example of the issue (errors 2, 3, 4, 7, 10, 13 of 40)
  fires after block 4 / 5 / 6 (old: 6); pinned in `break_hint_test.dart`.
- **Run = same difficulty (unchanged):** a block's signature (speed,
  answer-speed cap, character/word spacing, Koch level, charset/content, input
  mode, interference on/off and all its levels) must be equal; any change
  starts the run over, so a harder task is never read as fatigue. Deliberately
  strict: adaptive steps also restart it.
- **Once per session** (gap of 10 min without a block = new session, in-memory,
  separate from `PracticeClock`'s 5-minute session which counts time, not
  blocks). Hören and Geben have separate runs, one shared "shown" flag.
- **Never forced, can be turned off:** card on the block result page with
  Break / Continue / Don't show again; setting `breakHint` (default on), back
  on in Settings → General, sensitivity row below it while on. Not in games,
  adventure or other modes.

## Decoder: unknown patterns as "*", firmware's extra characters (issue #37)

`MorseDecoder` shows `*` for an undecodable pattern (firmware: CWtree node 63)
instead of `?`, which was indistinguishable from a keyed `?`. Its table also
gained the tree's `ä ö ü ch ; ! " '` (decode only). Own Text keeps flattening
Ä→AE etc. deliberately: the firmware's player does the same (`utf8umlaut` in
`m32_v6.ino`), and the engine's `morseTable` has no codes for them (the
generator's `pool[]` has ä ö ü ch, but the player never feeds them).

## 2026-10-04: Head copy / comprehension — concept (issue #7)

Agreed with the user before any code; mockup comes next.

- **Content kinds**, one shared engine: (1) short sentences DE + EN built from
  typed building blocks, (2) mini QSO on the same slot engine with the fixed
  QSO sequence, (3) Q-groups as a separate mode (extra layer of special
  knowledge, so it comes last). Sentences first.
- **Sentences from blocks, grammar correct by construction**: the engine does
  no inflection. Every block holds its finished forms (e.g. "der Park" /
  "im Park"); a verb and its object are one block; verb forms are stored per
  person (singular/plural); each sentence pattern fixes the word order. A test
  renders all patterns with random blocks (no gaps, no doubled articles); the
  word lists are written by hand, own text, so licence-clean (rule 11).
  Aim: 10-15 variants per block type, thousands of combinations per language.
- **Questions**: one per slot, always in sentence order (who, what they do,
  where, when), four-option multiple choice, distractors from the same pool.
  Each follow-up question names the correct answer of the one before ("Um wen
  geht es?" -> "Welche Tätigkeit übt Peter aus?" -> "Wo trinkt Peter
  Kaffee?"), even after a wrong answer, so one mistake does not spoil the
  rest. The fixed order is what keeps a question from giving away a later
  slot. Level 1 asks every slot; levels 2 and 3 ask "who" plus one randomly
  chosen further slot per sentence, labelled "Satz N:" (keeps rounds short).
- **Replay allowed** (second listening); the text stays hidden while playing.
- **Levels**: 1, 2 or 3 unrelated sentences in a row, then one question per
  sentence. No stories.
- **Scoring**: hit rate per round, into statistics and daily goal.
- **Content language** is its own setting, independent of the app language.
- **No Koch-level filter** (decided 2026-10-04): sentences use the full
  character set, so the mode is meant for people who know all characters. A
  per-lesson filter was considered and dropped: with few characters there are
  hardly any real words, and German lacks H, D, G, O until late.
- **No nonsense sentences** (user requirement, 2026-10-04): slots are not
  drawn independently. Places carry tags (kitchen, garden, workshop, park,
  shop, office, city, ...); each verb+object block lists the place tags it
  fits, so "repariert das Fahrrad" never meets "in der Küche". The place pool
  holds only real places (no "in der Katze"); animals and things are objects
  inside verb blocks. City names fit almost every activity and give most of
  the variety. Few verbs also carry time tags (no "schläft um 12 Uhr
  mittags"). Test: each verb has at least 3 concrete places, each place is used by at
  least one verb. The user proofreads the lists together with their tags.
- **German word order** (user, 2026-10-04): time, then place, then an
  indefinite object, bare noun or verb complement ("Nina isst heute zu Hause
  eine Birne", "Am Mittwoch geht Tom in Salzburg schwimmen", "Max trinkt im
  Park Kaffee"); a definite object (das/die/den/dem/der ...) comes before the
  place ("Anna repariert heute das Fahrrad in der Werkstatt"). Derived from
  the start of the object, not marked per block. The "when" question uses the
  same order. English keeps verb, object, place, time.
- **Engine built** (2026-10-04): `lib/content/head_copy_data.dart` (blocks DE
  + EN, same place tags), `head_copy_engine.dart` (sentences, question chain,
  `hcValidate`), test `test/content/head_copy_engine_test.dart`. Wrong "who"
  options never share a name with the right one ("Tom" next to "Eva und Tom"),
  also across the sentences of a round. Each activity has at least four
  concrete places so the "where" question always has three valid wrong ones
  (cook/bake got `stadt`, hike got "im Tal"/"in the valley").
- **Screen built** (2026-10-04): `lib/ui/head_copy_screen.dart` (+ `head_copy_views.dart`),
  entry in the Games hub (first card; easy to move). Phases: setup (content
  language, level, wpm; spacing taken from the Hören profile on first visit, then own steppers) →
  listening (text hidden, replay, sentences with a 1.8 s gap) → questions →
  result (hit rate, sentences, play with the current sentence highlighted).
  Settings in their own `hc.*` profile, pushed to the shared generator before
  every playback (rule 2). Hit rate per round in `hc.results`
  (`content/head_copy_log.dart`, last 200 rounds), shown on the setup screen as
  the rate of recent rounds. The daily goal counts the time through
  `PracticeClock.enter('headcopy')`; the hit rate does not feed the
  adaptive mode or the achievements. The sample tool
  (`test/content/head_copy_samples_tool.dart`) stays for proofreading the blocks.

## Q-groups mode — concept (issue #41)

Agreed with the user before any code (2026-10-05). Third content kind of the
head-copy concept above; a separate mode because Q-groups are special
knowledge on top of the sentence mode.

- **Direction**: hear the group, pick its meaning from four options. The
  reverse (meaning -> hear four groups) is not part of the first version.
- **Statement and question are separate entries**: "QRZ" and "QRZ?" each have
  their own DE and EN meaning; wrong options always have the same form as the
  right one (question next to question).
- **Context by level**: level 1 plays the bare group, higher levels put it in
  a short phrase ("QTH Wien", "QRZ de Tom"), which prepares the mini-QSO (#40).
- **Scope**: about 25 groups in three levels by how common they are. Texts are
  hand-written own text, no list copied from elsewhere (rule 11).
- **Wrong options**: from the same level and form; never two near-synonyms in
  one question (QRM/QRN, QRS/QRQ), kept in a conflict list that a test checks.
- **Round**: 5 or 10 questions, replay allowed, text hidden while playing.
  Hit rate in its own log like head copy; time counts for the daily goal via
  `PracticeClock`; no effect on adaptive mode or achievements.
- **Cheat sheet**: own page with all groups of the chosen level (or all), DE
  and EN, reachable from setup and result. Content language is its own
  setting, independent of the app language.
- **Settings** in their own profile, pushed to the shared generator before
  every playback (rule 2).
- **Group list built and checked** (2026-10-05): `lib/content/q_groups_data.dart`,
  24 groups (8 per level), wording checked against the ITU list and two
  secondary sources. Statements of QRP, QRO, QRS, QRQ and QSY are requests to
  the other station ("Please ..."), as in the ITU list. QRM, QRN and QSB have
  no question form (hardly used on air; `QText.question` is null, the engine
  never asks it). Where ITU and amateur practice differ, the practice wins and
  the ITU reading goes into the manual as an addition: QRL = "frequency is
  busy" (ITU: "I am busy"), QRT = "I am closing down" (ITU: "stop sending"),
  QTH = location (ITU: latitude/longitude), QSP = relay a message (ITU: free
  of charge). `qgValidate` keeps each question fillable with three wrong
  options outside the right one's cluster.
- **Engine built** (2026-10-05): `lib/content/q_groups_engine.dart`, test
  `test/content/q_groups_engine_test.dart`. Levels are **cumulative**: a round
  at level L draws from all groups of level <= L (and wrong options from the
  same pool), so higher levels keep refreshing the common groups instead of
  drilling only the rare ones. Each group once per pass through the pool, never
  twice in a row. Question form is asked with a 50 % chance where it exists.
  "In context" (level >= 2) means a value after the statement ("QTH WIEN",
  `qgTails`, fictional ASCII values, only for groups whose meaning ends in
  "..."); the question form is always the bare "QTH?".
- **Setup wording** (2026-10-05): the choice is called "Stufe" (1/2/3) with a
  line below saying what it means ("Stufe 2: 16 Gruppen, manche mit Wert").
  A first version showed only the group counts (8/16/24) and hid the word
  level, which the user did not understand; the cheat sheet uses the same
  "Stufe N" headings.

## Layout overflow: one test over all screens (2026-10-04, issues #29, #38)
Two settings rows overflowed one after the other (#29 slider header, #38
`ToggleRow` label in a `Row` with a `Spacer`). Fixing single rows did not stop
new ones, so the guard is now general:
- Rule for rows: a label next to a control sits in `Expanded`/`Flexible`
  (wraps), never a bare `Text` + `Spacer`. Use `Wrap` when two items may not fit.
- `test/screen_overflow_test.dart` pumps every no-argument screen in DE and
  EN, at font scale 1.0 and 1.3, on 412x915, 360x640 and a very tall view (so
  lazy lists lay out every row), and fails on any overflow. A new screen is
  added to its `screens` map; known failures are listed there with their issue.
- #39 follow-up: `CharsetHeader` caps itself at 30 % of the screen height and
  scrolls inside (Hören/Echo start screens have fixed paddles, sliders and
  Start below it); Echo idle hint scrolls; decoder status bar and goals rows
  use `Expanded`/`Flexible`. All screens are now in the overflow test.

## Beta builds without a full release (2026-10-04, renamed from "test" 2026-10-06)

`tools/build_release.sh vX.Y.Z-betaN [ref]`: a tag containing `-beta` builds
**APK only** (no AAB) from any committed ref (default `HEAD`; the tag need not
exist), with the same clean-clone build, upload-key signing and
local-identifier scan as a release. `versionName` becomes `<pubspec>-betaN`
(visible in Settings → Info for bug reports); `versionCode` is left as in
`pubspec.yaml`, so a tester can install over any build and later update to the
real release. Renamed from "test" to "beta" (pre-release of the coming version); the older
tag `v1.5.1-test1` stays as is. Distribution: GitHub pre-release with the APK attached; no
manual/HTML/screenshot work (rule 10 still applies to the Markdown text).

`tools/publish_beta.sh vX.Y.Z-betaN [ref]` wraps this: builds the beta APK
and creates a GitHub pre-release at the (pushed) ref. Notes = commit subjects
and issue numbers since the nearest earlier tag (release or beta, via
`git describe`) plus GitHub's generated PR list. `DRY_RUN=1` prints the notes
only. Requested through Claude Code chat; publishing is outward-facing, so
confirm the tag and ref with the user before running it for real.

## Landing page on GitHub Pages (2026-10-04)

`site/` holds a hand-written static landing page (one `index.html`, dark, DE/EN
switch, no external fonts or scripts, so no visitor data leaves the page).
GitHub Pages can only serve the repo root or `/docs`, and `docs/` is internal,
so `.github/workflows/pages.yml` deploys `site/` with the Actions source. The
workflow also copies the newest built manuals (`manual/*.html`, self-contained)
to `manual-en.html` / `manual-de.html`, so the footer links work without
duplicating content. It runs on pushes to `main` that touch `site/` or the
manual HTML. Screenshots in `site/img/` are dark phone shots (WebP, 720 px
wide, status/gesture bar cropped); retake them when the screens change
noticeably, like the store raw shots. Play button stays "coming soon" until
the app is live. Claims on the page come from manual/README/PRIVACY.

Credits on the landing page footer (2026-10-04): besides Willi Kraml/OE1WKL,
Sia, OE1LMR is thanked for the app icon *and* for testing and brainstorming
ideas; README "Credits" says the same. The in-app Info page (`settings_thanks_value`
in `l10n/strings.dart`) and the manual's "Thanks" row were changed to match in
the same change.

## Mini-QSO stage — concept (issue #40)

Agreed with the user (2026-10-05). Second content kind of the head-copy
concept; own mode next to head copy and Q-groups.

- **Radio style**, same abbreviations in DE and EN ("CQ CQ DE OE1ABC K" ->
  "OE1ABC DE DL2XYZ UR 579 QTH BONN NAME TOM RIG K3 BK"). Only the questions
  are translated; content language is its own setting.
- **Two stations, two pitches** (A calls CQ, B answers), so the turn change is
  audible like two signals in the band. Callsigns come from the app's existing
  random callsign generator (`randomCallInfo`), the engine gets them as a list
  (8 per round: two stations, wrong options for the call questions).
- **Facts** (slots): callsign, RST, QTH, name, one extra (RIG, PWR, ANT or WX).
  Questions in order of appearance; stations named by role ("the calling /
  answering station"), never by a fact asked later.
- **Levels by number of facts**: 1 = B's call, QTH, name (3 questions);
  2 = + RST and an extra (5); 3 = full exchange of both sides with closing
  (both callsigns plus 4 random facts of the 8 heard, 6 questions).
- **Telling the sides apart in questions**: levels 1/2 only ask about B, so
  "the answering station" is enough. At level 3 the first two questions ask
  both callsigns ("the calling station", "the answering station"); every
  later question names the station by its callsign ("What is the name of
  DL2XYZ?"), the correct one even after a wrong answer, like the head-copy chain.
- **Engine built**: `lib/content/mini_qso_data.dart`, `mini_qso_engine.dart`,
  test `test/content/mini_qso_engine_test.dart`.
- **Games hub grouping** (2026-10-05): the three listening modes (sentences,
  Q-groups, Mini QSO) sit behind one hub card "Verstehen" / "Head copy"
  (`understand_screen.dart`), like the Zork games behind "Text-Adventure". The
  sentence mode is called "Sätze" / "Sentences" there. The games list got a
  permanently visible scroll bar (it is longer than most screens).

## Length ranges for groups, words, abbreviations (2026-10-05)
Group length, word length and abbreviation length are min–max range sliders.
min = max is the old fixed length; min < max draws a new random length for
every group/word/abbreviation, so the listener can't tell whether it is over.
Storage stays compatible: `groupLength` is the minimum, new `groupLengthMax`
(absent = same as min); `wordLengthMax`/`abbrevLengthMax` keep their meaning
(0 = all, abbrev max in the firmware's 1..5 = length 2..6 encoding), new
`wordLengthMin`/`abbrevLengthMin` hold real lengths (0 = no limit). Words and
abbreviations are filtered from the pool by the range; groups draw the length
per group (`CwGenerator.drawGroupLength`, and `_pickAdaptiveGroup` for the
Dart-side adaptive draw). The Mixed content shows the group slider too, since
Koch-mixed already draws groups. This is an app extension, not in the firmware.


## Swap on-screen paddles affects the touch buttons only (2026-10-05)
Keyer setting `touchPaddlesSwapped` (default off) puts dah left / dit right on
the on-screen paddles (`IambicPaddles`, via `PaddleLayout`). It deliberately
does not touch the learned hardware keys: anyone who taught dit/dah to their
adapter did so on purpose for that device, and a second reversal from this
setting would undo it. The buttons keep their meaning (the DIT button still
sends dit); only their position changes. Hidden for Straight (one button).

## Exam simulation — receive part (issue #42, 2026-10-06)
- Own files only (`content/exam_*.dart`, `l10n/exam_strings.dart`,
  `ui/exam_screen.dart`); the only change to existing code is the menu card in
  the Learn hub. Texts live in `exam_strings.dart`, not `strings.dart`.
- Profiles are data (`exam_profile.dart`): AT 12 WPM, DE 5 WPM Farnsworth
  (characters 9 WPM), DE 5, DE 12. Sources: Fernmeldebüro (AT: 3 min each,
  at least 12 WPM; error limit unpublished, ÖVSV course says 2–3 → 3 used),
  DK5KE description of the BNetzA exam (DE: 3 min, at most 4 errors, one retry
  per part). Not verified against the BNetzA publication itself.
- Farnsworth: the 19 gap units of PARIS are stretched so a word takes 60/wpm s
  with characters at charWpm (5/9 → inter-char 9, inter-word 22 dits).
- Prosigns: only AR, typed as `+` (a bracketed `<KA>` is ambiguous to type);
  KA/SK left out for now.
- Errors = Levenshtein distance on the text without whitespace (substitution,
  omission, extra character each 1), like an examiner. Per-character marks reuse
  `gradeTyped`. Played text is generated from a pool of German sentences
  (`exam_texts.dart`: 100+ fixed sentences incl. short ones for 5 WPM, plus
  generated QSO lines with random call signs, names, towns, reports,
  frequencies; every third sentence is generated), cut at a word boundary near
  wpm×5×minutes characters. No sentence twice in a run and none of the run
  before (in-memory, per app start).
- Flow: 3 s lead-in, one playback via `playOne` (no pause/replay), 30 s
  correction, result. Results in prefs `exam.results` (last 200); "ready" = the
  last three runs of a profile passed. The user's interference settings are not
  overridden.
- Send part (`ui/exam_send_screen.dart`, part `tx`): the shown text is keyed
  with the shared native keyer (mode/CurtisB/ACS from the prefs, keyer speed =
  chosen with a WPM slider on the ready view (paddle modes only; min = exam
  speed, max 40, default = character speed so Farnsworth 5/9 starts at 9, saved
  per profile as `exam.sendWpm.<id>`; the pass check still uses the exam's
  overall speed), word gap 7, pushed on entry — rule 2). Decoded with
  `MorseDecoder`; `ERR` deletes the last character. The text is compared with
  the best-fitting beginning (`gradeExamSend`), so stopping early is allowed.
  Pass = errors <= limit AND at least 80 % of the text reached AND estimated
  speed >= 85 % of the exam speed. The 80 %/85 % are this project's own
  assumptions (no official measurement is known; `kExamSendMinText`,
  `kExamSendMinSpeed`); the speed comes from the time between the first and
  last element (symbol event arrival), so it is an estimate. The verdict is
  stored in the result (`k`), plus the estimated WPM (`m`).
- Open: KA/SK, weak characters into the character statistics, UK/NZ profiles,
  

### Exam simulation: more countries and a custom profile (issue #42, 2026-10-06)
- Profiles are grouped by family (`at de uk nz in us`) plus `custom`; the picker
  is country chips → speed chips (→ text/figures for UK). Sources (public,
  not verified at the authorities): UK RSGB Certificate of Competency (5–30 WPM;
  plain text 3 min ≤4 errors, five-figure groups 1 min ≤3 errors), NZART (5 WPM,
  3 min, ≤4 errors, up to 5 attempts, sending only has to be readable), India
  WPC (5 or 8 WPM, receive 1 min without a mistake, same speed for sending;
  sources disagree, flagged in the app), ARRL Code Proficiency (1 min solid
  copy, receive only; the 10–40 WPM steps are from memory of the W1AW schedule,
  W1AW also has 13 WPM). Ukraine class 1, Belarus class A, Estonia class A and
  Monaco still require Morse but no exam format was found → use the custom
  profile.
- Text length is measured in dit units (`ExamProfile.targetUnits` = wpm × 50 ×
  minutes), not characters: "wpm × 5 characters" is only ~5/6 of the time
  (spaces and E/T are quick; a PARIS word is 5 letters plus a gap). Figure
  groups: ~89 units each, letter/figure groups ~71, so groups = wpm × minutes ×
  50 / units.
- The send speed estimate also uses dit units (`morseUnits`), so a perfectly
  keyed text at the exam speed measures the exam speed for every text kind.
  The pass threshold is now a decimal (85 % of the exam WPM).
- Custom profile: stored as JSON in prefs `exam.custom`; its id encodes all
  settings (`custom:w/c/m/e/retries/kind/flags`), so history, forecast and the send
  speed are per configuration. Clamped: 5–40 WPM, 1–10 min, 0–20 errors.
- Retries (2026-10-06): `ExamProfile.retries` is modelled per screen session and
  part: result shows "attempt n of retries+1"; after a fail with attempts left
  the button is "Retry" (new text, attempt+1); with none left the part counts as
  failed ("New exam" resets to attempt 1). Passing restarts at 1. Not persisted;
  every attempt is still stored as its own result. The rules card in the setup
  now lists receive and send rules (send: minutes, errors, speed, 80 % text).
- Custom profile also has retries (0–5, JSON `r`), same attempt logic as the presets.
- Text language (2026-10-06): plain texts are German only for AT/DE; UK, NZ,
  India and USA use English (`exam_texts_en.dart`: 100+ sentences, QSO lines
  with call signs and towns of the country). The custom profile has a language
  setting (`lang`, JSON `g`, part of the id). Figure and letter groups have no
  language. The home Learn card now names the exam simulation.

## Practice time in the progress view (2026-10-06)

- **Source: the practice log** (`PracticeClock` / `PracticeLog.days`, #30) — the
  same active time the daily goal counts, so the two always agree. Spread
  (5 min sessions, 15 min pause, #33) only matters for the goal; the total
  keeps counting whenever the user practises actively. A first attempt added
  its own estimate to `DayStat` (cap per block/word); it was dropped because it
  duplicated the clock, was less exact and had no history.
- **Per training:** `PracticeDay.modes` (JSON `m`) books every credited second
  to the mode of the screen on top (`hear`, `echo`, `game` …). The Listen tab
  shows `hear`, the Send tab `echo`, next to the total of all trainings. Days
  from before the split have no modes: their time is only in the total
  (`unsplitDays`, announced by a note); days before the practice log have none.
- `buildSeries(..., practice:, track:)` adds each log day's seconds to its
  bucket (the 04:00 day key is read as a plain date).
- Shown as "h min", with days only for the range *All* from 24 h on.

## 2026-10-06: UI font DM Sans, Anonymous Pro only for Morse text

The monospace look (Anonymous Pro for almost all text, Space Grotesk for a few
titles) read as dated. Now `ThemeData.fontFamily` is **DM Sans** (SIL OFL 1.1,
`assets/fonts/DMSans.ttf`, variable font; Space Grotesk removed). `CwMono`
(Anonymous Pro) stays wherever the text *is* Morse content: decoded/typed/sent
text in CW Keyer, Decoder, QSO Bot and WiFi Trx logs and send fields, text
adventure log and input, own-text player, exam texts, characters in Hören/Geben
and the games, alphabet/Koch character grids, Morse tree and chart, key and
paddle labels (DIT/DAH), head copy/Mini QSO/Q-group transcripts. Labels,
titles, hints, buttons, settings, statistics and dialogs use DM Sans.
Per-file helpers (`_mono`) now give the UI font; the Morse variant is `_morse`
(or an explicit `fontFamily: 'CwMono'`). Canvas text (`TextPainter`) does not
inherit the theme font, so such styles must set `fontFamily: 'DMSans'` themselves
(`progress_charts.dart`).

## 2026-10-08: Light theme "navy mist", optional blue light filter

The old light theme (pure white cards on near-white) glared and clashed with the
navy dark theme. `AppColors.light` is now a cool blue-grey family derived from
the dark hues (bg `#DCE1EE`, cards `#EEF1F8`); dark is unchanged. In light mode
the daily-goal ring and week dots are teal (soft teal track, thicker stroke);
dark keeps the blue ring.

Blue light filter (Settings → Appearance, off by default, 10–100 %): a
`ColorFiltered` colour matrix (blue ×(1−0.69t), green ×(1−0.265t); 0.75/0.25 looked yellow-green and too strong at 100 %, 0.5/0.28 too pink, 0.62/0.28 still in between) wrapped around
the whole app in `MaterialApp.builder`, so dialogs and sheets are covered and
both themes use it. The matrix also dims overall brightness by up to 20 % (all channels × (1−0.2t)): the brightest text (stat values, quotas) glared in the warm tone. Chosen over an alpha overlay because a multiply-style
matrix keeps dark backgrounds dark. Off = no extra layer (no cost for the games).
Not covered: Android status/navigation bars. Stored in prefs `blueLightOn`,
`blueLightStrength` (`BlueLightFilter` in `theme_controller.dart`).

Status bar: optional "hide status bar" (Settings → Appearance, off by default,
pref `hideStatusBar`): `SystemUiMode.manual` with only the bottom overlay, so
the 3-button navigation stays; re-applied on app resume (`StatusBarMode`). It
exists because the blue light filter cannot tint the system bars.

## Display name changed to "APEX CW"; internal identifiers stay
User request: new app name "APEX CW". Checked beforehand (TMview over EUIPO,
ÖPA, DPMA, USPTO; Play Store, App Store AT/DE/US, GitHub, domains, 2026-10-08):
no "APEX CW"/"APEXCW" mark or app, none of the 737 live/pending "APEX" marks in
classes 9/41/42 relates to CW/radio. "APEX" alone is a crowded word mark — no
exclusivity claim on it. Not a legal clearance.
Changed: everything a user sees — manifest label, `MaterialApp` title, home
app bar, About dialog, licence page, manual DE+EN, README, PRIVACY, Play
listing, site, store graphics script, pubspec description.
Deliberately **not** changed: `applicationId`/namespace `at.oe1cko.nextcwtrainer`
(changing it makes a new app: no update, no data migration, no Play continuity),
Kotlin package + JNI symbols, Dart package `next_cw_trainer`, channel names,
GitHub repo name and folder. Older entries (this file, `STATUS-ARCHIVE.md`)
keep the old name as history.
Follow-up (same day): GitHub repo renamed `next_cw_trainer` → `apex-cw` (old
repo/issue/release URLs redirect; the Pages site moved to
`ckonecny.github.io/apex-cw/`, the old Pages URL does not redirect). Built
manuals are now `APEXCW_Handbuch_v<version>.*` / `APEXCW_Manual_v<version>.*`
(supersedes the `NextCWTrainer_…` names mentioned further up), release
artefacts `releases/apex-cw-<tag>.{apk,aab}`. The text inside the already built
`manual/APEXCW_*_v1.6.0.html/pdf` still says "Next CW Trainer" until the next
release rebuild.

## 2026-10-08: Weak characters follow the upper success threshold
User report (a learner at 95 % upper threshold): one slip drops a char to 80 %, and 7 correct hits of that char are needed to get back to 95 % — about 84 characters at 12 active chars, because the unlock needs *all* chars above the threshold at once. The automatic boost only started below 88 % (fixed 12 % error), so chars between 88 % and 95 % blocked the unlock without being drilled. Now `weakCharErrorThreshold(high)` = 1 − high, clamped 2–12 % (`char_stats.dart`): a weak char is exactly one that blocks the unlock; never laxer than the old 12 %, and 99 % does not make every imperfect char weak. Used by Adaptive Copy (`AdaptiveCopyBody._weakCharsNow`) and the Echo suggestions. Boost level stays Moderate (3 draws, ≈2.7× for one char at 12 active) — Strong was too extreme (2026-09-23). Min. 8 attempts and max. 5 shown unchanged. No new setting. Manual DE+EN "Schwache Zeichen"/"Weak characters" updated.

## 2026-10-08: Head copy lives under Practice, not Games

Head copy (Verstehen) is a trainer, not a game, so it moved from the Games hub
to a third tile under Practice on Home. The home layout formula in
`home_screen.dart` now counts six cards and two gaps; on small phones or with a
large system font the page scrolls earlier (the existing fallback).

Home tile subtitles are limited to one line (`maxLines: 1`, min card height
58 × text scale) so six cards plus the goal card fit without scrolling on
common phones; the Free, Games and Learn subtitles were shortened to ≤ ~32
characters in both languages.

## 2026-10-09: Frequency-weighted word lists (EN + DE), own build, not the firmware's (#53)

The firmware now draws words from a larger Oxford-5000-based list, weighted by
frequency. We do not copy it: the Oxford list has no licence we can reuse (rule
11), and the firmware list is English only. Instead `android/assets/words/{en,de}.txt`
("word weight" per line) are built from hermitdave/FrequencyWords (content
CC-BY-SA-4.0, OpenSubtitles, one-way compatible with GPL-3.0-or-later; the word
files stay CC-BY-SA, text in `assets/words/CC-BY-SA-4.0.txt`, registered in
`licenses.dart` and `license_compat_test.dart`). Filters (`tools/wordlists/`):
a-z only (German: no umlauts/ß, words with them are left out), no names,
interjections, subtitle artifacts, violence, crime, drugs, sex, swearing;
English in US spelling. English 3500 words (length 2-10), German 2500 (2-12).
`CwGenerator.randomWord()` picks weighted (cumulative sum + binary search) and
keeps the Koch filter, min/max length and the single-character fallback. New
profile setting `wordLanguage` (0 English default, 1 German), sent with the
generator config like `wordLengthMin`. The old 373-word list was removed from
`CwGenerator.kt` (an unreadable asset gives an empty list, the generator then
draws single characters); Morsel's `getWordLists` always returns English.
The Words chip in `CharsetHeader` shows roughly how many different words the
practice can draw from ("Words · ca. 190", `lib/content/word_pool.dart`):
language list filtered by the min/max word length and, for a Koch lesson, by the
unlocked characters (same rule as `CwGenerator.kochQualifies`); rounded to
exact < 10, steps of 5 < 100, 10 < 1000, else 100.

## 2026-10-09: Long press on the Koch / Words chip opens the settings at its section

`showTrainingSettingsSheet(jumpTo:)` scrolls the (unchanged, complete) sheet to
a section via per-section `GlobalKey` + `Scrollable.ensureVisible`; the body is
now a `SingleChildScrollView` + `Column` instead of a lazy `ListView`, so every
section is built and can be found by key. `CharsetHeader` has `onKochLongPress` /
`onWordsLongPress`; Generator and Echo select the chip first (like a tap, saved)
and then open the sheet at `kochSequence` / `wordSelection`. The Koch section
exists only in the Koch Trainer's sheet; elsewhere the sheet opens at the top.

## 2026-10-09: Decoder Chars (#52)

Port of the firmware's post-V9.0 "Decoder Chars" (commit 1013025). The firmware
adds tree nodes 69-72 and a `decodedSymbol()` table keyed by node; here the
table (`lib/keyer/decoder_chars.dart`) is keyed by the dit/dah pattern instead,
so the existing tree in `cw_audio_decoder.dart` is unchanged (the audio decoder
just records the pattern of the current character) and `MorseDecoder` looks the
pattern up before its fixed table. Same result as the firmware, one table for
both decoders. Global pref `decoderChars` (0 Standard, 1 ITU, 2 Fr/Es/Pt,
3 Sv/Fi, 4 Da/No), not part of a training profile or snapshot. Only the CW
Decoder and the CW Keyer set `chars`; `MorseDecoder` defaults to Standard, so
trainers, games and the QSO bot are untouched (they compare keyed text with
their own). The settings text says explicitly where it applies and where not.
Part B (sending these letters) stays out of scope.

## 2026-10-09: Learn from the mistake in Listen → Type (#50)
New profile key `typeOnWrong` (0 repeat, 1 learn; hear profile, in `TrainingProfile._intFields`). In **learn** mode a wrong first answer does not trigger a retry: the word is played again (`_TypeState.learn`) while `MistakeLesson` shows every character with its dit/dah pattern (`morsePattern`, the decoder table inverted) below the letter. The sounding character is highlighted by counting the generator's `elementOn` events against the pattern lengths, so the display follows the audio instead of a timer. After the sound plus 1 s the next word follows; the solution screen is skipped. "Attempts per word" is greyed out in that mode. Grading is unchanged (first attempt only, `gradeTyped`); a pass counts as a mistake: error tone, lesson, all characters red. The lesson's wrong characters (first attempt) are red; the sounding one gets a tinted background. Pauses: 0.9 s after the error tone, 1.8 s after the lesson. Dits/dahs are drawn as dots and bars (thin glyphs were hard to see). Scope: only the Listen typing flow; the Echo trainer is untouched. Pure Dart, shared native engine unaffected (rule 2).

## 2026-10-09: Focus mode: Do Not Disturb while practising (#55)

Optional setting (Settings → General, off by default). While a training screen is open the system interruption filter goes to Priority, so the user's own DND exceptions (e.g. starred callers) still apply and the app has no call logic of its own. Chosen over screen pinning (needs a confirmation every time, blocks too much) and over an own `AutomaticZenRule` (more version dependent; can be added later).
- Needs the special "Do Not Disturb access" grant (`ACCESS_NOTIFICATION_POLICY`, no declaration form in the Play Console). Without it the setting shows a button for the grant and one that opens the DND settings, so the user can switch DND on by hand (fallback).
- Hook: `PracticeClock.onActive` / `onIdle` (first training screen opened or app back in the foreground / last one left or app in the background), not per-screen code (rule 2).
- Native `FocusMode.kt` saves the previous filter in its own prefs and puts it back on release and in `onDestroy`; `configureFlutterEngine` repairs a filter left by a crash or kill. A stricter mode the user chose (Alarms only, Total silence, or Priority already) is never changed.

## 2026-10-11: Undo snackbar for setting changes (#63)
Request: protect against accidental changes while scrolling in Settings. Rejected: Save/Cancel buttons (not Android style) and a "confirm changes" switch (needs a buffered copy of every setting, also in the shared ⚙ sheet, and interacts with pushing values to the native engine, rule 2). Instead, changes still apply immediately and the shared row widgets in `setting_rows.dart` (`ToggleRow`, `SegmentRow`, `LabeledSlider`, `LabeledRangeSlider`) call `showSettingUndo` after a change: a 4 s snackbar "Changed: <label>" with Undo, which calls the row's own `onChanged` with the old value, so every side effect (prefs, native push) runs again unchanged. Sliders report once on release, with the value from the start of the drag. One snackbar at a time, so Undo means the last change. The ⚙ sheet got its own transparent `Scaffold`, otherwise the snackbar would sit behind the modal sheet. Text fields (`CharSetField`) have no undo.

## 2026-10-11: Weak characters live in the "On the way to X" card (Listen, Koch)
The card's "Accuracy below X %" list and the weak-characters chips described the same characters twice. Now, in Adaptive Copy with the Koch lesson, `_weakCharsNow()` uses exactly the unlock criterion (≥ 8 attempts, accuracy < upper threshold, cap 10 instead of 5, no 2–12 % clamp) and the card shows those chips itself ("Accuracy below X % · practice more?", tap = exclude from the boost). The separate weak-chars card is only built when the unlock card does not host the chips (`_outlookHostsWeakChars`): compact card, last Koch level, just unlocked, non-Koch content. Other screens (Echo, Koch trainer start, non-Koch Listen) keep `weakCharErrorThreshold` and cap 5. The boost logic (`_excludedBoostChars`, Moderate level) is unchanged. "Still to practice" stays as its own list (those characters are not weak by definition).

## 2026-10-11: Extra dark themes (Amber, Red, Green, Warm grey, Navy & orange) as Theme choices

`ThemeController.choice` (int, pref `themeMode`): 0 System, 1 Light, 2 Dark, 3 Amber, 4 Red, 5 Green, 6 Warm grey, 7 Navy & orange. 3-7 are dark-brightness `ThemeData` (so `Brightness.dark` checks and system chrome keep working) carrying a `ThemeVariantMarker` with their palette; `AppColors.of` returns it when present. The marker is a `ThemeExtension` because dark -> variant leaves the brightness unchanged and dependents would otherwise not rebuild. Old stored values 0-2 are unchanged.

## 2026-10-12: Release 1.7.0 — small items without their own entry
- **Practice a character (#44):** the Hear/Send sliders on that page are per page and don't change the training's speed; the page pushes its own config on entry (rule 2).
- **Adapter links (#59) and key tip (#58):** two discreet links (ready-made vband adapter, DIY instructions) in Settings → vband Morse Key and a one-time lightbulb tip on the Send start page (`keyAdapterHintSeen`); no network access, the links open the browser.
- **Online manual row** in Settings → Info and the **WebSDR** entry under Links only open the browser, same as the other links.
- **Privacy:** `ACCESS_NOTIFICATION_POLICY` (Focus mode, #55) and `VIBRATE` are described in `PRIVACY.md`; Play's data-safety answers stay "no data collected".
- **Release 1.7.0:** the beta line v1.6.1-beta1…6 was folded into 1.7.0 (versionName 1.7.0, versionCode 7); manual screenshots taken in the light theme, store raw shots in the dark theme.

## 2026-10-12: CI and automated security checks (GitHub Actions)

Before this, analyze/test/build only ran locally. New in `.github/`: `workflows/ci.yml` (flutter analyze + test, then debug APK build; Flutter pinned to 3.47.3 via `FLUTTER_VERSION`, bump together with the local upgrade), `workflows/codeql.yml` (CodeQL for Kotlin and C++/JNI, weekly + on PR; Dart isn't supported by CodeQL, `flutter analyze` covers it), `workflows/osv-scan.yml` (osv-scanner on `pubspec.lock`, weekly + when the lock file or Gradle files change) and `dependabot.yml` (pub, Gradle weekly; Actions monthly). The `reference/` submodule is deliberately not checked out (no test needs it). No signing key in CI: the debug build works without `key.properties`; release APKs stay with `tools/build_release.sh`. All tools are free for public repos; their licences don't touch the app (rule 11), they are build-time only. Dependabot PRs still go through `license_compat_test.dart`.

## 2026-10-12: Keyer audit against `doPaddleIambic()` (V9.0)

`CwKeyer.kt` now follows the firmware's latch model and is covered by JVM unit tests (`app/src/test/.../CwKeyerTest.kt`, run with `./gradlew :app:testDebugUnitTest` from `android/android`, also in CI as job `native-test`). To make that possible the keyer takes a `KeySink` (implemented by `CwTonePlugin`) and an injectable clock. JUnit 4 (EPL-1.0) is a `testImplementation` only: it never ends up in the APK, so no licence entry is needed (rule 11).

Fixed (each contradicted the firmware, most also the manual):
- **A squeeze at the start of a character began with whatever the previous character ended on** (stale `ditLast`). Now the first element is a dit when the dit paddle is down, as in the firmware's IDLE_STATE.
- **Ultimatic alternated like Iambic** when both keys were held. Ported the firmware's memories (`ultDitMemory`/`ultDahMemory`), `DIT_LAST_CLOSED`, the 5 ms chatter guard and `ultimaticSelect()`: the last closed key repeats. Ultimatic ignores the CurtisB percentages (firmware comment), so the sliders are now shown for Iambic B only; manual DE+EN corrected.
- **Non-Squeeze alternated** when squeezed. Now both latched repeat the character's first element (`DIT_FIRST`); the opposite key is latched 3 ms into an element (firmware `curtistimer = 3`). Firmware quirk kept: letting go of a squeeze mid-element leaves one trailing opposite element.
- **Iambic A and B remembered every press**, also one that came and went during an element (edge memory), so A behaved like B without the CurtisB window. Now the latches are written only where the firmware writes them: Curtis window (B), inter-element gap after the latency window, never for a tap that is over before the window. **User-visible in the default mode A**: a short tap of the opposite key during an element is forgotten, as on the device. Short touches are still caught by a one-tick pulse, so nothing is lost between two ticks.
- **Latency** (firmware default 4/8 dit after an element during which only the opposite paddle is sampled) was missing; fixed constant, no setting.
- **Thread safety:** paddle memories were written by the main thread and cleared by the keyer thread without a lock (a press in the last millisecond of an element could be lost), and `start()` right after `stop()` returned early while the old thread was still alive, leaving the keyer dead until the next start (Echo Trainer restarts it per word). All state is under one lock; each keyer thread has its own cancel flag.

Not ported (deliberate): the firmware's `corrTime` of 6 ms per element (output-routine latency of the device), the Latency preference as a setting, the TOT reset.

Repo settings done 2026-10-12: Secret Protection, Dependabot alerts + security updates, private vulnerability reporting, ruleset on `main` (required checks `analyze-test`, `build-debug`; admin bypass; CodeQL deliberately not required). CodeQL stays on the workflow (advanced setup), not GitHub's default setup. Release review gate (`/code-review`, `/security-review`, Security tab) added to the release consistency check in `docs/PROJECT.md`.

## 2026-10-12: Generator audit against `generateCW()` / `fetchNewWord()` / `getRandomChars()` (V9.0)

Tests: `CwGeneratorTimingTest.kt`, `CwGeneratorContentTest.kt` (JVM, seeded random, virtual clock). To make the generator testable it takes a `GenTone` (jitter, implemented by `CwTonePlugin`), a `GenOut` (default `NativeGenOut` = CwAudioNative), an injectable sleeper and `Random`; the asset reader stays the last parameter because `MainActivity` passes it as a trailing lambda.

Fixed:
- **All gaps were one dit too short, since the first commit.** After a character the generator waited `Interchar Spc - 1` dits and, because no inter-element gap follows the last element, that was the whole gap: 2 dits at the default 3, and word gaps of 6 instead of 7 (comment in the code claimed the last inter-element gap had been "already consumed"). Firmware: `genTimer = interCharacterSpace` after the last element, `interWordSpace` after a word. Now exact; same fix for WiFi Trx pattern playback. **Everyone's practice gets slower by one dit per gap** (effective speed now matches the "eff. WPM" formula, which always assumed the full gaps). Measured by test before the fix (2 / 6 / 8 / 9 dits instead of 3 / 7 / 9 / 13).
- **Word gap floor:** the firmware uses `max(InterWord Spc, Interchar Spc + 4)` (updateTimings); the app used `max(1, IW - IC)` extra dits, so a small InterWord Spc with a large Interchar Spc produced a word gap shorter than the firmware's.
- **Abbreviation list lacked the last entry `Z`** (245 in `abbrev.h`, 244 here); one-letter abbreviations are 9, not 8.
- **Plain Mixed** was a coin flip word/abbreviation. Firmware `MIXED`: `random(4)` = word, abbreviation, call sign, single punctuation/prosign (`getRandomChars(1, OPT_PUNCTPRO)`). Koch Mixed (3-way) was already right. Manual DE+EN corrected (it said "groups").
- **Boost Practice outside Koch** used the Koch redraw scheme; the firmware uses an exact weighted draw there (weight 3 Moderate, 8 Strong, others 1, within the Random Groups range) and says explicitly that the two paths are not calibrated against each other. Now the same weighted draw; Koch keeps the redraws (3 / 8).

Checked and identical: the 973-entry call sign prefix table (script, all fields), `getRandomCall()` logic (VK/ZL generator, prefix/digit/suffix rules, fallback), Random Groups ranges, Koch last-third weighting, Koch boost attempts, Koch sequences M32/LCWO/CW Academy (without the prosign markers, see the open prosign-tail item), abbreviation length mapping.

Deliberately different (unchanged): frequency-weighted word lists (#53), explicit min/max group length instead of the firmware's length option values 7-10, tone length is exact (the firmware shortens each element by 6 ms to compensate its output routine), jitter ("bad fist"), word doubler and stop-after-word are no longer reachable from the UI (DECISIONS Phase 7).

## 2026-10-12: Echo evaluation audit against `echoTrainerEval()` (V9.0)

Checked and matching: the verdict is an exact comparison of the decoded answer with the word (case-insensitive here); `<err>` (7+ dits) and the fourth `e` in a row clear the answer (with the app's deliberate exception for targets that continue with `e`, upstream fix 9aae6f6); a wrong word is played again while `repeats <= Echo Repeats` (7 = forever), i.e. `Echo Repeats + 1` plays in total, then the word is revealed and the next one follows; the start deadline and the answer-end rule use the firmware's terms.

Fixed: `echo_timing.dart` (new, with `test/echo_timing_test.dart`): the start deadline used the raw InterWord Spc; the firmware uses `interWordSpace = max(InterWord Spc, Interchar Spc + 4)` (updateTimings()) there as well, so with a small InterWord Spc and a large Interchar Spc the answer window was too short. The answer-end rule already had the `max`.

Deliberately different (unchanged, see Phase 7/8 notes): the pauses around the verdict are fixed (1.2 s after a correct, 1.5 s before a repeat, 2 s after the reveal) instead of `interCharacterSpace/2` before and `16 dits + interWordSpace/12` after it; Adaptive Speed (±1 WPM per word) is not in the Geben flow, the block flow replaces it; the Koch word/character probabilities (`increaseWordProbability` etc.) are replaced by the statistics-driven weak-character weighting.

Known small gap: a keyed prosign and the same two letters in a row decode to the same text ("AS"), so a target `<AS>` accepts the letters A, S and the other way round. The firmware tells them apart (single-letter codes); fixing it would mean the decoder reporting prosigns as tokens, which the CW Keyer display does not want. Not worth the risk today.

## 2026-10-12: Native tone engine audit (`cw_tone_jni.cpp`, `interference.h`)

Envelope checked against the firmware (`setSidetoneEnvelope()`: attack = release = Tone Softness + 1 ms): matches.

Fixed in `cw_tone_jni.cpp` (stability, found by reading, not yet seen as a crash):
- **`gStream` was a plain pointer used from several threads without a lock.** AAudio's error callback (it runs on its own thread) closed and reopened it while `restartStream()` (AudioRouteManager, main thread) did the same; a Bluetooth disconnect raises both at about the same time, so the stream could be closed twice, or used after `close`. `getLatencyMs()` could read it while it was being closed. Now everything goes through `gStreamMutex`. The error callback uses `try_lock` only: closing a stream waits for its callbacks, so a blocking lock there could deadlock against `restartStream()`. Changed 2027-01-02 (#226): the callback no longer stops or closes anything itself, not even when the mutex is free (the AAudio guide forbids it on that thread); it always hands the reopen to a helper thread, which takes the mutex normally.
- **The error callback reopened the stream even after `stopStream()`** (app shutdown) or after a restart replaced the stream: it now acts only for the stream that is still current.
- `getLatencyMs()` returns -1 instead of dividing by a sample rate of 0.

New: `app/src/test/cpp/interference_test.cpp`, run by `tools/run_native_cpp_tests.sh` (also in CI job `native-test`): 19 million samples through `Interference` for sample rates 8-96 kHz, pitches 100-3500 Hz, block sizes 1-4096, extreme and random settings and out-of-range settings; fails on NaN/Inf, output outside the limiter's range, or any AddressSanitizer/UBSan finding. Passes unchanged, so `interference.h` itself needed no fix.

Not changed, noted: `chainPower()` (8192-step impulse response) runs on the audio thread whenever the filter or pitch changes; sub-millisecond on current phones, but a possible glitch source on very slow devices while the filter slider is dragged. The tone itself is not covered by a host test (it lives in the AAudio callback together with the stream).

## 2026-10-12: Audio decoder audit against `goertzel.cpp` / `MorseDecoder.cpp` (V9.0)

Checked and identical: the 69-entry decoding tree (script, every symbol and both branches), the timing state machine (noise blanker, `ON_`/`OFF_`, dit/dah averages including the integer division in the threshold, `lacktime` 2.2/2.3/2.4 and 5/5.5/6, the speed formula), the Goertzel magnitude and the automatic limit (moving average 0.95/÷4, floor, 0.6 factor). The documented deviations stay (sample rate 16 kHz with the same bandwidths, adjustable target frequency, normalized magnitudes, sample time instead of `millis()`; the firmware's echo-trainer word gap of `InterWord + 1` dits is not part of the audio decoder here, the Echo screen has its own rule).

Tests added (`test/cw_audio_decoder_test.dart`): every pattern of the keyer decoder table decodes to the same character through the firmware tree (the two decoders in the app agree); full-scale random samples, DC offset and unaligned chunk sizes at 8/16/44.1/48 kHz neither throw nor produce more symbols than blocks; the same text decodes at 8, 11.025, 22.05, 44.1 and 48 kHz.

Fixed in `MicInput.kt`: a failing `AudioRecord.read()` (negative return: microphone taken by another app, dead object) made the capture loop spin at full speed on a max-priority thread; it now pauses 20 ms between attempts and ends the capture after 50 consecutive errors. A capture that ended that way left its `AudioRecord` unreleased; `start()` now releases it. (Dart is not told that the capture stopped; the decoder just goes quiet, the cause is in logcat.)

## Review gate findings for 1.7.1 (2026-10-12)
`/code-review high` on the diff since v1.7.0 found two real defects in the audit changes, both fixed:
- `MicInput.stop()` returned early when the capture had already ended by itself (50 failed reads), so the `AudioRecord` was never released; it now always releases.
- The AAudio error callback gave up when `gStreamMutex` was busy and the stream stayed dead. It still never blocks (a closing thread waits for the callback), but now hands the reopen to a helper thread that takes the lock and re-checks that the stream is still the current one. `getLatencyMs()` reads a value cached at open instead of taking the mutex.
`/security-review` found nothing. Workflow follow-ups are in a separate PR (OSV scanner checksum, CodeQL uses the Flutter version variable).

## Third-party actions pinned to commit hashes (2026-10-12)
`subosito/flutter-action` and `github/codeql-action` are referenced by commit hash with the tag as a comment (`@<sha> # v2.23.0`), because a movable tag like `@v2` lets a compromised action repo run new code in our CI on the next run. GitHub's own `actions/*` stay on tags (lower risk). Dependabot recognises the format and proposes updates with the new hash and comment. CodeQL now analyses Kotlin and C++ in one job from one build (a single debug build traced for both languages).

## Engine config test per screen (2026-10-12)
Rule 2 (the native engines are shared singletons, every screen pushes its own config) was only enforced by reading code. `android/test/engine_config_test.dart` opens the screens with recording channel mocks and distinctive, non-default preferences (wpm 23, Iambic mode 3, pitch 777, CurtisB 60/30, ACS 2, tone softness 2) and expects the matching `setWpm/setMode/setCurtisBTiming/setAcs/setFreq/setEnvelopeMs` calls, and for generator screens speed plus both spacings. A mutation check (removing `setCurtisBTiming` from `radio_cave_screen.dart`) makes it fail as intended. Covered: keyer, qso_bot, wifi_trx, radio_cave, invaders, memory_chain, pileup (keyer on entry); head_copy, q_groups, mini_qso (generator on entry); morse_chart, morse_tree (single characters); char_practice (two phases: the keyer speed is pushed right before the answer, by design). Not covered: echo, exam, exam_send, generator (Geben), morsel, adventure, decoder, which push their config when a session starts behind a button; they would need a scripted interaction per screen. No gap was found on entry. The Kotlin side already protects one dependency: `setInterWordSpace` resets the straight-key word gap, so a screen must send `setStraightWordGap` after it (echo and adventure do). Stage 2 (one shared `pushAll` instead of per-screen copies) is not done; decide after the next quarterly scan.

## Listen mix-ups and per-day mix-up log (2026-10-15, #92)
Reverses "Hearing mix-ups are not available" (see the statistics sheet decisions above): the Listen **typing mode** does know what was heard. After each block, `_finishBlock` takes the **first attempt** of every word (a pass, i.e. `null`, is skipped: it says nothing about what was heard) and books the first wrong character as "played>typed" (`–` = left out) via `firstMixup()` and `CharStatsStore.recordMixup()`. Alignment is the existing Levenshtein backtrace of `gradeTyped`; it now lives in one private `_alignTyped` that both functions use, so the two cannot drift apart. Paper mode still records none (it only marks "wrong").
- **Display only.** `recordMixup` touches neither weights, EMA nor history, unlike `recordWord` (Send, firmware weighting). Mix-ups never influence what is drawn or suggested.
- **Per day, both tracks.** `DayStat.pairs` (JSON key `p`, written only when non-empty) holds the mix-ups of that day; `CharStatsStore.pairs` stays the all-time total. Send's `recordWord` goes through the same `recordMixup`. Reason: trends (#101) and targeted practice suggestions (#102) need dates, and data not logged now cannot be reconstructed. Days from before have no `p` and load fine; no back-fill. Day buckets rather than single timestamps keep storage bounded and match the progress view; a day is enough resolution for a trend.
- The detail sheet shows the "Mix-ups" section on both tracks (the `isHear` parameter is gone).
- Trends should compare **rates** (mix-ups of "K>R" per attempt at "K" in the same window, from `DayStat.chars`), not raw counts, otherwise more practice looks like more confusion. That belongs to #101.

## Mix-up trends (2026-10-15, #101)
Pure function `mixupTrends()` in `content/mixup_trend.dart`, on `CharStatsStore.days` of one track (Listen and Send never mix). Per pair "K>R": rate = mix-ups ÷ attempts at the **played** character (case-insensitive: Listen stores the case as played, Send upper-case), **recent window** (14 days incl. today, or 30) vs. the **window before**.
- **Rates, not counts**, so more practice cannot look like more confusion (test: same count with 2.5× the practice reads "down").
- **Arrow rule** (`classifyMixup`): both windows need ≥ 15 attempts at the character and the pair ≥ 3 mix-ups in total, else "too few data" (no arrow, never a statement from noise). Then new (none before) / gone (none now) / ▲ if the rate rises ≥ 2 points **and** ≥ 30 % relative / ▼ analogously / else ►. The two-sided band keeps 1 % → 2 % from reading as a trend. The numbers are judgement values, not from the firmware (there is no firmware equivalent); easy to tune in one place.
- Listen counts only the first wrong character per word but every wrong character counts as an attempt error, so Listen rates sit lower than the character's error rate. That is consistent over time, which is all a trend needs.
- **No back-fill**: before #92 nothing was logged per day. `mixupTrendStart` = first day with logged mix-ups + 2 windows; until then the tab shows "Trend from …" with a progress bar instead of an empty area.
- Display: third tab "Trends" in the character statistics (grouped: up/new, down/gone, same, too few collapsed; row = pair, arrow, rate, previous, 6-week sparkline, count); in the character detail each pair gets its arrow and a 12-week curve (`ProgressBucket.pairRate`, same weekly buckets as the hit-rate curve; weeks with < 5 attempts stay gaps). Reverse pairs (K>R, R>K) stay separate: hearing and sending them have different causes. #102 (practice suggestions) will use `mixupTrends()` too.
## Mix-up practice suggestion (2026-10-16, #102)
Supersedes "mix-ups never influence what is drawn" (#92): they still never do
silently, but they are now offered as a proposal next to the weak characters.
- **Reuse, not a new exercise.** The pair's two characters join the existing
  boosted draw (Listen: `setPracticeChars` + boost level 1; Send: weight ×2 for
  one block). Weak characters and pair characters form **one set** — a character
  in several places is boosted once, weights never add up (user decision).
- **Rule** (`content/mixup_suggest.dart`, `suggestedMixups`): a pair is offered if
  its #101 trend is up or new, or if it is simply frequent (recent window ≥ 3
  mix-ups, ≥ 15 attempts, rate ≥ 10 %), so a permanently bad pair is offered
  before four weeks of data exist. Falling and vanished pairs never; left-out
  ('–') and identical pairs never; at most 3 pairs, worst rate first. Only pairs
  whose played character can be drawn (Koch active set / seen characters).
  Thresholds are judgement values, tunable in one place.
- **Same scope as the weak characters**: only where the boost works (random
  groups); Listen counts typing-mode blocks only (no mix-ups in paper mode).
- Tapping a pair leaves it out (struck through), as for weak characters; the
  choice is per result page and not stored.
## 2026-10-15: Hide touch keys when a key adapter is detected (#95)
Detection is by use, not by presence: `MainActivity.noteKeyAdapter()` registers a physical (non-virtual) `InputDevice` the first time it sends a learned dit/dah key, and an `InputDeviceListener` drops it on unplug. A plain USB/Bluetooth keyboard never counts, so there are no false positives; the cost is that the touch keys stay until the first keypress. Presence-based detection (any external keyboard-type device) was rejected: it cannot tell an adapter from a keyboard. On top of that, "Learn dit/dah keys" stores the `InputDevice.descriptor` of the device both keys came from (pref `paddle_adapter_descriptor`, only if both came from the same physical device; learning on the on-screen keyboard clears it). A device with that descriptor counts as detected at plug-in (`onInputDeviceAdded`) and at app start, with no keypress. Detection by use stays as the fallback for adapters learned before this change and is never stored, so a keyboard that happens to type the default dit/dah characters is not remembered. `KeyAdapterState` (pref `hideSoftKeysOnAdapter`, default off) holds detected/enabled/dismissed; the hiding sits in the two shared widgets `IambicPaddles` and `StraightKeyPaddle`, so every Send screen follows. The notice has no setting of its own (a second switch would only confuse); its X lasts until the next detection. The Bluetooth latency warning stays visible with hidden paddles (it matters for real keys too); the one-time key tip (#58) is hidden while an adapter is detected. Hardware keys never went through the widgets (`dispatchKeyEvent`), so hiding changes nothing for keying.

## Weak-character card only where the boost works (2026-10-16)
The native boost (`practiceChars` + `boostLevel`) acts only on random character
groups (content mode 0). In a Koch lesson with words, abbreviations or mixed
(of which only a third are groups) it did nothing, yet the weak-characters card
and its include/exclude chips were shown. `_boostApplies` in
`adaptive_copy_body.dart` is now `contentMode == 0`, in a Koch lesson as well;
elsewhere there are no weak characters, no chips and no boost push, so the
draw is never changed silently. Mixed was left out deliberately (partial
effect, not predictable for the user). Manual DE+EN updated.

## 2026-10-17: Settings restructure — USB CW adapter, call signs in the ⚙ sheets
- **Global settings order:** ... Keyer, then **USB CW adapter** (was "vband Morse
  Key"; the learned dit/dah keys and the hint with the adapter links) and
  **Analyze key events** directly below it, then Audio output, Info. They belong
  together with the keyer.
- **Call signs left the global settings.** Max length, region and "common
  prefixes only" now sit in the ⚙ sheet of **Listen and Send**, section "Word
  selection", shown for the content "Call signs" and for "Mixed" with all
  characters (the only places call signs are drawn). The keys stay global
  (`callLengthOpt`, `callRegionOpt`, `callCommonOnly`): one value for both
  trainings, no per-profile copy (decided with the user). Pile-up, Memory chain
  and QSO bot read the same keys but no longer have a control of their own.
- **Fix found on the way:** Listen (`adaptive_copy_body.dart`) never passed the
  call sign options to `getNextContent`, so the global settings had no effect
  there (native defaults: unlimited, all regions, not "common only"). It reads
  them when a block starts now.

## Send: proposals on the start view too (2026-10-16, #107)
Weak characters and mix-up pairs now also show on Send's start view (Random,
Koch or all characters), as in Listen. They are computed in the build from the stats
already in memory (`_startWeakChars`, `_startMixups`, same rules and thresholds
as the result page); START boosts the first block with what stays ticked
(`_startFromIdle` → `_chosenBoost`). The boost still lasts exactly one block
(Send's weight ×2 is per block); the next block comes from the result page as
before. The ticks (`_excludedBoost`, `_excludedMixups`) are shared by both
views and cleared after each block.

Look (user, 2026-10-17): Send's proposal cards look like Listen's — amber chips
(not red), separate cards at scale 1.2, and in Koch the "On the way to" card
(progress bar, repetitions owed, weak characters as accuracy chips), on the
start view and the result page. Shared widgets in `widgets/unlock_outlook_card.dart`
(`WeakCharChips`, `WeakCharsCard`, `UnlockOutlookCard`), used by Listen and Send alike.
Also with "all characters" · Random (candidates = characters seen so far, as in
Listen); the "On the way to" card stays Koch-only.
Running view (user, 2026-10-17): Send's block view follows Listen's typing view — header with content/Koch lesson, one dot per word (green first try, amber after repeat, red failed, ring = current), "Group n / t · WPM", one status pill (attempt, listening, sending, right, wrong), the word in letter-spaced mono with a coloured line. The old stats bar and status line are gone (the dots carry the result; the result page has the numbers).
Result page (user, 2026-10-17): Send's block summary follows Listen's — percentage, "x of y correct", trend, proposal cards, suggestions, tempo card, buttons. The breakdown (right/after repeat/wrong), the mix-up line of the block and the word list with the first attempts are gone; the mix-ups still go to the statistics and the character detail.

## Start views: compact row + sheet when space is tight (2026-10-16, #109)
The weak-character and mix-up cards of Listen's and Send's start views stay
inline while they fit; otherwise one row ("Practice focus: E 5 Q · 2 mix-ups")
opens a scrollable bottom sheet with the same tappable chips (`boost_summary.dart`).
"Fits" is measured, not guessed: `FitOrCompact` (moved from the Listen views to
`widgets/fit_or_compact.dart`) lays the full variant out offstage and compares
its height with the space available, so font scale and orientation are covered.
The ticks are the same state as before (`_excludedBoostChars`, `_excludedBoost`,
`_excludedMixups`); the sheet only rebuilds itself after a toggle. Result pages
scroll anyway and are unchanged. Considered and rejected: a collapsible card
(opens into the same lack of space) and a card with its own scroll area
(scroll within scroll).
Both now measure the tempo block below the cards too (`FitOrCompact(below: …)`), so the cards go compact as soon as cards + tempo block would not fit; in the sheet the Send cards are the same weak-character/mix-up cards (the "On the way to" card is not part of the compact variant).

## 2026-10-13: Spaced goal credits a share per session (replaces #33 rule)
The old rule (a session counts from 5 min, 15 min after the previous counted
one; ring = lesser of time and sessions) punished spreading: 15 x 1 min gave
0 %, and time in too-close sessions was wasted for the session count.
- **New rule:** with `goal.sessions` = n, practice is grouped into slots
  (`spreadSlots`: a session starting less than `kSessionPause` = 15 min after
  the end of the previous one joins its slot). Each slot credits at most
  goal / n (`spreadCredit`); the sum, capped at the goal, is the day's credit.
  Day met = credit >= goal. Ring, streak, week dots and reminder all use it
  (`GoalStatus.creditSeconds`); n = 0 keeps the plain total.
- **Card:** ring shows credited minutes; `nextIn` is set only while the current
  slot has reached its share and the 15 min pause is running.
- **Unchanged:** `countedSessions` and the "Spread out" achievement (3 sessions
  of >= 5 min, independent of the setting).
- Past days without session entries still count by time alone.

## Group length from 1 (2026-10-17)
The random-group length slider now starts at 1 (was 2), so single characters can be drilled on their own (1–1), also mixed into longer groups (e.g. 1–3). Changed in the settings sheet, `CwGenerator.randomCharGroup` and Send's adaptive draw (`_pickAdaptiveGroup`); stored values stay valid. The firmware has no such range at all (app extension, see "min–max range sliders").

## Listen and Send draw the same way (2026-10-17, user decision)
Send's Koch · Random used a Dart-side weighted draw from the per-character weights (1..20, firmware "Adaptive Random"), Listen the native one (firmware last-third rule plus the redraw boost for the ticked weak characters). The two felt different (with "esn" Send gave one character > 90 %). Wanted: the same mechanism in both, with separate parameters. Send now asks `CwGenerator.getNextContent` like every other content, so the draw and the boost (`_applyPromptConfig` pushes practice set + boost level) are those of Listen; `_pickAdaptiveChar/_pickAdaptiveGroup` are gone. The per-character weights are still recorded in the statistics but no longer drive any draw. A mistake now acts via the stats and the ticked weak characters in the next block, not within the block. The minimum-share idea (branch `claude/geben-draw-floor`) is obsolete.

## External key: symbol on many screens, sound on the start views (2026-10-18, #116)
- **Result page (Send):** `setPaddleChoice(true)` — the mechanism Listen uses for repeat/next — routes the learned dit/dah keys to Dart as `paddle` events instead of the keyer: dah = Next block, dit = Finish (`_nextBlock`/`_finishBlock`, shared with the buttons). Not gated on "detected" (the press itself marks the adapter; touch paddles never reach `dispatchKeyEvent`). With a key detected the two buttons carry "." (Finish) and "-" (Next block).
- **`KeyerStatusButton`** (`widgets/keyer_status_button.dart`) sits in the app bar of the screens that already show the interference symbol, plus Send, Listen, Keyer, Invaders and Radio Cave: dim without, accent with `KeyAdapterState.detected`; tap opens Settings at the keyer section. `sound: true` screens (no own keying: Listen, Head copy, Mini QSO, Q groups, chart, tree, own-text player, Send's idle/start view) run `KeyerTry` while shown: the general Send settings (profile wpm capped by the answer speed, pitch with tone shift, mode, Curtis-B, ACS, softness) are pushed and the keyer started, so dit/dah sound (rule 2). It is stopped while another route covers the screen (`secondaryAnimation`) and while a block runs (`sound` false). `sound: false` screens (QSO bot, Pile-up, WiFi TRX, Keyer, Invaders, Radio Cave, Memory chain, Maze, Morsel, Adventure, Char practice) key on their own and only get the symbol.
- The earlier discreet note "External key detected" on Send's start view is gone; the symbol replaces it.
- Not done: Morse tree navigation by key (issue #117, later).
Send's running view, step two (user, 2026-10-18): "Get ready" alone, large and amber, like Listen (the dots are hidden then). While the prompt plays the line below the word shows the Listen symbol with "playing …"; while the answer is keyed it shows a small straight key (`StraightKeyIcon`) with "Sending …". The pill above the word is only for attempt / right / wrong.

## Key adapter: no notice in place of the hidden touch keys (2026-10-18)
The line "Key detected – touch keys hidden. Tap for the setting." (#95) is gone: with the keyer symbol in the app bar (#116) it only nagged. The touch keys still hide with the setting on and an adapter detected; the Bluetooth warning stays. `KeyAdapterState.dismissed` and the string are removed.

## Settings: adapter id and active/inactive state (2026-10-18)
`MainActivity.deviceInfo()` stores "name (vid:pid)" at learn time (`paddle_adapter_info`) and `getPaddleChars` returns it with `connected`. The USB CW adapter card shows it in a row with the straight-key symbol: accent = plugged in (`KeyAdapterState.detected`), faint = known but not plugged in. Replaces the text "learned, not connected".

## Release 1.8.0-beta1 (2026-10-18)
Minor bump instead of 1.7.1: the Listen/Send unification, external-key work and mix-up practice are features. 1.7.1 (maintenance) is folded in; notes in `docs/release-notes-v1.8.0.md`.

## Morse tree: walk it with the external key (#117, 2026-10-18)
The tree keeps the keyer running (app bar key button, at the screen's own speed, so holding a paddle repeats and the tempo control applies) and steers by the keyer's symbol stream (`cw_symbols`): `·` goes left, `—` right, a step with no branch restarts at the root. The keyer's character gap (1.5 s fallback timer) ends the walk (the node stays lit, no replay: the sidetone already sounded it). Not `setPaddleChoice` (single events only, no repeat, no sound). Never open a second `receiveBroadcastStream` on `cw_gen_events`: it replaces the first listener and killed the tap highlighting.

## Koch sequences: the prosign tail (#72, 2026-10-18)
M32, LCWO, CW Academy and LICW now come from the firmware strings (`MorsePreferences.h`), tokenised by `_kochTokens` in `cw_content.dart`: 45 plain characters plus 6 prosigns, 51 lesson steps. The firmware marks the prosigns with upper-case letters (S=AS, A=KA, N=KN, K=SK, E=VE, B=BK, as in `m32_v6.ino`) and places them mid-sequence (M32: `-= SK + AS KN KA VE BK @ :`), not only at the end. A lesson step is a token, so a prosign is a two-letter entry (`KA`, rule 3). Toward the native generator it is bracketed: `setKochChars` wraps multi-letter tokens as `<KA>` (the form `randomCharsAlphabet` uses), so a random group plays it as one prosign; `kochPlayText()` does the same for tap/long-press playback and the unlock preview. Words/abbreviations never contain prosigns (`kochQualifies` compares single characters). The games (Morsel, Memory chain, Maze, Invaders) drop them: one glyph per box. The LICW carousel rotates over the string including markers, like `setupLICWkochChars()`, so the 44-character window holds SK and BK; the app still appends `-@:`. Custom Chars and the Practice Set take prosigns typed as `<KA>` (`parseCharTokens`/`joinCharTokens`; a bare `KA` stays two letters; a half-typed `<KA` drops the stray `<`); `setPracticeChars` brackets them for the native side like `setKochChars`. Saved lesson numbers above 40 point one or a few steps further along than before (the tail grew in the middle); harmless.

Listen (typing and block flow, #72): a prosign in a random group now sounds as the prosign (`_playOf` maps the shown text to the bracketed text sent to `playOne`); before, it was sent as the plain letters. In the typing flow a prosign is ONE private-use glyph in the group string (`prosignsToGlyphs`/`glyphsToPlayText`/`glyphToken`/`keyGlyph` in `cw_content.dart`), so alignment, grading, cursor, backspace, the wrong-position frame and the mistake lesson treat it as one unit; it is displayed as `<ka>`, recorded in the statistics as its token, and mix-up pairs involving it are not recorded. The prosign key is required (K+A is wrong). `morsePattern` maps glyphs to the prosign pattern.

## Own texts in the background: foreground service + MediaSession (#21, #22, 2026-10-20)
Scope: **only the own-texts player**; no other training mode touches it (user decision). `OwnTextPlaybackService` (Kotlin, `foregroundServiceType=mediaPlayback`) holds a media notification, a framework `MediaSession` (lock screen, headset buttons), audio focus and a partial wake lock (4 h cap) while a text plays. No new library: `android.media.session.MediaSession` and `Notification.MediaStyle` come with Android, so no licence entry is needed (rule 11). The service plays nothing: the sound stays in the shared `CwGenerator` (rule 2), the Dart player drives it and pushes its state (`OwnTextPlayback.update`, set in the `_playing` setter) to the service; buttons come back over an EventChannel as `play/pause/next/prev`. Previous/next = sentence (`_sentenceBack`/`_sentenceForward`, user decision). Paused: the notification stays (detached) so the lock-screen play button works; leaving the player (`dispose`) or destroying the activity stops the service (`START_NOT_STICKY`). Audio focus loss, a call and `ACTION_AUDIO_BECOMING_NOISY` pause (no auto-resume). The notification permission is asked once (`own.notifAsked`) via the existing reminder channel; denied: playback still runs, only the controls are missing. Tested by hand only (display off, headset), no automated test.
Follow-ups (same day, after the first phone test): the media session is registered as soon as a text is open (paused state), so the headset buttons work before the first start from the screen. A start triggered by a headset/lock-screen/notification button waits 1000 ms (`_mediaLeadIn` in `_play`; a pause in between cancels it via `_playGen`), because a Bluetooth headset's own button click swallowed the first character. The app cannot switch that click off; the delay is the workaround.

## Compact top area beside the camera cut-out (2026-10-20)
Hiding the status bar alone gained nothing on phones with a camera hole: Android keeps the display-cutout inset (Pixel 9a: 58 dp), so every app bar stayed where it was. New switch `CompactTop` (Settings → Appearance, only shown while the status bar is hidden, off by default): `_CompactTopScope` in `main.dart` removes the top padding from `MediaQuery` and slims the app bars (toolbar 44 dp, icons 20, title 17/18 sp via `appBarTitle`/home title). So the title bar sits in the strip beside the camera, title left, buttons right; nothing is centred behind the hole. `values-v28`/`values-night-v28` set `windowLayoutInDisplayCutoutMode=shortEdges` so API 28-34 draw into the cut-out too (Android 15+ does by default). Cut-outs wider than 20 % of the screen width (notch, from `MediaQuery.displayFeatures`) keep the normal layout, since title/buttons could end behind it. Landscape: the cut-out sits at the side, the existing `SafeArea` left/right still covers it. Tested on the Pixel 9a (centre hole) only; other cut-out shapes untested.
Follow-up (same day, phone test): titles ran into the camera hole (Morse Invaders, CW decoder, own texts, text adventure; Zork with 6 icons). `appBarTitle` in compact mode now (1) ignores the system font size, (2) measures its left edge after the first frame and caps its width at the cut-out's left edge (`MediaQuery.displayFeatures`), shrinking from 17 to 13 sp, then ellipsizing, (3) takes an optional short title (`compact:`: Invaders, Decoder, Texte/Texts, Adventure, Lernen/Learning, Pileup, Prüfung/Exam). Compact app bars also use `leadingWidth` 44 and `titleSpacing` 8 (title starts ~20 dp further left). Zork lost the speed icon in the app bar (always, not only compact): tempo & spacing stay reachable from the bar at the bottom.
Follow-up 2 (other phones, same day): `CompactTop.evaluate` (theme_controller.dart) decides per phone from `MediaQuery.displayFeatures` (dp): all top cut-outs must be at most 20 % of the width wide and inside the central half (corner holes, wide notches and double cut-outs keep the normal layout) and at least four 34 dp buttons must fit right of the cut-out. The result reaches the screens through `CompactTop.of(context)` (`CompactTopArea` in main.dart), not through a static flag, so titles, the home title and the key button follow the real decision. Rounded display corner: fixed 10 dp at the right edge (`actionsPadding`) and 12 dp left of the home title (no back arrow there); Flutter does not know the corner radius. Screens with more than four buttons use `CompactTop.of(context).fits(n)`: Zork moves help and map into its menu when five do not fit; Send shows Stop as a symbol only. Tested on the Pixel 9a with the developer cut-out emulation (`cmd overlay enable com.android.internal.display.cutout.emulation.{corner,double,hole,tall}`: corner, double, tall = normal layout, hole = compact) and by widget tests (`compact_top_test.dart`, Zork at 412/360 dp). Narrow-phone rendering is covered by tests only: `wm density` on the phone did not change the app's layout.

## Statistics character list and mix-up chip look (2026-10-20)
The progress view's character labels use `charTypeColor` like the listening screens (letters, digits, other), so O and 0 differ. Mix-up chips (`MixupBoostChips`) take the small chip style (`small: true`) exactly when the unlock card hosts the weak-character chips, so both rows look alike; chips and labels in that card are centred like the mix-up card. The mix-up pairs do not enter the unlock decision (`shouldUnlockNextChar`: attempts and accuracy only), so they are not shown in the unlock card.

## Store and landing-page shots for 1.8.0: Dark theme, themes fan (2026-10-21)
Raw store shots and all landing-page images retaken on the test phone (beta 1.8.0, Dark theme to match the page's teal; DE+EN) with `store/capture/` (no serial in tracked files; env `DEVICE`). A made-up practice day fills the goal ring; the phone's own prefs are restored afterwards. New: a fan of the home screen in all seven themes (`store/make_graphics.py`: `shot_*_7_themes.png` for Play, `site/img/*_themes.webp` for the page). Play allows 8 phone shots, so the Send shot left the set. The landing page got a "Seven themes" section and a "small things that help" card grid (prosigns, mix-ups, background playback, key everywhere, compact layouts, undo); its sections alternate plain/alt in that order.

## App language default follows the phone (2026-10-21)
`Strings.load` used German whenever no `uiLang` was saved, so an English-speaking tester saw German on first start. Now `Strings.defaultFor(deviceLanguageCode)`: German on a German-language phone, English on every other; the result is not saved, only an explicit choice in Settings is. Effect for existing installs: someone with a non-German phone who never touched the setting sees English after the update. Test: `test/default_language_test.dart`.

## Confirmation tone: a choice of four (#136, 2026-10-23)
Request (OE1IAH): the right/wrong sound should differ clearly from the Morse characters. The firmware tone (two sine notes at 330–587 Hz) shares timbre and range with the sidetone (300–900 Hz), and no single pitch shift fixes that: the sidetone is adjustable, and an octave up was too shrill, a tritone dissonant. Instead of one replacement the user gets a choice, the firmware tone staying the default (fidelity to the firmware, rule 1): `ConfirmTone` in `lib/util/confirm_tone.dart`, pref `confirmToneStyle` (0 off, 1 Classic, 2 Marimba, 3 Gentle, the numbers `CwTonePlugin.STYLE_*` expects). Before, the pref was the bool `confirmTone`: with no `confirmToneStyle` saved, false becomes Off and true Classic, so nobody's setting changes. UI: a `SegmentRow` (2 per row, `perRow`) in the General card of the Settings screen (one central place; first in the Echo Trainer's ⚙ sheet, moved because Hören typing has the same tone but no such row), labels Klassisch/Marimba/Sanft/Kein Ton (Classic/Marimba/Gentle/No tone); picking one plays "right", then "wrong" after 1 s (`ConfirmTone.preview`, cancelled when the screen closes); tapping the chosen one again replays it (`onTapActive`).

Marimba and Gentle were chosen by ear from about 15 rounds of synthesised samples (the user's constraints: soft, not shrill, not scratchy, pleasant when heard very often, clearly unlike the sidetone). What carries the difference is the sound shape, not the pitch, so it holds at any sidetone setting: Morse is a steady gated sine; these decay and have a soft attack. **Marimba**: right = E4 330 → G#4 415 Hz (110 + 260 ms, marimba partials), wrong = E4 → C4 262 Hz (120 + 300 ms, flute-like, slow attack). **Gentle**: ONE note, right G#4 415 Hz (380 ms), wrong C4 262 Hz (420 ms); vibrato 5.5 Hz ±18 cent, tremolo depth 0.2, a very short Schroeder room (RT60 0.12 s, 25 % wet). Rejected on the way: bright or high right-tones (nagging when repeated), harmonic-rich pulses and a long reverb (the tail of the first note must not be cut off by the second, and over ~0.5 s it is too long), pitch shifts relative to the sidetone.

Technique: the two sounds are four WAV files (`res/raw/confirm_{marimba,sanft}_{ok,err}.wav`, ~180 KB, mono 16 bit 44.1 kHz) made by `tools/make_confirm_tones.py` from sine waves (Python standard library only, reproducible, no sample or recording: licence-clean under the app's GPL-3.0-or-later, rule 11; named on the licence page, in the README and in the manual's Info). They live in `res/raw`, not in Flutter's `assets/`; `license_compat_test.dart` checks that folder separately (#231). `CwTonePlugin` plays them with a `SoundPool`, its own voice beside the AAudio sidetone stream: no pitch/state is touched, so nothing needs re-syncing per screen (rule 2). Level: baked in, 3.5 dB (Marimba) and 4.4 dB (Gentle) under the Morse peak, played at the sidetone volume (`volume`, follows `setVolume`). Classic still goes through the sidetone engine (`playClassicConfirmTone`: pitch, clean mode, restore). The call is `playConfirmTone({ok, style})`; a bare bool (old form) means Classic. The four callers (Echo Trainer, Hören typing flow and Geben in `adaptive_copy_body.dart`, character practice) read the choice on entry and call `ConfirmTone.play`.

## Spelling-alphabet voice samples for the audio trainer (#139, 2026-10-23)
The audio trainer (think the characters, then hear the phonetic words) needs spoken samples for a-z and 0-9 (English only for now). No usable recording existed: the DokuWiki captcha samples are CC Sampling Plus 1.0 (not free), the Wikimedia Commons NATO files are CC BY-SA 3.0 (not one-way compatible with GPL-3.0; only 4.0 is) and single long readings. Android's own text-to-speech was rejected: the voice differs per phone and may not be installed offline. So the samples are synthesised once, offline, with Piper (`tools/make_voice_samples.py`) and shipped as Ogg/Opus in `res/raw` (mono, 24 kHz, 24 kbit/s, trimmed, loudness-normalised, about 230 KB per voice).
Licence check (rule 11): only Piper voices whose model card says public domain *and* that are not fine-tuned from the `lessac` voice (unclear licence) qualify. Rejected: ryan, hfc_* (CC BY-NC-SA); joe, amy, mike, libritts_r (fine-tuned from lessac). Chosen by ear: **kristin** (LibriVox, public domain, trained from scratch) and **bryce** (author's own recordings, public domain; its base voice is unreleased, accepted because the card states public domain). Piper itself is GPL-3.0 and only a build tool, not shipped.
Wording: some words are respelled because Piper read the plain spelling wrongly (Oscar "Oss-kah", Papa "Pa-pa", Whiskey "Wiss-key"); Romeo and Sierra sound garbled at the model's default noise, so they are synthesised with `noise_scale`/`noise_w_scale` 0.3, and the wording that works differs per voice (`VOICE_TEXT`). All chosen by ear. Digits are spoken plainly (Zero ... Nine). Symbols and prosigns have no samples yet.

Screen and playback (#139, same day): the Audio trainer sits under Free modes next to Own texts (`AudioTrainerScreen`). Settings live in the profile kind `audio` (`TrainingProfile.audio`, extra fields `atBlocks/atThink/atRest/atVoice`), seeded from the Hören profile on first use, so character set, Koch level, spacing and word options reuse `CharsetHeader` and the training settings sheet. The screen pushes wpm, spacing, Koch chars, practice set, boost and tone to the shared engine on entry and on change (rule 2; `audio_trainer` is in `engine_config_test`). Morse goes through the native `playOne` (completion = the generator's `done` event); content through `getNextContent` (groups reduced to letters and digits; others are drawn again). Samples play through `VoiceSamples` (own SoundPool, speech usage, sidetone volume); the channel call returns when the sample has ended (duration read once per voice with `MediaMetadataRetriever`), `stopVoice` answers it at once. `res/raw/keep.xml` stops the resource shrinker from dropping the `voice_*` files, which are looked up by name. The display stays on (`KeepScreenOn`); playback with the screen off and headset buttons are #140.

Flow change (#139, same day, user request): the solution follows after **every group**, not after a block of groups. The engine cycles per group (Morse, think pause, voices, pause), there is no "groups per block" setting any more (`atBlocks` removed), and the pause after the solution is "pause between groups" (`atRest`). `AudioTrainerState` carries the current group and the spoken character only.

Settings kept apart from Hören (#139, same day, user request): the Koch sequence (global prefs `kochSeq`, `customKochChars`, `licwCarouselStart`) has its own copy for the audio trainer (`audio.kochSeq`, ...), seeded from the global ones on first use. The training settings sheet takes the prefix from the profile (`_kk` in `training_settings_sheet.dart`), so the sheet opened from the audio trainer edits only the audio copy. Word language, word and abbreviation length are on the screen as in Hören (the Words chip count follows them) and stored in the `audio` profile. Interference: `InterferenceButton` in the app bar; the ambient noise is requested while the engine runs and released on stop/dispose (global interference settings stay shared by design). Shared on purpose: pitch, tone softness, display case, interference profile.

Page layout and gear sheet (#139, same day, user request): the page follows the other trainings (character set header, note, intro, status, tempo, Start). Everything else moved into the usual gear sheet (`Icons.settings`): Koch sequence, group/word/abbreviation length, word language, groups per block and a new `TrainingSection.audioFlow` (think pause, pause between groups, voice; profile fields `atThink/atRest/atVoice`). The sheet's `content` section is left out because the page header already is that choice. Call sign options are not offered: the audio trainer does not pass them to the generator.
Groups per block (#139, same day): the usual `maxWords` slider (profile `audio`, 1-50, stored 0 = 10) now works. `AudioTrainerConfig.maxGroups` ends the run after that many groups (no pause after the last one), the state gets `finished` and the screen shows "Block finished" until the next start; Start begins the next block. Before, the slider was in the sheet but ignored and the trainer ran until stopped.

Voice volume (#139, same day, user request): own slider `atVolume` (profile `audio`, 10-100 %, default 70) in the audio flow section; the screen pushes it as `setVoiceVolume` (0..1) on entry and after the sheet closes. `VoiceSamples.volume` is now independent of the sidetone volume (before it followed `CwTonePlugin.volume`). SoundPool cannot amplify above 1.0, so the samples were re-rendered louder (`loudnorm` I=-14, TP=-1.5 instead of -18/-2; peaks about -2 dBFS) to leave headroom for the slider; 70 % is about as loud as the old default. The sheet's slider is heard once the sheet is closed (no live preview).

Undo and endless (#139, same day, user request): the think-pause, group-pause and voice-volume sliders use the usual undo snackbar (`showUndo` left on). The groups-per-block slider has one extra step at the right end for the audio trainer only: stored `maxWords` 51 = endless (`_blockMax` in the sheet); the screen maps it to `maxGroups` 0, which the engine already treats as "until stopped", and shows "Groups: n" without "of N". Hören keeps its 1-50 slider and the stored value 0 = 10 (shared encoding, unchanged).

Audio trainer in the background (#140): reuses the own-texts foreground service (`OwnTextPlaybackService`, MediaSession, audio focus, wake lock, noisy-receiver) instead of a second service; the Dart wrapper `OwnTextPlayback.update` now takes `labelPrefix` (`ot_bg` / `at_bg` strings) and `channelId` (own notification channel per screen). Only one of the two screens runs at a time. The engine sees the buttons as `play` -> `resume`, `pause` -> `pause` (also audio focus loss, calls, unplugging), `next` -> `skipGroup`, `prev` -> `repeatGroup`. The last two cut the running group at once (`_Jumped`, raced in `_guard` like stop; sounds stopped natively) and go on with a new group or the same one; the block counter does not count a skipped group. The screen reports `playing = !paused` to the service on every engine state change and stops the service when the run ends or the screen is left. Headset play before the first start does nothing (the service only exists during a run).

## Audio trainer: running view like Hören (2026-10-24)
While the trainer runs, the setup area (character set, note, intro, tempo box)
is gone and the screen shows Hören's running view (header, phase, progress
dots, group count, WPM, Pause/Stop). The solution has a reserved 44 px slot, so
nothing moves when it appears (before, the status card grew and pushed the
tempo box down and up again). Back while running stops and returns to the
start view (`PopScope canPop: !running`), as in Hören; the settings icon is
hidden while running.

## Audio trainer: spoken symbols (2026-10-25, branch `feature/audio-trainer-symbols`)
Nine more samples per voice: `.` Period, `,` "Kom-uh", `:` Colon, `-` Dash, `/` Slash, `=` Equals, `?` Question mark, `@` At sign, `+` Plus (`SYMBOLS` in `tools/make_voice_samples.py`; run it with the extra argument `symbols` to write only these, so the accepted letter samples are not re-rolled: Piper's output varies from run to run). Same models and licence check as the letters (kristin, bryce; public domain), so the licence page needs no change. File names carry a key instead of the character (`voice_kristin_question.ogg`); `audioTrainerSymbols` (Dart) and `KEYS` (`VoiceSamples.kt`) hold the same map. Wording was picked by ear and by a speech-recogniser check: "Period" is clear with both voices in the final takes; plain "Comma" and "At" were misheard or too short, hence "Kom-uh" and "At sign". `audioTrainerGroup` now keeps these nine; prosigns and all other characters (`( ) & " ' ! $ ;` ...) are still dropped. `audio_trainer_engine_test.dart` checks that every speakable character has a file for each voice.

## Audio trainer: spoken prosigns (2026-10-25, branch `feature/audio-trainer-prosigns`)
Prosigns (AS, KA, KN, SK, VE, BK) stay in the group (they were dropped before) and are spoken by their meaning, taken from the manual's prosign table: "Stand by", "Start of message", "Go ahead, named station only", "End of contact", "Understood", "Break" (AS says "Stand by" instead of the table's "Wait", the user's wording). What comes before the meaning is a setting (`atProsign`, profile `audio`, gear sheet → audio flow → "Before a prosign"; `ProsignIntro`: 0 the spoken words "Pro sign", 1 bell, 2 harp, 3 gong, 4 off, default 0). The meaning is always played; the on-screen solution always shows the prosign in brackets (`<AS>`). The tones were picked by ear from four candidates (bell, wood, harp, gong; wood dropped). They are the project's own work, sine waves from `tools/make_prosign_tones.py` (stdlib only, GPL-3.0-or-later like the confirmation tones; named on the licence page, README, manual Info), stored as `res/raw/prosign_tone_{bell,harp,gong}.wav`, voice-independent, played by the same `VoiceSamples` SoundPool at the voice volume. The voice clips (`prosign_word` = "Pro sign." and the six meanings, per voice) come from `tools/make_voice_samples.py ... prosigns`; the phrase is a separate clip so the word, a tone or nothing can precede the meaning.
Technique: groups are now lists of tokens (`audioTrainerTokens`: a prosign is one `<AS>` unit; `solutionChar` indexes tokens). The engine plays the introduction token (`<PROSIGN>`, `<BELL>`, `<HARP>`, `<GONG>`), waits `prosignGap` (250 ms) and then plays the meaning. Dart maps tokens to sample keys (`voiceSampleKey`: `a`, `question`, `prosign_as`, `prosign_word`, `tone_bell`); `VoiceSamples.kt` is key-based (it was character-based) and loads 36 + 9 + 7 + 3 samples; `res/raw/keep.xml` also keeps `prosign_*`. Other bracketed tokens (`<AR>` ...) are still dropped, as are umlauts and CH.

## Launcher shortcuts (#151, 2026-10-25, branch `feature/app-shortcuts`)
Long-press on the app icon offers the shortcuts the user picked under Settings → Appearance → App shortcuts (`lib/ui/shortcuts_screen.dart`): on/off switch and drag order over eight (Hören, Geben, Audio trainer, CW Keyer, CW Decoder, Own texts, Games, Character chart); default on: the first four, because Launcher3/Pixel cuts the menu after four (seen on the test phone: the decoder, fifth, was missing). Stored as `appShortcutOrder` (all ids) and `appShortcutOff`; ids unknown to a later version are dropped, new ones appended (off unless on by default). Enabled entries past the fourth are marked "most launchers won't show this"; no hard cap, since some launchers show five. They are **dynamic** shortcuts published from Dart (`lib/util/app_shortcuts.dart` → channel `shortcuts` → `AppShortcuts.kt`), not static `shortcuts.xml`, because static labels follow the system locale while the app has its own language setting; they are republished on every start and on `Strings.lang` changes, and `updateShortcuts` renames ones already pinned to the home screen. Icons are the Material icons of the matching app cards, drawn by Dart into a 288 px adaptive-icon PNG (navy `#1C2540`, accent `#3ECAA8`), so no new image assets and no new licence (the icon font already ships with Flutter). A tapped shortcut starts MainActivity with extra `at.oe1cko.nextcwtrainer.SHORTCUT` = id (`hear`, `send`, `audio`, `keyer`, `decoder`; ids must stay stable for pinned shortcuts); Dart pops back to Home and opens the screen through `HomeScreen.open`, so Home's cards refresh afterwards and a running training is closed first, as with shared text (#24). Screens push their own engine config on entry as always, so nothing extra is needed for rule 2.

## Audio trainer: tempo and spacing in the media controls (#152, 2026-10-25, branch `feature/audio-trainer-lockscreen-controls`)
For the audio trainer, previous/next (repeat/skip group) are gone from the media controls; instead there are four custom actions, Tempo −/+ (1 WPM, `TrainingProfile.clampWpm`) and character spacing −/+ (1 dit, `stepCharSpacing`, shared with the screen's −/+ row, so the word gap is raised with it). Reason: from Android 13 the system media controls have five slots (play/pause, prev, next, two custom); without prev/next all four custom actions fit. `OwnTextPlayback.update(tune: true, subtitle: …)` switches the service (`OwnTextPlaybackService`) into this mode: `PlaybackState` without SKIP actions plus `CustomAction`s (`tempo_down`, `tempo_up`, `gap_down`, `gap_up`, the strings are also the commands to Dart), and the notification's own buttons in the same order for older Android (compact view: tempo − / play / tempo +). The current values ("20 WPM · char spacing 3") go into the metadata artist / notification text, because the buttons only show icons. Changes go through the screen's `_changed`, so they are saved to profile `audio` and pushed to the generator for the next group. Side effect: headset next/prev do nothing in the audio trainer (the session no longer advertises them). Own texts keep prev/next. Icons (`res/drawable/ic_media_{tempo,gap}_{down,up}.xml`: minus/plus, arrows towards/away from a bar) are drawn for this project.

## Prosign character set (#156, 2026-10-25, branch `feature/prosign-charset`)
`CharSet.prosigns` is a top-level character set between All characters and Practice set. The enum value is **appended** (index 3) because `charset` is persisted by index; the shown order is `charSetOrder` (koch, all, prosigns, practice). Engine: it runs through the native practice-set mode (4, random only); the screens push `effectivePracticeChars(set, saved, keyed:)` instead of the saved Practice set (`setPracticeChars` sites in Hören, adaptive copy, Geben, audio trainer). The ten prosigns live in `kProsignTokens`/`kProsignCodes` (`cw_content.dart`): AS KA KN SK VE BK AR BT HH SOS, glyphs U+E000..E009 for the typing flow, `<..>` input for Custom/Practice. AR and BT are the existing signals of `+` and `=` (the decoder reports those), HH is the decoder's `<err>`. Geben (keyed) omits HH (eight dits erase the answer) and SOS (no keyer code); the Echo target maps `<AR>`/`<BT>` to `+`/`=` before comparing. SOS was added to the native morse table only, not to the keyer/firmware-tree decoder (`cw_audio_decoder_test` keeps both in step). Keyboard: ten prosign keys in a row of their own; with a punctuation row too the keys are 44 dp high. Chart: all ten tiles; Morse tree (five levels): a prosign row below it, tapping plays and shows the code (the path lights as far as the tree goes). Audio trainer: all ten are tokens, each with a spoken meaning (`VoiceSamples.kt` KEYS, texts in `tools/make_voice_samples.py`). The clips for AR "End of message", BT "New paragraph", HH "Error", SOS "Distress call" were made with the same tool and the same Kristin/Bryce Piper models as the others (licence reasoning unchanged), approved by ear 2026-10-25.
## Koch sequences: LCWO, CW Academy and LICW follow the original courses (2026-10-25, branch `fix/koch-sequences-original`)
Supersedes the "prosign tail" for those three (#72 above; M32 is unchanged, it is the firmware's order incl. its tail). The firmware appends its own tail (`- SK + AS KN VE BK @ :` and similar) to every sequence; none of the three courses teaches it. Now: LCWO = 41 steps, ends at `x` (letters, digits, `. , ? = /`, no prosigns); CW Academy = 44 steps, ends `x z BK SK .` (CWops Beginner curriculum 4.8, sessions 1-10; `+` = AR, `=` = BT); LICW = the 44 characters of BC1 + BC2 (LICW Student and Instructor Guide 7.5, Figures 3/5: REA TIN PSG LCD HOF UWB, KMY 59, QXV 73? AR SK BT 16. ZJ/ 2 8 BK 40), the carousel no longer appends `-@:`. The firmware order within the course part matches the official order. LCWO's order was confirmed against a screenshot of the lcwo.net course page (40 lessons, 41 characters, lesson 1 is K M): identical to the firmware's. Saved Koch levels above the new length are clamped by the existing `clamp(2, sequence.length)` calls. Sources: cwops.org Beginner curriculum, morsecode.ninja/licw, LICW guide.

## Q-groups: tempo only, no spacing settings (2026-10-25)
One group is played per question, so the word gap never occurs, and a group is learned as one "melody", not character by character. The Q-groups start view therefore has only the tempo slider (plain WPM, no "eff."); the engine gets fixed normal spacing (3/7 dits). The old `qg.interCharSpace`/`qg.interWordSpace` prefs are no longer read. `TempoSpacingSection(showSpacing: false)`.

## Training goals (2026-10-29, branch `feature/training-goals`)
Concept with Sia (PDF of 2026-10-28, then their review): per training (Hören / Geben, `goals.<kind>.*`) the user sets a target per **lever** and the order; `lib/content/training_goals.dart`. Levers: new characters (Koch only, target 0 = all), character spacing (not with a straight key), word spacing (Hören only; skipped when typing; never below the char gap), group length (character groups only; one fixed length, a step sets min and max to n+1), speed, give speed (Geben only, only with an own cap below the listening speed, not with a straight key). Rules:
- **No goal, no proposal**, per lever and overall. Nothing is applied without "Apply" (the old checkbox rows, ticked by default, are gone).
- **Strictly one after the other**: the active goal is the first one in the order that is set, applies now and is not reached; a lever that does nothing at the moment is skipped, not blocking. No further options, to keep it simple for users.
- **One source of truth**: the values stay the training's normal settings; goals store only target, start value (for the statistics) and order. Apply = the same setting as −/+; a value set by hand at or past the goal counts as reached, turned back reopens it. Never a proposal past the goal; no "raise your goal?" prompt.
- **Readiness = fixed window instead of the block EMA**: the last 100 graded characters (Hören) / 20 first-try words (Geben) since the last change. Any change of the difficulty (`GoalValues.signature`: lesson, spacing, group length, speed, give cap, typing, straight key) restarts the window; an accepted step empties it. Rate ≥ high threshold → one step to the active goal; < low → undo the last applied step if its value is still in place (never for new characters, never an undo of an undo). Independent of block size (the EMA weighed a 1-group block like a 50-group one) and explainable on the card ("Last 100 characters: 93 % right"). The EMA smoothing slider (`adaptiveEmaAlphaPct`) and `adaptiveBlockEma`/`echoBlockEma` are no longer used; the existing low/high threshold slider applies to all goals.
- **New characters** keep the existing per-character unlock rule (attempts ≥ occurrences for unlock, accuracy ≥ high), but only while that goal is active. The old hardcoded rules (no tighten/speed-up while Koch is open, nothing else in an unlock block, speed only once spacing is at 3/7, widening capped at the session start) are dropped; the order replaces them.
- **"On the way to" card follows the active goal** (Hören and Geben; user feedback 2026-10-29). New characters: the unlock card as before (hosts the weak-character chips). Any other active lever: `GoalProgressCard` ("On the way to: Character spacing 3 dits") with a bar start → now → goal and a second bar for the readiness window (`GoalStore.windowFor(signature)`; "x of 100 collected", then "Last 100: 84 % right · needed: 90 %"; compact variant = title + goal bar). No active goal = no card. Hidden while the open suggestion for that very goal is on the result page. The weak characters stay in their own card unless the unlock card hosts them. (Earlier on 2026-10-29 the card was hidden entirely for other goals; that promised nothing but left the page empty.)
- **"Not now"** pauses all proposals of that training for 15 minutes (`goals.<kind>.snooze`).
- No award for reached goals for now.
- **Migration** (`goalsVersion`): users with earlier practice data (`adaptiveBlockEma`/`echoBlockEma`/a saved profile wpm) get today's behaviour as goals: new characters (all) → char spacing 3 → word spacing 7 (Hören), no speed goal; plus a one-time "New: training goals" card on the start page. New installs get no goals and the tip "Tipp: Setz dir individuelle Trainingsziele!", gone with its ✕ or once a goal is set (`goalsHomeCard`).
- UI: the goal list (`GoalOrderEditor`, reorderable, tap sets the goal) sits **inside each training's own ⚙ sheet** (section "Training goals", only that training's goals; user feedback 2026-10-29: a link from Hören into a page with both trainings was misleading). The two-tab screen `TrainingGoalsScreen` stays only for the neutral entries (Achievements page card, start-page card). The former "Adaptive mode" section is gone: thresholds and unlock occurrences are the "When does a suggestion come?" block under the goal list, in both sheets; they are **separate per training** (user feedback 2026-10-29: hear and give differ in difficulty): Hören keeps the keys `adaptiveLow/HighThresholdPct`, `adaptiveUnlockOccurrences`, Geben has `echo.<same>` and falls back to Hören's value until set once (`goalRules()` in `training_goals.dart`). The start page cards use the same width as on the result page.
- **Readiness bar of "On the way to"** (user feedback 2026-10-30: "x of 100 characters collected" first counted only quantity and then switched to the rate, which was misleading): one meaning from the first block. Bar = `min(1, rate/high) × min(1, items/100)` over what the window holds so far (`goalReadyBar`), so many items with a poor rate never give a high bar and it is full only with a full window at or above `high` — the same condition as the suggestion. The word below it comes from `goalReady()`: under 30 items "Still at the start", then by rate "Not solid enough yet" / "Almost there" (within 5 points below `high`) / "On a good track"; amber while "not yet". The numbers (collected, rate so far, needed, missing, the rule) are in a sheet on tap. The decision rule itself (`decideGoal`, last 100 items) is unchanged.
- **Window: 100 characters in Hören and Geben** (was 20 words in Geben; a word was 5 % per error). Geben grades per character of the first try (right up to the first error of the first attempt, a word without a first try fully wrong; the same list the break reminder uses). The window signature no longer contains Papier/Tippen (on the start page the choice isn't known yet, so the start page would never find its window); the word gap stays in it. Result pages show one `GoalSuggestionCard`. Hints "goal X" in the tempo/spacing card. Statistics (Progress tab): "Your goals" (start → now → goal), "Steps" log (`goals.<kind>.log`, last 200), speed goal as the dashed line of the speed chart.


## Fist analyzer: rhythm of the straight key (#164, 2026-10-31, branch `feature/fist-analyzer`)
Optional rhythm panel in the CW Keyer for a straight key on an adapter (`lib/keyer/fist_analyzer.dart`, `lib/ui/widgets/fist_panel.dart`). Only active with keyerMode 4 **and** `KeyAdapterState.detected` **and** the pref `fistAnalyzer` (default **off**, switch in Settings → Keyer, user: not everyone wants it). With the touch key the analysis is off (screen lag); paddles make no sense.
- **Time source: `KeyEvent.eventTime`, not the polling clock.** Measured with a VBand adapter: the 1 ms polling thread (`System.currentTimeMillis`) against eventTime gives a duration error σ≈5 ms (max 36 ms, mean 3.3 ms); delivery latency median 4 ms, max 40 ms. `MainActivity.dispatchKeyEvent` hands `eventTime` to `CwKeyer.setInputs(…, eventTimeMs)`; in STRAIGHT mode a changed dit contact fires `onStraightEdge`, forwarded on the EventChannel `cw_straight_edges` as `[down(1/0), ms]`. Repeats (repeatCount > 0) carry no time. The analyzer itself is pure Dart.
- **Bounce guard 20 ms** (`FistAnalyzer.bounceMs`): the adapter produces ghost presses of 5–19 ms (a dit at 40 WPM is 30 ms). A gap under 20 ms between presses is merged, a press under 20 ms dropped.
- **Everything relative to the player's own dit** (lower cluster of a 2-means over the press lengths, all dits if hi/lo < 1.8, sliding window of 48 presses). Gaps are classified by dit ratio: < 2 element gap, < 5 letter gap, else word gap. Ideals 1 / 3 / 1 / 3 / 7. A very short letter gap (< 2 dits) therefore shows as a long element gap; accepted, explained in the manual.
- **Index** = 100·(1 − meanMiss/0.5) clamped 0–100, meanMiss = mean |log2(ratio/ideal)| over all elements; shown from 20 elements. Named "Rhythmus"/"Rhythm" (user rejected "timing index"; "exactness" didn't fit either). Tempo is a separate footer value (WPM = 1200/dit), so slow but steady keying scores 100.
- **Bars** on a ±1 octave scale, dot = median, grey zone = ±10 %, thin line = min/max of the window (peak-hold idea; no time decay). All five rows always shown (empty track and "–" without data) because rows that came and went looked misleading.
- **Hints** (`FistHints`): medians, hysteresis (on at 0.26 octaves ≈ 20 %, off below 0.18 ≈ 13 %), dwell of 4 updates for any change, minimum counts per kind, at most two (largest miss first), none for dit (it is the unit). Reason: the text must not jump on outliers.
- **Tips** use the existing lightbulb tip style: activation tip (adapter + straight, analysis off; tap → Settings, ✕ = `fistHintSeen`) and no-adapter note (analysis on, no adapter; tap → adapter manual, ✕ = `fistNoAdapterHintSeen`).
- **Pauses (1.11.1):** a gap of more than `FistAnalyzer.maxGapDits` (15) dits is a break, not keying, and stays out of the report; unbounded it counted as a word gap of hundreds of dits and cost ~28 index points per 30 s pause. The panel also restarts when the analysis is switched off or the adapter goes (stale presses would join new keying across minutes). The Keyer panel and the Geben block share one calculation (`fistReport`). The Geben block's `_fistRated` is fixed at block start.
- Not done on purpose: timeline of single elements (own issue), per-character alignment (#166), long-term statistics (#167).

## Timing index in the Geben result (#166, 2026-10-31, branch `feature/echo-timing-index`)
Card "Timing" between the trend line and the suggestions of the Geben result page (`lib/ui/widgets/echo_fist_card.dart`), tap opens a sheet with the five bars of #164 (`FistBars`), one-shot remarks and the keyed WPM. Model: `lib/keyer/echo_fist.dart` (`EchoFistBlock`), same numbers and index formula as the CW Keyer panel (`FistReport`), so both read alike.
- **Only straight key (keyerMode 4) with `KeyAdapterState.detected`.** Paddles on the adapter are timed by the keyer, nothing to rate; touch lags. Edges come from `cw_straight_edges` (eventTime, bounce guard in `FistAnalyzer`), collected for the **first attempt** of each word only (repeats are not graded either).
- **Alignment by element count.** The target gives each press its intended kind (dit/dah) and each gap its kind (inside a character / between characters / between words). Same number of presses as target elements: the word counts, even if a dah keyed like a dit made the answer wrong (timing error, "dahs too short"). Different number: real error (missing/extra element), left out of the index and counted as "skipped" (the sheet says so). No finer alignment (e.g. a swapped dit/dah of equal length) because the count is the only reliable criterion without guessing.
- **Dit unit of the block** = median of the intended dits across all included words (a single word is too noisy); dahs only if the block has no dit.
- **Shown from 20 elements** (`FistAnalyzer.minElements`) so the number means something; a short block shows no card.
- **Tempo accuracy against the set WPM is not shown:** with a straight key the Geben speed is measured from the keying itself (no set value), so the sheet shows the keyed WPM only. Revisit if a set tempo is ever used with the adapter.
- **Remarks** `FistHints.once`: the same thresholds and minimum counts as the live hints, without hysteresis/dwell (one finished set).
- Long-term statistics: #167 (next section).

## Timing history (#167, 2026-10-31, branch `feature/timing-history`)
One record per Geben block with a straight key on an adapter, `lib/content/timing_history.dart` (`TimingHistory`, SharedPreferences key `timingHistory`, JSON list, newest 300): time, keyed WPM, index, element count and the median ratio of dah / gap in character / letter gap / word gap. Written after the block from `EchoFistBlock.report()` when `_fistRated` and the report has an index (>= 20 elements), so a short block stores nothing.
- **Adapter and touch kept apart by not storing touch at all.** Only `_fistRated` blocks are recorded; nothing else is mixed in, so no flag per record is needed.
- **View:** card `TimingHistoryCard` in the Geben "Verlauf" tab (`ProgressView.timing`, only while there are records). One point per block (last 60), chips for index or one ratio, speed-band chips (<10, 10-15, 15-20, 20-25, 25+ WPM) shown with more than one band present. Dashed line: index 90 or the ideal ratio.
- **Not stored:** dit spread and tempo accuracy. The dit is the unit itself (its median is 1 by definition), and there is no set tempo with a straight key (see the Geben section above).
- Not tied to the time-range chips of the progress tab: blocks, not days, are the unit, and the history is short.

## Word gap: no setting below the played minimum (2026-11-10, PR #190)
The firmware offers InterWord Spc 6..105 but plays max(InterWord Spc, Interchar Spc + 4) (`updateTimings()`, m32_v6.ino). With Interchar Spc at least 3, a 6 always played as 7, and any value below Interchar Spc + 4 showed one number and played another. Tester feedback: "6 dits, although the norm is 7?"
- **Generator spacing (all −/+ rows, the ⚙ sheet slider, the training goals) only offers Interchar Spc + 4 and up** (`minWordSpaceDits` / `playedWordSpaceDits` in `content/effective_wpm.dart`). Raising the character gap raises the word gap with it. A value stored below that from before is shown, stepped and counted for goals as the played value; nothing is migrated, it plays as before.
- **eff. WPM counts the played word gap**, as the firmware's effWpm does (it used the raw setting, so 9/7 showed 14 instead of 13).
- **Keyer, WiFi Trx and QSO Bot keep 6..105.** Their word gap is the decoder's `interWordTimer = (InterWord Spc - 1)` dits and doesn't use the +4 rule, so 6 has an effect there.
- Deviation from the firmware: only in what can be set, not in what is heard.

## Generator keying: sample-accurate queue (2026-11-09, PR #190)
A tester measured uneven element lengths over Bluetooth with Audacity (dits 60-76 ms, dahs 165-197 ms at 20 WPM). Cause: the generator flipped `gPlaying` around `Thread.sleep`, and the AAudio callback read it once per block, so every edge snapped to a block boundary. Measured on the test phone: `Thread.sleep` itself is within about 1 ms; rendered lengths sit on a grid of the block size (2 ms speaker, 5 ms Bluetooth), and a recording at the ear matched the app-side numbers, so the error is created in the app, not by Bluetooth.
- **`CwGenerator` queues segments, the callback counts them** (`cpp/key_schedule.h`, `KeySchedule`): "on/off for N ms", converted to samples at the current rate. Afterwards every dit, dah, element gap and character gap on the test phone over Bluetooth was exact (0.00 ms spread). `gPlaying` stays for keyer sidetone and effects, which need an immediate reaction; the schedule is advanced even while `gPlaying` is set, or a keyer press would stretch it.
- **Lead 100 ms, no preroll.** The thread tops the queue up to `LEAD_MS`; the first element starts at once. Display callbacks (`onWord`, `onElement`, `onChar`) and `onDone` follow the played position, not the queue, so screens do not run ahead and the Echo answer window still opens at the end of the last tone.
- **Epochs instead of a flush from another thread.** Each playback has an epoch; changing it drops the queue at the next block. A stopping generator can overlap the next one for a moment, so `push` has a producer-side mutex (the callback never locks).
- **Stream gone:** no progress for 1.5 s gives up that queue (new epoch), so `stop()` and `onDone` never hang on a dead stream. Since #192 the rest of that playback then keeps real time (see "Generator keying: edge cases" below).
- **Block mode word gaps, also sample-exact.** `adaptive_copy_body.dart` plays each group with its own `playOne`, and a Dart `Future.delayed` for the gap came out about 14 ms long (timer plus channel round trip). Now the next group goes to the engine 150 ms before the gap ends via `playOneAfterWordGap`, and an idle-gap segment waits until the word gap has passed since the last sample of the previous playback, counted in samples. Measured on the test phone: 420.00 ms at 20 WPM. The length follows the firmware's `max(InterWord Spc, Interchar Spc + 4)` (the Dart wait used InterWord Spc only). Not used after a repeat/next choice (stopEachGroup), where the pause is arbitrary anyway.

## F-Droid distribution (#188, PR #189, 2026-11-10)
- **Own app id for F-Droid: `at.oe1cko.apexcw`** (the old `nextcwtrainer` is from before the rename). Google Play keeps `at.oe1cko.nextcwtrainer`, which can never change there. `applicationId` comes from the optional gradle property `appId` (default `at.oe1cko.nextcwtrainer`), the fdroiddata entry sets it in `prebuild` (`android/gradle.properties`); the label comes from `appLabel` via the manifest placeholder `${appLabel}` (default "APEX CW", test builds may use e.g. "APEX CW (F)"). Result: both apps install side by side with separate data, signature and notifications, only one should use mic/audio/key adapter at a time. The Kotlin `namespace`/package, channel names and intent actions stay `nextcwtrainer` (internal only). The F-Droid id becomes permanent once listed. Checked: without the properties `signingReport` and the merged manifests (release, debug) are identical to before (only the git-derived versionCode differs); with them only package, label and the derived authority/permission names change; the local `fdroid build` of the new id produced an APK with package `at.oe1cko.apexcw`; a Play release APK built from `main` and from this branch has the same certificate, package, permissions and file list (2026-11-10); the test variant (appId + label "APEX CW (F)", debug-signed) runs next to the Play app on the test phone with separate data (confirmed 2026-11-10).
- **Separate signatures, no dependency between the stores.** Google Play keeps the upload key / Play App Signing; F-Droid builds from source and signs with its own key. Reproducible builds (to reuse our signature) are deliberately not pursued: Play and F-Droid installs cannot update each other, a switch means uninstalling (settings are lost). To be said in the README and the F-Droid description.
- **Play signing untouched:** the release `signingConfig` in `app/build.gradle.kts` is one line on purpose, because F-Droid strips `signingConfig` lines by regex and would leave the second line of a split expression behind. Checked with `./gradlew :app:signingReport` before and after: identical.
- **versionCode stays the git commit count** (not the pubspec `+N`); changing it would change the Play versioning. Consequence: F-Droid cannot read it, so no auto-update; versionCode is set per release in the fdroiddata merge request.
- **`reference/` is removed in the F-Droid build** (`rm:`), it is not part of the app. Flutter comes as srclib `flutter@3.47.3` (same as CI), NDK 28.2 = `flutter.ndkVersion` of that release.
- **Checked:** local `fdroid build` builds the release APK, `fdroid scanner` finds 0 problems, no anti-features declared. WiFi Trx (optional, UDP/MOPP, user-editable server, `cq.morserino.info` only pre-filled) is described openly in the MR; the reviewers decide on NonFreeNet.
- **fastlane metadata** in `fastlane/metadata/android/{en-US,de-DE}` is derived from `docs/PLAY-LISTING.md` and `store/out`; keep it in step when the Play texts change.
- **Release timing:** no new version just for F-Droid; the draft `fdroid/at.oe1cko.apexcw.yml` is finalised at the next regular tag. From then on every release is handled for Play and F-Droid together (checklist in `docs/PROJECT.md`, "F-Droid goes with every release"); betas are not offered on F-Droid.

## Geben: block rate per character, not per word (2026-11-23, PR #199)
Tester feedback: in Hören one wrong character in a group costs that character, in Geben (echo trainer) it cost the whole word, so the two percentages weren't comparable. The firmware shows no block rate in the echo trainer at all, so this is our own figure and free to change.
- **Block rate, trend, practice clock, goal window and break reminder** now all use `gradeSent()` (`content/copy_grading.dart`) on each word's first attempt: the same Levenshtein alignment as the Hören typing mode, so a wrong or missing character costs one character. Unlike Hören, a character keyed but not asked for is a sending error: each extra one turns one otherwise right character wrong, so a word with any mistake never scores 100 %.
- The goal window used "right up to the first error, rest wrong" before; it now matches the result page.
- The result page keeps the word view as a second line ("x of y words/groups right at the first attempt").
- **Trend:** new key `blockHistory.echoChars`, so word-based and character-based blocks aren't averaged together; the Geben trend starts anew (old key left in place, unused).
- **Unchanged:** the per-character statistics (`CharStatsStore.recordWord`, KOCH_ADAPTIVE weighting) still count only up to the first wrong character, as the firmware does.
- **Practice log:** Geben blocks are logged as track `echoChars` (old ones stay `echo`). Week-to-week error comparisons (weekly review, "error rate better" achievement) leave Geben out when one week has only old and the other new blocks (`comparableBlocks()`), so the switch shows no fake improvement; all other weeks, and badges already earned, are unchanged. Per-block thresholds (errors under 5 %/10 %) use the new rate as Hören does.
- Left as they are (review 2026-11-23): a prosign counts as two characters in Geben, because the decoder reports its two letters and the target is compared in plain letters, so the two can't be told apart from two letters; the goal window (last 100 characters) is not reset and holds old and new values until it has filled again; an extra keyed character is charged to the last right character of the word, which changes only the position, not the count.

## Settings shortcuts: own pages instead of scrolling to a section (2026-11-24, PR #201)
Tester feedback: with Störungen on, the key icon in Geben landed in the interference section instead of Keyer. Cause: the jump scrolled the long settings list to the Keyer header (`GlobalKey` + `Scrollable.ensureVisible`), and the interference card above it only expands after its preferences have loaded, after the scroll, pushing Keyer down. Any card above a target that grows while loading would do the same, so neither waiting nor preloading that one card is a lasting fix.
- **Keyer** and **Audio output** are now cards of their own (`KeyerSettingsCard`, `AudioOutputCard`) that load and store their settings themselves. The settings list shows them as before; the shortcuts open a page with just that card (`settings_section_screens.dart`: `KeyerSettingsScreen` from the key icon and the keyer screen's straight-key tip, `AudioOutputScreen` from the Bluetooth hint), like `InterferenceScreen` from the interference badge. The scroll-to-section code (`scrollToKeyer`/`scrollToAudio`, `_reveal`) is gone.
- The native settings event channel has a single sink, so the settings screen and the audio card share it through `SettingsEvents.stream` (`util/settings_events.dart`) instead of each calling `receiveBroadcastStream()`, which would cancel the other.

## Timing analysis: review findings of v1.11.1 fixed (2026-11-24, PR #202, #179–#183, #194)
Deferred findings from the review of v1.11.0..v1.11.1 and v1.11.2. Each changes only the case named; the rest of the analysis stays as it was (all earlier fist and echo-fist tests unchanged and green).
- **Geben block rated from the first adapter word (#179):** `_fistRated` latches: true if the adapter is seen at the start *or* when any first attempt is evaluated, never cleared mid-block. An adapter that was never learned is reported only at its first key press, after START on the screen; the 1.11.1 rule (decide at the start) then lost the whole block. Pulling the adapter still keeps the block rated (the reason for 1.11.1).
- **Words without key edges don't count (#182):** `EchoFistBlock.addWord` ignores a word with no presses (neither `words` nor `skipped`). Touch input sends no edges, so such a word was keyed on screen or not at all; it has no timing and was wrongly shown as "left out because of a missing element". A word without keying is still wrong in the accuracy as before.
- **15-dit pause rule in the Geben block too (#181):** `EchoFistBlock.report()` drops gaps over `FistAnalyzer.maxGapDits` (15) dits of the block's own dit, like the CW Keyer. Before, a hesitation inside a word with a long answer pause counted in full.
- **Overlong presses out of the CW Keyer report (#180):** presses longer than `maxPressMedians` (8) × the median press of the window are dropped before the dit/dah clustering. The median lies between dit and dah, so the limit is at least 8 dits; a dah keyed 5 dits long still counts (test). Relative to the median rather than the clustered dit, because one 10 s press is what breaks the clustering. The Geben block has no such limit: its presses are classified by the target, so a far too long dah there is a real "dah too long".
- **CW Keyer reads its settings again after the key icon (#183):** `KeyerStatusButton` got an optional `onSettingsClosed`; the CW Keyer uses it (and the tip) to re-read keyer mode and timing analysis, reset the panel when the analysis is off and push mode, CurtisB timing and ACS to the keyer again (rule 2; the settings card already sets them natively, the push is a harmless repeat).
- **Word-gap rule in one place per language (#194):** Dart: `effectiveWpmExact()` in `content/effective_wpm.dart` (the rounded `effectiveWpm()` uses it); the double copy in `char_stats.dart` is gone (checked identical bit for bit over wpm 5–60, character gap 1–30, word gap 1–105, both modes). Kotlin: `CwGenerator.wordGapDits()` holds `max(interWord, interChar + 4)`, `wordGapExtra()`/`wordGapMs()` use it. Plain algebra, no timing change; generator timing tests green.

## Generator keying: edge cases from the v1.11.2 review (2026-11-24, PR #203, #191–#193)
Found by code review, none seen on a phone. All in the sample-accurate queue of PR #190.
- **Idle gap is waiting, not a stall (#191).** While the position is -1 the stall limit is 1.5 s plus the queued idle gap, so a word gap over 1.5 s (5 WPM, Farnsworth, large InterWord Spc) no longer drops the group. A dead stream still gives up, just that much later.
- **Dead stream keeps real time (#192).** After a stall (or a queue that stays full for 1.5 s) the rest of the playback is timed by sleeps: display callbacks and `onDone` come at the right time, silently. Each element still goes to the queue under a fresh epoch, so the stream coming back is noticed within one element and the queue takes over again. Before, every element stalled 1.5 s, so a word took minutes.
- **A stopped thread stops (#192).** The loops test `isCurrent(t)` (own generation) instead of the shared `running`, and `key()` returns at once for a stale track, so an old thread can't run on and push segments when the next playback has already set `running`.
- **Epoch changes under one lock (#192).** `newTrack()` (generation + epoch), `stop()` and the stall's `renewEpoch()` are synchronized on the generator, and `renewEpoch()` re-checks `isCurrent(t)`, so a stalled thread can't overwrite the epoch of a playback started right after `stop()`.
- **Idle gap counted from the last tone, across epochs (#193).** `KeySchedule` counts samples since the last tone sample (off and empty samples alike) instead of empty samples since the last segment, and never resets it on an epoch change. A playback stopped in a pause or mid-tone is measured from its last tone. In the paths in use (playOne ends on a tone) nothing changes. When a new stream runs at another sample rate, the counted silence and the rest of a running segment are rescaled. Still not counted: the time no callbacks run during a stream restart (the gap gets that much longer).

## Platform channels and engine config in one place (2026-11-24, #18, PR #204)
Behavior-neutral cleanup. Before it, 43 files built their own `MethodChannel`/`EventChannel` from the name string (122 places), and about 30 screens repeated the same blocks that push tone and keyer settings (rule 2).
- **Engine trace first:** `android/test/engine_trace_test.dart` was written and recorded *before* the change. It opens each of the 25 screens that use the engine, once only opening and closing, and 14 of them a second time with their session started (Hören with paddle and typing, Geben, Prüfung, Decoder, the games, audio trainer, head copy). Every method call (with arguments, in order) and every event-channel listen/cancel goes to `test/engine_trace/<case>.txt`. After each step of the cleanup the traces had to stay identical character for character, which they did.
  - Two things are normalised so the traces are stable from run to run: random text in `playOne` is masked in the cases that play random content (exam, pileup, radio cave, echo), and `cw_tone.setAmbient` keeps its value but not its position. It is pushed from the interference profile's own async flow and races the screen's set-up.
  - Mutation check: a wrong ACS value in the keyer screen fails the test.
  - Update the traces only for a deliberate change: `flutter test test/engine_trace_test.dart --dart-define=UPDATE_TRACE=true`, and review the diff like code. A new screen that uses the engine gets a case there (and in `engine_config_test.dart`).
- **Channels:** `android/lib/keyer/channels.dart` (`Channels.tone`, `.generator`, `.keyer`, `.symbols`, …) defines all 18 channels once. Screens keep their local aliases (`static const _toneChannel = Channels.tone;`), so call sites are unchanged.
- **Config helpers:** `android/lib/keyer/engine_config.dart`:
  - `pushToneSettings(prefs, {volume})` / `pushTone(pitch:, softness:, {volume})`: pitch, then the volume if given (keyer, QSO bot, WiFi Trx, Geben exam set 0.7 there), then the envelope.
  - `pushKeyerSettings(prefs, mode:)` / `pushKeyerTiming(prefs)`: mode, then CurtisB timing, then ACS.
  - The preference keys, defaults and clamps live there. Every call is still awaited one after the other, in the order the screens always used.
- **Left as they were, on purpose:**
  - Calls with `catchError` per call: Geben, character practice, morse chart/tree, `keyer_try.dart`. A helper would stop at the first error instead of trying the rest.
  - Shifted or special pitches (answer pitch, clue and attack tones in the games).
  - The settings screen's live preview and the interference card, which sends the pitch as a double.
  - Everything sent during a session.
- **Native code unchanged** (no file under `android/android/` touched), so the sample-accurate timing is untouched by construction.

## Passages: one class for text adventure and own texts (2026-11-25, #23, PR #205)

`lib/content/passage.dart` holds what both modes did twice: `PassageWord`
(display, cw, tokens, line, endsSentence, inScope), splitting at blanks and
line breaks, the played word list, `audioFrom` (paragraph = double word gap),
and the navigation (`playableFrom/Before`, `sentenceStart/End`,
`nextSentenceStart`, `lastSentenceStart`). Each mode keeps only its own
parsing: `parseAdventureText` (`adventure/cw_text.dart`: CW scope, room name,
`cwWord`, ASCII sentence ends, game text not normalised) and `parseOwnText`
(`owntexts/text_passage.dart`: line-break/blank normalising, `flattenWord`
with umlauts, accents and prosigns, sentence ends incl. `» “ ” ’ …`).

The word mapping and sentence ends stay apart on purpose: using
`flattenWord` and the normalising for game text would change what the text
adventure plays (a lone `--` dropped, `[BK]`-style brackets read as
prosigns, trimmed lines shifting paragraph gaps). Behavior-neutral: the
adventure screen counts `tokens` (= `cw.length` there) instead of
`cw.length`; `sentenceStart` now always returns a played word, which for the
adventure only changes the index, not the audio (the screen calls it with
played words and passes the result to `audioFrom`). Checked before merging
with a temporary test that ran old and new code side by side on about 4,000
generated texts (all scopes and room names for the adventure; every
`from`/`to`, sentence and seek call): identical. A second temporary widget
test drove both screens like a user (play, char/done events one by one,
Wort/Satz/Anfang, ⏮ ⏭ ‹ ›, tapping words, pause/resume, resume at a saved
position, Nochmal tap/long press, four Zork commands, every CW scope and
show mode) and logged every `playOne`/`stopOne` and the style of every
shown word after each step: the logs of main and the branch were identical
(25,677 lines). On the test phone: highlighting across the lone dash and
`<KA>`, ⏭, Satz, Nochmal after the end and a single word in Zork, no errors
in logcat.

## Release review of v1.11.3: three findings (2027-01-01, PR #214)

- **Keyer mode after the key icon:** every screen that keeps keyer settings of
  its own passes `onSettingsClosed` to `KeyerStatusButton` and re-reads them
  (`repushKeyerSettings`, `keyer/engine_config.dart`). Otherwise it pushes the
  old mode back on the next start (rule 2). A new such screen goes into
  `test/keyer_return_test.dart`.
- **Audio output page:** `getOutputDeviceKinds` also returns the active route;
  route events only report changes, so a card built later never got one.
- **Geben timing:** the held-key filter of #180 (`maxPressMedians`) now
  applies to the block report too.
- `pubspec.lock` is resolved with the Flutter version CI uses
  (`FLUTTER_VERSION`); the path_provider bump had been resolved with a newer
  SDK, which every `pub get` here and in CI silently undid.

## F-Droid merge request (#188, 2026-12-28; docs PR #219)
fdroiddata MR 56702, reworked on the reviewer's request to follow
`templates/build-flutter.yml`. Replaces the versionCode, auto update, Flutter
srclib and NDK points of "F-Droid distribution" above.
- **versionCode on F-Droid:** `pubspec` build number `N*10+2` (arm64-v8a) and
  `N*10+3` (x86_64); `prebuild` rewrites the line in `build.gradle.kts`. Google
  Play keeps the git commit count.
- **Auto update from tags** `vX.Y.Z` (betas ignored), so a release needs no
  further submission.
- **One APK per ABI**; `flutter@stable`, checked out to `FLUTTER_VERSION` from
  the CI workflow; NDK r28c.
- The reviewer proposed a version code block in our Gradle file. We did it in
  `prebuild` instead and offered to add the block with the next release if
  preferred. As proposed it uses `android.applicationVariants`, an old AGP API:
  do not copy it unchanged (CLAUDE.md rule 14).

## Continuous generator path removed (#229, 2027-01-02)
Dart never called the generator's `start`: every screen drives its own loop with `playOne`/`playPatterns` and `getNextContent`. Removed `CwGenerator.start()` and `generatorLoop()` with what only they reached (Stop<Next>Rep and its paddle choice, each word twice, max words, the `waiting` event) and the unused `farnsworthWpm`. Older entries above that mention them describe the state of their time. Paddle choice in Listen is `setPaddleChoice` and stays.

## Built-in Kotlin, old DSL still on (#230, 2027-01-02)
`android.builtInKotlin=true` (AGP compiles Kotlin; needs Flutter 3.47+). The app and the plugins in use no longer apply the Kotlin Gradle plugin; the version line in `settings.gradle.kts` (`apply false`) stays and picks the Kotlin version. `android.newDsl=false` has to stay: with `true`, the Flutter Gradle plugin of 3.47.3 fails (`ApplicationExtensionImpl` cannot be cast to `AbstractAppExtension`). Remove it once Flutter supports the new DSL, at the latest before AGP 10. The F-Droid build with this setting has not been tried with fdroidserver.
