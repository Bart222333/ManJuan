import Foundation
import SwiftUI

struct PinyinChar: Codable, Hashable {
    let p: String
    let h: String
}

struct Poem: Identifiable, Hashable {
    let id: String
    let title: String
    var author: String = ""
    var authorId: String = ""
    var dynasty: String = ""
    var content: String = ""
    var pinyinJson: String = ""
    var translation: String = ""
    var annotation: String = ""
    var appreciation: String = ""
    var background: String = ""
    var tags: String = ""
    var collections: String = ""
    var audioUrl: String = ""
    var appreciationAudioUrl: String = ""
    var isFullFetched: Bool = false
    var avatarUrl: String = ""
}

struct FeedIllustration: Identifiable, Hashable {
    var id: String { imageUrl }
    let imageUrl: String
    var info: String = ""
    var caption: String = ""
    var source: String = ""
    var poemId: String = ""
}

struct Mingju: Identifiable, Hashable {
    let id: String
    let content: String
    let poemId: String
    let poemTitle: String
    let author: String
    let theme: String
}

struct Author: Identifiable, Hashable {
    let id: String
    let name: String
    let dynasty: String
    var bio: String = ""
    var avatarUrl: String = ""
    var poemCount: Int = 0
    var isFullFetched: Bool = false
}

struct Book: Identifiable, Hashable {
    let id: String
    let title: String
    let category: String
    var author: String = ""
    var intro: String = ""
    var coverUrl: String = ""
    var chapterCount: Int = 0
    var isCached: Bool = false
}

struct BookChapter: Identifiable, Hashable {
    let id: String
    let bookId: String
    var sectionName: String = ""
    let title: String
    var sortOrder: Int = 0
    var content: String = ""
    var translation: String = ""
    var audioUrl: String = ""
    var isFullFetched: Bool = false
}

struct Zici: Identifiable, Hashable {
    var id: String { term }
    let term: String
    var pinyin: String = ""
    var definition: String = ""
    var examples: String = ""
}

struct UserFolder: Identifiable, Hashable {
    let id: String
    let name: String
    let createdAt: Int64
    var count: Int = 0
}

struct UserFavorite: Identifiable, Hashable {
    var id: String { "\(folderId)_\(itemType)_\(itemId)" }
    let folderId: String
    let itemType: String
    let itemId: String
    let title: String
    let subtitle: String
    let createdAt: Int64
}

struct UserHistory: Identifiable, Hashable {
    var id: String { "\(itemType)_\(itemId)" }
    let itemType: String
    let itemId: String
    let title: String
    let subtitle: String
    let visitedAt: Int64
}

struct BookProgress: Identifiable, Hashable {
    var id: String { bookId }
    let bookId: String
    let bookTitle: String
    let chapterId: String
    let chapterTitle: String
    let scrollRatio: Double
    let updatedAt: Int64
}

/// 内置官方同款 3 套书刻字体（真实 PostScript 名）
enum CalligraphyFont: String, CaseIterable, Identifiable {
    case mingchaoti = "mingchaoti"
    case zhengkaiti = "zhengkaiti"
    case qingsong = "qingsong"
    case system = "system"

    var id: String { rawValue }

    var displayName: String {
        switch self {
        case .mingchaoti: return "明朝体"
        case .zhengkaiti: return "正楷体"
        case .qingsong: return "清松手书"
        case .system: return "系统宋体"
        }
    }

    var postScriptName: String? {
        switch self {
        case .mingchaoti: return "Huiwen-mincho"
        case .zhengkaiti: return "HuiwenZhengkai-Regular"
        case .qingsong: return "JasonHandwriting1-Regular"
        case .system: return nil
        }
    }

    func swiftUIFont(size: CGFloat) -> Font {
        if let ps = postScriptName {
            return .custom(ps, size: size)
        }
        return .system(size: size, design: .serif)
    }
}

/// 9 套昼夜古风山水信纸
enum PaperTheme: String, CaseIterable, Identifiable {
    case cuiwei, runhuang, jiangweng, biluo, xiaguang, jiaoyu, dingxiang, yudu, jinbo

    var id: String { rawValue }

    var displayName: String {
        switch self {
        case .cuiwei: return "翠微"
        case .runhuang: return "润黄"
        case .jiangweng: return "江翁"
        case .biluo: return "碧落"
        case .xiaguang: return "霞光"
        case .jiaoyu: return "蕉雨"
        case .dingxiang: return "丁香"
        case .yudu: return "鱼肚"
        case .jinbo: return "金箔"
        }
    }

    func imageName(darkMode: Bool) -> String {
        darkMode ? "bg_\(rawValue)_dark" : "bg_\(rawValue)"
    }
}

struct ManJuanPalette {
    let bgFallback: Color
    let overlay: Color
    let card: Color
    let cardBorder: Color
    let ink: Color
    let inkMuted: Color
    let accent: Color
    let translateGreen: Color
    let noteAmber: Color
    let sealRed: Color
    let tabBar: Color

