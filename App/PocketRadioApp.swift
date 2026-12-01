import SwiftUI
import WidgetKit

@main struct PocketRadioApp: App {
  var body: some Scene { WindowGroup { SettingsView() } }
}

private struct SettingsView: View {
  @State private var dials = RadioDisplay.read().dials
  @State private var notice = ""
  var body: some View {
    NavigationStack {
      Form {
        ForEach(dials.indices, id: \.self) { index in
          Section("旋钮 \(index + 1)") {
            TextField("频道名称", text: $dials[index].name)
            TextField("旋钮字母或符号", text: $dials[index].letter)
            TextField("HTTPS 节目单地址", text: $dials[index].feed)
              .keyboardType(.URL).autocorrectionDisabled().textInputAutocapitalization(.never)
            Button("试听") {
              guard save() else { return }
              Task {
                do { try await Player.shared.perform(CoveRadioAction.slots[index]); notice = "已选择「\(dials[index].name)」" }
                catch { notice = "无法播放，请检查节目单和音频地址。" }
              }
            }
          }
        }
        Section {
          Button("保存频道") { if save() { notice = "已更新桌面小组件" } }
          if !notice.isEmpty { Text(notice) }
        } footer: { Text("音源留空可试听内置铃音。添加小组件后，轻点旋钮开始播放。") }
      }.navigationTitle("收音机频道")
    }
  }

  private func save() -> Bool {
    for dial in dials {
      guard !dial.name.trimmingCharacters(in: .whitespaces).isEmpty, dial.letter.count == 1 else {
        notice = "请为每个旋钮填写名称和一个字母或符号。"; return false
      }
      if !dial.feed.isEmpty {
        guard let url = URL(string: dial.feed), url.scheme == "https", url.host != nil else {
          notice = "节目单需要完整的 HTTPS 地址。"; return false
        }
      }
    }
    guard let store = RadioDisplay.store, let data = try? JSONEncoder().encode(dials) else { return false }
    store.set(data, forKey: "dials")
    WidgetCenter.shared.reloadTimelines(ofKind: RadioDisplay.kind)
    return true
  }
}
