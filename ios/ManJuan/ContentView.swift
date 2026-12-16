import SwiftUI
import WidgetKit

// MARK: - 古风山水信纸背景容器

struct PaperBackgroundView<Content: View>: View {
    @ObservedObject var settings: AppSettingsStore
    let content: () -> Content

    var body: some View {
        let pal = ManJuanPalette.forMode(dark: settings.darkMode)
        ZStack {
            pal.bgFallback.ignoresSafeArea()
            if let path = Bundle.main.path(forResource: settings.paper.imageName(darkMode: settings.darkMode), ofType: "png"),
               let uiImg = UIImage(contentsOfFile: path) {
                Image(uiImage: uiImg)
                    .resizable()
                    .scaledToFill()
                    .ignoresSafeArea()
            }
            pal.overlay.ignoresSafeArea()
            content()
        }
    }
}

// MARK: - 根视图（方案 A：底部 4 栏 文库 / 听诗 / 书架 / 我的）

struct ContentView: View {
    @EnvironmentObject var settings: AppSettingsStore
    @EnvironmentObject var player: PoetryAudioPlayer
    @Binding var deepLinkPoemId: String?

    @State private var selectedTab: Int = 0
    @State private var activePoemId: String?
    @State private var activeBook: Book?
    @State private var activeBookChapterId: String?
    @State private var activeAuthor: Author?

    var body: some View {
        let pal = ManJuanPalette.forMode(dark: settings.darkMode)
        PaperBackgroundView(settings: settings) {
            VStack(spacing: 0) {
                if let pid = activePoemId {
                    PoemDetailView(poemId: pid, onBack: { activePoemId = nil }, onOpenAuthor: { aid, name in
                        activePoemId = nil
                        activeAuthor = ManJuanDatabase.shared.getAuthors(query: name, limit: 1).first
                            ?? Author(id: aid, name: name, dynasty: "")
                    })
                } else if let book = activeBook {
                    BookReaderView(book: book, initialChapterId: activeBookChapterId, onBack: {
                        activeBook = nil
                        activeBookChapterId = nil
                    })
                } else if let author = activeAuthor {
                    AuthorDetailView(author: author, onBack: { activeAuthor = nil }, onOpenPoem: { pid in
                        activeAuthor = nil
                        activePoemId = pid
                    })
                } else {
                    Group {
                        switch selectedTab {
                        case 0:
                            WenkuTabView(
                                onOpenPoem: { activePoemId = $0 },
                                onOpenBook: { activeBook = $0; activeBookChapterId = nil },
                                onOpenAuthor: { activeAuthor = $0 },
                                onPlayAudio: { tr in
                                    player.playTrack(tr)
                                    selectedTab = 1
                                }
                            )
                        case 1:
                            ListenTabView()
                        case 2:
                            ShelfTabView(
                                onOpenPoem: { activePoemId = $0 },
                                onResumeBook: { bid, cid in
                                    let b = ManJuanDatabase.shared.getBooks().first(where: { $0.id == bid }) ?? Book(id: bid, title: "古籍", category: "")
                                    activeBook = b
                                    activeBookChapterId = cid
                                }
                            )
                        default:
                            MineTabView()
                        }
                    }
                    .frame(maxWidth: .infinity, maxHeight: .infinity)

                    Divider().background(pal.cardBorder)
                    HStack {
                        tabBtn(idx: 0, icon: "book.closed", title: "文库", pal: pal)
                        tabBtn(idx: 1, icon: "headphones", title: "听诗", pal: pal)
                        tabBtn(idx: 2, icon: "bookmark", title: "书架", pal: pal)
                        tabBtn(idx: 3, icon: "gearshape", title: "我的", pal: pal)
                    }
                    .padding(.top, 8)
                    .padding(.bottom, 6)
                    .background(pal.tabBar)
                }
            }
        }
        .onChange(of: deepLinkPoemId) { newVal in
            if let pid = newVal, !pid.isEmpty {
                activePoemId = pid
                deepLinkPoemId = nil
            }
        }
        .onAppear {
            if let pid = deepLinkPoemId, !pid.isEmpty {
                activePoemId = pid
                deepLinkPoemId = nil
            }
        }
    }

    private func tabBtn(idx: Int, icon: String, title: String, pal: ManJuanPalette) -> some View {
        Button {
            withAnimation(.easeInOut(duration: 0.18)) {
                selectedTab = idx
            }
        } label: {
            VStack(spacing: 3) {
                Image(systemName: selectedTab == idx ? "\(icon).fill" : icon)
                    .font(.system(size: 19))
                Text(title)
                    .font(.system(size: 11, weight: selectedTab == idx ? .bold : .regular))
            }
            .foregroundColor(selectedTab == idx ? pal.accent : pal.inkMuted)
            .scaleEffect(selectedTab == idx ? 1.06 : 1.0)
            .animation(.spring(response: 0.3, dampingFraction: 0.6), value: selectedTab)
            .frame(maxWidth: .infinity)
        }
        .buttonStyle(.plain)
    }
}

// MARK: - Tab 1: 文库（顶部六大频道：推荐 / 诗文 / 名句 / 古籍 / 作者 / 字词）

struct WenkuTabView: View {
    @EnvironmentObject var settings: AppSettingsStore
    let onOpenPoem: (String) -> Void
    let onOpenBook: (Book) -> Void
    let onOpenAuthor: (Author) -> Void
    let onPlayAudio: (AudioTrack) -> Void

    private let channels = ["推荐", "诗文", "名句", "古籍", "作者", "字词"]
    private let collections = ["全部", "唐诗三百首", "宋词三百首", "小学必背", "初中必背", "高中必背", "诗经", "楚辞", "乐府"]
    private let mjThemes = ["精选", "抒情", "四季", "山水", "励志", "哲理"]
    private let bookCats = ["全部", "经部", "史部", "子部", "集部"]
    @State private var feedZiciCards: [Zici] = [
        Zici(term: "鞠旅", pinyin: "jū lǚ", definition: "1. 向军队宣示出征命令，即进行誓师活动。《诗·小雅·采芑》：“陈师鞠旅。”"),
        Zici(term: "寥落", pinyin: "liáo luò", definition: "1. 稀少；冷落寂寞。元稹《行宫》：“寥落古行宫，宫花寂寞红。”"),
        Zici(term: "须臾", pinyin: "xū yú", definition: "1. 片刻，极短的时间。《荀子·劝学》：“吾尝终日而思矣，不如须臾之所学也。”"),
        Zici(term: "逡巡", pinyin: "qūn xún", definition: "1. 有所顾虑而徘徊不前，或后退、迟疑之状。"),
        Zici(term: "青衫", pinyin: "qīng shān", definition: "1. 古代低品级文官的官服，亦指书生穿的青色衣衫。白居易《琵琶行》：“江州司马青衫湿。”"),
        Zici(term: "金柝", pinyin: "jīn tuò", definition: "1. 古代军队中夜间报更巡逻所敲击的铜制器具。《木兰诗》：“朔气传金柝，寒光照铁衣。”"),
        Zici(term: "踟蹰", pinyin: "chí chú", definition: "1. 心里迟疑，要走不走的样子。汉乐府《陌上桑》：“使君从南来，五马立踟蹰。”"),
        Zici(term: "氤氲", pinyin: "yīn yūn", definition: "1. 形容烟气、云雾或香气浓郁弥漫、回旋交织之状。"),
        Zici(term: "婵娟", pinyin: "chán juān", definition: "1. 形容姿态曼妙美好；古诗词中也常借指明月。苏轼：“但愿人长久，千里共婵娟。”"),
        Zici(term: "桂棹", pinyin: "guì zhào", definition: "1. 桂木制成的船桨。苏轼《赤壁赋》：“桂棹兮兰桨，击空明兮溯流光。”"),
        Zici(term: "青鸟", pinyin: "qīng niǎo", definition: "1. 神话中为西王母传递消息的神鸟，后世诗词常喻指传信使者。"),
        Zici(term: "折柳", pinyin: "zhé liǔ", definition: "1. 古代送别风俗，“柳”与“留”谐音，折柳相赠以表挽留与惜别之情。"),
        Zici(term: "玉壶", pinyin: "yù hú", definition: "1. 玉制的酒壶，常喻指高洁清白的情操。王昌龄：“一片冰心在玉壶。”"),
        Zici(term: "沧桑", pinyin: "cāng sāng", definition: "1. 沧海桑田的简称，比喻世事变迁巨大，人世无常。")
    ].shuffled()

    @State private var channel = "推荐"
    @State private var searchText = ""
    @State private var selectedCollection = "唐诗三百首"
    @State private var selectedMjTheme = "精选"
    @State private var selectedBookCat = "全部"
    @State private var selectedDynasty = "唐代"

    @State private var recPoems: [Poem] = ManJuanDatabase.shared.getPoems(limit: 40)
    @State private var recArts: [FeedIllustration] = [
        FeedIllustration(
            imageUrl: "https://defaultziyuan.gushiwen.cn/mingjuImg/B38A17D34E9DADE17BBA96A2399E7D19.jpg",
            info: "唐棣 溪山烟艇图",
            caption: "溪边照影行，天在清溪底。",
            source: "辛弃疾《生查子·独游雨岩》",
            poemId: "fa704e3993c6"
        )
    ]
    @State private var onlineResults: [Poem] = []
    @State private var ziciList: [Zici] = ManJuanDatabase.shared.getZiciList()
    @State private var isLoading = false

