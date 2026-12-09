import SwiftUI

/// Entrada: o troféu começa pequeno, balança, cresce até cobrir a tela e revela o Início.
struct TrophyIntro: View {
    let background: Color
    let onFinish: () -> Void
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var scale: CGFloat = 0.15
    @State private var tilt: Double = 0
    @State private var opacity: Double = 1

    var body: some View {
        ZStack {
            background.ignoresSafeArea()
            Image(uiImage: UIImage(named: "trophy") ?? UIImage())
                .resizable()
                .frame(width: 160, height: 160)
                .rotationEffect(.degrees(tilt), anchor: .bottom)
                .scaleEffect(scale)
                .accessibilityLabel("Conquistas")
        }
        .opacity(opacity)
        .task { await play() }
    }

    @MainActor
    private func play() async {
        if reduceMotion {
            scale = 1
            await pause(600)
        } else {
            withAnimation(.spring(response: 0.7, dampingFraction: 0.55)) { scale = 1 }
            for angle in [-16.0, 16, -13, 13, -8, 8, 0] {
                withAnimation(.easeInOut(duration: 0.14)) { tilt = angle }
                await pause(140)
            }
            withAnimation(.easeIn(duration: 0.65)) { scale = 18 }
            await pause(450)
        }
        withAnimation(.easeOut(duration: 0.25)) { opacity = 0 }
        await pause(260)
        onFinish()
    }

    private func pause(_ milliseconds: UInt64) async {
        try? await Task.sleep(nanoseconds: milliseconds * 1_000_000)
    }
}
