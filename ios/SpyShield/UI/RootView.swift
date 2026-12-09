import SwiftUI
import SwiftData
import UIKit
import SpyShieldCore

enum Route: Hashable {
    case permissions, live, calls, whatsapp, history, privacy, notifications, subscription, help, about
    case alert(String), detail(String)
}

struct RootView: View {
    let api: APIClient
    @EnvironmentObject var model: ProtectionModel
    @State private var path: [Route] = []
    @State private var showSplash = true

    var body: some View {
        ZStack {
            if showSplash { Splash().transition(.opacity) }
            else if !model.settings.onboardingDone { Onboarding { path.append(.permissions); model.settings.onboardingDone = true } }
            else {
                NavigationStack(path: $path) {
                    DashboardView(path: $path)
                        .navigationDestination(for: Route.self) { destination(for: $0) }
                }
            }
            // Protect sensitive content while iOS reports that this scene is being recorded or mirrored, and in Emergency Mode.
            if (model.isCaptured && model.settings.obscureWhenCaptured) || model.settings.emergencyMode {
                CaptureShield(emergency: model.settings.emergencyMode)
            }
            CaptureProbe { model.sceneCaptureChanged($0) }.frame(width: 0, height: 0)
        }
        .task { try? await Task.sleep(for: .milliseconds(900)); withAnimation { showSplash = false } }
        .onReceive(NotificationCenter.default.publisher(for: UIApplication.userDidTakeScreenshotNotification)) { _ in }
    }

    @ViewBuilder private func destination(for r: Route) -> some View {
        switch r {
        case .permissions: PermissionsView()
        case .live: LiveProtectionView()
        case .calls: CallsView()
        case .whatsapp: WhatsAppView()
        case .history: HistoryView(path: $path)
        case .privacy: PrivacySettingsView(api: api)
        case .notifications: NotificationSettingsView()
        case .subscription: SubscriptionView()
        case .help: HelpView()
        case .about: AboutView()
        case .alert(let id): ThreatAlertView(id: id, path: $path)
        case .detail(let id): IncidentDetailView(id: id, api: api)
        }
    }
}

struct Splash: View {
    var body: some View {
        ZStack {
            SpyColors.background.ignoresSafeArea()
            VStack(spacing: 12) {
                Image(systemName: "shield.lefthalf.filled").font(.system(size: 88)).foregroundStyle(SpyColors.electric).accessibilityLabel("SpyShield AI logo")
                Text("SpyShield AI").font(.largeTitle.bold()).foregroundStyle(SpyColors.text)
                Text("Know when your privacy may be at risk.").foregroundStyle(SpyColors.muted).multilineTextAlignment(.center)
            }.padding()
        }
    }
}

struct CaptureShield: View {
    let emergency: Bool
    var body: some View {
        ZStack {
            Rectangle().fill(.ultraThickMaterial).ignoresSafeArea()
            VStack(spacing: 12) {
                Image(systemName: "eye.slash.fill").font(.largeTitle)
                Text(emergency ? "Emergency Privacy Mode" : "Screen capture detected").font(.title2.bold())
                Text(emergency ? "Sensitive content is hidden. This cannot stop external recording." : "iOS reports that this screen is being recorded or mirrored. Content is hidden until it stops.")
                    .multilineTextAlignment(.center)
            }.padding().foregroundStyle(SpyColors.text)
        }.accessibilityElement(children: .combine)
    }
}

struct Onboarding: View {
    let done: () -> Void
    @State private var page = 0
    private let pages = [
        ("Honest privacy visibility", "SpyShield shows the privacy signals iOS lets an app see \u{2014} and tells you clearly when something cannot be seen."),
        ("What it can detect", "iOS tells SpyShield when its own screen is recorded, AirPlayed or mirrored, and when a screenshot is taken. It can also see that a call is in progress."),
        ("What it cannot do", "No app can detect whether someone else is recording a call on their device. On iOS, SpyShield cannot see WhatsApp calls specifically, list your apps, or control other apps. It never records audio, reads messages or uploads call information."),
    ]
    var body: some View {
        VStack(spacing: 16) {
            TabView(selection: $page) {
                ForEach(pages.indices, id: \.self) { i in
                    SpyCard { Text(pages[i].0).font(.title.bold()).foregroundStyle(SpyColors.text); Body(pages[i].1, muted: true) }.padding().tag(i)
                }
            }.tabViewStyle(.page)
            PrimaryButton(title: page < pages.count - 1 ? "Next" : "Continue") { if page < pages.count - 1 { withAnimation { page += 1 } } else { done() } }
            SecondaryButton(title: "Skip", action: done)
        }.padding().background(SpyColors.background.ignoresSafeArea())
    }
}
