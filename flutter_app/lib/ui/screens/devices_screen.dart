import 'package:flutter/material.dart';
import '../../models/router_models.dart';
import '../../services/app_state.dart';
import '../theme.dart';
import '../widgets.dart';

class DevicesScreen extends StatefulWidget {
  const DevicesScreen({super.key, required this.state});
  final AppState state;

  @override
  State<DevicesScreen> createState() => _DevicesScreenState();
}

class _DevicesScreenState extends State<DevicesScreen> {
  final _dns1 = TextEditingController();
  final _dns2 = TextEditingController();
  final _macCtrl = TextEditingController();
  bool _qosEnabled = true;
  String _qosPreset = 'balanced';

  @override
  void initState() {
    super.initState();
    _dns1.text = widget.state.dnsConfig.primaryDns;
    _dns2.text = widget.state.dnsConfig.secondaryDns;
    _qosEnabled = widget.state.qosConfig.enabled;
    _qosPreset = widget.state.qosConfig.preset;
  }

  @override
  Widget build(BuildContext context) {
    final ar = widget.state.isArabic;
    final s = widget.state;
    return ListView(
      padding: const EdgeInsets.fromLTRB(16, 6, 16, 24),
      children: [
        Row(
          children: [
            Expanded(child: SectionHeader(title: ar ? 'الأجهزة المتصلة (${s.devices.length})' : 'Connected (${s.devices.length})', icon: Icons.devices_rounded)),
            FilledButton.tonal(onPressed: () => s.refreshAll(), child: Text(ar ? 'تحديث' : 'Refresh')),
          ],
        ),
        const SizedBox(height: 10),
        if (s.devices.isEmpty)
          GlassCard(child: Text(ar ? 'لا توجد أجهزة حالياً — سجل الدخول أو اضغط تحديث.' : 'No devices loaded yet.')),
        for (final d in s.devices) ...[
          GlassCard(
            borderColor: d.isBlocked ? NetPulseColors.coral.withValues(alpha: 0.6) : null,
            child: Row(
              children: [
                Icon(d.connectionType == 'LAN' ? Icons.lan_rounded : Icons.wifi_rounded, color: d.isBlocked ? NetPulseColors.coral : NetPulseColors.sky),
                const SizedBox(width: 10),
                Expanded(
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Text(d.name, style: const TextStyle(fontWeight: FontWeight.w800)),
                      Text('${d.ipAddress} • ${d.macAddress}', style: TextStyle(fontSize: 11, color: Theme.of(context).colorScheme.onSurfaceVariant)),
                      const SizedBox(height: 4),
                      Wrap(
                        spacing: 6,
                        children: [
                          StatusPill(text: d.connectionType, color: NetPulseColors.sky),
                          if (d.signalDbm != null) StatusPill(text: '${d.signalDbm} dBm', color: d.signalDbm! >= -65 ? NetPulseColors.teal : NetPulseColors.amber),
                          if (d.isBlocked) StatusPill(text: ar ? 'محظور' : 'Blocked', color: NetPulseColors.coral),
                        ],
                      ),
                    ],
                  ),
                ),
                FilledButton.tonal(
                  onPressed: () => s.toggleBlock(d.macAddress, !d.isBlocked),
                  style: FilledButton.styleFrom(
                    backgroundColor: (d.isBlocked ? NetPulseColors.teal : NetPulseColors.coral).withValues(alpha: 0.16),
                    foregroundColor: d.isBlocked ? NetPulseColors.teal : NetPulseColors.coral,
                  ),
                  child: Text(d.isBlocked ? (ar ? 'سماح' : 'Allow') : (ar ? 'حظر' : 'Block')),
                ),
              ],
            ),
          ),
          const SizedBox(height: 10),
        ],
        GlassCard(
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              SectionHeader(title: ar ? 'حظر جهاز بالـ MAC' : 'Block by MAC', icon: Icons.block_rounded),
              const SizedBox(height: 8),
              Row(
                children: [
                  Expanded(child: TextField(controller: _macCtrl, decoration: const InputDecoration(labelText: 'AA:BB:CC:DD:EE:FF'))),
                  const SizedBox(width: 8),
                  FilledButton(
                    onPressed: () {
                      if (_macCtrl.text.trim().isNotEmpty) {
                        s.toggleBlock(_macCtrl.text.trim(), true);
                        _macCtrl.clear();
                      }
                    },
                    child: Text(ar ? 'حظر' : 'Block'),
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
              SectionHeader(title: ar ? 'مسرّع DNS و DHCP' : 'DNS Optimizer', icon: Icons.dns_rounded),
              const SizedBox(height: 8),
              Wrap(
                spacing: 6,
                children: [
                  for (final p in [('Cloudflare', '1.1.1.1', '1.0.0.1'), ('Google', '8.8.8.8', '8.8.4.4'), ('AdGuard', '94.140.14.14', '94.140.15.15'), ('Quad9', '9.9.9.9', '149.112.112.112')])
                    ActionChip(label: Text(p.$1), onPressed: () => setState(() { _dns1.text = p.$2; _dns2.text = p.$3; })),
                ],
              ),
              const SizedBox(height: 10),
              Row(
                children: [
                  Expanded(child: TextField(controller: _dns1, decoration: const InputDecoration(labelText: 'Primary DNS'))),
                  const SizedBox(width: 8),
                  Expanded(child: TextField(controller: _dns2, decoration: const InputDecoration(labelText: 'Secondary DNS'))),
                ],
              ),
              const SizedBox(height: 10),
              SizedBox(
                width: double.infinity,
                child: FilledButton(
                  style: FilledButton.styleFrom(backgroundColor: NetPulseColors.teal, foregroundColor: const Color(0xFF04221D)),
                  onPressed: () => s.saveDns(s.dnsConfig.copyWith(primaryDns: _dns1.text.trim(), secondaryDns: _dns2.text.trim())),
                  child: Text(ar ? 'تطبيق DNS على الراوتر' : 'Apply DNS', style: const TextStyle(fontWeight: FontWeight.w800)),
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
              SectionHeader(title: ar ? 'أولوية السرعة (QoS)' : 'QoS Priority', icon: Icons.speed_rounded),
              SwitchListTile(contentPadding: EdgeInsets.zero, title: Text(ar ? 'تفعيل QoS الذكي' : 'Enable QoS'), value: _qosEnabled, onChanged: (v) => setState(() => _qosEnabled = v)),
              Wrap(
                spacing: 6,
                children: [
                  for (final m in [('balanced', ar ? 'متوازن' : 'Balanced'), ('gaming', ar ? 'ألعاب 🎮' : 'Gaming'), ('streaming', ar ? 'فيديو 🎬' : 'Streaming'), ('download', ar ? 'تحميل ⬇️' : 'Download')])
                    ChoiceChip(label: Text(m.$2), selected: _qosPreset == m.$1, onSelected: (_) => setState(() => _qosPreset = m.$1)),
                ],
              ),
              const SizedBox(height: 8),
              SizedBox(
                width: double.infinity,
                child: FilledButton(
                  onPressed: () => s.saveQos(QosConfig(enabled: _qosEnabled, preset: _qosPreset)),
                  child: Text(ar ? 'حفظ وضع QoS' : 'Save QoS'),
                ),
              ),
            ],
          ),
        ),
      ],
    );
  }
}
