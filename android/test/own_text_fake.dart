import 'package:next_cw_trainer/owntexts/own_text_store.dart';
import 'package:next_cw_trainer/ui/own_text_player_screen.dart';

/// A text without files, so the own-texts player can open in a widget test.
class _Store extends OwnTextStore {
  @override
  Future<String> body(String id) async => 'CQ CQ DE OE1XXX PSE K';
  @override
  Future<void> setPos(String id, int pos) async {}
}

OwnTextPlayerScreen ownTextPlayer() => OwnTextPlayerScreen(
    info: OwnTextInfo('t1', 'Test', DateTime(2027), 6, 0), store: _Store());
