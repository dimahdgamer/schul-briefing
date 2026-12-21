import SwiftUI

func icon(_ name: String) -> Image {
    Image(decorative: name).renderingMode(.template)
}

struct SchoolLogo: View {
    var size: CGFloat = 30

    var body: some View {
        Image(decorative: "logo")
            .resizable()
            .frame(width: size, height: size)
            .overlay {
                RoundedRectangle(cornerRadius: size * 116 / 512, style: .circular)
                    .strokeBorder(.white.opacity(0.1), lineWidth: size * 1.5 / 512)
            }
            .accessibilityHidden(true)
    }
}
