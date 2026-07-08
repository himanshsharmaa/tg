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
else:
    VIDEO_PATH = os.path.join(os.path.dirname(os.path.abspath(__file__)), "20220824144307_0060.mp4")

async def run_test():
    print(f"Starting pipeline test on video: {VIDEO_PATH}")
    cap = cv2.VideoCapture(VIDEO_PATH)
    if not cap.isOpened():
        print("Failed to open video.")
        return
    
    frame_count = 0
    start_time = time.time()
    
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
            
    # Process the complete video
    while True:
        ret, frame = cap.read()
        if not ret:
            break
            
        # Keep original high resolution to preserve license plate details
        # frame = cv2.resize(frame, (1280, 720))
        _, buffer = cv2.imencode('.jpg', frame, [cv2.IMWRITE_JPEG_QUALITY, 80])
        frame_bytes = buffer.tobytes()
        
        telemetry = {
            "device_id": "test_device_001",
            "frame_id": f"test_frame_{run_id}_{frame_count}",
            "timestamp": "2026-06-19T10:00:00.000Z",
            "latitude": 34.0,
            "longitude": -118.0,
            "speed": 65.0,  # Over the default 60 km/h limit to trigger speed violations
            "heading": 90.0
        }
        
        try:
            async with async_session_factory() as db:
                result = await live_pipeline.process_frame(frame_bytes, telemetry, db)
                print(f"Frame {frame_count:02d}: "
                      f"Violation='{result.violation}' "
                      f"Conf={result.confidence:.2f} "
                      f"Plate='{result.plate_number}' "
                      f"Helmet={'OK' if result.helmet else 'NO'} "
                      f"Boxes={len(result.bounding_boxes)}")
        except Exception as e:
            print(f"Error processing frame {frame_count}: {e}")
            import traceback
            traceback.print_exc()
            
        frame_count += 1
        
    cap.release()
    print(f"Completed! Processed {frame_count} frames in {time.time()-start_time:.2f} seconds.")

if __name__ == "__main__":
    asyncio.run(run_test())
