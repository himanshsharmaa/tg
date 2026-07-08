import Foundation
import SwiftData

@Model
public final class EvidenceLog {
    @Attribute(.unique) public var id: String
    public var frameId: String
    public var deviceId: String
    public var timestamp: Int64
    
    public var violationType: String
    public var violationLabel: String
    public var plateNumber: String?
    public var trackId: String?
    public var confidence: Float
    public var helmetDetected: Bool
    public var riderCount: Int
    
    public var boxLeft: Float
    public var boxTop: Float
    public var boxRight: Float
    public var boxBottom: Float
    
    public var plateBoxLeft: Float
    public var plateBoxTop: Float
    public var plateBoxRight: Float
    public var plateBoxBottom: Float
    
    public var latitude: Double
    public var longitude: Double
    
    public var originalImagePath: String
    public var annotatedImagePath: String?
    
    public var isSynced: Bool
    public var createdAt: Int64
    public var notes: String?
    
    public init(
        id: String = UUID().uuidString,
        frameId: String,
        deviceId: String,
        timestamp: Int64,
        violationType: String,
        violationLabel: String,
        plateNumber: String? = nil,
        trackId: String? = nil,
        confidence: Float,
        helmetDetected: Bool,
        riderCount: Int = 1,
        boxLeft: Float = 0.0,
        boxTop: Float = 0.0,
        boxRight: Float = 1.0,
        boxBottom: Float = 1.0,
        plateBoxLeft: Float = 0.0,
        plateBoxTop: Float = 0.0,
        plateBoxRight: Float = 1.0,
        plateBoxBottom: Float = 1.0,
        latitude: Double,
        longitude: Double,
        originalImagePath: String,
        annotatedImagePath: String? = nil,
        isSynced: Bool = false
    ) {
        self.id = id
        self.frameId = frameId
        self.deviceId = deviceId
        self.timestamp = timestamp
        self.violationType = violationType
        self.violationLabel = violationLabel
        self.plateNumber = plateNumber
        self.trackId = trackId
        self.confidence = confidence
        self.helmetDetected = helmetDetected
        self.riderCount = riderCount
        self.boxLeft = boxLeft
        self.boxTop = boxTop
        self.boxRight = boxRight
        self.boxBottom = boxBottom
        self.plateBoxLeft = plateBoxLeft
        self.plateBoxTop = plateBoxTop
        self.plateBoxRight = plateBoxRight
        self.plateBoxBottom = plateBoxBottom
        self.latitude = latitude
        self.longitude = longitude
        self.originalImagePath = originalImagePath
        self.annotatedImagePath = annotatedImagePath
        self.isSynced = isSynced
        self.createdAt = Int64(Date().timeIntervalSince1970 * 1000)
    }
}
