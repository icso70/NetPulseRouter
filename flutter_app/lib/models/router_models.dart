import 'dart:convert';

enum RouterProfileType {
  auto('كشف تلقائي (ذكي)', 'Auto Detect', 'Auto', '192.168.1.1'),
  huaweiHg531V1('WE / Huawei HG531 V1 / HG531s', 'Huawei HG531 V1 / HG531s', 'Huawei', '192.168.1.1'),
  huaweiModern('Huawei HG630 / HG633 / DG8045', 'Huawei Modern (HG630/DG8045)', 'Huawei', '192.168.1.1'),
  zteZxhn('WE / ZTE H108N / H168N / H188A', 'ZTE ZXHN Series', 'ZTE', '192.168.1.1'),
  tpLinkGeneric('TP-Link / D-Link / عام', 'TP-Link / Generic Router', 'Generic', '192.168.0.1'),
  demo('وضع التجربة (محاكاة بدون راوتر)', 'Demo Mode (Simulated)', 'Simulation', '192.168.1.1');

  const RouterProfileType(this.displayNameAr, this.displayNameEn, this.vendor, this.defaultIp);
  final String displayNameAr;
  final String displayNameEn;
  final String vendor;
  final String defaultIp;

  static RouterProfileType fromName(String? name) {
    return RouterProfileType.values.firstWhere(
      (e) => e.name == name,
      orElse: () => RouterProfileType.huaweiHg531V1,
    );
  }
}

class RouterConnectionConfig {
  final String host;
  final int? port;
  final String username;
  final String password;
  final RouterProfileType profile;
  final bool preferHttps;
  final bool forceLegacyTls;
  final int timeoutSeconds;

  const RouterConnectionConfig({
    this.host = '192.168.1.1',
    this.port,
    this.username = 'admin',
    this.password = 'admin',
    this.profile = RouterProfileType.huaweiHg531V1,
    this.preferHttps = true,
    this.forceLegacyTls = true,
    this.timeoutSeconds = 12,
  });

  RouterConnectionConfig copyWith({
    String? host,
    int? port,
    String? username,
    String? password,
    RouterProfileType? profile,
    bool? preferHttps,
    bool? forceLegacyTls,
    int? timeoutSeconds,
  }) =>
      RouterConnectionConfig(
        host: host ?? this.host,
        port: port ?? this.port,
        username: username ?? this.username,
        password: password ?? this.password,
        profile: profile ?? this.profile,
        preferHttps: preferHttps ?? this.preferHttps,
        forceLegacyTls: forceLegacyTls ?? this.forceLegacyTls,
        timeoutSeconds: timeoutSeconds ?? this.timeoutSeconds,
      );

  Map<String, dynamic> toJson() => {
        'host': host,
        'port': port,
        'username': username,
        'password': password,
        'profile': profile.name,
        'preferHttps': preferHttps,
        'forceLegacyTls': forceLegacyTls,
        'timeoutSeconds': timeoutSeconds,
      };

  factory RouterConnectionConfig.fromJson(Map<String, dynamic> j) => RouterConnectionConfig(
        host: (j['host'] ?? '192.168.1.1') as String,
        port: j['port'] as int?,
        username: (j['username'] ?? 'admin') as String,
        password: (j['password'] ?? '') as String,
        profile: RouterProfileType.fromName(j['profile'] as String?),
        preferHttps: (j['preferHttps'] ?? true) as bool,
        forceLegacyTls: (j['forceLegacyTls'] ?? true) as bool,
        timeoutSeconds: (j['timeoutSeconds'] ?? 12) as int,
      );
}

class TlsProbeInfo {
  final bool reachable;
  final String protocol;
  final String tlsVersion;
  final String cipherSuite;
  final bool usedLegacyEngine;
  final String engineName;
  final int httpStatus;
  final String serverHeader;
  final int latencyMs;
  final String notes;

  const TlsProbeInfo({
    this.reachable = false,
    this.protocol = 'none',
    this.tlsVersion = 'غير معروف',
    this.cipherSuite = 'غير معروف',
    this.usedLegacyEngine = false,
    this.engineName = 'Standard',
    this.httpStatus = 0,
    this.serverHeader = '',
    this.latencyMs = 0,
    this.notes = '',
  });

  Map<String, dynamic> toJson() => {
        'reachable': reachable,
        'protocol': protocol,
        'tlsVersion': tlsVersion,
        'cipherSuite': cipherSuite,
        'usedLegacyEngine': usedLegacyEngine,
        'engineName': engineName,
        'httpStatus': httpStatus,
        'serverHeader': serverHeader,
        'latencyMs': latencyMs,
        'notes': notes,
      };
}

