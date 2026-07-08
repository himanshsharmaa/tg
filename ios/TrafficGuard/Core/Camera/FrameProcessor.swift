import Foundation
import AVFoundation
import CoreImage

public protocol FrameProcessorDelegate: AnyObject {
    func didProcessFrame(jpegData: Data, width: Int, height: Int)
}

public final class FrameProcessor: NSObject, AVCaptureVideoDataOutputSampleBufferDelegate {
    public weak var delegate: FrameProcessorDelegate?
    
    public let captureSession = AVCaptureSession()
    private let videoDataOutput = AVCaptureVideoDataOutput()
    private let sessionQueue = DispatchQueue(label: "com.astr.uncle.camera.session")
    
    private var lastEmitTime: Double = 0.0
    public var targetFps: Double = 2.0
    public var targetWidth: CGFloat = 960.0
    public var targetHeight: CGFloat = 540.0
    public var targetQuality: CGFloat = 0.75
    
    private let ciContext = CIContext(options: [CIContextOption.useSoftwareRenderer: false])
    private let colorSpace = CGColorSpaceCreateDeviceRGB()
    
    public override init() {
        super.init()
    }
    
    public func startCapture() {
        sessionQueue.async { [weak self] in
            guard let self = self else { return }
            if self.captureSession.isRunning { return }
            self.setupSession()
            self.captureSession.startRunning()
        }
    }
    
    public func stopCapture() {
        sessionQueue.async { [weak self] in
            guard let self = self else { return }
            if self.captureSession.isRunning {
                self.captureSession.stopRunning()
            }
        }
    }
    
    private func setupSession() {
        captureSession.beginConfiguration()
        captureSession.sessionPreset = .hd1920x1080
        
        guard let videoDevice = AVCaptureDevice.default(.builtInWideAngleCamera, for: .video, position: .back),
              let videoInput = try? AVCaptureDeviceInput(device: videoDevice) else {
            captureSession.commitConfiguration()
            return
        }
        
        if captureSession.canAddInput(videoInput) {
            captureSession.addInput(videoInput)
        }
        
        videoDataOutput.alwaysDiscardsLateVideoFrames = true
        videoDataOutput.setSampleBufferDelegate(self, queue: DispatchQueue(label: "com.astr.uncle.camera.processing"))
        
        if captureSession.canAddOutput(videoDataOutput) {
            captureSession.addOutput(videoDataOutput)
        }
        
        // Enforce NV12 format
        videoDataOutput.videoSettings = [
            kCVPixelBufferPixelFormatTypeKey as String: kCVPixelFormatType_420YpCbCr8BiPlanarVideoRange
        ]
        
        captureSession.commitConfiguration()
    }
    
    // ==================== Delegate Implementation ====================
    
    public func captureOutput(
        _ output: AVCaptureOutput,
        didOutput sampleBuffer: CMSampleBuffer,
        from connection: AVCaptureConnection
    ) {
        let currentTime = CACurrentMediaTime()
        let interval = 1.0 / targetFps
        
        guard currentTime - lastEmitTime >= interval else { return }
        lastEmitTime = currentTime
        
        autoreleasepool {
            guard let pixelBuffer = CMSampleBufferGetImageBuffer(sampleBuffer) else { return }
            var ciImage = CIImage(cvPixelBuffer: pixelBuffer)
            
            // Adjust scaling factors dynamically
            let width = CGFloat(CVPixelBufferGetWidth(pixelBuffer))
            let height = CGFloat(CVPixelBufferGetHeight(pixelBuffer))
            let scaleX = targetWidth / width
            let scaleY = targetHeight / height
            
            ciImage = ciImage.transformed(by: CGAffineTransform(scaleX: scaleX, y: scaleY))
            
            // Generate JPEG
            guard let jpegData = ciContext.jpegRepresentation(
                of: ciImage,
                colorSpace: colorSpace,
                options: [kCGImageDestinationLossyCompressionQuality as CIImageRepresentationOption: targetQuality]
            ) else { return }
            
            self.delegate?.didProcessFrame(
                jpegData: jpegData,
                width: Int(targetWidth),
                height: Int(targetHeight)
            )
        }
    }
}
