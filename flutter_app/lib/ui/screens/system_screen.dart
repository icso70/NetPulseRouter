import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import '../../models/router_models.dart';
import '../../services/app_state.dart';
import '../theme.dart';
import '../widgets.dart';

class SystemScreen extends StatefulWidget {
  const SystemScreen({super.key, required this.state});
  final AppState state;

  @override
  State<SystemScreen> createState() => _SystemScreenState();
}

class _SystemScreenState extends State<SystemScreen> {
  final _host = TextEditingController();
  final _user = TextEditingController();
  final _pass = TextEditingController();
  final _curAdmin = TextEditingController();
  final _newUser = TextEditingController();
  final _newPass = TextEditingController();
  final _rawPath = TextEditingController(text: '/html/status/dslinfo.asp');
  RouterProfileType _profile = RouterProfileType.huaweiHg531V1;
  bool _preferHttps = true;
  bool _forceLegacy = true;

  @override
  void initState() {
    super.initState();
    final c = widget.state.config;
    _host.text = c.host;
    _user.text = c.username;
    _pass.text = c.password;
    _newUser.text = c.username;
    _profile = c.profile;
    _preferHttps = c.preferHttps;
    _forceLegacy = c.forceLegacyTls;
  }

  @override
  Widget build(BuildContext context) {
    final s = widget.state;
    final ar = s.isArabic;
    final dsl = s.dslStats;

    return ListView(
      padding: const EdgeInsets.fromLTRB(16, 6, 16, 24),
      children: [
        GlassCard(
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              SectionHeader(
                title: ar ? 'الاتصال بالراوتر (قديم أو جديد)' : 'Router Profile',
                icon: Icons.router_rounded,
                subtitle: ar ? 'محرك BouncyCastle TLS 1.0/1.1/SSLv3 مدمج' : 'Raw BouncyCastle TLS 1.0/1.1/SSLv3 & OpenSSL',
              ),
              const SizedBox(height: 12),
              DropdownButtonFormField<RouterProfileType>(
                initialValue: _profile,
                isExpanded: true,
                decoration: InputDecoration(labelText: ar ? 'نوع الراوتر' : 'Router Model'),
                items: [
                  for (final p in RouterProfileType.values)
                    DropdownMenuItem(
                      value: p,
                      child: Text(ar ? p.displayNameAr : p.displayNameEn, overflow: TextOverflow.ellipsis),
                    ),
                ],
                onChanged: (v) {
                  if (v != null) setState(() => _profile = v);
                },
              ),
              const SizedBox(height: 10),
              TextField(controller: _host, decoration: InputDecoration(labelText: ar ? 'عنوان الراوتر (IP)' : 'Router IP')),
              const SizedBox(height: 10),
              Row(
                children: [
                  Expanded(child: TextField(controller: _user, decoration: InputDecoration(labelText: ar ? 'اسم المستخدم' : 'Username'))),
                  const SizedBox(width: 8),
                  Expanded(child: TextField(controller: _pass, obscureText: true, decoration: InputDecoration(labelText: ar ? 'باسورد الأدمن' : 'Admin Password'))),
                ],
              ),
              const SizedBox(height: 4),
              SwitchListTile(
                contentPadding: EdgeInsets.zero,
                title: Text(ar ? 'تفضيل HTTPS' : 'Prefer HTTPS'),
                subtitle: Text(
                  ar ? 'يتحوّل تلقائياً إلى HTTP عند الحاجة' : 'Falls back to HTTP automatically',
                  style: const TextStyle(fontSize: 11),
                ),
                value: _preferHttps,
                onChanged: (v) => setState(() => _preferHttps = v),
              ),
              SwitchListTile(
                contentPadding: EdgeInsets.zero,
                title: Text(ar ? 'محرك TLS القديم (HG531 V1)' : 'Legacy TLS Engine'),
                subtitle: Text(
                  ar ? 'يدعم TLS 1.0 / TLS 1.1 / SSLv3 و weak DH' : 'Supports TLS 1.0 / 1.1 / SSLv3 & weak DH',
                  style: const TextStyle(fontSize: 11),
                ),
                value: _forceLegacy,
                onChanged: (v) => setState(() => _forceLegacy = v),
              ),
              const SizedBox(height: 6),
              Row(
                children: [
                  Expanded(
                    flex: 3,
                    child: FilledButton.icon(
                      style: FilledButton.styleFrom(backgroundColor: NetPulseColors.teal, foregroundColor: const Color(0xFF04221D)),
                      onPressed: s.isLoading
                          ? null
                          : () => s.connect(s.config.copyWith(
                                host: _host.text.trim(),
                                username: _user.text.trim(),
                                password: _pass.text,
                                profile: _profile,
                                preferHttps: _preferHttps,
                                forceLegacyTls: _forceLegacy,
                              )),
                      icon: const Icon(Icons.login_rounded, size: 18),
                      label: Text(ar ? 'اتصال ودخول' : 'Connect', style: const TextStyle(fontWeight: FontWeight.w800)),
                    ),
                  ),
                  const SizedBox(width: 8),
                  Expanded(
                    flex: 2,
                    child: OutlinedButton.icon(
                      onPressed: s.isLoading ? null : s.autoDetect,
                      icon: const Icon(Icons.search_rounded, size: 18),
                      label: Text(ar ? 'كشف' : 'Detect'),
                    ),
                  ),
                ],
              ),
            ],
          ),
        ),
        const SizedBox(height: 14),
        GlassCard(
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              SectionHeader(title: ar ? 'تغيير يوزر وباسورد الأدمن' : 'Admin Credentials', icon: Icons.admin_panel_settings_rounded),
              const SizedBox(height: 10),
              TextField(controller: _curAdmin, obscureText: true, decoration: InputDecoration(labelText: ar ? 'الباسورد الحالي' : 'Current Password')),
              const SizedBox(height: 8),
              Row(
                children: [
                  Expanded(child: TextField(controller: _newUser, decoration: InputDecoration(labelText: ar ? 'اليوزر الجديد' : 'New User'))),
                  const SizedBox(width: 8),
                  Expanded(child: TextField(controller: _newPass, obscureText: true, decoration: InputDecoration(labelText: ar ? 'الباسورد الجديد' : 'New Password'))),
                ],
              ),
              const SizedBox(height: 10),
              SizedBox(
                width: double.infinity,
                child: FilledButton(
                  onPressed: () => s.changeAdmin(_curAdmin.text, _newUser.text.trim(), _newPass.text),
                  child: Text(ar ? 'تحديث بيانات الأدمن' : 'Update Admin'),
                ),
              ),
            ],
          ),
        ),
        const SizedBox(height: 14),
        GlassCard(
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              SectionHeader(title: ar ? 'إحصائيات خط DSL التفصيلية' : 'Full DSL Stats', icon: Icons.analytics_rounded, subtitle: dsl.lineStatus),
              const SizedBox(height: 8),
              Row(children: [Expanded(child: MetricTile(label: 'Down SNR', value: '${dsl.downstreamSnrDb}', unit: 'dB')), const SizedBox(width: 8), Expanded(child: MetricTile(label: 'Up SNR', value: '${dsl.upstreamSnrDb}', unit: 'dB', accent: NetPulseColors.sky))]),
              const SizedBox(height: 6),
              Row(children: [Expanded(child: MetricTile(label: 'Down Att', value: '${dsl.downstreamAttenuationDb}', unit: 'dB', accent: NetPulseColors.amber)), const SizedBox(width: 8), Expanded(child: MetricTile(label: 'CRC Errors', value: '${dsl.crcErrorsDown}', accent: dsl.crcErrorsDown > 200 ? NetPulseColors.coral : NetPulseColors.teal))]),
              const SizedBox(height: 8),
              Text(dsl.qualityVerdictAr, style: TextStyle(fontSize: 12, color: Theme.of(context).colorScheme.onSurfaceVariant)),
            ],
          ),
        ),
        const SizedBox(height: 14),
        GlassCard(
          child: Row(
            children: [
              Expanded(child: FilledButton.icon(style: FilledButton.styleFrom(backgroundColor: NetPulseColors.coral, foregroundColor: Colors.white), onPressed: s.reboot, icon: const Icon(Icons.restart_alt_rounded), label: Text(ar ? 'إعادة تشغيل' : 'Reboot'))),
              const SizedBox(width: 8),
              Expanded(child: OutlinedButton.icon(onPressed: s.reconnectDsl, icon: const Icon(Icons.sync_rounded), label: Text(ar ? 'تنشيط DSL' : 'Reconnect'))),
            ],
          ),
        ),
        const SizedBox(height: 14),
        GlassCard(
          child: Row(
            children: [
              Expanded(child: OutlinedButton.icon(onPressed: s.toggleLanguage, icon: const Icon(Icons.language_rounded), label: Text(ar ? 'English' : 'العربية'))),
              const SizedBox(width: 8),
              Expanded(child: OutlinedButton.icon(onPressed: s.toggleTheme, icon: const Icon(Icons.dark_mode_rounded), label: Text(s.isDark ? (ar ? 'فاتح' : 'Light') : (ar ? 'داكن' : 'Dark')))),
            ],
          ),
        ),
        const SizedBox(height: 14),
        GlassCard(
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Row(
                children: [
                  Expanded(child: SectionHeader(title: ar ? 'فاحص الطلبات والـ TLS الخام' : 'Raw Endpoint & TLS Log', icon: Icons.bug_report_rounded)),
                  IconButton(
                    tooltip: ar ? 'نسخ السجل' : 'Copy Log',
                    icon: const Icon(Icons.copy_rounded, size: 18),
                    onPressed: () {
                      final txt = s.httpLogs.map((l) => '[${l.engine}] ${l.method} ${l.url} -> ${l.statusCode} ${l.note}').join('\n');
                      Clipboard.setData(ClipboardData(text: txt));
                    },
                  ),
                ],
              ),
              const SizedBox(height: 8),
              Row(
                children: [
                  Expanded(child: TextField(controller: _rawPath, decoration: const InputDecoration(labelText: 'Endpoint'))),
                  const SizedBox(width: 8),
                  FilledButton(onPressed: () => s.fetchRaw(_rawPath.text.trim()), child: const Text('GET')),
                ],
              ),
              if (s.rawOutput.isNotEmpty) ...[
                const SizedBox(height: 8),
                SelectableText(s.rawOutput.length > 800 ? s.rawOutput.substring(0, 800) : s.rawOutput, style: const TextStyle(fontSize: 10, fontFamily: 'monospace')),
              ],
              const SizedBox(height: 6),
              for (final log in s.httpLogs.take(8))
                SelectableText(
                  '[${log.engine}] ${log.method} ${log.url} -> ${log.statusCode} (${log.durationMs}ms)${log.note.isNotEmpty ? ' | ${log.note}' : ''}',
                  style: TextStyle(fontSize: 10, fontFamily: 'monospace', color: log.statusCode >= 200 && log.statusCode < 400 ? NetPulseColors.teal : NetPulseColors.coral),
                ),
            ],
          ),
        ),
      ],
    );
  }
}