class RouterSystemStatus {
  final bool connected;
  final bool isDemo;
  final String modelName;
  final String manufacturer;
  final String firmwareVersion;
  final String hardwareVersion;
  final String serialNumber;
  final int uptimeSeconds;
  final String wanStatus;
  final String wanIp;
  final String pppoeUsername;
  final String gatewayIp;
  final RouterProfileType detectedProfile;
  final TlsProbeInfo tlsInfo;

  const RouterSystemStatus({
    this.connected = false,
    this.isDemo = false,
    this.modelName = 'HG531 V1',
    this.manufacturer = 'Huawei / WE',
    this.firmwareVersion = '—',
    this.hardwareVersion = '—',
    this.serialNumber = '—',
    this.uptimeSeconds = 0,
    this.wanStatus = 'Disconnected',
    this.wanIp = '—',
    this.pppoeUsername = '—',
    this.gatewayIp = '192.168.1.1',
    this.detectedProfile = RouterProfileType.huaweiHg531V1,
    this.tlsInfo = const TlsProbeInfo(),
  });

  Map<String, dynamic> toJson() => {
        'connected': connected,
        'isDemo': isDemo,
        'modelName': modelName,
        'manufacturer': manufacturer,
        'firmwareVersion': firmwareVersion,
        'hardwareVersion': hardwareVersion,
        'serialNumber': serialNumber,
        'uptimeSeconds': uptimeSeconds,
        'wanStatus': wanStatus,
        'wanIp': wanIp,
        'pppoeUsername': pppoeUsername,
        'gatewayIp': gatewayIp,
        'detectedProfile': detectedProfile.name,
        'tlsInfo': tlsInfo.toJson(),
      };
}

class DslLineStats {
  final String lineStatus;
  final String modulation;
  final int downstreamRateKbps;
  final int upstreamRateKbps;
  final int downstreamMaxRateKbps;
  final int upstreamMaxRateKbps;
  final double downstreamSnrDb;
  final double upstreamSnrDb;
  final double downstreamAttenuationDb;
  final double upstreamAttenuationDb;
  final int crcErrorsDown;
  final int fecErrorsDown;
  final int hecErrorsDown;
  final int qualityScore;
  final String qualityVerdictAr;

  const DslLineStats({
    this.lineStatus = '—',
    this.modulation = '—',
    this.downstreamRateKbps = 0,
    this.upstreamRateKbps = 0,
    this.downstreamMaxRateKbps = 0,
    this.upstreamMaxRateKbps = 0,
    this.downstreamSnrDb = 0,
    this.upstreamSnrDb = 0,
    this.downstreamAttenuationDb = 0,
    this.upstreamAttenuationDb = 0,
    this.crcErrorsDown = 0,
    this.fecErrorsDown = 0,
    this.hecErrorsDown = 0,
    this.qualityScore = 0,
    this.qualityVerdictAr = 'اضغط فحص لقراءة حالة خط الـ DSL',
  });

  Map<String, dynamic> toJson() => {
        'lineStatus': lineStatus,
        'modulation': modulation,
        'downstreamRateKbps': downstreamRateKbps,
        'upstreamRateKbps': upstreamRateKbps,
        'downstreamMaxRateKbps': downstreamMaxRateKbps,
        'upstreamMaxRateKbps': upstreamMaxRateKbps,
        'downstreamSnrDb': downstreamSnrDb,
        'upstreamSnrDb': upstreamSnrDb,
        'downstreamAttenuationDb': downstreamAttenuationDb,
        'upstreamAttenuationDb': upstreamAttenuationDb,
        'crcErrorsDown': crcErrorsDown,
        'fecErrorsDown': fecErrorsDown,
        'hecErrorsDown': hecErrorsDown,
        'qualityScore': qualityScore,
        'qualityVerdictAr': qualityVerdictAr,
      };
}

class WifiConfig {
  final bool enabled;
  final String ssid;
  final String password;
  final bool passwordMaskedByRouter;
  final bool hidden;
  final int channel;
  final bool autoChannel;
  final String bandwidth; // "20", "40", "20/40"
  final String standard; // "b/g/n", "g/n", "n"
  final int txPowerPercent;
  final int maxClients;
  final bool wmmEnabled;
  final bool shortGuardInterval;
  final bool apIsolation;
  final String securityMode;
  final String encryption; // "AESEncryption" | "TKIPandAESEncryption"
  final bool wpsEnabled;

  const WifiConfig({
    this.enabled = true,
    this.ssid = '',
    this.password = '',
    this.passwordMaskedByRouter = false,
    this.hidden = false,
    this.channel = 6,
    this.autoChannel = true,
    this.bandwidth = '20/40',
    this.standard = 'b/g/n',
    this.txPowerPercent = 100,
    this.maxClients = 32,
    this.wmmEnabled = true,
    this.shortGuardInterval = true,
    this.apIsolation = false,
    this.securityMode = '11i',
    this.encryption = 'AESEncryption',
    this.wpsEnabled = false,
  });

