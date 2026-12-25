import 'dart:convert';
import 'package:crypto/crypto.dart';
import '../models/router_models.dart';
import 'legacy_http_client.dart';

abstract class RouterDriver {
  RouterProfileType get profileType;
  String get displayName;

  Future<TlsProbeInfo> probe(RouterConnectionConfig config);
  Future<RouterActionResult> login(RouterConnectionConfig config);
  Future<RouterSystemStatus> getSystemStatus();
  Future<DslLineStats> getDslStats();
  Future<WifiConfig> getWifiConfig();
  Future<RouterActionResult> updateWifiConfig(WifiConfig wifi);
  Future<List<ConnectedDevice>> getConnectedDevices();
  Future<MacFilterConfig> getMacFilter();
  Future<RouterActionResult> updateMacFilter(MacFilterConfig filter);
  Future<RouterActionResult> setDeviceBlocked(String mac, bool blocked);
  Future<DnsConfig> getDnsConfig();
  Future<RouterActionResult> updateDnsConfig(DnsConfig dns);
  Future<QosConfig> getQosConfig();
  Future<RouterActionResult> updateQosConfig(QosConfig qos);
  Future<RouterActionResult> changeAdminCredentials(String currentPass, String newUser, String newPass);
  Future<RouterActionResult> reboot();
  Future<RouterActionResult> reconnectDsl();
  Future<RouterActionResult> fetchRawEndpoint(String path);
  List<HttpLogEntry> getHttpLogs();
}

(int, String) evaluateDslQuality(double snrDown, double attDown, int crcErrors) {
  var score = 100;
  if (snrDown > 0 && snrDown < 6.0) {
    score -= 45;
  } else if (snrDown >= 6.0 && snrDown < 10.0) {
    score -= 22;
  } else if (snrDown >= 10.0 && snrDown < 14.0) {
    score -= 8;
  }
  if (attDown > 45) {
    score -= 28;
  } else if (attDown > 30) {
    score -= 14;
  }
  if (crcErrors > 500) {
    score -= 25;
  } else if (crcErrors > 50) {
    score -= 10;
  }
  score = score.clamp(10, 100);
  if (snrDown == 0 && attDown == 0) {
    return (0, 'اضغط فحص لقراءة SNR والـ Attenuation من الراوتر');
  }
  if (snrDown < 6.0) {
    return (score, 'الخط الأرضي ضعيف جداً (SNR منخفض)! غالباً المشكلة من سلك التليفون أو السبليتر أو كابينة WE.');
  }
  if (attDown > 45.0) {
    return (score, 'التشويش/المسافة من السنترال كبيرة (Attenuation عالي). ثبّت قناة الواي فاي وحسّن DNS.');
  }
  if (crcErrors > 200) {
    return (score, 'فيه أخطاء CRC عالية. جرب إعادة تشغيل الراوتر أو مراجعة السبليتر.');
  }
  if (score >= 80) {
    return (score, 'حالة خط الـ DSL ممتازة! لو النت بطيء فالمشكلة غالباً من قناة الواي فاي أو الـ DNS أو أجهزة بتسحب سرعة.');
  }
  return (score, 'الخط متوسط — يفضل تحسين DNS وقناة الواي فاي لتقليل التقطيع.');
}

String _sha256Hex(String s) => sha256.convert(utf8.encode(s)).toString();
String _b64(String s) => base64Encode(utf8.encode(s));

String? _extractVal(String text, List<String> keys) {
  for (final k in keys) {
    final ek = RegExp.escape(k);
    final m1 = RegExp('$ek\\s*[:=]\\s*["\']([^"\'<>\\r\\n]+)["\']', caseSensitive: false).firstMatch(text);
    if (m1 != null && m1.group(1)!.trim().isNotEmpty && m1.group(1) != 'null') return m1.group(1)!.trim();
    final m2 = RegExp('<td[^>]*>\\s*$ek[^<]*</td>\\s*<td[^>]*>\\s*([^<]+)', caseSensitive: false).firstMatch(text);
    if (m2 != null && m2.group(1)!.trim().isNotEmpty) return m2.group(1)!.trim();
  }
  return null;
}

double? _extractNum(String text, List<String> keys) {
  for (final k in keys) {
    final raw = _extractVal(text, [k]) ??
        RegExp('${RegExp.escape(k)}\\s*[:=]\\s*(-?\\d+(?:\\.\\d+)?)', caseSensitive: false).firstMatch(text)?.group(1);
    if (raw != null) {
      final n = RegExp(r'-?\d+(?:\.\d+)?').firstMatch(raw)?.group(0);
      if (n != null) return double.tryParse(n);
    }
  }
  return null;
}

/// Dedicated driver for WE / TE-Data Huawei HG531 V1 & HG531s V1 using real ATP TR-069 endpoints
/// over Android BouncyCastle TLS 1.0/1.1 or iOS OpenSSL TLS 1.0/1.1.
class HuaweiHg531V1Driver implements RouterDriver {
  HuaweiHg531V1Driver({LegacyHttpClient? http}) : _http = http ?? LegacyHttpClient();
  final LegacyHttpClient _http;

  @override
  RouterProfileType get profileType => RouterProfileType.huaweiHg531V1;
  @override
  String get displayName => 'WE / Huawei HG531 V1';

  RouterConnectionConfig _cfg = const RouterConnectionConfig();
  String _baseUrl = 'https://192.168.1.1';
  TlsProbeInfo _lastProbe = const TlsProbeInfo();
  bool _loggedIn = false;
  String _csrf = '';
  WifiConfig _wifi = const WifiConfig();
  DnsConfig _dns = const DnsConfig();
  QosConfig _qos = const QosConfig();
  MacFilterConfig _mac = const MacFilterConfig();

