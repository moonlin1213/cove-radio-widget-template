import AVFoundation
import WidgetKit

struct Track: Decodable {
  let title: String
  let url: URL
}

@MainActor final class Player {
  static let shared = Player()
  private let player = AVPlayer()
  private var observation: NSKeyValueObservation?
  private var itemObservation: NSKeyValueObservation?
  private var queue: [Track] = []
  private var index = 0
  private var slot = RadioDisplay.read().slot
  private var generation = 0
  private var loading = false
  private var errorMessage: String?

  private init() {
    observation = player.observe(\.timeControlStatus, options: [.new]) { [weak self] _, _ in
      Task { @MainActor in self?.publish() }
    }
    publish()
  }

  private func publish() {
    let store = RadioDisplay.store
    store?.set(slot, forKey: "slot")
    let title = errorMessage ?? (loading ? "正在读取节目" : (queue.indices.contains(index) ? queue[index].title : "选择频道"))
    store?.set(title, forKey: "title")
    store?.set(player.timeControlStatus == .playing, forKey: "playing")
    store?.set(index > 0 && !loading, forKey: "back")
    store?.set(index + 1 < queue.count && !loading, forKey: "next")
    WidgetCenter.shared.reloadTimelines(ofKind: RadioDisplay.kind)
  }

  private func tracks(for dial: Dial) async throws -> [Track] {
    if dial.feed.isEmpty {
      return try ["Chime", "Moon"].map { name in
        guard let url = Bundle.main.url(forResource: name, withExtension: "wav") else { throw CocoaError(.fileNoSuchFile) }
        return Track(title: name, url: url)
      }
    }
    guard let url = URL(string: dial.feed), url.scheme == "https", url.host != nil else { throw URLError(.badURL) }
    let (data, response) = try await URLSession.shared.data(from: url)
    guard let http = response as? HTTPURLResponse, (200..<300).contains(http.statusCode) else { throw URLError(.badServerResponse) }
    let tracks = try JSONDecoder().decode([Track].self, from: data)
    guard !tracks.isEmpty, tracks.allSatisfy({ !$0.title.isEmpty && $0.url.scheme == "https" && $0.url.host != nil }) else { throw URLError(.cannotParseResponse) }
    return tracks
  }

  private func start() throws {
    let session = AVAudioSession.sharedInstance()
    try session.setCategory(.playback)
    try session.setActive(true)
    let item = AVPlayerItem(url: queue[index].url)
    player.replaceCurrentItem(with: item)
    itemObservation = item.observe(\.status, options: [.new]) { [weak self] item, _ in
      Task { @MainActor in
        guard let self, self.player.currentItem === item, item.status == .failed else { return }
        self.errorMessage = "音频不可用"
        self.publish()
      }
    }
    player.play()
  }

  func perform(_ action: CoveRadioAction) async throws {
    generation += 1
    let request = generation
    defer { if generation == request { publish() } }
    do {
      if let selected = CoveRadioAction.slots.firstIndex(of: action) {
        slot = selected
      } else if action == .toggle, loading || player.rate != 0 {
        loading = false
        player.pause()
        return
      } else if action == .toggle, let item = player.currentItem, item.status != .failed {
        if item.duration.seconds.isFinite && item.currentTime().seconds >= item.duration.seconds - 0.1 {
          await player.seek(to: .zero)
        }
        if generation == request { player.play() }
        return
      } else if action == .previous || action == .next {
        let target = index + (action == .previous ? -1 : 1)
        guard queue.indices.contains(target) else { return }
        index = target
        errorMessage = nil
        try start()
        return
      }
      player.pause()
      player.replaceCurrentItem(with: nil)
      queue = []
      index = 0
      loading = true
      errorMessage = nil
      publish()
      let result = try await tracks(for: RadioDisplay.read().dials[slot])
      guard generation == request else { return }
      queue = result
      loading = false
      try start()
    } catch {
      guard generation == request else { return }
      loading = false
      errorMessage = "请检查音源"
      throw error
    }
  }
}
