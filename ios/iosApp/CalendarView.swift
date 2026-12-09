import SwiftUI
import Shared

struct CalendarView: View {
    @EnvironmentObject var session: Session
    private static let today = Calendar(identifier: .gregorian).dateComponents([.year, .month, .day], from: Date())
    private static let current = CalendarMonth(year: Int32(today.year ?? 2026), month: Int32(today.month ?? 1))
    @State private var month = CalendarView.current
    @State private var selected = CalendarView.today.day ?? 1
    @State private var days: [Int: PlayDay] = [:]
    @State private var error: String?

    var body: some View {
        Screen(title: "Calendário") {
            Section {
                HStack {
                    Button { change(month.previous()) } label: { Image(systemName: "chevron.left") }
                        .accessibilityLabel("Mês anterior")
                    Spacer()
                    Text(month.title).font(.headline)
                    Spacer()
                    Button { change(month.next()) } label: { Image(systemName: "chevron.right") }
                        .disabled(month == Self.current)
                        .accessibilityLabel("Próximo mês")
                }
                .buttonStyle(.borderless)
                grid
            }
            Section("Legenda") {
                HStack(spacing: 12) {
                    ForEach(Store.entries, id: \.name) { store in
                        HStack(spacing: 4) {
                            Circle().fill(Color(argb: store.colorHex)).frame(width: 10, height: 10)
                            Text(store.shortTitle).font(.caption)
                        }
                    }
                }
                HStack(spacing: 8) {
                    RoundedRectangle(cornerRadius: 4).stroke(.tint, lineWidth: 2).frame(width: 14, height: 14)
                    Text("Contorno: mais de uma plataforma no dia").font(.caption)
                }
            }
            Section {
                ErrorText(message: error)
                if let day = days[selected] {
                    ForEach(Array(day.games.enumerated()), id: \.offset) { _, game in
                        HStack(spacing: 12) {
                            StoreBadge(store: game.store)
                            VStack(alignment: .leading) {
                                Text(game.title)
                                Hint(game.store.shortTitle)
                            }
                        }
                    }
                } else {
                    Note(text: "Nada registrado nesse dia.")
                }
            } header: {
                Text("Dia \(selected)")
            } footer: {
                Text("Os dias vêm da última partida e das datas das conquistas que cada plataforma informa. Para marcar hoje, abra um jogo e toque em \"Joguei hoje\".")
            }
        }
        .navigationBarTitleDisplayMode(.inline)
        .task(id: month.key) { await load() }
    }

    private var grid: some View {
        let blanks = Int(month.leadingBlanks)
        return LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 4), count: 7), spacing: 4) {
            ForEach(Array(["D", "S", "T", "Q", "Q", "S", "S"].enumerated()), id: \.offset) { _, letter in
                Text(letter).font(.caption).foregroundStyle(.secondary)
            }
            ForEach(0..<(blanks + Int(month.days)), id: \.self) { index in
                if index < blanks {
                    Color.clear.frame(height: 44)
                } else {
                    cell(index - blanks + 1)
                }
            }
        }
        .id(month.key)
    }

    private func cell(_ number: Int) -> some View {
        let day = days[number]
        let today = month == Self.current && number == Self.today.day
        return Button { selected = number } label: {
            VStack(spacing: 3) {
                Text("\(number)")
                    .fontWeight(today ? .bold : .regular)
                    .foregroundStyle(today ? AnyShapeStyle(.tint) : AnyShapeStyle(Color.primary))
                HStack(spacing: 2) {
                    ForEach(day?.stores ?? [], id: \.name) { Circle().fill(Color(argb: $0.colorHex)).frame(width: 6, height: 6) }
                }
                .frame(height: 6)
            }
            .frame(maxWidth: .infinity, minHeight: 44)
            .background(selected == number ? Color(uiColor: .systemFill) : .clear, in: RoundedRectangle(cornerRadius: 10))
            .overlay(RoundedRectangle(cornerRadius: 10).stroke(.tint, lineWidth: day?.several == true ? 2 : 0))
        }
        .buttonStyle(.borderless)
    }

    private func change(_ new: CalendarMonth) {
        month = new
        selected = 1
        days = [:]
    }

    @MainActor
    private func load() async {
        guard let result = try? await session.community.calendar(month: month) else { return }
        error = result.error
        days = Dictionary(result.days.map { (Int($0.dayOfMonth), $0) }, uniquingKeysWith: { first, _ in first })
    }
}