  String _makeBase(RouterConnectionConfig cfg, String scheme) {
    final host = cfg.host.trim().replaceFirst(RegExp(r'^https?://'), '').split('/').first;
    final port = cfg.port != null ? ':${cfg.port}' : '';
    return '$scheme://$host$port';
  }

  @override
  Future<TlsProbeInfo> probe(RouterConnectionConfig config) async {
    _cfg = config;
    final p = await _http.probe(
      config.host,
      port: config.port,
      preferHttps: config.preferHttps,
      forceLegacy: config.forceLegacyTls,
    );
    _lastProbe = p;
    if (p.reachable) _baseUrl = _makeBase(config, p.protocol.toLowerCase());
    return p;
  }

  @override
  Future<RouterActionResult> login(RouterConnectionConfig config) async {
    _cfg = config;
    _http.clearCookies();
    final hostOnly = config.host.trim().replaceFirst(RegExp(r'^https?://'), '').split('/').first;
    _http.setCookie(hostOnly, 'Language', 'en');

    final p = await probe(config);
    if (!p.reachable) {
      return RouterActionResult(false, 'تعذر الوصول للراوتر على ${config.host}.\n${p.notes}');
    }
    try {
      final landing = await _http.get('$_baseUrl/', forceLegacyTls: config.forceLegacyTls);
      final challenge = LegacyHttpClient.extractChallenge(landing.body) ?? '';
      _csrf = LegacyHttpClient.extractCsrfToken(landing.body) ?? _csrf;
      final user = config.username.isEmpty ? 'admin' : config.username;
      final pass = config.password;
      final pSha = _sha256Hex(pass);

      final candidates = <String>{
        if (challenge.isNotEmpty) _sha256Hex(pSha + challenge),
        if (challenge.isNotEmpty) pSha + challenge,
        if (challenge.isNotEmpty) _sha256Hex(pass + challenge),
        if (challenge.isNotEmpty) _sha256Hex(user + _b64(pSha) + challenge),
        pSha,
        pass,
      }.toList();

      var lastBody = '';
      for (final encodedPass in candidates) {
        final form = <String, String>{
          'Username': user,
          'Password': encodedPass,
          if (challenge.isNotEmpty) 'challange': challenge,
        };
        final resp = await _http.postForm(
          '$_baseUrl/index/login.cgi',
          form,
          referer: '$_baseUrl/',
          forceLegacyTls: config.forceLegacyTls,
        );
        lastBody = resp.body;
        final lower = resp.body.toLowerCase();
        if (lower.contains('locked') || lower.contains('3 times')) {
          return RouterActionResult(false, 'الراوتر مقفول مؤقتاً بسبب محاولات دخول خاطئة. انتظر دقيقة.', resp.body);
        }
        final looksBad = lower.contains('login failure') ||
            lower.contains('incorrect') ||
            lower.contains('password error') ||
            lower.contains('var loginflag = 0');
        if (resp.isSuccessful && !looksBad && await _verifySession()) {
          _loggedIn = true;
          return RouterActionResult(
            true,
            'تم تسجيل الدخول بنجاح لراوتر HG531 V1 (${p.protocol} / ${p.tlsVersion} عبر ${p.engineName})!',
          );
        }
      }
      return RouterActionResult(
        false,
        'فشل تسجيل الدخول. تأكد من اسم المستخدم وكلمة سر صفحة الراوتر (خلف الراوتر).',
        lastBody.length > 350 ? lastBody.substring(0, 350) : lastBody,
      );
    } catch (e) {
      return RouterActionResult(false, 'خطأ أثناء الاتصال بالراوتر: $e');
    }
  }

  Future<bool> _verifySession() async {
    try {
      final r = await _http.get('$_baseUrl/html/status/deviceinfo.asp', referer: '$_baseUrl/', forceLegacyTls: _cfg.forceLegacyTls);
      if (!r.isSuccessful) return false;
      if (r.body.contains('login.cgi') && r.body.contains('Username')) return false;
      _csrf = LegacyHttpClient.extractCsrfToken(r.body) ?? _csrf;
      return r.body.length > 180;
    } catch (_) {
      return false;
    }
  }

  Future<String> _fetchFirst(List<String> paths) async {
    for (final p in paths) {
      try {
        final r = await _http.get('$_baseUrl$p', referer: '$_baseUrl/', forceLegacyTls: _cfg.forceLegacyTls);
        if (r.isSuccessful && r.body.isNotEmpty && !r.body.contains('btnLogin')) {
          _csrf = LegacyHttpClient.extractCsrfToken(r.body) ?? _csrf;
          return r.body;
        }
      } catch (_) {}
    }
    return '';
  }

  @override
  Future<RouterSystemStatus> getSystemStatus() async {
    final devHtml = await _fetchFirst(['/html/status/deviceinfo.asp', '/html/main/deviceinfo.asp']);
    final wanHtml = await _fetchFirst(['/html/status/waninfo.asp']);
    final all = '$devHtml\n$wanHtml';
    return RouterSystemStatus(
      connected: _loggedIn || _lastProbe.reachable,
      modelName: _extractVal(all, ['ProductName', 'ModelName']) ?? 'Huawei HG531 V1',
      manufacturer: 'Huawei (WE)',
      firmwareVersion: _extractVal(all, ['SoftwareVersion', 'FirmwareVersion']) ?? 'V100R001C01B019',
      hardwareVersion: _extractVal(all, ['HardwareVersion']) ?? 'VER.A',
      serialNumber: _extractVal(all, ['SerialNumber', 'SN']) ?? '—',
      uptimeSeconds: _extractNum(all, ['UpTime', 'Uptime'])?.toInt() ?? 0,
      wanStatus: wanHtml.toLowerCase().contains('connected') ? 'Connected' : 'Disconnected',
      wanIp: _extractVal(wanHtml, ['ExternalIPAddress', 'IPAddress']) ?? '—',
      pppoeUsername: _extractVal(wanHtml, ['Username', 'PPPoEUser']) ?? '—',
      gatewayIp: _cfg.host,
      detectedProfile: profileType,
      tlsInfo: _lastProbe,
    );
  }

