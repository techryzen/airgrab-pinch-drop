import AVFoundation
import Vision
import Combine

@MainActor
class HandTracker: NSObject, ObservableObject, @unchecked Sendable {
    static let shared = HandTracker()
    
    @Published var isPinching: Bool = false
    @Published var isGrabbed: Bool = false
    @Published var cameraActive: Bool = false
    
    private var captureSession: AVCaptureSession?
    private var videoOutput: AVCaptureVideoDataOutput?
    
    private var closedFrameCount: Int = 0
    private var openFrameCount: Int = 0
    
    private let pinchThreshold: CGFloat = 0.05
    
    var onDropDetected: (() -> Void)?
    
    override init() {
        super.init()
    }
    
    func startCamera() {
        guard !cameraActive else { return }
        
        // Request authorization
        switch AVCaptureDevice.authorizationStatus(for: .video) {
        case .authorized:
            setupAndStartSession()
        case .notDetermined:
            AVCaptureDevice.requestAccess(for: .video) { [weak self] granted in
                if granted {
                    DispatchQueue.main.async {
                        self?.setupAndStartSession()
                    }
                } else {
                    print("Camera access denied.")
                }
            }
        default:
            print("Camera access not authorized.")
        }
    }
    
    func stopCamera() {
        captureSession?.stopRunning()
        cameraActive = false
        isPinching = false
        isGrabbed = false
        closedFrameCount = 0
        openFrameCount = 0
    }
    
    private func setupAndStartSession() {
        let session = AVCaptureSession()
        session.sessionPreset = .vga640x480
        
        guard let device = AVCaptureDevice.default(for: .video),
              let input = try? AVCaptureDeviceInput(device: device) else {
            print("Failed to access camera.")
            return
        }
        
        if session.canAddInput(input) {
            session.addInput(input)
        }
        
        let output = AVCaptureVideoDataOutput()
        output.alwaysDiscardsLateVideoFrames = true
        output.setSampleBufferDelegate(self, queue: DispatchQueue(label: "visionQueue"))
        
        if session.canAddOutput(output) {
            session.addOutput(output)
        }
        
        self.captureSession = session
        self.videoOutput = output
        
        session.startRunning()
        DispatchQueue.main.async {
            self.cameraActive = true
            print("Mac Camera Active. Waiting for hand grab/release...")
        }
    }
    
    nonisolated private func detectHand(in sampleBuffer: CMSampleBuffer) {
        guard let pixelBuffer = CMSampleBufferGetImageBuffer(sampleBuffer) else { return }
        
        let request = VNDetectHumanHandPoseRequest { request, error in
            guard let observations = request.results as? [VNHumanHandPoseObservation],
                  let observation = observations.first else {
                return
            }
            
            do {
                let wrist = try observation.recognizedPoint(.wrist)
                let indexTip = try observation.recognizedPoint(.indexTip)
                let indexPip = try observation.recognizedPoint(.indexPIP)
                let middleTip = try observation.recognizedPoint(.middleTip)
                let middlePip = try observation.recognizedPoint(.middlePIP)
                let ringTip = try observation.recognizedPoint(.ringTip)
                let ringPip = try observation.recognizedPoint(.ringPIP)
                let littleTip = try observation.recognizedPoint(.littleTip)
                let littlePip = try observation.recognizedPoint(.littlePIP)
                let thumbTip = try observation.recognizedPoint(.thumbTip)
                
                func dist(_ p1: VNRecognizedPoint, _ p2: VNRecognizedPoint) -> CGFloat {
                    return hypot(p1.location.x - p2.location.x, p1.location.y - p2.location.y)
                }
                
                let isPinch = (indexTip.confidence > 0.4 && thumbTip.confidence > 0.4) && (dist(indexTip, thumbTip) < 0.05)
                
                var isFist = false
                if wrist.confidence > 0.3 {
                    let isIndexCurled = dist(indexTip, wrist) < dist(indexPip, wrist)
                    let isMiddleCurled = dist(middleTip, wrist) < dist(middlePip, wrist)
                    let isRingCurled = dist(ringTip, wrist) < dist(ringPip, wrist)
                    let isLittleCurled = dist(littleTip, wrist) < dist(littlePip, wrist)
                    
                    if isIndexCurled && isMiddleCurled && isRingCurled && isLittleCurled {
                        isFist = true
                    }
                }
                
                let isHandClosed = isPinch || isFist
                
                Task { @MainActor in
                    let tracker = HandTracker.shared
                    
                    if isHandClosed {
                        tracker.closedFrameCount += 1
                        tracker.openFrameCount = 0
                        if tracker.closedFrameCount >= 2 {
                            if !tracker.isGrabbed {
                                tracker.isGrabbed = true
                                print("Mac detected Hand GRABBED / HELD!")
                            }
                        }
                    } else {
                        // Hand is open or released
                        if tracker.isGrabbed {
                            tracker.openFrameCount += 1
                            if tracker.openFrameCount >= 5 {
                                tracker.isGrabbed = false
                                tracker.closedFrameCount = 0
                                tracker.openFrameCount = 0
                                print("Mac detected Hand RELEASED! Triggering drop...")
                                tracker.onDropDetected?()
                            }
                        }
                    }
                }
            } catch {
                // Landmarks missing
            }
        }
        
        request.maximumHandCount = 1
        
        let handler = VNImageRequestHandler(cvPixelBuffer: pixelBuffer, orientation: .up, options: [:])
        try? handler.perform([request])
    }
}

extension HandTracker: AVCaptureVideoDataOutputSampleBufferDelegate {
    nonisolated func captureOutput(_ output: AVCaptureOutput, didOutput sampleBuffer: CMSampleBuffer, from connection: AVCaptureConnection) {
        detectHand(in: sampleBuffer)
    }
}
