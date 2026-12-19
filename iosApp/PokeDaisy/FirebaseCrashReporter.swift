#if canImport(FirebaseCrashlytics)
import FirebaseCore
import FirebaseCrashlytics
import PokeDaisyUI

/// CRASH REPORTS over Firebase Crashlytics (IosCrashReports.kt has the rules). Firebase is linked only when the project
/// was generated with the app's GoogleService-Info.plist (firebase.yml), and started only once the player says yes.
final class FirebaseCrashReporter: IosCrashReporter {
    func setEnabled(on: Bool) {
        if on {
            if FirebaseApp.app() == nil { FirebaseApp.configure() }
            Crashlytics.crashlytics().setCrashlyticsCollectionEnabled(true)
        } else if FirebaseApp.app() != nil {
            Crashlytics.crashlytics().setCrashlyticsCollectionEnabled(false)
            Crashlytics.crashlytics().deleteUnsentReports()
        }
    }

    func setValue(value: String, key: String) {
        guard FirebaseApp.app() != nil else { return }
        Crashlytics.crashlytics().setCustomValue(value, forKey: key)
    }

    func note(text: String) {
        guard FirebaseApp.app() != nil else { return }
        Crashlytics.crashlytics().log(text)
    }
}
#endif
