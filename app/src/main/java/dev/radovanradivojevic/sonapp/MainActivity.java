package dev.radovanradivojevic.sonapp;

import android.os.Bundle;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import android.Manifest;
import android.content.pm.PackageManager;
import android.media.AudioManager;
import android.os.Bundle;
import android.se.omapi.Session;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import org.webrtc.*;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.WebSocket;
import okhttp3.WebSocketListener;
import com.google.gson.Gson;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;


public class MainActivity extends AppCompatActivity {

    // Call states
    private enum CallState {
        IDLE,       // Not in a call
        CALLING,    // Initiating or receiving a call
        IN_CALL,    // Active call
        ENDED       // Call ended
    }

    // UI Elements
    private Button callButton;
    private Button endCallButton;
    private TextView callStatus;
    private SurfaceViewRenderer localView;
    private SurfaceViewRenderer remoteView;

    // WebRTC
    private PeerConnectionFactory peerConnectionFactory;
    private PeerConnection peerConnection;
    private VideoTrack localVideoTrack;
    private AudioTrack localAudioTrack;
    private EglBase rootEglBase;
    private VideoCapturer videoCapturer;

    // Audio
    private AudioManager audioManager;

    // WebSocket
    private WebSocket webSocket;
    private OkHttpClient client;
    private Gson gson = new Gson();

    // Connection retry
    private int retryCount = 0;
    private static final int MAX_RETRY_COUNT = 5;
    private static final long INITIAL_RETRY_DELAY = 2000; // 2 seconds
    private boolean isConnecting = false;
    private android.os.Handler retryHandler = new android.os.Handler(android.os.Looper.getMainLooper());

    // Call state
    private CallState currentCallState = CallState.IDLE;
    private boolean isInitiator = false;  // Track if this peer initiated the call

    // Constants
    private static final String USER_ID = "son";
    private static final String REMOTE_USER_ID = "dad";
    private static final String SERVER_URL = "ws://192.168.100.11:8080/signal";
    private static final int PERMISSION_REQUEST_CODE = 1;

    @Override
    protected void onCreate(Bundle savedInstanceState) {

        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        // Initialize UI
        callButton = findViewById(R.id.call_button);
        endCallButton = findViewById(R.id.end_call_button);
        callStatus = findViewById(R.id.call_status);
        localView = findViewById(R.id.local_view);
        remoteView = findViewById(R.id.remote_view);

        //Request permissions
        if(checkPermissions()){
            initializeApp();
        } else {
            requestPermissions();
        }

        // Set button click listeners
        callButton.setOnClickListener(v -> initiateCall());
        endCallButton.setOnClickListener(v -> endCall());
    }

    private boolean checkPermissions(){
        return ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED &&
                ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
    }

    private void requestPermissions(){
        ActivityCompat.requestPermissions(this, new String[]{Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO}, PERMISSION_REQUEST_CODE);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults){
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if(requestCode == PERMISSION_REQUEST_CODE) {
            if(grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED){
                initializeApp();
            } else {
                Toast.makeText(this, "Camera and microphone permissions required", Toast.LENGTH_LONG).show();
                finish();
            }
        }
    }

    private void initializeApp(){
        // Initialize AudioManager for proper audio routing
        audioManager = (AudioManager) getSystemService(AUDIO_SERVICE);

        // Initialize WebRTC
        PeerConnectionFactory.InitializationOptions initOptions =
                PeerConnectionFactory.InitializationOptions.builder(this)
                        .createInitializationOptions();
        PeerConnectionFactory.initialize(initOptions);

        // Create EglBase context (reuse for efficiency)
        rootEglBase = EglBase.create();

        // Create PeerConnectionFactory with video codec support
        PeerConnectionFactory.Options options = new PeerConnectionFactory.Options();

        // Create video encoder and decoder factories
        VideoEncoderFactory encoderFactory = new DefaultVideoEncoderFactory(
                rootEglBase.getEglBaseContext(), true, true);
        VideoDecoderFactory decoderFactory = new DefaultVideoDecoderFactory(rootEglBase.getEglBaseContext());

        peerConnectionFactory = PeerConnectionFactory.builder()
                .setOptions(options)
                .setVideoEncoderFactory(encoderFactory)
                .setVideoDecoderFactory(decoderFactory)
                .createPeerConnectionFactory();

        // Initialize video views
        localView.init(rootEglBase.getEglBaseContext(), null);
        remoteView.init(rootEglBase.getEglBaseContext(), null);

        // Create local video and audio tracks
        createLocalTracks();

        // Connect to WebSocket server
        connectToSignalingServer();
    }

