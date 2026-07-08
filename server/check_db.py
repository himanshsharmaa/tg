import asyncio
import sys
import os
from sqlalchemy.future import select
from sqlalchemy import func

sys.path.append(os.path.dirname(os.path.abspath(__file__)))

from app.core.database import async_session_factory
from app.core.models import Device, Frame, Track, Violation, Evidence

async def check_db():
    try:
        async with async_session_factory() as db:
            devices = (await db.execute(select(func.count()).select_from(Device))).scalar()
            frames = (await db.execute(select(func.count()).select_from(Frame))).scalar()
            tracks = (await db.execute(select(func.count()).select_from(Track))).scalar()
            violations = (await db.execute(select(func.count()).select_from(Violation))).scalar()
            evidence = (await db.execute(select(func.count()).select_from(Evidence))).scalar()
            
            print("=== DB DIAGNOSTIC RESULTS ===")
            print(f"Devices count: {devices}")
            print(f"Frames count: {frames}")
            print(f"Tracks count: {tracks}")
            print(f"Violations count: {violations}")
            print(f"Evidence count: {evidence}")

            if violations > 0:
                viols = (await db.execute(select(Violation).order_by(Violation.id.desc()).limit(30))).scalars().all()
                for v in viols:
                    print(f"Violation ID: {v.id}, Type: {v.violation_type}, Frame: {v.frame_id}, Track: {v.track_id}, Plate: {v.plate_number}")
    except Exception as e:
        print(f"DB Error: {e}")

if __name__ == "__main__":
    asyncio.run(check_db())
