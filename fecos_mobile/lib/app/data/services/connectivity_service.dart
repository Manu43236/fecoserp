import 'package:connectivity_plus/connectivity_plus.dart';
import 'package:get/get.dart';

class ConnectivityService extends GetxService {
  final isOnline = true.obs;

  @override
  void onInit() {
    super.onInit();
    // Seed the initial state — onConnectivityChanged only fires on change, so
    // an app launched offline would otherwise stay stuck at the `true` default.
    Connectivity().checkConnectivity().then((results) {
      isOnline.value = !results.contains(ConnectivityResult.none);
    });
    Connectivity().onConnectivityChanged.listen((results) {
      isOnline.value = !results.contains(ConnectivityResult.none);
    });
  }
}