    private void createLocalTracks(){
        // Create video capturer (front camera)
        videoCapturer = createVideoCapturer();
        VideoSource videoSource = peerConnectionFactory.createVideoSource(videoCapturer.isScreencast());
        videoCapturer.initialize(SurfaceTextureHelper.create("CaptureThread", rootEglBase.getEglBaseContext()), this, videoSource.getCapturerObserver());
        videoCapturer.startCapture(1280, 720, 30);

        // Create local video track
        localVideoTrack = peerConnectionFactory.createVideoTrack("local_video", videoSource);
        localVideoTrack.addSink(localView);
        localVideoTrack.setEnabled(true);

        // Create audio source and track
        AudioSource audioSource = peerConnectionFactory.createAudioSource(new MediaConstraints());
        localAudioTrack = peerConnectionFactory.createAudioTrack("local_audio", audioSource);
        localAudioTrack.setEnabled(true);  // Enable audio
    }

    private VideoCapturer createVideoCapturer(){
        Camera2Enumerator enumerator = new Camera2Enumerator(this);
        for(String deviceName : enumerator.getDeviceNames()){
            if(enumerator.isFrontFacing(deviceName)){
                return enumerator.createCapturer(deviceName,  null);
            }
        }
        return null;
    }

    private void connectToSignalingServer(){
        if (isConnecting) {
            android.util.Log.d("WebRTC", "Connection attempt already in progress");
            return;
        }

        isConnecting = true;
        client = new OkHttpClient();
        Request request = new Request.Builder()
                .url(SERVER_URL)
                .build();

        android.util.Log.d("WebRTC", "Attempting to connect to: " + SERVER_URL + " (Attempt " + (retryCount + 1) + ")");

        webSocket = client.newWebSocket(request, new WebSocketListener() {
            @Override
            public void onOpen(WebSocket webSocket, Response response) {
                android.util.Log.d("WebRTC", "WebSocket connected");
                isConnecting = false;
                retryCount = 0; // Reset retry count on successful connection
                runOnUiThread(() -> Toast.makeText(MainActivity.this, "Connected to server", Toast.LENGTH_SHORT).show());

                // Send registration message
                JsonObject registerMsg = new JsonObject();
                registerMsg.addProperty("type", "register");
                registerMsg.addProperty("userId", USER_ID);
                String jsonMessage = registerMsg.toString();
                webSocket.send(jsonMessage);
                android.util.Log.d("WebRTC", "Sent registration: " + jsonMessage);
            }

            @Override
            public void onMessage(WebSocket webSocket, String text) {
                android.util.Log.d("WebRTC", "Received message: " + text);
                handleSignalingMessage(text);
            }

            @Override
            public void onClosing(WebSocket webSocket, int code, String reason) {
                android.util.Log.d("WebRTC", "WebSocket closing: " + reason);
                webSocket.close(1000, null);
            }

            @Override
            public void onClosed(WebSocket webSocket, int code, String reason) {
                android.util.Log.d("WebRTC", "WebSocket closed: " + reason);
                isConnecting = false;
                runOnUiThread(() -> {
                    Toast.makeText(MainActivity.this, "Disconnected from server", Toast.LENGTH_SHORT).show();
                    // Attempt to reconnect if not intentional
                    scheduleReconnect();
                });
            }

            @Override
            public void onFailure(WebSocket webSocket, Throwable t, Response response) {
                android.util.Log.e("WebRTC", "WebSocket error: " + t.getMessage());
                t.printStackTrace();
                isConnecting = false;
                runOnUiThread(() -> {
                    Toast.makeText(MainActivity.this, "Connection failed: " + t.getMessage(), Toast.LENGTH_LONG).show();
                    scheduleReconnect();
                });
            }
        });
    }

