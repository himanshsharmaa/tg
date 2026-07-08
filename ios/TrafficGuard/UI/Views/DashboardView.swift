import SwiftUI
import SwiftData

public struct DashboardView: View {
    @Environment(\.modelContext) private var context
    @Query(sort: \BufferedFrame.timestamp, order: .reverse) private var bufferedFrames: [BufferedFrame]
    @Query(sort: \EvidenceLog.timestamp, order: .reverse) private var evidenceLogs: [EvidenceLog]
    
    @StateObject private var locationManager = LocationManager.shared
    @StateObject private var webSocketManager = WebSocketManager()
    
    @State private var selectedEvidence: EvidenceLog?
    
    @AppStorage("ws_url") private var wsUrl = "wss://uncle.gov.in/ws/device_01"
    @AppStorage("dark_mode") private var darkMode = true
    
    @Environment(\.scenePhase) private var scenePhase
    
    public init() {}
    
    private var latestLogs: [EvidenceLog] {
        Array(evidenceLogs.prefix(4))
    }
    
    public var body: some View {
        ZStack {
            AppTheme.brandDarkBg.ignoresSafeArea()
            
            ScrollView {
                VStack(spacing: 24) {
                    // Top Header
                    HStack {
                        VStack(alignment: .leading) {
                            Text("Welcome")
                                .font(.subheadline)
                                .foregroundColor(.gray)
                            Text("Status: Active")
                                .font(.title3)
                                .fontWeight(.bold)
                                .foregroundColor(.blue)
                        }
                        Spacer()
                        Button(action: {
                            darkMode.toggle()
                        }) {
                            Image(systemName: darkMode ? "sun.max.fill" : "moon.fill")
                                .foregroundColor(.blue)
                                .font(.title3)
                        }
                    }
                    .padding(.horizontal)
                    .padding(.top, 16)
                    
                    // System Telemetry Card
                    VStack(alignment: .leading, spacing: 20) {
                        Text("System Telemetry")
                            .font(.headline)
                            .foregroundColor(.blue)
                            .fontWeight(.bold)
                        
                        Divider().background(Color.gray.opacity(0.3))
                        
                        TelemetryRow(label: "Network Status", statusColor: .green, statusText: "Connected")
                        
                        TelemetryRow(
                            label: "WebSocket Connection",
                            statusColor: webSocketManager.isConnected ? .green : .red,
                            statusText: webSocketManager.isConnected ? "Connected" : "Disconnected"
                        )
                        
                        TelemetryRow(
                            label: "GPS Tracker",
                            statusColor: locationManager.lastLocation != nil ? .green : .orange,
                            statusText: locationManager.lastLocation != nil ? "Ready" : "Acquiring..."
                        )
                        
                        TelemetryRow(
                            label: "Offline Buffer",
                            statusColor: bufferedFrames.isEmpty ? .gray : .orange,
                            statusText: "\(bufferedFrames.count) Frames queued"
                        )
                    }
                    .padding()
                    .neumorphicCard(isDark: true)
                    .padding(.horizontal)
                    
                    // Recent Violations Logs Feed
                    VStack(alignment: .leading, spacing: 16) {
                        Text("Recent Violations Logs")
                            .font(.headline)
                            .foregroundColor(.white)
                            .fontWeight(.bold)
                        
                        if latestLogs.isEmpty {
                            VStack {
                                Text("No violations logged yet")
                                    .foregroundColor(.gray)
                                    .font(.subheadline)
                                    .padding(.vertical, 24)
                            }
                            .frame(maxWidth: .infinity)
                            .neumorphicCard(isDark: true)
                        } else {
                            ForEach(latestLogs) { log in
                                Button(action: {
                                    selectedEvidence = log
                                }) {
                                    HStack {
                                        VStack(alignment: .leading, spacing: 4) {
                                            Text(log.violationLabel.uppercased())
                                                .font(.subheadline)
                                                .fontWeight(.bold)
                                                .foregroundColor(.white)
                                            
                                            Text("Plate: \(log.plateNumber ?? "NO PLATE") | Conf: \(Int(log.confidence * 100))%")
                                                .font(.caption)
                                                .foregroundColor(.gray)
                                        }
                                        Spacer()
                                        Text(formatTimestamp(log.timestamp))
                                            .font(.caption2)
                                            .foregroundColor(.blue)
                                    }
                                    .padding()
                                    .neumorphicCard(isDark: true)
                                }
                                .buttonStyle(PlainButtonStyle())
                            }
                        }
                    }
                    .padding(.horizontal)
                }
                .padding(.bottom, 100)
            }
        }
        .sheet(item: $selectedEvidence) { log in
            EvidenceDetailView(evidence: log)
        }
        .onAppear {
            locationManager.requestPermissions()
            locationManager.startTracking()
        }
        .onDisappear {
            locationManager.stopTracking()
        }
        .onChange(of: scenePhase) { newPhase in
            if newPhase == .background || newPhase == .inactive {
                locationManager.stopTracking()
            } else if newPhase == .active {
                locationManager.startTracking()
            }
        }
    }
    
    private func formatTimestamp(_ timestamp: Int64) -> String {
        let date = Date(timeIntervalSince1970: Double(timestamp) / 1000.0)
        let formatter = DateFormatter()
        formatter.dateFormat = "MM-dd HH:mm"
        return formatter.string(from: date)
    }
}

struct TelemetryRow: View {
    let label: String
    let statusColor: Color
    let statusText: String
    
    var body: some View {
        HStack {
            Circle()
                .fill(statusColor)
                .frame(width: 8, height: 8)
            Text(label)
                .foregroundColor(.white)
                .font(.body)
            Spacer()
            Text(statusText)
                .foregroundColor(.gray)
                .font(.subheadline)
        }
    }
}
