import SwiftUI
import UIKit
import PokeDaisyUI

/// Switches between shared application and gameplay controllers. Screen layout belongs to the shared UI.
struct RootView: View {
    @State private var playing: String? = RootView.gameToOpen
    @State private var failed: String?
    @State private var restarts = 0

    var body: some View {
        Group {
            if let rom = playing {
                ViewControllerView(make: {
                    HingeContainerViewController(child: PokeDaisyHost.shared.gameScreenViewController(romPath: rom, onFailed: {
                        DispatchQueue.main.async { failed = rom; stop() }
                    }))
                }).id("\(rom)#\(restarts)")
                // A game owns the whole screen: iOS waits on a touch near an edge to see whether it's a swipe for the
                // home bar or Control Center, which made the pad's buttons near the edges late or missed. Like
                // Android's immersive mode, the bars go too (a first swipe brings them back).
                .defersSystemGestures(on: .all)
                .persistentSystemOverlays(.hidden)
                .statusBarHidden(true)
            } else {
                ViewControllerView(make: {
                    PokeDaisyHost.shared.libraryViewController(failed: failed, onPlay: { rom in
                        failed = nil
                        playing = rom
                    })
                })
            }
        }
        .background(Color.black)
        .onOpenURL { url in
            PokeDaisyHost.shared.receiveCoopInvite(link: url.absoluteString)
        }
        .onAppear {
            PokeDaisyHost.shared.onCloseRequested = { stop() }
            PokeDaisyHost.shared.onRestartRequested = { restarts += 1 }
        }
    }

    /// The release check's way into a game (scripts/ci/ios_launch_check.sh): the file it names, on the simulator only.
    private static var gameToOpen: String? {
        #if targetEnvironment(simulator)
        ProcessInfo.processInfo.environment["POKEDAISY_OPEN_GAME"]
        #else
        nil
        #endif
    }

    private func stop() {
        PokeDaisyHost.shared.closeGame()
        playing = nil
    }
}

struct ViewControllerView: UIViewControllerRepresentable {
    let make: () -> UIViewController
    func makeUIViewController(context: Context) -> UIViewController { make() }
    func updateUIViewController(_ controller: UIViewController, context: Context) {}
}
