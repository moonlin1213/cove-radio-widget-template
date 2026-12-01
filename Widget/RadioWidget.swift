import AppIntents
import SwiftUI
import WidgetKit

private struct RadioEntry: TimelineEntry {
  let date = Date()
  let display: RadioDisplay
}

private struct RadioProvider: TimelineProvider {
  func placeholder(in context: Context) -> RadioEntry { .init(display: .init()) }
  func getSnapshot(in context: Context, completion: @escaping (RadioEntry) -> Void) {
    completion(.init(display: .read()))
  }
  func getTimeline(in context: Context, completion: @escaping (Timeline<RadioEntry>) -> Void) {
    completion(Timeline(entries: [.init(display: .read())], policy: .never))
  }
}

private struct RadioControlStyle: ButtonStyle {
  let dial: Bool
  let lit: Bool
  let width: CGFloat
  let height: CGFloat

  func makeBody(configuration: Configuration) -> some View {
    configuration.label
      .offset(y: configuration.isPressed && !dial ? 1 : 0)
      .overlay {
        if dial {
          // Align with the brass rim in the artwork, inside the larger tap target.
          ZStack {
            if lit {
              Ellipse().stroke(Color(red: 1, green: 0.94, blue: 0.66), lineWidth: width * 0.028)
                .shadow(color: .orange.opacity(0.85), radius: width * 0.045)
                .shadow(color: .yellow.opacity(0.60), radius: width * 0.085)
            }
            if configuration.isPressed {
              Ellipse().fill(Color.brown.opacity(0.22))
            }
          }
          .frame(width: width * 0.64, height: height * 0.72)
          .offset(y: -height * 0.06)
        } else if configuration.isPressed {
          Circle().fill(Color.brown.opacity(0.16)).frame(width: width * 0.82)
        }
      }
  }
}

