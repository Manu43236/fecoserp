import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:fecos_mobile/app/widgets/filter_sheet.dart';

const _options = <String, String>{
  'OVERDUE': 'Overdue',
  'SCHEDULED': 'Scheduled',
  'IN_PROGRESS': 'In Progress',
  'COMPLETED': 'Completed',
  'CANCELLED': 'Cancelled',
};

Future<void> _pump(
  WidgetTester tester, {
  required Set<String> initial,
  required void Function(Set<String>, DateTime?, DateTime?) onApply,
}) async {
  await tester.pumpWidget(
    MaterialApp(
      home: Scaffold(
        body: FilterSheet(
          statusOptions: _options,
          initialStatuses: initial,
          initialFrom: null,
          initialTo: null,
          onApply: onApply,
        ),
      ),
    ),
  );
}

void main() {
  testWidgets('empty set shows "Any" checked by default', (tester) async {
    await _pump(tester, initial: {}, onApply: (_, _, _) {});
    final any = tester.widget<CheckboxListTile>(
      find.ancestor(
        of: find.text('Any'),
        matching: find.byType(CheckboxListTile),
      ),
    );
    expect(any.value, isTrue);
  });

  testWidgets('selecting two statuses applies the multi-select set', (
    tester,
  ) async {
    Set<String>? applied;
    await _pump(tester, initial: {}, onApply: (s, _, _) => applied = s);

    await tester.tap(find.text('Scheduled'));
    await tester.pump();
    await tester.tap(find.text('Completed'));
    await tester.pump();
    await tester.tap(find.text('Apply'));
    await tester.pumpAndSettle();

    expect(applied, {'SCHEDULED', 'COMPLETED'});
  });

  testWidgets('checking "Any" clears a prior selection', (tester) async {
    Set<String>? applied;
    await _pump(
      tester,
      initial: {'SCHEDULED'},
      onApply: (s, _, _) => applied = s,
    );

    await tester.tap(find.text('Any'));
    await tester.pump();
    await tester.tap(find.text('Apply'));
    await tester.pumpAndSettle();

    expect(applied, isEmpty);
  });

  testWidgets('Clear resets the draft without committing', (tester) async {
    var applyCount = 0;
    await _pump(
      tester,
      initial: {'SCHEDULED'},
      onApply: (_, _, _) => applyCount++,
    );

    await tester.tap(find.text('Clear'));
    await tester.pump();

    // Clear does not commit/close.
    expect(applyCount, 0);
    final any = tester.widget<CheckboxListTile>(
      find.ancestor(
        of: find.text('Any'),
        matching: find.byType(CheckboxListTile),
      ),
    );
    expect(any.value, isTrue);
  });
}
