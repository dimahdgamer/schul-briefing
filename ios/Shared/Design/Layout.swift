import SwiftUI

enum SchoolSpacing {
    static let pagePad: CGFloat = 16
    static let pageTop: CGFloat = 8
    static let pageBottomExtra: CGFloat = 40
    static let sectionGap: CGFloat = 28
    static let sectionTitleGap: CGFloat = 10
    static let gap: CGFloat = 10
    static let rowPadV: CGFloat = 14
    static let rowPadH: CGFloat = 16
    static let rowGap: CGFloat = 14
    static let navHeight: CGFloat = 64
    static let topBarHeight: CGFloat = 60
    static let maxContentWidth: CGFloat = 880
    static let maxWeekWidth: CGFloat = 1240
    static let wideBreakpoint: CGFloat = 660
    static let cardPad: CGFloat = 20
    static let tileMinHeight: CGFloat = 104
}

enum SchoolRadius {
    static let card: CGFloat = 12
    static let small: CGFloat = 8
    static let control: CGFloat = 6
    static let header: CGFloat = 10
    static let sheet: CGFloat = 18
}

enum SchoolMotion {
    static let toastIn = ease(0.38)
    static let toastOut = ease(0.24)
    static let sheet = ease(0.28)
    static let tabIndicator = ease(0.26)
    static let press = ease(0.12)
    static let color = ease(0.15)

    private static func ease(_ duration: Double) -> Animation {
        .timingCurve(0.16, 1, 0.3, 1, duration: duration)
    }
}
