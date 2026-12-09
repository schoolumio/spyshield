import SwiftUI
import SpyShieldCore

enum SpyColors {
    static let navy = Color(red: 0.039, green: 0.067, blue: 0.157)
    static let navyDeep = Color(red: 0.024, green: 0.043, blue: 0.11)
    static let surface = Color(red: 0.067, green: 0.106, blue: 0.227)
    static let electric = Color(red: 0.184, green: 0.502, blue: 1.0)
    static let electricSoft = Color(red: 0.49, green: 0.69, blue: 1.0)
    static let green = Color(red: 0.208, green: 0.816, blue: 0.498)
    static let yellow = Color(red: 1.0, green: 0.773, blue: 0.239)
    static let red = Color(red: 1.0, green: 0.353, blue: 0.373)
    static let text = Color(red: 0.918, green: 0.941, blue: 1.0)
    static let muted = Color(red: 0.639, green: 0.702, blue: 0.851)
    static let outline = Color(red: 0.165, green: 0.227, blue: 0.42)
    static let background = LinearGradient(colors: [navyDeep, navy, Color(red: 0.05, green: 0.09, blue: 0.216)], startPoint: .top, endPoint: .bottom)
}

extension ThreatLevel {
    var color: Color { switch self { case .green: return SpyColors.green; case .yellow: return SpyColors.yellow; case .red: return SpyColors.red } }
    var symbol: String { switch self { case .green: return "checkmark.shield.fill"; case .yellow: return "exclamationmark.triangle.fill"; case .red: return "xmark.octagon.fill" } }
    var word: String { rawValue.capitalized }
}
extension Classification {
    var color: Color { switch self { case .clear: return SpyColors.green; case .unknown, .suspicious: return SpyColors.yellow; case .confirmed: return SpyColors.red } }
    var symbol: String { switch self { case .clear: return "checkmark.circle.fill"; case .unknown: return "questionmark.circle.fill"; case .suspicious: return "exclamationmark.triangle.fill"; case .confirmed: return "xmark.octagon.fill" } }
    var title: String { name.capitalized }
}

struct SpyCard<Content: View>: View {
    var accent: Color? = nil
    @ViewBuilder var content: Content
    var body: some View {
        VStack(alignment: .leading, spacing: 8) { content }
            .padding(16).frame(maxWidth: .infinity, alignment: .leading)
            .background(SpyColors.surface, in: RoundedRectangle(cornerRadius: 20))
            .overlay(RoundedRectangle(cornerRadius: 20).stroke((accent ?? SpyColors.outline).opacity(accent == nil ? 1 : 0.6), lineWidth: 1))
    }
}

/// Colour is never the only signal: every status also carries a symbol and a word.
struct StatusPill: View {
    let text: String, color: Color, symbol: String
    var body: some View {
        Label(text, systemImage: symbol).font(.subheadline.weight(.semibold)).foregroundStyle(color)
            .padding(.horizontal, 12).padding(.vertical, 6).background(color.opacity(0.15), in: Capsule())
            .accessibilityElement(children: .combine)
    }
}

struct Body: View {
    let text: String; var muted = false
    init(_ t: String, muted: Bool = false) { text = t; self.muted = muted }
    var body: some View { Text(text).font(.callout).foregroundStyle(muted ? SpyColors.muted : SpyColors.text).fixedSize(horizontal: false, vertical: true) }
}

struct PrimaryButton: View {
    let title: String; var danger = false; var disabled = false; let action: () -> Void
    var body: some View {
        Button(action: action) { Text(title).fontWeight(.semibold).frame(maxWidth: .infinity, minHeight: 48) }
            .buttonStyle(.borderedProminent).tint(danger ? SpyColors.red : SpyColors.electric).disabled(disabled)
    }
}
struct SecondaryButton: View {
    let title: String; var disabled = false; let action: () -> Void
    var body: some View { Button(action: action) { Text(title).frame(maxWidth: .infinity, minHeight: 48) }.buttonStyle(.bordered).tint(SpyColors.electricSoft).disabled(disabled) }
}
struct LimitationNote: View {
    let text: String
    var body: some View { SpyCard(accent: SpyColors.yellow) { Label { Body(text) } icon: { Image(systemName: "exclamationmark.triangle.fill").foregroundStyle(SpyColors.yellow) } } }
}
struct ScreenScaffold<Content: View>: View {
    let title: String
    @ViewBuilder var content: Content
    var body: some View {
        ScrollView { VStack(alignment: .leading, spacing: 12) { content }.padding(16) }
            .background(SpyColors.background.ignoresSafeArea())
            .navigationTitle(title).navigationBarTitleDisplayMode(.inline)
            .toolbarBackground(SpyColors.navy, for: .navigationBar)
    }
}
struct SectionTitle: View {
    let text: String
    init(_ t: String) { text = t }
    var body: some View { Text(text).font(.headline).foregroundStyle(SpyColors.electricSoft).accessibilityAddTraits(.isHeader).padding(.top, 8) }
}