  WifiConfig copyWith({
    bool? enabled,
    String? ssid,
    String? password,
    bool? passwordMaskedByRouter,
    bool? hidden,
    int? channel,
    bool? autoChannel,
    String? bandwidth,
    String? standard,
    int? txPowerPercent,
    int? maxClients,
    bool? wmmEnabled,
    bool? shortGuardInterval,
    bool? apIsolation,
    String? securityMode,
    String? encryption,
    bool? wpsEnabled,
  }) =>
      WifiConfig(
        enabled: enabled ?? this.enabled,
        ssid: ssid ?? this.ssid,
        password: password ?? this.password,
        passwordMaskedByRouter: passwordMaskedByRouter ?? this.passwordMaskedByRouter,
        hidden: hidden ?? this.hidden,
        channel: channel ?? this.channel,
        autoChannel: autoChannel ?? this.autoChannel,
        bandwidth: bandwidth ?? this.bandwidth,
        standard: standard ?? this.standard,
        txPowerPercent: txPowerPercent ?? this.txPowerPercent,
        maxClients: maxClients ?? this.maxClients,
        wmmEnabled: wmmEnabled ?? this.wmmEnabled,
        shortGuardInterval: shortGuardInterval ?? this.shortGuardInterval,
        apIsolation: apIsolation ?? this.apIsolation,
        securityMode: securityMode ?? this.securityMode,
        encryption: encryption ?? this.encryption,
        wpsEnabled: wpsEnabled ?? this.wpsEnabled,
      );

  Map<String, dynamic> toJson() => {
        'enabled': enabled,
        'ssid': ssid,
        'passwordMaskedByRouter': passwordMaskedByRouter,
        'hidden': hidden,
        'channel': channel,
        'autoChannel': autoChannel,
        'bandwidth': bandwidth,
        'standard': standard,
        'txPowerPercent': txPowerPercent,
        'maxClients': maxClients,
        'wmmEnabled': wmmEnabled,
        'shortGuardInterval': shortGuardInterval,
        'apIsolation': apIsolation,
        'securityMode': securityMode,
        'encryption': encryption,
        'wpsEnabled': wpsEnabled,
      };
}

class ConnectedDevice {
  final String name;
  final String ipAddress;
  final String macAddress;
  final String connectionType;
  final int? signalDbm;
  final String leaseTimeRemaining;
  final bool isBlocked;

  const ConnectedDevice({
    required this.name,
    required this.ipAddress,
    required this.macAddress,
    required this.connectionType,
    this.signalDbm,
    this.leaseTimeRemaining = '—',
    this.isBlocked = false,
  });

  ConnectedDevice copyWith({bool? isBlocked}) => ConnectedDevice(
        name: name,
        ipAddress: ipAddress,
        macAddress: macAddress,
        connectionType: connectionType,
        signalDbm: signalDbm,
        leaseTimeRemaining: leaseTimeRemaining,
        isBlocked: isBlocked ?? this.isBlocked,
      );

  Map<String, dynamic> toJson() => {
        'name': name,
        'ipAddress': ipAddress,
        'macAddress': macAddress,
        'connectionType': connectionType,
        'signalDbm': signalDbm,
        'leaseTimeRemaining': leaseTimeRemaining,
        'isBlocked': isBlocked,
      };
}

class DnsConfig {
  final String primaryDns;
  final String secondaryDns;
  final bool dhcpEnabled;
  final String dhcpStartIp;
  final String dhcpEndIp;
  final int dhcpLeaseSeconds;

  const DnsConfig({
    this.primaryDns = '1.1.1.1',
    this.secondaryDns = '1.0.0.1',
    this.dhcpEnabled = true,
    this.dhcpStartIp = '192.168.1.2',
    this.dhcpEndIp = '192.168.1.254',
    this.dhcpLeaseSeconds = 86400,
  });

  DnsConfig copyWith({String? primaryDns, String? secondaryDns}) => DnsConfig(
        primaryDns: primaryDns ?? this.primaryDns,
        secondaryDns: secondaryDns ?? this.secondaryDns,
        dhcpEnabled: dhcpEnabled,
        dhcpStartIp: dhcpStartIp,
        dhcpEndIp: dhcpEndIp,
        dhcpLeaseSeconds: dhcpLeaseSeconds,
      );

  Map<String, dynamic> toJson() => {
        'primaryDns': primaryDns,
        'secondaryDns': secondaryDns,
        'dhcpEnabled': dhcpEnabled,
        'dhcpStartIp': dhcpStartIp,
        'dhcpEndIp': dhcpEndIp,
        'dhcpLeaseSeconds': dhcpLeaseSeconds,
      };
}

class QosConfig {
  final bool enabled;
  final String preset; // balanced | gaming | streaming | download

