import SwiftUI

public struct EvidenceDetailView: View {
    let evidence: EvidenceLog
    @Environment(\.presentationMode) private var presentationMode
    
    public init(evidence: EvidenceLog) {
        self.evidence = evidence
    }
    
    public var body: some View {
        ZStack {
            AppTheme.brandDarkBg.ignoresSafeArea()
            
            ScrollView {
                VStack(spacing: 24) {
                    // Header
                    HStack {
                        Button(action: {
                            presentationMode.wrappedValue.dismiss()
                        }) {
                            HStack {
                                Image(systemName: "chevron.left")
                                Text("Back")
                            }
                            .foregroundColor(.blue)
                            .fontWeight(.semibold)
                        }
                        Spacer()
                        Text("VIOLATION DETAILS")
                            .font(.headline)
                            .foregroundColor(.white)
                        Spacer()
                        Image(systemName: "chevron.left").opacity(0)
                    }
                    .padding(.horizontal)
                    .padding(.top, 16)
                    
                    // Main Image Frame Card
                    VStack(alignment: .leading, spacing: 12) {
                        Text("Evidence Frame")
                            .font(.headline)
                            .foregroundColor(.gray)
                        
                        if let image = loadImage(path: evidence.originalImagePath) {
                            Image(uiImage: image)
                                .resizable()
                                .aspectRatio(contentMode: .fit)
                                .cornerRadius(12)
                        } else {
                            RoundedRectangle(cornerRadius: 12)
                                .fill(Color.black)
                                .frame(height: 200)
                                .overlay(
                                    Text("Image File Not Found")
                                        .foregroundColor(.gray)
                                )
                        }
                    }
                    .padding()
                    .neumorphicCard(isDark: true)
                    .padding(.horizontal)
                    
                    // Crops Section (Rider and Plate)
                    HStack(spacing: 16) {
                        // Rider Crop
                        VStack(spacing: 8) {
                            Text("Rider Crop")
                                .font(.caption)
                                .foregroundColor(.gray)
                            
                            if let fullImage = loadImage(path: evidence.originalImagePath),
                               let cropped = cropImage(image: fullImage, left: evidence.boxLeft, top: evidence.boxTop, right: evidence.boxRight, bottom: evidence.boxBottom) {
                                Image(uiImage: cropped)
                                    .resizable()
                                    .aspectRatio(contentMode: .fill)
                                    .frame(height: 120)
                                    .cornerRadius(8)
                            } else {
                                RoundedRectangle(cornerRadius: 8)
                                    .fill(Color.black)
                                    .frame(height: 120)
                                    .overlay(Text("No Crop").font(.caption2).foregroundColor(.gray))
                            }
                        }
                        .padding(12)
                        .neumorphicCard(isDark: true)
                        
                        // License Plate Crop
                        VStack(spacing: 8) {
                            Text("Plate Crop")
                                .font(.caption)
                                .foregroundColor(.gray)
                            
                            if let fullImage = loadImage(path: evidence.originalImagePath),
                               let cropped = cropImage(image: fullImage, left: evidence.plateBoxLeft, top: evidence.plateBoxTop, right: evidence.plateBoxRight, bottom: evidence.plateBoxBottom) {
                                Image(uiImage: cropped)
                                    .resizable()
                                    .aspectRatio(contentMode: .fill)
                                    .frame(height: 120)
                                    .cornerRadius(8)
                            } else {
                                RoundedRectangle(cornerRadius: 8)
                                    .fill(Color.black)
                                    .frame(height: 120)
                                    .overlay(Text("No Plate").font(.caption2).foregroundColor(.gray))
                            }
                        }
                        .padding(12)
                        .neumorphicCard(isDark: true)
                    }
                    .padding(.horizontal)
                    
                    // Meta Details Card
                    VStack(alignment: .leading, spacing: 16) {
                        Text("Metadata Console")
                            .font(.headline)
                            .foregroundColor(.blue)
                        
                        Divider().background(Color.gray.opacity(0.3))
                        
                        DetailRow(label: "Violation ID", value: String(evidence.id.prefix(8)))
                        DetailRow(label: "Type", value: evidence.violationLabel.uppercased())
                        DetailRow(label: "Plate", value: evidence.plateNumber ?? "NO PLATE")
                        DetailRow(label: "Confidence", value: String(format: "%.1f%%", evidence.confidence * 100))
                        DetailRow(label: "GPS Position", value: String(format: "%.4f, %.4f", evidence.latitude, evidence.longitude))
                        DetailRow(label: "Timestamp", value: formatTimestamp(evidence.timestamp))
                    }
                    .padding()
                    .neumorphicCard(isDark: true)
                    .padding(.horizontal)
                }
                .padding(.bottom, 50)
            }
        }
        .navigationBarHidden(true)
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
        // Fallback to original image if coordinates are invalid or zero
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
        formatter.dateFormat = "yyyy-MM-dd HH:mm:ss"
        return formatter.string(from: date)
    }
}

struct DetailRow: View {
    let label: String
    let value: String
    
    var body: some View {
        HStack {
            Text(label)
                .foregroundColor(.gray)
                .font(.subheadline)
            Spacer()
            Text(value)
                .foregroundColor(.white)
                .font(.subheadline)
                .fontWeight(.bold)
        }
    }
}
