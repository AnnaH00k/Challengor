import ActivityKit
import ComposeApp
import Foundation
import UIKit

/// Shows Kotlin's end-of-day countdown as a Live Activity. See `LiveActivities.kt`.
final class LiveActivities: NSObject, LiveActivityBridge {

    func show(countdown: LiveCountdown) -> Bool {
        onMain { self.showOnMain(countdown) }
    }

    func endAll() {
        onMain {
            for activity in Activity<CountdownAttributes>.activities {
                Task { await activity.end(nil, dismissalPolicy: .immediate) }
            }
        }
    }

    private func showOnMain(_ countdown: LiveCountdown) -> Bool {
        guard ActivityAuthorizationInfo().areActivitiesEnabled else { return false }
        let tasks = countdown.taskKeys.indices.map { i in
            let since = countdown.taskRunningSinceMillis[i].int64Value
            return CountdownAttributes.OpenTask(
                key: countdown.taskKeys[i],
                participation: countdown.taskParticipations[i],
                title: countdown.taskTitles[i],
                challenge: countdown.taskChallenges[i],
                progress: countdown.taskProgress[i],
                done: countdown.taskDonePayloads[i],
                timer: countdown.taskTimerPayloads[i],
                runningSince: since > 0 ? Date(timeIntervalSince1970: Double(since) / 1000) : nil,
                notes: countdown.taskNotesEnabled[i].boolValue,
                photos: countdown.taskPhotosEnabled[i].boolValue
            )
        }
        var state = CountdownAttributes.ContentState(
            title: countdown.title, tasks: tasks, more: Int(countdown.moreTasks), index: 0
        )
        let startsAt = Date(timeIntervalSince1970: Double(countdown.startAtMillis) / 1000)
        let endsAt = Date(timeIntervalSince1970: Double(countdown.endAtMillis) / 1000)

        // Today's activity is kept and updated, unless the start time was changed in the meantime.
        var current: Activity<CountdownAttributes>?
        for activity in Activity<CountdownAttributes>.activities {
            // Whole seconds: the stored Date comes back through Codable and may differ by a rounding error.
            let same = activity.attributes.day == countdown.day &&
                Int(activity.attributes.startsAt.timeIntervalSince1970) == Int(startsAt.timeIntervalSince1970)
            if same && current == nil {
                current = activity
            } else {
                Task { await activity.end(nil, dismissalPolicy: .immediate) }
            }
        }
        if let current {
            // Keep showing the task that was shown; if it was just done, the one after it moves up.
            let old = current.content.state
            if let shown = old.current {
                state.index = tasks.firstIndex { $0.key == shown.key } ?? min(old.index, max(tasks.count - 1, 0))
            }
            let content = ActivityContent(state: state, staleDate: endsAt)
            Task { await current.update(content) }
            return true
        }
        let content = ActivityContent(state: state, staleDate: endsAt)

        // Starting or scheduling a Live Activity only works while the app is in the foreground.
        guard UIApplication.shared.applicationState == .active else { return false }
        let attributes = CountdownAttributes(day: countdown.day, startsAt: startsAt, endsAt: endsAt)
        do {
            if startsAt > Date() {
                guard #available(iOS 26.0, *) else { return false }
                let alert = AlertConfiguration(
                    title: LocalizedStringResource(stringLiteral: countdown.title),
                    body: LocalizedStringResource(stringLiteral: countdown.text),
                    sound: .default
                )
                _ = try Activity.request(
                    attributes: attributes, content: content, pushType: nil,
                    style: .standard, alertConfiguration: alert, start: startsAt
                )
            } else {
                _ = try Activity.request(attributes: attributes, content: content, pushType: nil)
            }
            return true
        } catch {
            return false
        }
    }

    private func onMain<T>(_ work: () -> T) -> T {
        Thread.isMainThread ? work() : DispatchQueue.main.sync(execute: work)
    }
}
