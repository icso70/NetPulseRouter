import 'dart:convert';
import 'dart:math';
import 'package:flutter/foundation.dart';
import 'package:shared_preferences/shared_preferences.dart';
import '../models/router_models.dart';
import 'diagnostics_engine.dart';
import 'gemini_agent.dart';
import 'mcp_server.dart';
import 'router_drivers.dart';
import 'router_tools.dart';

class AppState extends ChangeNotifier {
  AppState() {
    diagnostics = DiagnosticsEngine();
    tools = RouterToolExecutor(
      driverProvider: () => driver,
      gatewayProvider: () => config.host,
      diagnostics: diagnostics,
      onMutated: () => refreshAll(silent: true),
    );
    mcpServer = EmbeddedMcpServer(
      tools: tools,
      tokenProvider: () => mcpToken,
      onChange: notifyListeners,
    );
    gemini = GeminiRouterAgent(tools);
  }

  late final DiagnosticsEngine diagnostics;
  late final RouterToolExecutor tools;
  late final EmbeddedMcpServer mcpServer;
  late final GeminiRouterAgent gemini;

  RouterConnectionConfig config = const RouterConnectionConfig();
  RouterDriver driver = RouterFactory.create(RouterProfileType.huaweiHg531V1);

  bool isLoading = false;
  bool isAiThinking = false;
  bool isArabic = true;
  bool isDark = true;
  String? bannerMessage;
  bool bannerIsError = false;

  RouterSystemStatus status = const RouterSystemStatus();
  DslLineStats dslStats = const DslLineStats();
  WifiConfig wifiConfig = const WifiConfig();
  List<ConnectedDevice> devices = [];
  DnsConfig dnsConfig = const DnsConfig();
  QosConfig qosConfig = const QosConfig();
  MacFilterConfig macFilter = const MacFilterConfig();
  NetworkDiagnosticReport? report;
  String rawOutput = '';
  List<HttpLogEntry> httpLogs = [];

  String geminiApiKey = '';
  String geminiModel = 'gemini-2.5-flash';
  int mcpPort = 8765;
  String mcpToken = '';

  final List<ChatMessage> chat = [
    const ChatMessage(
      isUser: false,
      text: 'أهلاً بك! أنا مساعد NetPulse الذكي (يعمل على Android و iPhone). قولي:\n• «النت بطيء شيك على الراوتر»\n• «سرّع وظبّط الواي فاي»\n• «وريني الأجهزة المتصلة»',
    ),
  ];

  Future<void> init() async {
    final prefs = await SharedPreferences.getInstance();
    isArabic = prefs.getBool('lang_ar') ?? true;
    isDark = prefs.getBool('theme_dark') ?? true;
    geminiApiKey = prefs.getString('gemini_key') ?? '';
    geminiModel = prefs.getString('gemini_model') ?? 'gemini-2.5-flash';
    mcpPort = prefs.getInt('mcp_port') ?? 8765;
    mcpToken = prefs.getString('mcp_token') ?? '';
    if (mcpToken.isEmpty) {
      mcpToken = _generateToken();
      await prefs.setString('mcp_token', mcpToken);
    }
    final cfgStr = prefs.getString('router_cfg');
    if (cfgStr != null && cfgStr.isNotEmpty) {
      try {
        config = RouterConnectionConfig.fromJson(jsonDecode(cfgStr) as Map<String, dynamic>);
      } catch (_) {}
    }
    driver = RouterFactory.create(config.profile);
    notifyListeners();
    refreshAll(silent: true);
  }

  String _generateToken() {
    final r = Random.secure();
    const chars = 'ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789';
    return 'np_${List.generate(22, (_) => chars[r.nextInt(chars.length)]).join()}';
  }

  void _showBanner(String msg, [bool error = false]) {
    bannerMessage = msg;
    bannerIsError = error;
    notifyListeners();
  }

  void clearBanner() {
    bannerMessage = null;
    notifyListeners();
  }

  Future<void> toggleLanguage() async {
    isArabic = !isArabic;
    (await SharedPreferences.getInstance()).setBool('lang_ar', isArabic);
    notifyListeners();
  }

  Future<void> toggleTheme() async {
    isDark = !isDark;
    (await SharedPreferences.getInstance()).setBool('theme_dark', isDark);
    notifyListeners();
  }

  Future<void> _saveConfig(RouterConnectionConfig cfg) async {
    config = cfg;
    driver = RouterFactory.create(cfg.profile);
    final prefs = await SharedPreferences.getInstance();
    await prefs.setString('router_cfg', jsonEncode(cfg.toJson()));
  }

  Future<void> connect(RouterConnectionConfig cfg) async {
    isLoading = true;
    notifyListeners();
    await _saveConfig(cfg);
    final res = await driver.login(cfg);
    isLoading = false;
    httpLogs = driver.getHttpLogs();
    _showBanner(res.message, !res.success);
    if (res.success) await refreshAll(silent: true);
  }

  Future<void> switchToDemo() => connect(config.copyWith(profile: RouterProfileType.demo));

  Future<void> autoDetect() async {
    isLoading = true;
    notifyListeners();
    final (prof, msg) = await RouterFactory.autoDetect(config);
    await _saveConfig(config.copyWith(profile: prof));
    isLoading = false;
    _showBanner(msg);
    await refreshAll(silent: true);
  }