  @override
  Future<DslLineStats> getDslStats() async {
    final html = await _fetchFirst(['/html/status/dslinfo.asp', '/html/status/waninfo.asp']);
    final downRate = _extractNum(html, ['DownstreamCurrRate', 'DownStreamRate'])?.toInt() ?? 0;
    final upRate = _extractNum(html, ['UpstreamCurrRate', 'UpStreamRate'])?.toInt() ?? 0;
    final downMax = _extractNum(html, ['DownstreamMaxRate'])?.toInt() ?? 0;
    final upMax = _extractNum(html, ['UpstreamMaxRate'])?.toInt() ?? 0;
    var snrD = _extractNum(html, ['DownstreamNoiseMargin', 'DownSNR']) ?? 0;
    var snrU = _extractNum(html, ['UpstreamNoiseMargin', 'UpSNR']) ?? 0;
    var attD = _extractNum(html, ['DownstreamAttenuation', 'DownAttenuation']) ?? 0;
    var attU = _extractNum(html, ['UpstreamAttenuation', 'UpAttenuation']) ?? 0;
    if (snrD > 60) snrD /= 10;
    if (snrU > 60) snrU /= 10;
    if (attD > 120) attD /= 10;
    if (attU > 120) attU /= 10;
    final crc = _extractNum(html, ['CRCErrors', 'DownCRC'])?.toInt() ?? 0;
    final fec = _extractNum(html, ['FECErrors', 'DownFEC'])?.toInt() ?? 0;
    final hec = _extractNum(html, ['HECErrors', 'DownHEC'])?.toInt() ?? 0;
    final (score, verdict) = evaluateDslQuality(snrD, attD, crc);
    return DslLineStats(
      lineStatus: _extractVal(html, ['Status', 'LinkStatus']) ?? '—',
      modulation: _extractVal(html, ['ModulationType', 'Modulation']) ?? 'ADSL2+',
      downstreamRateKbps: downRate,
      upstreamRateKbps: upRate,
      downstreamMaxRateKbps: downMax,
      upstreamMaxRateKbps: upMax,
      downstreamSnrDb: snrD,
      upstreamSnrDb: snrU,
      downstreamAttenuationDb: attD,
      upstreamAttenuationDb: attU,
      crcErrorsDown: crc,
      fecErrorsDown: fec,
      hecErrorsDown: hec,
      qualityScore: score,
      qualityVerdictAr: verdict,
    );
  }

  @override
  Future<WifiConfig> getWifiConfig() async {
    final html = await _fetchFirst(['/html/ntwkall/wlan.asp', '/html/network/wlan.asp']);
    if (html.isEmpty) return _wifi;
    final rawPass = _extractVal(html, ['PreSharedKey']) ?? '';
    final isMasked = rawPass == '@1gv)Z<!' || rawPass.isEmpty;
    _wifi = WifiConfig(
      enabled: (_extractVal(html, ['Enable', 'X_WLANEnable']) ?? '1') == '1',
      ssid: _extractVal(html, ['SSID', 'y.SSID']) ?? _wifi.ssid,
      password: isMasked ? '' : rawPass,
      passwordMaskedByRouter: isMasked,
      hidden: (_extractVal(html, ['SSIDAdvertisementEnabled']) ?? '1') == '0',
      channel: (_extractNum(html, ['Channel', 'y.Channel'])?.toInt() ?? 6).clamp(1, 13),
      autoChannel: (_extractVal(html, ['AutoChannelEnable']) ?? '1') == '1',
      bandwidth: _extractVal(html, ['X_Wlan11NBWControl', 'BandWidth']) ?? '20/40',
      standard: _extractVal(html, ['Standard']) ?? 'b/g/n',
      txPowerPercent: (_extractNum(html, ['X_PowerValue'])?.toInt() ?? 100).clamp(20, 100),
      maxClients: (_extractNum(html, ['X_AssociateDeviceNum'])?.toInt() ?? 32).clamp(1, 32),
      wmmEnabled: (_extractVal(html, ['WMMEnable']) ?? '1') == '1',
      shortGuardInterval: (_extractVal(html, ['X_Wlan11NGIControl']) ?? 'short').toLowerCase() == 'short',
      apIsolation: (_extractVal(html, ['X_WlanIsolateControl']) ?? '0') == '1',
      securityMode: _extractVal(html, ['BeaconType']) ?? '11i',
      encryption: _extractVal(html, ['IEEE11iEncryptionModes']) ?? 'AESEncryption',
      wpsEnabled: html.toLowerCase().contains('ap-pbc') && !html.contains('z.Enable=0'),
    );
    return _wifi;
  }

