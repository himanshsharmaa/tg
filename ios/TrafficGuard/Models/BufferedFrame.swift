import Foundation
import SwiftData

@Model
public final class BufferedFrame {
    @Attribute(.unique) public var id: String
    public var deviceId: String
    public var timestamp: Int64
    public var filePath: String
    public var latitude: Double
    public var longitude: Double
    public var accuracy: Float
    public var speed: Float
    public var heading: Float
    public var width: Int
    public var height: Int
    public var jpegQuality: Int
    public var fileSizeBytes: Int64
    public var uploadStatus: String // "PENDING", "UPLOADING", "UPLOADED", "FAILED"
    public var retryCount: Int
    public var createdAt: Int64
    public var uploadedAt: Int64?
    public var errorMessage: String?

    public init(
        id: String = UUID().uuidString,
        deviceId: String,
        timestamp: Int64,
        filePath: String,
        latitude: Double,
        longitude: Double,
        accuracy: Float,
        speed: Float,
        heading: Float,
        width: Int,
        height: Int,
        jpegQuality: Int,
        fileSizeBytes: Int64
    ) {
        self.id = id
        self.deviceId = deviceId
        self.timestamp = timestamp
        self.filePath = filePath
        self.latitude = latitude
        self.longitude = longitude
        self.accuracy = accuracy
        self.speed = speed
        self.heading = heading
        self.width = width
        self.height = height
        self.jpegQuality = jpegQuality
        self.fileSizeBytes = fileSizeBytes
        self.uploadStatus = "PENDING"
        self.retryCount = 0
        self.createdAt = Int64(Date().timeIntervalSince1970 * 1000)
    }
}
