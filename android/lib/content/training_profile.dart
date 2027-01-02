import 'package:shared_preferences/shared_preferences.dart';
import 'charset_content.dart';

/// Per-training settings ("profiles"), see docs/archive/training/P2-trainingsprofile.md.
///
/// Hearing (CW Generator / Koch generator / Adaptive Copy) and Sending (Echo
/// Trainer) each keep their own copy of these fields, stored as
/// `profile.<kind>.<field>`. Everything not listed here stays a global pref.
class TrainingProfile {
  static const hear = 'hear';
  static const echo = 'echo';
  // Audio trainer (#139): own copy of the Hören character-set settings, seeded
  // from `hear` on first use (see AudioTrainerSettings).
  static const audio = 'audio';
  // CW Keyer and WiFi Trx keep only their own word gap (no migration needed:
  // a missing value falls back to defaultInterWord).
  static const keyer = 'keyer';
  static const trx = 'trx';

  /// Character spacing the trainings start with (their word gap:
  /// [defaultInterWord]).
  static const defaultInterChar = 28;

  /// Firmware default 7 dits for keying; the trainings keep the app's 40.
  static int defaultInterWord(String kind) => (kind == keyer || kind == trx) ? 7 : 40;

  /// Lowest speed Hören and Geben offer (listening and Gebetempo alike).
  /// App choice: below 10 WPM is uselessly slow (user, 2026-09-27). Keyer,
  /// Trx, QSO Bot and games keep their own 5–60 range.
  static const minWpm = 10;

  /// A stored training wpm, sanitised: older values below [minWpm] are raised.
  static int clampWpm(int? v) => (v ?? 20).clamp(minWpm, 60);

  static const _intFields = [
    'wpm',
    'kochLevel', 'groupLength', 'groupLengthMax', 'randomOption', 'maxWords',
    'wordLengthMax', 'wordLengthMin', 'wordLanguage', 'abbrevLengthMax', 'abbrevLengthMin', 'interCharSpace', 'interWordSpace', 'boostLevel',
    'blockFlow', 'charset', 'content', 'stopEach',
    // Hören typing mode: last used start (0 paper, 1 typing), attempts per
    // word, key vibration.
    'copyMode', 'typeAttempts', 'typeOnWrong', 'typeHaptic',
    // Audio trainer: think pause (s), pause between groups (s), voice index
    // (audioTrainerVoices), voice volume in percent, what introduces a prosign
    // (index of ProsignIntro).
    'atThink', 'atRest', 'atVoice', 'atVolume', 'atProsign',
  ];
  static const _stringFields = ['practiceChars'];
  static const _versionKey = 'profileVersion';

  /// Copies the old global values into both profiles, once. The globals are
  /// left in place (rollback) but no longer read by the trainings. Missing
  /// values stay missing so the readers' defaults apply; an empty string is
  /// treated as missing too (a stored '' defeats `?? default`).
  static Future<void> migrateIfNeeded(SharedPreferences p) async {
    final version = p.getInt(_versionKey) ?? 0;
    if (version >= 2) return;
    if (version < 1) await _migrateV1(p);
    // v2 (Phase 7): character set + content from the old content positions.
    for (final kind in [hear, echo]) {
      final choice = migrateCharsetChoice(kind,
          kochContent: p.getInt(kind == hear ? 'kochModeIndex' : 'kochEchoModeIndex'),
          oldEchoMode: p.getInt('echoModeIndex'));
      if (p.getInt('profile.$kind.charset') == null) {
        await p.setInt('profile.$kind.charset', choice.set.index);
        await p.setInt('profile.$kind.content', choice.content.index);
      }
    }
    await p.setInt(_versionKey, 2);
  }

  static Future<void> _migrateV1(SharedPreferences p) async {
    for (final kind in [hear, echo]) {
      for (final f in _intFields) {
        final v = p.getInt(f);
        if (v != null) await p.setInt('profile.$kind.$f', v);
      }
      for (final f in _stringFields) {
        final v = p.getString(f);
        if (v != null && v.isNotEmpty) await p.setString('profile.$kind.$f', v);
      }
    }
  }

  final SharedPreferences _p;
  final String kind;
  TrainingProfile(this._p, this.kind);

  static Future<TrainingProfile> open(String kind) async {
    final p = await SharedPreferences.getInstance();
    await migrateIfNeeded(p);
    return TrainingProfile(p, kind);
  }

  String _k(String f) {
    assert(_intFields.contains(f) || _stringFields.contains(f), 'not a profile field: $f');
    return 'profile.$kind.$f';
  }

  int? getInt(String f) => _p.getInt(_k(f));
  Future<void> setInt(String f, int v) => _p.setInt(_k(f), v);
  String? getString(String f) => _p.getString(_k(f));
  Future<void> setString(String f, String v) => _p.setString(_k(f), v);
}