    var body: some View {
        let pal = ManJuanPalette.forMode(dark: settings.darkMode)
        let dynasties = ["全部"] + ManJuanDatabase.shared.getAuthorDynasties()

        VStack(spacing: 0) {
            // 搜索框
            HStack(spacing: 8) {
                Image(systemName: "magnifyingglass").foregroundColor(pal.inkMuted)
                TextField("搜诗文、名句、古籍、作者、字词...", text: $searchText)
                    .font(.system(size: 14))
                    .foregroundColor(pal.ink)
                if !searchText.isEmpty {
                    Button(channel == "字词" ? "在线查词" : "在线搜") {
                        Task {
                            isLoading = true
                            if channel == "字词" {
                                if let z = await GuwendaoClient.shared.fetchZici(searchText) {
                                    ManJuanDatabase.shared.upsertZici(z)
                                    ziciList = ManJuanDatabase.shared.getZiciList(query: searchText)
                                }
                            } else {
                                let res = await GuwendaoClient.shared.searchOnlinePoems(searchText)
                                res.forEach { if ManJuanDatabase.shared.getPoemById($0.id) == nil { ManJuanDatabase.shared.upsertPoem($0) } }
                                onlineResults = res
                            }
                            isLoading = false
                        }
                    }
                    .font(.system(size: 12, weight: .bold))
                    .foregroundColor(pal.accent)
                    Button {
                        searchText = ""
                        onlineResults = []
                        ziciList = ManJuanDatabase.shared.getZiciList()
                    } label: {
                        Image(systemName: "xmark.circle.fill").foregroundColor(pal.inkMuted)
                    }
                }
            }
            .padding(.horizontal, 12)
            .padding(.vertical, 8)
            .background(pal.card)
            .overlay(RoundedRectangle(cornerRadius: 20).stroke(pal.cardBorder, lineWidth: 1))
            .cornerRadius(20)
            .padding(.horizontal, 14)
            .padding(.top, 8)

            // 六大频道顶栏
            HStack {
                ForEach(channels, id: \.self) { ch in
                    Button {
                        channel = ch
                    } label: {
                        VStack(spacing: 4) {
                            Text(ch)
                                .font(settings.font.swiftUIFont(size: channel == ch ? 16 : 15))
                                .fontWeight(channel == ch ? .bold : .regular)
                                .foregroundColor(channel == ch ? pal.accent : pal.inkMuted)
                            Capsule()
                                .fill(channel == ch ? pal.accent : Color.clear)
                                .frame(width: 20, height: 2.5)
                        }
                        .frame(maxWidth: .infinity)
                    }
                }
            }
            .padding(.horizontal, 10)
            .padding(.top, 10)
            .padding(.bottom, 4)

            Divider().background(pal.cardBorder)
            if isLoading { ProgressView().tint(pal.accent).padding(6) }

            if !onlineResults.isEmpty && !searchText.isEmpty {
                ScrollView {
                    LazyVStack(spacing: 10) {
                        ForEach(onlineResults) { p in
                            poemCard(p, pal: pal)
                        }
                    }
                    .padding(14)
                }
            } else {
                switch channel {
                case "推荐":
                    ScrollView {
                        LazyVStack(spacing: 14) {
                            HStack {
                                Text("每日一读").font(.caption).foregroundColor(pal.inkMuted)
                                Spacer()
                                Button("↻ 换一批") {
                                    Task {
                                        isLoading = true
                                        let (live, arts) = await GuwendaoClient.shared.fetchRecommendationsWithArt(page: Int.random(in: 1...5))
                                        if !live.isEmpty {
                                            live.forEach { if ManJuanDatabase.shared.getPoemById($0.id) == nil { ManJuanDatabase.shared.upsertPoem($0) } }
                                            recPoems = live
                                        }
                                        if !arts.isEmpty { recArts = arts.shuffled() }
                                        feedZiciCards.shuffle()
                                        isLoading = false
                                    }
                                }
                                .font(.caption.bold()).foregroundColor(pal.accent)
                            }
                            ForEach(Array(recPoems.enumerated()), id: \.element.id) { idx, p in
                                poemCard(p, pal: pal)
                                if (idx + 1) % 2 == 0, !recArts.isEmpty {
                                    let artIdx = (idx + 1) / 2 - 1
                                    let art = recArts[artIdx % recArts.count]
                                    VStack(spacing: 0) {
                                        AsyncImage(url: URL(string: art.imageUrl)) { phase in
                                            if case .success(let image) = phase {
                                                image.resizable().scaledToFill()
                                                    .frame(height: 210).clipped()
                                            }
                                        }
                                        .frame(height: 210)
                                        .clipped()
                                        if !art.info.isEmpty {
                                            Text(art.info)
                                                .font(.system(size: 11))
                                                .foregroundColor(pal.inkMuted.opacity(0.58))
                                                .padding(.top, 8)
                                        }
                                        if !art.caption.isEmpty {
                                            Text(art.caption)
                                                .font(settings.font.swiftUIFont(size: 17))
                                                .foregroundColor(pal.ink)
                                                .multilineTextAlignment(.center)
                                                .lineSpacing(6)
                                                .padding(.horizontal, 22)
                                                .padding(.top, 16)
                                        }
                                        if !art.source.isEmpty {
                                            Text(art.source)
                                                .font(.system(size: 12.5))
                                                .foregroundColor(pal.inkMuted.opacity(0.85))
                                                .padding(.top, 12)
                                        }
                                        Divider().background(pal.cardBorder).padding(.horizontal, 16).padding(.top, 16)
                                        HStack(spacing: 24) {
                                            FavHeart(active: FavState.shared.isFav("mingju", art.caption), pal: pal) {
                                                FavState.shared.toggle("mingju", art.caption, title: art.caption, subtitle: art.source)
                                            }
                                            Image(systemName: "plus.square").foregroundColor(pal.inkMuted.opacity(0.75))
                                            Spacer()
                                            Button {
                                                ShareCardRenderer.renderAndSave(
                                                    title: art.info.isEmpty ? "名句赏析" : art.info,
                                                    subtitle: art.source,
                                                    body: art.caption,
                                                    paper: settings.paper,
                                                    font: settings.font,
                                                    darkMode: settings.darkMode
                                                )
                                            } label: {
                                                Image(systemName: "arrowshape.turn.up.right").foregroundColor(pal.inkMuted.opacity(0.75))
                                            }
                                        }
                                        .font(.system(size: 15))
                                        .buttonStyle(.plain)
                                        .padding(.horizontal, 18)
                                        .padding(.vertical, 12)
                                    }
                                    .background(pal.card)
                                    .overlay(RoundedRectangle(cornerRadius: 16).stroke(pal.cardBorder, lineWidth: 1))
                                    .cornerRadius(16)
                                    .onTapGesture { if !art.poemId.isEmpty { onOpenPoem(art.poemId) } }

                                    let zc = feedZiciCards[artIdx % feedZiciCards.count]
                                    ziciMiZiGeCard(zc, pal: pal)
                                }
                            }
                        }.padding(.horizontal, 14).padding(.vertical, 12)
                    }
                    .task {
                        let (live, arts) = await GuwendaoClient.shared.fetchRecommendationsWithArt(page: 1)
                        if !live.isEmpty {
                            live.forEach { if ManJuanDatabase.shared.getPoemById($0.id) == nil { ManJuanDatabase.shared.upsertPoem($0) } }
                            recPoems = live
                        }
                        if !arts.isEmpty { recArts = arts }
                    }

                case "诗文":
                    VStack(spacing: 0) {
                        chipStrip(items: collections, selected: $selectedCollection, pal: pal)
                        let items = ManJuanDatabase.shared.getPoems(collection: selectedCollection, query: searchText.isEmpty ? nil : searchText, limit: 120)
                        ScrollView {
                            LazyVStack(spacing: 10) {
                                ForEach(items) { p in poemCard(p, pal: pal) }
                            }.padding(14)
                        }
                    }

                case "名句":
                    VStack(spacing: 0) {
                        chipStrip(items: mjThemes, selected: $selectedMjTheme, pal: pal)
                        let rawItems = ManJuanDatabase.shared.getMingju(theme: selectedMjTheme == "精选" ? nil : selectedMjTheme, query: searchText.isEmpty ? nil : searchText)
                        let items = (rawItems.isEmpty && searchText.isEmpty) ? ManJuanDatabase.shared.getMingju(theme: nil, query: nil) : rawItems
                        ScrollView {
                            LazyVStack(spacing: 10) {
                                ForEach(items) { mj in
                                    VStack(alignment: .leading, spacing: 8) {
                                        Text(mj.content)
                                            .font(settings.font.swiftUIFont(size: 17))
                                            .foregroundColor(pal.ink)
                                            .lineSpacing(6)
                                        HStack {
                                            Text("—— \(mj.author)\(mj.poemTitle)").font(.caption).foregroundColor(pal.inkMuted)
                                            Spacer()
                                            Button("制签") {
                                                ShareCardRenderer.renderAndSave(
                                                    title: "名句赏析", subtitle: "\(mj.author)\(mj.poemTitle)", body: mj.content,
                                                    paper: settings.paper, font: settings.font, darkMode: settings.darkMode
                                                )
                                            }.font(.caption.bold()).foregroundColor(pal.accent)
                                        }
                                    }
                                    .padding(16)
                                    .background(pal.card)
                                    .overlay(RoundedRectangle(cornerRadius: 14).stroke(pal.cardBorder, lineWidth: 1))
                                    .cornerRadius(14)
                                    .onTapGesture { if !mj.poemId.isEmpty { onOpenPoem(mj.poemId) } }
                                }
                            }.padding(14)
                        }
                    }

                case "古籍":
                    VStack(spacing: 0) {
                        chipStrip(items: bookCats, selected: $selectedBookCat, pal: pal)
                        let items = ManJuanDatabase.shared.getBooks(category: selectedBookCat, query: searchText.isEmpty ? nil : searchText)
                        ScrollView {
                            LazyVStack(spacing: 10) {
                                ForEach(items) { b in
                                    HStack(spacing: 12) {
                                        Text(String(b.title.prefix(4)))
                                            .font(settings.font.swiftUIFont(size: 12))
                                            .foregroundColor(pal.accent)
                                            .frame(width: 44, height: 56)
                                            .background(pal.accent.opacity(0.15))
                                            .cornerRadius(6)
                                        VStack(alignment: .leading, spacing: 4) {
                                            HStack {
                                                Text(b.title).font(settings.font.swiftUIFont(size: 16)).foregroundColor(pal.ink)
                                                Text(b.isCached ? "已离线" : b.category)
                                                    .font(.system(size: 10))
                                                    .foregroundColor(b.isCached ? pal.translateGreen : pal.inkMuted)
                                                    .padding(.horizontal, 6).padding(.vertical, 2)
                                                    .background(pal.accent.opacity(0.12)).cornerRadius(4)
                                            }
                                            if !b.intro.isEmpty {
                                                Text(b.intro).font(.caption).foregroundColor(pal.inkMuted).lineLimit(2)
                                            }
                                        }
                                        Spacer()
                                    }
                                    .padding(12)
                                    .background(pal.card)
                                    .overlay(RoundedRectangle(cornerRadius: 14).stroke(pal.cardBorder, lineWidth: 1))
                                    .cornerRadius(14)
                                    .onTapGesture { onOpenBook(b) }
                                }
                            }.padding(14)
                        }
                    }

                case "作者":
                    VStack(spacing: 0) {
                        chipStrip(items: dynasties, selected: $selectedDynasty, pal: pal)
                        let items = ManJuanDatabase.shared.getAuthors(dynasty: searchText.isEmpty ? selectedDynasty : nil, query: searchText.isEmpty ? nil : searchText)
                        ScrollView {
                            LazyVStack(spacing: 10) {
                                ForEach(items) { a in
                                    HStack(spacing: 12) {
                                        Text(String(a.name.prefix(1)))
                                            .font(settings.font.swiftUIFont(size: 16))
                                            .foregroundColor(pal.accent)
                                            .frame(width: 40, height: 40)
                                            .background(pal.accent.opacity(0.16))
                                            .clipShape(Circle())
                                        VStack(alignment: .leading, spacing: 3) {
                                            Text("\(a.name)  〔\(a.dynasty)〕").font(settings.font.swiftUIFont(size: 15)).foregroundColor(pal.ink)
                                            if !a.bio.isEmpty {
                                                Text(a.bio).font(.caption).foregroundColor(pal.inkMuted).lineLimit(2)
                                            }
                                        }
                                        Spacer()
                                    }
                                    .padding(12)
                                    .background(pal.card)
                                    .overlay(RoundedRectangle(cornerRadius: 14).stroke(pal.cardBorder, lineWidth: 1))
                                    .cornerRadius(14)
                                    .onTapGesture { onOpenAuthor(a) }
                                }
                            }.padding(14)
                        }
                    }

                default: // 字词
                    ScrollView {
                        LazyVStack(spacing: 10) {
                            ForEach(ziciList) { z in
                                VStack(alignment: .leading, spacing: 6) {
                                    HStack {
                                        Text(z.term).font(settings.font.swiftUIFont(size: 17)).foregroundColor(pal.accent)
                                        Text(z.pinyin).font(.caption).foregroundColor(pal.inkMuted)
                                    }
                                    Text(z.definition).font(.system(size: 13)).foregroundColor(pal.ink)
                                }
                                .frame(maxWidth: .infinity, alignment: .leading)
                                .padding(14)
                                .background(pal.card)
                                .overlay(RoundedRectangle(cornerRadius: 14).stroke(pal.cardBorder, lineWidth: 1))
                                .cornerRadius(14)
                            }
                        }.padding(14)
                    }
                }
            }
        }
    }

