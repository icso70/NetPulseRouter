import 'package:flutter/material.dart';
import 'package:qr_flutter/qr_flutter.dart';
import '../../services/app_state.dart';
import '../theme.dart';
import '../widgets.dart';

class WifiScreen extends StatefulWidget {
  const WifiScreen({super.key, required this.state});
  final AppState state;

  @override
  State<WifiScreen> createState() => _WifiScreenState();
}

class _WifiScreenState extends State<WifiScreen> {
  final _ssidCtrl = TextEditingController();
  final _passCtrl = TextEditingController();
  bool _showPass = false;
  bool _enabled = true;
  bool _hidden = false;
  bool _autoChannel = true;
  int _channel = 6;
  String _bw = '20/40';
  String _std = 'b/g/n';
  double _power = 100;
  double _maxClients = 32;
  bool _wmm = true;
  bool _shortGi = true;
  bool _aesOnly = true;
  bool _wps = false;
  bool _isolate = false;

  @override
  void initState() {
    super.initState();
    _syncFromState();
  }

  void _syncFromState() {
    final w = widget.state.wifiConfig;
    _enabled = w.enabled;
    if (w.ssid.isNotEmpty) _ssidCtrl.text = w.ssid;
    if (w.password.isNotEmpty && w.password != '••••••••') _passCtrl.text = w.password;
    _hidden = w.hidden;
    _autoChannel = w.autoChannel;
    _channel = w.channel;
    _bw = w.bandwidth;
    _std = w.standard;
    _power = w.txPowerPercent.toDouble();
    _maxClients = w.maxClients.toDouble();
    _wmm = w.wmmEnabled;
    _shortGi = w.shortGuardInterval;
    _aesOnly = !w.encryption.toUpperCase().contains('TKIP');
    _wps = w.wpsEnabled;
    _isolate = w.apIsolation;
  }

  void _showQrDialog(bool ar) {
    final ssid = _ssidCtrl.text.trim();
    final pass = _passCtrl.text;
    final sec = pass.isEmpty ? 'nopass' : 'WPA';
    final qrData = 'WIFI:T:$sec;S:$ssid;P:$pass;H:$_hidden;;';
    showDialog(
      context: context,
      builder: (_) => AlertDialog(
        title: Text(ar ? 'مشاركة الواي فاي بـ QR' : 'Share WiFi QR'),
        content: Column(
          mainAxisSize: MainAxisSize.min,
          children: [
            Container(
              padding: const EdgeInsets.all(10),
              decoration: BoxDecoration(color: Colors.white, borderRadius: BorderRadius.circular(16)),
              child: QrImageView(data: qrData, size: 200),
            ),
            const SizedBox(height: 10),
            Text(ssid, style: const TextStyle(fontWeight: FontWeight.w800)),
          ],
        ),
        actions: [TextButton(onPressed: () => Navigator.pop(context), child: Text(ar ? 'إغلاق' : 'Close'))],
      ),
    );
  }

