import SwiftUI
import SwiftData
import UIKit
import SpyShieldCore

private func fmt(_ ms: Int64) -> String { Date(timeIntervalSince1970: Double(ms) / 1000).formatted(date: .abbreviated, time: .shortened) }

enum LegalLinks {
    /// Replace with production URLs before release (see docs/PRODUCTION_READINESS.md).
    static let privacy = URL(string: "https://spyshield.example/privacy")!
    static let terms = URL(string: "https://spyshield.example/terms")!
    static let support = "support@spyshield.example"
}

struct DashboardView: View {
    @Binding var path: [Route]
    @EnvironmentObject var model: ProtectionModel
    @Query(sort: \IncidentRecord.timestamp, order: .reverse) private var incidents: [IncidentRecord]
    var body: some View {
        let a = model.assessment
        ScreenScaffold(title: "SpyShield AI") {
            SpyCard(accent: a.threatLevel.color) {
                StatusPill(text: "\(a.threatLevel.word) \u{2014} \(a.classification.title)", color: a.threatLevel.color, symbol: a.threatLevel.symbol)
                Text(model.settings.emergencyMode ? "Emergency Privacy Mode is on" : a.headline).font(.title2.bold()).foregroundStyle(SpyColors.text)
                Body(a.meaning, muted: true)
                if a.isCallActive { Body(a.calls.map(\.label).joined(separator: "\n")) }
            }.accessibilityElement(children: .combine)
            SectionTitle("Status")
            SpyCard {
                row("Screen capture (SpyShield only)", a.screenCaptureActive ? "Capture confirmed by iOS" : "Monitoring, none reported", a.screenCaptureActive ? .red : .green)
                row("Call monitoring", a.isCallActive ? "Call in progress" : "Watching for calls", .green)
                Body("iOS does not expose microphone or camera use by other apps; the system orange/green dot is the only indicator.", muted: true)
            }
            SectionTitle("Recent security events")
            if incidents.isEmpty { SpyCard { Body("No events recorded yet. Only events SpyShield actually observed appear here.", muted: true) } }
            ForEach(incidents.prefix(3)) { i in
                Button { path.append(.detail(i.id)) } label: { IncidentRow(i) }.buttonStyle(.plain)
            }
            SecondaryButton(title: "View incident history") { path.append(.history) }
            SectionTitle("Recommendations")
            SpyCard {
                if a.classification == .confirmed { Body("\u{2022} Stop viewing sensitive information and check Control Centre for a screen recording or mirroring.") }
                if a.isCallActive { Body("\u{2022} Treat this call as unverified: no app can see whether anyone is recording it.") }
                if a.classification == .clear { Body("\u{2022} No action needed. Remember that no app can rule out recording by someone else.") }
            }
            PrimaryButton(title: "Live protection & quick actions") { path.append(.live) }
            HStack { SecondaryButton(title: "WhatsApp") { path.append(.whatsapp) }; SecondaryButton(title: "Phone calls") { path.append(.calls) } }
            SectionTitle("What the colours mean")
            SpyCard {
                legend(.green, "No supported recording indicators detected. This does not mean recording is impossible.")
                legend(.yellow, "Suspicious activity, or SpyShield cannot verify the situation (for example during any call). Recording is not confirmed.")
                legend(.red, "iOS explicitly reported that SpyShield's own screen is being captured or recorded.")
            }
            HStack { SecondaryButton(title: "Settings") { path.append(.privacy) }; SecondaryButton(title: "Subscription") { path.append(.subscription) } }
            HStack { SecondaryButton(title: "Help") { path.append(.help) }; SecondaryButton(title: "About") { path.append(.about) } }
        }
    }
    private func row(_ l: String, _ v: String, _ c: ThreatLevel) -> some View {
        HStack { Image(systemName: c.symbol).foregroundStyle(c.color); VStack(alignment: .leading) { Text(l).foregroundStyle(SpyColors.text); Text(v).font(.callout).foregroundStyle(SpyColors.muted) } }
            .accessibilityElement(children: .combine).accessibilityLabel("\(l): \(v), \(c.word)")
    }
    private func legend(_ l: ThreatLevel, _ t: String) -> some View { Label { Body("\(l.word): \(t)") } icon: { Image(systemName: l.symbol).foregroundStyle(l.color) } }
}