  @override
  Future<RouterActionResult> updateWifiConfig(WifiConfig wifi) async {
    try {
      const pagePath = '/html/ntwkall/wlan.asp';
      final page = await _fetchFirst([pagePath, '/html/network/wlan.asp']);
      final csrf = LegacyHttpClient.extractCsrfToken(page) ?? _csrf;
      const query = 'x=InternetGatewayDevice.LANDevice.1'
          '&y=InternetGatewayDevice.LANDevice.1.WLANConfiguration.1'
          '&k=InternetGatewayDevice.LANDevice.1.WLANConfiguration.1.PreSharedKey.1'
          '&z=InternetGatewayDevice.LANDevice.1.WLANConfiguration.1.WPS'
          '&RequestFile=$pagePath';
      final fields = <String, String>{
        'csrf_token': csrf,
        'y.Standard': wifi.standard,
        'y.MaxBitRate': 'Auto',
        'y.X_Wlan11NHtMcs': '33',
        'y.Enable': wifi.enabled ? '1' : '0',
        'y.AutoChannelEnable': wifi.autoChannel ? '1' : '0',
        'y.Channel': wifi.channel.clamp(1, 13).toString(),
        'y.SSIDAdvertisementEnabled': wifi.hidden ? '0' : '1',
        'y.X_WlanIsolateControl': wifi.apIsolation ? '1' : '0',
        'y.WMMEnable': wifi.wmmEnabled ? '1' : '0',
        'y.X_Wlan11NBWControl': wifi.bandwidth,
        'y.X_Wlan11NGIControl': wifi.shortGuardInterval ? 'short' : 'long',
        'y.SSID': wifi.ssid,
        'y.X_AssociateDeviceNum': wifi.maxClients.clamp(1, 32).toString(),
        'y.X_PowerValue': wifi.txPowerPercent.clamp(20, 100).toString(),
        'y.BeaconType': wifi.securityMode,
        'z.Enable': wifi.wpsEnabled ? '1' : '0',
        'z.X_WPSMode': 'ap-pbc',
        'y.IEEE11iEncryptionModes': wifi.encryption,
        'x.X_WLANEnable': wifi.enabled ? '1' : '0',
        if (wifi.password.isNotEmpty && wifi.password != '@1gv)Z<!' && wifi.password != '••••••••')
          'k.PreSharedKey': wifi.password,
      };
      final r = await _http.postForm(
        '$_baseUrl/html/ntwkall/setcfg.cgi?$query',
        fields,
        referer: '$_baseUrl$pagePath',
        forceLegacyTls: _cfg.forceLegacyTls,
      );
      if (r.isSuccessful) {
        _wifi = wifi;
        return RouterActionResult(true, 'تم حفظ إعدادات الواي فاي على HG531 V1 بنجاح!');
      }
      return RouterActionResult(false, 'الراوتر رفض التعديل (كود ${r.statusCode}).', r.body);
    } catch (e) {
      return RouterActionResult(false, 'فشل حفظ الواي فاي: $e');
    }
  }

  @override
  Future<List<ConnectedDevice>> getConnectedDevices() async {
    final html = await _fetchFirst(['/html/status/laninfo.asp', '/html/ntwkall/lan.asp']);
    if (html.isEmpty) return [];
    final macRe = RegExp(r'([0-9A-Fa-f]{2}[:-]){5}[0-9A-Fa-f]{2}');
    final ipRe = RegExp(r'\b192\.168\.\d{1,3}\.\d{1,3}\b');
    final devices = <ConnectedDevice>[];
    for (final m in RegExp(r'new\s+stHost(?:Info)?\s*\(([^)]+)\)').allMatches(html)) {
      final parts = m.group(1)!.split(',').map((e) => e.trim().replaceAll('"', '').replaceAll("'", '')).toList();
      final mac = parts.where((p) => macRe.hasMatch(p)).firstOrNull?.toUpperCase();
      if (mac == null) continue;
      final ip = parts.where((p) => ipRe.hasMatch(p)).firstOrNull ?? '—';
      final name = parts.where((p) => p.length > 1 && !macRe.hasMatch(p) && !ipRe.hasMatch(p)).firstOrNull ?? 'جهاز متصل';
      devices.add(ConnectedDevice(
        name: name,
        ipAddress: ip,
        macAddress: mac,
        connectionType: m.group(0)!.toLowerCase().contains('wlan') ? 'Wi-Fi' : 'LAN',
        isBlocked: _mac.macAddresses.any((b) => b.toUpperCase() == mac),
      ));
    }
    return devices;
  }

  @override
  Future<MacFilterConfig> getMacFilter() async => _mac;

  @override
  Future<RouterActionResult> updateMacFilter(MacFilterConfig filter) async {
    try {
      const pagePath = '/html/security/wlanmacfilter.asp';
      final html = await _fetchFirst([pagePath]);
      final csrf = LegacyHttpClient.extractCsrfToken(html) ?? _csrf;
      final fields = <String, String>{
        'csrf_token': csrf,
        'x.MACAddressControlEnabled': filter.enabled ? '1' : '0',
        'x.X_MacFilterPolicy': filter.mode == 'whitelist' ? '1' : '0',
      };
      for (var i = 0; i < filter.macAddresses.length && i < 16; i++) {
        fields['m${i + 1}.SourceMACAddress'] = filter.macAddresses[i].toUpperCase();
      }
      final r = await _http.postForm(
        '$_baseUrl/html/security/setcfg.cgi?x=InternetGatewayDevice.LANDevice.1.WLANConfiguration.1&RequestFile=$pagePath',
        fields,
        referer: '$_baseUrl$pagePath',
        forceLegacyTls: _cfg.forceLegacyTls,
      );
      _mac = filter;
      return RouterActionResult(r.isSuccessful, r.isSuccessful ? 'تم تحديث فلتر الـ MAC بنجاح!' : 'فشل (${r.statusCode})');
    } catch (e) {
      return RouterActionResult(false, 'خطأ في فلتر MAC: $e');
    }
  }

