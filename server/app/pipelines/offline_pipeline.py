from typing import Dict, Any
import asyncio
from app.core.logger import logger
from app.pipelines.live_pipeline import live_pipeline
from app.core.database import async_session_factory

class OfflinePipeline:
    def process_offline_frame(
        self,
        frame_bytes: bytes,
        telemetry: Dict[str, Any]
    ):
        """
        Processes a buffered frame uploaded offline in a background worker context.
        Uses asyncio.run() to execute the async live pipeline safely in a Celery sync task thread.
        """
        device_id = telemetry.get("device_id")
        frame_id = telemetry.get("frame_id")
        logger.info(f"Offline Pipeline: Back-processing frame {frame_id} for device {device_id}")

        async def run_pipeline():
            async with async_session_factory() as db:
                result = await live_pipeline.process_frame(
                    frame_bytes=frame_bytes,
                    telemetry=telemetry,
                    db=db
                )
                return result

        try:
            result = asyncio.run(run_pipeline())
            logger.info(f"Offline Pipeline: Back-processed frame {frame_id}. Violation: {result.violation}")
            return result
        except Exception as e:
            logger.error(f"Offline Pipeline: Failed processing frame {frame_id}: {e}")
            raise e

# Global offline pipeline instance
offline_pipeline = OfflinePipeline()
