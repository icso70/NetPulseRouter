import 'dart:async';
import 'dart:convert';
import 'dart:io';
import 'package:flutter/services.dart';
import '../models/router_models.dart';

class RouterHttpResponse {
  final int statusCode;
  final String body;
  final Map<String, String> headers;
  final String engine;
  final int durationMs;
  final String tlsVersion;
  final String cipherSuite;

  const RouterHttpResponse({
    required this.statusCode,
    required this.body,
    required this.headers,
    required this.engine,
    required this.durationMs,
    this.tlsVersion = '—',
    this.cipherSuite = '—',
  });

  bool get isSuccessful => statusCode >= 200 && statusCode < 400;
}

/// Cross-platform HTTP/Legacy-TLS client for Android & iOS.
///
/// Key fixes for WE Huawei HG531 V1:
/// 1) Handles HTTP 301/302/303/307/308 redirects manually so `http://192.168.1.1/`
///    redirecting to `https://192.168.1.1/` ALWAYS routes back through the native
///    legacy TLS engine (BouncyCastle raw TlsClientProtocol on Android, OpenSSL on iOS)
///    instead of crashing inside Dart BoringSSL HttpClient!
/// 2) Never silently swallows native TLS errors — surfaces the exact handshake trace.
class LegacyHttpClient {
  static const _channel = MethodChannel('com.netpulse.router/legacy_http');

  final Map<String, Map<String, String>> _cookies = {};
  final List<HttpLogEntry> _logs = [];
  String lastTlsVersion = '—';
  String lastCipherSuite = '—';
  String lastEngine = 'Dart-HTTP';
  bool lastUsedLegacy = false;

  List<HttpLogEntry> get logs => List.unmodifiable(_logs.reversed.take(40));

  void clearCookies() => _cookies.clear();

  void setCookie(String host, String name, String value) {
    _cookies.putIfAbsent(host, () => {})[name] = value;
  }

  String _cookieHeader(String host) {
    final jar = Map<String, String>.from(_cookies[host] ?? {});
    jar.putIfAbsent('Language', () => 'en'); // Required by Huawei HG531 V1
    return jar.entries.map((e) => '${e.key}=${e.value}').join('; ');
  }

  void _saveCookies(String host, String? setCookie) {
    if (setCookie == null || setCookie.isEmpty) return;
    final jar = _cookies.putIfAbsent(host, () => {});
    for (final part in setCookie.split(RegExp(r',(?=\s*[^;=]+=)'))) {
      final kv = part.split(';').first.trim();
      final idx = kv.indexOf('=');
      if (idx > 0) {
        jar[kv.substring(0, idx).trim()] = kv.substring(idx + 1).trim();
      }
    }
  }

  void _record(String method, String url, int code, int ms, String engine, [String note = '']) {
    _logs.add(HttpLogEntry(
      method: method,
      url: url,
      statusCode: code,
      durationMs: ms,
      engine: engine,
      note: note,
    ));
    if (_logs.length > 100) _logs.removeAt(0);
  }

  static bool isPrivateLanHost(String host) {
    final clean = host.trim().toLowerCase().replaceAll('[', '').replaceAll(']', '');
    if (clean == 'localhost' || clean.startsWith('127.')) return true;
    if (clean.startsWith('192.168.') || clean.startsWith('10.')) return true;
    if (clean.startsWith('172.')) {
      final seg = int.tryParse(clean.split('.').elementAtOrNull(1) ?? '');
      return seg != null && seg >= 16 && seg <= 31;
    }
    return false;
  }

  Future<TlsProbeInfo> probe(String host, {int? port, bool preferHttps = true, bool forceLegacy = true}) async {
    final clean = host.trim().replaceFirst(RegExp(r'^https?://'), '').split('/').first;
    if (!isPrivateLanHost(clean)) {
      return const TlsProbeInfo(
        reachable: false,
        notes: 'العنوان ليس شبكة محلية (LAN) — وضع TLS القديم مخصص فقط لراوترات 192.168.x.x / 10.x.x.x.',
      );
    }
    final schemes = preferHttps ? ['https', 'http'] : ['http', 'https'];
    final errs = <String>[];
    for (final scheme in schemes) {
      final portPart = port != null ? ':$port' : '';
      final url = '$scheme://$clean$portPart/';
      try {
        final r = await request(
          method: 'GET',
          url: url,
          forceLegacyTls: forceLegacy,
          timeoutSeconds: 8,
        );
        return TlsProbeInfo(
          reachable: true,
          protocol: scheme.toUpperCase(),
          tlsVersion: r.tlsVersion,
          cipherSuite: r.cipherSuite,
          usedLegacyEngine: lastUsedLegacy,
          engineName: r.engine,
          httpStatus: r.statusCode,
          serverHeader: r.headers['server'] ?? r.headers['Server'] ?? '',
          latencyMs: r.durationMs,
          notes: lastUsedLegacy
              ? 'تم الاتصال عبر محرك TLS القديم (${r.engine} / ${r.tlsVersion})!'
              : 'تم الاتصال بالراوتر بنجاح.',
        );
      } catch (e) {
        errs.add('$scheme -> $e');
      }
    }
    return TlsProbeInfo(
      reachable: false,
      notes: 'تعذر الوصول للراوتر على $clean:\n${errs.join('\n')}',
    );
  }