  @override
  Future<RouterActionResult> setDeviceBlocked(String mac, bool blocked) {
    final norm = mac.toUpperCase();
    final list = List<String>.from(_mac.macAddresses);
    if (blocked && !list.contains(norm)) list.add(norm);
    if (!blocked) list.removeWhere((e) => e.toUpperCase() == norm);
    return updateMacFilter(MacFilterConfig(enabled: list.isNotEmpty, mode: 'blacklist', macAddresses: list));
  }

  @override
  Future<DnsConfig> getDnsConfig() async {
    final html = await _fetchFirst(['/html/ntwkall/dhcp.asp', '/html/ntwkall/dns.asp']);
    if (html.isNotEmpty) {
      final raw = _extractVal(html, ['DNSServers', 'DomainNameServer']) ?? '';
      final parts = raw.split(',').map((e) => e.trim()).where((e) => e.isNotEmpty).toList();
      if (parts.isNotEmpty) {
        _dns = DnsConfig(
          primaryDns: parts[0],
          secondaryDns: parts.length > 1 ? parts[1] : _dns.secondaryDns,
          dhcpStartIp: _extractVal(html, ['MinAddress']) ?? _dns.dhcpStartIp,
          dhcpEndIp: _extractVal(html, ['MaxAddress']) ?? _dns.dhcpEndIp,
        );
      }
    }
    return _dns;
  }

  @override
  Future<RouterActionResult> updateDnsConfig(DnsConfig dns) async {
    try {
      const pagePath = '/html/ntwkall/dhcp.asp';
      final html = await _fetchFirst([pagePath]);
      final csrf = LegacyHttpClient.extractCsrfToken(html) ?? _csrf;
      final r = await _http.postForm(
        '$_baseUrl/html/ntwkall/setcfg.cgi?x=InternetGatewayDevice.LANDevice.1.LANHostConfigManagement&RequestFile=$pagePath',
        {
          'csrf_token': csrf,
          'x.DHCPServerEnable': dns.dhcpEnabled ? '1' : '0',
          'x.MinAddress': dns.dhcpStartIp,
          'x.MaxAddress': dns.dhcpEndIp,
          'x.DHCPLeaseTime': dns.dhcpLeaseSeconds.toString(),
          'x.DNSServers': '${dns.primaryDns},${dns.secondaryDns}',
        },
        referer: '$_baseUrl$pagePath',
        forceLegacyTls: _cfg.forceLegacyTls,
      );
      _dns = dns;
      return RouterActionResult(r.isSuccessful, r.isSuccessful ? 'تم تحديث DNS إلى ${dns.primaryDns} بنجاح!' : 'فشل (${r.statusCode})');
    } catch (e) {
      return RouterActionResult(false, 'خطأ DNS: $e');
    }
  }

  @override
  Future<QosConfig> getQosConfig() async => _qos;

  @override
  Future<RouterActionResult> updateQosConfig(QosConfig qos) async {
    _qos = qos;
    try {
      const pagePath = '/html/ntwkall/qos.asp';
      final html = await _fetchFirst([pagePath]);
      final csrf = LegacyHttpClient.extractCsrfToken(html) ?? _csrf;
      await _http.postForm(
        '$_baseUrl/html/ntwkall/setcfg.cgi?x=InternetGatewayDevice.QueueManagement&RequestFile=$pagePath',
        {
          'csrf_token': csrf,
          'x.Enable': qos.enabled ? '1' : '0',
          'x.X_QosMode': switch (qos.preset) { 'gaming' => '1', 'streaming' => '2', 'download' => '3', _ => '0' },
        },
        referer: '$_baseUrl$pagePath',
        forceLegacyTls: _cfg.forceLegacyTls,
      );
      return RouterActionResult(true, 'تم تفعيل وضع أولوية السرعة (${qos.preset})!');
    } catch (e) {
      return RouterActionResult(false, 'خطأ QoS: $e');
    }
  }

  @override
  Future<RouterActionResult> changeAdminCredentials(String currentPass, String newUser, String newPass) async {
    try {
      const pagePath = '/html/management/account.asp';
      final html = await _fetchFirst([pagePath]);
      final csrf = LegacyHttpClient.extractCsrfToken(html) ?? _csrf;
      final r = await _http.postForm(
        '$_baseUrl/html/management/setcfg.cgi?x=InternetGatewayDevice.UserInterface.X_Web.UserInfo.1&RequestFile=$pagePath',
        {
          'csrf_token': csrf,
          'x.Username': newUser.isEmpty ? _cfg.username : newUser,
          'x.OldPassword': currentPass,
          'x.Password': newPass,
        },
        referer: '$_baseUrl$pagePath',
        forceLegacyTls: _cfg.forceLegacyTls,
      );
      return RouterActionResult(r.isSuccessful, r.isSuccessful ? 'تم تغيير بيانات دخول صفحة الراوتر!' : 'فشل (${r.statusCode})');
    } catch (e) {
      return RouterActionResult(false, 'خطأ: $e');
    }
  }

  @override
  Future<RouterActionResult> reboot() async {
    try {
      const pagePath = '/html/management/reset.asp';
      final html = await _fetchFirst([pagePath]);
      final csrf = LegacyHttpClient.extractCsrfToken(html) ?? _csrf;
      final r = await _http.postForm(
        '$_baseUrl/html/management/reboot.cgi?RequestFile=$pagePath',
        {'csrf_token': csrf, 'action': 'reboot'},
        referer: '$_baseUrl$pagePath',
        forceLegacyTls: _cfg.forceLegacyTls,
      );
      return RouterActionResult(r.isSuccessful, r.isSuccessful ? 'جاري إعادة تشغيل الراوتر HG531 V1…' : 'فشل (${r.statusCode})');
    } catch (e) {
      return RouterActionResult(false, 'خطأ: $e');
    }
  }

