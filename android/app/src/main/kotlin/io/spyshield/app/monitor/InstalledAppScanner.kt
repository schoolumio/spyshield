package io.spyshield.app.monitor

import android.content.pm.PackageManager
import io.spyshield.detection.DetectionSource
import io.spyshield.detection.IndicatorCategory
import io.spyshield.detection.Signal

data class ScanResult(val whatsappInstalled: Set<String>, val riskApps: List<CatalogApp>)

/** Looks up ONLY the packages in [AppCatalog] (declared via <queries>); never enumerates the device. */
class InstalledAppScanner(private val pm: PackageManager, private val clock: () -> Long) {
    fun scan(): ScanResult {
        val installed = AppCatalog.apps.filter { isInstalled(it.packageName) }
        return ScanResult(
            whatsappInstalled = installed.filter { it.role == AppRole.MESSENGER }.map { it.packageName }.toSet(),
            riskApps = installed.filter { it.role.indicator != null },
        )
    }

    /** One Indicator per category, listing app labels in the human-readable detail. */
    fun toSignals(result: ScanResult): List<Signal.Indicator> {
        val now = clock()
        return IndicatorCategory.values()
            .filter { it == IndicatorCategory.RECORDING_TOOL_INSTALLED || it == IndicatorCategory.REMOTE_ACCESS_TOOL_INSTALLED }
            .map { cat ->
                val apps = result.riskApps.filter { it.role.indicator == cat }
                Signal.Indicator(
                    now, cat, apps.isNotEmpty(), DetectionSource.INSTALLED_APP_SCAN,
                    if (apps.isEmpty()) "none" else "Installed: " + apps.joinToString { it.label } +
                        ". Presence alone is not evidence of recording.",
                )
            }
    }

    private fun isInstalled(pkg: String) = try {
        pm.getPackageInfo(pkg, 0); true
    } catch (_: PackageManager.NameNotFoundException) { false }
}
