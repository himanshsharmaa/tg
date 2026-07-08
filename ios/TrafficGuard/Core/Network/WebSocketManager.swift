import Foundation
import QuartzCore

public struct DetectionResult: Codable, Equatable {
    public let frameId: String?
    public let status: String
    public let hasViolation: Bool
    public let violationType: String?
    public let vehicleCount: Int
    public let trackId: Int?
    public let timestamp: Int64
    
    enum CodingKeys: String, CodingKey {
        case frameId = "frame_id"
        case status
        case hasViolation = "has_violation"
        case violationType = "violation_type"
        case vehicleCount = "vehicle_count"
        case trackId = "track_id"
        case timestamp
    }
}

public final class WebSocketManager: NSObject, ObservableObject {
    @Published public var isConnected = false
    @Published public var lastResult: DetectionResult?
    @Published var latencyMs: Int64 = 0
    
    private var webSocketTask: URLSessionWebSocketTask?
    private var heartbeatTimer: Timer?
    private var reconnectAttempt = 0
    private var shouldReconnect = true
    private var wsUrl = ""
    
    private var frameSendTimes: [String: Double] = [:]
    
    public override init() {
        super.init()
    }
    
    public func connect(url: String) {
        self.wsUrl = url
        self.shouldReconnect = true
        self.reconnectAttempt = 0
        self.doConnect()
    }
    
    public func disconnect() {
        self.shouldReconnect = false
        self.stopHeartbeat()
        webSocketTask?.cancel(with: .normalClosure, reason: nil)
        webSocketTask = nil
        self.isConnected = false
    }
    
    private func doConnect() {
        guard let url = URL(string: wsUrl) else { return }
        
        let session = URLSession(configuration: .default, delegate: self, delegateQueue: nil)
        webSocketTask = session.webSocketTask(with: url)
        webSocketTask?.resume()
        
        listenForMessages()
    }
    
    private func scheduleReconnect() {
        guard shouldReconnect else { return }
        
        reconnectAttempt += 1
        let baseDelay = 2.0
        let maxDelay = 30.0
        let delay = min(baseDelay * pow(1.5, Double(reconnectAttempt - 1)), maxDelay)
        
        print("Reconnecting WebSocket in \(delay) seconds...")
        DispatchQueue.main.asyncAfter(deadline: .now() + delay) { [weak self] in
            self?.doConnect()
        }
    }
    
    private func startHeartbeat() {
        stopHeartbeat()
        DispatchQueue.main.async { [weak self] in
            self?.heartbeatTimer = Timer.scheduledTimer(withTimeInterval: 30.0, repeats: true) { [weak self] _ in
                self?.sendHeartbeat()
            }
        }
    }
    
    private func stopHeartbeat() {
        heartbeatTimer?.invalidate()
        heartbeatTimer = nil
    }
    
    private func sendHeartbeat() {
        let heartbeatMsg: [String: Any] = [
            "type": "heartbeat",
            "timestamp": Int64(Date().timeIntervalSince1970 * 1000)
        ]
        
        if let jsonData = try? JSONSerialization.data(withJSONObject: heartbeatMsg, options: []),
           let jsonString = String(data: jsonData, encoding: .utf8) {
            webSocketTask?.send(.string(jsonString)) { error in
                if let error = error {
                    print("Heartbeat ping failure: \(error.localizedDescription)")
                }
            }
        }
    }
    
    private func listenForMessages() {
        webSocketTask?.receive { [weak self] result in
            guard let self = self else { return }
            switch result {
            case .success(let message):
                switch message {
                case .string(let text):
                    self.handleTextMessage(text)
                case .data(let data):
                    if let text = String(data: data, encoding: .utf8) {
                        self.handleTextMessage(text)
                    }
                @unknown default:
                    break
                }
                self.listenForMessages()
            case .failure(let error):
                print("WebSocket failed while receiving: \(error.localizedDescription)")
                self.isConnected = false
                self.stopHeartbeat()
                self.scheduleReconnect()
            }
        }
    }
    
    private func handleTextMessage(_ text: String) {
        if text.contains("\"type\":\"heartbeat_ack\"") || text.contains("\"type\":\"pong\"") {
            return
        }
        
        guard let data = text.data(using: .utf8) else { return }
        
        DispatchQueue.main.async { [weak self] in
            guard let self = self else { return }
            do {
                let result = try JSONDecoder().decode(DetectionResult.self, from: data)
                self.lastResult = result
                
                if let frameId = result.frameId, let sendTime = self.frameSendTimes.removeValue(forKey: frameId) {
                    let now = CACurrentMediaTime()
                    self.latencyMs = Int64((now - sendTime) * 1000)
                }
            } catch {
                print("WebSocket parse error: \(error.localizedDescription)")
            }
        }
    }
    
    public func sendFrame(frameId: String, metadata: [String: Any], jpegData: Data) -> Bool {
        guard isConnected, let task = webSocketTask else { return false }
        
        guard let jsonData = try? JSONSerialization.data(withJSONObject: metadata, options: []) else {
            return false
        }
        
        var packet = Data()
        
        // Write JSON Length as Big-Endian Int32
        var jsonLength = Int32(jsonData.count).bigEndian
        withUnsafeBytes(of: &jsonLength) { packet.append(contentsOf: $0) }
        
        packet.append(jsonData)
        packet.append(jpegData)
        
        frameSendTimes[frameId] = CACurrentMediaTime()
        
        task.send(.data(packet)) { error in
            if let error = error {
                print("Binary upload failed: \(error)")
            }
        }
        
        return true
    }
}

// ==================== Delegate Extension ====================

extension WebSocketManager: URLSessionWebSocketDelegate {
    public func urlSession(
        _ session: URLSession,
        webSocketTask: URLSessionWebSocketTask,
        didOpenWithProtocol protocol: String?
    ) {
        DispatchQueue.main.async { [weak self] in
            self?.isConnected = true
            self?.reconnectAttempt = 0
            self?.startHeartbeat()
        }
    }
    
    public func urlSession(
        _ session: URLSession,
        webSocketTask: URLSessionWebSocketTask,
        didCloseWith closeCode: URLSessionWebSocketTask.CloseCode,
        reason: Data?
    ) {
        DispatchQueue.main.async { [weak self] in
            self?.isConnected = false
            self?.stopHeartbeat()
            self?.scheduleReconnect()
        }
    }
}
