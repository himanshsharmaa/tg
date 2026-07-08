import SwiftUI
import SwiftData

public struct SyncView: View {
    @Environment(\.modelContext) private var context
    @Query private var bufferedFrames: [BufferedFrame]
    
    public init() {}
    
    private var pendingCount: Int {
        bufferedFrames.filter { $0.uploadStatus == "PENDING" }.count
    }
    
    private var uploadedCount: Int {
        bufferedFrames.filter { $0.uploadStatus == "UPLOADED" }.count
    }
    
    private var failedCount: Int {
        bufferedFrames.filter { $0.uploadStatus == "FAILED" }.count
    }
    
    private var totalBytes: Int64 {
        bufferedFrames.reduce(0) { $0 + $1.fileSizeBytes }
    }
    
    public var body: some View {
        ZStack {
            AppTheme.brandDarkBg.ignoresSafeArea()
            
            ScrollView {
                VStack(spacing: 24) {
                    Text("OFFLINE SYNCHRONIZATION")
                        .font(.title2)
                        .fontWeight(.bold)
                        .foregroundColor(.white)
                        .padding(.top, 16)
                    
                    // Sync Status Summary Card
                    VStack(alignment: .leading, spacing: 20) {
                        Text("Queue Telemetry")
                            .font(.headline)
                            .foregroundColor(.blue)
                        
                        Divider().background(Color.gray.opacity(0.3))
                        
                        HStack {
                            Text("Pending Uploads")
                                .foregroundColor(.white)
                            Spacer()
                            Text("\(pendingCount)")
                                .fontWeight(.bold)
                                .foregroundColor(.orange)
                        }
                        
                        HStack {
                            Text("Successfully Uploaded")
                                .foregroundColor(.white)
                            Spacer()
                            Text("\(uploadedCount)")
                                .fontWeight(.bold)
                                .foregroundColor(.green)
                        }
                        
                        HStack {
                            Text("Failed Attempts")
                                .foregroundColor(.white)
                            Spacer()
                            Text("\(failedCount)")
                                .fontWeight(.bold)
                                .foregroundColor(.red)
                        }
                        
                        HStack {
                            Text("Total Queue Size")
                                .foregroundColor(.white)
                            Spacer()
                            Text(formatBytes(totalBytes))
                                .fontWeight(.bold)
                                .foregroundColor(.blue)
                        }
                    }
                    .padding()
                    .neumorphicCard(isDark: true)
                    .padding(.horizontal)
                    
                    // Queue Management Actions Card
                    VStack(alignment: .leading, spacing: 16) {
                        Text("QUEUE MANAGEMENT")
                            .font(.headline)
                            .foregroundColor(.white)
                        
                        Button(action: {
                            // Clear all local frames
                            for frame in bufferedFrames {
                                context.delete(frame)
                            }
                            try? context.save()
                        }) {
                            Text("Clear Offline Buffer")
                                .fontWeight(.bold)
                                .foregroundColor(.red)
                                .frame(maxWidth: .infinity)
                        }
                        .buttonStyle(NeumorphicButtonStyle(isDark: true))
                    }
                    .padding()
                    .neumorphicCard(isDark: true)
                    .padding(.horizontal)
                }
                .padding(.bottom, 100)
            }
        }
    }
    
    private func formatBytes(_ bytes: Int64) -> String {
        let formatter = ByteCountFormatter()
        formatter.allowedUnits = [.useAll]
        formatter.countStyle = .file
        return formatter.string(fromByteCount: bytes)
    }
}
