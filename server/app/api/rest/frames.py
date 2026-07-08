import base64
import datetime
from typing import Dict, Any
from fastapi import APIRouter, Depends, Header, Request, status, HTTPException
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.database import get_async_db
from app.api.auth.jwt import authenticate_device
from app.workers.tasks.offline_tasks import process_offline_frame_task
from app.core.logger import logger

router = APIRouter(prefix="/frames", tags=["Frames"])

@router.post("/upload", status_code=status.HTTP_202_ACCEPTED)
async def upload_frame(
    request: Request,
    x_device_id: str = Header(..., alias="X-Device-ID"),
    x_frame_id: str = Header(..., alias="X-Frame-ID"),
    x_timestamp: int = Header(..., alias="X-Timestamp"),
    x_gps_lat: float = Header(..., alias="X-GPS-Lat"),
    x_gps_lng: float = Header(..., alias="X-GPS-Lng"),
    db: AsyncSession = Depends(get_async_db)
):
    """
    Ingests off-line cached frames uploaded by client application.
    Validates device registration, reads binary image data, formats telemetry,
    and dispatches frame processing to the background worker.
    """
    # 1. Authenticate the device
    await authenticate_device(x_device_id, db)

    # 2. Read raw binary body bytes
    image_bytes = await request.body()
    if not image_bytes:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail="Request body cannot be empty. Raw JPEG image bytes are required."
        )

    # 3. Construct the telemetry payload with ISO formatted timestamp
    try:
        # Detect if timestamp is in milliseconds (common in Android) or seconds
        if x_timestamp > 1e11:
            dt = datetime.datetime.utcfromtimestamp(x_timestamp / 1000.0)
        else:
            dt = datetime.datetime.utcfromtimestamp(x_timestamp)
        timestamp_iso = dt.isoformat()
    except Exception as e:
        logger.warning(f"Error parsing timestamp {x_timestamp}: {e}. Falling back to UTC now.")
        timestamp_iso = datetime.datetime.utcnow().isoformat()

    telemetry: Dict[str, Any] = {
        "device_id": x_device_id,
        "frame_id": x_frame_id,
        "timestamp": timestamp_iso,
        "latitude": x_gps_lat,
        "longitude": x_gps_lng,
        "offline": True
    }

    # 4. base64-encode image bytes for Celery payload JSON serialization
    frame_b64 = base64.b64encode(image_bytes).decode("utf-8")

    # 5. Dispatch background task
    process_offline_frame_task.delay(frame_b64, telemetry)

    return {
        "frame_id": x_frame_id,
        "status": "queued",
        "message": "Offline frame accepted into processing queue."
    }
