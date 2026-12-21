import SwiftUI

// Resolve both appearances in the current target’s asset catalog.
enum SchoolColor {
    static let bg = Color("SchoolBg")
    static let surface = Color("SchoolSurface")
    static let surface2 = Color("SchoolSurface2")
    static let sunken = Color("SchoolSunken")
    static let border = Color("SchoolBorder")
    static let borderStrong = Color("SchoolBorderStrong")
    static let ink = Color("SchoolInk")
    static let text = Color("SchoolText")
    static let muted = Color("SchoolMuted")
    static let faint = Color("SchoolFaint")
    static let primary = Color("SchoolPrimary")
    static let primaryHover = Color("SchoolPrimaryHover")
    static let onPrimary = Color("SchoolOnPrimary")
    static let redBg = Color("SchoolRedBg")
    static let red = Color("SchoolRed")
    static let blueBg = Color("SchoolBlueBg")
    static let blue = Color("SchoolBlue")
    static let greenBg = Color("SchoolGreenBg")
    static let green = Color("SchoolGreen")
    static let yellowBg = Color("SchoolYellowBg")
    static let yellow = Color("SchoolYellow")
    static let violetBg = Color("SchoolVioletBg")
    static let violet = Color("SchoolViolet")
    static let amber = Color("SchoolAmber")
    // The selected tab needs a darker amber in light mode to stay legible.
    static let tab = Color(UIColor { traits in
        traits.userInterfaceStyle == .dark
            ? UIColor(red: 0.91, green: 0.70, blue: 0.29, alpha: 1)
            : UIColor(red: 0.58, green: 0.38, blue: 0.0, alpha: 1)
    })
    static let nowFill = Color("SchoolNowFill")
    static let backdrop = Color.black.opacity(0.45)
}