    private void scheduleReconnect() {
        if (retryCount >= MAX_RETRY_COUNT) {
            android.util.Log.e("WebRTC", "Max retry attempts reached. Please check server and try again.");
            Toast.makeText(this, "Cannot connect to server. Please check connection.", Toast.LENGTH_LONG).show();
            retryCount = 0; // Reset for manual retry
            return;
        }

        long delay = INITIAL_RETRY_DELAY * (long) Math.pow(2, retryCount); // Exponential backoff
        retryCount++;

        android.util.Log.d("WebRTC", "Scheduling reconnect in " + delay + "ms (attempt " + retryCount + "/" + MAX_RETRY_COUNT + ")");
        Toast.makeText(this, "Reconnecting in " + (delay / 1000) + "s...", Toast.LENGTH_SHORT).show();

        retryHandler.postDelayed(() -> {
            android.util.Log.d("WebRTC", "Attempting reconnect...");
            connectToSignalingServer();
        }, delay);
    }

    private void handleSignalingMessage(String message){
        android.util.Log.d("WebRTC", "Received signaling message: " + message);
        runOnUiThread(() ->{
            try {
                JsonObject json = gson.fromJson(message, JsonObject.class);
                String type = json.get("type").getAsString();
                android.util.Log.d("WebRTC", "Message type: " + type);

                switch(type){
                    case "offer":
                        android.util.Log.d("WebRTC", "Handling offer");
                        handleOffer(json.get("sdp").getAsString());
                        break;
                    case "answer":
                        android.util.Log.d("WebRTC", "Handling answer");
                        handleAnswer(json.get("sdp").getAsString());
                        break;
                    case "ice-candidate":
                        android.util.Log.d("WebRTC", "Handling ICE candidate");
                        handleIceCandidate(json.get("candidate").getAsJsonObject());
                        break;
                    case "end-call":
                        android.util.Log.d("WebRTC", "Remote peer ended call");
                        runOnUiThread(() -> {
                            Toast.makeText(MainActivity.this, REMOTE_USER_ID + " ended the call", Toast.LENGTH_SHORT).show();
                            cleanupCall();
                            updateCallState(CallState.IDLE);
                        });
                        break;
                    case "registered":
                        android.util.Log.d("WebRTC", "Registration confirmed by server");
                        runOnUiThread(() -> Toast.makeText(MainActivity.this, "Registered as " + USER_ID, Toast.LENGTH_SHORT).show());
                        break;
                }
            } catch (Exception e){
                android.util.Log.e("WebRTC", "Error handling signaling message: " + e.getMessage());
                e.printStackTrace();
            }
        });
    }

    private PeerConnection.Observer createPeerConnectionObserver(){
        return new PeerConnection.Observer() {
            @Override
            public void onSignalingChange(PeerConnection.SignalingState signalingState) {
                android.util.Log.d("WebRTC", "Signaling state changed: " + signalingState);
            }

            @Override
            public void onIceConnectionChange(PeerConnection.IceConnectionState iceConnectionState) {
                android.util.Log.d("WebRTC", "ICE connection state changed: " + iceConnectionState);
                runOnUiThread(() -> Toast.makeText(MainActivity.this, "Connection: " + iceConnectionState, Toast.LENGTH_SHORT).show());
            }

            @Override
            public void onIceConnectionReceivingChange(boolean b) {
                android.util.Log.d("WebRTC", "ICE connection receiving change: " + b);
            }

            @Override
            public void onIceGatheringChange(PeerConnection.IceGatheringState iceGatheringState) {
                android.util.Log.d("WebRTC", "ICE gathering state changed: " + iceGatheringState);
            }

            @Override
            public void onIceCandidate(IceCandidate iceCandidate) {
                sendIceCandidate(iceCandidate);
            }

            @Override
            public void onIceCandidatesRemoved(IceCandidate[] iceCandidates) {}

            @Override
            public void onAddStream(MediaStream mediaStream) {
                android.util.Log.d("WebRTC", "onAddStream called (deprecated, using onAddTrack instead)");
            }

            @Override
            public void onRemoveStream(MediaStream mediaStream) {}

            @Override
            public void onDataChannel(DataChannel dataChannel) {}

            @Override
            public void onRenegotiationNeeded() {}

            @Override
            public void onAddTrack(RtpReceiver rtpReceiver, MediaStream[] mediaStreams) {
                android.util.Log.d("WebRTC", "Remote track added: " + rtpReceiver.track().kind());

                if (rtpReceiver.track() instanceof VideoTrack) {
                    VideoTrack remoteVideoTrack = (VideoTrack) rtpReceiver.track();
                    runOnUiThread(() -> {
                        remoteVideoTrack.setEnabled(true);
                        remoteVideoTrack.addSink(remoteView);
                        updateCallState(CallState.IN_CALL);
                        Toast.makeText(MainActivity.this, "Call connected!", Toast.LENGTH_SHORT).show();
                        android.util.Log.d("WebRTC", "Remote video track added to view");
                    });
                } else if (rtpReceiver.track() instanceof AudioTrack) {
                    AudioTrack remoteAudioTrack = (AudioTrack) rtpReceiver.track();
                    remoteAudioTrack.setEnabled(true);
                    android.util.Log.d("WebRTC", "Remote audio track enabled");
                }
            }
        };
    }

