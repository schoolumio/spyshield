import XCTest
import SpyShieldCore
@testable import SpyShield

final class AppLogicTests: XCTestCase {
    private func event(_ c: Classification, _ p: Phase = .raised, ctx: String? = nil) -> DetectionEvent {
        DetectionEvent(id: "1", timestampMillis: 1, source: .engine, osVersion: "iOS 17", appContext: ctx, classification: c, phase: p, confidence: .none, evidence: "e", recommendedAction: "a")
    }
    func testAlertPolicy() {
        XCTAssertTrue(AlertPolicy.shouldAlert(event(.confirmed), AppSettings()))
        XCTAssertTrue(AlertPolicy.shouldAlert(event(.suspicious), AppSettings()))
        XCTAssertFalse(AlertPolicy.shouldAlert(event(.confirmed, .resolved), AppSettings()))
        XCTAssertFalse(AlertPolicy.shouldAlert(event(.clear), AppSettings()))
        XCTAssertTrue(AlertPolicy.shouldAlert(event(.unknown, ctx: "Cellular call"), AppSettings()))
        XCTAssertFalse(AlertPolicy.shouldAlert(event(.unknown, ctx: nil), AppSettings()))
    }
    func testEmergencyModeDisablesOptionalFlowsAndDefaultsAreOff() {
        var s = AppSettings(analyticsConsent: true, assistantRemoteConsent: true, accountSyncConsent: true, emergencyMode: true)
        XCTAssertFalse(s.analyticsAllowed); XCTAssertFalse(s.remoteAssistantAllowed); XCTAssertFalse(s.syncAllowed)
        s.emergencyMode = false; XCTAssertTrue(s.analyticsAllowed)
        let d = AppSettings(); XCTAssertFalse(d.analyticsConsent); XCTAssertFalse(d.assistantRemoteConsent); XCTAssertFalse(d.accountSyncConsent)
    }
    func testRetention() {
        XCTAssertEqual(RetentionPolicy.cutoff(now: 400 * RetentionPolicy.day, premium: false), 370 * RetentionPolicy.day)
        XCTAssertGreaterThan(RetentionPolicy.limit(premium: true), RetentionPolicy.limit(premium: false))
    }
    func testSettingsRoundTrip() {
        let d = UserDefaults(suiteName: "spyshield.tests")!; d.removePersistentDomain(forName: "spyshield.tests")
        let store = SettingsStore(defaults: d); var s = AppSettings(); s.sensitivity = .high; store.save(s)
        XCTAssertEqual(store.load().sensitivity, .high); store.clear(); XCTAssertEqual(store.load(), AppSettings())
    }
    @MainActor func testIncidentRecordRoundTripAndEncryptedStoreConfig() throws {
        let c = try IncidentStore.makeContainer(inMemory: true); let ctx = ModelContext(c)
        let e = event(.suspicious); ctx.insert(IncidentRecord(e)); try ctx.save()
        XCTAssertEqual(try ctx.fetch(FetchDescriptor<IncidentRecord>()).first?.event, e)
        XCTAssertNoThrow(try IncidentStore.exportJSON(ctx))
    }
}
import SwiftData