    private func ziciMiZiGeCard(_ zc: Zici, pal: ManJuanPalette) -> some View {
        let chars = Array(zc.term)
        let pys = zc.pinyin.split(separator: " ").map(String.init)
        return VStack(spacing: 16) {
            HStack(spacing: 18) {
                ForEach(Array(chars.enumerated()), id: \.offset) { idx, ch in
                    VStack(spacing: 6) {
                        Text(idx < pys.count ? pys[idx] : "")
                            .font(.system(size: 12))
                            .foregroundColor(pal.inkMuted)
                        ZStack {
                            if let miPath = Bundle.main.path(forResource: "mizige", ofType: "png"),
                               let miImg = UIImage(contentsOfFile: miPath) {
                                Image(uiImage: miImg).resizable().scaledToFill()
                            } else {
                                Rectangle().stroke(pal.inkMuted.opacity(0.35), lineWidth: 1)
                            }
                            Text(String(ch))
                                .font(settings.font.swiftUIFont(size: 22))
                                .fontWeight(.bold)
                                .foregroundColor(pal.ink)
                        }
                        .frame(width: 46, height: 46)
                    }
                }
            }
            Text(zc.definition)
                .font(settings.font.swiftUIFont(size: 15))
                .foregroundColor(pal.ink)
                .lineSpacing(6)
                .frame(maxWidth: .infinity, alignment: .leading)
        }
        .padding(20)
        .background(pal.card)
        .overlay(RoundedRectangle(cornerRadius: 16).stroke(pal.cardBorder, lineWidth: 1))
        .cornerRadius(16)
    }

    private func chipStrip(items: [String], selected: Binding<String>, pal: ManJuanPalette) -> some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                Spacer().frame(width: 6)
                ForEach(items, id: \.self) { item in
                    Button {
                        withAnimation(.easeInOut(duration: 0.18)) {
                            selected.wrappedValue = item
                        }
                    } label: {
                        Text(item)
                            .font(.caption)
                            .foregroundColor(selected.wrappedValue == item ? .white : pal.ink)
                            .padding(.horizontal, 12).padding(.vertical, 6)
                            .background(selected.wrappedValue == item ? pal.accent : pal.card)
                            .cornerRadius(14)
                    }
                    .buttonStyle(.plain)
                }
                Spacer().frame(width: 6)
            }.padding(.vertical, 8)
        }
    }

    private func poemCard(_ p: Poem, pal: ManJuanPalette) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack(spacing: 10) {
                AsyncImage(url: URL(string: p.avatarUrl)) { phase in
                    if case .success(let image) = phase {
                        image.resizable().scaledToFill()
                    } else {
                        Text(String(p.author.prefix(1)))
                            .font(.system(size: 13, weight: .medium))
                            .foregroundColor(pal.accent)
                            .frame(maxWidth: .infinity, maxHeight: .infinity)
                            .background(pal.accent.opacity(0.14))
                    }
                }
                .frame(width: 30, height: 30)
                .clipShape(Circle())
                .onTapGesture { openAuthor(of: p) }

                Text(p.author.isEmpty ? "佚名" : p.author)
                    .font(settings.font.swiftUIFont(size: 14))
                    .foregroundColor(pal.ink)

                if !p.dynasty.isEmpty {
                    Text(p.dynasty)
                        .font(.system(size: 11))
                        .foregroundColor(pal.inkMuted)
                        .padding(.horizontal, 8).padding(.vertical, 2)
                        .background(pal.inkMuted.opacity(0.15))
                        .cornerRadius(10)
                }
                Spacer()
                HStack(spacing: 8) {
                    ForEach([("译", "btn_yi_gsw"), ("注", "btn_zhu_gsw"), ("赏", "btn_shang_gsw")], id: \.0) { lbl, imgName in
                        if let path = Bundle.main.path(forResource: imgName, ofType: "png"),
                           let uiImg = UIImage(contentsOfFile: path) {
                            Image(uiImage: uiImg).resizable().scaledToFit().frame(width: 26, height: 26)
                        } else {
                            Text(lbl)
                                .font(.system(size: 11))
                                .foregroundColor(pal.inkMuted)
                                .frame(width: 24, height: 24)
                                .overlay(Circle().stroke(pal.inkMuted.opacity(0.35), lineWidth: 1))
                        }
                    }
                }
            }

            Text(p.title)
                .font(settings.font.swiftUIFont(size: 18))
                .fontWeight(.bold)
                .foregroundColor(pal.ink)

            Text(formatClassicalVerse(p.content))
                .font(settings.font.swiftUIFont(size: 16))
                .foregroundColor(pal.ink)
                .lineSpacing(8)
                .lineLimit(6)

            // 左下角分类标签已按需求隐藏

            Divider().background(pal.cardBorder)

            HStack(spacing: 24) {
                FavHeart(active: FavState.shared.isFav("poem", p.id), pal: pal) {
                    FavState.shared.toggle("poem", p.id, title: p.title, subtitle: "\(p.dynasty)·\(p.author)")
                }
                Button {
                    onPlayAudio(AudioTrack(id: p.id, title: p.title, author: "\(p.dynasty)·\(p.author)", audioUrl: p.audioUrl, fallbackText: p.content))
                } label: {
                    Image(systemName: "speaker.wave.2").foregroundColor(pal.inkMuted)
                }
                Button {
                    ShareCardRenderer.renderAndSave(
                        title: p.title, subtitle: "〔\(p.dynasty)〕\(p.author)", body: p.content,
                        paper: settings.paper, font: settings.font, darkMode: settings.darkMode
                    )
                } label: {
                    Image(systemName: "arrowshape.turn.up.right").foregroundColor(pal.inkMuted)
                }
                Spacer()
                Image(systemName: "ellipsis").foregroundColor(pal.inkMuted)
            }
            .font(.system(size: 15))
            .buttonStyle(.plain)
        }
        .padding(.horizontal, 18)
        .padding(.vertical, 16)
        .background(pal.card)
        .overlay(RoundedRectangle(cornerRadius: 16).stroke(pal.cardBorder, lineWidth: 1))
        .cornerRadius(16)
        .onTapGesture { onOpenPoem(p.id) }
    }

    /// 从列表卡片打开作者详情（本地查无则用卡片上的 id/name 兜底）
    private func openAuthor(of p: Poem) {
        let found = ManJuanDatabase.shared.getAuthors(query: p.author, limit: 1).first
        onOpenAuthor(found ?? Author(id: p.authorId, name: p.author, dynasty: p.dynasty))
    }
}

