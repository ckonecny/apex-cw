# Status

Baseline: Morserino-32 firmware v9.0.0. Repo: ckonecny/apex-cw (public, GPL-3.0).
Latest: v1.11.3 (2027-01-01, versionCode 585, tag and GitHub release with APK and manual PDFs, notes `docs/release-notes-v1.11.3.md`). Previous: v1.11.2 (2026-11-10); older versions in `docs/STATUS-ARCHIVE.md`.

Open features and bugs: GitHub issues in ckonecny/apex-cw (CLAUDE.md
rule 12). Finished work: `docs/STATUS-ARCHIVE.md` (rule 13). This file holds
only the current state, organisational steps and hints for the next session.

## Google Play
Production: release of 2026-11-10 (seen in the Play Console 2027-01-01), https://play.google.com/store/apps/details?id=at.oe1cko.nextcwtrainer. Content-rating (IARC) answers must stay accurate when features change.
Open in the Play Console: upload `releases/apex-cw-v1.11.3.aab` (notes `releases/play-notes-v1.11.3.txt`, local); graphics, shots (`store/out/*`) and listing texts (`docs/PLAY-LISTING.md`, DE+EN; audio-trainer line added 2027-01-01) if not done yet.

## F-Droid (issue #188)
Entry `fdroid/at.oe1cko.apexcw.yml` is set to v1.11.3 (versionCode 585), changelogs in `fastlane/`. Open: local `fdroid build` + `fdroid scanner` (Gradle/AGP changed since the last run), MR to fdroiddata; then README, landing page, manual Info (DE+EN). Decisions in `docs/DECISIONS.md`.

## Manual: pending for next release
- Keyer screen (Straight key + adapter): "Rhythm" panel and the settings row "Timing analysis in the CW Keyer" (#164; needs keying by hand on the adapter).
- Send result page: "Timing" card (#166; same).
- Not shown: Straight-key-only states (#17), exam result pages, `decoder.png` is the idle decoder.
- `echo_result2.png`, `hear_result.png`, `hear_start*`/`echo_*` result views: training-goal card and readiness numbers sheet (need played blocks).

## Phone tests still open
- Release review fixes (PR #214): key icon on a training screen with a changed keyer mode; audio output page with Bluetooth.
- Prosign set (#156): tiles, typing keyboard row, chart, tree row, audio trainer with the set and spoken meanings for AR, BT, HH, SOS.
- Confirmation tones (#136): four choices, right → wrong preview, level against the sidetone, sound in Echo Trainer, Hören typing, Geben, character practice.
- App language default: English on a phone that is not German (tester or English phone).
- Audio trainer (#139/#140/#149/#150): voices and voice volume by ear, voice switch, prosigns, screen off over several groups, notification and headset buttons, call/unplug pauses, back ends it; own texts still with prev/next; release build keeps the `voice_*` raw files.
- Own texts in the background (#21/#22) with other headsets and phones.
- Mix-up suggestions (#102/#106) over weeks of use; Send start view (#107), compact row (#109), spaced goal credit, external key everywhere (#116).

## Hints for the next session
- Release steps: `manual/README.md` "At release time"; `MANUAL_COMMIT=<hash>
  ./build.sh` states the release commit on the title page when only manual
  sources changed after the tag.
- Seeding statistics for screenshots needs a debug build (`run-as`); the
  release build isn't debuggable. Back up and restore the prefs
  (`shared_prefs/FlutterSharedPreferences.xml`) and `files/owntexts/`.
