import SwiftUI

@main
struct DMXplayWatchApp: App {
    var body: some Scene {
        WindowGroup {
            WatchHomeView()
        }
    }
}

struct WatchHomeView: View {
    @Environment(\.openURL) private var openURL

    var body: some View {
        ScrollView {
            VStack(spacing: 8) {
                Text("DMXplay")
                    .font(.headline)
                    .foregroundStyle(Color(red: 0.024, green: 0.714, blue: 0.831))

                Button("Movies & Series") {
                    openPortal("/movies.html")
                }
                .tint(Color(red: 0.145, green: 0.388, blue: 0.922))

                Button("Live TV") {
                    openPortal("/live-tv.html")
                }

                Button("Music & Lyrics") {
                    openPortal("/music.html")
                }

                Button("Nollywood Hub") {
                    openPortal("/nollywood.html")
                }
            }
            .padding(.horizontal, 6)
        }
    }

    private func openPortal(_ path: String) {
        guard let url = URL(string: "https://dmxplay.site\(path)") else { return }
        openURL(url)
    }
}
