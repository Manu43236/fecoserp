class RouteStopItem {
  const RouteStopItem({
    required this.id,
    required this.productId,
    required this.productName,
    required this.quantity,
    required this.unit,
    this.loadedQty,
    this.actualQtyDelivered,
  });

  final String id;
  final String productId;
  final String? productName;
  final double quantity;
  final String unit;
  final double? loadedQty;
  final double? actualQtyDelivered;

  factory RouteStopItem.fromJson(Map<String, dynamic> json) => RouteStopItem(
        id: json['id'] as String,
        productId: json['productId'] as String? ?? '',
        productName: json['productName'] as String?,
        quantity: (json['quantity'] as num).toDouble(),
        unit: json['unit'] as String? ?? '',
        loadedQty: (json['loadedQty'] as num?)?.toDouble(),
        actualQtyDelivered: (json['actualQtyDelivered'] as num?)?.toDouble(),
      );
}

class RouteStop {
  const RouteStop({
    required this.id,
    required this.routeId,
    required this.wellName,
    required this.leaseName,
    this.clientName,
    this.gpsLat,
    this.gpsLng,
    required this.sequenceOrder,
    required this.status,
    required this.items,
    this.notes,
    this.skipReason,
    this.deliveryPhotoUrl,
    this.deliveryLat,
    this.deliveryLng,
    this.deliveredAt,
    this.receivedAt,
    this.syncedLate = false,
  });

  final String id;
  final String routeId;
  final String? wellName;
  final String? leaseName;
  final String? clientName;
  final double? gpsLat; // lease/pad location for navigation
  final double? gpsLng;
  final int sequenceOrder;
  final String status; // PENDING | COMPLETED | SKIPPED
  final List<RouteStopItem> items;
  final String? notes;
  final String? skipReason;
  final String? deliveryPhotoUrl;
  final double? deliveryLat;
  final double? deliveryLng;
  final String? deliveredAt;
  final String? receivedAt;
  final bool syncedLate;

  bool get isPending   => status == 'PENDING';
  bool get isCompleted => status == 'COMPLETED';
  bool get isSkipped   => status == 'SKIPPED';

  RouteStop copyWith({String? status, String? skipReason, String? deliveredAt}) => RouteStop(
    id: id, routeId: routeId, wellName: wellName, leaseName: leaseName,
    clientName: clientName, gpsLat: gpsLat, gpsLng: gpsLng,
    sequenceOrder: sequenceOrder, status: status ?? this.status,
    items: items, notes: notes, skipReason: skipReason ?? this.skipReason,
    deliveryPhotoUrl: deliveryPhotoUrl, deliveryLat: deliveryLat,
    deliveryLng: deliveryLng, deliveredAt: deliveredAt ?? this.deliveredAt,
    receivedAt: receivedAt, syncedLate: syncedLate,
  );

  factory RouteStop.fromJson(Map<String, dynamic> json) => RouteStop(
        id: json['id'] as String,
        routeId: json['routeId'] as String,
        wellName: json['wellName'] as String?,
        leaseName: json['leaseName'] as String?,
        clientName: json['clientName'] as String?,
        gpsLat: (json['gpsLat'] as num?)?.toDouble(),
        gpsLng: (json['gpsLng'] as num?)?.toDouble(),
        sequenceOrder: json['sequenceOrder'] as int? ?? 0,
        status: json['status'] as String? ?? 'PENDING',
        items: (json['items'] as List? ?? [])
            .map((e) => RouteStopItem.fromJson(e as Map<String, dynamic>))
            .toList(),
        notes: json['notes'] as String?,
        skipReason: json['skipReason'] as String?,
        deliveryPhotoUrl: json['deliveryPhotoUrl'] as String?,
        deliveryLat: (json['deliveryLat'] as num?)?.toDouble(),
        deliveryLng: (json['deliveryLng'] as num?)?.toDouble(),
        deliveredAt: RouteModel._parseDateTime(json['deliveredAt']),
        receivedAt: RouteModel._parseDateTime(json['receivedAt']),
        syncedLate: json['syncedLate'] as bool? ?? false,
      );
}

class RouteModel {
  const RouteModel({
    required this.id,
    required this.driverName,
    required this.truckNumber,
    required this.routeDate,
    required this.status,
    required this.stopCount,
    required this.completedStopCount,
    required this.stops,
    this.refNumber,
    this.notes,
    this.loadConfirmedAt,
    this.preTripConfirmedAt,
    this.warehouseId,
    this.warehouseName,
  });