/// 收藏状态全局共享（列表卡片、详情页、名句卡共用，点击后全局刷新）
final class FavState: ObservableObject {
    static let shared = FavState()
    @Published private var tick = 0

    func isFav(_ type: String, _ id: String) -> Bool {
        _ = tick
        return ManJuanDatabase.shared.isFavorite(itemType: type, itemId: id)
    }

    @discardableResult
    func toggle(_ type: String, _ id: String, title: String, subtitle: String) -> Bool {
        let now = ManJuanDatabase.shared.toggleFavorite(itemType: type, itemId: id, title: title, subtitle: subtitle)
        tick += 1
        return now
    }
}

/// 收藏红心：未收藏空心 → 收藏时弹性放大变朱红实心（参照原作帧动画手感）
struct FavHeart: View {
    let active: Bool
    let pal: ManJuanPalette
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            Image(systemName: active ? "heart.fill" : "heart")
                .foregroundColor(active ? pal.sealRed : pal.inkMuted)
                .scaleEffect(active ? 1.12 : 1.0)
                .animation(.spring(response: 0.3, dampingFraction: 0.5), value: active)
        }
        .buttonStyle(.plain)
    }
}

// MARK: - 诗文详情页（译/注/赏/逐字拼音/划词查字典/无水印分享签/名家听诗）

struct PoemDetailView: View {
    @EnvironmentObject var settings: AppSettingsStore
    @EnvironmentObject var player: PoetryAudioPlayer
    let poemId: String
    let onBack: () -> Void
    var onOpenAuthor: (String, String) -> Void = { _, _ in }

    @State private var poem: Poem?
    @State private var showPinyin = false
    @State private var showYi = true
    @State private var showZhu = true
    @State private var showShang = false
    @State private var lookupMode = false
    @State private var isFav = false
    @State private var savedToast = ""

    @State private var lookupTerm: String?
    @State private var lookupResult: Zici?

