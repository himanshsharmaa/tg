import SwiftUI

public struct SettingsView: View {
    @AppStorage("server_url") private var serverUrl = "https://uncle.gov.in"
    @AppStorage("ws_url") private var wsUrl = "wss://uncle.gov.in/ws/device_01"
    
    @AppStorage("upload_fps") private var uploadFps = 5
    @AppStorage("jpeg_quality") private var jpegQuality = 75
    @AppStorage("resolution") private var resolution = "960x540"
    
    @AppStorage("dark_mode") private var darkMode = true
    
    public init() {}
    
    public var body: some View {
        ZStack {
            AppTheme.brandDarkBg.ignoresSafeArea()
            
            ScrollView {
                VStack(spacing: 24) {
                    Text("SETTINGS")
                        .font(.title2)
                        .fontWeight(.bold)
                        .foregroundColor(.white)
                        .padding(.top, 16)
                    
                    // Network configuration
                    VStack(alignment: .leading, spacing: 12) {
                        Text("NETWORK CONFIGURATION")
                            .font(.headline)
                            .foregroundColor(.white)
                        
                        NeumorphicTextField(placeholder: "API Base URL", text: $serverUrl)
                        NeumorphicTextField(placeholder: "WebSocket URL", text: $wsUrl)
                    }
                    .padding()
                    .neumorphicCard(isDark: true)
                    .padding(.horizontal)
                    
                    // Camera Options
                    VStack(alignment: .leading, spacing: 16) {
                        Text("CAMERA & CAPTURE SETTINGS")
                            .font(.headline)
                            .foregroundColor(.white)
                        
                        VStack(alignment: .leading, spacing: 8) {
                            Text("Upload Frame Rate: \(uploadFps) FPS")
                                .font(.subheadline)
                                .foregroundColor(.gray)
                            Slider(value: Binding(
                                get: { Double(uploadFps) },
                                set: { uploadFps = Int($0) }
                            ), in: 1...10, step: 1)
                            .accentColor(.blue)
                        }
                        
                        VStack(alignment: .leading, spacing: 8) {
                            Text("JPEG Image Quality: \(jpegQuality)%")
                                .font(.subheadline)
                                .foregroundColor(.gray)
                            Slider(value: Binding(
                                get: { Double(jpegQuality) },
                                set: { jpegQuality = Int($0) }
                            ), in: 50...95, step: 1)
                            .accentColor(.blue)
                        }
                        
                        VStack(alignment: .leading, spacing: 8) {
                            Text("Target Resolution")
                                .font(.subheadline)
                                .foregroundColor(.gray)
                            
                            Picker("Resolution", selection: $resolution) {
                                Text("1280x720").tag("1280x720")
                                Text("960x540").tag("960x540")
                                Text("640x640").tag("640x640")
                            }
                            .pickerStyle(SegmentedPickerStyle())
                        }
                    }
                    .padding()
                    .neumorphicCard(isDark: true)
                    .padding(.horizontal)
                    
                    // Theme Preferences
                    VStack(alignment: .leading, spacing: 12) {
                        Text("PREFERENCES")
                            .font(.headline)
                            .foregroundColor(.white)
                        
                        Toggle(isOn: $darkMode) {
                            Text("Dark Theme Mode")
                                .foregroundColor(.white)
                        }
                        .toggleStyle(SwitchToggleStyle(tint: .blue))
                    }
                    .padding()
                    .neumorphicCard(isDark: true)
                    .padding(.horizontal)
                }
                .padding(.bottom, 100)
            }
        }
    }
}