struct IncidentRow: View {
    let i: IncidentRecord
    init(_ i: IncidentRecord) { self.i = i }
    var body: some View {
        let e = i.event; let action = i.kind == "USER_ACTION"
        SpyCard(accent: action ? nil : e.classification.color) {
            StatusPill(text: action ? "Your action" : e.classification.title + (e.phase == .resolved ? " (ended)" : ""), color: action ? SpyColors.electric : e.classification.color, symbol: e.classification.symbol)
            Body(String(e.evidence.prefix(160)))
            Body(fmt(e.timestampMillis), muted: true)
        }
    }
}

struct LiveProtectionView: View {
    @EnvironmentObject var model: ProtectionModel
    var body: some View {
        let a = model.assessment
        ScreenScaffold(title: "Live protection") {
            SpyCard(accent: a.threatLevel.color) { StatusPill(text: a.classification.title, color: a.threatLevel.color, symbol: a.threatLevel.symbol); Body(a.headline); Body(a.meaning, muted: true) }
            SectionTitle("What iOS lets SpyShield see")
            SpyCard { ForEach(IOSCapabilities.features(osMajor: ProcessInfo.processInfo.operatingSystemVersion.majorVersion), id: \.name) { f in
                VStack(alignment: .leading, spacing: 2) { HStack { Text(f.name).foregroundStyle(SpyColors.text); Spacer(); Text(f.support.rawValue.capitalized).foregroundStyle(f.support == .supported ? SpyColors.green : SpyColors.yellow) }; Body(f.note, muted: true) }
            } }
            SectionTitle("Quick actions")
            SpyCard {
                Body("Muting and camera control: iOS does not let apps mute your microphone or disable your camera. Use the controls inside your call, or Control Centre.", muted: true)
                SecondaryButton(title: "Open Settings \u{203A} Privacy") { if let u = URL(string: UIApplication.openSettingsURLString) { UIApplication.shared.open(u) } }
                SecondaryButton(title: "Open WhatsApp") { if let u = URL(string: "whatsapp://") { UIApplication.shared.open(u) } }
                // You choose the app and press send; SpyShield never contacts anyone itself.
                ShareLink(item: "Privacy heads-up: my privacy app flagged that this call may be at risk of being recorded (it cannot be sure). Please be careful what you share, and consider ending the call and continuing another way.") {
                    Text("Warn the other person").frame(maxWidth: .infinity).padding().background(SpyColors.surface).clipShape(RoundedRectangle(cornerRadius: 12))
                }
                Body("Opening WhatsApp lets you manage your call yourself. SpyShield cannot control it.", muted: true)
            }
            SectionTitle("Emergency privacy mode")
            SpyCard(accent: model.settings.emergencyMode ? SpyColors.red : nil) {
                Toggle("Emergency Privacy Mode", isOn: Binding(get: { model.settings.emergencyMode }, set: { model.setEmergencyMode($0) })).tint(SpyColors.electric)
                Body("Hides sensitive data, turns optional data sharing off and records a local event. It cannot stop external recording \u{2014} consider ending the call.", muted: true)
            }
        }
    }
}

struct WhatsAppView: View {
    var body: some View {
        ScreenScaffold(title: "WhatsApp") {
            LimitationNote(text: "iOS does not let SpyShield see which app a call belongs to, read notifications, or list your apps. WhatsApp calls that use CallKit appear as \"Communication activity detected \u{2014} call type unknown.\"")
            LimitationNote(text: "SpyShield cannot tell whether the other person is recording a WhatsApp call, cannot touch WhatsApp's encryption or data, and cannot mute, hide your camera in, or end a WhatsApp call.")
            SecondaryButton(title: "Open WhatsApp") { if let u = URL(string: "whatsapp://") { UIApplication.shared.open(u) } }
        }
    }
}

