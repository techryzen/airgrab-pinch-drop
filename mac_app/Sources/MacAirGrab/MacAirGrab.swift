import SwiftUI
import Network

@main
struct MacAirGrabApp: App {
    @StateObject private var receiver = AirGrabReceiver.shared
    
    // Create an invisible overlay window for animations
    @NSApplicationDelegateAdaptor(AppDelegate.self) var appDelegate
    
    var body: some Scene {
        // Menu Bar Icon
        MenuBarExtra("AirGrab", systemImage: "hand.draw.fill") {
            Button("Status: \(receiver.isConnected ? "Connected" : "Waiting for phone...")") { }
                .disabled(true)
            
            Divider()
            
            Button("Quit") {
                NSApplication.shared.terminate(nil)
            }
        }
    }
}

class AppDelegate: NSObject, NSApplicationDelegate {
    var overlayWindow: NSWindow!
    
    func applicationDidFinishLaunching(_ notification: Notification) {
        // Create a transparent, click-through overlay window spanning the entire screen
        let screenRect = NSScreen.main?.frame ?? NSRect(x: 0, y: 0, width: 800, height: 600)
        
        overlayWindow = NSWindow(
            contentRect: screenRect,
            styleMask: [.borderless],
            backing: .buffered,
            defer: false
        )
        
        overlayWindow.isOpaque = false
        overlayWindow.backgroundColor = .clear
        overlayWindow.level = .floating // Stay on top
        overlayWindow.ignoresMouseEvents = true // Let clicks pass through to apps below
        overlayWindow.makeKeyAndOrderFront(nil)
        
        // Add a SwiftUI view to this window later for the animations
        let hostingView = NSHostingView(rootView: OverlayAnimationView())
        overlayWindow.contentView = hostingView
    }
}

struct VisualEffectView: NSViewRepresentable {
    var material: NSVisualEffectView.Material = .hudWindow
    var blendingMode: NSVisualEffectView.BlendingMode = .behindWindow

    func makeNSView(context: Context) -> NSVisualEffectView {
        let view = NSVisualEffectView()
        view.material = material
        view.blendingMode = blendingMode
        view.state = .active
        return view
    }

    func updateNSView(_ nsView: NSVisualEffectView, context: Context) {
        nsView.material = material
        nsView.blendingMode = blendingMode
    }
}

struct OverlayAnimationView: View {
    @ObservedObject var receiver = AirGrabReceiver.shared
    @State private var rotation: Double = 0
    @State private var innerRotation: Double = 0
    
    var body: some View {
        ZStack {
            if receiver.showAnimation {
                VisualEffectView(material: .hudWindow, blendingMode: .behindWindow)
                    .edgesIgnoringSafeArea(.all)
                    .transition(.opacity)
                
                VStack(spacing: 50) {
                    ZStack {
                        // Portal Effect
                        Group {
                            // Outer Glow (Optimized: Using RadialGradient instead of expensive 60pt blur)
                            Circle()
                                .fill(RadialGradient(gradient: Gradient(colors: [.blue.opacity(0.5), .clear]), center: .center, startRadius: 150, endRadius: 225))
                                .frame(width: 450, height: 450)
                            
                            // Thick glowing core
                            Circle()
                                .strokeBorder(
                                    AngularGradient(gradient: Gradient(colors: [.blue, .cyan, .purple, .blue]), center: .center),
                                    lineWidth: 25
                                )
                                .frame(width: 380, height: 380)
                                .shadow(color: .cyan.opacity(0.8), radius: 5)
                                .rotationEffect(.degrees(rotation))
                                
                            // Sharp inner ring
                            Circle()
                                .strokeBorder(Color.cyan, lineWidth: 4)
                                .frame(width: 320, height: 320)
                                .shadow(color: .cyan, radius: 10)
                                .shadow(color: .white, radius: 2)
                                
                            // Spinning dashed orbits
                            Circle()
                                .strokeBorder(
                                    AngularGradient(gradient: Gradient(colors: [.clear, .cyan, .blue, .clear]), center: .center),
                                    style: StrokeStyle(lineWidth: 3, dash: [20, 10, 5, 20])
                                )
                                .frame(width: 420, height: 420)
                                .rotationEffect(.degrees(-rotation * 1.5))
                                
                            Circle()
                                .strokeBorder(
                                    AngularGradient(gradient: Gradient(colors: [.purple, .clear, .cyan, .purple]), center: .center),
                                    style: StrokeStyle(lineWidth: 2, dash: [40, 20])
                                )
                                .frame(width: 350, height: 350)
                                .rotationEffect(.degrees(innerRotation))
                        }
                        .onAppear {
                            withAnimation(.linear(duration: 4).repeatForever(autoreverses: false)) {
                                rotation = 360
                            }
                            withAnimation(.linear(duration: 6).repeatForever(autoreverses: false)) {
                                innerRotation = 360
                            }
                        }
                        
                        // Dropped Image Materialization
                        if let img = receiver.receivedImage {
                            Image(nsImage: img)
                                .resizable()
                                .aspectRatio(contentMode: .fit)
                                .frame(maxWidth: 240, maxHeight: 240)
                                .cornerRadius(12)
                                .shadow(color: .cyan.opacity(0.8), radius: 30)
                                .shadow(color: .blue, radius: 10)
                                .transition(.asymmetric(
                                    insertion: .scale(scale: 0.01).combined(with: .opacity),
                                    removal: .scale(scale: 1.2).combined(with: .opacity)
                                ))
                        } else {
                            Image(systemName: "photo.fill")
                                .resizable()
                                .aspectRatio(contentMode: .fit)
                                .frame(width: 100, height: 100)
                                .foregroundColor(.cyan)
                                .shadow(color: .cyan, radius: 20)
                                .transition(.asymmetric(
                                    insertion: .scale(scale: 0.01).combined(with: .opacity),
                                    removal: .scale(scale: 1.2).combined(with: .opacity)
                                ))
                        }
                    }
                    
                    // Sleek Typography
                    Text("DATA STREAM RECEIVED")
                        .font(.system(size: 18, weight: .bold, design: .default))
                        .kerning(4)
                        .foregroundColor(.white)
                        .shadow(color: .cyan, radius: 5)
                        .shadow(color: .blue, radius: 10)
                        .padding(.top, 20)
                        .transition(.move(edge: .bottom).combined(with: .opacity))
                }
            }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .animation(.spring(response: 0.6, dampingFraction: 0.5), value: receiver.showAnimation)
    }
}

@MainActor
class AirGrabReceiver: ObservableObject {
    static let shared = AirGrabReceiver()
    @Published var isConnected = false
    @Published var showAnimation = false
    @Published var incomingMessage = ""
    @Published var receivedImage: NSImage? = nil
    private var listener: NWListener?
    private var activeConnection: NWConnection?
    
