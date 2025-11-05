# SonApp

Android WebRTC video calling application - "Son" side of the SonApp/DadApp pair.

## Overview

SonApp is a WebRTC-based video calling Android application designed to enable peer-to-peer video communication with DadApp. This repository includes:

- **SonApp**: Android application (the "son" peer)
- **DadApp**: Android application (the "dad" peer) - located in `/DadApp`
- **Signaling Server**: WebSocket server for WebRTC signaling - located in `/signaling-server`

## Architecture

### WebRTC Flow
```
SonApp ←→ WebSocket Signaling Server ←→ DadApp
         (Message Exchange)

SonApp ←→ STUN/TURN Servers ←→ DadApp
         (NAT Traversal)

SonApp ←→ Direct P2P Connection ←→ DadApp
         (Audio/Video Streams)
```

### Components

1. **SonApp** (This app)
   - User ID: "son"
   - Remote User ID: "dad"
   - WebRTC client implementation

2. **DadApp** (in `/DadApp`)
   - User ID: "dad"
   - Remote User ID: "son"
   - Identical WebRTC implementation

3. **Signaling Server** (in `/signaling-server`)
   - Node.js WebSocket server
   - Routes signaling messages between peers
   - Handles user registration and presence

## Quick Start

### 1. Start the Signaling Server

```bash
cd signaling-server
npm install
npm start
```

The server will start on port 8080. Note your local IP address (e.g., 192.168.100.11).

### 2. Update Server URLs

Update the `SERVER_URL` in both apps:

**SonApp**: `app/src/main/java/dev/radovanradivojevic/sonapp/MainActivity.java` (line 80)
**DadApp**: `../DadApp/app/src/main/java/dev/radovanradivojevic/sonapp/MainActivity.java` (line 80)

```java
private static final String SERVER_URL = "ws://YOUR_IP_ADDRESS:8080/signal";
```

### 3. Build and Install Apps

1. Open SonApp and DadApp in separate Android Studio instances
2. Sync Gradle dependencies
3. Install SonApp on device 1
4. Install DadApp on device 2

### 4. Make a Call

1. Launch both apps
2. Wait for "Connected to server" message
3. Click "Call Dad" in SonApp OR "Call Son" in DadApp
4. Call should connect automatically

## Features

### WebRTC Implementation
- **Video**: Front camera @ 1280x720 30fps
- **Audio**: Bidirectional with speakerphone
- **Codec**: Hardware-accelerated (device dependent)
- **Network**: STUN/TURN for NAT traversal
- **Transport**: RELAY-only (bypasses AP isolation)

### Connection Handling
- ✅ Automatic reconnection with exponential backoff
- ✅ 5 retry attempts (2s, 4s, 8s, 16s, 32s delays)
- ✅ Glare condition handling (simultaneous calls)
- ✅ Graceful error handling

### UI Features
- Local video preview
- Remote video display
- Call status indicator
- Connection status toasts
- Call/End call buttons

## Configuration

### Network Requirements

Both devices must:
- Be on the same network as the signaling server (for local testing)
- Have internet access (for STUN/TURN servers)
- Allow cleartext traffic to signaling server IP

### Permissions

Required Android permissions:
- `CAMERA`: Video capture
- `RECORD_AUDIO`: Audio capture
- `INTERNET`: Network communication
- `MODIFY_AUDIO_SETTINGS`: Audio routing
- `ACCESS_NETWORK_STATE`: Connection detection

### ICE Servers

Configured STUN/TURN servers:
- Google STUN: `stun.l.google.com:19302`
- Twilio STUN: `global.stun.twilio.com:3478`
- OpenRelay TURN: `openrelay.metered.ca` (UDP/TCP)

## Troubleshooting

### Cannot connect to server
- ✅ Check signaling server is running: `http://YOUR_IP:8080`
- ✅ Verify SERVER_URL matches your server's IP
- ✅ Ensure devices are on same network
- ✅ Check firewall allows port 8080
- ✅ Wait for automatic retry (up to 5 attempts)

### Video not showing
- Check camera permissions granted
- Verify camera not in use by another app
- Check logcat: `adb logcat | grep WebRTC`
- Ensure both peers are connected

### No audio
- Check microphone permissions granted
- Verify device volume is up
- Check audio routing (speakerphone enabled during call)
- Test with headphones

### Call won't connect
- Verify both apps registered (check server logs)
- Check STUN/TURN servers accessible
- Review ICE connection state in logcat
- Ensure RELAY transport is working

## Development

### Project Structure

```
SonApp/
├── app/src/main/
│   ├── java/.../sonapp/
│   │   └── MainActivity.java (762 lines - main logic)
│   ├── res/
│   │   ├── layout/activity_main.xml (UI layout)
│   │   ├── values/strings.xml
│   │   └── xml/network_security_config.xml
│   └── AndroidManifest.xml
├── signaling-server/
│   ├── server.js (Node.js WebSocket server)
│   ├── package.json
│   └── README.md
└── README.md (this file)
```

### Dependencies

**Android (build.gradle.kts)**:
- WebRTC: `ch.threema:webrtc-android:134.0.0`
- OkHttp: `com.squareup.okhttp3:okhttp:4.12.0`
- Gson: `com.google.code.gson:gson:2.10.1`

**Signaling Server (package.json)**:
- ws: `^8.14.2`
- express: `^4.18.2`

### Building

```bash
# Android
./gradlew assembleDebug

# Signaling Server
cd signaling-server && npm install
```

## Related Files

- **DadApp**: See `/DadApp/README.md`
- **Signaling Server**: See `/signaling-server/README.md`
- **Setup Guide**: See `SETUP.md` (comprehensive guide)

## Known Issues

1. **Hardcoded IP**: Server URL must be manually updated in source code
2. **RELAY-only**: Forces TURN usage even when direct connection possible
3. **No persistence**: Call history not saved
4. **Single peer**: Can only call one specific peer

## Future Improvements

- [ ] Dynamic server configuration (settings screen)
- [ ] Multiple peer support
- [ ] Call history and logging
- [ ] Push notifications for incoming calls
- [ ] Screen sharing
- [ ] Chat messaging
- [ ] Recording capability

## License

This is a demonstration project.