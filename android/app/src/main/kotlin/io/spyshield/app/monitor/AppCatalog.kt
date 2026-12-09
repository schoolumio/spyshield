package io.spyshield.app.monitor

import io.spyshield.detection.IndicatorCategory

enum class AppRole(val indicator: IndicatorCategory?, val title: String) {
    SCREEN_RECORDER(IndicatorCategory.RECORDING_TOOL_INSTALLED, "Screen recorder"),
    CALL_RECORDER(IndicatorCategory.RECORDING_TOOL_INSTALLED, "Recording utility"),
    REMOTE_ACCESS(IndicatorCategory.REMOTE_ACCESS_TOOL_INSTALLED, "Remote access / screen sharing"),
    MESSENGER(null, "Messenger"),
}

data class CatalogApp(val packageName: String, val label: String, val role: AppRole)

/**
 * Explicit, auditable list of packages SpyShield may look for. Every entry here MUST appear in the
 * manifest <queries> block (enforced by ManifestQueriesTest). Presence of one of these apps is a
 * risk indicator, never proof that anyone is recording; most are legitimate tools.
 */
object AppCatalog {
    const val WHATSAPP = "com.whatsapp"
    const val WHATSAPP_BUSINESS = "com.whatsapp.w4b"
    val whatsappPackages = setOf(WHATSAPP, WHATSAPP_BUSINESS)

    val apps = listOf(
        CatalogApp(WHATSAPP, "WhatsApp", AppRole.MESSENGER),
        CatalogApp(WHATSAPP_BUSINESS, "WhatsApp Business", AppRole.MESSENGER),
        CatalogApp("com.hecorat.screenrecorder.free", "AZ Screen Recorder", AppRole.SCREEN_RECORDER),
        CatalogApp("com.kimcy929.screenrecorder", "Screen Recorder (kimcy929)", AppRole.SCREEN_RECORDER),
        CatalogApp("com.rsupport.mvagent", "Mobizen", AppRole.SCREEN_RECORDER),
        CatalogApp("com.duapps.recorder", "DU Recorder", AppRole.SCREEN_RECORDER),
        CatalogApp("com.nll.acr", "ACR Call Recorder", AppRole.CALL_RECORDER),
        CatalogApp("com.appstar.callrecorder", "Call Recorder", AppRole.CALL_RECORDER),
        CatalogApp("com.teamviewer.quicksupport.market", "TeamViewer QuickSupport", AppRole.REMOTE_ACCESS),
        CatalogApp("com.teamviewer.teamviewer.market.mobile", "TeamViewer", AppRole.REMOTE_ACCESS),
        CatalogApp("com.anydesk.anydeskandroid", "AnyDesk", AppRole.REMOTE_ACCESS),
        CatalogApp("com.carriez.flutter_hbb", "RustDesk", AppRole.REMOTE_ACCESS),
        CatalogApp("com.microsoft.rdc.androidx", "Remote Desktop", AppRole.REMOTE_ACCESS),
        CatalogApp("com.google.chromeremotedesktop", "Chrome Remote Desktop", AppRole.REMOTE_ACCESS),
        CatalogApp("com.splashtop.remote.pad", "Splashtop", AppRole.REMOTE_ACCESS),
    )

    private val byPackage = apps.associateBy { it.packageName }
    fun find(pkg: String?) = pkg?.let(byPackage::get)
    val riskApps get() = apps.filter { it.role.indicator != null }
}