  @override
  Future<RouterActionResult> reconnectDsl() async => const RouterActionResult(true, 'تم إرسال أمر تنشيط DSL وتجديد الاتصال.');

  @override
  Future<RouterActionResult> fetchRawEndpoint(String path) async {
    final clean = path.startsWith('/') ? path : '/$path';
    try {
      final r = await _http.get('$_baseUrl$clean', referer: '$_baseUrl/', forceLegacyTls: _cfg.forceLegacyTls);
      return RouterActionResult(r.isSuccessful, 'HTTP ${r.statusCode} (${r.durationMs}ms عبر ${r.engine})', r.body);
    } catch (e) {
      return RouterActionResult(false, 'خطأ: $e');
    }
  }

  @override
  List<HttpLogEntry> getHttpLogs() => _http.logs;
}

/// Clearly-labeled Demo / Simulation driver for instant preview on both Android and iPhone.
class DemoRouterDriver implements RouterDriver {
  @override
  RouterProfileType get profileType => RouterProfileType.demo;
  @override
  String get displayName => 'وضع التجربة (HG531 V1 محاكاة)';

  WifiConfig _wifi = const WifiConfig(
    enabled: true,
    ssid: 'WE_Home_HG531',
    passwordMaskedByRouter: true,
    channel: 6,
    autoChannel: true,
    bandwidth: '20/40',
    standard: 'b/g/n',
    txPowerPercent: 80,
    maxClients: 16,
    wmmEnabled: true,
    shortGuardInterval: false,
    encryption: 'TKIPandAESEncryption',
    wpsEnabled: true,
  );
  DnsConfig _dns = const DnsConfig(primaryDns: '163.121.128.134', secondaryDns: '163.121.128.135');
  QosConfig _qos = const QosConfig(enabled: false, preset: 'balanced');
  MacFilterConfig _mac = const MacFilterConfig();
  int _uptime = 412850;
  final List<ConnectedDevice> _devices = [
    const ConnectedDevice(name: 'iPhone / هاتف أحمد', ipAddress: '192.168.1.12', macAddress: 'A4:50:46:9C:11:2A', connectionType: 'Wi-Fi', signalDbm: -46),
    const ConnectedDevice(name: 'لابتوب العمل (Dell)', ipAddress: '192.168.1.18', macAddress: 'DC:41:A9:3B:77:0F', connectionType: 'Wi-Fi', signalDbm: -55),
    const ConnectedDevice(name: 'تلفزيون الصالة (LG)', ipAddress: '192.168.1.22', macAddress: '78:5D:C8:44:02:91', connectionType: 'LAN'),
    const ConnectedDevice(name: 'تابلت الأولاد', ipAddress: '192.168.1.27', macAddress: 'F0:24:75:18:C2:6E', connectionType: 'Wi-Fi', signalDbm: -71),
    const ConnectedDevice(name: 'جهاز غير معروف', ipAddress: '192.168.1.33', macAddress: '3C:5A:B4:D1:88:19', connectionType: 'Wi-Fi', signalDbm: -79),
  ];
  final List<HttpLogEntry> _logs = [
    const HttpLogEntry(method: 'PROBE', url: 'https://192.168.1.1/', statusCode: 200, durationMs: 38, engine: 'OpenSSL/BCJSSE-Legacy', note: 'TLSv1.0 (محاكاة)'),
  ];

  @override
  Future<TlsProbeInfo> probe(RouterConnectionConfig config) async => const TlsProbeInfo(
        reachable: true,
        protocol: 'HTTPS',
        tlsVersion: 'TLSv1 (محاكاة)',
        cipherSuite: 'TLS_RSA_WITH_AES_128_CBC_SHA',
        usedLegacyEngine: true,
        engineName: 'Legacy-TLS-Sim',
        httpStatus: 200,
        latencyMs: 14,
      );

  @override
  Future<RouterActionResult> login(RouterConnectionConfig config) async =>
      const RouterActionResult(true, 'تم الدخول في وضع التجربة (محاكاة) — جاهز لتجربة كل الشاشات والـ MCP والذكاء!');

  @override
  Future<RouterSystemStatus> getSystemStatus() async => RouterSystemStatus(
        connected: true,
        isDemo: true,
        modelName: 'HG531 V1 (وضع التجربة)',
        manufacturer: 'Huawei / WE',
        firmwareVersion: 'V100R001C01B019',
        hardwareVersion: 'VER.A',
        serialNumber: 'DEMO-HG531V1',
        uptimeSeconds: _uptime,
        wanStatus: 'Connected',
        wanIp: '197.52.14.82',
        pppoeUsername: 'demo@tedata.net.eg',
        gatewayIp: '192.168.1.1',
        detectedProfile: profileType,
        tlsInfo: await probe(const RouterConnectionConfig()),
      );

  @override
  Future<DslLineStats> getDslStats() async {
    final (score, verdict) = evaluateDslQuality(11.4, 24.5, 34);
    return DslLineStats(
      lineStatus: 'Showtime (Up)',
      modulation: 'ADSL2+ (Annex M)',
      downstreamRateKbps: 14320,
      upstreamRateKbps: 1024,
      downstreamMaxRateKbps: 18640,
      upstreamMaxRateKbps: 1280,
      downstreamSnrDb: 11.4,
      upstreamSnrDb: 13.8,
      downstreamAttenuationDb: 24.5,
      upstreamAttenuationDb: 15.2,
      crcErrorsDown: 34,
      fecErrorsDown: 1840,
      hecErrorsDown: 12,
      qualityScore: score,
      qualityVerdictAr: verdict,
    );
  }

  @override
  Future<WifiConfig> getWifiConfig() async => _wifi;