    private void initiateCall(){
        // Check if WebSocket is connected
        if(webSocket == null){
            Toast.makeText(this, "Not connected to server. Please wait...", Toast.LENGTH_SHORT).show();
            return;
        }

        isInitiator = true;  // Mark that we initiated this call
        updateCallState(CallState.CALLING);
        Toast.makeText(this, "Initiating call to " + REMOTE_USER_ID + "...", Toast.LENGTH_SHORT).show();

        // Create peer connection with STUN and TURN servers for better connectivity
        List<PeerConnection.IceServer> iceServers = new ArrayList<>();
        // Google STUN servers
        iceServers.add(PeerConnection.IceServer.builder("stun:stun.l.google.com:19302").createIceServer());
        iceServers.add(PeerConnection.IceServer.builder("stun:stun1.l.google.com:19302").createIceServer());
        iceServers.add(PeerConnection.IceServer.builder("stun:stun2.l.google.com:19302").createIceServer());
        // Twilio STUN/TURN servers (free tier)
        iceServers.add(PeerConnection.IceServer.builder("stun:global.stun.twilio.com:3478").createIceServer());
        // Additional free TURN servers
        iceServers.add(PeerConnection.IceServer.builder("turn:openrelay.metered.ca:80")
                .setUsername("openrelayproject")
                .setPassword("openrelayproject")
                .createIceServer());
        iceServers.add(PeerConnection.IceServer.builder("turn:openrelay.metered.ca:443")
                .setUsername("openrelayproject")
                .setPassword("openrelayproject")
                .createIceServer());
        iceServers.add(PeerConnection.IceServer.builder("turn:openrelay.metered.ca:443?transport=tcp")
                .setUsername("openrelayproject")
                .setPassword("openrelayproject")
                .createIceServer());

        PeerConnection.RTCConfiguration rtcConfig = new PeerConnection.RTCConfiguration(iceServers);
        rtcConfig.sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN;
        // Enable continuous gathering of ICE candidates
        rtcConfig.continualGatheringPolicy = PeerConnection.ContinualGatheringPolicy.GATHER_CONTINUALLY;
        // Set ICE candidate pool size for faster connection
        rtcConfig.iceCandidatePoolSize = 10;
        // FORCE RELAY to bypass AP Isolation
        rtcConfig.iceTransportsType = PeerConnection.IceTransportsType.RELAY;
        rtcConfig.bundlePolicy = PeerConnection.BundlePolicy.MAXBUNDLE;
        rtcConfig.rtcpMuxPolicy = PeerConnection.RtcpMuxPolicy.REQUIRE;
        peerConnection = peerConnectionFactory.createPeerConnection(rtcConfig, createPeerConnectionObserver());

        // Add local tracks to peer connection
        peerConnection.addTrack(localVideoTrack);
        peerConnection.addTrack(localAudioTrack);

        // Create and send offer with mandatory video and audio
        MediaConstraints constraints = new MediaConstraints();
        constraints.mandatory.add(new MediaConstraints.KeyValuePair("OfferToReceiveVideo", "true"));
        constraints.mandatory.add(new MediaConstraints.KeyValuePair("OfferToReceiveAudio", "true"));
        peerConnection.createOffer(new SimpleSdpObserver() {
            @Override
            public void onCreateSuccess(SessionDescription sessionDescription) {
                android.util.Log.d("WebRTC", "Offer created successfully");
                peerConnection.setLocalDescription(new SimpleSdpObserver(){
                    @Override
                    public void onSetSuccess() {
                        android.util.Log.d("WebRTC", "Local description (offer) set successfully");
                        sendOffer(sessionDescription);
                    }
                    @Override
                    public void onSetFailure(String s) {
                        android.util.Log.e("WebRTC", "Failed to set local description (offer): " + s);
                    }
                }, sessionDescription);
            }
            @Override
            public void onCreateFailure(String s) {
                android.util.Log.e("WebRTC", "Failed to create offer: " + s);
            }
        }, constraints);
    }

