// Screens with their own profile copy Listen's speed and spacing on first open
// (#227). An untouched Listen stores nothing, so the seed must use Listen's
// defaults, not the 3/7 keying spacing.
import 'package:flutter_test/flutter_test.dart';
import 'package:next_cw_trainer/ui/adventure_screen.dart';
import 'package:next_cw_trainer/ui/head_copy_screen.dart';
import 'package:next_cw_trainer/ui/mini_qso_screen.dart';
import 'package:next_cw_trainer/ui/own_text_player_screen.dart';
import 'package:shared_preferences/shared_preferences.dart';

Future<Map<String, (int, int)>> _loadAll() async {
  final hc = await HcSettings.load();
  final mq = await MqSettings.load();
  final own = await OwnTextSettings.load();
  final adv = await AdventureSettings.load();
  return {
    'head copy': (hc.interChar, hc.interWord),
    'mini QSO': (mq.interChar, mq.interWord),
    'own texts': (own.interChar, own.interWord),
    'adventure': (adv.interChar, adv.interWord),
  };
}

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();

  test('untouched Listen: 28/40, as Listen shows', () async {
    SharedPreferences.setMockInitialValues({});
    for (final e in (await _loadAll()).entries) {
      expect(e.value, (28, 40), reason: e.key);
    }
  });

  test('changed Listen spacing is taken over', () async {
    SharedPreferences.setMockInitialValues({
      'profileVersion': 2,
      'profile.hear.interCharSpace': 5,
      'profile.hear.interWordSpace': 12,
    });
    for (final e in (await _loadAll()).entries) {
      expect(e.value, (5, 12), reason: e.key);
    }
  });
}
