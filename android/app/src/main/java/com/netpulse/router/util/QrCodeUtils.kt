package com.netpulse.router.util

import android.graphics.Bitmap
import android.graphics.Color
import com.google.zxing.BarcodeFormat
import com.google.zxing.MultiFormatWriter

object QrCodeUtils {
    fun generateWifiQr(ssid: String, password: String, hidden: Boolean, sizePx: Int = 512): Bitmap? {
        val security = if (password.isBlank()) "nopass" else "WPA"
        val escapedSsid = ssid.replace("\\", "\\\\").replace(";", "\\;").replace(",", "\\,").replace(":", "\\:")
        val escapedPass = password.replace("\\", "\\\\").replace(";", "\\;").replace(",", "\\,").replace(":", "\\:")
        val payload = "WIFI:T:$security;S:$escapedSsid;P:$escapedPass;H:$hidden;;"
        return try {
            val matrix = MultiFormatWriter().encode(payload, BarcodeFormat.QR_CODE, sizePx, sizePx)
            val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
            for (x in 0 until sizePx) {
                for (y in 0 until sizePx) {
                    bmp.setPixel(x, y, if (matrix[x, y]) Color.parseColor("#0B1120") else Color.WHITE)
                }
            }
            bmp
        } catch (_: Throwable) {
            null
        }
    }

    fun formatUptime(seconds: Long): String {
        if (seconds <= 0) return "—"
        val days = seconds / 86400
        val hours = (seconds % 86400) / 3600
        val mins = (seconds % 3600) / 60
        return buildString {
            if (days > 0) append("${days}ي ")
            append("${hours}س ${mins}د")
        }.trim()
    }
}