  Future<void> refreshAll({bool silent = false}) async {
    if (!silent) {
      isLoading = true;
      notifyListeners();
    }
    try {
      status = await driver.getSystemStatus();
      dslStats = await driver.getDslStats();
      wifiConfig = await driver.getWifiConfig();
      devices = await driver.getConnectedDevices();
      dnsConfig = await driver.getDnsConfig();
      qosConfig = await driver.getQosConfig();
      macFilter = await driver.getMacFilter();
      httpLogs = driver.getHttpLogs();
    } catch (_) {}
    isLoading = false;
    if (!silent) {
      _showBanner(isArabic ? 'تم تحديث بيانات الراوتر.' : 'Router data refreshed.');
    } else {
      notifyListeners();
    }
  }

  Future<void> runDiagnostics() async {
    isLoading = true;
    notifyListeners();
    report = await diagnostics.runFullDiagnostics(driver, config.host);
    httpLogs = driver.getHttpLogs();
    isLoading = false;
    _showBanner(report!.summaryAr, report!.healthScore < 55);
  }

  Future<void> autoOptimize() async {
    isLoading = true;
    notifyListeners();
    final res = await diagnostics.autoOptimize(driver, config.host);
    isLoading = false;
    _showBanner(
      res.appliedActions.isEmpty ? res.message : '${res.message}\n• ${res.appliedActions.join('\n• ')}',
      !res.success,
    );
    await refreshAll(silent: true);
    await runDiagnostics();
  }

  Future<void> saveWifi(WifiConfig wifi) async {
    isLoading = true;
    notifyListeners();
    final res = await driver.updateWifiConfig(wifi);
    wifiConfig = wifi;
    httpLogs = driver.getHttpLogs();
    isLoading = false;
    _showBanner(res.message, !res.success);
  }

  Future<void> toggleBlock(String mac, bool blocked) async {
    final res = await driver.setDeviceBlocked(mac, blocked);
    devices = await driver.getConnectedDevices();
    macFilter = await driver.getMacFilter();
    _showBanner(res.message, !res.success);
  }

  Future<void> saveDns(DnsConfig dns) async {
    final res = await driver.updateDnsConfig(dns);
    dnsConfig = dns;
    _showBanner(res.message, !res.success);
  }

  Future<void> saveQos(QosConfig qos) async {
    final res = await driver.updateQosConfig(qos);
    qosConfig = qos;
    _showBanner(res.message, !res.success);
  }

  Future<void> changeAdmin(String cur, String user, String pass) async {
    final res = await driver.changeAdminCredentials(cur, user, pass);
    if (res.success) {
      await _saveConfig(config.copyWith(username: user.isEmpty ? config.username : user, password: pass));
    }
    _showBanner(res.message, !res.success);
  }

  Future<void> reboot() async {
    final res = await driver.reboot();
    _showBanner(res.message, !res.success);
  }

  Future<void> reconnectDsl() async {
    final res = await driver.reconnectDsl();
    _showBanner(res.message, !res.success);
  }

  Future<void> fetchRaw(String path) async {
    final res = await driver.fetchRawEndpoint(path);
    rawOutput = '${res.message}\n\n${res.rawDetails}';
    httpLogs = driver.getHttpLogs();
    notifyListeners();
  }

  Future<void> saveGemini(String key, String model) async {
    geminiApiKey = key.trim();
    geminiModel = model.trim().isEmpty ? 'gemini-2.5-flash' : model.trim();
    final prefs = await SharedPreferences.getInstance();
    await prefs.setString('gemini_key', geminiApiKey);
    await prefs.setString('gemini_model', geminiModel);
    _showBanner(isArabic ? 'تم حفظ إعدادات Gemini.' : 'Gemini settings saved.');
  }

  Future<void> sendAiMessage(String text) async {
    if (text.trim().isEmpty) return;
    chat.add(ChatMessage(isUser: true, text: text.trim()));
    isAiThinking = true;
    notifyListeners();
    final reply = await gemini.chat(apiKey: geminiApiKey, model: geminiModel, prompt: text.trim());
    chat.add(ChatMessage(isUser: false, text: reply.text, toolCalls: reply.toolCalls));
    isAiThinking = false;
    notifyListeners();
  }

  Future<void> toggleMcpServer(bool start) async {
    if (start) {
      final ok = await mcpServer.start(mcpPort);
      _showBanner(ok ? 'خادم MCP يعمل الآن على ${mcpServer.localIp}:$mcpPort' : 'فشل تشغيل خادم MCP', !ok);
    } else {
      await mcpServer.stop();
      _showBanner('تم إيقاف خادم MCP.');
    }
  }

  Future<void> updateMcpPort(int port) async {
    mcpPort = port.clamp(1024, 65535);
    (await SharedPreferences.getInstance()).setInt('mcp_port', mcpPort);
    _showBanner('تم تحديث منفذ MCP إلى $mcpPort');
  }

  Future<void> regenerateToken() async {
    mcpToken = _generateToken();
    (await SharedPreferences.getInstance()).setString('mcp_token', mcpToken);
    _showBanner('تم توليد Token جديد.');
  }

  String buildMcpConfigJson() => prettyJson({
        'mcpServers': {
          'netpulse-router': {
            'url': 'http://${mcpServer.localIp}:$mcpPort/mcp',
            'headers': {'Authorization': 'Bearer $mcpToken'},
          }
        }
      });
}
