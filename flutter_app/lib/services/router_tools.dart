import 'dart:convert';
import '../models/router_models.dart';
import 'diagnostics_engine.dart';
import 'router_drivers.dart';

class RouterToolExecutor {
  RouterToolExecutor({
    required this.driverProvider,
    required this.gatewayProvider,
    required this.diagnostics,
    this.onMutated,
  });

  final RouterDriver Function() driverProvider;
  final String Function() gatewayProvider;
  final DiagnosticsEngine diagnostics;
  final void Function()? onMutated;

  static List<Map<String, dynamic>> get toolSchemas => [
        {
          'name': 'router_get_status',
          'description': 'Get router model (HG531 V1), WAN IP, uptime, and negotiated legacy TLS version.',
          'inputSchema': {'type': 'object', 'properties': {}},
        },
        {
          'name': 'router_get_dsl_stats',
          'description': 'Read DSL sync speed (kbps), SNR margin (dB), attenuation, CRC errors, and quality verdict.',
          'inputSchema': {'type': 'object', 'properties': {}},
        },
        {
          'name': 'router_diagnose_speed',
          'description': 'Run full speed diagnostics: ping, jitter, DNS latency benchmarks, WiFi channels, issues & recommendations.',
          'inputSchema': {'type': 'object', 'properties': {}},
        },
        {
          'name': 'router_get_wifi_config',
          'description': 'Get current WiFi settings (SSID, channel, bandwidth, encryption, TX power, WPS).',
          'inputSchema': {'type': 'object', 'properties': {}},
        },
        {
          'name': 'router_update_wifi',
          'description': 'Update WiFi SSID, password, channel, bandwidth, hidden, tx_power_percent, short_gi, aes_only, wps_enabled.',
          'inputSchema': {
            'type': 'object',
            'properties': {
              'ssid': {'type': 'string'},
              'password': {'type': 'string'},
              'channel': {'type': 'integer'},
              'bandwidth': {'type': 'string'},
              'hidden': {'type': 'boolean'},
              'tx_power_percent': {'type': 'integer'},
              'short_gi': {'type': 'boolean'},
              'aes_only': {'type': 'boolean'},
              'wps_enabled': {'type': 'boolean'},
            },
          },
        },
        {
          'name': 'router_auto_optimize',
          'description': 'One-tap speed optimizer: best channel + WPA2-AES + WMM + Short GI + 100% TX + close WPS + fastest DNS + QoS.',
          'inputSchema': {'type': 'object', 'properties': {}},
        },
        {
          'name': 'router_list_devices',
          'description': 'List all connected WiFi/LAN devices with IP, MAC, signal dBm, and block status.',
          'inputSchema': {'type': 'object', 'properties': {}},
        },
        {
          'name': 'router_block_device',
          'description': 'Block or unblock a device by MAC address.',
          'inputSchema': {
            'type': 'object',
            'properties': {
              'mac_address': {'type': 'string'},
              'blocked': {'type': 'boolean'},
            },
            'required': ['mac_address', 'blocked'],
          },
        },
        {
          'name': 'router_set_dns',
          'description': 'Set primary and secondary DNS servers on the router.',
          'inputSchema': {
            'type': 'object',
            'properties': {
              'primary_dns': {'type': 'string'},
              'secondary_dns': {'type': 'string'},
            },
            'required': ['primary_dns'],
          },
        },
        {
          'name': 'router_set_qos',
          'description': 'Set QoS priority preset: balanced | gaming | streaming | download.',
          'inputSchema': {
            'type': 'object',
            'properties': {
              'enabled': {'type': 'boolean'},
              'preset': {'type': 'string'},
            },
            'required': ['preset'],
          },
        },
        {
          'name': 'router_reboot',
          'description': 'Reboot the router.',
          'inputSchema': {'type': 'object', 'properties': {}},
        },
        {
          'name': 'router_change_admin_password',
          'description': 'Change router admin username and password.',
          'inputSchema': {
            'type': 'object',
            'properties': {
              'current_password': {'type': 'string'},
              'new_username': {'type': 'string'},
              'new_password': {'type': 'string'},
            },
            'required': ['current_password', 'new_password'],
          },
        },
      ];

  Future<String> execute(String name, Map<String, dynamic> args) async {
    final driver = driverProvider();
    try {
      switch (name) {
        case 'router_get_status':
          return prettyJson((await driver.getSystemStatus()).toJson());
        case 'router_get_dsl_stats':
          return prettyJson((await driver.getDslStats()).toJson());
        case 'router_diagnose_speed':
          return prettyJson((await diagnostics.runFullDiagnostics(driver, gatewayProvider())).toJson());
        case 'router_get_wifi_config':
          return prettyJson((await driver.getWifiConfig()).toJson());
        case 'router_update_wifi':
          final cur = await driver.getWifiConfig();
          final res = await driver.updateWifiConfig(cur.copyWith(
            ssid: args['ssid'] as String?,
            password: args['password'] as String?,
            channel: (args['channel'] as num?)?.toInt(),
            bandwidth: args['bandwidth'] as String?,
            hidden: args['hidden'] as bool?,
            txPowerPercent: (args['tx_power_percent'] as num?)?.toInt(),
            shortGuardInterval: args['short_gi'] as bool?,
            encryption: args['aes_only'] == true ? 'AESEncryption' : null,
            wpsEnabled: args['wps_enabled'] as bool?,
          ));
          onMutated?.call();
          return prettyJson(res.toJson());
        case 'router_auto_optimize':
          final res = await diagnostics.autoOptimize(driver, gatewayProvider());
          onMutated?.call();
          return prettyJson(res.toJson());
        case 'router_list_devices':
          final devs = await driver.getConnectedDevices();
          return prettyJson(devs.map((e) => e.toJson()).toList());
        case 'router_block_device':
          final res = await driver.setDeviceBlocked(
            (args['mac_address'] ?? '') as String,
            (args['blocked'] ?? true) as bool,
          );
          onMutated?.call();
          return prettyJson(res.toJson());
        case 'router_set_dns':
          final p = (args['primary_dns'] ?? '1.1.1.1') as String;
          final s = (args['secondary_dns'] ?? (p == '1.1.1.1' ? '1.0.0.1' : '8.8.4.4')) as String;
          final cur = await driver.getDnsConfig();
          final res = await driver.updateDnsConfig(cur.copyWith(primaryDns: p, secondaryDns: s));
          onMutated?.call();
          return prettyJson(res.toJson());
        case 'router_set_qos':
          final res = await driver.updateQosConfig(QosConfig(
            enabled: (args['enabled'] ?? true) as bool,
            preset: (args['preset'] ?? 'balanced') as String,
          ));
          onMutated?.call();
          return prettyJson(res.toJson());
        case 'router_reboot':
          final res = await driver.reboot();
          onMutated?.call();
          return prettyJson(res.toJson());
        case 'router_change_admin_password':
          final res = await driver.changeAdminCredentials(
            (args['current_password'] ?? '') as String,
            (args['new_username'] ?? 'admin') as String,
            (args['new_password'] ?? '') as String,
          );
          onMutated?.call();
          return prettyJson(res.toJson());
        default:
          return jsonEncode({'error': 'Unknown tool: $name'});
      }
    } catch (e) {
      return jsonEncode({'error': e.toString()});
    }
  }
}