  Future<RouterHttpResponse> get(String url, {Map<String, String>? headers, String? referer, bool forceLegacyTls = true}) {
    return request(method: 'GET', url: url, headers: headers, referer: referer, forceLegacyTls: forceLegacyTls);
  }

  Future<RouterHttpResponse> postForm(
    String url,
    Map<String, String> fields, {
    Map<String, String>? headers,
    String? referer,
    bool forceLegacyTls = true,
  }) {
    final encoded = fields.entries
        .map((e) => '${Uri.encodeQueryComponent(e.key)}=${Uri.encodeQueryComponent(e.value)}')
        .join('&');
    return request(
      method: 'POST',
      url: url,
      body: encoded,
      contentType: 'application/x-www-form-urlencoded; charset=UTF-8',
      headers: headers,
      referer: referer,
      forceLegacyTls: forceLegacyTls,
    );
  }

  Future<RouterHttpResponse> postJson(
    String url,
    Map<String, dynamic> payload, {
    Map<String, String>? headers,
    String? referer,
    bool forceLegacyTls = true,
  }) {
    return request(
      method: 'POST',
      url: url,
      body: jsonEncode(payload),
      contentType: 'application/json; charset=UTF-8',
      headers: headers,
      referer: referer,
      forceLegacyTls: forceLegacyTls,
    );
  }

  Future<RouterHttpResponse> request({
    required String method,
    required String url,
    String? body,
    String? contentType,
    Map<String, String>? headers,
    String? referer,
    bool forceLegacyTls = true,
    int timeoutSeconds = 12,
    int maxRedirects = 4,
  }) async {
    var currentMethod = method.toUpperCase();
    var currentUrl = url;
    var currentBody = body;

    for (var hop = 0; hop <= maxRedirects; hop++) {
      final resp = await _singleRequest(
        method: currentMethod,
        url: currentUrl,
        body: currentBody,
        contentType: contentType,
        headers: headers,
        referer: referer,
        forceLegacyTls: forceLegacyTls,
        timeoutSeconds: timeoutSeconds,
      );

      final isRedirect = resp.statusCode == 301 ||
          resp.statusCode == 302 ||
          resp.statusCode == 303 ||
          resp.statusCode == 307 ||
          resp.statusCode == 308;
      final loc = resp.headers['location'];
      if (isRedirect && loc != null && loc.isNotEmpty && hop < maxRedirects) {
        final nextUri = Uri.parse(currentUrl).resolve(loc);
        _record('REDIR', '$currentUrl -> $nextUri', resp.statusCode, 0, resp.engine);
        currentUrl = nextUri.toString();
        if (resp.statusCode == 301 || resp.statusCode == 302 || resp.statusCode == 303) {
          currentMethod = 'GET';
          currentBody = null;
        }
        continue;
      }
      return resp;
    }

    throw const HttpException('Too many redirects from router.');
  }

