package com.tripmap.app.navigation

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.widget.Toast
import com.tripmap.app.model.LatLngPoint
import com.tripmap.app.model.TransportMode
import java.net.URLEncoder
import java.security.MessageDigest

object AmapNavigationLauncher {

    private const val AMAP_PACKAGE = "com.autonavi.minimap"

    fun launchRoute(
        context: Context,
        fromPoint: LatLngPoint,
        fromName: String,
        toPoint: LatLngPoint,
        toName: String,
        mode: TransportMode
    ) {
        val encFrom = URLEncoder.encode(fromName, "UTF-8")
        val encTo = URLEncoder.encode(toName, "UTF-8")
        val schemeUri = "amapuri://route/plan/?sourceApplication=TripMap" +
            "&slat=${fromPoint.lat}&slon=${fromPoint.lng}&sname=$encFrom" +
            "&dlat=${toPoint.lat}&dlon=${toPoint.lng}&dname=$encTo" +
            "&dev=0&t=${mode.amapSchemeType}"

        val amapIntent = Intent(Intent.ACTION_VIEW, Uri.parse(schemeUri)).apply {
            setPackage(AMAP_PACKAGE)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        val launchedNative = runCatching {
            if (isPackageInstalled(context, AMAP_PACKAGE)) {
                context.startActivity(amapIntent)
                true
            } else {
                false
            }
        }.getOrDefault(false)

        if (!launchedNative) {
            val webUri = "https://uri.amap.com/navigation?" +
                "from=${fromPoint.lng},${fromPoint.lat},$encFrom" +
                "&to=${toPoint.lng},${toPoint.lat},$encTo" +
                "&mode=${mode.amapWebMode}&policy=1&src=TripMap&coordinate=gaode&callnative=1"
            runCatching {
                val webIntent = Intent(Intent.ACTION_VIEW, Uri.parse(webUri)).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(webIntent)
            }.onFailure {
                Toast.makeText(context, "未检测到高德地图 App 或浏览器", Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun isAmapInstalled(context: Context): Boolean = isPackageInstalled(context, AMAP_PACKAGE)

    fun getAppSigningSha1(context: Context): String {
        return runCatching {
            val pm = context.packageManager
            val signatures = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val info = pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
                val signingInfo = info.signingInfo ?: return "未读取到签名"
                if (signingInfo.hasMultipleSigners()) signingInfo.apkContentsSigners else signingInfo.signingCertificateHistory
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES).signatures
            }
            val certBytes = signatures?.firstOrNull()?.toByteArray() ?: return "未读取到签名"
            val digest = MessageDigest.getInstance("SHA-1").digest(certBytes)
            digest.joinToString(":") { "%02X".format(it) }
        }.getOrDefault("读取失败")
    }

    private fun isPackageInstalled(context: Context, packageName: String): Boolean {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(packageName, 0)
            }
            true
        }.getOrDefault(false)
    }
}
