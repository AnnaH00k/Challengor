import ActivityKit
import AppIntents
import Foundation

/// The end-of-day countdown as a Live Activity. Compiled into the app and the widget extension.
struct CountdownAttributes: ActivityAttributes {
    struct OpenTask: Codable, Hashable {
        /// Stable per task, to keep showing the same task across updates.
        var key: String
        var participation: String
        var title: String
        var challenge: String
        /// E.g. "12/30 min"; empty for checkbox tasks.
        var progress: String
        /// Handed back to Kotlin's `handleLiveActivityAction` to tick the task off; empty for timed tasks.
        var done: String
        /// Handed back to start or stop the task's timer; empty for untimed tasks.
        var timer: String
        /// Set while the task's timer runs.
        var runningSince: Date?
        /// The challenge's creator allows notes or photos; otherwise the button is left out.
        var notes: Bool
        var photos: Bool
    }

    struct ContentState: Codable, Hashable {
        var title: String
        var tasks: [OpenTask]
        /// Open tasks that didn't fit.
        var more: Int
        /// The task shown, switched with the arrows.
        var index: Int

        var current: OpenTask? { tasks.isEmpty ? nil : tasks[min(max(index, 0), tasks.count - 1)] }
    }

    /// The date it belongs to, e.g. "2026-11-28"; one Live Activity per day.
    var day: String
    var startsAt: Date
    /// Midnight.
    var endsAt: Date
}

/// Runs the app's code for a button tapped in the Live Activity. The app sets it at launch.
enum LiveActivityActions {
    nonisolated(unsafe) static var handler: ((String) -> Void)?
    /// Opens a `challengor://` link inside the app.
    nonisolated(unsafe) static var openLink: ((String) -> Void)?
}

/// The note and camera buttons: brings the app to the front and hands it the `challengor://diary` link,
/// which opens the note or the camera right away. (A plain `Link` on the Lock Screen only opens the app.)
struct OpenDiaryIntent: LiveActivityIntent {
    static let title: LocalizedStringResource = "Open diary"
    static let isDiscoverable = false
    static let openAppWhenRun = true

    @Parameter(title: "Link")
    var link: String

    init() {}

    init(link: String) {
        self.link = link
    }

    func perform() async throws -> some IntentResult {
        let link = self.link
        await MainActor.run { LiveActivityActions.openLink?(link) }
        return .result()
    }
}

/// "Done" or "Start/Stop timer" in the Live Activity. iOS runs a `LiveActivityIntent` in the app's
/// process, starting it in the background if needed, so the app's own data is updated directly.
struct TaskActionIntent: LiveActivityIntent {
    static let title: LocalizedStringResource = "Task action"
    static let isDiscoverable = false

    @Parameter(title: "Action")
    var payload: String

    init() {}

    init(payload: String) {
        self.payload = payload
    }

    func perform() async throws -> some IntentResult {
        let payload = self.payload
        await MainActor.run { LiveActivityActions.handler?(payload) }
        return .result()
    }
}

/// The arrows in the Live Activity: shows the previous or next open task. Needs no app data.
struct ShowTaskIntent: LiveActivityIntent {
    static let title: LocalizedStringResource = "Show another task"
    static let isDiscoverable = false

    @Parameter(title: "Step")
    var step: Int

    init() {}

    init(step: Int) {
        self.step = step
    }

    func perform() async throws -> some IntentResult {
        for activity in Activity<CountdownAttributes>.activities {
            var state = activity.content.state
            guard !state.tasks.isEmpty else { continue }
            let count = state.tasks.count
            state.index = ((state.index + step) % count + count) % count
            await activity.update(ActivityContent(state: state, staleDate: activity.content.staleDate))
        }
        return .result()
    }
}