     private void sendOffer(SessionDescription sessionDescription){
        JsonObject offerMsg = new JsonObject();
        offerMsg.addProperty("type", "offer");
        offerMsg.addProperty("to", REMOTE_USER_ID);
        offerMsg.addProperty("sdp", sessionDescription.description);
        String jsonMessage = offerMsg.toString();
        android.util.Log.d("WebRTC", "Sending offer to " + REMOTE_USER_ID + ": " + jsonMessage);
        webSocket.send(jsonMessage);
     }

     private void sendIceCandidate(IceCandidate iceCandidate){
        JsonObject candidateMsg = new JsonObject();
        candidateMsg.addProperty("type", "ice-candidate");
        candidateMsg.addProperty("to", REMOTE_USER_ID);

        // Create candidate object with all required fields
        JsonObject candidateData = new JsonObject();
        candidateData.addProperty("sdpMid", iceCandidate.sdpMid);
        candidateData.addProperty("sdpMLineIndex", iceCandidate.sdpMLineIndex);
        candidateData.addProperty("sdp", iceCandidate.sdp);

        candidateMsg.add("candidate", candidateData);

        String jsonMessage = candidateMsg.toString();
        android.util.Log.d("WebRTC", "Sending ICE candidate to dad: " + jsonMessage);
        webSocket.send(jsonMessage);
    }

    private void handleOffer(String sdp){
        android.util.Log.d("WebRTC", "Received offer, setting up peer connection");

        // Handle glare condition: both peers initiated a call simultaneously
        if(isInitiator && peerConnection != null){
            android.util.Log.d("WebRTC", "Glare detected! Both peers initiated call. Son yields to Dad.");
            // Son has lower priority than Dad (alphabetically), so rollback and accept Dad's offer
            peerConnection.close();
            peerConnection = null;
            isInitiator = false;
        }

        updateCallState(CallState.CALLING);
        runOnUiThread(() -> Toast.makeText(this, "Incoming call from " + REMOTE_USER_ID + "...", Toast.LENGTH_SHORT).show());

        // Create peer connection if it doesn't exist (when receiving incoming call)
        if(peerConnection == null){
            android.util.Log.d("WebRTC", "Creating peer connection for incoming call");
            List<PeerConnection.IceServer> iceServers = new ArrayList<>();
            // Google STUN servers
            iceServers.add(PeerConnection.IceServer.builder("stun:stun.l.google.com:19302").createIceServer());
            iceServers.add(PeerConnection.IceServer.builder("stun:stun1.l.google.com:19302").createIceServer());
            iceServers.add(PeerConnection.IceServer.builder("stun:stun2.l.google.com:19302").createIceServer());
            // Twilio STUN/TURN servers (free tier)
            iceServers.add(PeerConnection.IceServer.builder("stun:global.stun.twilio.com:3478").createIceServer());
            // Additional free TURN servers
            iceServers.add(PeerConnection.IceServer.builder("turn:openrelay.metered.ca:80")
                    .setUsername("openrelayproject")
                    .setPassword("openrelayproject")
                    .createIceServer());
            iceServers.add(PeerConnection.IceServer.builder("turn:openrelay.metered.ca:443")
                    .setUsername("openrelayproject")
                    .setPassword("openrelayproject")
                    .createIceServer());
            iceServers.add(PeerConnection.IceServer.builder("turn:openrelay.metered.ca:443?transport=tcp")
                    .setUsername("openrelayproject")
                    .setPassword("openrelayproject")
                    .createIceServer());

            PeerConnection.RTCConfiguration rtcConfig = new PeerConnection.RTCConfiguration(iceServers);
            rtcConfig.sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN;
            // Enable continuous gathering of ICE candidates
            rtcConfig.continualGatheringPolicy = PeerConnection.ContinualGatheringPolicy.GATHER_CONTINUALLY;
            // Set ICE candidate pool size for faster connection
            rtcConfig.iceCandidatePoolSize = 10;
            // FORCE RELAY to bypass AP Isolation
            rtcConfig.iceTransportsType = PeerConnection.IceTransportsType.RELAY;
            rtcConfig.bundlePolicy = PeerConnection.BundlePolicy.MAXBUNDLE;
            rtcConfig.rtcpMuxPolicy = PeerConnection.RtcpMuxPolicy.REQUIRE;
            peerConnection = peerConnectionFactory.createPeerConnection(rtcConfig, createPeerConnectionObserver());

            // Add local tracks to peer connection
            peerConnection.addTrack(localVideoTrack);
            peerConnection.addTrack(localAudioTrack);
        }

        SessionDescription offer = new SessionDescription(SessionDescription.Type.OFFER, sdp);
        peerConnection.setRemoteDescription(new SimpleSdpObserver(){
            @Override
            public void onSetSuccess() {
                android.util.Log.d("WebRTC", "Remote description (offer) set successfully, creating answer");
                // Create answer with mandatory video and audio
                MediaConstraints answerConstraints = new MediaConstraints();
                answerConstraints.mandatory.add(new MediaConstraints.KeyValuePair("OfferToReceiveVideo", "true"));
                answerConstraints.mandatory.add(new MediaConstraints.KeyValuePair("OfferToReceiveAudio", "true"));
                peerConnection.createAnswer(new SimpleSdpObserver(){
                    @Override
                    public void onCreateSuccess(SessionDescription sessionDescription){
                        android.util.Log.d("WebRTC", "Answer created successfully");
                        peerConnection.setLocalDescription(new SimpleSdpObserver(){
                            @Override
                            public void onSetSuccess() {
                                android.util.Log.d("WebRTC", "Local description (answer) set successfully");
                                sendAnswer(sessionDescription);
                            }
                        }, sessionDescription);
                    }
                    @Override
                    public void onCreateFailure(String s) {
                        android.util.Log.e("WebRTC", "Failed to create answer: " + s);
                    }
                }, answerConstraints);
            }
            @Override
            public void onSetFailure(String s) {
                android.util.Log.e("WebRTC", "Failed to set remote description (offer): " + s);
            }
        }, offer);
    }