  Future<RouterHttpResponse> _singleRequest({
    required String method,
    required String url,
    String? body,
    String? contentType,
    Map<String, String>? headers,
    String? referer,
    bool forceLegacyTls = true,
    int timeoutSeconds = 12,
  }) async {
    final uri = Uri.parse(url);
    final mergedHeaders = <String, String>{
      'User-Agent': 'Mozilla/5.0 (compatible; NetPulseRouter/2.1)',
      'Accept': 'text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8',
      'Cookie': _cookieHeader(uri.host),
      if (referer != null && referer.isNotEmpty) 'Referer': referer,
      'Content-Type': ?contentType,
      ...?headers,
    };

    final sw = Stopwatch()..start();
    String? nativeError;

    // 1) Route BOTH http:// and https:// local router requests through the native bridge when forceLegacyTls is enabled
    if (forceLegacyTls && isPrivateLanHost(uri.host)) {
      try {
        final result = await _channel.invokeMapMethod<String, dynamic>('request', {
          'method': method,
          'url': url,
          'headers': mergedHeaders,
          'body': body ?? '',
          'timeoutMs': timeoutSeconds * 1000,
        });
        sw.stop();
        if (result != null) {
          final code = (result['statusCode'] as int?) ?? 0;
          final respBody = (result['body'] as String?) ?? '';
          final respHeadersRaw = (result['headers'] as Map?) ?? {};
          final respHeaders = respHeadersRaw.map((k, v) => MapEntry(k.toString().toLowerCase(), v.toString()));
          final engine = (result['engine'] as String?) ?? 'Native-LegacyTLS';
          final tlsVer = (result['tlsVersion'] as String?) ?? 'TLSv1';
          final cipher = (result['cipherSuite'] as String?) ?? 'legacy';
          lastTlsVersion = tlsVer;
          lastCipherSuite = cipher;
          lastEngine = engine;
          lastUsedLegacy = uri.scheme == 'https';
          _saveCookies(uri.host, respHeaders['set-cookie']);
          _record(method, url, code, sw.elapsedMilliseconds, engine);
          return RouterHttpResponse(
            statusCode: code,
            body: respBody,
            headers: respHeaders,
            engine: engine,
            durationMs: sw.elapsedMilliseconds,
            tlsVersion: tlsVer,
            cipherSuite: cipher,
          );
        }
      } on MissingPluginException {
        // Unit test / desktop environment — fall through cleanly to Dart HttpClient.
      } on PlatformException catch (e) {
        nativeError = '${e.code}: ${e.message ?? e.details}';
        _record(method, url, 0, sw.elapsedMilliseconds, 'Native-LegacyTLS', nativeError);
        // On HTTPS, do NOT mask our real BouncyCastle/OpenSSL diagnostic with BoringSSL HandshakeException!
        if (uri.scheme == 'https') {
          throw HttpException('LegacyTLS failed [$nativeError]');
        }
      } catch (e) {
        nativeError = e.toString();
        _record(method, url, 0, sw.elapsedMilliseconds, 'Native-LegacyTLS', nativeError);
        if (uri.scheme == 'https') {
          throw HttpException('LegacyTLS failed [$nativeError]');
        }
      }
    }

    // 2) Fallback: Dart HttpClient with followRedirects = false (so redirects return through our loop!)
    final client = HttpClient()..connectionTimeout = Duration(seconds: timeoutSeconds);
    if (isPrivateLanHost(uri.host)) {
      client.badCertificateCallback = (cert, host, port) => isPrivateLanHost(host);
    }
    try {
      final req = await client.openUrl(method, uri).timeout(Duration(seconds: timeoutSeconds));
      req.followRedirects = false;
      mergedHeaders.forEach((k, v) => req.headers.set(k, v));
      if (body != null && body.isNotEmpty) {
        req.write(body);
      }
      final resp = await req.close().timeout(Duration(seconds: timeoutSeconds));
      final respBody = await resp.transform(const Utf8Decoder(allowMalformed: true)).join();
      sw.stop();
      final hdrs = <String, String>{};
      resp.headers.forEach((name, values) => hdrs[name.toLowerCase()] = values.join('; '));
      _saveCookies(uri.host, hdrs['set-cookie']);
      lastEngine = uri.scheme == 'https' ? 'Dart-TLS' : 'HTTP/1.1';
      lastUsedLegacy = false;
      lastTlsVersion = uri.scheme == 'https' ? 'TLS 1.2+' : 'Plain HTTP';
      lastCipherSuite = uri.scheme == 'https' ? 'Standard' : 'None';
      _record(method, url, resp.statusCode, sw.elapsedMilliseconds, lastEngine);
      return RouterHttpResponse(
        statusCode: resp.statusCode,
        body: respBody,
        headers: hdrs,
        engine: lastEngine,
        durationMs: sw.elapsedMilliseconds,
        tlsVersion: lastTlsVersion,
        cipherSuite: lastCipherSuite,
      );
    } catch (e) {
      if (nativeError != null) {
        throw HttpException('Native=$nativeError | Fallback=$e');
      }
      rethrow;
    } finally {
      client.close(force: true);
    }
  }

  static String? extractCsrfToken(String html) {
    final patterns = [
      RegExp(r'''csrf_token["']?\s*[:=]\s*["']([A-Za-z0-9_\-+/=]{8,128})["']'''),
      RegExp(r'''name=["']csrf_token["'][^>]*value=["']([^"']+)["']'''),
      RegExp(r'''value=["']([^"']+)["'][^>]*name=["']csrf_token["']'''),
      RegExp(r'''g_token\s*=\s*["']([^"']+)["']'''),
      RegExp(r'''_sessionTOKEN\s*=\s*["']([^"']+)["']'''),
    ];
    for (final p in patterns) {
      final m = p.firstMatch(html);
      if (m != null && (m.group(1)?.isNotEmpty ?? false)) return m.group(1);
    }
    return null;
  }

  static String? extractChallenge(String html) {
    final patterns = [
      RegExp(r'''challange["']?\s*[:=]\s*["']([^"']{4,64})["']''', caseSensitive: false),
      RegExp(r'''challenge["']?\s*[:=]\s*["']([^"']{4,64})["']''', caseSensitive: false),
      RegExp(r'''var\s+g_?challange\s*=\s*["']([^"']+)["']''', caseSensitive: false),
    ];
    for (final p in patterns) {
      final m = p.firstMatch(html);
      if (m != null && (m.group(1)?.isNotEmpty ?? false)) return m.group(1);
    }
    return null;
  }
}
