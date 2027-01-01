// A keyer mode changed through the app bar key icon must reach the shared
// keyer when the user comes back, and the screen must not keep the old one.
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:next_cw_trainer/ui/char_practice_screen.dart';
import 'package:next_cw_trainer/ui/echo_trainer_screen.dart';
import 'package:next_cw_trainer/ui/exam_send_screen.dart';
import 'package:next_cw_trainer/ui/invaders_screen.dart';
import 'package:next_cw_trainer/ui/maze_game_screen.dart';
import 'package:next_cw_trainer/ui/memory_chain_screen.dart';
import 'package:next_cw_trainer/ui/morsel_screen.dart';
import 'package:next_cw_trainer/ui/pileup_screen.dart';
import 'package:next_cw_trainer/ui/qso_bot_screen.dart';
import 'package:next_cw_trainer/ui/radio_cave_screen.dart';
import 'package:next_cw_trainer/ui/widgets/keyer_status_button.dart';
import 'package:next_cw_trainer/ui/wifi_trx_screen.dart';
import 'package:shared_preferences/shared_preferences.dart';

const _p = 'at.oe1cko.nextcwtrainer';

void main() {
  final calls = <String>[];

  setUp(() {
    calls.clear();
    final m = TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger;
    for (final n in [
      'cw_tone', 'cw_generator', 'cw_keyer', 'settings', 'reminder', 'share',
      'own_playback', 'cw_mic',
    ]) {
      m.setMockMethodCallHandler(MethodChannel('$_p/$n'), (c) async {
        if (n == 'cw_keyer') calls.add('${c.method}(${c.arguments})');
        if (c.method == 'getWordLists') {
          return {'words': ['HOUSE', 'RADIO'], 'abbrevs': ['TNX', 'FB']};
        }
        return null;
      });
    }
    for (final n in [
      'cw_symbols', 'cw_gen_events', 'cw_straight_wpm', 'cw_straight_edges',
      'settings_events', 'key_adapter_events', 'audio_route_events',
    ]) {
      m.setMockStreamHandler(EventChannel('$_p/$n'), MockStreamHandler.inline(onListen: (_, _) {}));
    }
  });

  final screens = <String, Widget Function()>{
    'character practice': () => const CharPracticeScreen(ch: 'K'),
    'echo trainer': () => const EchoTrainerScreen(),
    'exam (send)': () => const ExamSendScreen(),
    'invaders': () => const InvadersScreen(),
    'maze': () => const MazeGameScreen(game: MazeGame.trailblazer),
    'memory chain': () => const MemoryChainScreen(),
    'morsel': () => const MorselScreen(),
    'pileup': () => const PileupScreen(),
    'QSO bot': () => const QsoBotScreen(),
    'radio cave': () => const RadioCaveScreen(),
    'WiFi Trx': () => const WifiTrxScreen(),
  };

  for (final e in screens.entries) {
    testWidgets('${e.key}: new keyer mode is pushed after the key icon', (t) async {
      t.view.physicalSize = const Size(1200, 2400);
      t.view.devicePixelRatio = 2;
      addTearDown(t.view.reset);
      SharedPreferences.setMockInitialValues({'keyerMode': 0});
      Future<void> settle() async {
        for (var i = 0; i < 5; i++) {
          await t.runAsync(() => Future<void>.delayed(const Duration(milliseconds: 20)));
          await t.pump(const Duration(milliseconds: 200));
        }
      }

      await t.pumpWidget(MaterialApp(home: e.value()));
      await settle();
      await t.tap(find.byType(KeyerStatusButton));
      await settle();
      await t.tap(find.text('Iambic B'));
      await settle();
      calls.clear();
      await t.tap(find.byIcon(Icons.arrow_back).last);
      await settle();
      expect(calls, contains('setMode(1)'));
      await t.pumpWidget(const SizedBox());
      await t.pump(const Duration(seconds: 10));
    });
  }
}
