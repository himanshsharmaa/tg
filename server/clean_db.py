import asyncio
import sys
import os
from sqlalchemy import text

sys.path.append(os.path.dirname(os.path.abspath(__file__)))

from app.core.database import async_session_factory
from app.pipelines.live_pipeline import tracker_registry

async def clean_database():
    try:
        async with async_session_factory() as db:
            print("Cleaning all dashboard data (Evidence, Violation, Track, Frame)...")
            
            # Delete in order of foreign key dependencies
            await db.execute(text("DELETE FROM evidence;"))
            await db.execute(text("DELETE FROM violations;"))
            await db.execute(text("DELETE FROM tracks;"))
            await db.execute(text("DELETE FROM frames;"))
            
            await db.commit()
            
            # Clear active in-memory tracker sessions
            tracker_registry.trackers.clear()
            
            print("Successfully cleaned all dashboard records and reset tracker sessions.")
    except Exception as e:
        print(f"Error cleaning database: {e}")

if __name__ == "__main__":
    asyncio.run(clean_database())
