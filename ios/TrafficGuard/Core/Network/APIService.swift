import Foundation

public final class APIService {
    public static let shared = APIService()
    
    private let session = URLSession.shared
    
    private init() {}
    
    public func uploadFrame(
        deviceId: String,
        frameId: String,
        timestamp: Int64,
        latitude: Double,
        longitude: Double,
        jpegData: Data,
        baseUrl: String
    ) async throws -> Bool {
        guard let url = URL(string: "\(baseUrl)/api/v1/frames/upload") else {
            return false
        }
        
        var request = URLRequest(url: url)
        request.httpMethod = "POST"
        request.setValue("image/jpeg", forHTTPHeaderField: "Content-Type")
        request.setValue(deviceId, forHTTPHeaderField: "X-Device-ID")
        request.setValue(frameId, forHTTPHeaderField: "X-Frame-ID")
        request.setValue(String(timestamp), forHTTPHeaderField: "X-Timestamp")
        request.setValue(String(latitude), forHTTPHeaderField: "X-GPS-Lat")
        request.setValue(String(longitude), forHTTPHeaderField: "X-GPS-Lng")
        
        request.httpBody = jpegData
        
        let (_, response) = try await session.data(for: request)
        guard let httpResponse = response as? HTTPURLResponse else { return false }
        return httpResponse.statusCode == 200 || httpResponse.statusCode == 201
    }
    
    public func getViolations(baseUrl: String) async throws -> [ViolationDto] {
        guard let url = URL(string: "\(baseUrl)/api/v1/admin/violations?limit=100") else {
            return []
        }
        
        var request = URLRequest(url: url)
        request.httpMethod = "GET"
        request.setValue("application/json", forHTTPHeaderField: "Accept")
        request.setValue("true", forHTTPHeaderField: "ngrok-skip-browser-warning")
        
        let (data, response) = try await session.data(for: request)
        guard let httpResponse = response as? HTTPURLResponse, httpResponse.statusCode == 200 else {
            return []
        }
        
        let decoder = JSONDecoder()
        return try decoder.decode([ViolationDto].self, from: data)
    }
    
    public func downloadExportZip(baseUrl: String) async throws -> Data? {
        guard let url = URL(string: "\(baseUrl)/api/v1/admin/violations/export") else {
            return nil
        }
        
        var request = URLRequest(url: url)
        request.httpMethod = "GET"
        request.setValue("application/json", forHTTPHeaderField: "Accept")
        request.setValue("true", forHTTPHeaderField: "ngrok-skip-browser-warning")
        
        let (data, response) = try await session.data(for: request)
        guard let httpResponse = response as? HTTPURLResponse, httpResponse.statusCode == 200 else {
            return nil
        }
        return data
    }
}

public struct ViolationDto: Decodable {
    public let id: Int
    public let frameId: String
    public let trackId: String?
    public let violationType: String
    public let confidence: Float
    public let plateNumber: String?
    public let isValidated: Bool
    public let createdAt: String?
    public let deviceId: String
    public let timestamp: String?
    public let latitude: Double?
    public let longitude: Double?
    public let originalFrameUrl: String?
    public let vehicleCropUrl: String?
    public let plateCropUrl: String?
    
    enum CodingKeys: String, CodingKey {
        case id
        case frameId = "frame_id"
        case trackId = "track_id"
        case violationType = "violation_type"
        case confidence
        case plateNumber = "plate_number"
        case isValidated = "is_validated"
        case createdAt = "created_at"
        case deviceId = "device_id"
        case timestamp
        case latitude
        case longitude
        case originalFrameUrl = "original_frame_url"
        case vehicleCropUrl = "vehicle_crop_url"
        case plateCropUrl = "plate_crop_url"
    }
}