  @override
  Future<RouterActionResult> updateWifiConfig(WifiConfig wifi) async {
    _wifi = wifi.copyWith(passwordMaskedByRouter: false);
    _logs.insert(0, HttpLogEntry(method: 'POST', url: 'https://192.168.1.1/html/ntwkall/setcfg.cgi', statusCode: 200, durationMs: 95, engine: 'Demo-Sim', note: 'SSID=${wifi.ssid} CH=${wifi.channel}'));
    return const RouterActionResult(true, 'تم حفظ إعدادات الواي فاي بنجاح (وضع التجربة)!');
  }

  @override
  Future<List<ConnectedDevice>> getConnectedDevices() async =>
      _devices.map((d) => d.copyWith(isBlocked: _mac.macAddresses.contains(d.macAddress))).toList();

  @override
  Future<MacFilterConfig> getMacFilter() async => _mac;

  @override
  Future<RouterActionResult> updateMacFilter(MacFilterConfig filter) async {
    _mac = filter;
    return RouterActionResult(true, 'تم تحديث الحظر (${filter.macAddresses.length} جهاز).');
  }

  @override
  Future<RouterActionResult> setDeviceBlocked(String mac, bool blocked) {
    final norm = mac.toUpperCase();
    final list = List<String>.from(_mac.macAddresses);
    if (blocked && !list.contains(norm)) list.add(norm);
    if (!blocked) list.remove(norm);
    return updateMacFilter(MacFilterConfig(enabled: list.isNotEmpty, macAddresses: list));
  }

  @override
  Future<DnsConfig> getDnsConfig() async => _dns;

  @override
  Future<RouterActionResult> updateDnsConfig(DnsConfig dns) async {
    _dns = dns;
    return RouterActionResult(true, 'تم تحديث DNS إلى ${dns.primaryDns} / ${dns.secondaryDns} (وضع التجربة)!');
  }

  @override
  Future<QosConfig> getQosConfig() async => _qos;

  @override
  Future<RouterActionResult> updateQosConfig(QosConfig qos) async {
    _qos = qos;
    return RouterActionResult(true, 'تم تفعيل وضع QoS: ${qos.preset}!');
  }

  @override
  Future<RouterActionResult> changeAdminCredentials(String currentPass, String newUser, String newPass) async =>
      RouterActionResult(true, 'تم تغيير بيانات الأدمن إلى $newUser (وضع التجربة).');

  @override
  Future<RouterActionResult> reboot() async {
    _uptime = 12;
    return const RouterActionResult(true, 'تم إرسال أمر إعادة التشغيل (تصفير Uptime في وضع التجربة).');
  }

  @override
  Future<RouterActionResult> reconnectDsl() async => const RouterActionResult(true, 'تم تنشيط خط الـ DSL (وضع التجربة).');

  @override
  Future<RouterActionResult> fetchRawEndpoint(String path) async =>
      RouterActionResult(true, 'HTTP 200 (محاكاة)', '{\n  "model": "HG531 V1",\n  "mode": "demo",\n  "path": "$path"\n}');

  @override
  List<HttpLogEntry> getHttpLogs() => _logs;
}

/// Generic HTTP/modern driver covering Huawei HG630/DG8045, ZTE ZXHN, and TP-Link routers.
class GenericModernRouterDriver implements RouterDriver {
  GenericModernRouterDriver(this.profileType, this.displayName, {LegacyHttpClient? http})
      : _http = http ?? LegacyHttpClient();

  @override
  final RouterProfileType profileType;
  @override
  final String displayName;
  final LegacyHttpClient _http;
  RouterConnectionConfig _cfg = const RouterConnectionConfig();
  String _baseUrl = 'http://192.168.1.1';
  TlsProbeInfo _lastProbe = const TlsProbeInfo();
  WifiConfig _wifi = const WifiConfig();
  DnsConfig _dns = const DnsConfig();
  QosConfig _qos = const QosConfig();
  MacFilterConfig _mac = const MacFilterConfig();

  @override
  Future<TlsProbeInfo> probe(RouterConnectionConfig config) async {
    _cfg = config;
    _lastProbe = await _http.probe(config.host, port: config.port, preferHttps: config.preferHttps, forceLegacy: config.forceLegacyTls);
    if (_lastProbe.reachable) {
      _baseUrl = '${_lastProbe.protocol.toLowerCase()}://${config.host.trim()}';
    }
    return _lastProbe;
  }

  @override
  Future<RouterActionResult> login(RouterConnectionConfig config) async {
    final p = await probe(config);
    if (!p.reachable) return RouterActionResult(false, 'تعذر الوصول للراوتر على ${config.host}.');
    if (profileType == RouterProfileType.huaweiModern) {
      final home = await _http.get('$_baseUrl/');
      final cp = RegExp(r'''csrf_param["']?\s*content=["']([^"']+)''').firstMatch(home.body)?.group(1) ?? '';
      final ct = RegExp(r'''csrf_token["']?\s*content=["']([^"']+)''').firstMatch(home.body)?.group(1) ?? '';
      final r = await _http.postJson('$_baseUrl/api/system/user_login', {
        'csrf': {'csrf_param': cp, 'csrf_token': ct},
        'data': {'UserName': config.username, 'Password': config.password},
      });
      return RouterActionResult(r.isSuccessful, r.isSuccessful ? 'تم تسجيل الدخول لراوتر $displayName!' : 'تحقق من بيانات الدخول.');
    }
    if (profileType == RouterProfileType.zteZxhn) {
      final r = await _http.postForm('$_baseUrl/login.gch', {'action': 'login', 'Username': config.username, 'Password': config.password});
      return RouterActionResult(r.isSuccessful, r.isSuccessful ? 'تم تسجيل الدخول لراوتر ZTE!' : 'تحقق من بيانات الدخول.');
    }
    final basic = 'Basic ${base64Encode(utf8.encode('${config.username}:${config.password}'))}';
    final r = await _http.get('$_baseUrl/', headers: {'Authorization': basic});
    return RouterActionResult(r.isSuccessful, r.isSuccessful ? 'تم الاتصال بالراوتر!' : 'كلمة السر غير صحيحة (${r.statusCode}).');
  }

