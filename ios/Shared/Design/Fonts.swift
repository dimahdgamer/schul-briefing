import CoreText
import SwiftUI
import UIKit

@MainActor
enum SchoolFont {
    private enum Family: String {
        case geist = "Geist-Regular"
        case geistMono = "GeistMono-Regular"
        case serif = "InstrumentSerif-Regular"
        case serifItalic = "InstrumentSerif-Italic"
    }

    // OpenType axis 'wght' uses the numeric tag as its key.
    private static let weightAxis = NSNumber(value: 0x77676874)

    private struct Key: Hashable {
        let family: Family
        let points: CGFloat
        let weight: Int
    }

    // A variable font is slow to make. Each view asks for its font again at each update.
    private static var ready: [Key: Font] = [:]

    private static func face(
        _ family: Family, _ size: CGFloat, _ weight: Int, _ style: UIFont.TextStyle
    ) -> Font {
        let points = UIFontMetrics(forTextStyle: style).scaledValue(for: size)
        let variable = family == .geist || family == .geistMono
        let adjusted = variable && UIAccessibility.isBoldTextEnabled ? min(weight + 100, 900) : weight
        let key = Key(family: family, points: points, weight: adjusted)
        if let font = ready[key] { return font }
        let font = make(family, points, adjusted)
        ready[key] = font
        return font
    }

    private static func make(_ family: Family, _ points: CGFloat, _ weight: Int) -> Font {
        guard let base = UIFont(name: family.rawValue, size: points) else {
            return Font(UIFont.systemFont(ofSize: points) as CTFont)
        }
        guard family == .geist || family == .geistMono else { return Font(base as CTFont) }
        let variations = [weightAxis: NSNumber(value: weight)]
        let axis = UIFontDescriptor.AttributeName(rawValue: kCTFontVariationAttribute as String)
        let descriptor = base.fontDescriptor.addingAttributes([axis: variations])
        return Font(UIFont(descriptor: descriptor, size: points) as CTFont)
    }

    private static func style(_ size: CGFloat, _ weight: Int = 400) -> Font {
        face(.geist, size, weight, textStyle(size))
    }

    private static func monospaced(_ size: CGFloat, _ weight: Int = 400) -> Font {
        face(.geistMono, size, weight, textStyle(size))
    }

    private static func serif(_ size: CGFloat, italic: Bool = false) -> Font {
        face(italic ? .serifItalic : .serif, size, 400, textStyle(size))
    }

    private static func textStyle(_ size: CGFloat) -> UIFont.TextStyle {
        switch size {
        case ..<13: return .caption1
        case ..<15: return .subheadline
        case ..<22: return .body
        case ..<34: return .title2
        default: return .largeTitle
        }
    }

    static var body: Font { style(15) }
    static var bodySmall: Font { style(14) }
    static var display: Font { serif(52) }
    static var displayLogin: Font { display }
    static var pageTitle: Font { serif(36) }
    static var pageTitleItalic: Font { serif(36, italic: true) }
    static var lede: Font { style(15.5) }
    static var eyebrow: Font { style(13.5, 500) }
    static var sectionTitle: Font { style(15, 600) }
    static var sectionAside: Font { monospaced(12) }
    static var sectionLink: Font { style(13.5, 500) }
    static var brandName: Font { serif(22) }
    static var tileLabel: Font { style(12.5, 500) }
    static var tileValue: Font { style(34, 560).monospacedDigit() }
    static var moodleTile: Font { style(19, 560) }
    static var tileNote: Font { style(13) }
    static var glanceValue: Font { style(28, 560).monospacedDigit() }
    static var glanceKey: Font { style(12.5) }
    static var lessonHour: Font { monospaced(15, 500) }
    static var lessonClock: Font { monospaced(11.5) }
    static var lessonSubject: Font { style(16, 550) }
    static var lessonMeta: Font { style(13) }
    static var gapRow: Font { monospaced(11.5) }
    static var rowTitle: Font { style(15, 550) }
    static var rowSub: Font { style(13.5) }
    static var rowText: Font { style(14.5) }
    static var rowAside: Font { monospaced(12) }
    static var tag: Font { style(11.5, 600) }
    static var button: Font { style(14, 550) }
    static var buttonSmall: Font { style(13, 550) }
    static var linkButton: Font { style(14, 500) }
    static var tab: Font { style(11.5, 500) }
    static var badge: Font { style(10.5, 600) }
    static var underlineTab: Font { style(13.5, 550) }
    static var segmented: Font { style(13.5, 550) }
    static var chip: Font { monospaced(13) }
    static var fieldLabel: Font { style(15, 500) }
    static var fieldHelp: Font { style(13) }
    static var input: Font { style(15) }
    static var inputLarge: Font { style(16) }
    static var inputMono: Font { monospaced(15) }
    static var inputMonoLarge: Font { monospaced(16) }
    static var formError: Font { style(13.5) }
    static var examCountN: Font { style(30, 560) }
    static var examCountU: Font { style(11, 500) }
    static var examSubject: Font { serif(26) }
    static var tableHead: Font { style(11, 600) }
    static var tableCell: Font { style(13.5) }
    static var tableValue: Font { monospaced(13.5, 500) }
    static var tableDate: Font { monospaced(12.5) }
    static var msgName: Font { style(13.5, 550) }
    static var msgText: Font { style(14.5) }
    static var msgTime: Font { monospaced(12) }
    static var fileName: Font { style(13.5, 500) }
    static var fileSize: Font { monospaced(12) }
    static var mini: Font { style(13.5) }
    static var miniSubject: Font { style(13.5, 520) }
    static var miniHour: Font { monospaced(12) }
    static var miniRoom: Font { monospaced(11.5) }
    static var weekDayTitle: Font { serif(26) }
    static var weekDayMeta: Font { monospaced(12) }
    static var toast: Font { style(14) }
    static var notice: Font { style(14) }
    static var empty: Font { style(14.5) }
    static var emptyTitle: Font { serif(24) }
    static var breakTitle: Font { serif(40) }
    static var threadTitle: Font { serif(30) }
    static var sheetTitle: Font { serif(28) }
    static var courseTitle: Font { serif(28) }
    static var groupSummary: Font { style(15, 600) }
    static var groupMeta: Font { monospaced(12) }
    static var groupLabel: Font { style(13, 500) }
    static var evaLabel: Font { style(14) }
    static var evaNum: Font { monospaced(12.5) }
    static var tabCount: Font { style(11.5, 650) }
    static var footStatus: Font { monospaced(12) }
    static var mono: Font { monospaced(12) }
}
