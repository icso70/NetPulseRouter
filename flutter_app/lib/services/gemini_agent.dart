import 'dart:convert';
import 'dart:io';
import 'router_tools.dart';

class AgentReply {
  final String text;
  final List<String> toolCalls;
  const AgentReply(this.text, this.toolCalls);
}

class GeminiRouterAgent {
  GeminiRouterAgent(this.tools);
  final RouterToolExecutor tools;

  static const _systemPrompt = '''
أنت مهندس شبكات ذكي داخل تطبيق NetPulse راوتر (للتحكم في WE Huawei HG531 V1 والراوترات القديمة والجديدة على Android و iPhone).
تحدث مع المستخدم باللهجة المصرية الواضحة والاحترافية.
لديك أدوات حقيقية لفحص الراوتر والـ DSL والواي فاي والـ DNS والأجهزة والتسريع التلقائي.
عندما يشتكي المستخدم من البطء: افحص الحالة والـ DSL والسرعة الأول، ثم اشرح السبب واقترح أو نفّذ التحسينات الآمنة.
''';

  Future<AgentReply> chat({
    required String apiKey,
    required String model,
    required String prompt,
  }) async {
    if (apiKey.trim().isEmpty) {
      return _localFallback(prompt);
    }
    final called = <String>[];
    final contents = <Map<String, dynamic>>[
      {'role': 'user', 'parts': [{'text': prompt}]}
    ];
    final declarations = RouterToolExecutor.toolSchemas.map((s) => {
          'name': s['name'],
          'description': s['description'],
          'parameters': s['inputSchema'],
        }).toList();

    final m = model.trim().isEmpty ? 'gemini-2.5-flash' : model.trim();
    final uri = Uri.parse('https://generativelanguage.googleapis.com/v1beta/models/$m:generateContent?key=${apiKey.trim()}');

    final client = HttpClient()..connectionTimeout = const Duration(seconds: 20);
    try {
      for (var step = 0; step < 5; step++) {
        final req = await client.postUrl(uri);
        req.headers.contentType = ContentType.json;
        req.write(jsonEncode({
          'systemInstruction': {'parts': [{'text': _systemPrompt}]},
          'contents': contents,
          'tools': [{'functionDeclarations': declarations}],
        }));
        final resp = await req.close();
        final body = await resp.transform(utf8.decoder).join();
        if (resp.statusCode < 200 || resp.statusCode >= 300) {
          return AgentReply('خطأ من Gemini API (${resp.statusCode}):\n$body', called);
        }
        final root = jsonDecode(body) as Map<String, dynamic>;
        final candidates = (root['candidates'] as List?) ?? [];
        if (candidates.isEmpty) return AgentReply('لم يصل رد من Gemini.', called);
        final content = (candidates.first as Map<String, dynamic>)['content'] as Map<String, dynamic>;
        final parts = (content['parts'] as List?) ?? [];
        final fnCalls = parts
            .whereType<Map<String, dynamic>>()
            .where((p) => p.containsKey('functionCall'))
            .map((p) => p['functionCall'] as Map<String, dynamic>)
            .toList();

        if (fnCalls.isEmpty) {
          final text = parts
              .whereType<Map<String, dynamic>>()
              .map((p) => p['text'] as String?)
              .whereType<String>()
              .join('\n');
          return AgentReply(text.isEmpty ? 'تم التنفيذ.' : text, called);
        }

        contents.add(content);
        final respParts = <Map<String, dynamic>>[];
        for (final fc in fnCalls) {
          final name = fc['name'] as String;
          final args = (fc['args'] as Map<String, dynamic>?) ?? {};
          called.add(name);
          final out = await tools.execute(name, args);
          respParts.add({
            'functionResponse': {
              'name': name,
              'response': {'result': out},
            },
          });
        }
        contents.add({'role': 'user', 'parts': respParts});
      }
      return AgentReply('تم تنفيذ الأدوات بنجاح!', called);
    } catch (e) {
      return AgentReply('تعذر الاتصال بـ Gemini: $e', called);
    } finally {
      client.close(force: true);
    }
  }

  Future<AgentReply> _localFallback(String prompt) async {
    final lower = prompt.toLowerCase();
    if (lower.contains('سرع') || lower.contains('optimize') || lower.contains('ظبط')) {
      final out = await tools.execute('router_auto_optimize', {});
      return AgentReply('تم تشغيل التسريع الذكي المحلي بدون مفتاح API!\n\n$out', const ['router_auto_optimize']);
    }
    if (lower.contains('بطي') || lower.contains('شيك') || lower.contains('فحص') || lower.contains('slow')) {
      final d = await tools.execute('router_diagnose_speed', {});
      final dsl = await tools.execute('router_get_dsl_stats', {});
      return AgentReply('فحصت الراوتر وخط DSL:\n\n📊 السرعة:\n$d\n\n📡 الخط:\n$dsl', const ['router_diagnose_speed', 'router_get_dsl_stats']);
    }
    if (lower.contains('جهاز') || lower.contains('أجهز') || lower.contains('متصل') || lower.contains('device')) {
      final out = await tools.execute('router_list_devices', {});
      return AgentReply('الأجهزة المتصلة:\n$out', const ['router_list_devices']);
    }
    final st = await tools.execute('router_get_status', {});
    return AgentReply(
      'المساعد المحلي شغال! جرب:\n• «النت بطيء شيك على الراوتر»\n• «سرّع وظبّط الواي فاي»\n• «وريني الأجهزة المتصلة»\n\nأو أضف مفتاح Gemini API Key للذكاء الكامل.\n\n$st',
      const ['router_get_status'],
    );
  }
}
