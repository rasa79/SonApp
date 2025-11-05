const WebSocket = require('ws');
const express = require('express');
const http = require('http');

// Create Express app for HTTP server
const app = express();
const server = http.createServer(app);

// Create WebSocket server
const wss = new WebSocket.Server({
    server: server,
    path: '/signal'
});

// Store connected clients
const clients = new Map(); // userId -> WebSocket connection

console.log('WebRTC Signaling Server starting...');

// WebSocket connection handler
wss.on('connection', (ws, req) => {
    console.log('New client connected from:', req.socket.remoteAddress);

    let userId = null;

    // Handle incoming messages
    ws.on('message', (message) => {
        try {
            const data = JSON.parse(message.toString());
            console.log('Received message:', data);

            switch (data.type) {
                case 'register':
                    // Register client with their userId
                    userId = data.userId;
                    clients.set(userId, ws);
                    console.log(`Client registered as: ${userId}`);
                    console.log(`Active clients: ${Array.from(clients.keys()).join(', ')}`);

                    // Send confirmation back
                    ws.send(JSON.stringify({
                        type: 'registered',
                        userId: userId
                    }));
                    break;

                case 'offer':
                case 'answer':
                case 'ice-candidate':
                case 'end-call':
                    // Forward message to the target peer
                    const targetId = data.to;
                    const targetWs = clients.get(targetId);

                    if (targetWs && targetWs.readyState === WebSocket.OPEN) {
                        console.log(`Forwarding ${data.type} from ${userId} to ${targetId}`);
                        targetWs.send(JSON.stringify(data));
                    } else {
                        console.log(`Target ${targetId} not found or not connected`);
                        ws.send(JSON.stringify({
                            type: 'error',
                            message: `User ${targetId} is not available`
                        }));
                    }
                    break;

                default:
                    console.log('Unknown message type:', data.type);
            }
        } catch (error) {
            console.error('Error processing message:', error);
            ws.send(JSON.stringify({
                type: 'error',
                message: 'Invalid message format'
            }));
        }
    });

    // Handle client disconnection
    ws.on('close', () => {
        if (userId) {
            console.log(`Client ${userId} disconnected`);
            clients.delete(userId);
            console.log(`Active clients: ${Array.from(clients.keys()).join(', ')}`);

            // Notify other clients about disconnection
            clients.forEach((clientWs, clientId) => {
                if (clientWs.readyState === WebSocket.OPEN) {
                    clientWs.send(JSON.stringify({
                        type: 'peer-disconnected',
                        userId: userId
                    }));
                }
            });
        } else {
            console.log('Unregistered client disconnected');
        }
    });

    // Handle errors
    ws.on('error', (error) => {
        console.error('WebSocket error:', error);
    });

    // Send welcome message
    ws.send(JSON.stringify({
        type: 'welcome',
        message: 'Connected to WebRTC signaling server'
    }));
});

// HTTP endpoint for health check
app.get('/health', (req, res) => {
    res.json({
        status: 'running',
        clients: Array.from(clients.keys()),
        timestamp: new Date().toISOString()
    });
});

app.get('/', (req, res) => {
    res.send(`
        <h1>WebRTC Signaling Server</h1>
        <p>Server is running. Connect via WebSocket at ws://localhost:8080/signal</p>
        <p>Active clients: ${Array.from(clients.keys()).join(', ') || 'none'}</p>
        <p><a href="/health">Health Check</a></p>
    `);
});

// Start server
const PORT = process.env.PORT || 8080;
server.listen(PORT, '0.0.0.0', () => {
    console.log(`Signaling server listening on port ${PORT}`);
    console.log(`WebSocket endpoint: ws://0.0.0.0:${PORT}/signal`);
    console.log(`HTTP endpoint: http://0.0.0.0:${PORT}`);
    console.log(`Use your local IP address (e.g., ws://192.168.100.11:${PORT}/signal) for Android apps`);
});

// Graceful shutdown
process.on('SIGTERM', () => {
    console.log('Shutting down server...');
    wss.clients.forEach(client => {
        client.close();
    });
    server.close(() => {
        console.log('Server shut down');
        process.exit(0);
    });
});