struct CallsView: View {
    @EnvironmentObject var model: ProtectionModel
    var body: some View {
        ScreenScaffold(title: "Phone call protection") {
            SpyCard(accent: model.assessment.threatLevel.color) {
                Body("Call state: " + (model.assessment.isCallActive ? "call in progress" : "no call detected"))
                Body("Privacy status: " + model.assessment.headline)
                Body("Call content, phone numbers and contacts are never read. No microphone permission is requested.", muted: true)
            }
            LimitationNote(text: "Mobile networks do not let apps see whether the other side is recording, so an active call is always shown as \"cannot be verified\". iOS does not allow apps to end calls.")
        }
    }
}

struct ThreatAlertView: View {
    let id: String
    @Binding var path: [Route]
    @EnvironmentObject var model: ProtectionModel
    @Query private var found: [IncidentRecord]
    init(id: String, path: Binding<[Route]>) { self.id = id; _path = path; _found = Query(filter: #Predicate { $0.id == id }) }
    var body: some View {
        let e = found.first?.event
        let cls = e?.classification ?? model.assessment.classification
        ScreenScaffold(title: "Privacy alert") {
            SpyCard(accent: cls.color) { StatusPill(text: cls.title, color: cls.color, symbol: cls.symbol); Body(e?.evidence ?? model.assessment.meaning) }
            if cls == .suspicious || cls == .unknown { Body("This is not confirmation that anyone is recording.", muted: true) }
            if let r = e?.recommendedAction { Body("Recommended: \(r)") }
            PrimaryButton(title: "Turn on Emergency Privacy Mode", danger: cls == .confirmed) { model.setEmergencyMode(true) }
            SecondaryButton(title: "See evidence") { path.append(.detail(id)) }
            SecondaryButton(title: "Dismiss") { if !path.isEmpty { path.removeLast() } }
        }
    }
}

struct HistoryView: View {
    @Binding var path: [Route]
    @EnvironmentObject var model: ProtectionModel
    @Query(sort: \IncidentRecord.timestamp, order: .reverse) private var all: [IncidentRecord]
    @State private var filter = 0
    private let names = ["All", "Confirmed", "Suspicious", "Unknown", "My actions"]
    var body: some View {
        let shown = Array(all.filter { i in
            switch filter { case 1: return i.classification == "CONFIRMED" && i.kind == "DETECTION"; case 2: return i.classification == "SUSPICIOUS" && i.kind == "DETECTION"
            case 3: return i.classification == "UNKNOWN" && i.kind == "DETECTION"; case 4: return i.kind == "USER_ACTION"; default: return true } }
            .prefix(RetentionPolicy.limit(premium: model.premium)))
        ScreenScaffold(title: "Incident history") {
            Picker("Filter", selection: $filter) { ForEach(names.indices, id: \.self) { Text(names[$0]).tag($0) } }.pickerStyle(.menu)
            if shown.isEmpty { SpyCard { Body("Nothing to show. Only events SpyShield genuinely observed are listed \u{2014} there is no sample data.", muted: true) } }
            ForEach(shown) { i in Button { path.append(.detail(i.id)) } label: { IncidentRow(i) }.buttonStyle(.plain) }
            Body(model.premium ? "Premium keeps up to 365 days of history on this device." : "Free keeps 30 days / 100 events. Premium extends this.", muted: true)
            if !model.premium { SecondaryButton(title: "See Premium") { path.append(.subscription) } }
        }
    }
}

struct IncidentDetailView: View {
    let id: String
    let api: APIClient
    @EnvironmentObject var model: ProtectionModel
    @Query private var found: [IncidentRecord]
    @State private var question = ""
    @State private var answer: String?
    init(id: String, api: APIClient) { self.id = id; self.api = api; _found = Query(filter: #Predicate { $0.id == id }) }
    var body: some View {
        ScreenScaffold(title: "Incident report") {
            if let rec = found.first {
                let e = rec.event, x = EventExplainer.explain(e)
                SpyCard(accent: e.classification.color) {
                    StatusPill(text: e.classification.title, color: e.classification.color, symbol: e.classification.symbol)
                    kv("Event ID", String(e.id.prefix(8))); kv("Time", fmt(e.timestampMillis)); kv("State", e.phase == .raised ? "Raised" : "Ended")
                    kv("Source", e.source.displayName); kv("OS version", e.osVersion.isEmpty ? "n/a" : e.osVersion); kv("App context", e.appContext ?? "Not known"); kv("Confidence", e.confidence.rawValue.capitalized)
                }
                SectionTitle("Evidence"); SpyCard { Body(e.evidence); ForEach(e.indicators, id: \.self) { Body("\u{2022} \($0.label)", muted: true) } }
                SectionTitle("Recommended action"); SpyCard { Body(e.recommendedAction) }
                SectionTitle("What this means"); SpyCard { Body(x.whatItMeans); Body("What it does NOT mean: " + x.whatItDoesNotMean, muted: true); ForEach(x.nextSteps, id: \.self) { Body("\u{2022} \($0)") } }
                SectionTitle("Ask the security assistant (optional)")
                LimitationNote(text: "The assistant only explains the evidence above. It cannot detect recording, identify devices, or change this classification.")
                TextField("e.g. What should I do if I suspect recording?", text: $question).textFieldStyle(.roundedBorder)
                PrimaryButton(title: "Explain") { answer = x.summary + "\n\n" + x.whatItMeans + "\n\nWhat this does NOT mean: " + x.whatItDoesNotMean + "\n\n" + x.nextSteps.map { "\u{2022} \($0)" }.joined(separator: "\n") }
                if let answer { SpyCard { Body(answer); Body("Explained on this device from the recorded evidence.", muted: true) } }
            } else { Body("This event is no longer stored.") }
        }
    }
    private func kv(_ k: String, _ v: String) -> some View { HStack { Text(k).foregroundStyle(SpyColors.muted); Spacer(); Text(v).foregroundStyle(SpyColors.text) }.font(.callout).accessibilityElement(children: .combine) }
}

struct PermissionsView: View {
    @EnvironmentObject var model: ProtectionModel
    @State private var granted = false
    var body: some View {
        ScreenScaffold(title: "Permissions") {
            Body("SpyShield needs very little on iOS. Every permission is optional and explained.", muted: true)
            SpyCard {
                Text("Notifications").font(.headline).foregroundStyle(SpyColors.text)
                Body("Needed to show alerts when a privacy indicator changes.", muted: true)
                if granted { StatusPill(text: "Granted", color: SpyColors.green, symbol: "checkmark.circle.fill") }
                else { SecondaryButton(title: "Allow notifications") { Task { granted = await Notifier().requestAuthorization() } } }
            }
            SpyCard { Text("Not requested").font(.headline).foregroundStyle(SpyColors.text)
                Body("SpyShield never asks for microphone, camera, contacts, location, photos or call-log access, and does not use accessibility-style surveillance.", muted: true) }
        }
    }
}

struct PrivacySettingsView: View {
    let api: APIClient
    @EnvironmentObject var model: ProtectionModel
    @State private var email = ""; @State private var password = ""; @State private var info: String?; @State private var signedIn = false
    var body: some View {
        ScreenScaffold(title: "Privacy settings") {
            SectionTitle("On this device")
            Toggle("Hide content while screen is captured", isOn: $model.settings.obscureWhenCaptured).tint(SpyColors.electric)
            Toggle("Emergency Privacy Mode", isOn: Binding(get: { model.settings.emergencyMode }, set: { model.setEmergencyMode($0) })).tint(SpyColors.electric)
            SectionTitle("Optional data sharing (all off by default)")
            Toggle("Privacy-preserving analytics", isOn: $model.settings.analyticsConsent).tint(SpyColors.electric)
            Toggle("Multi-device sync (Premium)", isOn: $model.settings.accountSyncConsent).tint(SpyColors.electric)
            Toggle("Online security assistant", isOn: $model.settings.assistantRemoteConsent).tint(SpyColors.electric)
            if model.settings.emergencyMode { Body("Emergency Privacy Mode is on, so optional data sharing is paused.", muted: true) }
            SectionTitle("Account")
            if signedIn {
                SecondaryButton(title: "Sign out") { Task { await api.signOut(); signedIn = false } }
                SecondaryButton(title: "Delete account and server data") { Task { info = await api.deleteAccount() ? "Account deleted." : "Could not delete the account. Check your connection."; signedIn = await api.isSignedIn } }
            } else {
                Body("An account is optional and only needed for Premium sync.", muted: true)
                TextField("Email", text: $email).textInputAutocapitalization(.never).keyboardType(.emailAddress).textContentType(.username).textFieldStyle(.roundedBorder)
                SecureField("Password (12+ characters)", text: $password).textContentType(.password).textFieldStyle(.roundedBorder)
                HStack {
                    PrimaryButton(title: "Sign in") { Task { await auth(false) } }
                    SecondaryButton(title: "Create account") { Task { await auth(true) } }
                }
            }
            if let info { Body(info) }
            SectionTitle("Your data")
            if let d = model.exportJSON() { ShareLink(item: String(decoding: d, as: UTF8.self), subject: Text("SpyShield export")) { Text("Export local incident data").frame(maxWidth: .infinity, minHeight: 48) }.buttonStyle(.bordered) }
            SecondaryButton(title: "Delete local incident history") { model.deleteAllLocalData(); info = "All local incident history was deleted." }
            Body("Stored on this device with iOS Data Protection (encrypted while locked), excluded from backups.", muted: true)
        }
        .task { signedIn = await api.isSignedIn }
        .onChange(of: model.settings.analyticsConsent) { _, _ in stamp() }
        .onChange(of: model.settings.accountSyncConsent) { _, _ in stamp() }
        .onChange(of: model.settings.assistantRemoteConsent) { _, _ in stamp() }
    }
    private func stamp() {
        model.settings.consentRecordedAt = Date()
        let s = model.settings
        Task { if await api.isSignedIn { await api.putConsents(analytics: s.analyticsConsent, sync: s.accountSyncConsent, assistant: s.assistantRemoteConsent) } }
    }
    private func auth(_ register: Bool) async {
        switch await api.signIn(register: register, email: email.trimmingCharacters(in: .whitespaces), password: password) {
        case .ok: info = nil; signedIn = true; password = ""
        case .offline: info = "You appear to be offline. On-device protection is unaffected."
        case .failure(let c, _): info = "Could not sign in (\(c))."
        }
    }
}

struct NotificationSettingsView: View {
    @EnvironmentObject var model: ProtectionModel
    var body: some View {
        ScreenScaffold(title: "Notification settings") {
            SectionTitle("Alert sensitivity")
            Picker("Sensitivity", selection: $model.settings.sensitivity) { ForEach(Sensitivity.allCases, id: \.self) { Text($0.rawValue.capitalized).tag($0) } }.pickerStyle(.segmented)
            Body({ switch model.settings.sensitivity {
                case .low: return "Fewer alerts: three different indicators must appear together during a call."
                case .medium: return "Balanced: two different indicators must appear together during a call."
                case .high: return "More alerts: a single indicator during a call raises a Suspicious alert. Expect more false positives." } }(), muted: true)
            Body("Confirmed screen-capture alerts are always sent regardless of sensitivity.", muted: true)
            Toggle("Sound", isOn: $model.settings.sound).tint(SpyColors.electric)
            Toggle("Alert when a call cannot be verified", isOn: $model.settings.alertOnUnknownInCall).tint(SpyColors.electric)
            SecondaryButton(title: "Open system notification settings") { if let u = URL(string: UIApplication.openNotificationSettingsURLString) { UIApplication.shared.open(u) } }
        }
    }
}

struct SubscriptionView: View {
    @EnvironmentObject var subs: SubscriptionManager
    var body: some View {
        ScreenScaffold(title: "Subscription") {
            SpyCard { SectionTitle("Free"); ForEach(["Basic privacy dashboard", "Supported screen-capture alerts", "Basic incident history (30 days)", "Essential privacy recommendations"], id: \.self) { Body("\u{2022} \($0)") } }
            SpyCard { SectionTitle("Premium"); ForEach(["Extended incident history (365 days)", "Advanced supported threat indicators", "Custom notifications", "Detailed security reports", "Multi-device account sync", "Premium privacy education"], id: \.self) { Body("\u{2022} \($0)") } }
            LimitationNote(text: "Premium never unlocks detection that the operating system does not allow. Core safety alerts are always free.")
            if subs.isPremium { Body("Premium is active. Manage it in Settings \u{203A} Apple ID \u{203A} Subscriptions.") }
            ForEach(subs.products, id: \.id) { p in
                SpyCard { Body(p.displayName); Body(p.displayPrice, muted: true); PrimaryButton(title: "Subscribe") { Task { await subs.buy(p) } } }
            }
            if subs.products.isEmpty { Body("No plans are available in this region or build yet.", muted: true) }
            if let m = subs.message { Body(m) }
            SecondaryButton(title: "Restore purchases") { Task { await subs.restore() } }
            Body("Prices are set in App Store Connect and shown in your currency.", muted: true)
        }
    }
}

struct HelpView: View {
    var body: some View {
        ScreenScaffold(title: "Help & support") {
            ForEach(faq, id: \.0) { q, a in SpyCard { Body(q); Body(a, muted: true) } }
            Link("Email support", destination: URL(string: "mailto:\(LegalLinks.support)")!).frame(maxWidth: .infinity, minHeight: 48)
        }
    }
    private let faq = [
        ("Can SpyShield tell if someone is recording my call?", "No. Phones do not let apps see recording on the other person's device. SpyShield shows only signals iOS allows and labels everything else \"cannot be verified\"."),
        ("What does a Red status mean?", "iOS reported that SpyShield's own screen is being recorded, AirPlayed, mirrored or screenshotted. It says nothing about other apps."),
        ("Why is my status Yellow during a call?", "Because no app can verify the privacy of a call. It is not an accusation."),
        ("What should I do if I suspect recording?", "Stop discussing sensitive information, consider ending the call, and move to a channel you trust."),
        ("Why can't SpyShield mute or end my call?", "iOS does not allow one app to control another app's call."),
    ]
}

struct AboutView: View {
    var body: some View {
        ScreenScaffold(title: "About & legal") {
            SpyCard {
                HStack { Text("Version").foregroundStyle(SpyColors.muted); Spacer(); Text(Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? "1.0").foregroundStyle(SpyColors.text) }
                Body("Know when your privacy may be at risk.", muted: true)
            }
            LimitationNote(text: "SpyShield reports signals that iOS permits apps to observe. It cannot guarantee detection of recording, and \"Clear\" never means recording is impossible.")
            Link("Privacy policy", destination: LegalLinks.privacy).frame(maxWidth: .infinity, minHeight: 48)
            Link("Terms of service", destination: LegalLinks.terms).frame(maxWidth: .infinity, minHeight: 48)
            Body("SpyShield never records conversations, captures WhatsApp audio or video, reads messages, or uploads call information. It processes personal data in line with applicable data protection law, including the Nigeria Data Protection Act 2023.", muted: true)
            Body("WhatsApp is a trademark of its owner. SpyShield is not affiliated with or endorsed by WhatsApp.", muted: true)
        }
    }
}
