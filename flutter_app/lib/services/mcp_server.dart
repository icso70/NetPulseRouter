import 'dart:async';
import 'dart:convert';
import 'dart:io';
import 'router_tools.dart';

/// Pure-Dart embedded MCP (JSON-RPC 2.0) + REST API HTTP server working identically
/// on BOTH Android and iPhone! Connects Antigravity / Gemini CLI directly to your router.
class EmbeddedMcpServer {
  EmbeddedMcpServer({
    required this.tools,
    required this.tokenProvider,
    this.onChange,
  });

  final RouterToolExecutor tools;
  final String Function() tokenProvider;
  final void Function()? onChange;

  HttpServer? _server;
  int port = 8765;
  int requestCount = 0;
  String localIp = '127.0.0.1';
  final List<String> recentLogs = [];

  bool get isRunning => _server != null;

  void _log(String msg) {
    recentLogs.insert(0, msg);
    if (recentLogs.length > 30) recentLogs.removeLast();
    onChange?.call();
  }

  static Future<String> detectWifiIp() async {
    try {
      final ifaces = await NetworkInterface.list(type: InternetAddressType.IPv4, includeLoopback: false);
      for (final iface in ifaces) {
        for (final addr in iface.addresses) {
          if (addr.address.startsWith('192.168.') || addr.address.startsWith('10.')) {
            return addr.address;
          }
        }
      }
    } catch (_) {}
    return '127.0.0.1';
  }

  Future<bool> start(int bindPort) async {
    if (_server != null) return true;
    port = bindPort;
    localIp = await detectWifiIp();
    try {
      _server = await HttpServer.bind(InternetAddress.anyIPv4, port, shared: true);
      _log('MCP server live on http://$localIp:$port/mcp');
      _server!.listen(_handleRequest, onDone: () {
        _server = null;
        onChange?.call();
      });
      return true;
    } catch (e) {
      _log('Start failed: $e');
      return false;
    }
  }

  Future<void> stop() async {
    await _server?.close(force: true);
    _server = null;
    _log('MCP server stopped');
  }

  Future<void> _handleRequest(HttpRequest req) async {
    req.response.headers
      ..set('Access-Control-Allow-Origin', '*')
      ..set('Access-Control-Allow-Headers', 'Authorization, Content-Type')
      ..set('Access-Control-Allow-Methods', 'GET, POST, OPTIONS');

    if (req.method == 'OPTIONS') {
      req.response.statusCode = 204;
      await req.response.close();
      return;
    }

    final path = req.uri.path;
    final clientIp = req.connectionInfo?.remoteAddress.address ?? 'unknown';
    requestCount++;

    if (path == '/health') {
      _writeJson(req.response, 200, {'status': 'ok', 'service': 'NetPulseRouter Flutter MCP', 'requests': requestCount});
      return;
    }

    final requiredToken = tokenProvider();
    final auth = req.headers.value('authorization') ?? '';
    final qToken = req.uri.queryParameters['token'] ?? '';
    if (requiredToken.isNotEmpty && auth != 'Bearer $requiredToken' && qToken != requiredToken) {
      _log('401 $path from $clientIp');
      _writeJson(req.response, 401, {'error': 'Unauthorized'});
      return;
    }

    _log('${req.method} $path ← $clientIp');
    final body = await utf8.decoder.bind(req).join();

    if (path == '/mcp' && req.method == 'POST') {
      final reply = await _handleMcp(body);
      if (reply == null) {
        req.response.statusCode = 204;
        await req.response.close();
      } else {
        _writeJson(req.response, 200, reply);
      }
      return;
    }

    switch (path) {
      case '/api/v1/tools':
        _writeJson(req.response, 200, RouterToolExecutor.toolSchemas);
      case '/api/v1/status':
        _writeRawJson(req.response, 200, await tools.execute('router_get_status', {}));
      case '/api/v1/dsl':
        _writeRawJson(req.response, 200, await tools.execute('router_get_dsl_stats', {}));
      case '/api/v1/wifi':
        final args = req.method == 'POST' && body.isNotEmpty ? (jsonDecode(body) as Map<String, dynamic>) : <String, dynamic>{};
        _writeRawJson(req.response, 200, await tools.execute(req.method == 'POST' ? 'router_update_wifi' : 'router_get_wifi_config', args));
      case '/api/v1/devices':
        _writeRawJson(req.response, 200, await tools.execute('router_list_devices', {}));
      case '/api/v1/diagnose':
        _writeRawJson(req.response, 200, await tools.execute('router_diagnose_speed', {}));
      case '/api/v1/optimize':
        _writeRawJson(req.response, 200, await tools.execute('router_auto_optimize', {}));
      case '/api/v1/reboot':
        _writeRawJson(req.response, 200, await tools.execute('router_reboot', {}));
      default:
        _writeJson(req.response, 404, {'error': 'Not found'});
    }
  }

  Future<Map<String, dynamic>?> _handleMcp(String body) async {
    Map<String, dynamic> msg;
    try {
      msg = jsonDecode(body) as Map<String, dynamic>;
    } catch (_) {
      return {'jsonrpc': '2.0', 'id': 0, 'error': {'code': -32700, 'message': 'Invalid JSON'}};
    }
    final id = msg['id'];
    final method = msg['method'] as String? ?? '';
    final params = (msg['params'] as Map<String, dynamic>?) ?? {};

    switch (method) {
      case 'initialize':
        return {
          'jsonrpc': '2.0',
          'id': id,
          'result': {
            'protocolVersion': '2024-11-05',
            'capabilities': {'tools': {'listChanged': false}},
            'serverInfo': {'name': 'netpulse-router-flutter', 'version': '1.0.0'},
          },
        };
      case 'notifications/initialized':
        return null;
      case 'ping':
        return {'jsonrpc': '2.0', 'id': id, 'result': {}};
      case 'tools/list':
        return {'jsonrpc': '2.0', 'id': id, 'result': {'tools': RouterToolExecutor.toolSchemas}};
      case 'tools/call':
        final name = params['name'] as String? ?? '';
        final args = (params['arguments'] as Map<String, dynamic>?) ?? {};
        final out = await tools.execute(name, args);
        return {
          'jsonrpc': '2.0',
          'id': id,
          'result': {
            'content': [{'type': 'text', 'text': out}],
            'isError': out.contains('"error"'),
          },
        };
      default:
        return {'jsonrpc': '2.0', 'id': id, 'error': {'code': -32601, 'message': 'Method not found: $method'}};
    }
  }

  void _writeJson(HttpResponse resp, int code, Object payload) {
    _writeRawJson(resp, code, jsonEncode(payload));
  }

  void _writeRawJson(HttpResponse resp, int code, String raw) {
    resp.statusCode = code;
    resp.headers.contentType = ContentType.json;
    resp.write(raw);
    resp.close();
  }
}
