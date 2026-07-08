from typing import Dict, Any
import base64
from app.workers.celery_app import celery_app
from app.core.logger import logger
from app.pipelines.live_pipeline import live_pipeline
from app.core.database import async_session_factory
import asyncio

@celery_app.task(name="app.workers.tasks.live_tasks.process_live_frame_task", bind=True, max_retries=3)
def process_live_frame_task(self, frame_b64: str, telemetry: Dict[str, Any]) -> Dict[str, Any]:
    """
    Optional Celery worker task to run live frame parsing in a distributed pool.
    """
    logger.debug(f"Celery live task started: Frame {telemetry.get('frame_id')}")
    try:
        frame_bytes = base64.b64decode(frame_b64)
    except Exception as e:
        logger.error(f"Failed to decode base64 frame in Celery: {e}")
        return {"status": "error", "error": "Base64 decode failed"}

    async def run():
        async with async_session_factory() as db:
            response = await live_pipeline.process_frame(
                frame_bytes=frame_bytes,
                telemetry=telemetry,
                db=db
            )
            return response.model_dump()

    try:
        return asyncio.run(run())
    except Exception as exc:
        logger.error(f"Retry live task due to failure: {exc}")
        raise self.retry(exc=exc, countdown=1)
