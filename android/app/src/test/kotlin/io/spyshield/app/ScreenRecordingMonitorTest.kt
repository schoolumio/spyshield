package io.spyshield.app

import io.spyshield.app.monitor.ScreenRecordingMonitor
import io.spyshield.detection.MonitorId
import io.spyshield.detection.MonitorStatus
import io.spyshield.detection.Signal
import org.junit.Assert.*
import org.junit.Test

/** Behaviour on unsupported OS versions (Android 10-14): graceful, honest, no registration attempted. */
class ScreenRecordingMonitorTest {
    @Test fun unsupported_versions_report_UNSUPPORTED_OS_and_never_register() {
        for (sdk in listOf(29, 30, 31, 32, 33, 34)) {
            val sink = RecordingSink()
            val m = ScreenRecordingMonitor(sink, { 1L }, sdkInt = sdk, executor = { it.run() })
            assertFalse(m.isSupported())
            m.start(activity = org.mockito.Mockito.mock(android.app.Activity::class.java))
            val c = sink.signals.single() as Signal.Coverage
            assertEquals(MonitorId.SCREEN_RECORDING, c.monitor); assertEquals(MonitorStatus.UNSUPPORTED_OS, c.status)
        }
    }
    @Test fun api35_is_supported() = assertTrue(ScreenRecordingMonitor(RecordingSink(), { 1L }, 35, { it.run() }).isSupported())
    @Test fun stop_without_start_is_a_no_op() {
        val sink = RecordingSink()
        ScreenRecordingMonitor(sink, { 1L }, 35, { it.run() }).stop()
        assertTrue(sink.signals.isEmpty())
    }
}
