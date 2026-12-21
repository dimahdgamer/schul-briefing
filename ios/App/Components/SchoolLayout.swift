import SwiftUI

private struct SchoolWidthKey: EnvironmentKey {
    static let defaultValue: CGFloat = 390
}

private struct SchoolScrollKey: EnvironmentKey {
    static let defaultValue: ScrollViewProxy? = nil
}

extension EnvironmentValues {
    var schoolWidth: CGFloat {
        get { self[SchoolWidthKey.self] }
        set { self[SchoolWidthKey.self] = newValue }
    }

    var schoolScroll: ScrollViewProxy? {
        get { self[SchoolScrollKey.self] }
        set { self[SchoolScrollKey.self] = newValue }
    }
}

extension View {
    @ViewBuilder
    func schoolForm() -> some View {
        if #available(iOS 18.0, *), UIDevice.current.userInterfaceIdiom == .pad {
            self.presentationSizing(.form)
        } else {
            self
        }
    }

    @ViewBuilder
    func schoolFitted() -> some View {
        if #available(iOS 18.0, *), UIDevice.current.userInterfaceIdiom == .pad {
            self.presentationSizing(.fitted)
        } else {
            self
        }
    }
}
