package com.baris.screenshotvault.core.share

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable

/** An app on this device that takes images, as it calls and shows itself. */
class SendTarget(val packageName: String, val name: String, val icon: Drawable)

/** The apps people send pictures to someone with. Each has to be named in the manifest, or Android would not tell whether it is there. */
object Messengers {
    const val WHATSAPP = "com.whatsapp"
    private const val WHATSAPP_BUSINESS = "com.whatsapp.w4b"

    /** The most used first. */
    private val known = listOf(
        WHATSAPP, WHATSAPP_BUSINESS, "org.telegram.messenger", "org.telegram.messenger.web", "org.thoughtcrime.securesms", "com.turkcell.bip",
        "com.facebook.orca", "com.instagram.android", "com.google.android.apps.messaging", "com.samsung.android.messaging", "com.google.android.gm",
        "com.microsoft.office.outlook", "com.discord", "com.viber.voip", "jp.naver.line.android", "com.snapchat.android", "com.microsoft.teams", "com.Slack",
    )

    /** Apps that keep pictures somewhere else. They can always be handed images, also where this app cannot sign in itself. */
    private val clouds = listOf(
        "com.google.android.apps.photos", "com.google.android.apps.docs", "com.microsoft.skydrive", "com.dropbox.android", "mega.privacy.android.app",
        "com.box.android", "com.pcloud.pcloud", "ru.yandex.disk", "com.amazon.clouddrive.photos", "com.dubox.drive", "com.nextcloud.client", "com.degoo.android",
    )

    fun clouds(context: Context): List<SendTarget> = clouds.mapNotNull { of(context, it) }

    private fun prefs(context: Context) = context.getSharedPreferences("sending", Context.MODE_PRIVATE)

    /** Those that are installed and take images. The one last used comes first. */
    fun installed(context: Context): List<SendTarget> {
        val last = prefs(context).getString("last", null)
        return known.sortedByDescending { it == last }.mapNotNull { of(context, it) }
    }

    fun of(context: Context, packageName: String): SendTarget? {
        val packages = context.packageManager
        val takes = packages.queryIntentActivities(Intent(Intent.ACTION_SEND).setType("image/png").setPackage(packageName), PackageManager.MATCH_DEFAULT_ONLY)
        if (takes.isEmpty()) return null
        return try {
            val app = packages.getApplicationInfo(packageName, 0)
            SendTarget(packageName, packages.getApplicationLabel(app).toString(), packages.getApplicationIcon(app))
        } catch (_: PackageManager.NameNotFoundException) {
            null
        }
    }

    fun used(context: Context, packageName: String) = prefs(context).edit().putString("last", packageName).apply()
}
