import SwiftUI
import Shared

private func adaptive(_ light: UInt32, _ dark: UInt32) -> Color {
    Color(uiColor: UIColor { traits in
        let value = traits.userInterfaceStyle == .dark ? dark : light
        return UIColor(red: CGFloat((value >> 16) & 0xFF) / 255,
                       green: CGFloat((value >> 8) & 0xFF) / 255,
                       blue: CGFloat(value & 0xFF) / 255,
                       alpha: 1)
    })
}

struct Palette {
    let tint: Color
    let background: Color
    let card: Color
    let swatch: Color
    let accent: Color
}

enum AppTheme: String, CaseIterable, Identifiable {
    case nintendo, playstation, xbox, retro, steam

    var id: String { rawValue }

    var title: String {
        switch self {
        case .nintendo: "Nintendo"
        case .playstation: "PlayStation"
        case .xbox: "Xbox"
        case .retro: "RetroArch"
        case .steam: "Steam"
        }
    }

    var palette: Palette {
        switch self {
        case .nintendo:
            Palette(tint: adaptive(0xC4000E, 0xFF8A80), background: adaptive(0xFCEBEA, 0x1A1011),
                    card: adaptive(0xFFFFFF, 0x2A191B), swatch: Color(argb: 0xFFC4000E), accent: .white)
        case .playstation:
            Palette(tint: adaptive(0x0057B8, 0x8DBBFF), background: adaptive(0xE8F0FC, 0x0C121C),
                    card: adaptive(0xFFFFFF, 0x172131), swatch: Color(argb: 0xFF0057B8), accent: Color(argb: 0xFF7FB2FF))
        case .xbox:
            Palette(tint: adaptive(0x0E6B0E, 0x7EDB6F), background: adaptive(0xE7F3E4, 0x0D140C),
                    card: adaptive(0xFFFFFF, 0x182316), swatch: Color(argb: 0xFF0E6B0E), accent: Color(argb: 0xFF9BF00B))
        case .retro:
            Palette(tint: adaptive(0x1F4FD8, 0xFFD93D), background: adaptive(0xFFF1BD, 0x0D1636),
                    card: adaptive(0xFFFDF4, 0x182352), swatch: Color(argb: 0xFF1F4FD8), accent: Color(argb: 0xFFFFD93D))
        case .steam:
            Palette(tint: adaptive(0x1B6FA8, 0x66C0F4), background: adaptive(0xE4EFF7, 0x0E161E),
                    card: adaptive(0xFFFFFF, 0x182430), swatch: Color(argb: 0xFF1B6FA8), accent: Color(argb: 0xFF66C0F4))
        }
    }
}

enum Appearance: String, CaseIterable, Identifiable {
    case system, light, dark

    var id: String { rawValue }

    var title: String {
        switch self {
        case .system: "Aparelho"
        case .light: "Claro"
        case .dark: "Escuro"
        }
    }

    /// Aplicado na janela: assim voltar para "Aparelho" funciona na hora, inclusive nas folhas abertas.
    @MainActor
    func apply() {
        let style: UIUserInterfaceStyle = switch self {
        case .system: .unspecified
        case .light: .light
        case .dark: .dark
        }
        for case let scene as UIWindowScene in UIApplication.shared.connectedScenes {
            scene.windows.forEach { $0.overrideUserInterfaceStyle = style }
        }
    }
}

private struct ShownThemeKey: EnvironmentKey {
    static let defaultValue: AppTheme? = nil
}

extension EnvironmentValues {
    /// Tema da loja da tela aberta. nil: vale o favorito.
    var shownTheme: AppTheme? {
        get { self[ShownThemeKey.self] }
        set { self[ShownThemeKey.self] = newValue }
    }
}

private struct StoreThemed: ViewModifier {
    @EnvironmentObject private var session: Session
    let store: Store?

    func body(content: Content) -> some View {
        let theme: AppTheme? = session.themeFollowsStore ? store.map { store in
            switch store {
            case .xbox: .xbox
            case .playstation: .playstation
            case .nintendo: .nintendo
            case .steam: .steam
            default: .retro
            }
        } : nil
        content
            .environment(\.shownTheme, theme)
            .tint((theme ?? session.theme).palette.tint)
    }
}

extension View {
    /// Telas de uma loja usam as cores dela, se a pessoa deixou ligado.
    func storeTheme(_ store: Store?) -> some View { modifier(StoreThemed(store: store)) }
}
