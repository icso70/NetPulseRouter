import 'package:flutter/material.dart';

class NetPulseColors {
  static const bgDark = Color(0xFF090D16);
  static const surfaceDark = Color(0xFF111827);
  static const surfaceVarDark = Color(0xFF192338);
  static const borderDark = Color(0xFF23324D);

  static const bgLight = Color(0xFFF3F6FB);
  static const surfaceLight = Color(0xFFFFFFFF);
  static const surfaceVarLight = Color(0xFFE8EEF8);
  static const borderLight = Color(0xFFD1DCEB);

  static const teal = Color(0xFF00E5C3);
  static const tealDark = Color(0xFF009E88);
  static const sky = Color(0xFF38BDF8);
  static const indigo = Color(0xFF818CF8);
  static const amber = Color(0xFFF59E0B);
  static const coral = Color(0xFFFB7185);
}

ThemeData buildNetPulseTheme({required bool dark}) {
  final scheme = dark
      ? const ColorScheme.dark(
          primary: NetPulseColors.teal,
          onPrimary: Color(0xFF04221D),
          secondary: NetPulseColors.sky,
          tertiary: NetPulseColors.indigo,
          surface: NetPulseColors.surfaceDark,
          surfaceContainerHighest: NetPulseColors.surfaceVarDark,
          outline: NetPulseColors.borderDark,
          error: NetPulseColors.coral,
        )
      : const ColorScheme.light(
          primary: NetPulseColors.tealDark,
          onPrimary: Colors.white,
          secondary: Color(0xFF0284C7),
          tertiary: Color(0xFF4F46E5),
          surface: NetPulseColors.surfaceLight,
          surfaceContainerHighest: NetPulseColors.surfaceVarLight,
          outline: NetPulseColors.borderLight,
          error: Color(0xFFE11D48),
        );

  return ThemeData(
    useMaterial3: true,
    colorScheme: scheme,
    scaffoldBackgroundColor: dark ? NetPulseColors.bgDark : NetPulseColors.bgLight,
    appBarTheme: AppBarTheme(
      backgroundColor: dark ? NetPulseColors.bgDark : NetPulseColors.bgLight,
      elevation: 0,
      centerTitle: true,
    ),
    inputDecorationTheme: InputDecorationTheme(
      border: OutlineInputBorder(borderRadius: BorderRadius.circular(14)),
      contentPadding: const EdgeInsets.symmetric(horizontal: 14, vertical: 12),
    ),
    navigationBarTheme: NavigationBarThemeData(
      backgroundColor: dark ? NetPulseColors.surfaceDark : NetPulseColors.surfaceLight,
      indicatorColor: NetPulseColors.teal.withValues(alpha: 0.18),
    ),
  );
}