  @override
  Widget build(BuildContext context) {
    final ar = widget.state.isArabic;
    return ListView(
      padding: const EdgeInsets.fromLTRB(16, 6, 16, 24),
      children: [
        GlassCard(
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              SectionHeader(title: ar ? 'إعدادات شبكة الواي فاي' : 'WiFi Settings', icon: Icons.wifi_rounded),
              SwitchListTile(
                contentPadding: EdgeInsets.zero,
                title: Text(ar ? 'تشغيل بث الواي فاي' : 'Enable WiFi Radio'),
                value: _enabled,
                onChanged: (v) => setState(() => _enabled = v),
              ),
              TextField(controller: _ssidCtrl, decoration: InputDecoration(labelText: ar ? 'اسم الشبكة (SSID)' : 'Network Name (SSID)')),
              const SizedBox(height: 10),
              TextField(
                controller: _passCtrl,
                obscureText: !_showPass,
                decoration: InputDecoration(
                  labelText: ar ? 'كلمة سر جديدة (WPA2)' : 'WiFi Password (WPA2)',
                  suffixIcon: IconButton(
                    icon: Icon(_showPass ? Icons.visibility_off : Icons.visibility),
                    onPressed: () => setState(() => _showPass = !_showPass),
                  ),
                ),
              ),
              const SizedBox(height: 10),
              Row(
                children: [
                  Expanded(child: OutlinedButton.icon(onPressed: () => _showQrDialog(ar), icon: const Icon(Icons.qr_code_2), label: Text(ar ? 'رمز QR' : 'QR'))),
                  const SizedBox(width: 8),
                  Expanded(child: OutlinedButton.icon(onPressed: widget.state.autoOptimize, icon: const Icon(Icons.auto_awesome), label: Text(ar ? 'أسرع إعداد' : 'Best Speed'))),
                ],
              ),
              SwitchListTile(contentPadding: EdgeInsets.zero, title: Text(ar ? 'إخفاء الشبكة (Hide SSID)' : 'Hide SSID'), value: _hidden, onChanged: (v) => setState(() => _hidden = v)),
              SwitchListTile(contentPadding: EdgeInsets.zero, title: Text(ar ? 'عزل الأجهزة (AP Isolation)' : 'AP Isolation'), value: _isolate, onChanged: (v) => setState(() => _isolate = v)),
            ],
          ),
        ),
        const SizedBox(height: 14),
        GlassCard(
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              SectionHeader(title: ar ? 'تظبيط السرعة والقناة' : 'Speed & Channel Tuning', icon: Icons.tune_rounded),
              SwitchListTile(contentPadding: EdgeInsets.zero, title: Text(ar ? 'قناة تلقائية (Auto)' : 'Auto Channel'), value: _autoChannel, onChanged: (v) => setState(() => _autoChannel = v)),
              if (!_autoChannel) ...[
                Wrap(
                  spacing: 6,
                  children: [
                    for (var ch = 1; ch <= 13; ch++)
                      ChoiceChip(
                        label: Text(ch == 1 || ch == 6 || ch == 11 ? '$ch ★' : '$ch'),
                        selected: _channel == ch,
                        onSelected: (_) => setState(() => _channel = ch),
                      ),
                  ],
                ),
                const SizedBox(height: 8),
              ],
              Wrap(
                spacing: 8,
                children: [
                  for (final bw in ['20', '40', '20/40'])
                    ChoiceChip(label: Text('${bw}MHz'), selected: _bw == bw, onSelected: (_) => setState(() => _bw = bw)),
                ],
              ),
              const SizedBox(height: 6),
              Wrap(
                spacing: 8,
                children: [
                  for (final m in ['b/g/n', 'g/n', 'n'])
                    ChoiceChip(label: Text('802.11 $m'), selected: _std == m, onSelected: (_) => setState(() => _std = m)),
                ],
              ),
              const SizedBox(height: 10),
              Text(ar ? 'قوة الإشارة: ${_power.toInt()}%' : 'TX Power: ${_power.toInt()}%', style: const TextStyle(fontWeight: FontWeight.w700)),
              Slider(value: _power, min: 20, max: 100, divisions: 4, onChanged: (v) => setState(() => _power = v)),
              Text(ar ? 'أقصى عدد أجهزة: ${_maxClients.toInt()}' : 'Max Devices: ${_maxClients.toInt()}', style: const TextStyle(fontWeight: FontWeight.w700)),
              Slider(value: _maxClients, min: 1, max: 32, onChanged: (v) => setState(() => _maxClients = v)),
              SwitchListTile(contentPadding: EdgeInsets.zero, title: Text(ar ? 'تفعيل WMM (مهم للألعاب والفيديو)' : 'Enable WMM'), value: _wmm, onChanged: (v) => setState(() => _wmm = v)),
              SwitchListTile(contentPadding: EdgeInsets.zero, title: Text(ar ? 'Short Guard Interval (+11% سرعة)' : 'Short GI (+11% speed)'), value: _shortGi, onChanged: (v) => setState(() => _shortGi = v)),
            ],
          ),
        ),
        const SizedBox(height: 14),
        GlassCard(
          child: Column(
            children: [
              SectionHeader(title: ar ? 'الأمان والتشفير' : 'Security', icon: Icons.lock_rounded),
              SwitchListTile(contentPadding: EdgeInsets.zero, title: Text(ar ? 'WPA2-AES فقط (يفتح 300Mbps)' : 'WPA2-AES Only (300Mbps)'), value: _aesOnly, onChanged: (v) => setState(() => _aesOnly = v)),
              SwitchListTile(contentPadding: EdgeInsets.zero, title: Text(ar ? 'تشغيل WPS (يفضل قفله)' : 'WPS (Recommended Off)'), value: _wps, onChanged: (v) => setState(() => _wps = v)),
            ],
          ),
        ),
        const SizedBox(height: 16),
        SizedBox(
          height: 52,
          child: FilledButton.icon(
            style: FilledButton.styleFrom(backgroundColor: NetPulseColors.teal, foregroundColor: const Color(0xFF04221D)),
            onPressed: widget.state.isLoading
                ? null
                : () => widget.state.saveWifi(widget.state.wifiConfig.copyWith(
                      enabled: _enabled,
                      ssid: _ssidCtrl.text.trim(),
                      password: _passCtrl.text,
                      hidden: _hidden,
                      autoChannel: _autoChannel,
                      channel: _channel,
                      bandwidth: _bw,
                      standard: _std,
                      txPowerPercent: _power.toInt(),
                      maxClients: _maxClients.toInt(),
                      wmmEnabled: _wmm,
                      shortGuardInterval: _shortGi,
                      apIsolation: _isolate,
                      encryption: _aesOnly ? 'AESEncryption' : 'TKIPandAESEncryption',
                      wpsEnabled: _wps,
                    )),
            icon: const Icon(Icons.save_rounded),
            label: Text(ar ? 'حفظ وتطبيق إعدادات الواي فاي' : 'Save & Apply WiFi', style: const TextStyle(fontWeight: FontWeight.w800)),
          ),
        ),
      ],
    );
  }
}
