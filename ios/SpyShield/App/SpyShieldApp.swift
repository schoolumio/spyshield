import SwiftUI
import SwiftData

@main
struct SpyShieldApp: App {
    private let container: ModelContainer
    @StateObject private var model: ProtectionModel
    @StateObject private var subs: SubscriptionManager
    let api: APIClient

    init() {
        let c = (try? IncidentStore.makeContainer()) ?? (try! IncidentStore.makeContainer(inMemory: true))
        container = c
        let base = URL(string: Bundle.main.object(forInfoDictionaryKey: "SpyShieldAPIBaseURL") as? String ?? "https://api.spyshield.example")!
        let api = APIClient(base: base)
        self.api = api
        _model = StateObject(wrappedValue: ProtectionModel(container: c))
        _subs = StateObject(wrappedValue: SubscriptionManager(api: api))
    }

    var body: some Scene {
        WindowGroup {
            RootView(api: api)
                .environmentObject(model).environmentObject(subs)
                .preferredColorScheme(.dark)
                .task { model.startMonitoring(); subs.start(); model.purgeExpired() }
                .onChange(of: subs.isPremium) { _, v in model.setPremium(v) }
        }
        .modelContainer(container)
    }
}
