# Complete Setup Guide: SonApp & DadApp

This guide walks you through setting up the complete WebRTC video calling system from scratch.

## Table of Contents

1. [Prerequisites](#prerequisites)
2. [Architecture Overview](#architecture-overview)
3. [Step-by-Step Setup](#step-by-step-setup)
4. [Testing the System](#testing-the-system)
5. [Troubleshooting](#troubleshooting)
6. [Advanced Configuration](#advanced-configuration)

---

## Prerequisites

### Required Software

- **Node.js** (v14 or higher) - For signaling server
  - Download: https://nodejs.org/
  - Verify: `node --version`

- **Android Studio** (latest version)
  - Download: https://developer.android.com/studio
  - Includes: Android SDK, Gradle

- **Git** (optional, for version control)
  - Download: https://git-scm.com/

### Required Hardware

- **2 Android devices** or emulators
  - Minimum: Android API 29 (Android 10)
  - Required: Camera and microphone
  - Recommended: Physical devices for best performance

- **Computer** running the signaling server
  - Can be same machine as Android Studio
  - Must be on same network as Android devices

### Network Requirements

- All devices on same local network (for testing)
- Firewall allows port 8080
- Internet connection (for STUN/TURN servers)

---

## Architecture Overview

### System Components

```
┌─────────────┐      WebSocket       ┌──────────────────┐      WebSocket      ┌─────────────┐
│   SonApp    │ ←──────────────────→ │ Signaling Server │ ←─────────────────→ │   DadApp    │
│ (Android 1) │   Signal Exchange    │   (Node.js)      │   Signal Exchange   │ (Android 2) │
└─────────────┘                       └──────────────────┘                      └─────────────┘
      ↑                                                                               ↑
      │                          STUN/TURN Servers                                   │
      │                         (NAT Traversal)                                      │
      │                                ↕                                             │
      └───────────────────────→ Direct P2P Connection ←────────────────────────────┘
                                (Audio/Video Streams)
```

### Message Flow

1. **Registration**: Both apps connect to signaling server and register with userId
2. **Call Initiation**: One peer sends "offer" through signaling server
3. **Answer**: Other peer responds with "answer" through signaling server
4. **ICE Exchange**: Both peers exchange ICE candidates through signaling server
5. **P2P Connection**: Direct peer-to-peer connection established for media
6. **Call Active**: Audio/video flows directly between peers (bypasses server)

---

## Step-by-Step Setup

### Step 1: Find Your Local IP Address

You need your computer's local network IP address for the signaling server.

**On Linux/macOS:**
```bash
# Linux
ip addr show | grep "inet 192"

# macOS
ifconfig | grep "inet 192"

# Or simply
hostname -I
```

**On Windows:**
```bash
ipconfig
```

Look for an IP address like:
- `192.168.x.x` (most common for home networks)
- `10.0.x.x` (common for corporate networks)
- `172.16.x.x` to `172.31.x.x` (less common)

**Example:** Let's say your IP is `192.168.100.11`

---

### Step 2: Setup Signaling Server

#### 2.1 Install Dependencies

```bash
cd /path/to/SonApp/signaling-server
npm install
```

This installs:
- `ws`: WebSocket server library
- `express`: HTTP server framework

#### 2.2 Start the Server

```bash
npm start
```

You should see:
```
Signaling server listening on port 8080
WebSocket endpoint: ws://0.0.0.0:8080/signal
HTTP endpoint: http://0.0.0.0:8080
Use your local IP address (e.g., ws://192.168.100.11:8080/signal) for Android apps
```

#### 2.3 Verify Server is Running

Open a web browser and go to:
```
http://localhost:8080
```

You should see a status page showing:
- "WebRTC Signaling Server"
- Active clients: none (initially)

**Keep this terminal open!** The server must keep running for the apps to work.

---

### Step 3: Configure Android Apps

#### 3.1 Update SonApp

Open `/SonApp/app/src/main/java/dev/radovanradivojevic/sonapp/MainActivity.java`

Find line 80:
```java
private static final String SERVER_URL = "ws://192.168.100.11:8080/signal";
```

Replace `192.168.100.11` with **your actual IP address** from Step 1.

Example:
```java
private static final String SERVER_URL = "ws://192.168.1.105:8080/signal";
```

#### 3.2 Update DadApp

Open `/DadApp/app/src/main/java/dev/radovanradivojevic/sonapp/MainActivity.java`

Find line 80 and make the **same change** as above.

#### 3.3 Update Network Security Configuration

If you changed the IP address, also update:

**SonApp**: `/SonApp/app/src/main/res/xml/network_security_config.xml`
**DadApp**: `/DadApp/app/src/main/res/xml/network_security_config.xml`

Change:
```xml
<domain includeSubdomains="true">192.168.100.11</domain>
```

To your IP:
```xml
<domain includeSubdomains="true">192.168.1.105</domain>
```

---

### Step 4: Build and Install Apps

#### 4.1 Build SonApp

1. Open `/SonApp` in Android Studio
2. Wait for Gradle sync to complete
3. Connect Android device 1 via USB (or start emulator)
4. Enable USB debugging on device
5. Click "Run" (green play button) or press `Shift+F10`
6. Select device 1 and click OK

**Build time:** 2-5 minutes (first time)

#### 4.2 Build DadApp

1. Open `/DadApp` in **another Android Studio window**
2. Wait for Gradle sync to complete
3. Connect Android device 2 via USB (or start another emulator)
4. Click "Run" and select device 2

**Note:** You can use the same Android Studio instance if you prefer, just switch projects between builds.

---

### Step 5: Grant Permissions

When you first launch each app, Android will request permissions:

1. **Camera permission** - Allow
2. **Microphone permission** - Allow

If you accidentally deny, go to:
- Settings → Apps → SonApp/DadApp → Permissions
- Enable Camera and Microphone

---

## Testing the System

### Test 1: Server Connection

1. Launch SonApp on device 1
2. Wait 2-5 seconds
3. You should see toast: **"Connected to server"**
4. Another toast: **"Registered as son"**

5. Launch DadApp on device 2
6. You should see toast: **"Connected to server"**
7. Another toast: **"Registered as dad"**

**Check server console:**
```
Client registered as: son
Active clients: son
Client registered as: dad
Active clients: son, dad
```

✅ **If you see both clients registered, server connection works!**

---

### Test 2: Make a Call from SonApp

1. In SonApp, click **"Call Dad"** button
2. Status should change to: **"Calling dad..."**
3. DadApp should show toast: **"Incoming call from son..."**
4. After 1-3 seconds, both apps should show: **"Call connected!"**
5. You should see:
   - Local video (your face) in small view
   - Remote video (other device) in large view
   - Audio should work bidirectionally

6. Click **"End Call"** in either app
7. Call should end on both sides

---

### Test 3: Make a Call from DadApp

1. In DadApp, click **"Call Son"** button
2. Same flow as Test 2, but initiated from DadApp

---

### Test 4: Connection Resilience

1. With both apps connected (but not in call):
2. Stop the signaling server (Ctrl+C in terminal)
3. Apps should show: **"Disconnected from server"**
4. Apps will automatically retry: **"Reconnecting in Xs..."**
5. Restart the server: `npm start`
6. Apps should reconnect: **"Connected to server"**

✅ **Automatic reconnection works!**

---

## Troubleshooting

### Issue: "Connection failed" Toast

**Symptoms:**
- App shows "Connection failed: Failed to connect to /192.168.x.x:8080"
- Multiple retry attempts
- Never connects

**Solutions:**

1. **Check server is running**
   ```bash
   # In signaling-server directory
   npm start
   ```

2. **Verify IP address**
   - Re-check your IP: `hostname -I` (Linux) or `ipconfig` (Windows)
   - Update MainActivity.java if IP changed
   - Rebuild app

3. **Check devices on same network**
   ```bash
   # From Android device, test connectivity
   adb shell ping -c 4 192.168.x.x
   ```

4. **Check firewall**
   - Temporarily disable firewall or add rule for port 8080
   - Linux: `sudo ufw allow 8080`
   - Windows: Windows Defender Firewall → Allow app

5. **Check network_security_config.xml**
   - Ensure IP matches SERVER_URL
   - Rebuild app

---

### Issue: Apps Connect but Call Doesn't Start

**Symptoms:**
- Both apps show "Connected to server"
- Click "Call" but status stays "Calling..."
- No "Call connected!" message

**Solutions:**

1. **Check server logs**
   - Look for "Forwarding offer from son to dad"
   - If missing, server isn't routing messages

2. **Check logcat on both devices**
   ```bash
   adb logcat | grep WebRTC
   ```
   - Look for "Offer created successfully"
   - Look for "Remote description set successfully"

3. **Check ICE connection**
   - Look for "ICE connection state changed: CONNECTED"
   - If stuck at CHECKING, network may block UDP

4. **Try restarting both apps**
   - Close both apps completely
   - Clear app data if needed
   - Relaunch

---

### Issue: Video Doesn't Show

**Symptoms:**
- Call connects (status says "Connected")
- Audio works
- But video views are black

**Solutions:**

1. **Check camera permissions**
   - Settings → Apps → SonApp → Permissions → Camera
   - Must be "Allowed"

2. **Check camera in use**
   - Close other camera apps
   - Restart app

3. **Check logcat**
   ```bash
   adb logcat | grep -E "WebRTC|Camera"
   ```
   - Look for camera initialization errors

4. **Try different device**
   - Some emulators have camera issues
   - Physical devices work best

---

### Issue: No Audio

**Symptoms:**
- Call connects
- Video works
- But no audio heard

**Solutions:**

1. **Check microphone permissions**
   - Settings → Apps → SonApp → Permissions → Microphone
   - Must be "Allowed"

2. **Check device volume**
   - Increase media volume during call
   - Audio uses speakerphone mode

3. **Check Bluetooth**
   - Disable Bluetooth if connected to headset
   - Or use Bluetooth headset for audio

4. **Check logcat**
   ```bash
   adb logcat | grep -E "WebRTC|Audio"
   ```

---

### Issue: "Max retry attempts reached"

**Symptoms:**
- App tries to reconnect 5 times
- Shows "Cannot connect to server"
- Stops retrying

**Solutions:**

1. **Fix connection problem** (see above)
2. **Manually retry**
   - Close app completely
   - Relaunch app
   - Retry counter resets

---

## Advanced Configuration

### Change Server Port

**Server side** (`signaling-server/server.js`):
```javascript
const PORT = process.env.PORT || 3000; // Changed from 8080
```

**Client side** (MainActivity.java):
```java
private static final String SERVER_URL = "ws://192.168.x.x:3000/signal";
```

### Add More STUN/TURN Servers

**Edit MainActivity.java** (line ~360-380):
```java
iceServers.add(PeerConnection.IceServer.builder("stun:stun.example.com:3478").createIceServer());
iceServers.add(PeerConnection.IceServer.builder("turn:turn.example.com:3478")
        .setUsername("user")
        .setPassword("pass")
        .createIceServer());
```

### Change Video Resolution

**Edit MainActivity.java** (line ~166):
```java
videoCapturer.startCapture(1920, 1080, 30); // 1080p @ 30fps
// Or
videoCapturer.startCapture(640, 480, 15);   // 480p @ 15fps (lower bandwidth)
```

### Enable ALL Transport Types (Not Just RELAY)

**Edit MainActivity.java** (line ~387, ~497):
```java
// Remove this line:
rtcConfig.iceTransportsType = PeerConnection.IceTransportsType.RELAY;
// Or change to:
rtcConfig.iceTransportsType = PeerConnection.IceTransportsType.ALL;
```

This allows direct connections when possible (lower latency).

### Deploy Signaling Server to Cloud

For remote testing, deploy to:
- **Heroku**: Free tier, easy setup
- **DigitalOcean**: $5/month droplet
- **AWS EC2**: Free tier available

Update SERVER_URL to public IP/domain:
```java
private static final String SERVER_URL = "wss://your-domain.com/signal";
```

Note: Use `wss://` (not `ws://`) for production!

---

## Monitoring and Debugging

### View Server Status

**Browser**: http://YOUR_IP:8080
- Shows active clients
- Useful for debugging registration

**Health Check**: http://YOUR_IP:8080/health
- JSON format
- Shows connected clients and timestamp

### Android Logcat

**Filter for WebRTC logs:**
```bash
adb logcat | grep WebRTC
```

**Key messages to look for:**
```
WebSocket connected
Sent registration: {"type":"register","userId":"son"}
Offer created successfully
Remote description (answer) set successfully
ICE connection state changed: CONNECTED
Remote track added: video
```

### Server Logs

Server console shows all message routing:
```
Client registered as: son
Forwarding offer from son to dad
Forwarding ice-candidate from son to dad
Forwarding answer from dad to son
```

---

## Production Checklist

Before deploying to production:

- [ ] Replace hardcoded IP with configurable setting
- [ ] Use WSS (WebSocket Secure) instead of WS
- [ ] Deploy signaling server to cloud
- [ ] Use dedicated TURN server (not free public one)
- [ ] Add authentication to signaling server
- [ ] Implement push notifications for incoming calls
- [ ] Add call history and logging
- [ ] Implement proper error handling and user feedback
- [ ] Test on various Android versions and devices
- [ ] Perform security audit
- [ ] Add analytics and crash reporting

---

## Getting Help

**Common Resources:**
- WebRTC Docs: https://webrtc.org/
- Android WebRTC: https://webrtc.github.io/webrtc-org/native-code/android/
- WebSocket Protocol: https://developer.mozilla.org/en-US/docs/Web/API/WebSockets_API

**Check Logs:**
1. Signaling server console
2. Android logcat: `adb logcat | grep WebRTC`
3. Server health endpoint: http://YOUR_IP:8080/health

**Still stuck?**
- Check README.md for known issues
- Review troubleshooting section above
- Verify all steps in this guide were followed

---

## Summary

You now have a complete WebRTC video calling system running:

✅ Signaling server routing messages
✅ SonApp calling DadApp
✅ Peer-to-peer audio/video connection
✅ Automatic reconnection
✅ Error handling

**Next steps:**
- Experiment with video quality settings
- Try deploying server to cloud
- Add new features (screen sharing, etc.)

Enjoy your WebRTC app! 🎥📞