    static func forMode(dark: Bool) -> ManJuanPalette {
        if dark {
            return ManJuanPalette(
                bgFallback: Color(red: 0.11, green: 0.114, blue: 0.102),
                overlay: Color(red: 0.094, green: 0.102, blue: 0.09).opacity(0.72),
                card: Color(red: 0.15, green: 0.16, blue: 0.14).opacity(0.84),
                cardBorder: Color(red: 0.22, green: 0.24, blue: 0.21),
                ink: Color(red: 0.91, green: 0.90, blue: 0.85),
                inkMuted: Color(red: 0.63, green: 0.62, blue: 0.57),
                accent: Color(red: 0.62, green: 0.72, blue: 0.55),
                translateGreen: Color(red: 0.49, green: 0.71, blue: 0.57),
                noteAmber: Color(red: 0.82, green: 0.70, blue: 0.36),
                sealRed: Color(red: 0.78, green: 0.35, blue: 0.29),
                tabBar: Color(red: 0.10, green: 0.11, blue: 0.10).opacity(0.95)
            )
        } else {
            return ManJuanPalette(
                bgFallback: Color(red: 0.941, green: 0.937, blue: 0.886),
                overlay: Color(red: 0.941, green: 0.937, blue: 0.886).opacity(0.70),
                card: Color(red: 0.969, green: 0.965, blue: 0.933).opacity(0.95),
                cardBorder: Color(red: 0.784, green: 0.776, blue: 0.706).opacity(0.32),
                ink: Color(red: 0.133, green: 0.133, blue: 0.125),
                inkMuted: Color(red: 0.549, green: 0.541, blue: 0.494),
                accent: Color(red: 0.365, green: 0.380, blue: 0.275),
                translateGreen: Color(red: 0.278, green: 0.478, blue: 0.357),
                noteAmber: Color(red: 0.624, green: 0.494, blue: 0.071),
                sealRed: Color(red: 0.651, green: 0.227, blue: 0.169),
                tabBar: Color(red: 0.949, green: 0.945, blue: 0.898).opacity(0.97)
            )
        }
    }
}

/// 古诗词按联/按句优雅断行
func formatClassicalVerse(_ raw: String) -> String {
    let text = raw.trimmingCharacters(in: .whitespacesAndNewlines)
    if text.isEmpty { return "" }
    if text.contains("\n") {
        let lines = text.components(separatedBy: .newlines).map { $0.trimmingCharacters(in: .whitespaces) }.filter { !$0.isEmpty }
        if lines.allSatisfy({ $0.count <= 26 }) { return lines.joined(separator: "\n") }
    }
    if text.count <= 140 {
        let formatted = text.replacingOccurrences(of: "([。？！?!])\\s*(?=[^\\n」』”’）)])", with: "$1\n", options: .regularExpression)
        return formatted.components(separatedBy: .newlines).map { $0.trimmingCharacters(in: .whitespaces) }.filter { !$0.isEmpty }.joined(separator: "\n")
    }
    return text
}

final class AppSettingsStore: ObservableObject {
    static let appGroup = "group.com.manjuan.shared"
    private let defaults: UserDefaults

    @Published var font: CalligraphyFont { didSet { save() } }
    @Published var paper: PaperTheme { didSet { save() } }
    @Published var darkMode: Bool { didSet { save() } }
    @Published var fontSize: Double { didSet { save() } }
    @Published var webDavUrl: String { didSet { save() } }
    @Published var webDavUser: String { didSet { save() } }
    @Published var webDavPassword: String { didSet { save() } }

    init() {
        let ud = UserDefaults(suiteName: Self.appGroup) ?? .standard
        self.defaults = ud
        self.font = CalligraphyFont(rawValue: ud.string(forKey: "font") ?? "") ?? .mingchaoti
        self.paper = PaperTheme(rawValue: ud.string(forKey: "paper") ?? "") ?? .runhuang
        self.darkMode = ud.bool(forKey: "dark_mode")
        let sz = ud.double(forKey: "font_size")
        self.fontSize = sz > 0 ? sz : 19.0
        self.webDavUrl = ud.string(forKey: "webdav_url") ?? ""
        self.webDavUser = ud.string(forKey: "webdav_user") ?? ""
        self.webDavPassword = ud.string(forKey: "webdav_pwd") ?? ""
    }

    private func save() {
        defaults.set(font.rawValue, forKey: "font")
        defaults.set(paper.rawValue, forKey: "paper")
        defaults.set(darkMode, forKey: "dark_mode")
        defaults.set(fontSize, forKey: "font_size")
        defaults.set(webDavUrl, forKey: "webdav_url")
        defaults.set(webDavUser, forKey: "webdav_user")
        defaults.set(webDavPassword, forKey: "webdav_pwd")
    }
}
