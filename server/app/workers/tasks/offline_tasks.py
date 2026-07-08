from typing import Dict, Any
import base64
from app.workers.celery_app import celery_app
from app.core.logger import logger
from app.pipelines.offline_pipeline import offline_pipeline
from app.services.ocr.ocr_service import ocr_service
from app.services.notifications.notification_service import notification_service
import asyncio

@celery_app.task(name="app.workers.tasks.offline_tasks.process_offline_frame_task", bind=True, max_retries=5)
def process_offline_frame_task(self, frame_b64: str, telemetry: Dict[str, Any]) -> Dict[str, Any]:
    """
    Worker task to process frames buffered by mobile device when offline.
    """
    frame_id = telemetry.get("frame_id")
    device_id = telemetry.get("device_id")
    logger.info(f"Celery offline task: Ingesting frame {frame_id} for device {device_id}")

    try:
        frame_bytes = base64.b64decode(frame_b64)
    except Exception as e:
        logger.error(f"Failed to decode frame bytes: {e}")
        return {"status": "error", "message": "Failed to decode frame bytes"}

    try:
        result = offline_pipeline.process_offline_frame(frame_bytes, telemetry)
        return {
            "status": "success",
            "frame_id": frame_id,
            "violation": result.violation,
            "plate": result.plate_number
        }
    except Exception as exc:
        logger.warning(f"Error in offline frame processing task. Retrying. Error: {exc}")
        # Retry with exponential backoff
        raise self.retry(exc=exc, countdown=2 ** self.request.retries)

@celery_app.task(name="app.workers.tasks.offline_tasks.process_ocr_task")
def process_ocr_task(plate_crop_b64: str) -> Dict[str, Any]:
    """
    Performs OCR in the background queue.
    """
    try:
        crop_bytes = base64.b64decode(plate_crop_b64)
        import cv2
        import numpy as np
        nparr = np.frombuffer(crop_bytes, np.uint8)
        img = cv2.imdecode(nparr, cv2.IMREAD_COLOR)
        
        plate_text, confidence = ocr_service.extract_plate_text(img)
        return {"plate_text": plate_text, "confidence": confidence}
    except Exception as e:
        logger.error(f"Background OCR task failed: {e}")
        return {"error": str(e)}

@celery_app.task(name="app.workers.tasks.offline_tasks.process_evidence_task")
def process_evidence_task(violation_id: int, original_url: str, annotated_url: str) -> str:
    """
    Placeholder task for extra evidence post-processing.
    """
    logger.info(f"Background evidence post-processing for violation ID: {violation_id}")
    return "completed"

@celery_app.task(name="app.workers.tasks.offline_tasks.process_notification_task")
def process_notification_task(violation_data: Dict[str, Any]):
    """
    Sends out email/webhook alerts in the background.
    """
    asyncio.run(notification_service.notify_violation(violation_data))
