package com.projectalpha.airgrab

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.util.Log
import io.ktor.client.*
import io.ktor.client.engine.cio.*
import io.ktor.client.plugins.websocket.*
import io.ktor.websocket.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import java.net.InetAddress

class AirGrabNetworkClient(private val context: Context) {
    private val TAG = "AirGrabNetwork"
    private val nsdManager: NsdManager = context.getSystemService(Context.NSD_SERVICE) as NsdManager
    private val serviceType = "_airgrab._tcp."

    private val _connectionState = MutableStateFlow<ConnectionState>(ConnectionState.Disconnected)
    val connectionState = _connectionState.asStateFlow()

    private val _incomingMessages = kotlinx.coroutines.flow.MutableSharedFlow<String>()
    val incomingMessages = _incomingMessages.asSharedFlow()

    private var client: HttpClient? = null
    private var webSocketSession: DefaultClientWebSocketSession? = null

    private val resolveListener = object : NsdManager.ResolveListener {
        override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
            Log.e(TAG, "Resolve failed: $errorCode")
        }

        override fun onServiceResolved(serviceInfo: NsdServiceInfo) {
            Log.i(TAG, "Resolve Succeeded. $serviceInfo")
            val host: InetAddress = serviceInfo.host
            var address = host.hostAddress
            // Wrap IPv6 addresses in brackets for Ktor
            if (address?.contains(":") == true) {
                address = "[$address]"
            }
            val port: Int = serviceInfo.port
            connectToWebSocket(address ?: "", port)
        }
    }

    private val discoveryListener = object : NsdManager.DiscoveryListener {
        override fun onDiscoveryStarted(regType: String) {
            Log.d(TAG, "Service discovery started")
            _connectionState.value = ConnectionState.Discovering
        }

        override fun onServiceFound(service: NsdServiceInfo) {
            Log.d(TAG, "Service discovery success: $service")
            if (service.serviceType == serviceType) {
                // To resolve a service, we must call resolveService
                try {
                    nsdManager.resolveService(service, resolveListener)
                } catch (e: Exception) {
                    Log.e(TAG, "Resolve already in progress", e)
                }
            }
        }

        override fun onServiceLost(service: NsdServiceInfo) {
            Log.e(TAG, "service lost: $service")
            if (_connectionState.value is ConnectionState.Connected) {
                disconnect()
            }
        }

        override fun onDiscoveryStopped(serviceType: String) {
            Log.i(TAG, "Discovery stopped: $serviceType")
            _connectionState.value = ConnectionState.Disconnected
        }

        override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
            Log.e(TAG, "Discovery failed: Error code:$errorCode")
            nsdManager.stopServiceDiscovery(this)
        }

        override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {
            Log.e(TAG, "Discovery failed: Error code:$errorCode")
            nsdManager.stopServiceDiscovery(this)
        }
    }

    fun startDiscovery() {
        nsdManager.discoverServices(serviceType, NsdManager.PROTOCOL_DNS_SD, discoveryListener)
    }

    fun stopDiscovery() {
        try {
            nsdManager.stopServiceDiscovery(discoveryListener)
        } catch (e: Exception) {
            // Already stopped
        }
        disconnect()
    }

    private fun connectToWebSocket(host: String, port: Int) {
        CoroutineScope(Dispatchers.IO).launch {
            try {
                client = HttpClient(CIO) {
                    install(WebSockets)
                }
                
                Log.i(TAG, "Connecting to ws://$host:$port")
                client?.webSocket(method = io.ktor.http.HttpMethod.Get, host = host, port = port, path = "/") {
                    webSocketSession = this
                    _connectionState.value = ConnectionState.Connected(host)
                    Log.i(TAG, "WebSocket Connected")
                    
                    // Keep listening for incoming messages (if any) or just keep connection alive
                    for (frame in incoming) {
                        frame as? Frame.Text ?: continue
                        val text = frame.readText()
                        Log.d(TAG, "Received: $text")
                        _incomingMessages.emit(text)
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "WebSocket connection failed", e)
                _connectionState.value = ConnectionState.Disconnected
            }
        }
    }

    fun sendFilePayload(fileName: String, byteArray: ByteArray) {
        CoroutineScope(Dispatchers.IO).launch {
            try {
                webSocketSession?.send(Frame.Text("FILE_METADATA:$fileName:${byteArray.size}"))
                webSocketSession?.send(Frame.Binary(true, byteArray))
                Log.i(TAG, "Sent file $fileName")
            } catch (e: Exception) {
                Log.e(TAG, "Failed to send file", e)
            }
        }
    }
    
    fun sendMessage(message: String) {
        CoroutineScope(Dispatchers.IO).launch {
            try {
                webSocketSession?.send(Frame.Text(message))
                Log.i(TAG, "Sent message: $message")
            } catch (e: Exception) {
                Log.e(TAG, "Failed to send message", e)
            }
        }
    }

    private fun disconnect() {
        CoroutineScope(Dispatchers.IO).launch {
            webSocketSession?.close()
            client?.close()
            _connectionState.value = ConnectionState.Disconnected
        }
    }

    sealed class ConnectionState {
        object Disconnected : ConnectionState()
        object Discovering : ConnectionState()
        data class Connected(val host: String) : ConnectionState()
    }
}