    var body: some View {
        let pal = ManJuanPalette.forMode(dark: settings.darkMode)
        VStack(spacing: 0) {
            HStack {
                Button(action: onBack) {
                    Image(systemName: "chevron.left").font(.title3).foregroundColor(pal.ink)
                }
                Text(poem?.title ?? "诗文详情")
                    .font(settings.font.swiftUIFont(size: 18))
                    .foregroundColor(pal.ink)
                    .lineLimit(1)
                Spacer()
                Button {
                    guard let p = poem else { return }
                    if player.isPlaying && player.currentTrack?.id == p.id {
                        player.togglePlayPause()
                    } else {
                        player.playTrack(AudioTrack(id: p.id, title: p.title, author: "\(p.dynasty)·\(p.author)", audioUrl: p.audioUrl, fallbackText: p.content))
                    }
                } label: { Image(systemName: "headphones").foregroundColor(pal.accent) }
                Button {
                    guard let p = poem else { return }
                    ShareCardRenderer.renderAndSave(
                        title: p.title, subtitle: "〔\(p.dynasty)〕\(p.author)", body: p.content,
                        paper: settings.paper, font: settings.font, darkMode: settings.darkMode
                    )
                    savedToast = "已保存无水印诗词分享签至相册"
                } label: { Image(systemName: "square.and.arrow.up").foregroundColor(pal.accent) }
                Button {
                    guard let p = poem else { return }
                    isFav = ManJuanDatabase.shared.toggleFavorite(itemType: "poem", itemId: p.id, title: p.title, subtitle: "\(p.dynasty)·\(p.author)")
                    FavState.shared.toggle("poem", p.id, title: p.title, subtitle: "\(p.dynasty)·\(p.author)")
                } label: { Image(systemName: isFav ? "bookmark.fill" : "bookmark").foregroundColor(isFav ? pal.sealRed : pal.accent) }
            }
            .padding(.horizontal, 14).padding(.vertical, 10)

            HStack(spacing: 8) {
                pill("音", active: showPinyin, pal: pal) { withAnimation(.easeInOut(duration: 0.2)) { showPinyin.toggle() } }
                pill("译", active: showYi, pal: pal) { withAnimation(.easeInOut(duration: 0.2)) { showYi.toggle() } }
                pill("注", active: showZhu, pal: pal) { withAnimation(.easeInOut(duration: 0.2)) { showZhu.toggle() } }
                pill("赏", active: showShang, pal: pal) { withAnimation(.easeInOut(duration: 0.2)) { showShang.toggle() } }
                Spacer()
                pill(lookupMode ? "划词中" : "划词查字", active: lookupMode, pal: pal) { withAnimation(.easeInOut(duration: 0.2)) { lookupMode.toggle() } }
            }.padding(.horizontal, 14).padding(.bottom, 6)

            if !savedToast.isEmpty {
                Text(savedToast).font(.caption).foregroundColor(pal.translateGreen).padding(.bottom, 4)
            }

            ScrollView {
                if let p = poem {
                    VStack(spacing: 14) {
                        VStack(spacing: 10) {
                            Text(p.title).font(settings.font.swiftUIFont(size: settings.fontSize + 4)).foregroundColor(pal.ink)
                                .multilineTextAlignment(.center)
                            // 朝代胶囊 + 可点击诗人（参照原作诗题下的作者行）
                            HStack(spacing: 8) {
                                if !p.dynasty.isEmpty {
                                    Text(p.dynasty)
                                        .font(.system(size: 11))
                                        .foregroundColor(pal.inkMuted)
                                        .padding(.horizontal, 8).padding(.vertical, 2)
                                        .background(pal.inkMuted.opacity(0.15))
                                        .cornerRadius(9)
                                }
                                Text(p.author.isEmpty ? "佚名" : p.author)
                                    .font(.subheadline)
                                    .foregroundColor(pal.accent)
                            }
                            .onTapGesture { if !p.authorId.isEmpty { onOpenAuthor(p.authorId, p.author) } }
                            if lookupMode {
                                Text("点击下方任意字词即查古汉语字典").font(.caption2).foregroundColor(pal.sealRed)
                                let chars = Array(p.content)
                                LazyVGrid(columns: [GridItem(.adaptive(minimum: 32))], spacing: 6) {
                                    ForEach(Array(chars.enumerated()), id: \.offset) { idx, ch in
                                        if ch != "\n" {
                                            Button {
                                                let s = String(ch)
                                                lookupTerm = s
                                                Task {
                                                    if let local = ManJuanDatabase.shared.getZiciExact(s) {
                                                        lookupResult = local
                                                    } else if let remote = await GuwendaoClient.shared.fetchZici(s) {
                                                        ManJuanDatabase.shared.upsertZici(remote)
                                                        lookupResult = remote
                                                    }
                                                }
                                            } label: {
                                                Text(String(ch))
                                                    .font(settings.font.swiftUIFont(size: settings.fontSize))
                                                    .foregroundColor(pal.ink)
                                                    .padding(4)
                                                    .background(pal.accent.opacity(0.08))
                                                    .cornerRadius(4)
                                            }
                                        }
                                    }
                                }
                            } else if showPinyin, let lines = decodePinyin(p.pinyinJson) {
                                VStack(spacing: 10) {
                                    ForEach(Array(lines.enumerated()), id: \.offset) { _, line in
                                        ScrollView(.horizontal, showsIndicators: false) {
                                            HStack(spacing: 6) {
                                                ForEach(Array(line.enumerated()), id: \.offset) { _, pair in
                                                    VStack(spacing: 2) {
                                                        Text(pair.p.isEmpty ? " " : pair.p).font(.system(size: 11)).foregroundColor(pal.accent)
                                                        Text(pair.h).font(settings.font.swiftUIFont(size: settings.fontSize)).foregroundColor(pal.ink)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            } else {
                                // 默认视图也支持点字查词，同时自动按联分行
                                lookupGrid(text: formatClassicalVerse(p.content), pal: pal)
                            }
                        }
                        .frame(maxWidth: .infinity)
                        .padding(18)
                        .background(pal.card)
                        .overlay(RoundedRectangle(cornerRadius: 16).stroke(pal.cardBorder, lineWidth: 1))
                        .cornerRadius(16)

                        if showZhu && !p.annotation.isEmpty {
                            section("词语注释", p.annotation, pal.noteAmber, pal)
                                .transition(.opacity.combined(with: .move(edge: .top)))
                        }
                        if showYi && !p.translation.isEmpty {
                            section("白话译文", p.translation, pal.translateGreen, pal)
                                .transition(.opacity.combined(with: .move(edge: .top)))
                        }
                        if showShang && !p.background.isEmpty {
                            section("创作背景", p.background, pal.ink, pal)
                                .transition(.opacity.combined(with: .move(edge: .top)))
                        }
                        if showShang && !p.appreciation.isEmpty {
                            section("名家赏析", p.appreciation, pal.ink, pal)
                                .transition(.opacity.combined(with: .move(edge: .top)))
                        }
                    }.padding(14)
                } else {
                    ProgressView().tint(pal.accent).padding(40)
                }
            }
        }
        .sheet(isPresented: Binding(get: { lookupTerm != nil }, set: { if !$0 { lookupTerm = nil; lookupResult = nil } })) {
            VStack(alignment: .leading, spacing: 12) {
                HStack {
                    Text(lookupTerm ?? "").font(settings.font.swiftUIFont(size: 24)).foregroundColor(pal.accent)
                    Text(lookupResult?.pinyin ?? "").foregroundColor(pal.inkMuted)
                    Spacer()
                }
                ScrollView {
                    Text(lookupResult?.definition ?? "正在查询古文岛字词典...")
                        .font(.body)
                        .foregroundColor(pal.ink)
                }
            }.padding(20)
        }
        .task {
            let local = ManJuanDatabase.shared.getPoemById(poemId)
            poem = local
            isFav = ManJuanDatabase.shared.isFavorite(itemType: "poem", itemId: poemId)
            if let l = local {
                ManJuanDatabase.shared.recordHistory(itemType: "poem", itemId: l.id, title: l.title, subtitle: "\(l.dynasty)·\(l.author)")
            }
            if local == nil || local?.isFullFetched == false || local?.pinyinJson.isEmpty == true {
                if let fetched = await GuwendaoClient.shared.fetchPoemDetail(id: poemId) {
                    ManJuanDatabase.shared.upsertPoem(fetched)
                    poem = fetched
                    ManJuanDatabase.shared.recordHistory(itemType: "poem", itemId: fetched.id, title: fetched.title, subtitle: "\(fetched.dynasty)·\(fetched.author)")
                }
            }
        }
    }

    private func decodePinyin(_ json: String) -> [[PinyinChar]]? {
        guard let data = json.data(using: .utf8) else { return nil }
        return try? JSONDecoder().decode([[PinyinChar]].self, from: data)
    }

    /// 逐字可点查词网格：默认视图与划词模式共用（参照原作划词即查交互）
    private func lookupGrid(text: String, pal: ManJuanPalette) -> some View {
        let chars = Array(text)
        return LazyVGrid(columns: [GridItem(.adaptive(minimum: 30))], spacing: 4) {
            ForEach(Array(chars.enumerated()), id: \.offset) { idx, ch in
                if ch == "\n" {
                    Spacer().frame(height: 6)
                } else if " ，。！？；、…—：·「」『』“”《》（）(),.;:!?".contains(ch) {
                    Text(String(ch)).font(settings.font.swiftUIFont(size: settings.fontSize)).foregroundColor(pal.ink)
                } else {
                    Button {
                        lookupTerm = String(ch)
                        Task {
                            if let local = ManJuanDatabase.shared.getZiciExact(String(ch)) {
                                lookupResult = local
                            } else if let remote = await GuwendaoClient.shared.fetchZici(String(ch)) {
                                ManJuanDatabase.shared.upsertZici(remote)
                                lookupResult = remote
                            }
                        }
                    } label: {
                        Text(String(ch))
                            .font(settings.font.swiftUIFont(size: settings.fontSize))
                            .foregroundColor(pal.ink)
                            .padding(3)
                    }
                    .buttonStyle(.plain)
                }
            }
        }
    }

    private func pill(_ text: String, active: Bool, pal: ManJuanPalette, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Text(text).font(.caption)
                .foregroundColor(active ? .white : pal.ink)
                .padding(.horizontal, 12).padding(.vertical, 5)
                .background(active ? pal.accent : pal.card)
                .cornerRadius(14)
        }
    }

    private func section(_ title: String, _ body: String, _ color: Color, _ pal: ManJuanPalette) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            Text(title).font(settings.font.swiftUIFont(size: 15)).foregroundColor(pal.accent)
            Text(body).font(settings.font.swiftUIFont(size: settings.fontSize - 2)).foregroundColor(color).lineSpacing(7)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(16)
        .background(pal.card)
        .overlay(RoundedRectangle(cornerRadius: 14).stroke(pal.cardBorder, lineWidth: 1))
        .cornerRadius(14)
    }
}

// MARK: - 古籍分卷阅读器

struct BookReaderView: View {
    @EnvironmentObject var settings: AppSettingsStore
    @EnvironmentObject var player: PoetryAudioPlayer
    let book: Book
    let initialChapterId: String?
    let onBack: () -> Void

    @State private var chapters: [BookChapter] = []
    @State private var intro: String = ""
    @State private var activeChapter: BookChapter?
    @State private var showTrans = true
    @State private var downloadTip = ""

    var body: some View {
        let pal = ManJuanPalette.forMode(dark: settings.darkMode)
        VStack(spacing: 0) {
            HStack {
                Button {
                    if activeChapter != nil { activeChapter = nil } else { onBack() }
                } label: { Image(systemName: "chevron.left").font(.title3).foregroundColor(pal.ink) }
                Text(activeChapter?.title ?? book.title).font(settings.font.swiftUIFont(size: 18)).foregroundColor(pal.ink).lineLimit(1)
                Spacer()
                if activeChapter == nil {
                    Button {
                        Task {
                            for (idx, ch) in chapters.enumerated() {
                                downloadTip = "缓存中 \(idx + 1)/\(chapters.count)..."
                                if !ch.isFullFetched {
                                    let fetched = await GuwendaoClient.shared.fetchBookChapter(bookId: book.id, chapter: ch)
                                    ManJuanDatabase.shared.upsertBookChapter(fetched)
                                }
                            }
                            ManJuanDatabase.shared.upsertBookMeta(bookId: book.id, intro: intro, chapterCount: chapters.count, isCached: true)
                            chapters = ManJuanDatabase.shared.getBookChapters(bookId: book.id)
                            downloadTip = "整书离线缓存完成"
                        }
                    } label: { Image(systemName: "icloud.and.arrow.down").foregroundColor(pal.accent) }
                } else {
                    Button {
                        guard let ch = activeChapter else { return }
                        player.playTrack(AudioTrack(id: ch.id, title: "\(book.title)·\(ch.title)", author: book.category, audioUrl: ch.audioUrl, fallbackText: ch.content))
                    } label: { Image(systemName: "headphones").foregroundColor(pal.accent) }
                }
            }.padding(14)

            if !downloadTip.isEmpty { Text(downloadTip).font(.caption).foregroundColor(pal.translateGreen) }

            if let ch = activeChapter {
                ScrollView {
                    VStack(alignment: .leading, spacing: 14) {
                        Button(showTrans ? "隐藏译文" : "显示译文") { showTrans.toggle() }
                            .font(.caption).foregroundColor(pal.accent)
                        Text(ch.content.isEmpty ? "加载中..." : ch.content)
                            .font(settings.font.swiftUIFont(size: settings.fontSize))
                            .foregroundColor(pal.ink).lineSpacing(10)
                            .padding(16).background(pal.card).cornerRadius(14)
                        if showTrans && !ch.translation.isEmpty {
                            Text(ch.translation)
                                .font(settings.font.swiftUIFont(size: settings.fontSize - 2))
                                .foregroundColor(pal.translateGreen).lineSpacing(8)
                                .padding(16).background(pal.card).cornerRadius(14)
                        }
                    }.padding(14)
                }
            } else {
                ScrollView {
                    LazyVStack(spacing: 10) {
                        if !intro.isEmpty {
                            Text(intro).font(.caption).foregroundColor(pal.ink).padding(14).background(pal.card).cornerRadius(14)
                        }
                        ForEach(chapters) { ch in
                            HStack {
                                Text(ch.title).font(settings.font.swiftUIFont(size: 15)).foregroundColor(pal.ink)
                                Spacer()
                                Text(ch.isFullFetched ? "已离线" : "在线").font(.caption2).foregroundColor(ch.isFullFetched ? pal.translateGreen : pal.inkMuted)
                            }
                            .padding(14).background(pal.card).cornerRadius(12)
                            .onTapGesture { openChapter(ch) }
                        }
                    }.padding(14)
                }
            }
        }
        .task {
            intro = book.intro
            let local = ManJuanDatabase.shared.getBookChapters(bookId: book.id)
            if local.isEmpty {
                let (fIntro, fChs) = await GuwendaoClient.shared.fetchBookToc(bookId: book.id)
                fChs.forEach { ManJuanDatabase.shared.upsertBookChapter($0) }
                ManJuanDatabase.shared.upsertBookMeta(bookId: book.id, intro: fIntro, chapterCount: fChs.count, isCached: false)
                intro = fIntro
                chapters = fChs
            } else {
                chapters = local
            }
            if let cid = initialChapterId, let target = chapters.first(where: { $0.id == cid }) {
                openChapter(target)
            }
        }
    }

    private func openChapter(_ ch: BookChapter) {
        activeChapter = ch
        ManJuanDatabase.shared.saveBookProgress(bookId: book.id, chapterId: ch.id, chapterTitle: ch.title)
        if !ch.isFullFetched {
            Task {
                let fetched = await GuwendaoClient.shared.fetchBookChapter(bookId: book.id, chapter: ch)
                ManJuanDatabase.shared.upsertBookChapter(fetched)
                chapters = ManJuanDatabase.shared.getBookChapters(bookId: book.id)
                activeChapter = fetched
            }
        }
    }
}

// MARK: - 作者详情

struct AuthorDetailView: View {
    @EnvironmentObject var settings: AppSettingsStore
    let author: Author
    let onBack: () -> Void
    let onOpenPoem: (String) -> Void
    @State private var bio: String = ""
    @State private var avatarUrl: String = ""

    var body: some View {
        let pal = ManJuanPalette.forMode(dark: settings.darkMode)
        let poems = ManJuanDatabase.shared.getPoemsByAuthor(author.name)
        VStack(spacing: 0) {
            HStack {
                Button(action: onBack) { Image(systemName: "chevron.left").font(.title3).foregroundColor(pal.ink) }
                    .buttonStyle(.plain)
                Text(author.name).font(settings.font.swiftUIFont(size: 20)).foregroundColor(pal.ink)
                if !author.dynasty.isEmpty {
                    Text(author.dynasty)
                        .font(.system(size: 11))
                        .foregroundColor(pal.inkMuted)
                        .padding(.horizontal, 8).padding(.vertical, 2)
                        .background(pal.inkMuted.opacity(0.15))
                        .cornerRadius(9)
                }
                Spacer()
            }.padding(14)
            ScrollView {
                VStack(alignment: .leading, spacing: 12) {
                    // 人物小传卡片：头像居左 + 小传（参照原作作者详情页）
                    HStack(alignment: .top, spacing: 14) {
                        AsyncImage(url: URL(string: avatarUrl)) { phase in
                            if case .success(let image) = phase {
                                image.resizable().scaledToFill()
                            } else {
                                Text(String(author.name.prefix(1)))
                                    .font(settings.font.swiftUIFont(size: 20))
                                    .foregroundColor(pal.accent)
                                    .frame(maxWidth: .infinity, maxHeight: .infinity)
                                    .background(pal.accent.opacity(0.16))
                            }
                        }
                        .frame(width: 52, height: 52)
                        .clipShape(Circle())

                        VStack(alignment: .leading, spacing: 6) {
                            Text("人物小传").font(.system(size: 13, weight: .bold)).foregroundColor(pal.accent)
                            Text(bio.isEmpty ? "暂无简介" : bio)
                                .font(settings.font.swiftUIFont(size: 15)).foregroundColor(pal.ink).lineSpacing(7)
                        }
                    }
                    .padding(16).background(pal.card)
                    .overlay(RoundedRectangle(cornerRadius: 14).stroke(pal.cardBorder, lineWidth: 1))
                    .cornerRadius(14)

                    Text("本地收录名篇 (\(poems.count))").font(.system(size: 13, weight: .bold)).foregroundColor(pal.accent)
                    if poems.isEmpty {
                        Text("本地尚未收录该作者名篇，联网解析古文岛后可入库阅读。")
                            .font(.caption).foregroundColor(pal.inkMuted).padding(.vertical, 8)
                    }
                    ForEach(poems) { p in
                        HStack {
                            Text(p.title).font(settings.font.swiftUIFont(size: 16)).foregroundColor(pal.ink)
                            Spacer()
                            Text("赏读 ›").font(.caption).foregroundColor(pal.accent)
                        }.padding(14).background(pal.card)
                            .overlay(RoundedRectangle(cornerRadius: 12).stroke(pal.cardBorder, lineWidth: 1))
                            .cornerRadius(12)
                        .onTapGesture { onOpenPoem(p.id) }
                    }
                }.padding(14)
            }
        }
        .task {
            bio = author.bio
            avatarUrl = author.avatarUrl
            if !author.isFullFetched, let (fBio, fImg) = await GuwendaoClient.shared.fetchAuthorDetail(id: author.id) {
                ManJuanDatabase.shared.updateAuthorDetail(id: author.id, bio: fBio, avatarUrl: fImg)
                bio = fBio
                avatarUrl = fImg
            }
        }
    }
}

// MARK: - Tab 2: 听诗

struct ListenTabView: View {
    @EnvironmentObject var settings: AppSettingsStore
    @EnvironmentObject var player: PoetryAudioPlayer

    var body: some View {
        let pal = ManJuanPalette.forMode(dark: settings.darkMode)
        let poems = ManJuanDatabase.shared.getPoemsWithAudio(limit: 50)
        let tracks = (poems.isEmpty ? ManJuanDatabase.shared.getPoems(limit: 30) : poems).map {
            AudioTrack(id: $0.id, title: $0.title, author: "\($0.dynasty)·\($0.author)", audioUrl: $0.audioUrl.isEmpty ? $0.appreciationAudioUrl : $0.audioUrl, fallbackText: $0.content)
        }
        VStack(alignment: .leading, spacing: 14) {
            Text("名家听诗").font(settings.font.swiftUIFont(size: 20)).foregroundColor(pal.ink)
            VStack(spacing: 10) {
                Text(player.current?.title ?? "选择诗目开始听诗").font(settings.font.swiftUIFont(size: 19)).foregroundColor(pal.ink)
                    .multilineTextAlignment(.center)
                Text(player.current?.author ?? "优先名家 MP3，无录音自动系统朗读").font(.caption).foregroundColor(pal.inkMuted)
                Text(player.statusText).font(.caption2).foregroundColor(pal.accent)
                // 播放进度条与时间（TTS 模式无时长，隐藏进度条）
                if !player.isTtsMode && player.durationSec > 0 {
                    HStack {
                        Text(Self.fmt(player.positionSec)).font(.system(size: 11)).foregroundColor(pal.inkMuted)
                        ProgressView(value: Double(min(player.positionSec, player.durationSec)), total: Double(player.durationSec))
                            .accentColor(pal.accent)
                        Text(Self.fmt(player.durationSec)).font(.system(size: 11)).foregroundColor(pal.inkMuted)
                    }
                } else if player.isTtsMode {
                    Text("系统语音连播中（无进度条）").font(.system(size: 11)).foregroundColor(pal.inkMuted)
                }
                HStack(spacing: 28) {
                    Button { player.playPrev() } label: { Image(systemName: "backward.fill").font(.title2).foregroundColor(pal.ink) }
                        .buttonStyle(.plain)
                    Button {
                        if player.current == nil, let first = tracks.first { player.playTrack(first, queue: tracks) }
                        else { player.togglePlayPause() }
                    } label: {
                        Image(systemName: player.isPlaying ? "pause.circle.fill" : "play.circle.fill")
                            .font(.system(size: 50)).foregroundColor(pal.accent)
                    }
                    .buttonStyle(.plain)
                    Button { player.playNext() } label: { Image(systemName: "forward.fill").font(.title2).foregroundColor(pal.ink) }
                        .buttonStyle(.plain)
                }
                Button("语速 \(String(format: "%.2g", player.speed))x") { player.cycleSpeed() }
                    .font(.caption).foregroundColor(pal.accent)
                    .buttonStyle(.plain)
            }
            .frame(maxWidth: .infinity).padding(18).background(pal.card).cornerRadius(18)

            ScrollView {
                LazyVStack(spacing: 8) {
                    ForEach(tracks) { tr in
                        HStack {
                            VStack(alignment: .leading) {
                                Text(tr.title).font(settings.font.swiftUIFont(size: 15)).foregroundColor(pal.ink)
                                Text(tr.author).font(.caption2).foregroundColor(pal.inkMuted)
                            }
                            Spacer()
                            Text(tr.audioUrl.isEmpty ? "TTS" : "名家 MP3").font(.caption2).foregroundColor(pal.accent)
                        }.padding(12)
                            .background(player.current?.id == tr.id ? pal.accent.opacity(0.14) : pal.card)
                            .overlay(RoundedRectangle(cornerRadius: 12).stroke(player.current?.id == tr.id ? pal.accent.opacity(0.5) : pal.cardBorder, lineWidth: 1))
                            .cornerRadius(12)
                            .onTapGesture { player.playTrack(tr, queue: tracks) }
                    }
                }
            }
            .padding(.bottom, 24)
        }.padding(16)
    }

    static func fmt(_ sec: Int) -> String {
        String(format: "%d:%02d", sec / 60, sec % 60)
    }
}

// MARK: - Tab 3: 书架

struct ShelfTabView: View {
    @EnvironmentObject var settings: AppSettingsStore
    let onOpenPoem: (String) -> Void
    let onResumeBook: (String, String) -> Void

    @State private var activeFolder = "default"
    @State private var newFolderName = ""
    @State private var refreshTick = 0

    var body: some View {
        let pal = ManJuanPalette.forMode(dark: settings.darkMode)
        let _ = refreshTick
        let folders = ManJuanDatabase.shared.getFolders()
        let favs = ManJuanDatabase.shared.getFavorites(folderId: activeFolder)
        let progs = ManJuanDatabase.shared.getBookProgressList()
        let history = ManJuanDatabase.shared.getHistory(limit: 15)

        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                Text("我的书架").font(settings.font.swiftUIFont(size: 20)).foregroundColor(pal.ink)
                if !progs.isEmpty {
                    Text("在读古籍").font(.caption.bold()).foregroundColor(pal.accent)
                    ForEach(progs) { p in
                        HStack {
                            VStack(alignment: .leading) {
                                Text(p.bookTitle).font(settings.font.swiftUIFont(size: 16)).foregroundColor(pal.ink)
                                Text("读至：\(p.chapterTitle)").font(.caption).foregroundColor(pal.inkMuted)
                            }
                            Spacer()
                            Text("续读 ›").font(.caption).foregroundColor(pal.accent)
                        }.padding(14).background(pal.card).cornerRadius(12)
                        .onTapGesture { onResumeBook(p.bookId, p.chapterId) }
                    }
                }
                HStack {
                    TextField("新建诗单名...", text: $newFolderName).textFieldStyle(.roundedBorder)
                    Button("新建") {
                        if !newFolderName.isEmpty {
                            activeFolder = ManJuanDatabase.shared.createFolder(name: newFolderName)
                            newFolderName = ""
                            refreshTick += 1
                        }
                    }.foregroundColor(pal.accent)
                }
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 8) {
                        ForEach(folders) { f in
                            Button("\(f.name) (\(f.count))") { activeFolder = f.id }
                                .font(.caption)
                                .foregroundColor(activeFolder == f.id ? .white : pal.ink)
                                .padding(.horizontal, 12).padding(.vertical, 6)
                                .background(activeFolder == f.id ? pal.accent : pal.card).cornerRadius(14)
                        }
                    }
                }
                ForEach(favs) { fav in
                    HStack {
                        VStack(alignment: .leading) {
                            Text(fav.title).font(settings.font.swiftUIFont(size: 15)).foregroundColor(pal.ink)
                            Text(fav.subtitle).font(.caption).foregroundColor(pal.inkMuted)
                        }
                        Spacer()
                        Text("赏读 ›").font(.caption).foregroundColor(pal.accent)
                    }.padding(12).background(pal.card).cornerRadius(12)
                    .onTapGesture { if fav.itemType == "poem" { onOpenPoem(fav.itemId) } }
                }
                if !history.isEmpty {
                    Text("最近足迹").font(.caption.bold()).foregroundColor(pal.accent)
                    ForEach(history) { h in
                        HStack {
                            Text(h.title).font(settings.font.swiftUIFont(size: 14)).foregroundColor(pal.ink)
                            Spacer()
                            Text(h.subtitle).font(.caption2).foregroundColor(pal.inkMuted)
                        }.padding(10).background(pal.card.opacity(0.75)).cornerRadius(10)
                        .onTapGesture { if h.itemType == "poem" { onOpenPoem(h.itemId) } }
                    }
                }
            }.padding(16)
        }
    }
}

