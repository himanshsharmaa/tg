import SwiftUI
import SwiftData

public struct EvidenceListView: View {
    @Environment(\.modelContext) private var context
    @Query(sort: \EvidenceLog.timestamp, order: .reverse) private var evidenceLogs: [EvidenceLog]
    
    @State private var searchQuery = ""
    @State private var selectedEvidence: EvidenceLog?
    @AppStorage("server_url") private var serverUrl = "https://uncle.gov.in"
    
    public init() {}
    
    private var filteredLogs: [EvidenceLog] {
        if searchQuery.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
            return evidenceLogs
        }
        return evidenceLogs.filter { log in
            log.plateNumber?.localizedCaseInsensitiveContains(searchQuery) == true ||
            log.violationLabel.localizedCaseInsensitiveContains(searchQuery)
        }
    }
    
    public var body: some View {
        NavigationStack {
            ZStack {
                AppTheme.brandDarkBg.ignoresSafeArea()
                
                VStack(spacing: 16) {
                    ZStack {
                        Text("EVIDENCE LOGS")
                            .font(.title2)
                            .fontWeight(.bold)
                            .foregroundColor(.white)
                        
                        HStack {
                            Spacer()
                            if !filteredLogs.isEmpty {
                                Button(action: {
                                    Task {
                                        await exportEvidenceFromServer()
                                    }
                                }) {
                                    Image(systemName: "square.and.arrow.up")
                                        .font(.title3)
                                        .foregroundColor(.blue)
                                        .padding(8)
                                        .background(Color.white.opacity(0.1))
                                        .clipShape(Circle())
                                }
                            }
                        }
                        .padding(.horizontal)
                    }
                    .padding(.top, 16)
                    
                    // Custom Neumorphic Search Bar
                    NeumorphicTextField(placeholder: "Search plate or violation...", text: $searchQuery)
                        .padding(.horizontal)
                    
                    if filteredLogs.isEmpty {
                        Spacer()
                        Text("No evidence logs found")
                            .foregroundColor(.gray)
                        Spacer()
                    } else {
                        ScrollView {
                            VStack(spacing: 16) {
                                ForEach(filteredLogs) { log in
                                    Button(action: {
                                        selectedEvidence = log
                                    }) {
                                        HStack(spacing: 16) {
                                            // Mini Crop Thumbnail
                                            if let fullImage = loadImage(path: log.originalImagePath),
                                               let cropped = cropImage(image: fullImage, left: log.boxLeft, top: log.boxTop, right: log.boxRight, bottom: log.boxBottom) {
                                                Image(uiImage: cropped)
                                                    .resizable()
                                                    .aspectRatio(contentMode: .fill)
                                                    .frame(width: 50, height: 50)
                                                    .cornerRadius(8)
                                            } else {
                                                RoundedRectangle(cornerRadius: 8)
                                                    .fill(Color.black)
                                                    .frame(width: 50, height: 50)
                                                    .overlay(
                                                        Image(systemName: "photo")
                                                            .foregroundColor(.gray)
                                                    )
                                            }
                                            
                                            VStack(alignment: .leading, spacing: 4) {
                                                Text(log.violationLabel.uppercased())
                                                    .font(.headline)
                                                    .foregroundColor(.white)
                                                
                                                Text("Plate: \(log.plateNumber ?? "NO PLATE")")
                                                    .font(.subheadline)
                                                    .foregroundColor(.gray)
                                            }
                                            
                                            Spacer()
                                            
                                            VStack(alignment: .trailing, spacing: 4) {
                                                Text(formatTimestamp(log.timestamp))
                                                    .font(.caption2)
                                                    .foregroundColor(.blue)
                                                
                                                Text(String(format: "%.0f%%", log.confidence * 100))
                                                    .font(.caption)
                                                    .fontWeight(.bold)
                                                    .foregroundColor(.green)
                                            }
                                        }
                                        .padding()
                                        .neumorphicCard(isDark: true)
                                    }
                                    .buttonStyle(PlainButtonStyle())
                                }
                            }
                            .padding(.horizontal)
                            .padding(.bottom, 100)
                        }
                    }
                }
            }
            .navigationDestination(item: $selectedEvidence) { log in
                EvidenceDetailView(evidence: log)
            }
            .task {
                await syncEvidenceFromServer()
            }
        }
    }
    
    private func loadImage(path: String) -> UIImage? {
        if path.starts(with: "http") {
            guard let url = URL(string: path.split(separator: "|").map(String.init).last ?? path) else { return nil }
            var request = URLRequest(url: url)
            request.addValue("true", forHTTPHeaderField: "ngrok-skip-browser-warning")
            request.addValue("application/json", forHTTPHeaderField: "Accept")
            
            let semaphore = DispatchSemaphore(value: 0)
            var fetchedData: Data? = nil
            
            let task = URLSession.shared.dataTask(with: request) { data, response, error in
                fetchedData = data
                semaphore.signal()
            }
            task.resume()
            _ = semaphore.wait(timeout: .now() + 10.0)
            
            if let data = fetchedData {
                return UIImage(data: data)
            }
            return nil
        }
        let url = URL(fileURLWithPath: path)
        if let data = try? Data(contentsOf: url) {
            return UIImage(data: data)
        }
        return nil
    }
    
    private func cropImage(image: UIImage, left: Float, top: Float, right: Float, bottom: Float) -> UIImage? {
        guard right > left, bottom > top, right > 0.0, bottom > 0.0 else {
            return image
        }
        guard let cgImage = image.cgImage else { return nil }
        
        let width = CGFloat(cgImage.width)
        let height = CGFloat(cgImage.height)
        
        let cropRect = CGRect(
            x: CGFloat(left) * width,
            y: CGFloat(top) * height,
            width: CGFloat(right - left) * width,
            height: CGFloat(bottom - top) * height
        )
        
        guard let cropped = cgImage.cropping(to: cropRect) else { return nil }
        return UIImage(cgImage: cropped)
    }
    
    private func formatTimestamp(_ timestamp: Int64) -> String {
        let date = Date(timeIntervalSince1970: Double(timestamp) / 1000.0)
        let formatter = DateFormatter()
        formatter.dateFormat = "MM-dd HH:mm"
        return formatter.string(from: date)
    }
    
    private func exportEvidenceFromServer() async {
        do {
            if let zipData = try await APIService.shared.downloadExportZip(baseUrl: serverUrl) {
                let tempDirectory = FileManager.default.temporaryDirectory
                let zipURL = tempDirectory.appendingPathComponent("traffic_guard_evidence.zip")
                try zipData.write(to: zipURL)
                
                let activityVC = UIActivityViewController(activityItems: [zipURL], applicationActivities: nil)
                if let windowScene = UIApplication.shared.connectedScenes.first as? UIWindowScene,
                   let rootVC = windowScene.windows.first?.rootViewController {
                    if let popoverController = activityVC.popoverPresentationController {
                        popoverController.sourceView = rootVC.view
                        popoverController.sourceRect = CGRect(x: rootVC.view.bounds.midX, y: rootVC.view.bounds.midY, width: 0, height: 0)
                        popoverController.permittedArrowDirections = []
                    }
                    rootVC.present(activityVC, animated: true, completion: nil)
                }
            }
        } catch {
            print("Error exporting evidence: \(error)")
        }
    }
    
    private func syncEvidenceFromServer() async {
        do {
            let violations = try await APIService.shared.getViolations(baseUrl: serverUrl)
            
            for dto in violations {
                let formattedId = String(dto.id)
                let vehicleUrl = buildProxyUrl(s3Url: dto.vehicleCropUrl, baseUrl: serverUrl)
                let plateUrl = buildProxyUrl(s3Url: dto.plateCropUrl, baseUrl: serverUrl)
                let originalUrl = buildProxyUrl(s3Url: dto.originalFrameUrl, baseUrl: serverUrl)
                
                let combinedPath = "\(vehicleUrl)|\(plateUrl)|\(originalUrl)"
                
                // Check if we have a local unsynced copy of this evidence
                let localMatch = evidenceLogs.first(where: { $0.frameId == dto.frameId })
                
                let imagePath: String
                if let match = localMatch, FileManager.default.fileExists(atPath: match.originalImagePath) {
                    imagePath = match.originalImagePath
                } else {
                    imagePath = combinedPath
                }
                
                if let match = localMatch {
                    context.delete(match)
                }
                
                // Only insert if it doesn't already exist with this server ID
                if !evidenceLogs.contains(where: { $0.id == formattedId }) {
                    let log = EvidenceLog(
                        id: formattedId,
                        frameId: dto.frameId,
                        deviceId: dto.deviceId,
                        timestamp: parseTimestamp(dto.timestamp),
                        violationType: dto.violationType,
                        violationLabel: dto.violationType,
                        confidence: dto.confidence,
                        helmetDetected: !dto.violationType.lowercased().contains("helmet"),
                        latitude: dto.latitude ?? 0.0,
                        longitude: dto.longitude ?? 0.0,
                        originalImagePath: imagePath,
                        annotatedImagePath: vehicleUrl,
                        isSynced: true
                    )
                    context.insert(log)
                }
            }
            try? context.save()
        } catch {
            print("Failed to sync evidence from server: \(error)")
        }
    }
    
    private func buildProxyUrl(s3Url: String?, baseUrl: String) -> String {
        guard let s3Url = s3Url, !s3Url.isEmpty else { return "" }
        let bucketMarker = "uncle-evidence/"
        let objectPath: String
        if let range = s3Url.range(of: bucketMarker) {
            objectPath = String(s3Url[range.upperBound...])
        } else {
            let parts = s3Url.split(separator: "/")
            objectPath = parts.suffix(2).map(String.init).joined(separator: "/")
        }
        let cleanBase = baseUrl.trimmingCharacters(in: CharacterSet(charactersIn: "/"))
        let suffix = cleanBase.hasSuffix("/api/v1") ? "/admin/evidence/" : "/api/v1/admin/evidence/"
        return "\(cleanBase)\(suffix)\(objectPath)"
    }
    
    private func parseTimestamp(_ timestampStr: String?) -> Int64 {
        guard let timestampStr = timestampStr, !timestampStr.isEmpty else {
            return Int64(Date().timeIntervalSince1970 * 1000)
        }
        
        let formatter = ISO8601DateFormatter()
        formatter.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
        if let date = formatter.date(from: timestampStr) {
            return Int64(date.timeIntervalSince1970 * 1000)
        }
        
        let backupFormatter = ISO8601DateFormatter()
        backupFormatter.formatOptions = [.withInternetDateTime]
        if let date = backupFormatter.date(from: timestampStr) {
            return Int64(date.timeIntervalSince1970 * 1000)
        }
        
        let customFormatter = DateFormatter()
        customFormatter.dateFormat = "yyyy-MM-dd'T'HH:mm:ss.SSSSSS"
        customFormatter.timeZone = TimeZone(secondsFromGMT: 0)
        if let date = customFormatter.date(from: timestampStr) {
            return Int64(date.timeIntervalSince1970 * 1000)
        }
        
        customFormatter.dateFormat = "yyyy-MM-dd'T'HH:mm:ss"
        if let date = customFormatter.date(from: timestampStr) {
            return Int64(date.timeIntervalSince1970 * 1000)
        }
        
        return Int64(Date().timeIntervalSince1970 * 1000)
    }
}
