import SwiftUI
import ComposeApp

@main
struct iOSApp: App {
    init() {
        // Notification and Live Activity buttons; must run before any screen, see IosApp.kt.
        LiveActivityActions.handler = { payload in LiveActivitiesKt.handleLiveActivityAction(payload: payload) }
        LiveActivityActions.openLink = { link in IosAppKt.openAppLink(url: link) }
        IosAppKt.setUpIosApp(liveActivities: LiveActivities())
        AdsBridgeKt.setUpAds(adsBridge: ChallengorAds()) // AdMob + consent, see Ads.swift
    }

    var body: some Scene {
        WindowGroup {
            ContentView()
                .onOpenURL { url in IosAppKt.openAppLink(url: url.absoluteString) }
        }
    }
}