// MARK: - Tab 4: 我的（3 套书刻字体 + 9 套信纸 + WebDAV 同步 + 剪贴板导入导出）

struct MineTabView: View {
    @EnvironmentObject var settings: AppSettingsStore

    var body: some View {
        let pal = ManJuanPalette.forMode(dark: settings.darkMode)
        let curVer = Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String ?? "1.1.3"

        NavigationView {
            ScrollView {
                VStack(alignment: .leading, spacing: 18) {
                    Text("我的")
                        .font(settings.font.swiftUIFont(size: 24))
                        .bold()
                        .foregroundColor(pal.ink)

                    // 分组 1：阅读与外观
                    VStack(alignment: .leading, spacing: 6) {
                        Text("阅读与外观")
                            .font(.caption)
                            .foregroundColor(pal.inkMuted)
                            .padding(.leading, 4)

                        VStack(spacing: 0) {
                            Toggle(isOn: $settings.darkMode) {
                                VStack(alignment: .leading, spacing: 2) {
                                    Text("墨韵夜间模式").font(.body).foregroundColor(pal.ink)
                                    Text("低饱和暗色护眼底板").font(.caption).foregroundColor(pal.inkMuted)
                                }
                            }
                            .tint(pal.accent)
                            .onChange(of: settings.darkMode) { _ in WidgetCenter.shared.reloadAllTimelines() }
                            .padding(.horizontal, 16)
                            .padding(.vertical, 12)

                            Divider().padding(.horizontal, 16)

                            NavigationLink(destination: FontSizeSettingsView()) {
                                MineNavRowLabel(title: "正文字号", subtitle: nil, trailing: "\(Int(settings.fontSize)) pt", pal: pal)
                            }

                            Divider().padding(.horizontal, 16)

                            NavigationLink(destination: FontSettingsView()) {
                                MineNavRowLabel(title: "书刻字体", subtitle: nil, trailing: settings.font.displayName, pal: pal)
                            }

                            Divider().padding(.horizontal, 16)

                            NavigationLink(destination: PaperThemeSettingsView()) {
                                MineNavRowLabel(title: "古风山水信纸", subtitle: nil, trailing: settings.paper.displayName, pal: pal)
                            }
                        }
                        .background(pal.card)
                        .cornerRadius(16)
                    }

                    // 分组 2：数据与离线
                    VStack(alignment: .leading, spacing: 6) {
                        Text("数据与离线")
                            .font(.caption)
                            .foregroundColor(pal.inkMuted)
                            .padding(.leading, 4)

                        VStack(spacing: 0) {
                            NavigationLink(destination: SyncSettingsView()) {
                                MineNavRowLabel(title: "跨端同步", subtitle: "WebDAV / 剪贴板 JSON", trailing: nil, pal: pal)
                            }
                        }
                        .background(pal.card)
                        .cornerRadius(16)
                    }

                    // 分组 3：关于
                    VStack(spacing: 0) {
                        NavigationLink(destination: AboutSettingsView()) {
                            MineNavRowLabel(title: "关于漫卷", subtitle: nil, trailing: "v\(curVer)", pal: pal)
                        }
                    }
                    .background(pal.card)
                    .cornerRadius(16)
                }
                .padding(16)
            }
            .background(pal.bgFallback.ignoresSafeArea())
            .navigationBarHidden(true)
        }
        .navigationViewStyle(.stack)
    }
}

