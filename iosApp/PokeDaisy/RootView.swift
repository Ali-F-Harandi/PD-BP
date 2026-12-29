import SwiftUI
import UIKit
import PokeDaisyUI

/// Switches between shared application and gameplay controllers. Screen layout belongs to the shared UI.
struct RootView: View {
    @State private var playing: String? = RootView.gameToOpen
    @State private var failed: String?
    @State private var restarts = 0
    /// A game opened from Files while another plays: it starts once that one has closed.
    @State private var next: String?
    @State private var cantOpen = false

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
            if url.isFileURL { open(url) } else { PokeDaisyHost.shared.receiveCoopInvite(link: url.absoluteString) }
        }
        .alert(PokeDaisyHost.shared.cantOpenText, isPresented: $cantOpen) { Button("OK") {} }
        .onAppear {
            PokeDaisyHost.shared.onCloseRequested = {
                stop()
                if let rom = next {
                    next = nil
                    playing = rom
                }
            }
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

    /// A game file from Files or another app: copied into the library, off the main thread, then played.
    private func open(_ url: URL) {
        DispatchQueue.global(qos: .userInitiated).async {
            let rom = PokeDaisyHost.shared.keepOpenedGame(url: url)
            DispatchQueue.main.async {
                guard let rom else { cantOpen = true; return }
                if playing == rom { return }
                failed = nil
                PokeDaisyHost.shared.recordOpenedGame(romPath: rom)
                if playing == nil {
                    playing = rom
                } else {
                    next = rom
                    if !PokeDaisyHost.shared.closeForOpenedGame() { next = nil }
                }
            }
        }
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