    private void handleAnswer(String sdp) {
        android.util.Log.d("WebRTC", "Setting remote description (answer)");
        if(peerConnection == null){
            android.util.Log.e("WebRTC", "Cannot set answer: peer connection is null");
            return;
        }
        SessionDescription answer =  new SessionDescription(SessionDescription.Type.ANSWER, sdp);
        peerConnection.setRemoteDescription(new SimpleSdpObserver(){
            @Override
            public void onSetSuccess() {
                android.util.Log.d("WebRTC", "Remote description (answer) set successfully");
            }
            @Override
            public void onSetFailure(String s) {
                android.util.Log.e("WebRTC", "Failed to set remote description (answer): " + s);
            }
        }, answer);
    }

    private void handleIceCandidate(JsonObject candidateData){
        try{
            if(peerConnection == null){
                android.util.Log.e("WebRTC", "Cannot add ICE candidate: peer connection is null");
                return;
            }

            // Extract ICE candidate fields
            String sdpMid = candidateData.get("sdpMid").getAsString();
            int sdpMLineIndex = candidateData.get("sdpMLineIndex").getAsInt();
            String sdp = candidateData.get("sdp").getAsString();

            // Create and add ICE candidate
            IceCandidate candidate = new IceCandidate(sdpMid, sdpMLineIndex, sdp);
            peerConnection.addIceCandidate(candidate);
            android.util.Log.d("WebRTC", "Added ICE candidate: " + sdpMid);
        } catch (Exception e) {
            android.util.Log.e("WebRTC", "Error handling ICE candidate: " + e.getMessage());
            e.printStackTrace();
        }
    }

    private void sendAnswer(SessionDescription sessionDescription){
        JsonObject answerMsg = new JsonObject();
        answerMsg.addProperty("type", "answer");
        answerMsg.addProperty("to", REMOTE_USER_ID);
        answerMsg.addProperty("sdp", sessionDescription.description);
        String jsonMessage = answerMsg.toString();
        android.util.Log.d("WebRTC", "Sending answer: " + jsonMessage);
        webSocket.send(jsonMessage);
    }