    init() {
        startListener()
        
        HandTracker.shared.onDropDetected = { [weak self] in
            Task { @MainActor in
                self?.triggerDropAnimation()
                HandTracker.shared.stopCamera()
                self?.sendMessageToPhone("DROP_SUCCESS")
            }
        }
    }
    
    func triggerDropAnimation() {
        NSSound(named: "Glass")?.play()
        withAnimation(.spring(response: 0.6, dampingFraction: 0.5)) {
            self.showAnimation = true
        }
        
        DispatchQueue.main.asyncAfter(deadline: .now() + 3.0) {
            withAnimation {
                self.showAnimation = false
            }
            // Clear the image after animation finishes so the next drop is fresh
            DispatchQueue.main.asyncAfter(deadline: .now() + 0.5) {
                self.receivedImage = nil
            }
        }
    }
    
    func startListener() {
        let parameters = NWParameters.tcp
        let wsOptions = NWProtocolWebSocket.Options()
        parameters.defaultProtocolStack.applicationProtocols.insert(wsOptions, at: 0)
        
        listener = try? NWListener(using: parameters)
        listener?.service = NWListener.Service(name: "MacAirGrabServer", type: "_airgrab._tcp")
        
        listener?.stateUpdateHandler = { [weak self] newState in
            DispatchQueue.main.async {
                switch newState {
                case .ready:
                    print("Listening on _airgrab._tcp")
                case .failed(let error):
                    print("Listener failed: \(error)")
                default:
                    break
                }
            }
        }
        
        listener?.newConnectionHandler = { [weak self] newConnection in
            DispatchQueue.main.async {
                print("New connection from \(newConnection.endpoint)")
                self?.isConnected = true
                self?.activeConnection = newConnection
                newConnection.start(queue: .main)
                self?.receiveData(on: newConnection)
            }
        }
        listener?.start(queue: .main)
    }
    
    nonisolated private func receiveData(on connection: NWConnection) {
        connection.receiveMessage { [weak self] data, context, isComplete, error in
            if let data = data {
                if let wsMetadata = context?.protocolMetadata(definition: NWProtocolWebSocket.definition) as? NWProtocolWebSocket.Metadata {
                    if wsMetadata.opcode == .binary {
                        // Decode image on background thread (Task.detached) to avoid starving the Main Thread
                        Task.detached(priority: .userInitiated) {
                            if let nsImage = NSImage(data: data) {
                                await MainActor.run {
                                    self?.receivedImage = nsImage
                                    print("Received teleported photo data!")
                                }
                            }
                        }
                    } else if wsMetadata.opcode == .text, let messageString = String(data: data, encoding: .utf8) {
                        Task { @MainActor in
                            self?.incomingMessage = messageString
                            if messageString.contains("GRAB_HELD") {
                                print("Phone is holding a grab. Starting Mac Camera to watch for drop...")
                                HandTracker.shared.startCamera()
                            } else if messageString.contains("RELEASE_DROP") {
                                print("Received RELEASE_DROP signal from Phone! Triggering drop...")
                                self?.triggerDropAnimation()
                                HandTracker.shared.stopCamera()
                                self?.sendMessageToPhone("DROP_SUCCESS")
                            }
                        }
                    }
                }
            }
            if error == nil {
                self?.receiveData(on: connection)
            }
        }
    }
    
    func sendMessageToPhone(_ message: String) {
        guard let connection = activeConnection else { return }
        let metadata = NWProtocolWebSocket.Metadata(opcode: .text)
        let context = NWConnection.ContentContext(identifier: "textContext",
                                                  metadata: [metadata])
        let data = message.data(using: .utf8)
        connection.send(content: data, contentContext: context, isComplete: true, completion: .idempotent)
    }
}
