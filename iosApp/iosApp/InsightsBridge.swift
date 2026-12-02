import FirebaseAnalytics
import FirebaseCrashlytics
import Shared

// The Firebase side of core:insights (Crashlytics + Analytics). Kotlin/Native cannot link the SDK, so Kotlin calls
// this class through the IosInsightsBridge protocol (registered in iOSApp.init()). Without GoogleService-Info.plist
// Firebase is not configured and Kotlin makes no call here.
final class InsightsBridge: NSObject, IosInsightsBridge {
    let isConfigured: Bool

    init(firebaseConfigured: Bool) {
        isConfigured = firebaseConfigured
    }

    func logEvent(name: String, params: [String: Any]) {
        Analytics.logEvent(name, parameters: params.isEmpty ? nil : params)
    }

    func setUserId(id: String?) {
        // Crashlytics takes no nil: an empty id clears it
        Crashlytics.crashlytics().setUserID(id ?? "")
        Analytics.setUserID(id)
    }

    func recordNonFatal(name: String, message: String?, stack: [String]) {
        let model = ExceptionModel(name: name, reason: message ?? "")
        model.stackTrace = stack.map { StackFrame(symbol: $0, file: "", line: 0) }
        Crashlytics.crashlytics().record(exceptionModel: model)
    }

    func log(message: String) {
        Crashlytics.crashlytics().log(message)
    }

    // Info.plist starts Analytics off (FIREBASE_ANALYTICS_COLLECTION_ENABLED): Kotlin turns it on once the user agrees
    func setAnalyticsEnabled(enabled: Bool) {
        Analytics.setAnalyticsCollectionEnabled(enabled)
    }

    // Info.plist starts Crashlytics off too (FirebaseCrashlyticsCollectionEnabled): it follows the same answer
    func setCrashReportsEnabled(enabled: Bool) {
        Crashlytics.crashlytics().setCrashlyticsCollectionEnabled(enabled)
    }

    // Crash reports kept on the device while collection is off: Kotlin deletes them when the user refuses
    func deleteUnsentCrashReports() {
        Crashlytics.crashlytics().deleteUnsentReports()
    }
}
