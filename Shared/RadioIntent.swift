import AppIntents

enum CoveRadioAction: String, AppEnum {
  case music, news, story, podcast, previous, toggle, next
  static let slots: [Self] = [.music, .news, .story, .podcast]
  static var typeDisplayRepresentation: TypeDisplayRepresentation = "电台操作"
  static var caseDisplayRepresentations: [Self: DisplayRepresentation] = [
    .music: "旋钮一", .news: "旋钮二", .story: "旋钮三", .podcast: "旋钮四",
    .previous: "上一首或上一期", .toggle: "播放或暂停", .next: "下一首或下一期",
  ]
}

struct CoveRadioIntent: AudioPlaybackIntent {
  static var title: LocalizedStringResource = "控制 Cove 电台"
  static var isDiscoverable: Bool = false
  @Parameter(title: "操作") var action: CoveRadioAction
  init() {}
  init(_ action: CoveRadioAction) { self.action = action }

  @MainActor func perform() async throws -> some IntentResult {
    try await performInApp()
    return .result()
  }

  @MainActor private func performInApp() async throws {
    #if RADIO_HOST
      try await Player.shared.perform(action)
    #else
      throw CocoaError(.featureUnsupported)
    #endif
  }
}
