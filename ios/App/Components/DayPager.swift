import Observation
import SwiftUI
import UIKit

// The offset of a page that the user moves sideways. Only the pager modifier reads it,
// so a drag does not build the page content again.
@MainActor
@Observable
final class DayPager {
    fileprivate(set) var offset: CGFloat = 0
    @ObservationIgnored fileprivate var width: CGFloat = 390
    @ObservationIgnored private var dragging = false
    @ObservationIgnored private var leaving = false
    @ObservationIgnored private var lastDrag = Date.distantPast

    // A finger that moved the page must not also tap the row below it.
    var blocksTaps: Bool { dragging || leaving || Date().timeIntervalSince(lastDrag) < 0.25 }

    fileprivate func drag(_ distance: CGFloat, possible: Bool, animated: Bool) {
        guard !leaving else { return }
        dragging = true
        if animated { offset = possible ? distance : distance * 0.22 }
    }

    fileprivate func release(_ distance: CGFloat, velocity: CGFloat, animated: Bool,
                             canStep: (Int) -> Bool, step: @escaping (Int) -> Void) {
        dragging = false
        lastDrag = Date()
        guard !leaving else { return }
        let direction = distance < 0 ? 1 : -1
        let sameWay = velocity == 0 || (velocity < 0) == (distance < 0)
        let far = abs(distance) > min(width * 0.28, 130) || (abs(distance) > 24 && abs(velocity) > 420)
        if far && sameWay && canStep(direction) {
            turn(direction, animated: animated, step: step)
        } else {
            withAnimation(animated ? .snappy(duration: 0.28) : nil) { offset = 0 }
        }
    }

    // The old page leaves, the model changes while no page is visible, then the new page comes in.
    func turn(_ delta: Int, animated: Bool, step: @escaping (Int) -> Void) {
        guard !leaving else { return }
        guard animated else {
            step(delta)
            offset = 0
            return
        }
        leaving = true
        let target = CGFloat(-delta) * width
        withAnimation(.easeOut(duration: 0.15)) {
            offset = target
        } completion: {
            step(delta)
            var instant = Transaction()
            instant.disablesAnimations = true
            withTransaction(instant) { self.offset = -target }
            Task { @MainActor in
                // One frame lets SwiftUI build the new page before it moves.
                try? await Task.sleep(for: .milliseconds(20))
                self.leaving = false
                withAnimation(.smooth(duration: 0.3)) { self.offset = 0 }
            }
        }
    }
}

struct PagerSwipe: ViewModifier {
    @Environment(\.accessibilityReduceMotion) private var reduced
    let pager: DayPager
    let canStep: (Int) -> Bool
    let step: (Int) -> Void

    func body(content: Content) -> some View {
        content
            .environment(\.schoolPager, pager)
            .modifier(PagerOffset(pager: pager))
            .contentShape(Rectangle())
            .onGeometryChange(for: CGFloat.self) { $0.size.width } action: { pager.width = max($0, 1) + 32 }
            .modifier(SidewaysPan(changed: { distance in
                pager.drag(distance, possible: canStep(distance < 0 ? 1 : -1), animated: !reduced)
            }, ended: { distance, velocity in
                pager.release(distance, velocity: velocity, animated: !reduced, canStep: canStep, step: step)
            }))
    }
}

private struct PagerOffset: ViewModifier {
    let pager: DayPager
    func body(content: Content) -> some View { content.offset(x: pager.offset) }
}

private struct SidewaysPan: ViewModifier {
    let changed: (CGFloat) -> Void
    let ended: (CGFloat, CGFloat) -> Void

    func body(content: Content) -> some View {
        if #available(iOS 18.0, *) {
            content.gesture(SidewaysPanGesture(changed: changed, ended: ended))
        } else {
            content.simultaneousGesture(
                DragGesture(minimumDistance: 20)
                    .onChanged { drag in
                        guard abs(drag.translation.width) > 1.5 * abs(drag.translation.height) else { return }
                        changed(drag.translation.width)
                    }
                    .onEnded { drag in
                        let sideways = abs(drag.translation.width) > 1.5 * abs(drag.translation.height)
                        ended(sideways ? drag.translation.width : 0, drag.velocity.width)
                    }
            )
        }
    }
}

// A UIKit pan can decide before it starts. The vertical scroll view waits for that decision,
// so a sideways swipe never scrolls and a scroll never moves the page.
@available(iOS 18.0, *)
private struct SidewaysPanGesture: UIGestureRecognizerRepresentable {
    let changed: (CGFloat) -> Void
    let ended: (CGFloat, CGFloat) -> Void

    func makeCoordinator(converter: CoordinateSpaceConverter) -> Coordinator { Coordinator() }

    func makeUIGestureRecognizer(context: Context) -> UIPanGestureRecognizer {
        let pan = UIPanGestureRecognizer()
        pan.maximumNumberOfTouches = 1
        pan.delegate = context.coordinator
        return pan
    }

    func handleUIGestureRecognizerAction(_ pan: UIPanGestureRecognizer, context: Context) {
        let distance = pan.translation(in: pan.view).x
        switch pan.state {
        case .began, .changed: changed(distance)
        case .ended: ended(distance, pan.velocity(in: pan.view).x)
        case .cancelled, .failed: ended(0, 0)
        default: break
        }
    }

    final class Coordinator: NSObject, UIGestureRecognizerDelegate {
        func gestureRecognizerShouldBegin(_ gesture: UIGestureRecognizer) -> Bool {
            guard let pan = gesture as? UIPanGestureRecognizer else { return false }
            let speed = pan.velocity(in: pan.view)
            return abs(speed.x) > 1.3 * abs(speed.y)
        }

        func gestureRecognizer(_ gesture: UIGestureRecognizer,
                               shouldRecognizeSimultaneouslyWith other: UIGestureRecognizer) -> Bool {
            !(other.view is UIScrollView)
        }

        func gestureRecognizer(_ gesture: UIGestureRecognizer,
                               shouldBeRequiredToFailBy other: UIGestureRecognizer) -> Bool {
            guard let scroll = other.view as? UIScrollView, other === scroll.panGestureRecognizer else { return false }
            // A row of chips or tabs that scrolls sideways keeps its own gesture.
            return scroll.contentSize.width <= scroll.bounds.width + 1
        }
    }
}

private struct SchoolPagerKey: EnvironmentKey {
    static let defaultValue: DayPager? = nil
}

extension EnvironmentValues {
    var schoolPager: DayPager? {
        get { self[SchoolPagerKey.self] }
        set { self[SchoolPagerKey.self] = newValue }
    }
}

// Use this style for each button on a page that the user can swipe.
struct PagerButtonStyle: PrimitiveButtonStyle {
    func makeBody(configuration: Configuration) -> some View { PagerButton(configuration: configuration) }
}

private struct PagerButton: View {
    @Environment(\.schoolPager) private var pager
    let configuration: PrimitiveButtonStyle.Configuration

    var body: some View {
        Button(role: configuration.role) {
            if pager?.blocksTaps != true { configuration.trigger() }
        } label: {
            configuration.label
        }
        .buttonStyle(.plain)
    }
}

extension PrimitiveButtonStyle where Self == PagerButtonStyle {
    static var pagerRow: PagerButtonStyle { PagerButtonStyle() }
}
