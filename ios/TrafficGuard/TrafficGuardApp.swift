import SwiftUI
import SwiftData

@main
struct TrafficGuardApp: App {
    // Bootstrap SwiftData Container
    var sharedModelContainer: ModelContainer = {
        let schema = Schema([
            BufferedFrame.self,
            EvidenceLog.self,
        ])
        let modelConfiguration = ModelConfiguration(schema: schema, isStoredInMemoryOnly: false)

        do {
            return try ModelContainer(for: schema, configurations: [modelConfiguration])
        } catch {
            fatalError("Could not create ModelContainer: \(error)")
        }
    }()

    var body: some Scene {
        WindowGroup {
            MainContainerView()
                .preferredColorScheme(.dark)
        }
        .modelContainer(sharedModelContainer)
    }
}

struct MainContainerView: View {
    @State private var selectedTab = "console"
    
    var body: some View {
        ZStack(alignment: .bottom) {
            // Screen View selector
            Group {
                switch selectedTab {
                case "console":
                    DashboardView()
                case "evidence":
                    EvidenceListView()
                case "detection":
                    LiveDetectionView(onBack: {
                        selectedTab = "console"
                    })
                case "sync":
                    SyncView()
                case "settings":
                    SettingsView()
                default:
                    DashboardView()
                }
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            
            // Custom floating neumorphic bottom navigation bar (hidden on camera screen)
            if selectedTab != "detection" {
                HStack(spacing: 0) {
                    TabButton(label: "Console", icon: "gauge.with.needle", isSelected: selectedTab == "console") {
                        selectedTab = "console"
                    }
                    
                    TabButton(label: "Evidence", icon: "folder", isSelected: selectedTab == "evidence") {
                        selectedTab = "evidence"
                    }
                    
                    // Large center camera button
                    Button(action: {
                        selectedTab = "detection"
                    }) {
                        ZStack {
                            Circle()
                                .fill(AppTheme.brandDarkBg)
                                .frame(width: 62, height: 62)
                                .neumorphic(isDark: true, cornerRadius: 31, blur: 4, offset: 2)
                            
                            Image(systemName: "camera.fill")
                                .font(.title)
                                .foregroundColor(.blue)
                        }
                    }
                    .clipShape(Circle())
                    .contentShape(Circle())
                    .frame(maxWidth: .infinity)
                    
                    TabButton(label: "Sync", icon: "arrow.triangle.2.circlepath", isSelected: selectedTab == "sync") {
                        selectedTab = "sync"
                    }
                    
                    TabButton(label: "Settings", icon: "gearshape", isSelected: selectedTab == "settings") {
                        selectedTab = "settings"
                    }
                }
                .padding(.horizontal, 8)
                .padding(.vertical, 12)
                .background(AppTheme.brandDarkBg)
                .cornerRadius(24)
                .neumorphic(isDark: true, cornerRadius: 24, blur: 8, offset: 4)
                .padding(.horizontal)
                .padding(.bottom, 12)
            }
        }
        .ignoresSafeArea(.keyboard, edges: .bottom)
    }
}

struct TabButton: View {
    let label: String
    let icon: String
    let isSelected: Bool
    let action: () -> Void
    
    var body: some View {
        Button(action: action) {
            VStack(spacing: 4) {
                Image(systemName: icon)
                    .font(.body)
                Text(label)
                    .font(.caption2)
            }
            .foregroundColor(isSelected ? .blue : .gray)
            .frame(width: 60, height: 60)
            .clipShape(Circle())
            .contentShape(Circle())
        }
        .frame(maxWidth: .infinity)
    }
}
