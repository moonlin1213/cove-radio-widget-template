import Foundation
import WidgetKit

struct Dial: Codable, Equatable {
  var name: String
  var letter: String
  var feed: String
  static let defaults = ["M", "N", "S", "R"].enumerated().map {
    Dial(name: ["音乐", "晨间", "故事", "播客"][$0.offset], letter: $0.element, feed: "")
  }
}

struct RadioDisplay {
  static let kind = "PocketRadioWidget"
  static let store = UserDefaults(suiteName: Bundle.main.object(forInfoDictionaryKey: "RadioGroup") as? String)
  var dials = Dial.defaults
  var title = "选择频道"
  var subtitle = "POCKET RADIO"
  var playing = false
  var back = false
  var next = false
  var slot = 0
  var illuminatedDial: String? {
    playing ? CoveRadioAction.slots[slot].rawValue : nil
  }
  static func read() -> Self {
    var value = Self()
    if let data = store?.data(forKey: "dials"),
       let decoded = try? JSONDecoder().decode([Dial].self, from: data), decoded.count == 4 {
      value.dials = decoded
    }
    value.slot = min(3, max(0, store?.integer(forKey: "slot") ?? 0))
    value.title = store?.string(forKey: "title") ?? value.title
    value.subtitle = value.dials[value.slot].name
    value.playing = store?.bool(forKey: "playing") ?? false
    value.back = store?.bool(forKey: "back") ?? false
    value.next = store?.bool(forKey: "next") ?? false
    return value
  }
}