private struct MineNavRowLabel: View {
    let title: String
    let subtitle: String?
    let trailing: String?
    let pal: ManJuanPalette

    var body: some View {
        HStack(spacing: 8) {
            VStack(alignment: .leading, spacing: 2) {
                Text(title).font(.body).foregroundColor(pal.ink)
                if let subtitle = subtitle, !subtitle.isEmpty {
                    Text(subtitle).font(.caption).foregroundColor(pal.inkMuted)
                }
            }
            Spacer()
            if let trailing = trailing, !trailing.isEmpty {
                Text(trailing).font(.subheadline).foregroundColor(pal.inkMuted)
            }
            Image(systemName: "chevron.right")
                .font(.caption.weight(.semibold))
                .foregroundColor(pal.inkMuted)
        }
        .padding(.horizontal, 16)
        .padding(.vertical, 13)
        .contentShape(Rectangle())
    }
}

private struct FontSizeSettingsView: View {
    @EnvironmentObject var settings: AppSettingsStore

    var body: some View {
        let pal = ManJuanPalette.forMode(dark: settings.darkMode)
        ScrollView {
            VStack(spacing: 14) {
                VStack(spacing: 8) {
                    Text("实时字号预览").font(.caption).foregroundColor(pal.inkMuted)
                    Text("海内存知己，天涯若比邻。")
                        .font(settings.font.swiftUIFont(size: settings.fontSize))
                        .foregroundColor(pal.ink)
                }
                .frame(maxWidth: .infinity)
                .padding(16)
                .background(pal.card)
                .cornerRadius(16)

                VStack(alignment: .leading, spacing: 8) {
                    HStack {
                        Text("正文字号").font(.body).foregroundColor(pal.ink)
                        Spacer()
                        Text("\(Int(settings.fontSize)) pt").font(.subheadline.bold()).foregroundColor(pal.accent)
                    }
                    Slider(value: $settings.fontSize, in: 15...26, step: 1)
                        .tint(pal.accent)
                }
                .padding(16)
                .background(pal.card)
                .cornerRadius(16)
            }
            .padding(16)
        }
        .background(pal.bgFallback.ignoresSafeArea())
        .navigationTitle("正文字号")
        .navigationBarTitleDisplayMode(.inline)
    }
}

