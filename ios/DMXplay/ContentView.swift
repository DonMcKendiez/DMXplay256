import SwiftUI
import WebKit

private let dmxPortalURL = URL(string: "https://dmxplay.site")!
private let dmxCobaltEndpoint = URL(string: "https://api.dmxplay.site/api/cobalt")!

struct ContentView: View {
    @State private var showDownloader = false
    @State private var downloadUrlInput = ""
    @State private var downloaderStatus = "Paste a YouTube or media link to resolve via Cobalt v10."
    @State private var isResolving = false
    @State private var resolvedDownloadURL: URL?

    var body: some View {
        ZStack(alignment: .bottomTrailing) {
            Color(red: 0.02, green: 0.035, blue: 0.08).ignoresSafeArea()

            DMXPortalWebView(url: dmxPortalURL)
                .ignoresSafeArea(edges: .bottom)

            Button {
                showDownloader = true
            } label: {
                Image(systemName: "arrow.down.circle.fill")
                    .font(.system(size: 26, weight: .bold))
                    .foregroundStyle(.white)
                    .frame(width: 52, height: 52)
                    .background(
                        LinearGradient(
                            colors: [Color(red: 0.145, green: 0.388, blue: 0.922), Color(red: 0.024, green: 0.714, blue: 0.831)],
                            startPoint: .topLeading,
                            endPoint: .bottomTrailing
                        )
                    )
                    .clipShape(Circle())
                    .shadow(radius: 8)
            }
            .padding(.trailing, 18)
            .padding(.bottom, 22)
            .accessibilityLabel("Open DMXplay Downloader")
        }
        .sheet(isPresented: $showDownloader) {
            NavigationStack {
                Form {
                    Section("Media Link") {
                        TextField("https://youtube.com/watch?v=...", text: $downloadUrlInput)
                            .textInputAutocapitalization(.never)
                            .autocorrectionDisabled()
                            .keyboardType(.URL)
                    }

                    Section {
                        Button {
                            Task { await resolveWithCobalt() }
                        } label: {
                            HStack {
                                if isResolving {
                                    ProgressView()
                                }
                                Text(isResolving ? "Resolving..." : "Resolve Download Link")
                                    .fontWeight(.semibold)
                            }
                        }
                        .disabled(isResolving || downloadUrlInput.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)

                        if let url = resolvedDownloadURL {
                            Link("Open Resolved File", destination: url)
                                .fontWeight(.bold)
                        }
                    }

                    Section("Status") {
                        Text(downloaderStatus)
                            .font(.footnote)
                            .foregroundStyle(.secondary)
                    }
                }
                .navigationTitle("DMXplay Downloader")
                .toolbar {
                    ToolbarItem(placement: .cancellationAction) {
                        Button("Close") { showDownloader = false }
                    }
                }
            }
            .preferredColorScheme(.dark)
        }
    }

    private func resolveWithCobalt() async {
        let trimmed = downloadUrlInput.trimmingCharacters(in: .whitespacesAndNewlines)
        guard let _ = URL(string: trimmed) else {
            downloaderStatus = "Please enter a valid URL."
            return
        }
        isResolving = true
        resolvedDownloadURL = nil
        defer { isResolving = false }

        do {
            var request = URLRequest(url: dmxCobaltEndpoint)
            request.httpMethod = "POST"
            request.setValue("application/json", forHTTPHeaderField: "Content-Type")
            request.setValue("application/json", forHTTPHeaderField: "Accept")
            let payload: [String: Any] = [
                "url": trimmed,
                "videoQuality": "720",
                "downloadMode": "auto"
            ]
            request.httpBody = try JSONSerialization.data(withJSONObject: payload)

            let (data, _) = try await URLSession.shared.data(for: request)
            if let json = try JSONSerialization.jsonObject(with: data) as? [String: Any],
               let urlStr = json["url"] as? String,
               let outUrl = URL(string: urlStr) {
                resolvedDownloadURL = outUrl
                downloaderStatus = "Ready! Tap Open Resolved File to download."
            } else if let json = try JSONSerialization.jsonObject(with: data) as? [String: Any],
                      let err = (json["error"] as? [String: Any])?["code"] as? String {
                downloaderStatus = "Cobalt returned: \(err)"
            } else {
                downloaderStatus = "No direct media URL returned for this link."
            }
        } catch {
            downloaderStatus = "Request failed: \(error.localizedDescription)"
        }
    }
}

struct DMXPortalWebView: UIViewRepresentable {
    let url: URL

    func makeCoordinator() -> Coordinator { Coordinator() }

    func makeUIView(context: Context) -> WKWebView {
        let config = WKWebViewConfiguration()
        config.allowsInlineMediaPlayback = true
        config.allowsAirPlayForMediaPlayback = true
        config.mediaTypesRequiringUserActionForPlayback = []

        let webView = WKWebView(frame: .zero, configuration: config)
        webView.customUserAgent = "DMXplayIOSApp/1.0"
        webView.isOpaque = false
        webView.backgroundColor = UIColor(red: 0.02, green: 0.035, blue: 0.08, alpha: 1.0)
        webView.navigationDelegate = context.coordinator
        webView.load(URLRequest(url: url))
        return webView
    }

    func updateUIView(_ uiView: WKWebView, context: Context) {}

    final class Coordinator: NSObject, WKNavigationDelegate {
        func webView(
            _ webView: WKWebView,
            decidePolicyFor navigationAction: WKNavigationAction,
            decisionHandler: @escaping (WKNavigationActionPolicy) -> Void
        ) {
            if let target = navigationAction.request.url,
               let host = target.host?.lowercased(),
               !host.hasSuffix("dmxplay.site") && navigationAction.targetFrame?.isMainFrame == true &&
               (host.contains("jjuma") || host.contains("pay") || host.contains("whatsapp")) {
                UIApplication.shared.open(target)
                decisionHandler(.cancel)
                return
            }
            decisionHandler(.allow)
        }
    }
}
