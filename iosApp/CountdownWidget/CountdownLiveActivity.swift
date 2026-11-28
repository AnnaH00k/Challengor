import ActivityKit
import AppIntents
import SwiftUI
import WidgetKit

private let todayLink = URL(string: "challengor://today")!

/// Opens the app straight into a note (`kind: "note"`) or the camera (`"photo"`) for the task's challenge.
private func diaryLink(_ kind: String, task: CountdownAttributes.OpenTask, day: String) -> URL {
    var components = URLComponents()
    components.scheme = "challengor"
    components.host = "diary"
    components.queryItems = [
        URLQueryItem(name: "kind", value: kind),
        URLQueryItem(name: "p", value: task.participation),
        URLQueryItem(name: "d", value: day),
    ]
    return components.url ?? todayLink
}

/// The end-of-day countdown on the Lock Screen and in the Dynamic Island.
///
/// Shows one open task at a time, switched with the arrows: iOS gives a Lock Screen Live Activity at
/// most 160 pt of height and clips the rest.
struct CountdownLiveActivity: Widget {
    var body: some WidgetConfiguration {
        ActivityConfiguration(for: CountdownAttributes.self) { context in
            LockScreenView(attributes: context.attributes, state: context.state)
                .padding(.horizontal, 16)
                .padding(.vertical, 14)
                .activityBackgroundTint(Color.black.opacity(0.75))
                .activitySystemActionForegroundColor(.white)
                .widgetURL(todayLink)
        } dynamicIsland: { context in
            DynamicIsland {
                DynamicIslandExpandedRegion(.leading) {
                    Label(context.state.title, systemImage: "checklist")
                        .font(.subheadline.bold())
                        .lineLimit(1)
                }
                DynamicIslandExpandedRegion(.trailing) {
                    Countdown(attributes: context.attributes)
                        .font(.title3.monospacedDigit().bold())
                        .frame(width: 100, alignment: .trailing)
                }
                DynamicIslandExpandedRegion(.bottom) {
                    if let task = context.state.current {
                        VStack(alignment: .leading, spacing: 8) {
                            TaskInfo(task: task, state: context.state)
                            TaskControls(task: task, count: context.state.tasks.count, day: context.attributes.day)
                        }
                    }
                }
            } compactLeading: {
                Image(systemName: "checklist")
            } compactTrailing: {
                Countdown(attributes: context.attributes)
                    .font(.caption.monospacedDigit())
                    .frame(width: 64)
            } minimal: {
                Image(systemName: "hourglass")
            }
            .widgetURL(todayLink)
        }
    }
}

/// Counts down to midnight. iOS updates the text itself, without waking the app.
private struct Countdown: View {
    let attributes: CountdownAttributes

    var body: some View {
        Text(timerInterval: attributes.startsAt...max(attributes.startsAt, attributes.endsAt), countsDown: true)
            .multilineTextAlignment(.trailing)
    }
}

private struct LockScreenView: View {
    let attributes: CountdownAttributes
    let state: CountdownAttributes.ContentState

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack(alignment: .center, spacing: 12) {
                Text(state.title)
                    .font(.subheadline.bold())
                    .lineLimit(1)
                    .frame(maxWidth: .infinity, alignment: .leading)
                // A timer text takes all the width it gets; a fixed width keeps the rest on screen.
                Countdown(attributes: attributes)
                    .font(.title2.monospacedDigit().bold())
                    .frame(width: 118, alignment: .trailing)
            }
            if let task = state.current {
                TaskInfo(task: task, state: state)
                TaskControls(task: task, count: state.tasks.count, day: attributes.day)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .foregroundStyle(.white)
    }
}

/// "2 of 5 · Reading", the task's title and its progress or running timer.
private struct TaskInfo: View {
    let task: CountdownAttributes.OpenTask
    let state: CountdownAttributes.ContentState

    private var position: String {
        let total = state.tasks.count + state.more
        let index = state.tasks.firstIndex { $0.key == task.key } ?? 0
        return total > 1 ? "\(index + 1) of \(total) · \(task.challenge)" : task.challenge
    }

    var body: some View {
        HStack(alignment: .lastTextBaseline, spacing: 8) {
            VStack(alignment: .leading, spacing: 1) {
                Text(position).font(.caption2).foregroundStyle(.white.opacity(0.65)).lineLimit(1)
                Text(task.title).font(.headline).lineLimit(1)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            if let since = task.runningSince {
                // Counts up while the task's timer runs.
                Text(timerInterval: since...Date.distantFuture, countsDown: false)
                    .font(.subheadline.monospacedDigit().bold())
                    .foregroundStyle(.green)
                    .multilineTextAlignment(.trailing)
                    .frame(width: 72, alignment: .trailing)
            } else if !task.progress.isEmpty {
                Text(task.progress).font(.subheadline.monospacedDigit()).lineLimit(1)
            }
        }
    }
}

/// ‹  [Done | Start | Stop]  note  photo  ›
private struct TaskControls: View {
    let task: CountdownAttributes.OpenTask
    let count: Int
    let day: String

    var body: some View {
        HStack(spacing: 6) {
            if count > 1 {
                Button(intent: ShowTaskIntent(step: -1)) { icon("chevron.left") }.buttonStyle(.plain)
            }
            mainButton
            if task.notes {
                Button(intent: OpenDiaryIntent(link: diaryLink("note", task: task, day: day).absoluteString)) {
                    icon("square.and.pencil")
                }
                .buttonStyle(.plain)
            }
            if task.photos {
                Button(intent: OpenDiaryIntent(link: diaryLink("photo", task: task, day: day).absoluteString)) {
                    icon("camera")
                }
                .buttonStyle(.plain)
            }
            if count > 1 {
                Button(intent: ShowTaskIntent(step: 1)) { icon("chevron.right") }.buttonStyle(.plain)
            }
        }
    }

    @ViewBuilder
    private var mainButton: some View {
        if !task.done.isEmpty {
            Button(intent: TaskActionIntent(payload: task.done)) {
                pill("Done", systemImage: "checkmark", tint: .green)
            }
            .buttonStyle(.plain)
        } else if !task.timer.isEmpty {
            let running = task.runningSince != nil
            Button(intent: TaskActionIntent(payload: task.timer)) {
                pill(running ? "Stop" : "Start timer", systemImage: running ? "stop.fill" : "play.fill", tint: running ? .orange : .green)
            }
            .buttonStyle(.plain)
        } else {
            Link(destination: todayLink) { pill("Open", systemImage: "arrow.up.forward.app", tint: .green) }
        }
    }

    private func pill(_ title: String, systemImage: String, tint: Color) -> some View {
        Label(title, systemImage: systemImage)
            .font(.subheadline.bold())
            .lineLimit(1)
            .frame(maxWidth: .infinity, minHeight: 32)
            .background(tint.opacity(0.35), in: Capsule())
    }

    private func icon(_ name: String) -> some View {
        Image(systemName: name)
            .font(.subheadline.bold())
            .frame(width: 36, height: 32)
            .background(Color.white.opacity(0.15), in: Capsule())
    }
}
