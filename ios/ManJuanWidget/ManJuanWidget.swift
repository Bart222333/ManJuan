import SwiftUI
import WidgetKit

struct DailyQuoteEntry: TimelineEntry {
    let date: Date
    let quote: String
    let source: String
    let poemId: String
    let paper: PaperTheme
    let darkMode: Bool
}

struct DailyQuoteProvider: TimelineProvider {
    private func makeEntry(for date: Date) -> DailyQuoteEntry {
        let ud = UserDefaults(suiteName: AppSettingsStore.appGroup) ?? .standard
        let paper = PaperTheme(rawValue: ud.string(forKey: "paper") ?? "") ?? .runhuang
        let dark = ud.bool(forKey: "dark_mode")
        let mj = ManJuanDatabase.shared.getRandomMingju()
        return DailyQuoteEntry(
            date: date,
            quote: mj?.content ?? "醉后不知天在水，满船清梦压星河。",
            source: mj != nil ? "\(mj!.author)\(mj!.poemTitle)" : "唐温如《题龙阳县青草湖》",
            poemId: mj?.poemId ?? "",
            paper: paper,
            darkMode: dark
        )
    }

    func placeholder(in context: Context) -> DailyQuoteEntry {
        makeEntry(for: Date())
    }

    func getSnapshot(in context: Context, completion: @escaping (DailyQuoteEntry) -> Void) {
        completion(makeEntry(for: Date()))
    }

    func getTimeline(in context: Context, completion: @escaping (Timeline<DailyQuoteEntry>) -> Void) {
        let now = Date()
        let entry = makeEntry(for: now)
        let next = Calendar.current.date(byAdding: .hour, value: 4, to: now) ?? now.addingTimeInterval(14400)
        completion(Timeline(entries: [entry], policy: .after(next)))
    }
}

struct DailyQuoteWidgetView: View {
    let entry: DailyQuoteEntry

    var body: some View {
        let pal = ManJuanPalette.forMode(dark: entry.darkMode)
        ZStack {
            pal.bgFallback
            if let path = Bundle.main.path(forResource: entry.paper.imageName(darkMode: entry.darkMode), ofType: "png"),
               let img = UIImage(contentsOfFile: path) {
                Image(uiImage: img).resizable().scaledToFill()
            }
            pal.overlay
            VStack(spacing: 8) {
                Spacer()
                Text(entry.quote)
                    .font(.system(size: 16, weight: .medium, design: .serif))
                    .foregroundColor(pal.ink)
                    .multilineTextAlignment(.center)
                    .lineLimit(3)
                Text("—— \(entry.source)")
                    .font(.system(size: 11, design: .serif))
                    .foregroundColor(pal.accent)
                    .lineLimit(1)
                Spacer()
            }
            .padding(14)
        }
        .widgetURL(URL(string: "manjuan://poem/\(entry.poemId)"))
    }
}

@main
struct ManJuanWidget: Widget {
    let kind: String = "ManJuanDailyQuoteWidget"

    var body: some WidgetConfiguration {
        StaticConfiguration(kind: kind, provider: DailyQuoteProvider()) { entry in
            DailyQuoteWidgetView(entry: entry)
        }
        .configurationDisplayName("漫卷 · 每日名句")
        .description("在桌面展示每日精选古诗词名句，点击直达原诗。")
        .supportedFamilies([.systemSmall, .systemMedium, .systemLarge])
    }
}
