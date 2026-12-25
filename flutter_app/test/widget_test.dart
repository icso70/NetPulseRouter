import 'dart:convert';
import 'dart:io';
import 'package:flutter_test/flutter_test.dart';
import 'package:netpulse_router/services/diagnostics_engine.dart';
import 'package:netpulse_router/services/legacy_http_client.dart';
import 'package:netpulse_router/services/mcp_server.dart';
import 'package:netpulse_router/services/router_drivers.dart';
import 'package:netpulse_router/services/router_tools.dart';

void main() {
  test('Extracts Huawei HG531 V1 challange and csrf_token correctly', () {
    const html = '''
      <script>
        var g_challange = "SJ0GQrNWmpsXCSk5so7o";
        var csrf_token = "XGusO59EJlYEVQ0sWpMA7ftQo7JH5gQN";
      </script>
    ''';
    expect(LegacyHttpClient.extractChallenge(html), 'SJ0GQrNWmpsXCSk5so7o');
    expect(LegacyHttpClient.extractCsrfToken(html), 'XGusO59EJlYEVQ0sWpMA7ftQo7JH5gQN');
  });

  test('Private LAN guard permits 192.168.1.1 and blocks public hosts', () {
    expect(LegacyHttpClient.isPrivateLanHost('192.168.1.1'), isTrue);
    expect(LegacyHttpClient.isPrivateLanHost('10.0.0.1'), isTrue);
    expect(LegacyHttpClient.isPrivateLanHost('172.16.0.1'), isTrue);
    expect(LegacyHttpClient.isPrivateLanHost('google.com'), isFalse);
    expect(LegacyHttpClient.isPrivateLanHost('8.8.8.8'), isFalse);
  });

  test('DSL quality scoring accurately flags low SNR and rewards clean line', () {
    final (badScore, badMsg) = evaluateDslQuality(4.5, 48.0, 600);
    expect(badScore, lessThan(40));
    expect(badMsg, contains('SNR'));

    final (goodScore, _) = evaluateDslQuality(16.0, 14.0, 2);
    expect(goodScore, greaterThanOrEqualTo(90));
  });

  test('Embedded MCP server handles initialize, tools/list, and tools/call with auth', () async {
    final driver = DemoRouterDriver();
    final tools = RouterToolExecutor(
      driverProvider: () => driver,
      gatewayProvider: () => '192.168.1.1',
      diagnostics: DiagnosticsEngine(),
    );
    final server = EmbeddedMcpServer(tools: tools, tokenProvider: () => 'secret_tok');
    final started = await server.start(18765);
    expect(started, isTrue);

    try {
      final client = HttpClient();
      // 1. Unauthorized should return 401
      final reqUnauth = await client.postUrl(Uri.parse('http://127.0.0.1:18765/mcp'));
      reqUnauth.write(jsonEncode({'jsonrpc': '2.0', 'id': 1, 'method': 'initialize'}));
      final respUnauth = await reqUnauth.close();
      expect(respUnauth.statusCode, 401);
      await respUnauth.drain();

      // 2. Authorized tools/list should return 12 router tools
      final reqList = await client.postUrl(Uri.parse('http://127.0.0.1:18765/mcp'));
      reqList.headers.set('Authorization', 'Bearer secret_tok');
      reqList.headers.contentType = ContentType.json;
      reqList.write(jsonEncode({'jsonrpc': '2.0', 'id': 2, 'method': 'tools/list'}));
      final respList = await reqList.close();
      expect(respList.statusCode, 200);
      final listBody = jsonDecode(await respList.transform(utf8.decoder).join()) as Map<String, dynamic>;
      final toolList = (listBody['result']['tools'] as List);
      expect(toolList.length, 12);

      // 3. tools/call router_get_status returns demo HG531 V1 JSON
      final reqCall = await client.postUrl(Uri.parse('http://127.0.0.1:18765/mcp'));
      reqCall.headers.set('Authorization', 'Bearer secret_tok');
      reqCall.headers.contentType = ContentType.json;
      reqCall.write(jsonEncode({
        'jsonrpc': '2.0',
        'id': 3,
        'method': 'tools/call',
        'params': {'name': 'router_get_status', 'arguments': {}},
      }));
      final respCall = await reqCall.close();
      expect(respCall.statusCode, 200);
      final callBody = await respCall.transform(utf8.decoder).join();
      expect(callBody, contains('HG531 V1'));

      client.close(force: true);
    } finally {
      await server.stop();
    }
  });
}
