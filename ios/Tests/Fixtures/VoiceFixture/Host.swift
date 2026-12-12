import UIKit

@main
final class AppDelegate: UIResponder, UIApplicationDelegate {}

@objc(VoiceFixtureSceneDelegate)
final class SceneDelegate: UIResponder, UIWindowSceneDelegate {
    var window: UIWindow?

    func scene(
        _ scene: UIScene,
        willConnectTo session: UISceneSession,
        options connectionOptions: UIScene.ConnectionOptions
    ) {
        guard let windowScene = scene as? UIWindowScene else { return }
        let window = UIWindow(windowScene: windowScene)
        window.rootViewController = ShareHostViewController()
        self.window = window
        window.makeKeyAndVisible()
    }
}

private final class ShareHostViewController: UIViewController {
    override func viewDidLoad() {
        super.viewDidLoad()
        view.backgroundColor = .systemBackground

        let button = UIButton(configuration: .filled())
        button.setTitle("分享合成录音", for: .normal)
        button.addTarget(self, action: #selector(shareRecording(_:)), for: .touchUpInside)
        button.translatesAutoresizingMaskIntoConstraints = false
        view.addSubview(button)
        NSLayoutConstraint.activate([
            button.centerXAnchor.constraint(equalTo: view.safeAreaLayoutGuide.centerXAnchor),
            button.centerYAnchor.constraint(equalTo: view.safeAreaLayoutGuide.centerYAnchor),
            button.heightAnchor.constraint(greaterThanOrEqualToConstant: 44),
        ])
    }

    @objc private func shareRecording(_ sender: UIButton) {
        guard let recording = Bundle.main.url(forResource: "合成语音备忘录", withExtension: "m4a") else {
            let alert = UIAlertController(title: "缺少合成录音", message: nil, preferredStyle: .alert)
            alert.addAction(UIAlertAction(title: "确定", style: .default))
            present(alert, animated: true)
            return
        }
        let share = UIActivityViewController(activityItems: [recording], applicationActivities: nil)
        share.popoverPresentationController?.sourceView = sender
        share.popoverPresentationController?.sourceRect = sender.bounds
        present(share, animated: true)
    }
}
