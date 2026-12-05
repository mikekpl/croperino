import SwiftUI
import UIKit
import SampleShared

/// Hosts the shared Compose sample screen (`sample-shared/src/iosMain/.../MainViewController.kt`).
struct ComposeView: UIViewControllerRepresentable {
    func makeUIViewController(context: Context) -> UIViewController {
        MainViewControllerKt.MainViewController()
    }

    func updateUIViewController(_ uiViewController: UIViewController, context: Context) {}
}

struct ContentView: View {
    var body: some View {
        // Compose's Scaffold handles safe-area insets itself.
        ComposeView()
            .ignoresSafeArea()
    }
}
