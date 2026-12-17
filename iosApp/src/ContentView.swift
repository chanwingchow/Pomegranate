import UIKit
import SwiftUI
import KotlinModules

@MainActor
private final class TabSelection: ObservableObject {
    @Published var selected = 1
    @Published private(set) var labels: [String] = []

    lazy var tabs = MainTabs { [weak self] index, labels in
        guard let self else { return }
        if self.labels != labels { self.labels = labels }
        if labels.indices.contains(index.intValue), self.selected != index.intValue {
            self.selected = index.intValue
        }
    }
    lazy var content = tabs.controller()

    var binding: Binding<Int> {
        Binding(get: { self.selected }, set: { index in
            guard self.labels.indices.contains(index), index != self.selected else { return }
            self.selected = index
            self.tabs.select(index: Int32(index))
        })
    }
}

// Each native tab has a host, but the window owns just one Compose tree and back stack.
private final class TabHost: UIViewController {
    var content: UIViewController?
    private var transitionImage: UIView?

    override func viewWillAppear(_ animated: Bool) {
        super.viewWillAppear(animated)
        guard let content, content.parent !== self else { return }
        if let previous = content.parent as? TabHost {
            // Keep the outgoing tab painted only for the system transition.
            if previous.view.window != nil, let image = content.view.snapshotView(afterScreenUpdates: false) {
                previous.transitionImage = image
                previous.view.addSubview(image)
            }
            content.willMove(toParent: nil)
            content.view.removeFromSuperview()
            content.removeFromParent()
        }
        transitionImage?.removeFromSuperview()
        transitionImage = nil
        addChild(content)
        content.view.frame = view.bounds
        content.view.autoresizingMask = [.flexibleWidth, .flexibleHeight]
        view.addSubview(content.view)
        content.didMove(toParent: self)
    }

    override func viewDidDisappear(_ animated: Bool) {
        super.viewDidDisappear(animated)
        transitionImage?.removeFromSuperview()
        transitionImage = nil
    }
}

private struct ComposeView: UIViewControllerRepresentable {
    let selection: TabSelection
    let vertical: Bool

    func makeUIViewController(context: Context) -> TabHost {
        selection.tabs.setVerticalBar(enabled: vertical)
        let host = TabHost()
        host.content = selection.content
        return host
    }

    func updateUIViewController(_ host: TabHost, context: Context) {
        selection.tabs.setVerticalBar(enabled: vertical)
    }
}

struct ContentView: View {
    @StateObject private var selection = TabSelection()

    var body: some View {
        #if compiler(>=6.4)
        if #available(iOS 27.1, *) {
            AdaptiveContent(selection: selection)
        } else {
            ComposeView(selection: selection, vertical: false).ignoresSafeArea()
        }
        #else
        ComposeView(selection: selection, vertical: false).ignoresSafeArea()
        #endif
    }
}

#if compiler(>=6.4)
@available(iOS 27.1, *)
private struct AdaptiveContent: View {
    @ObservedObject var selection: TabSelection
    @Environment(\.toolbarVerticalEdge) private var edge
    private let icons = ["square.grid.2x2.fill", "clock.fill", "person.fill"]

    var body: some View {
        if edge != nil {
            TabView(selection: selection.binding) {
                ForEach(icons.indices, id: \.self) { index in
                    let label = selection.labels.indices.contains(index) ? selection.labels[index] : ""
                    Tab(label, systemImage: icons[index], value: index) {
                        ComposeView(selection: selection, vertical: true)
                            .ignoresSafeArea()
                            .toolbarVisibility(selection.labels.isEmpty ? .hidden : .visible, for: .tabBar)
                    }
                }
            }
        } else {
            ComposeView(selection: selection, vertical: false).ignoresSafeArea()
        }
    }
}
#endif
