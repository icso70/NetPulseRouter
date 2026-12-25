import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import '../../services/app_state.dart';
import '../theme.dart';
import '../widgets.dart';

class AiMcpScreen extends StatefulWidget {
  const AiMcpScreen({super.key, required this.state});
  final AppState state;

  @override
  State<AiMcpScreen> createState() => _AiMcpScreenState();
}

class _AiMcpScreenState extends State<AiMcpScreen> {
  final _promptCtrl = TextEditingController();
  final _keyCtrl = TextEditingController();
  final _modelCtrl = TextEditingController();
  final _portCtrl = TextEditingController();
  bool _showKey = false;
  bool _copied = false;

  @override
  void initState() {
    super.initState();
    _keyCtrl.text = widget.state.geminiApiKey;
    _modelCtrl.text = widget.state.geminiModel;
    _portCtrl.text = widget.state.mcpPort.toString();
  }

  @override
  Widget build(BuildContext context) {
    final s = widget.state;
    final ar = s.isArabic;
    final mcp = s.mcpServer;
    final jsonSnippet = s.buildMcpConfigJson();

    return ListView(
      padding: const EdgeInsets.fromLTRB(16, 6, 16, 24),
      children: [
        GlassCard(
          borderColor: mcp.isRunning ? NetPulseColors.indigo.withValues(alpha: 0.7) : null,
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Row(
                children: [
                  const Icon(Icons.hub_rounded, color: NetPulseColors.indigo, size: 26),
                  const SizedBox(width: 10),
                  Expanded(
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        Text(ar ? 'خادم MCP / API (Antigravity & Gemini)' : 'MCP / REST Bridge', style: const TextStyle(fontWeight: FontWeight.w800)),
                        Text(
                          mcp.isRunning ? 'http://${mcp.localIp}:${mcp.port}/mcp' : (ar ? 'متوقف — اضغط تشغيل' : 'Stopped'),
                          style: const TextStyle(fontSize: 11, color: NetPulseColors.sky, fontFamily: 'monospace'),
                        ),
                      ],
                    ),
                  ),
                  StatusPill(text: mcp.isRunning ? (ar ? 'يعمل' : 'Live') : (ar ? 'متوقف' : 'Off'), color: mcp.isRunning ? NetPulseColors.teal : NetPulseColors.amber),
                ],
              ),
              const SizedBox(height: 10),
              Row(
                children: [
                  Expanded(
                    child: FilledButton.icon(
                      style: FilledButton.styleFrom(backgroundColor: mcp.isRunning ? NetPulseColors.coral : NetPulseColors.indigo, foregroundColor: Colors.white),
                      onPressed: () => s.toggleMcpServer(!mcp.isRunning),
                      icon: Icon(mcp.isRunning ? Icons.stop_rounded : Icons.play_arrow_rounded),
                      label: Text(mcp.isRunning ? (ar ? 'إيقاف' : 'Stop') : (ar ? 'تشغيل MCP' : 'Start MCP')),
                    ),
                  ),
                  const SizedBox(width: 8),
                  Expanded(
                    child: OutlinedButton.icon(
                      onPressed: () {
                        Clipboard.setData(ClipboardData(text: jsonSnippet));
                        setState(() => _copied = true);
                      },
                      icon: const Icon(Icons.copy_rounded, size: 16),
                      label: Text(_copied ? (ar ? 'تم النسخ ✓' : 'Copied ✓') : (ar ? 'نسخ الإعداد' : 'Copy JSON')),
                    ),
                  ),
                ],
              ),
              const SizedBox(height: 10),
              Row(
                children: [
                  Expanded(child: TextField(controller: _portCtrl, keyboardType: TextInputType.number, decoration: InputDecoration(labelText: ar ? 'المنفذ' : 'Port'))),
                  const SizedBox(width: 8),
                  OutlinedButton(onPressed: () => s.updateMcpPort(int.tryParse(_portCtrl.text) ?? 8765), child: Text(ar ? 'حفظ' : 'Save')),
                  const SizedBox(width: 6),
                  OutlinedButton(onPressed: s.regenerateToken, child: const Text('Token')),
                ],
              ),
              const SizedBox(height: 8),
              Container(
                width: double.infinity,
                padding: const EdgeInsets.all(10),
                decoration: BoxDecoration(
                  color: Theme.of(context).colorScheme.surfaceContainerHighest.withValues(alpha: 0.65),
                  borderRadius: BorderRadius.circular(10),
                ),
                child: SelectableText(jsonSnippet, style: const TextStyle(fontSize: 11, fontFamily: 'monospace', color: NetPulseColors.teal)),
              ),
              if (mcp.recentLogs.isNotEmpty) ...[
                const SizedBox(height: 8),
                for (final l in mcp.recentLogs.take(3))
                  Text(l, style: TextStyle(fontSize: 10, fontFamily: 'monospace', color: Theme.of(context).colorScheme.onSurfaceVariant)),
              ],
            ],
          ),
        ),
        const SizedBox(height: 14),
        GlassCard(
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              SectionHeader(title: ar ? 'المساعد الذكي (Gemini AI)' : 'Gemini AI Assistant', icon: Icons.auto_awesome_rounded),
              const SizedBox(height: 8),
              OutlinedButton.icon(
                onPressed: () => setState(() => _showKey = !_showKey),
                icon: const Icon(Icons.key_rounded, size: 16),
                label: Text(ar ? 'إعداد مفتاح Gemini API Key' : 'Gemini API Key'),
              ),
              if (_showKey) ...[
                const SizedBox(height: 8),
                TextField(controller: _keyCtrl, obscureText: true, decoration: const InputDecoration(labelText: 'Gemini API Key')),
                const SizedBox(height: 8),
                TextField(controller: _modelCtrl, decoration: const InputDecoration(labelText: 'Model (gemini-2.5-flash)')),
                const SizedBox(height: 8),
                FilledButton(onPressed: () { s.saveGemini(_keyCtrl.text, _modelCtrl.text); setState(() => _showKey = false); }, child: Text(ar ? 'حفظ' : 'Save')),
              ],
              const SizedBox(height: 10),
              Wrap(
                spacing: 6,
                children: [
                  for (final qp in ar ? ['النت بطيء شيك على الراوتر', 'سرّع وظبّط الواي فاي', 'وريني الأجهزة المتصلة'] : ['Check why internet is slow', 'Optimize WiFi', 'List devices'])
                    ActionChip(label: Text(qp, style: const TextStyle(fontSize: 11)), onPressed: () => s.sendAiMessage(qp)),
                ],
              ),
              const SizedBox(height: 10),
              for (final msg in s.chat)
                Align(
                  alignment: msg.isUser ? AlignmentDirectional.centerEnd : AlignmentDirectional.centerStart,
                  child: Container(
                    margin: const EdgeInsets.only(bottom: 8),
                    padding: const EdgeInsets.all(11),
                    constraints: const BoxConstraints(maxWidth: 320),
                    decoration: BoxDecoration(
                      color: msg.isUser
                          ? NetPulseColors.indigo.withValues(alpha: 0.25)
                          : Theme.of(context).colorScheme.surfaceContainerHighest.withValues(alpha: 0.8),
                      borderRadius: BorderRadius.circular(14),
                    ),
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        if (msg.toolCalls.isNotEmpty)
                          Text('⚙ ${msg.toolCalls.join(", ")}', style: const TextStyle(fontSize: 10, color: NetPulseColors.teal, fontFamily: 'monospace')),
                        SelectableText(msg.text, style: const TextStyle(fontSize: 12)),
                      ],
                    ),
                  ),
                ),
              if (s.isAiThinking) const LinearProgressIndicator(),
              const SizedBox(height: 8),
              Row(
                children: [
                  Expanded(
                    child: TextField(
                      controller: _promptCtrl,
                      decoration: InputDecoration(hintText: ar ? 'اكتب أمرك للراوتر…' : 'Ask or command the router…'),
                    ),
                  ),
                  const SizedBox(width: 8),
                  IconButton.filled(
                    onPressed: s.isAiThinking
                        ? null
                        : () {
                            if (_promptCtrl.text.trim().isNotEmpty) {
                              s.sendAiMessage(_promptCtrl.text.trim());
                              _promptCtrl.clear();
                            }
                          },
                    icon: const Icon(Icons.send_rounded),
                  ),
                ],
              ),
            ],
          ),
        ),
      ],
    );
  }
}
