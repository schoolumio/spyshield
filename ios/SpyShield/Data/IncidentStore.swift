import Foundation
import SwiftData
import SpyShieldCore

enum IncidentKind: String, Codable { case detection = "DETECTION", userAction = "USER_ACTION" }

@Model
final class IncidentRecord {
    @Attribute(.unique) var id: String
    var timestamp: Int64
    var source: String
    var osVersion: String
    var appContext: String?
    var classification: String
    var phase: String
    var confidence: String
    var evidence: String
    var recommendedAction: String
    var indicators: String
    var kind: String

    init(_ e: DetectionEvent, kind: IncidentKind = .detection) {
        id = e.id; timestamp = e.timestampMillis; source = e.source.rawValue; osVersion = e.osVersion; appContext = e.appContext
        classification = e.classification.name; phase = e.phase.rawValue; confidence = e.confidence.rawValue
        evidence = e.evidence; recommendedAction = e.recommendedAction
        indicators = e.indicators.map(\.rawValue).joined(separator: ","); self.kind = kind.rawValue
    }

    var event: DetectionEvent {
        DetectionEvent(id: id, timestampMillis: timestamp, source: DetectionSource(rawValue: source) ?? .engine, osVersion: osVersion, appContext: appContext,
            classification: Classification.allCases.first { $0.name == classification } ?? .unknown, phase: Phase(rawValue: phase) ?? .raised,
            confidence: Confidence(rawValue: confidence) ?? .none, evidence: evidence, recommendedAction: recommendedAction,
            indicators: indicators.split(separator: ",").compactMap { IndicatorCategory(rawValue: String($0)) })
    }
}

/// Retention mirrors Android: Free keeps 30 days / 100 items, Premium 365 days / 5000 items.
enum RetentionPolicy {
    static let day: Int64 = 86_400_000
    static func cutoff(now: Int64, premium: Bool) -> Int64 { now - Int64(premium ? 365 : 30) * day }
    static func limit(premium: Bool) -> Int { premium ? 5_000 : 100 }
}

enum IncidentStore {
    /// The store lives in Application Support with `NSFileProtectionComplete`: encrypted by the Secure Enclave-backed
    /// Data Protection class and unreadable while the device is locked. It is excluded from iCloud/iTunes backups.
    static func makeContainer(inMemory: Bool = false) throws -> ModelContainer {
        let schema = Schema([IncidentRecord.self])
        if inMemory { return try ModelContainer(for: schema, configurations: ModelConfiguration(isStoredInMemoryOnly: true)) }
        let dir = try FileManager.default.url(for: .applicationSupportDirectory, in: .userDomainMask, appropriateFor: nil, create: true)
        var url = dir.appendingPathComponent("spyshield.store")
        let container = try ModelContainer(for: schema, configurations: ModelConfiguration(url: url))
        try? FileManager.default.setAttributes([.protectionKey: FileProtectionType.complete], ofItemAtPath: url.path)
        var values = URLResourceValues(); values.isExcludedFromBackup = true
        try? url.setResourceValues(values)
        return container
    }

    @MainActor static func purge(_ ctx: ModelContext, premium: Bool, now: Int64) {
        let cutoff = RetentionPolicy.cutoff(now: now, premium: premium)
        try? ctx.delete(model: IncidentRecord.self, where: #Predicate { $0.timestamp < cutoff })
        try? ctx.save()
    }

    @MainActor static func exportJSON(_ ctx: ModelContext) throws -> Data {
        let all = try ctx.fetch(FetchDescriptor<IncidentRecord>(sortBy: [SortDescriptor(\.timestamp)]))
        let enc = JSONEncoder(); enc.outputFormatting = [.prettyPrinted, .sortedKeys]
        return try enc.encode(all.map(\.event))
    }
}
