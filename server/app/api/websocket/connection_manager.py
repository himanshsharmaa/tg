import struct
import json
from typing import Dict, Any, Tuple
from fastapi import WebSocket, WebSocketDisconnect
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.logger import logger
from app.api.auth.jwt import authenticate_device
from app.pipelines.live_pipeline import live_pipeline, tracker_registry
from app.workers.tasks.offline_tasks import process_offline_frame_task
import base64

class ConnectionManager:
    def __init__(self):
        # Maps active device_id to active WebSocket session
        self.active_connections: Dict[str, WebSocket] = {}

    async def connect(self, device_id: str, websocket: WebSocket, db: AsyncSession) -> bool:
        """
        Authenticate device and register its connection.
        """
        try:
            # Check device permissions (blocked, deactivated, registered)
            await authenticate_device(device_id, db)
            await websocket.accept()
            
            # Close existing connection if already registered
            if device_id in self.active_connections:
                logger.info(f"Device {device_id} reconnected. Terminating previous WebSocket session.")
                try:
                    await self.active_connections[device_id].close(code=1000)
                except Exception:
                    pass
            
            self.active_connections[device_id] = websocket
            logger.info(f"Device connection established: {device_id}. Active sessions count: {len(self.active_connections)}")
            return True
        except Exception as e:
            logger.warning(f"Device authentication failed for {device_id} connection request: {e}")
            try:
                # Reject connection
                await websocket.close(code=4003)
            except Exception:
                pass
            return False

    def disconnect(self, device_id: str):
        """
        Deregister device connection.
        """
        if device_id in self.active_connections:
            del self.active_connections[device_id]
            tracker_registry.remove_tracker(device_id)
            logger.info(f"Device connection closed: {device_id}. Active sessions count: {len(self.active_connections)}")

    async def send_personal_message(self, message: Dict[str, Any], websocket: WebSocket):
        """
        Send a JSON payload to a single WebSocket.
        """
        await websocket.send_json(message)

    async def broadcast(self, message: Dict[str, Any]):
        """
        Broadcast JSON payload to all active device sessions.
        """
        for device_id, connection in list(self.active_connections.items()):
            try:
                await connection.send_json(message)
            except Exception:
                # Handle dead connections
                self.disconnect(device_id)

    def parse_binary_frame(self, data: bytes) -> Tuple[Dict[str, Any], bytes]:
        """
        Parses custom binary frame payload.
        Format:
        - Bytes 0-3 (4 bytes): Big-endian UInt32 length of JSON metadata string (L)
        - Bytes 4 to 4+L-1: JSON UTF-8 encoded metadata string
        - Bytes 4+L to end: Raw image JPEG bytes
        """
        if len(data) < 4:
            raise ValueError("Invalid binary packet: payload too short.")

        # Read JSON length
        json_len = struct.unpack(">I", data[:4])[0]
        
        if len(data) < 4 + json_len:
            raise ValueError(f"Invalid binary packet: metadata size mismatch (expected {json_len} bytes, got {len(data) - 4}).")

        # Read JSON metadata
        json_bytes = data[4:4+json_len]
        metadata = json.loads(json_bytes.decode("utf-8"))

        # Remaining bytes represent the raw image binary
        image_bytes = data[4+json_len:]
        return metadata, image_bytes

    async def handle_stream(self, device_id: str, websocket: WebSocket, db: AsyncSession):
        """
        Listens to the WebSocket loop and processes incoming binary frames or text commands.
        """
        try:
            while True:
                # Receive message. Can be bytes (binary) or text
                message = await websocket.receive()
                
                # Check for disconnect
                if "type" in message and message["type"] == "websocket.disconnect":
                    break
                
                # 1. Handle Binary Frame Ingestion
                if "bytes" in message and message["bytes"] is not None:
                    binary_data: bytes = message["bytes"]
                    
                    try:
                        metadata, image_bytes = self.parse_binary_frame(binary_data)
                        
                        # Validate device ID inside metadata matches WebSocket registration
                        m_device_id = metadata.get("device_id")
                        if m_device_id != device_id:
                            logger.warning(f"Device ID mismatch: WebSocket registered as {device_id}, frame claims {m_device_id}")
                            metadata["device_id"] = device_id
                        
                        # Check if it's an offline frame (telemetry has offline status) or normal live frame
                        is_offline = metadata.get("offline", False)
                        
                        if is_offline:
                            # Send offline frames to the Celery offline background tasks queue (Base64 wrapper for Celery compatibility)
                            frame_b64 = base64.b64encode(image_bytes).decode("utf-8")
                            process_offline_frame_task.delay(frame_b64, metadata)
                            
                            # Reply with an immediate acknowledgment receipt
                            await websocket.send_json({
                                "frame_id": metadata.get("frame_id"),
                                "status": "queued",
                                "message": "Offline frame accepted into processing queue."
                            })
                        else:
                            # Process live frame in pipeline
                            detection_result = await live_pipeline.process_frame(
                                frame_bytes=image_bytes,
                                telemetry=metadata,
                                db=db
                            )
                            # Return real-time results via socket
                            await websocket.send_json(detection_result.model_dump())
                            
                    except Exception as e:
                        logger.error(f"Failed to process incoming binary frame on {device_id}: {e}")
                        await websocket.send_json({
                            "error": "Frame processing failed",
                            "details": str(e)
                        })

                # 2. Handle Text (Heartbeats or telemetry updates)
                elif "text" in message and message["text"] is not None:
                    text_data: str = message["text"]
                    try:
                        payload = json.loads(text_data)
                        msg_type = payload.get("type", "unknown")
                        
                        if msg_type == "heartbeat":
                            # Return pong
                            await websocket.send_json({"type": "heartbeat_ack", "timestamp": payload.get("timestamp")})
                        else:
                            logger.info(f"Received text message from {device_id}: {text_data}")
                    except json.JSONDecodeError:
                        # Simple plain text ping fallback
                        if text_data.strip().lower() == "ping":
                            await websocket.send_text("pong")
                        else:
                            logger.warning(f"Unrecognized text payload on {device_id}: {text_data}")
                            
        except WebSocketDisconnect:
            logger.info(f"WebSocket disconnected natively for device: {device_id}")
        finally:
            self.disconnect(device_id)

# Global connection manager instance
connection_manager = ConnectionManager()
