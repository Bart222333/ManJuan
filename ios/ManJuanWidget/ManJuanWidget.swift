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
        let surface = entry.darkMode
            ? Color(red: 0.125, green: 0.125, blue: 0.125)
            : Color(red: 0.918, green: 0.910, blue: 0.859) // 原版 #EAE8DB
        let primaryInk = entry.darkMode ? Color(red: 0.925, green: 0.918, blue: 0.878) : Color(red: 0.2, green: 0.2, blue: 0.2)
        let secondaryInk = entry.darkMode ? Color(red: 0.6, green: 0.6, blue: 0.6) : Color(red: 0.4, green: 0.4, blue: 0.4)

        ZStack {
            surface
            if family == .systemLarge {
                VStack(spacing: 0) {
                    if let artPath = Bundle.main.path(forResource: "art_\(Int.random(in: 1...8))", ofType: "jpg"),
                       let artImg = UIImage(contentsOfFile: artPath) {
                        Image(uiImage: artImg)
                            .resizable()
                            .scaledToFill()
                            .frame(maxWidth: .infinity, maxHeight: .infinity)
                            .clipped()
                    }
                    VStack(spacing: 8) {
                        Spacer().frame(height: 6)
                        Text(entry.quote)
                            .font(WidgetFontLoader.font(for: entry.font, size: 17))
                            .foregroundColor(primaryInk)
                            .multilineTextAlignment(.center)
                            .lineSpacing(6)
                            .lineLimit(4)
                        Spacer()
                        HStack(spacing: 6) {
                            RoundedRectangle(cornerRadius: 1)
                                .fill(secondaryInk.opacity(0.75))
                                .frame(width: 2.5, height: 10)
                            Text(entry.source)
                                .font(WidgetFontLoader.font(for: entry.font, size: 11.5))
                                .foregroundColor(secondaryInk)
                                .lineLimit(1)
                            Spacer()
                        }
                    }
                    .padding(.horizontal, 20)
                    .padding(.vertical, 16)
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
                }
            } else {
                VStack(alignment: .leading, spacing: 8) {
                    Spacer()
                    Text(entry.quote)
                        .font(WidgetFontLoader.font(for: entry.font, size: family == .systemSmall ? 14 : 17))
                        .foregroundColor(primaryInk)
                        .multilineTextAlignment(.leading)
                        .lineSpacing(5)
                        .lineLimit(3)
                    Spacer()
                    HStack(spacing: 6) {
                        RoundedRectangle(cornerRadius: 1)
                            .fill(secondaryInk.opacity(0.75))
                            .frame(width: 2.5, height: 10)
                        Text(entry.source)
                            .font(WidgetFontLoader.font(for: entry.font, size: 11.5))
                            .foregroundColor(secondaryInk)
                            .lineLimit(1)
                        Spacer()
                    }
                }
                .padding(18)
            }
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
