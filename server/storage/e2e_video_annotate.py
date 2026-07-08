import asyncio
import cv2
import time
import os
import sys

# Ensure app module can be found
sys.path.append(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))

from app.core.database import async_session_factory
from app.pipelines.live_pipeline import live_pipeline

# Detect if running inside Docker container (where Tesseract is available) or locally on host
if os.path.exists("/app/storage/"):
    VIDEO_PATH = "/app/storage/20220824144307_0060.mp4"
    OUTPUT_PATH = "/app/storage/output_annotated.mp4"
else:
    VIDEO_PATH = os.path.join(os.path.dirname(os.path.abspath(__file__)), "20220824144307_0060.mp4")
    OUTPUT_PATH = os.path.join(os.path.dirname(os.path.abspath(__file__)), "output_annotated.mp4")

async def run_test():
    print(f"Starting pipeline test on video: {VIDEO_PATH}")
    cap = cv2.VideoCapture(VIDEO_PATH)
    if not cap.isOpened():
        print("Failed to open video.")
        return
    
    # Get video properties
    width = int(cap.get(cv2.CAP_PROP_FRAME_WIDTH))
    height = int(cap.get(cv2.CAP_PROP_FRAME_HEIGHT))
    fps = cap.get(cv2.CAP_PROP_FPS)
    if fps <= 0:
        fps = 25.0
        
    print(f"Video Properties: Resolution {width}x{height}, FPS {fps}")
    
    # Initialize VideoWriter
    fourcc = cv2.VideoWriter_fourcc(*'mp4v')
    out = cv2.VideoWriter(OUTPUT_PATH, fourcc, fps, (width, height))
    if not out.isOpened():
        print("Failed to initialize VideoWriter.")
        cap.release()
        return

    print(f"Saving output video to: {OUTPUT_PATH}")

    import uuid
    run_id = str(uuid.uuid4())[:8]
    
    print("Initializing test device in DB...")
    from app.core.models import Device
    from sqlalchemy.future import select
    async with async_session_factory() as db:
        existing = await db.execute(select(Device).filter(Device.id == "test_device_001"))
        if not existing.scalars().first():
            db.add(Device(id="test_device_001", name="E2E Test Device", status="active"))
            await db.commit()
            
    frame_count = 0
    start_time = time.time()
    
    # Process the complete video
    while True:
        ret, frame = cap.read()
        if not ret:
            break
            
        # Encode frame as JPEG to simulate transmission/API format
        _, buffer = cv2.imencode('.jpg', frame, [cv2.IMWRITE_JPEG_QUALITY, 80])
        frame_bytes = buffer.tobytes()
        
        telemetry = {
            "device_id": "test_device_001",
            "frame_id": f"test_frame_{run_id}_{frame_count}",
            "timestamp": "2026-06-19T10:00:00.000Z",
            "latitude": 34.0,
            "longitude": -118.0,
            "speed": 65.0,  # Speeding
            "heading": 90.0
        }
        
        frame_latency = 0.0
        try:
            async with async_session_factory() as db:
                f_start = time.time()
                result = await live_pipeline.process_frame(frame_bytes, telemetry, db)
                frame_latency = (time.time() - f_start) * 1000
                
                # Print progress
                if frame_count % 50 == 0:
                    print(f"Processed frame {frame_count:04d}: Violation='{result.violation}' Plate='{result.plate_number}' Latency={frame_latency:.1f}ms")
                
                # Bounding box drawing colors (BGR format)
                colors = {
                    "motorcycle": (255, 0, 0),     # Blue
                    "rider": (255, 255, 0),        # Cyan
                    "license_plate": (0, 255, 255), # Yellow
                    "helmet": (0, 255, 0),         # Green
                    "no_helmet": (0, 0, 255)       # Red
                }
                
                # Draw bounding boxes
                for box in result.bounding_boxes:
                    c_name = box.class_name
                    color = colors.get(c_name, (255, 255, 255)) # White fallback
                    
                    # Convert normalized coords back to absolute frame dimensions
                    x1 = int(box.x_min * width)
                    y1 = int(box.y_min * height)
                    x2 = int(box.x_max * width)
                    y2 = int(box.y_max * height)
                    
                    # Draw rectangle
                    cv2.rectangle(frame, (x1, y1), (x2, y2), color, 3)
                    
                    # Draw text label background
                    label = f"{c_name} (ID:{box.track_id or '?'})"
                    font = cv2.FONT_HERSHEY_SIMPLEX
                    scale = 0.6
                    thickness = 2
                    (l_w, l_h), baseline = cv2.getTextSize(label, font, scale, thickness)
                    cv2.rectangle(frame, (x1, y1 - l_h - 10), (x1 + l_w + 10, y1), color, cv2.FILLED)
                    cv2.putText(frame, label, (x1 + 5, y1 - 5), font, scale, (0, 0, 0), thickness, cv2.LINE_AA)
                
                # Draw HUD (Heads-Up Display)
                cv2.rectangle(frame, (20, 20), (450, 180), (0, 0, 0), cv2.FILLED)
                cv2.rectangle(frame, (20, 20), (450, 180), (0, 255, 255), 2)
                
                hud_font = cv2.FONT_HERSHEY_SIMPLEX
                cv2.putText(frame, "U.N.C.L.E. TRAFFIC GUARD", (35, 50), hud_font, 0.7, (0, 255, 255), 2, cv2.LINE_AA)
                cv2.putText(frame, f"Frame: {frame_count:04d}", (35, 80), hud_font, 0.6, (255, 255, 255), 1, cv2.LINE_AA)
                cv2.putText(frame, f"Active Violation: {result.violation or 'None'}", (35, 110), hud_font, 0.6, (0, 0, 255) if result.violation else (0, 255, 0), 2, cv2.LINE_AA)
                cv2.putText(frame, f"Plate Recognized: {result.plate_number or 'Processing...'}", (35, 140), hud_font, 0.6, (255, 255, 255), 1, cv2.LINE_AA)
                cv2.putText(frame, f"Frame Latency: {frame_latency:.1f} ms", (35, 165), hud_font, 0.5, (200, 200, 200), 1, cv2.LINE_AA)
                
        except Exception as e:
            print(f"Error processing frame {frame_count}: {e}")
            import traceback
            traceback.print_exc()
            
        # Write annotated frame to output video
        out.write(frame)
        frame_count += 1
        
    # Release resources
    cap.release()
    out.release()
    print(f"Completed! Processed {frame_count} frames in {time.time()-start_time:.2f} seconds.")
    print(f"Annotated video saved successfully at: {OUTPUT_PATH}")

if __name__ == "__main__":
    asyncio.run(run_test())
