import 'package:flutter_test/flutter_test.dart';
import 'package:fecos_mobile/app/modules/service_visit/controllers/service_visit_controller.dart';

MyVisit _visit(String status, DateTime date) => MyVisit(
  id: 'v1',
  visitDate:
      '${date.year.toString().padLeft(4, '0')}-'
      '${date.month.toString().padLeft(2, '0')}-'
      '${date.day.toString().padLeft(2, '0')}',
  status: status,
  stops: const [],
);

void main() {
  group('isOverdueVisit', () {
    final yesterday = DateTime.now().subtract(const Duration(days: 1));
    final tomorrow = DateTime.now().add(const Duration(days: 1));

    test('past-dated SCHEDULED visit is overdue', () {
      expect(
        ServiceVisitController.isOverdueVisit(_visit('SCHEDULED', yesterday)),
        isTrue,
      );
    });

    test('past-dated IN_PROGRESS visit is overdue', () {
      expect(
        ServiceVisitController.isOverdueVisit(_visit('IN_PROGRESS', yesterday)),
        isTrue,
      );
    });

    test('past-dated COMPLETED visit is NOT overdue (finished)', () {
      expect(
        ServiceVisitController.isOverdueVisit(_visit('COMPLETED', yesterday)),
        isFalse,
      );
    });

    test('future SCHEDULED visit is NOT overdue', () {
      expect(
        ServiceVisitController.isOverdueVisit(_visit('SCHEDULED', tomorrow)),
        isFalse,
      );
    });
  });
}
