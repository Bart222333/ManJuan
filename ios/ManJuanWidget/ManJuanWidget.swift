import CoreText
import SwiftUI
import WidgetKit

struct DailyQuoteEntry: TimelineEntry {
    let date: Date
    let quote: String
    let source: String
    let poemId: String
    let paper: PaperTheme
    let font: CalligraphyFont
    let darkMode: Bool
}

enum WidgetFontLoader {
    private static var registered = Set<String>()

    static func font(for calligraphy: CalligraphyFont, size: CGFloat) -> Font {
        guard let ps = calligraphy.postScriptName else {
            return .system(size: size)
        }
        let fileMap: [CalligraphyFont: String] = [
            .mingchaoti: "2605_mingchaoti",
            .zhengkaiti: "2605_zhengkaiti",
            .qingsong: "2605_qingsongshoushu"
        ]
        if let file = fileMap[calligraphy], !registered.contains(file),
           let url = Bundle.main.url(forResource: file, withExtension: "ttf") {
            CTFontManagerRegisterFontsForURL(url as CFURL, .process, nil)
            registered.insert(file)
        }
        return .custom(ps, size: size)
    }
}

struct DailyQuoteProvider: TimelineProvider {
    private func makeEntry(for date: Date) -> DailyQuoteEntry {
        let ud = UserDefaults(suiteName: AppSettingsStore.appGroup) ?? .standard
        let paper = PaperTheme(rawValue: ud.string(forKey: "paper") ?? "") ?? .runhuang
        let font = CalligraphyFont(rawValue: ud.string(forKey: "font") ?? "") ?? .system
        let dark = ud.bool(forKey: "dark_mode")
        let mj = ManJuanDatabase.shared.getRandomMingju()
        return DailyQuoteEntry(
            date: date,
            quote: mj?.content ?? "醉后不知天在水，满船清梦压星河。",
            source: mj != nil ? "\(mj!.author)\(mj!.poemTitle)" : "唐温如《题龙阳县青草湖》",
            poemId: mj?.poemId ?? "",
            paper: paper,
            font: font,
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
    @Environment(\.widgetFamily) var family
    let entry: DailyQuoteEntry

    var body: some View {
        let pal = ManJuanPalette.forMode(dark: entry.darkMode)
        ZStack {
            pal.bgFallback
            if let path = Bundle.main.path(forResource: entry.paper.imageName(darkMode: entry.darkMode), ofType: "png"),
               let img = UIImage(contentsOfFile: path) {
                Image(uiImage: img).resizable().scaledToFill()
            }
            (entry.darkMode ? Color.black.opacity(0.36) : Color(red: 0.99, green: 0.98, blue: 0.94).opacity(0.32))

            VStack(spacing: 8) {
                Spacer()
                Text(entry.quote)
                    .font(WidgetFontLoader.font(for: entry.font, size: family == .systemSmall ? 14 : 17))
                    .foregroundColor(pal.ink)
                    .multilineTextAlignment(.center)
                    .lineSpacing(5)
                    .lineLimit(family == .systemLarge ? 5 : 3)
                Spacer()
                HStack {
                    Text("—— \(entry.source)")
                        .font(WidgetFontLoader.font(for: entry.font, size: 11))
                        .foregroundColor(pal.accent)
                        .lineLimit(1)
                    Spacer()
                    Text("漫卷")
                        .font(WidgetFontLoader.font(for: entry.font, size: 9))
                        .foregroundColor(pal.sealRed)
                        .padding(.horizontal, 4)
                        .padding(.vertical, 2)
                        .overlay(RoundedRectangle(cornerRadius: 3).stroke(pal.sealRed, lineWidth: 1))
                }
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
