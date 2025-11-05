# WebRTC Signaling Server

This is a WebSocket-based signaling server for the SonApp and DadApp WebRTC video calling application.

## Installation

```bash
npm install
```

## Running the Server

```bash
npm start
```

Or for development with auto-reload:

```bash
npm run dev
```

## Server Configuration

The server runs on port 8080 by default. You can change this by setting the `PORT` environment variable:

```bash
PORT=3000 npm start
```

## Finding Your Local IP Address

To connect from Android devices, you need to use your local network IP address:

### On Linux:
```bash
ip addr show | grep "inet "
```

### On macOS:
```bash
ifconfig | grep "inet "
```

### On Windows:
```bash
ipconfig
```

Look for your local network IP (typically 192.168.x.x or 10.0.x.x).

## Updating Android Apps

After finding your IP address, update the `SERVER_URL` in both SonApp and DadApp:

```java
private static final String SERVER_URL = "ws://YOUR_IP_ADDRESS:8080/signal";
```

For example:
```java
private static final String SERVER_URL = "ws://192.168.100.11:8080/signal";
```

## Testing

1. Start the signaling server
2. Open http://localhost:8080 in a browser to see the status
3. Run SonApp on one device
4. Run DadApp on another device
5. Both should register and be able to call each other

## API Endpoints

### WebSocket (ws://localhost:8080/signal)

Messages exchanged:

- **register**: Register a client with a userId
- **offer**: Send WebRTC offer to peer
- **answer**: Send WebRTC answer to peer
- **ice-candidate**: Send ICE candidate to peer
- **end-call**: Notify peer that call ended
- **registered**: Server confirmation of registration
- **error**: Server error message

### HTTP

- `GET /` - Server status page
- `GET /health` - JSON health check with active clients

## Message Format

All messages are JSON objects:

```json
{
  "type": "register",
  "userId": "son"
}
```

```json
{
  "type": "offer",
  "to": "dad",
  "sdp": "v=0..."
}
```

```json
{
  "type": "ice-candidate",
  "to": "dad",
  "candidate": {
    "sdpMid": "0",
    "sdpMLineIndex": 0,
    "sdp": "candidate:..."
  }
}
```
