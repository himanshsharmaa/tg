import SwiftUI
import SwiftData
import AVFoundation

struct CameraPreviewView: UIViewRepresentable {
    let session: AVCaptureSession
    
    func makeUIView(context: Context) -> UIView {
        let view = UIView(frame: UIScreen.main.bounds)
        let previewLayer = AVCaptureVideoPreviewLayer(session: session)
        previewLayer.frame = view.frame
        previewLayer.videoGravity = .resizeAspectFill
        view.layer.addSublayer(previewLayer)
        return view
    }
    
    func updateUIView(_ uiView: UIView, context: Context) {}
}

public struct LiveDetectionView: View {
    @Environment(\.modelContext) private var modelContext
    @Environment(\.scenePhase) private var scenePhase
    
    @StateObject private var webSocketManager = WebSocketManager()
    @StateObject private var locationManager = LocationManager.shared
    
    @AppStorage("upload_fps") private var uploadFps = 5
    @AppStorage("jpeg_quality") private var jpegQuality = 75
    @AppStorage("resolution") private var resolution = "960x540"
    @AppStorage("ws_url") private var wsUrl = "wss://uncle.gov.in/ws/device_01"
    
    private let frameProcessor = FrameProcessor()
    private let coordinator = CameraCoordinator()
    
    @State private var isProcessing = false
    @State private var sentFramesCache: [String: Data] = [:]
    
    private let onBack: () -> Void
    
    public init(onBack: @escaping () -> Void) {
        self.onBack = onBack
    }
    
    public var body: some View {
        ZStack {
            AppTheme.brandDarkBg.ignoresSafeArea()
            
            VStack(spacing: 20) {
                // Header Bar with Back Button
                HStack {
                    Button(action: {
                        frameProcessor.stopCapture()
                        webSocketManager.disconnect()
                        locationManager.stopTracking()
                        isProcessing = false
                        onBack()
                    }) {
                        HStack {
                            Image(systemName: "chevron.left")
                            Text("Back")
                        }
                        .foregroundColor(.blue)
                        .fontWeight(.semibold)
                    }
                    Spacer()
                    Text("LIVE CAMERA")
                        .font(.headline)
                        .foregroundColor(.white)
                    Spacer()
                    Image(systemName: "chevron.left").opacity(0) // Balance alignment
                }
                .padding(.horizontal)
                .padding(.top, 8)

                // Viewfinder Container
                ZStack {
                    RoundedRectangle(cornerRadius: 24)
                        .fill(Color.black)
                        .frame(height: 360)
                        .neumorphic(isDark: true)
                    
                    if isProcessing {
                        CameraPreviewView(session: frameProcessor.captureSession)
                            .clipShape(RoundedRectangle(cornerRadius: 24))
                            .frame(height: 360)
                    } else {
                        Text("No Video Feed")
                            .foregroundColor(.gray)
                    }
                }
                .padding(.horizontal)
                
                // Telemetry Console
                VStack(alignment: .leading, spacing: 12) {
                    HStack {
                        Text("CONNECTION STATUS")
                            .font(.caption)
                            .foregroundColor(.gray)
                        Spacer()
                        Text(webSocketManager.isConnected ? "WebSocket Connected" : "Local Buffering")
                            .font(.caption)
                            .fontWeight(.bold)
                            .foregroundColor(webSocketManager.isConnected ? .green : .orange)
                    }
                    
                    HStack {
                        Text("LATITUDE")
                            .font(.caption)
                            .foregroundColor(.gray)
                        Spacer()
                        Text(String(format: "%.5f", locationManager.lastLocation?.coordinate.latitude ?? 0.0))
                            .font(.system(.body, design: .monospaced))
                            .foregroundColor(.white)
                    }
                    
                    HStack {
                        Text("LONGITUDE")
                            .font(.caption)
                            .foregroundColor(.gray)
                        Spacer()
                        Text(String(format: "%.5f", locationManager.lastLocation?.coordinate.longitude ?? 0.0))
                            .font(.system(.body, design: .monospaced))
                            .foregroundColor(.white)
                    }
                }
                .padding()
                .neumorphicCard(isDark: true)
                .padding(.horizontal)
                
                // Process Control Buttons (START and STOP)
                HStack(spacing: 16) {
                    // STOP Button
                    Button(action: {
                        frameProcessor.stopCapture()
                        webSocketManager.disconnect()
                        locationManager.stopTracking()
                        isProcessing = false
                    }) {
                        HStack {
                            Image(systemName: "stop.fill")
                            Text("STOP")
                        }
                        .fontWeight(.bold)
                        .foregroundColor(.white)
                        .frame(maxWidth: .infinity)
                    }
                    .buttonStyle(NeumorphicButtonStyle(isDark: true))
                    .disabled(!isProcessing)
                    .opacity(isProcessing ? 1.0 : 0.5)
                    
                    // START Button
                    Button(action: {
                        // Apply User Configurations
                        frameProcessor.targetFps = Double(uploadFps)
                        frameProcessor.targetQuality = CGFloat(jpegQuality) / 100.0
                        
                        let parts = resolution.split(separator: "x")
                        if parts.count == 2, let w = Double(parts[0]), let h = Double(parts[1]) {
                            frameProcessor.targetWidth = CGFloat(w)
                            frameProcessor.targetHeight = CGFloat(h)
                        }
                        
                        webSocketManager.connect(url: wsUrl)
                        locationManager.startTracking()
                        coordinator.onFrameProcessed = { jpegData, width, height in
                            self.handleFrameProcessed(jpegData: jpegData, width: width, height: height)
                        }
                        frameProcessor.delegate = coordinator
                        frameProcessor.startCapture()
                        isProcessing = true
                    }) {
                        HStack {
                            Image(systemName: "play.fill")
                            Text("START")
                        }
                        .fontWeight(.bold)
                        .foregroundColor(.white)
                        .frame(maxWidth: .infinity)
                    }
                    .buttonStyle(NeumorphicButtonStyle(isDark: true))
                    .disabled(isProcessing)
                    .opacity(!isProcessing ? 1.0 : 0.5)
                }
                .padding(.horizontal)
            }
        }
        .onDisappear {
            frameProcessor.stopCapture()
            webSocketManager.disconnect()
            locationManager.stopTracking()
            isProcessing = false
        }
        .onChange(of: scenePhase) { newPhase in
            if newPhase == .background || newPhase == .inactive {
                frameProcessor.stopCapture()
                webSocketManager.disconnect()
                locationManager.stopTracking()
                isProcessing = false
            }
        }
        .onChange(of: webSocketManager.lastResult) { newResult in
            guard let result = newResult, result.hasViolation else { return }
            guard let frameId = result.frameId else { return }
            
            // Retrieve image bytes from cache
            if let jpegData = sentFramesCache[frameId] {
                // Save evidence image to disk
                let fileName = "ev_\(frameId).jpg"
                let fileManager = FileManager.default
                if let supportDir = try? fileManager.url(for: .applicationSupportDirectory, in: .userDomainMask, appropriateFor: nil, create: true) {
                    let fileURL = supportDir.appendingPathComponent(fileName)
                    try? jpegData.write(to: fileURL)
                    
                    // Create and insert EvidenceLog
                    let log = EvidenceLog(
                        frameId: frameId,
                        deviceId: "device_01",
                        timestamp: result.timestamp,
                        violationType: result.violationType ?? "UNKNOWN",
                        violationLabel: result.violationType ?? "UNKNOWN",
                        confidence: 0.85,
                        helmetDetected: !(result.violationType?.lowercased().contains("helmet") == true),
                        latitude: locationManager.lastLocation?.coordinate.latitude ?? 0.0,
                        longitude: locationManager.lastLocation?.coordinate.longitude ?? 0.0,
                        originalImagePath: fileURL.path
                    )
                    
                    modelContext.insert(log)
                    try? modelContext.save()
                    print("Saved local iOS evidence: \(fileURL.path)")
                }
                
                sentFramesCache.removeValue(forKey: frameId)
            }
        }
    }
}