private struct FontSettingsView: View {
    @EnvironmentObject var settings: AppSettingsStore

    var body: some View {
        let pal = ManJuanPalette.forMode(dark: settings.darkMode)
        ScrollView {
            VStack(spacing: 14) {
                VStack(spacing: 6) {
                    Text("实时排版预览").font(.caption).foregroundColor(pal.inkMuted)
                    Text("床前明月光，疑是地上霜。")
                        .font(settings.font.swiftUIFont(size: 18))
                        .foregroundColor(pal.ink)
                    Text("举头望明月，低头思故乡。")
                        .font(settings.font.swiftUIFont(size: 14))
                        .foregroundColor(pal.inkMuted)
                }
                .frame(maxWidth: .infinity)
                .padding(16)
                .background(pal.card)
                .cornerRadius(16)

                VStack(spacing: 0) {
                    ForEach(Array(CalligraphyFont.allCases.enumerated()), id: \.element.id) { idx, f in
                        Button {
                            settings.font = f
                            WidgetCenter.shared.reloadAllTimelines()
                        } label: {
                            HStack {
                                Text(f.displayName).font(.body).foregroundColor(pal.ink)
                                Spacer()
                                if settings.font == f {
                                    Image(systemName: "checkmark")
                                        .font(.body.weight(.semibold))
                                        .foregroundColor(pal.accent)
                                }
                            }
                            .padding(.horizontal, 16)
                            .padding(.vertical, 14)
                            .background(settings.font == f ? pal.accent.opacity(0.08) : Color.clear)
                        }
                        if idx < CalligraphyFont.allCases.count - 1 {
                            Divider().padding(.horizontal, 16)
                        }
                    }
                }
                .background(pal.card)
                .cornerRadius(16)
            }
            .padding(16)
        }
        .background(pal.bgFallback.ignoresSafeArea())
        .navigationTitle("书刻字体")
        .navigationBarTitleDisplayMode(.inline)
    }
}

private struct PaperThemeSettingsView: View {
    @EnvironmentObject var settings: AppSettingsStore
    private let columns = [GridItem(.flexible(), spacing: 10), GridItem(.flexible(), spacing: 10), GridItem(.flexible(), spacing: 10)]

    var body: some View {
        let pal = ManJuanPalette.forMode(dark: settings.darkMode)
        ScrollView {
            LazyVGrid(columns: columns, spacing: 10) {
                ForEach(PaperTheme.allCases) { p in
                    let active = settings.paper == p
                    Button {
                        settings.paper = p
                        WidgetCenter.shared.reloadAllTimelines()
                    } label: {
                        VStack(spacing: 4) {
                            Text(p.displayName)
                                .font(.subheadline.weight(.semibold))
                                .foregroundColor(active ? .white : pal.ink)
                            Text(active ? "使用中" : "昼夜主题")
                                .font(.caption2)
                                .foregroundColor(active ? .white.opacity(0.85) : pal.inkMuted)
                        }
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 16)
                        .background(active ? pal.accent : pal.card)
                        .cornerRadius(14)
                    }
                }
            }
            .padding(16)
        }
        .background(pal.bgFallback.ignoresSafeArea())
        .navigationTitle("古风山水信纸")
        .navigationBarTitleDisplayMode(.inline)
    }
}

private struct SyncSettingsView: View {
    @EnvironmentObject var settings: AppSettingsStore
    @State private var syncMsg = ""

    var body: some View {
        let pal = ManJuanPalette.forMode(dark: settings.darkMode)
        ScrollView {
            VStack(spacing: 14) {
                VStack(alignment: .leading, spacing: 10) {
                    Text("WebDAV 云端同步（NAS / 坚果云）").font(.subheadline.bold()).foregroundColor(pal.ink)
                    TextField("WebDAV 目录地址", text: $settings.webDavUrl).textFieldStyle(.roundedBorder)
                    HStack {
                        TextField("账号", text: $settings.webDavUser).textFieldStyle(.roundedBorder)
                        SecureField("密码", text: $settings.webDavPassword).textFieldStyle(.roundedBorder)
                    }
                    HStack {
                        Button("上传同步") {
                            Task {
                                syncMsg = await GuwendaoClient.shared.uploadWebDav(
                                    baseUrl: settings.webDavUrl, user: settings.webDavUser, pass: settings.webDavPassword,
                                    json: ManJuanDatabase.shared.exportUserDataJson()
                                )
                            }
                        }.buttonStyle(.borderedProminent).tint(pal.accent)
                        Button("拉取合并") {
                            Task {
                                let res = await GuwendaoClient.shared.downloadWebDav(
                                    baseUrl: settings.webDavUrl, user: settings.webDavUser, pass: settings.webDavPassword
                                )
                                switch res {
                                case .success(let json):
                                    let (f, p) = ManJuanDatabase.shared.importUserDataJson(json)
                                    syncMsg = "已同步合并：\(f) 条收藏、\(p) 条古籍进度"
                                case .failure(let err):
                                    syncMsg = err.localizedDescription
                                }
                            }
                        }.buttonStyle(.bordered)
                    }
                }
                .padding(16)
                .background(pal.card)
                .cornerRadius(16)

                VStack(alignment: .leading, spacing: 10) {
                    Text("剪贴板 JSON 速传").font(.subheadline.bold()).foregroundColor(pal.ink)
                    Text("适合无 WebDAV 时在 iPhone / Android 间快速迁移书架与阅读进度。").font(.caption).foregroundColor(pal.inkMuted)
                    HStack {
                        Button("导出到剪贴板") {
                            UIPasteboard.general.string = ManJuanDatabase.shared.exportUserDataJson()
                            syncMsg = "已复制漫卷同步 JSON 至剪贴板"
                        }.buttonStyle(.bordered)
                        Spacer()
                        Button("从剪贴板导入") {
                            let str = UIPasteboard.general.string ?? ""
                            if str.contains("manjuan-sync-v1") {
                                let (f, p) = ManJuanDatabase.shared.importUserDataJson(str)
                                syncMsg = "已导入 \(f) 条收藏、\(p) 条进度"
                            } else {
                                syncMsg = "剪贴板无有效同步数据"
                            }
                        }.buttonStyle(.bordered)
                    }
                }
                .padding(16)
                .background(pal.card)
                .cornerRadius(16)

                if !syncMsg.isEmpty {
                    Text(syncMsg).font(.caption).foregroundColor(pal.translateGreen)
                }
            }
            .padding(16)
        }
        .background(pal.bgFallback.ignoresSafeArea())
        .navigationTitle("跨端同步")
        .navigationBarTitleDisplayMode(.inline)
    }
}

private struct AboutSettingsView: View {
    @EnvironmentObject var settings: AppSettingsStore
    @State private var updateMsg = ""
    @State private var checkingUpdate = false

    var body: some View {
        let pal = ManJuanPalette.forMode(dark: settings.darkMode)
        let curVer = Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String ?? "1.1.3"

        ScrollView {
            VStack(spacing: 14) {
                VStack(spacing: 10) {
                    Text("卷")
                        .font(.title2.bold())
                        .foregroundColor(.white)
                        .frame(width: 52, height: 52)
                        .background(pal.accent)
                        .cornerRadius(14)
                    Text("漫卷 ManJuan").font(.headline).foregroundColor(pal.ink)
                    Text("当前版本 v\(curVer)").font(.caption).foregroundColor(pal.inkMuted)
                    HStack(spacing: 12) {
                        Button(checkingUpdate ? "检查中..." : "检查更新") {
                            checkingUpdate = true
                            updateMsg = "正在检查更新..."
                            Task {
                                let tag = await GuwendaoClient.shared.checkLatestVersion(repoSlug: "Bart222333/ManJuan")
                                let clean = tag.replacingOccurrences(of: "v", with: "")
                                if tag == "已是最新版本" || clean == curVer {
                                    updateMsg = "当前 v\(curVer) 已是最新版本"
                                } else {
                                    updateMsg = "发现新版本：\(tag)"
                                }
                                checkingUpdate = false
                            }
                        }
                        .buttonStyle(.borderedProminent).tint(pal.accent)
                        .disabled(checkingUpdate)

                        Button("打开发布页") {
                            if let url = URL(string: "https://github.com/Bart222333/ManJuan/releases") {
                                UIApplication.shared.open(url)
                            }
                        }.buttonStyle(.bordered)
                    }
                    .padding(.top, 6)
                    if !updateMsg.isEmpty {
                        Text(updateMsg).font(.caption).foregroundColor(pal.translateGreen)
                    }
                }
                .frame(maxWidth: .infinity)
                .padding(20)
                .background(pal.card)
                .cornerRadius(16)
            }
            .padding(16)
        }
        .background(pal.bgFallback.ignoresSafeArea())
        .navigationTitle("关于漫卷")
        .navigationBarTitleDisplayMode(.inline)
    }
}