  final String id;
  final String? refNumber;
  final String? driverName;
  final String? truckNumber;
  final String routeDate;
  final String status;
  final int stopCount;
  final int completedStopCount;
  final List<RouteStop> stops;
  final String? notes;
  final String? loadConfirmedAt;
  final String? preTripConfirmedAt;
  final String? warehouseId;    // pickup warehouse (null = none set)
  final String? warehouseName;

  bool get isActive      => status == 'DISPATCHED' || status == 'IN_PROGRESS';
  bool get loadConfirmed => loadConfirmedAt != null;
  bool get preTripDone   => preTripConfirmedAt != null;

  // P0-3 — a completed route where not every stop was delivered is shown as
  // "Partially Completed". Derived (no backend enum) from the skipped/not-
  // delivered stops. Needs loaded stops to judge, so falls back to the count.
  bool get isPartiallyCompleted =>
      status == 'COMPLETED' &&
      (stops.isNotEmpty
          ? stops.any((s) => s.isSkipped)
          : completedStopCount < stopCount);

  RouteModel copyWith({
    String? status,
    List<RouteStop>? stops,
    String? loadConfirmedAt,
    String? preTripConfirmedAt,
    int? completedStopCount,
  }) => RouteModel(
    id: id, driverName: driverName, truckNumber: truckNumber,
    routeDate: routeDate, status: status ?? this.status,
    stopCount: stopCount,
    completedStopCount: completedStopCount ?? this.completedStopCount,
    stops: stops ?? this.stops, notes: notes,
    refNumber: refNumber,
    loadConfirmedAt: loadConfirmedAt ?? this.loadConfirmedAt,
    preTripConfirmedAt: preTripConfirmedAt ?? this.preTripConfirmedAt,
    warehouseId: warehouseId, warehouseName: warehouseName,
  );
  // Use backend-provided count when stops aren't loaded (list view), else compute from stops
  int get completedStops => stops.isNotEmpty
      ? stops.where((s) => s.isCompleted).length
      : completedStopCount;
  int get pendingStops   => stops.where((s) => s.isPending).length;

  /// Human-friendly full date — "Today"/"Tomorrow"/"Yesterday" or
  /// "Mon, Dec 28, 2026". Raw ISO ("2026-12-28") truncates to "202…" in tight
  /// rows, so cards should render this instead. (P1-4)
  String get routeDateLabel {
    final d = DateTime.tryParse(routeDate);
    if (d == null) return routeDate;
    final now = DateTime.now();
    final diff = DateTime(d.year, d.month, d.day)
        .difference(DateTime(now.year, now.month, now.day))
        .inDays;
    if (diff == 0) return 'Today';
    if (diff == 1) return 'Tomorrow';
    if (diff == -1) return 'Yesterday';
    const days = ['Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat', 'Sun'];
    const months = [
      'Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun',
      'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec',
    ];
    return '${days[d.weekday - 1]}, ${months[d.month - 1]} ${d.day}, ${d.year}';
  }

  /// Delivery progress as a whole-number percentage (0–100). (P1-4)
  int get progressPct =>
      stopCount > 0 ? ((completedStops / stopCount) * 100).round() : 0;

  factory RouteModel.fromJson(Map<String, dynamic> json) => RouteModel(
        id: json['id'] as String,
        driverName: json['driverName'] as String?,
        truckNumber: json['truckNumber'] as String?,
        routeDate: json['routeDate'] as String,
        status: json['status'] as String? ?? 'PLANNED',
        stopCount: json['stopCount'] as int? ?? 0,
        completedStopCount: json['completedStopCount'] as int? ?? 0,
        stops: (json['stops'] as List? ?? [])
            .map((e) => RouteStop.fromJson(e as Map<String, dynamic>))
            .toList(),
        refNumber: json['refNumber'] as String?,
        notes: json['notes'] as String?,
        warehouseId: json['warehouseId'] as String?,
        warehouseName: json['warehouseName'] as String?,
        loadConfirmedAt: _parseDateTime(json['loadConfirmedAt']),
        preTripConfirmedAt: _parseDateTime(json['preTripConfirmedAt']),
      );

  // Jackson serializes LocalDateTime as [year,month,day,h,m,s] by default.
  // Handle both that and ISO strings defensively.
  static String? _parseDateTime(dynamic v) {
    if (v == null) return null;
    if (v is String) return v;
    if (v is List && v.length >= 6) {
      final pad = (dynamic n) => n.toString().padLeft(2, '0');
      return '${v[0]}-${pad(v[1])}-${pad(v[2])}T${pad(v[3])}:${pad(v[4])}:${pad(v[5])}';
    }
    return null;
  }
}
