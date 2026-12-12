import AVFoundation
import Foundation

struct AudioTrack: Identifiable, Hashable {
    let id: String
    let title: String
    let author: String
    let audioUrl: String
    let fallbackText: String
}

/// 漫卷 iOS 后台朗读播放器（优先播古文岛名家 MP3，无录音自动回退中文系统 TTS）
final class PoetryAudioPlayer: NSObject, ObservableObject {
    static let shared = PoetryAudioPlayer()

    @Published var current: AudioTrack?
    @Published var isPlaying: Bool = false
    @Published var isTtsMode: Bool = false
    @Published var speed: Float = 1.0
    @Published var playlist: [AudioTrack] = []
    @Published var statusText: String = "未播放"

    private var player: AVPlayer?
    private let synthesizer = AVSpeechSynthesizer()
    private var currentIndex: Int = 0

    override init() {
        super.init()
        configureAudioSession()
    }

    private func configureAudioSession() {
        try? AVAudioSession.sharedInstance().setCategory(.playback, mode: .spokenAudio)
        try? AVAudioSession.sharedInstance().setActive(true)
    }

    func playTrack(_ track: AudioTrack, queue: [AudioTrack] = []) {
        stopInternal()
        let list = queue.isEmpty ? [track] : queue
        playlist = list
        currentIndex = list.firstIndex(where: { $0.id == track.id }) ?? 0
        current = track

        if let url = URL(string: track.audioUrl), !track.audioUrl.isEmpty {
            isTtsMode = false
            let item = AVPlayerItem(url: url)
            player = AVPlayer(playerItem: item)
            player?.playImmediately(atRate: speed)
            isPlaying = true
            statusText = "名家朗读播放中"
            NotificationCenter.default.addObserver(forName: .AVPlayerItemDidPlayToEndTime, object: item, queue: .main) { [weak self] _ in
                self?.playNext()
            }
        } else {
            playViaTts(track)
        }
    }

    private func playViaTts(_ track: AudioTrack) {
        isTtsMode = true
        let utterance = AVSpeechUtterance(string: "\(track.title)，\(track.author)。\(track.fallbackText)")
        utterance.voice = AVSpeechSynthesisVoice(language: "zh-CN")
        utterance.rate = min(max(AVSpeechUtteranceDefaultSpeechRate * speed, 0.35), 0.65)
        synthesizer.speak(utterance)
        isPlaying = true
        statusText = "系统语音朗读中"
    }

    func togglePlayPause() {
        guard let cur = current else { return }
        if isTtsMode {
            if isPlaying {
                synthesizer.pauseSpeaking(at: .word)
                isPlaying = false
                statusText = "已暂停"
            } else if synthesizer.isPaused {
                synthesizer.continueSpeaking()
                isPlaying = true
                statusText = "系统语音朗读中"
            } else {
                playViaTts(cur)
            }
        } else {
            if isPlaying {
                player?.pause()
                isPlaying = false
                statusText = "已暂停"
            } else {
                player?.playImmediately(atRate: speed)
                isPlaying = true
                statusText = "名家朗读播放中"
            }
        }
    }

    func playNext() {
        guard !playlist.isEmpty else { return }
        let idx = (currentIndex + 1) % playlist.count
        playTrack(playlist[idx], queue: playlist)
    }

    func playPrev() {
        guard !playlist.isEmpty else { return }
        let idx = currentIndex - 1 < 0 ? playlist.count - 1 : currentIndex - 1
        playTrack(playlist[idx], queue: playlist)
    }

    func cycleSpeed() {
        let speeds: [Float] = [0.8, 1.0, 1.25, 1.5]
        let next = speeds[((speeds.firstIndex(of: speed) ?? 1) + 1) % speeds.count]
        speed = next
        if isPlaying && !isTtsMode {
            player?.rate = next
        }
    }

    private func stopInternal() {
        player?.pause()
        player = nil
        synthesizer.stopSpeaking(at: .immediate)
        isPlaying = false
    }
}