    private void updateCallState(CallState newState) {
        currentCallState = newState;
        runOnUiThread(() -> {
            switch (newState) {
                case IDLE:
                    callStatus.setText("Ready to call");
                    callButton.setVisibility(android.view.View.VISIBLE);
                    endCallButton.setVisibility(android.view.View.GONE);
                    callButton.setEnabled(true);
                    break;
                case CALLING:
                    callStatus.setText("Calling " + REMOTE_USER_ID + "...");
                    callButton.setEnabled(false);
                    endCallButton.setVisibility(android.view.View.VISIBLE);
                    startAudio();
                    break;
                case IN_CALL:
                    callStatus.setText("Connected");
                    callButton.setVisibility(android.view.View.GONE);
                    endCallButton.setVisibility(android.view.View.VISIBLE);
                    startAudio();
                    break;
                case ENDED:
                    callStatus.setText("Call ended");
                    break;
            }
        });
    }

    private void endCall() {
        android.util.Log.d("WebRTC", "Ending call");
        Toast.makeText(this, "Call ended", Toast.LENGTH_SHORT).show();

        // Send end call message to remote peer
        if (webSocket != null) {
            JsonObject endMsg = new JsonObject();
            endMsg.addProperty("type", "end-call");
            endMsg.addProperty("to", REMOTE_USER_ID);
            webSocket.send(endMsg.toString());
        }

        cleanupCall();
        updateCallState(CallState.IDLE);
    }

    private void cleanupCall() {
        android.util.Log.d("WebRTC", "Cleaning up call resources");

        // Reset initiator flag
        isInitiator = false;

        // Stop video capture
        if (videoCapturer != null) {
            try {
                videoCapturer.stopCapture();
            } catch (InterruptedException e) {
                android.util.Log.e("WebRTC", "Error stopping video capture", e);
            }
        }

        // Close peer connection
        if (peerConnection != null) {
            peerConnection.close();
            peerConnection = null;
        }

        // Clear remote view
        runOnUiThread(() -> {
            if (remoteView != null) {
                remoteView.clearImage();
            }
        });

        // Restart video capture for local preview
        if (videoCapturer != null) {
            try {
                videoCapturer.startCapture(1280, 720, 30);
            } catch (Exception e) {
                android.util.Log.e("WebRTC", "Error restarting video capture", e);
            }
        }

        // Stop audio
        stopAudio();
    }

    private void startAudio() {
        if (audioManager != null) {
            android.util.Log.d("WebRTC", "Configuring audio for call");
            audioManager.setMode(AudioManager.MODE_IN_COMMUNICATION);
            audioManager.setSpeakerphoneOn(true);
        }
    }

    private void stopAudio() {
        if (audioManager != null) {
            android.util.Log.d("WebRTC", "Restoring audio settings");
            audioManager.setMode(AudioManager.MODE_NORMAL);
            audioManager.setSpeakerphoneOn(false);
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();

        // End call if active
        if (currentCallState == CallState.IN_CALL || currentCallState == CallState.CALLING) {
            endCall();
        }

        // Stop video capture
        if (videoCapturer != null) {
            try {
                videoCapturer.stopCapture();
                videoCapturer.dispose();
            } catch (InterruptedException e) {
                e.printStackTrace();
            }
        }

        // Cleanup WebRTC resources
        if (localVideoTrack != null) {
            localVideoTrack.dispose();
        }
        if (localAudioTrack != null) {
            localAudioTrack.dispose();
        }
        if (peerConnection != null) {
            peerConnection.dispose();
        }
        if (peerConnectionFactory != null) {
            peerConnectionFactory.dispose();
        }
        if (rootEglBase != null) {
            rootEglBase.release();
        }

        // Close WebSocket
        if (webSocket != null) {
            webSocket.close(1000, "Activity destroyed");
        }
        if (client != null) {
            client.dispatcher().executorService().shutdown();
        }
    }

    // Simple SDP Observer helper class
    private static class SimpleSdpObserver implements SdpObserver {
        @Override
        public void onCreateSuccess(SessionDescription sessionDescription) {
            android.util.Log.d("WebRTC", "SDP Create Success");
        }

        @Override
        public void onSetSuccess() {
            android.util.Log.d("WebRTC", "SDP Set Success");
        }

        @Override
        public void onCreateFailure(String s) {
            android.util.Log.e("WebRTC", "SDP Create Failure: " + s);
        }

        @Override
        public void onSetFailure(String s) {
            android.util.Log.e("WebRTC", "SDP Set Failure: " + s);
        }
    }
}
