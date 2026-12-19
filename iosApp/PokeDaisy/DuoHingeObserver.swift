import UIKit
import PokeDaisyUI

/// Wraps a child view controller and observes foldable hinge posture and division reserved regions on iOS 27.1+
/// (iPhone Duo), forwarding window-pixel coordinates to `PokeDaisyHost.shared.updateHinge(...)`.
/// On non-foldable devices or iOS versions earlier than 27.1 this is a zero-overhead pass-through container.
///
/// `UIHingeInteraction` and the division reserved regions exist only in the iOS 27.1 SDK and later, so the hinge code
/// is compiled only against those SDKs (UIKit 9127.1 and up; the iOS 26.5 SDK's UIKit is 9126.5). Built with an older
/// Xcode the app has no fold layout, and still builds.
final class HingeContainerViewController: UIViewController {
    private let child: UIViewController
    private var hingePresent = false
    private var hingeClosed = false
    private var hingeHalfOpened = false
    private var hingeStatusUnknown = false

    init(child: UIViewController) {
        self.child = child
        super.init(nibName: nil, bundle: nil)
    }

    @available(*, unavailable)
    required init?(coder: NSCoder) {
        fatalError("init(coder:) has not been implemented")
    }

    override func viewDidLoad() {
        super.viewDidLoad()
        view.backgroundColor = .black

        addChild(child)
        child.view.frame = view.bounds
        child.view.autoresizingMask = [.flexibleWidth, .flexibleHeight]
        view.addSubview(child.view)
        child.didMove(toParent: self)

        #if canImport(UIKit, _underlyingVersion: 9127.1)
        if #available(iOS 27.1, *) {
            installHingeObserver()
        }
        #endif
    }

    override func viewDidLayoutSubviews() {
        super.viewDidLayoutSubviews()
        if child.view.frame != view.bounds {
            child.view.frame = view.bounds
        }
        #if canImport(UIKit, _underlyingVersion: 9127.1)
        if #available(iOS 27.1, *) {
            publishCurrentRegion()
        }
        #endif
    }

    override func viewDidDisappear(_ animated: Bool) {
        super.viewDidDisappear(animated)
        if isBeingDismissed || isMovingFromParent {
            PokeDaisyHost.shared.clearHinge()
        }
    }

    #if canImport(UIKit, _underlyingVersion: 9127.1)
    @available(iOS 27.1, *)
    private func installHingeObserver() {
        let interaction = UIHingeInteraction { [weak self] _, update in
            guard let self else { return }
            if let hinge = update.hinge {
                self.hingePresent = true
                self.hingeClosed = hinge.status == .closed
                self.hingeHalfOpened = hinge.status == .partiallyOpen
                self.hingeStatusUnknown = hinge.status == .unknown
            } else {
                self.hingePresent = false
                self.hingeClosed = false
                self.hingeHalfOpened = false
                self.hingeStatusUnknown = false
            }
            self.publishCurrentRegion()
        }
        view.addInteraction(interaction)
    }

    @available(iOS 27.1, *)
    private func publishCurrentRegion() {
        let scale = max(view.window?.screen.scale ?? traitCollection.displayScale, 1.0)
        let region = view.reservedRegions(kind: .division, options: [.includeInactive]).first
        if let region {
            let winRect = view.convert(region.frame, to: nil)
            let left = Int32((winRect.minX * scale).rounded())
            let top = Int32((winRect.minY * scale).rounded())
            let right = Int32((winRect.maxX * scale).rounded())
            let bottom = Int32((winRect.maxY * scale).rounded())
            let horizontal = winRect.width > winRect.height
            let halfOpened = hingeHalfOpened || (hingeStatusUnknown && region.isActive)
            PokeDaisyHost.shared.updateHinge(
                present: true,
                closed: hingeClosed,
                halfOpened: halfOpened,
                hasDivision: true,
                horizontal: horizontal,
                left: left,
                top: top,
                right: right,
                bottom: bottom
            )
        } else if hingePresent {
            PokeDaisyHost.shared.updateHinge(
                present: true,
                closed: hingeClosed,
                halfOpened: hingeHalfOpened,
                hasDivision: false,
                horizontal: false,
                left: 0,
                top: 0,
                right: 0,
                bottom: 0
            )
        } else {
            PokeDaisyHost.shared.clearHinge()
        }
    }
    #endif
}
