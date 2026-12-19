import SwiftUI
import PokeDaisyUI

extension CoopCryptoKit: IosCoopPrimitives {}

/// The iPad app: the game and the companion side by side (sideways) or one over the other (upright).
@main
struct PokeDaisyApp: App {
    init() {
        // First, so a crash in the rest of the start is caught too (once the player has turned reports on).
        #if canImport(FirebaseCrashlytics)
        PokeDaisyHost.shared.installCrashReporter(reporter: FirebaseCrashReporter())
        #endif
        PokeDaisyHost.shared.installCoopCrypto(primitives: CoopCryptoKit())
        PokeDaisyHost.shared.installCoopNetwork(tcp: CoopTcp(), discovery: CoopBonjour())
        PokeDaisyHost.shared.start()
    }

    var body: some Scene {
        WindowGroup {
            RootView()
                .ignoresSafeArea()
        }
    }
}
