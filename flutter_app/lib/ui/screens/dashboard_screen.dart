import 'package:flutter/material.dart';
import '../../models/router_models.dart';
import '../../services/app_state.dart';
import '../theme.dart';
import '../widgets.dart';

class DashboardScreen extends StatelessWidget {
  const DashboardScreen({
    super.key,
    required this.state,
    required this.onGoToTab,
  });

  final AppState state;
  final void Function(int) onGoToTab;

  @override
  Widget build(BuildContext context) {
    final ar = state.isArabic;
    final st = state.status;
    final dsl = state.dslStats;
    final diag = state.report;
    final score = diag?.healthScore ?? (dsl.qualityScore > 0 ? dsl.qualityScore : (st.connected ? 78 : 0));

    return ListView(
      padding: const EdgeInsets.fromLTRB(16, 6, 16, 24),
      children: [
        if (st.isDemo) ...[
          GlassCard(
            borderColor: NetPulseColors.amber.withValues(alpha: 0.6),
            color: NetPulseColors.amber.withValues(alpha: 0.1),
            child: Row(
              children: [
                const Icon(Icons.warning_amber_rounded, color: NetPulseColors.amber),
                const SizedBox(width: 10),
                Expanded(
                  child: Text(
                    ar ? 'وضع التجربة نشط (محاكاة) — اربط راوترك HG531 V1 من تبويب النظام.' : 'Demo simulation active — connect your real router in System tab.',
                    style: const TextStyle(fontSize: 12, fontWeight: FontWeight.w600),
                  ),
                ),
                TextButton(onPressed: () => onGoToTab(4), child: Text(ar ? 'ربط' : 'Link')),
              ],
            ),
          ),
          const SizedBox(height: 12),
        ],
        GlassCard(
          borderColor: (st.connected ? NetPulseColors.teal : NetPulseColors.coral).withValues(alpha: 0.45),
          child: Column(
            children: [
              Row(
                children: [
                  Container(
                    width: 46,
                    height: 46,
                    decoration: BoxDecoration(
                      borderRadius: BorderRadius.circular(14),
                      gradient: LinearGradient(
                        colors: [NetPulseColors.teal.withValues(alpha: 0.25), NetPulseColors.sky.withValues(alpha: 0.25)],
                      ),
                    ),
                    child: const Icon(Icons.router_rounded, color: NetPulseColors.teal, size: 26),
                  ),
                  const SizedBox(width: 12),
                  Expanded(
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        Text(st.modelName, style: const TextStyle(fontSize: 16, fontWeight: FontWeight.w800)),
                        Text('${st.gatewayIp} • ${st.manufacturer}', style: TextStyle(fontSize: 12, color: Theme.of(context).colorScheme.onSurfaceVariant)),
                      ],
                    ),
                  ),
                  StatusPill(
                    text: st.connected ? (ar ? 'متصل' : 'Online') : (ar ? 'غير متصل' : 'Offline'),
                    color: st.connected ? NetPulseColors.teal : NetPulseColors.coral,
                  ),
                ],
              ),
              const SizedBox(height: 12),
              Container(
                width: double.infinity,
                padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 8),
                decoration: BoxDecoration(
                  color: Theme.of(context).colorScheme.surfaceContainerHighest.withValues(alpha: 0.55),
                  borderRadius: BorderRadius.circular(12),
                ),
                child: Row(
                  children: [
                    const Icon(Icons.security_rounded, color: NetPulseColors.sky, size: 18),
                    const SizedBox(width: 8),
                    Expanded(
                      child: Column(
                        crossAxisAlignment: CrossAxisAlignment.start,
                        children: [
                          Text(
                            ar ? 'محرك التوافق مع الراوترات القديمة (Android + iPhone)' : 'Legacy TLS Engine (Android + iOS)',
                            style: const TextStyle(fontSize: 11, fontWeight: FontWeight.w700, color: NetPulseColors.sky),
                          ),
                          Text(
                            '${st.tlsInfo.protocol} • ${st.tlsInfo.tlsVersion} • ${st.tlsInfo.engineName}',
                            style: TextStyle(fontSize: 11, color: Theme.of(context).colorScheme.onSurfaceVariant),
                          ),
                        ],
                      ),
                    ),
                  ],
                ),
              ),
              const SizedBox(height: 12),
              Row(
                children: [
                  Expanded(child: MetricTile(label: ar ? 'المدة' : 'Uptime', value: formatUptime(st.uptimeSeconds), accent: Theme.of(context).colorScheme.onSurface)),
                  const SizedBox(width: 8),
                  Expanded(child: MetricTile(label: ar ? 'IP الخارجي' : 'WAN IP', value: st.wanIp, accent: NetPulseColors.sky)),
                ],
              ),
              if (!st.connected) ...[
                const SizedBox(height: 12),
                Row(
                  children: [
                    Expanded(child: FilledButton(onPressed: () => onGoToTab(4), child: Text(ar ? 'إعداد الاتصال' : 'Configure'))),
                    const SizedBox(width: 8),
                    Expanded(child: OutlinedButton(onPressed: state.switchToDemo, child: Text(ar ? 'تجربة فورية' : 'Try Demo'))),
                  ],
                ),
              ],
            ],
          ),
        ),
        const SizedBox(height: 14),
        GlassCard(
          child: Row(
            children: [
              HealthGauge(score: score, label: ar ? 'مؤشر السرعة' : 'Health'),
              const SizedBox(width: 14),
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(ar ? 'تسريع وتظبيط الراوتر' : 'Speed Optimizer', style: const TextStyle(fontSize: 16, fontWeight: FontWeight.w800)),
                    const SizedBox(height: 6),
                    Text(
                      diag?.summaryAr ?? (ar ? 'فحص شامل أو تسريع تلقائي لضبط القناة وAES وDNS وQoS فوراً.' : 'Diagnose lag or run 1-tap WiFi & DNS tuning.'),
                      style: TextStyle(fontSize: 12, color: Theme.of(context).colorScheme.onSurfaceVariant),
                    ),
                    const SizedBox(height: 10),
                    SizedBox(
                      width: double.infinity,
                      child: FilledButton.icon(
                        onPressed: state.isLoading ? null : state.autoOptimize,
                        style: FilledButton.styleFrom(backgroundColor: NetPulseColors.teal, foregroundColor: const Color(0xFF04221D)),
                        icon: const Icon(Icons.auto_fix_high_rounded, size: 18),
                        label: Text(ar ? 'تسريع تلقائي الآن' : 'Turbo Optimize', style: const TextStyle(fontWeight: FontWeight.w800)),
                      ),
                    ),
                  ],
                ),
              ),
            ],
          ),
        ),
        const SizedBox(height: 14),
        Row(
          children: [
            _QuickTile(Icons.network_check_rounded, ar ? 'فحص شامل' : 'Diagnose', NetPulseColors.sky, state.runDiagnostics),
            const SizedBox(width: 8),
            _QuickTile(Icons.wifi_rounded, ar ? 'الواي فاي' : 'WiFi', NetPulseColors.teal, () => onGoToTab(1)),
            const SizedBox(width: 8),
            _QuickTile(Icons.refresh_rounded, ar ? 'تحديث' : 'Refresh', NetPulseColors.indigo, () => state.refreshAll()),
            const SizedBox(width: 8),
            _QuickTile(Icons.restart_alt_rounded, ar ? 'ريستارت' : 'Reboot', NetPulseColors.coral, state.reboot),
          ],
        ),
        const SizedBox(height: 14),
        GlassCard(
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              SectionHeader(title: ar ? 'سرعة خط الـ DSL (WE)' : 'DSL Telemetry', icon: Icons.speed_rounded, subtitle: dsl.modulation),
              const SizedBox(height: 12),
              Row(
                children: [
                  Expanded(child: MetricTile(label: ar ? 'التحميل' : 'Down', value: dsl.downstreamRateKbps > 0 ? (dsl.downstreamRateKbps / 1000).toStringAsFixed(1) : '—', unit: 'Mbps', accent: NetPulseColors.teal)),
                  const SizedBox(width: 8),
                  Expanded(child: MetricTile(label: ar ? 'الرفع' : 'Up', value: dsl.upstreamRateKbps > 0 ? (dsl.upstreamRateKbps / 1000).toStringAsFixed(1) : '—', unit: 'Mbps', accent: NetPulseColors.sky)),
                  const SizedBox(width: 8),
                  Expanded(child: MetricTile(label: 'SNR', value: dsl.downstreamSnrDb > 0 ? dsl.downstreamSnrDb.toStringAsFixed(1) : '—', unit: 'dB', accent: dsl.downstreamSnrDb >= 10 ? NetPulseColors.teal : NetPulseColors.amber)),
                ],
              ),
              const SizedBox(height: 8),
              Text(dsl.qualityVerdictAr, style: TextStyle(fontSize: 12, color: Theme.of(context).colorScheme.onSurfaceVariant)),
            ],
          ),
        ),
        if (diag != null) ...[
          const SizedBox(height: 14),
          GlassCard(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                SectionHeader(
                  title: ar ? 'نتائج فحص DNS والقنوات' : 'DNS & Channel Report',
                  icon: Icons.dns_rounded,
                  subtitle: 'Ping: ${diag.internetPingMs}ms • Jitter: ${diag.jitterMs}ms',
                ),
                const SizedBox(height: 10),
                for (final b in diag.dnsBenchmarks.take(4)) ...[
                  BarMeter(
                    label: '${b.name} (${b.primaryIp})',
                    valueText: b.reachable ? '${b.latencyMs} ms' : (ar ? 'غير متاح' : 'N/A'),
                    progress: b.reachable ? (1.0 - (b.latencyMs / 250.0)) : 0.05,
                    color: b.primaryIp == diag.recommendedDns ? NetPulseColors.teal : NetPulseColors.sky,
                  ),
                  const SizedBox(height: 8),
                ],
                const Divider(),
                for (final i in diag.issues) Text('• $i', style: const TextStyle(fontSize: 12, color: NetPulseColors.amber)),
                const SizedBox(height: 4),
                for (final r in diag.recommendations) Text('✓ $r', style: const TextStyle(fontSize: 12, color: NetPulseColors.teal)),
              ],
            ),
          ),
        ],
      ],
    );
  }
}

class _QuickTile extends StatelessWidget {
  const _QuickTile(this.icon, this.label, this.color, this.onTap);
  final IconData icon;
  final String label;
  final Color color;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    return Expanded(
      child: FilledButton.tonal(
        onPressed: onTap,
        style: FilledButton.styleFrom(
          padding: const EdgeInsets.symmetric(vertical: 14, horizontal: 4),
          shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(16)),
        ),
        child: Column(
          mainAxisSize: MainAxisSize.min,
          children: [
            Icon(icon, color: color, size: 22),
            const SizedBox(height: 4),
            Text(label, style: const TextStyle(fontSize: 11, fontWeight: FontWeight.w700), maxLines: 1),
          ],
        ),
      ),
    );
  }
}
