package com.example.network

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat

class HotspotController(private val context: Context) {

    sealed interface HotspotCallbackEvent {
        data class Started(val ssid: String, val password: String) : HotspotCallbackEvent
        data object Stopped : HotspotCallbackEvent
        data class Failed(val reasonArabic: String) : HotspotCallbackEvent
    }

    private var reservation: WifiManager.LocalOnlyHotspotReservation? = null

    fun hasRequiredPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.NEARBY_WIFI_DEVICES,
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ACCESS_FINE_LOCATION,
            ) == PackageManager.PERMISSION_GRANTED
        }
    }

    @SuppressLint("MissingPermission")
    fun start(onEvent: (HotspotCallbackEvent) -> Unit) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            onEvent(
                HotspotCallbackEvent.Failed(
                    "يتطلب تشغيل نقطة الاتصال التلقائية نظام أندرويد 8.0 أو أحدث. يمكنك تشغيل نقطة الاتصال من إعدادات الجهاز واستخدام الرابط أدناه.",
                ),
            )
            return
        }

        if (!hasRequiredPermission()) {
            onEvent(
                HotspotCallbackEvent.Failed(
                    "لم يتم منح إذن الوايفاي القريب المطلوب لتشغيل نقطة الاتصال.",
                ),
            )
            return
        }

        val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        if (wifiManager == null) {
            onEvent(
                HotspotCallbackEvent.Failed(
                    "خدمة الوايفاي غير متوفرة على هذا الجهاز. الموقع المحلي لا يزال متاحاً على الشبكة.",
                ),
            )
            return
        }

        stop()

        try {
            wifiManager.startLocalOnlyHotspot(
                object : WifiManager.LocalOnlyHotspotCallback() {
                    override fun onStarted(res: WifiManager.LocalOnlyHotspotReservation?) {
                        if (res == null) {
                            onEvent(
                                HotspotCallbackEvent.Failed(
                                    "تعذر استلام بيانات نقطة الاتصال من النظام.",
                                ),
                            )
                            return
                        }
                        reservation = res
                        val (ssid, password) = extractCredentials(res)
                        onEvent(HotspotCallbackEvent.Started(ssid = ssid, password = password))
                    }

                    override fun onStopped() {
                        reservation = null
                        onEvent(HotspotCallbackEvent.Stopped)
                    }

                    override fun onFailed(reason: Int) {
                        reservation = null
                        val message = when (reason) {
                            ERROR_NO_CHANNEL ->
                                "لا توجد قناة وايفاي متاحة لتشغيل نقطة الاتصال حالياً. تأكد من تفعيل الوايفاي أو استخدم نقطة اتصال النظام."
                            ERROR_INCOMPATIBLE_MODE ->
                                "يوجد اتصال أو نقطة اتصال أخرى نشطة تتعارض مع بدء نقطة اتصال جديدة. أغلق نقطة الاتصال الحالية أو استخدم الرابط على نفس الشبكة."
                            ERROR_TETHERING_DISALLOWED ->
                                "النظام أو سياسة الجهاز لا تسمح بتشغيل نقطة الاتصال البرمجية. يمكنك تفعيل نقطة الاتصال من الإعدادات."
                            else ->
                                "تعذر تشغيل نقطة الاتصال التلقائية على هذا الجهاز أو المحاكي. يمكنك استخدام الرابط أدناه عبر نفس شبكة الوايفاي."
                        }
                        onEvent(HotspotCallbackEvent.Failed(message))
                    }
                },
                Handler(Looper.getMainLooper()),
            )
        } catch (se: SecurityException) {
            onEvent(
                HotspotCallbackEvent.Failed(
                    "تم رفض إذن تشغيل نقطة الاتصال (${se.localizedMessage ?: "SecurityException"}).",
                ),
            )
        } catch (e: Exception) {
            onEvent(
                HotspotCallbackEvent.Failed(
                    "تعذر بدء نقطة الاتصال التلقائية على هذا الجهاز. الخادم المحلي لا يزال يعمل.",
                ),
            )
        }
    }

    fun stop() {
        runCatching {
            reservation?.close()
        }
        reservation = null
    }

    private fun extractCredentials(res: WifiManager.LocalOnlyHotspotReservation): Pair<String, String> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val softAp = res.softApConfiguration
            val rawSsid = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                softAp?.wifiSsid?.toString()
            } else {
                @Suppress("DEPRECATION")
                softAp?.ssid
            }
            val cleanSsid = rawSsid
                ?.removeSurrounding("\"")
                ?.takeIf { it.isNotBlank() }
                ?: "QuickShare-WiFi"
            val pass = softAp?.passphrase ?: ""
            cleanSsid to pass
        } else {
            @Suppress("DEPRECATION")
            val legacy = res.wifiConfiguration
            val cleanSsid = legacy?.SSID
                ?.removeSurrounding("\"")
                ?.takeIf { it.isNotBlank() }
                ?: "QuickShare-WiFi"
            val pass = legacy?.preSharedKey?.removeSurrounding("\"") ?: ""
            cleanSsid to pass
        }
    }
}
