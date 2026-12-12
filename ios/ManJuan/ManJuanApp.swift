import SwiftUI

@main
struct ManJuanApp: App {
    @StateObject private var settings = AppSettingsStore()
    @StateObject private var player = PoetryAudioPlayer.shared
    @State private var deepLinkPoemId: String?

    var body: some Scene {
        WindowGroup {
            ContentView(deepLinkPoemId: $deepLinkPoemId)
                .environmentObject(settings)
                .environmentObject(player)
                .onOpenURL { url in
                    // 处理 WidgetKit 每日名句小组件点击直达：manjuan://poem/<id>
                    if url.scheme == "manjuan", url.host == "poem" {
                        let pid = url.pathComponents.last ?? ""
                        if !pid.isEmpty {
                            deepLinkPoemId = pid
                        }
                    }
                }
        }
    }
}
