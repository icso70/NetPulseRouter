import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_localizations/flutter_localizations.dart';
import 'services/app_state.dart';
import 'ui/screens/ai_mcp_screen.dart';
import 'ui/screens/dashboard_screen.dart';
import 'ui/screens/devices_screen.dart';
import 'ui/screens/system_screen.dart';
import 'ui/screens/wifi_screen.dart';
import 'ui/theme.dart';

void main() {
  WidgetsFlutterBinding.ensureInitialized();
  runApp(const NetPulseRouterApp());
}

class NetPulseRouterApp extends StatefulWidget {
  const NetPulseRouterApp({super.key});

  @override
  State<NetPulseRouterApp> createState() => _NetPulseRouterAppState();
}

class _NetPulseRouterAppState extends State<NetPulseRouterApp> {
  final AppState _state = AppState();
  int _tab = 0;

  @override
  void initState() {
    super.initState();
    _state.addListener(_onStateChanged);
    _state.init();
  }

  void _onStateChanged() {
    if (mounted) setState(() {});
  }

  @override
  void dispose() {
    _state.removeListener(_onStateChanged);
    _state.mcpServer.stop();
    _state.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final ar = _state.isArabic;
    return MaterialApp(
      debugShowCheckedModeBanner: false,
      title: 'NetPulse راوتر',
      theme: buildNetPulseTheme(dark: _state.isDark),
      locale: Locale(ar ? 'ar' : 'en'),
      supportedLocales: const [Locale('ar'), Locale('en')],
      localizationsDelegates: const [
        GlobalMaterialLocalizations.delegate,
        GlobalWidgetsLocalizations.delegate,
        GlobalCupertinoLocalizations.delegate,
      ],
      home: Directionality(
        textDirection: ar ? TextDirection.rtl : TextDirection.ltr,
        child: Scaffold(
          appBar: AppBar(
            title: Text(
              ar ? 'NetPulse • تحكم الراوتر' : 'NetPulse Router Control',
              style: const TextStyle(fontWeight: FontWeight.w900, fontSize: 18),
            ),
            bottom: _state.isLoading
                ? const PreferredSize(
                    preferredSize: Size.fromHeight(3),
                    child: LinearProgressIndicator(minHeight: 3, color: NetPulseColors.teal),
                  )
                : null,
          ),
          body: Column(
            children: [
              if (_state.bannerMessage != null)
                Container(
                  width: double.infinity,
                  margin: const EdgeInsets.fromLTRB(16, 4, 16, 6),
                  padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 8),
                  constraints: const BoxConstraints(maxHeight: 150),
                  decoration: BoxDecoration(
                    color: (_state.bannerIsError ? NetPulseColors.coral : NetPulseColors.teal).withValues(alpha: 0.16),
                    borderRadius: BorderRadius.circular(14),
                    border: Border.all(
                      color: (_state.bannerIsError ? NetPulseColors.coral : NetPulseColors.teal).withValues(alpha: 0.4),
                    ),
                  ),
                  child: Row(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Expanded(
                        child: SingleChildScrollView(
                          child: SelectableText(
                            _state.bannerMessage!,
                            style: TextStyle(
                              fontSize: 12,
                              color: _state.bannerIsError ? NetPulseColors.coral : NetPulseColors.teal,
                            ),
                          ),
                        ),
                      ),
                      IconButton(
                        tooltip: ar ? 'نسخ' : 'Copy',
                        icon: const Icon(Icons.copy_rounded, size: 16),
                        onPressed: () {
                          Clipboard.setData(ClipboardData(text: _state.bannerMessage!));
                        },
                        padding: const EdgeInsets.all(4),
                        constraints: const BoxConstraints(),
                      ),
                      IconButton(
                        tooltip: ar ? 'إغلاق' : 'Close',
                        icon: const Icon(Icons.close_rounded, size: 16),
                        onPressed: _state.clearBanner,
                        padding: const EdgeInsets.all(4),
                        constraints: const BoxConstraints(),
                      ),
                    ],
                  ),
                ),
              Expanded(
                child: IndexedStack(
                  index: _tab,
                  children: [
                    DashboardScreen(state: _state, onGoToTab: (i) => setState(() => _tab = i)),
                    WifiScreen(state: _state),
                    DevicesScreen(state: _state),
                    AiMcpScreen(state: _state),
                    SystemScreen(state: _state),
                  ],
                ),
              ),
            ],
          ),
          bottomNavigationBar: NavigationBar(
            selectedIndex: _tab,
            onDestinationSelected: (i) => setState(() => _tab = i),
            destinations: [
              NavigationDestination(icon: const Icon(Icons.dashboard_rounded), label: ar ? 'الرئيسية' : 'Home'),
              NavigationDestination(icon: const Icon(Icons.wifi_rounded), label: ar ? 'الواي فاي' : 'WiFi'),
              NavigationDestination(icon: const Icon(Icons.devices_rounded), label: ar ? 'الأجهزة' : 'Devices'),
              NavigationDestination(icon: const Icon(Icons.auto_awesome_rounded), label: ar ? 'الذكاء' : 'AI/MCP'),
              NavigationDestination(icon: const Icon(Icons.settings_rounded), label: ar ? 'النظام' : 'System'),
            ],
          ),
        ),
      ),
    );
  }
}