struct CoveRadioFace: View {
  let display: RadioDisplay
  static let image = Bundle.main.url(forResource: "cove-radio-medium", withExtension: "webp")
    .flatMap { UIImage(contentsOfFile: $0.path) }
  // Source coordinates in the approved 822 × 389 image, including the original feet.
  private static let cabinet = CGRect(x: 12, y: 21, width: 798, height: 363)
  private static let faceTop: CGFloat = 48
  private static let faceBottom: CGFloat = 350
  private static let footTop: CGFloat = 374
  private static let bezel = 61...CGFloat(342)
  private static func strip(from top: CGFloat, to bottom: CGFloat) -> UIImage? {
    let rect = CGRect(x: cabinet.minX, y: top, width: cabinet.width, height: bottom - top)
    return image?.cgImage?.cropping(to: rect).map { UIImage(cgImage: $0) }
  }
  private static let topRail = strip(from: cabinet.minY, to: faceTop)
  private static let front = strip(from: faceTop, to: faceBottom)
  private static let bottomRail = strip(from: faceBottom, to: footTop)
  private static let feet = strip(from: footTop, to: cabinet.maxY)
  private func artwork(_ strip: UIImage?) -> some View {
    Group {
      if let strip {
        if #available(iOS 18, *) {
          Image(uiImage: strip).resizable().widgetAccentedRenderingMode(.fullColor)
        } else {
          Image(uiImage: strip).resizable()
        }
      }
    }
  }
  let pixel = "Fusion-Pixel-12px-Mono-zh-Hans-Regular"
  let ink = Color(red: 0.255, green: 0.180, blue: 0.118)

  private func control(
    _ action: CoveRadioAction, _ label: String, _ glyph: String,
    width: CGFloat, height: CGFloat, fontSize: CGFloat, enabled: Bool = true
  ) -> some View {
    Button(intent: CoveRadioIntent(action)) {
      ZStack {
        Color.clear
        Text(glyph).font(.system(size: fontSize)).foregroundStyle(
          ink.opacity(enabled ? 0.90 : 0.34))
      }
      .frame(width: width, height: height).contentShape(Rectangle())
    }
    .buttonStyle(RadioControlStyle(dial: glyph.isEmpty, lit: display.illuminatedDial == action.rawValue,
                                   width: width, height: height))
    .disabled(!enabled).accessibilityLabel(label)
  }

  var body: some View {
    GeometryReader { geo in
      let scale = geo.size.width / Self.cabinet.width
      let w = 822 * scale
      let h = 389 * scale
      let faceHeight = (Self.faceBottom - Self.faceTop) * scale
      let footHeight = (Self.cabinet.maxY - Self.footTop) * scale
      let railsHeight = max(0, geo.size.height - faceHeight - footHeight)
      // Balance the visible wood from each brass lip to the cabinet edge.
      // The front strip itself includes wood above and below the bezel.
      let insetDifference =
        (Self.faceBottom - Self.bezel.upperBound)
        - (Self.bezel.lowerBound - Self.faceTop)
      let topHeight = min(railsHeight, max(0, (railsHeight + insetDifference * scale) / 2))
      ZStack(alignment: .topLeading) {
        // A warm recessed base behind the feet reaches the host's rounded edge.
        Color(red: 0.43, green: 0.18, blue: 0.055)
        LinearGradient(
          colors: [
            Color(red: 0.46, green: 0.28, blue: 0.17),
            Color(red: 0.60, green: 0.41, blue: 0.27),
          ],
          startPoint: .top, endPoint: .bottom
        )
        .frame(height: footHeight)
        .frame(maxHeight: .infinity, alignment: .bottom)
        ZStack(alignment: .topLeading) {
          VStack(spacing: 0) {
            artwork(Self.topRail).frame(height: topHeight)
            artwork(Self.front).frame(height: faceHeight)
            artwork(Self.bottomRail).frame(height: railsHeight - topHeight)
            artwork(Self.feet).frame(height: footHeight)
          }
          .frame(width: geo.size.width)
          ZStack(alignment: .topLeading) {
            Canvas { ctx, size in
              let rect = CGRect(origin: .zero, size: size)
              let surface = Path(
                roundedRect: rect,
                cornerSize: .init(width: size.width * 0.038, height: size.height * 0.13))
              ctx.clip(to: surface)
              ctx.fill(
                surface,
                with: .color(
                  display.playing
                    ? Color(red: 0.95, green: 0.76, blue: 0.43)
                    : Color(red: 0.75, green: 0.73, blue: 0.64)))
              if display.playing {
                ctx.fill(
                  surface,
                  with: .radialGradient(
                    .init(colors: [Color(red: 1, green: 0.94, blue: 0.75).opacity(0.65), .clear]),
                    center: .init(x: size.width / 2, y: size.height * 1.1), startRadius: 0,
                    endRadius: size.width * 0.45))
              }
              ctx.fill(
                surface,
                with: .linearGradient(
                  .init(colors: [.white.opacity(0.23), .clear]), startPoint: .zero,
                  endPoint: .init(x: size.width * 0.24, y: size.height)))
              var dots = Path()
              for y in stride(from: 1.0, to: size.height, by: 2) {
                for x in stride(from: 1.0, to: size.width, by: 2) {
                  dots.addEllipse(in: .init(x: x, y: y, width: 0.62, height: 0.62))
                }
              }
              ctx.fill(dots, with: .color(ink.opacity(0.16)))
            }
            .frame(width: w * 0.555, height: h * 0.349).offset(x: w * 0.364, y: h * 0.214)
            Text(display.subtitle).font(.custom(pixel, fixedSize: w * 0.027))
              .lineLimit(1).minimumScaleFactor(0.85).frame(width: w * 0.51, alignment: .leading)
              .position(x: w * 0.635, y: h * 0.296)
            Text(display.title).font(.custom(pixel, fixedSize: w * 0.040))
              .lineLimit(1).frame(width: w * 0.32, alignment: .leading)
              .position(x: w * 0.54, y: h * 0.41)
            HStack(spacing: 0) {
              control(
                .previous, "上一首或上一期", "◀", width: w / 15, height: h * 0.28, fontSize: w * 0.029,
                enabled: display.back)
              control(
                .toggle, display.playing ? "暂停" : "播放", display.playing ? "Ⅱ" : "▶", width: w / 15,
                height: h * 0.28, fontSize: w * 0.043)
              control(
                .next, "下一首或下一期", "▶", width: w / 15, height: h * 0.28, fontSize: w * 0.029,
                enabled: display.next)
            }.position(x: w * 0.81, y: h * 0.41)
            HStack(spacing: 0) {
              ForEach(Array(display.dials.enumerated()), id: \.offset) { index, dial in
                let action = CoveRadioAction.slots[index]
                control(action, dial.name, "", width: w * 116.5 / 822, height: h * 0.28, fontSize: 1)
                  .overlay {
                    if dial.letter != Dial.defaults[index].letter {
                      Circle().fill(Color(red: 0.98, green: 0.86, blue: 0.65))
                        .frame(width: w * 0.065)
                        .overlay(Text(dial.letter).font(.custom("SnellRoundhand-Bold", size: w * 0.038)))
                        .offset(y: -h * 0.016).allowsHitTesting(false)
                    }
                  }
              }
            }.position(x: w * 527.75 / 822, y: h * 0.735)
          }
          .foregroundStyle(ink).frame(width: w, height: h)
          .offset(x: -Self.cabinet.minX * scale, y: topHeight - Self.faceTop * scale)
        }
        .frame(width: geo.size.width, height: geo.size.height, alignment: .topLeading)
        .rotation3DEffect(.degrees(2), axis: (x: 1, y: 0, z: 0), anchor: .bottom, perspective: 0.28)
      }
      .frame(width: geo.size.width, height: geo.size.height, alignment: .topLeading)
      .clipped()
    }
    .widgetURL(URL(string: "pocketradio://radio"))
  }
}

@main struct CoveRadioWidget: Widget {
  var body: some WidgetConfiguration {
    StaticConfiguration(kind: RadioDisplay.kind, provider: RadioProvider()) { entry in
      CoveRadioFace(display: entry.display).containerBackground(for: .widget) { Color.clear }
    }
    .configurationDisplayName("Cove 电台")
    .description("轻点旋钮，收听自己的频道。")
    .supportedFamilies([.systemMedium])
    .contentMarginsDisabled()
  }
}