  const QosConfig({this.enabled = true, this.preset = 'balanced'});

  QosConfig copyWith({bool? enabled, String? preset}) =>
      QosConfig(enabled: enabled ?? this.enabled, preset: preset ?? this.preset);

  Map<String, dynamic> toJson() => {'enabled': enabled, 'preset': preset};
}

class MacFilterConfig {
  final bool enabled;
  final String mode; // blacklist | whitelist
  final List<String> macAddresses;

  const MacFilterConfig({
    this.enabled = false,
    this.mode = 'blacklist',
    this.macAddresses = const [],
  });

  Map<String, dynamic> toJson() => {
        'enabled': enabled,
        'mode': mode,
        'macAddresses': macAddresses,
      };
}

class DnsBenchmarkResult {
  final String name;
  final String primaryIp;
  final String secondaryIp;
  final int latencyMs;
  final bool reachable;

  const DnsBenchmarkResult({
    required this.name,
    required this.primaryIp,
    required this.secondaryIp,
    required this.latencyMs,
    required this.reachable,
  });

  Map<String, dynamic> toJson() => {
        'name': name,
        'primaryIp': primaryIp,
        'secondaryIp': secondaryIp,
        'latencyMs': latencyMs,
        'reachable': reachable,
      };
}

class ChannelRecommendation {
  final int channel;
  final int interferenceScore;
  final bool isRecommended;

  const ChannelRecommendation({
    required this.channel,
    required this.interferenceScore,
    this.isRecommended = false,
  });

  Map<String, dynamic> toJson() => {
        'channel': channel,
        'interferenceScore': interferenceScore,
        'isRecommended': isRecommended,
      };
}

class NetworkDiagnosticReport {
  final int healthScore;
  final int gatewayPingMs;
  final int internetPingMs;
  final int jitterMs;
  final List<DnsBenchmarkResult> dnsBenchmarks;
  final List<ChannelRecommendation> channelAnalysis;
  final int recommendedChannel;
  final String recommendedDns;
  final List<String> issues;
  final List<String> recommendations;
  final String summaryAr;

  const NetworkDiagnosticReport({
    required this.healthScore,
    required this.gatewayPingMs,
    required this.internetPingMs,
    required this.jitterMs,
    required this.dnsBenchmarks,
    required this.channelAnalysis,
    required this.recommendedChannel,
    required this.recommendedDns,
    required this.issues,
    required this.recommendations,
    required this.summaryAr,
  });

  Map<String, dynamic> toJson() => {
        'healthScore': healthScore,
        'gatewayPingMs': gatewayPingMs,
        'internetPingMs': internetPingMs,
        'jitterMs': jitterMs,
        'dnsBenchmarks': dnsBenchmarks.map((e) => e.toJson()).toList(),
        'channelAnalysis': channelAnalysis.map((e) => e.toJson()).toList(),
        'recommendedChannel': recommendedChannel,
        'recommendedDns': recommendedDns,
        'issues': issues,
        'recommendations': recommendations,
        'summaryAr': summaryAr,
      };
}

class OptimizationResult {
  final bool success;
  final List<String> appliedActions;
  final List<String> skippedActions;
  final String message;
  final int newHealthEstimate;

  const OptimizationResult({
    required this.success,
    required this.appliedActions,
    this.skippedActions = const [],
    required this.message,
    this.newHealthEstimate = 0,
  });

  Map<String, dynamic> toJson() => {
        'success': success,
        'appliedActions': appliedActions,
        'skippedActions': skippedActions,
        'message': message,
        'newHealthEstimate': newHealthEstimate,
      };
}

class RouterActionResult {
  final bool success;
  final String message;
  final String rawDetails;

  const RouterActionResult(this.success, this.message, [this.rawDetails = '']);

  Map<String, dynamic> toJson() => {
        'success': success,
        'message': message,
        'rawDetails': rawDetails,
      };
}

class HttpLogEntry {
  final String method;
  final String url;
  final int statusCode;
  final int durationMs;
  final String engine;
  final String note;

  const HttpLogEntry({
    required this.method,
    required this.url,
    required this.statusCode,
    required this.durationMs,
    required this.engine,
    this.note = '',
  });
}

class ChatMessage {
  final bool isUser;
  final String text;
  final List<String> toolCalls;

  const ChatMessage({
    required this.isUser,
    required this.text,
    this.toolCalls = const [],
  });
}

String prettyJson(Object data) => const JsonEncoder.withIndent('  ').convert(data);

String formatUptime(int seconds) {
  if (seconds <= 0) return '—';
  final d = seconds ~/ 86400;
  final h = (seconds % 86400) ~/ 3600;
  final m = (seconds % 3600) ~/ 60;
  return d > 0 ? '$dي $hس $mد' : '$hس $mد';
}