// ==================== Frame Delegate Binding ====================

extension LiveDetectionView {
    private func handleFrameProcessed(jpegData: Data, width: Int, height: Int) {
        let frameId = UUID().uuidString
        let timestamp = Int64(Date().timeIntervalSince1970 * 1000)
        let lat = locationManager.lastLocation?.coordinate.latitude ?? 0.0
        let lng = locationManager.lastLocation?.coordinate.longitude ?? 0.0
        
        let metadata: [String: Any] = [
            "device_id": "device_01",
            "frame_id": frameId,
            "timestamp": timestamp,
            "latitude": lat,
            "longitude": lng,
            "speed": locationManager.speed
        ]
        
        // Cache frame locally in view state
        DispatchQueue.main.async {
            self.sentFramesCache[frameId] = jpegData
            if self.sentFramesCache.count > 50 {
                if let firstKey = self.sentFramesCache.keys.first {
                    self.sentFramesCache.removeValue(forKey: firstKey)
                }
            }
        }
        
        // 1. Attempt Live WebSocket Stream
        let sent = webSocketManager.sendFrame(frameId: frameId, metadata: metadata, jpegData: jpegData)
        
        // 2. Fallback to Local SQL Buffer on connection failure
        if !sent {
            // Write image to disk
            let fileName = "\(frameId).jpg"
            let fileManager = FileManager.default
            if let supportDir = try? fileManager.url(for: .applicationSupportDirectory, in: .userDomainMask, appropriateFor: nil, create: true) {
                let fileURL = supportDir.appendingPathComponent(fileName)
                try? jpegData.write(to: fileURL)
                
                // Add entity to SwiftData
                let newFrame = BufferedFrame(
                    id: frameId,
                    deviceId: "device_01",
                    timestamp: timestamp,
                    filePath: fileURL.path,
                    latitude: lat,
                    longitude: lng,
                    accuracy: Float(locationManager.lastLocation?.horizontalAccuracy ?? 0),
                    speed: Float(locationManager.speed),
                    heading: Float(locationManager.heading),
                    width: width,
                    height: height,
                    jpegQuality: 75,
                    fileSizeBytes: Int64(jpegData.count)
                )
                
                DispatchQueue.main.async {
                    self.modelContext.insert(newFrame)
                    try? self.modelContext.save()
                }
            }
        }
    }
}

public final class CameraCoordinator: FrameProcessorDelegate {
    var onFrameProcessed: ((Data, Int, Int) -> Void)?
    
    public init() {}
    
    public func didProcessFrame(jpegData: Data, width: Int, height: Int) {
        onFrameProcessed?(jpegData, width, height)
    }
}
