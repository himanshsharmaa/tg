import asyncio
import os
import sys
import time
import cv2

# Ensure app can be imported
sys.path.append(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))

from app.core.database import async_session_factory
from app.core.models import Evidence, Violation, Frame, Track
from sqlalchemy import delete, select

async def clear_db():
    print("Clearing database...")
    async with async_session_factory() as db:
        await db.execute(delete(Evidence))
        await db.execute(delete(Violation))
        await db.execute(delete(Frame))
        await db.execute(delete(Track))
        await db.commit()
    print("Database cleared.")

async def check_violations():
    print("\nQuerying violations from DB:")
    async with async_session_factory() as db:
        res = await db.execute(select(Violation))
        violations = res.scalars().all()
        print(f"Total Violations in DB: {len(violations)}")
        for v in violations:
            print(f"ID: {v.id} | Track: {v.track_id} | Type: {v.violation_type} | Plate: '{v.plate_number}' | Conf: {v.confidence:.2f}")

async def run_pipeline():
    print("Initializing video pipeline test...")
    from app.pipelines.live_pipeline import live_pipeline
    
    video_path = "/app/storage/20220824144307_0060.mp4"
    cap = cv2.VideoCapture(video_path)
    if not cap.isOpened():
        print("Failed to open video.")
        return
        
    import uuid
    run_id = str(uuid.uuid4())[:8]
    
    print("Initializing test device in DB...")
    from app.core.models import Device
    async with async_session_factory() as db:
        existing = await db.execute(select(Device).filter(Device.id == "test_device_001"))
        if not existing.scalars().first():
            db.add(Device(id="test_device_001", name="E2E Test Device", status="active"))
            await db.commit()
            
    frame_count = 0
    max_frames = 250
    start_time = time.time()
    
    while frame_count < max_frames:
        ret, frame = cap.read()
        if not ret:
            break
            
        _, buffer = cv2.imencode('.jpg', frame, [cv2.IMWRITE_JPEG_QUALITY, 80])
        frame_bytes = buffer.tobytes()
        
        telemetry = {
            "device_id": "test_device_001",
            "frame_id": f"test_frame_{run_id}_{frame_count}",
            "timestamp": "2026-06-19T10:00:00.000Z",
            "latitude": 34.0,
            "longitude": -118.0,
            "speed": 65.0,
            "heading": 90.0
        }
        
        try:
            async with async_session_factory() as db:
                result = await live_pipeline.process_frame(frame_bytes, telemetry, db)
                print(f"Frame {frame_count:02d}: Violation='{result.violation}' Conf={result.confidence:.2f} Plate='{result.plate_number}' Helmet={'OK' if result.helmet else 'NO'}")
        except Exception as e:
            print(f"Error processing frame {frame_count}: {e}")
            
        frame_count += 1
        
    cap.release()
    print(f"Completed! Processed {frame_count} frames in {time.time()-start_time:.2f} seconds.")

async def main():
    await clear_db()
    await run_pipeline()
    await check_violations()

if __name__ == "__main__":
    asyncio.run(main())