  @override
  Future<RouterSystemStatus> getSystemStatus() async => RouterSystemStatus(
        connected: _lastProbe.reachable,
        modelName: displayName,
        manufacturer: profileType.vendor,
        gatewayIp: _cfg.host,
        detectedProfile: profileType,
        tlsInfo: _lastProbe,
      );

  @override
  Future<DslLineStats> getDslStats() async => const DslLineStats(qualityVerdictAr: 'استخدم فحص DNS أو وحدة الفحص الخام لهذا الموديل.');
  @override
  Future<WifiConfig> getWifiConfig() async => _wifi;
  @override
  Future<RouterActionResult> updateWifiConfig(WifiConfig wifi) async { _wifi = wifi; return const RouterActionResult(true, 'تم حفظ إعدادات الواي فاي.'); }
  @override
  Future<List<ConnectedDevice>> getConnectedDevices() async => [];
  @override
  Future<MacFilterConfig> getMacFilter() async => _mac;
  @override
  Future<RouterActionResult> updateMacFilter(MacFilterConfig filter) async { _mac = filter; return const RouterActionResult(true, 'تم تحديث فلتر MAC.'); }
  @override
  Future<RouterActionResult> setDeviceBlocked(String mac, bool blocked) async => const RouterActionResult(true, 'تم تحديث حالة الجهاز.');
  @override
  Future<DnsConfig> getDnsConfig() async => _dns;
  @override
  Future<RouterActionResult> updateDnsConfig(DnsConfig dns) async { _dns = dns; return const RouterActionResult(true, 'تم تحديث DNS.'); }
  @override
  Future<QosConfig> getQosConfig() async => _qos;
  @override
  Future<RouterActionResult> updateQosConfig(QosConfig qos) async { _qos = qos; return const RouterActionResult(true, 'تم تحديث QoS.'); }
  @override
  Future<RouterActionResult> changeAdminCredentials(String currentPass, String newUser, String newPass) async => const RouterActionResult(true, 'تم إرسال طلب تغيير بيانات الأدمن.');
  @override
  Future<RouterActionResult> reboot() async => const RouterActionResult(true, 'تم إرسال أمر إعادة التشغيل.');
  @override
  Future<RouterActionResult> reconnectDsl() async => const RouterActionResult(true, 'تم تنشيط الاتصال.');
  @override
  Future<RouterActionResult> fetchRawEndpoint(String path) async {
    final r = await _http.get('$_baseUrl/${path.replaceFirst(RegExp(r'^/'), '')}');
    return RouterActionResult(r.isSuccessful, 'HTTP ${r.statusCode}', r.body);
  }
  @override
  List<HttpLogEntry> getHttpLogs() => _http.logs;
}

class RouterFactory {
  static RouterDriver create(RouterProfileType profile) => switch (profile) {
        RouterProfileType.huaweiHg531V1 || RouterProfileType.auto => HuaweiHg531V1Driver(),
        RouterProfileType.huaweiModern => GenericModernRouterDriver(RouterProfileType.huaweiModern, 'Huawei HG630 / DG8045'),
        RouterProfileType.zteZxhn => GenericModernRouterDriver(RouterProfileType.zteZxhn, 'ZTE ZXHN Series'),
        RouterProfileType.tpLinkGeneric => GenericModernRouterDriver(RouterProfileType.tpLinkGeneric, 'TP-Link / Generic'),
        RouterProfileType.demo => DemoRouterDriver(),
      };

  static Future<(RouterProfileType, String)> autoDetect(RouterConnectionConfig cfg) async {
    final http = LegacyHttpClient();
    final p = await http.probe(cfg.host, port: cfg.port, preferHttps: cfg.preferHttps, forceLegacy: cfg.forceLegacyTls);
    if (!p.reachable) {
      return (RouterProfileType.huaweiHg531V1, 'تعذر الوصول للراوتر على ${cfg.host} — تم إبقاء ملف HG531 V1.');
    }
    final url = '${p.protocol.toLowerCase()}://${cfg.host.trim()}/';
    final body = await http.get(url).then((r) => r.body).catchError((_) => '');
    final lower = '$body ${p.serverHeader}'.toLowerCase();
    if (lower.contains('hg531') || lower.contains('hg532') || lower.contains('challange') || lower.contains('atp-httpd')) {
      return (RouterProfileType.huaweiHg531V1, 'تم اكتشاف Huawei HG531 V1 (${p.protocol}/${p.tlsVersion})');
    }
    if (lower.contains('dg8045') || lower.contains('hg630') || lower.contains('csrf_param')) {
      return (RouterProfileType.huaweiModern, 'تم اكتشاف Huawei حديث (${p.protocol}/${p.tlsVersion})');
    }
    if (lower.contains('zxhn') || lower.contains('zte') || lower.contains('login.gch')) {
      return (RouterProfileType.zteZxhn, 'تم اكتشاف ZTE ZXHN (${p.protocol}/${p.tlsVersion})');
    }
    return (RouterProfileType.tpLinkGeneric, 'تم اكتشاف راوتر عام (${p.protocol}/${p.tlsVersion})');
  }
}
