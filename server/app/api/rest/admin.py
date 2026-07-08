import io
import zipfile
import csv
from fastapi import APIRouter, Depends, HTTPException, Response
from fastapi.responses import StreamingResponse
from sqlalchemy.ext.asyncio import AsyncSession
from sqlalchemy.future import select
from sqlalchemy import func, desc

from app.core.config import settings
from app.core.database import get_async_db
from app.core.models import User as DBUser, Device, Frame, Violation, Evidence, ModelVersion
from app.services.storage.minio_client import storage_client
from app.api.auth.jwt import get_current_user, RoleChecker

router = APIRouter(prefix="/admin", tags=["Admin Dashboard"])

@router.get("/stats")
async def get_stats(
    db: AsyncSession = Depends(get_async_db),
    current_user: DBUser = Depends(RoleChecker(["Admin", "Supervisor"]))
):
    """
    Retrieve general platform stats for dashboard indicators.
    """
    # 1. Counts
    devices_count_res = await db.execute(select(func.count()).select_from(Device))
    active_devices = devices_count_res.scalar() or 0

    violations_count_res = await db.execute(select(func.count()).select_from(Violation))
    total_violations = violations_count_res.scalar() or 0

    unvalidated_res = await db.execute(select(func.count()).select_from(Violation).filter(not Violation.is_validated))
    unvalidated_violations = unvalidated_res.scalar() or 0

    frames_count_res = await db.execute(select(func.count()).select_from(Frame))
    processed_frames = frames_count_res.scalar() or 0

    # 2. Violations by Type
    by_type_res = await db.execute(
        select(Violation.violation_type, func.count(Violation.id))
        .group_by(Violation.violation_type)
    )
    violations_by_type = {row[0]: row[1] for row in by_type_res.all()}

    # 3. Recent violations with frames
    recent_viols_res = await db.execute(
        select(Violation, Frame.device_id, Frame.timestamp)
        .join(Frame, Violation.frame_id == Frame.id)
        .order_by(desc(Violation.created_at))
        .limit(10)
    )
    
    recent_list = []
    for row in recent_viols_res.all():
        viol, device_id, timestamp = row
        recent_list.append({
            "id": viol.id,
            "frame_id": viol.frame_id,
            "track_id": viol.track_id,
            "violation_type": viol.violation_type,
            "confidence": viol.confidence,
            "plate_number": viol.plate_number,
            "is_validated": viol.is_validated,
            "device_id": device_id,
            "timestamp": timestamp.isoformat() if timestamp else None
        })

    return {
        "active_devices": active_devices,
        "total_violations": total_violations,
        "unvalidated_violations": unvalidated_violations,
        "processed_frames": processed_frames,
        "violations_by_type": violations_by_type,
        "recent_violations": recent_list
    }

@router.get("/violations")
async def list_violations(
    violation_type: str = None,
    is_validated: bool = None,
    limit: int = 50,
    offset: int = 0,
    db: AsyncSession = Depends(get_async_db),
    current_user: DBUser = Depends(RoleChecker(["Admin", "Supervisor", "Enforcement Officer"]))
):
    """
    List violations with basic pagination and filters.
    """
    query = select(
        Violation, 
        Frame.device_id, 
        Frame.timestamp, 
        Frame.latitude, 
        Frame.longitude,
        Evidence.original_frame_url,
        Evidence.vehicle_crop_url,
        Evidence.plate_crop_url
    ).join(Frame, Violation.frame_id == Frame.id) \
     .outerjoin(Evidence, Violation.id == Evidence.violation_id)
    
    if violation_type:
        query = query.filter(Violation.violation_type == violation_type)
    if is_validated is not None:
        query = query.filter(Violation.is_validated == is_validated)
        
    query = query.order_by(desc(Violation.created_at)).offset(offset).limit(limit)
    res = await db.execute(query)
    
    results = []
    for row in res.all():
        viol, device_id, timestamp, lat, lon, orig_url, veh_url, plt_url = row
        results.append({
            "id": viol.id,
            "frame_id": viol.frame_id,
            "track_id": viol.track_id,
            "violation_type": viol.violation_type,
            "confidence": viol.confidence,
            "plate_number": viol.plate_number,
            "is_validated": viol.is_validated,
            "created_at": viol.created_at.isoformat() if viol.created_at else None,
            "device_id": device_id,
            "timestamp": timestamp.isoformat() if timestamp else None,
            "latitude": lat,
            "longitude": lon,
            "original_frame_url": orig_url,
            "vehicle_crop_url": veh_url,
            "plate_crop_url": plt_url
        })
    return results

@router.get("/violations/export")
async def export_violations_zip(
    violation_type: str = None,
    is_validated: bool = None,
    db: AsyncSession = Depends(get_async_db),
    current_user: DBUser = Depends(get_current_user)
):
    """
    Export violations data as a ZIP file containing:
    1. A CSV with all metadata
    2. Folders for rider crops and plate crops of the exported violations.
    """
    import time
    
    query = select(
        Violation, 
        Frame.device_id, 
        Frame.timestamp, 
        Frame.latitude, 
        Frame.longitude,
        Evidence.original_frame_url,
        Evidence.vehicle_crop_url,
        Evidence.plate_crop_url
    ).join(Frame, Violation.frame_id == Frame.id) \
     .outerjoin(Evidence, Violation.id == Evidence.violation_id)
    
    if violation_type:
        query = query.filter(Violation.violation_type == violation_type)
    if is_validated is not None:
        query = query.filter(Violation.is_validated == is_validated)
        
    query = query.order_by(desc(Violation.created_at)).limit(1000)
    res = await db.execute(query)
    rows = res.all()

    zip_buffer = io.BytesIO()
    with zipfile.ZipFile(zip_buffer, "w", zipfile.ZIP_DEFLATED) as zip_file:
        csv_buffer = io.StringIO()
        csv_writer = csv.writer(csv_buffer)
        csv_writer.writerow([
            "Violation ID", "Timestamp", "Device ID", "Violation Type", 
            "Confidence", "Plate Number", "Status", "Rider Crop Filename", "Plate Crop Filename"
        ])
        
        for row in rows:
            viol, device_id, timestamp, lat, lon, orig_url, veh_url, plt_url = row
            time_str = timestamp.isoformat() if timestamp else ""
            status_str = "Validated" if viol.is_validated else "Pending Review"
            
            rider_crop_filename = ""
            plate_crop_filename = ""
            
            def get_object_path(s3_url: str) -> str:
                if not s3_url:
                    return ""
                bucket_marker = f"{settings.MINIO_BUCKET}/"
                idx = s3_url.find(bucket_marker)
                if idx != -1:
                    return s3_url[idx + len(bucket_marker):]
                parts = s3_url.split("/")
                if len(parts) > 4 and parts[0] in ("http:", "https:"):
                    return "/".join(parts[4:])
                if len(parts) >= 2:
                    return "/".join(parts[-2:])
                return ""
            
            if veh_url:
                obj_path = get_object_path(veh_url)
                if obj_path:
                    try:
                        img_bytes = storage_client.get_object_bytes(obj_path)
                        if img_bytes:
                            rider_crop_filename = f"images/rider_crop_{viol.id}.jpg"
                            zip_file.writestr(rider_crop_filename, img_bytes)
                    except Exception:
                        pass
            
            if plt_url:
                obj_path = get_object_path(plt_url)
                if obj_path:
                    try:
                        img_bytes = storage_client.get_object_bytes(obj_path)
                        if img_bytes:
                            plate_crop_filename = f"images/plate_crop_{viol.id}.jpg"
                            zip_file.writestr(plate_crop_filename, img_bytes)
                    except Exception:
                        pass
            
            csv_writer.writerow([
                viol.id,
                time_str,
                device_id,
                viol.violation_type,
                viol.confidence,
                viol.plate_number or "N/A",
                status_str,
                rider_crop_filename,
                plate_crop_filename
            ])
            
        zip_file.writestr("violations_metadata.csv", csv_buffer.getvalue())

    zip_buffer.seek(0)
    return StreamingResponse(
        zip_buffer, 
        media_type="application/zip", 
        headers={"Content-Disposition": f"attachment; filename=traffic_guard_evidence_export_{int(time.time())}.zip"}
    )

@router.get("/violations/{violation_id}")
async def get_violation_details(
    violation_id: int,
    db: AsyncSession = Depends(get_async_db),
    current_user: DBUser = Depends(RoleChecker(["Admin", "Supervisor", "Enforcement Officer"]))
):
    """
    Get detailed evidence and telemetry for a specific violation.
    """
    query = select(Violation, Frame, Evidence) \
        .join(Frame, Violation.frame_id == Frame.id) \
        .outerjoin(Evidence, Violation.id == Evidence.violation_id) \
        .filter(Violation.id == violation_id)
        
    res = await db.execute(query)
    row = res.first()
    if not row:
        raise HTTPException(status_code=404, detail="Violation not found")
        
    viol, frame, evidence = row
    
    evidence_detail = None
    if evidence:
        evidence_detail = {
            "id": evidence.id,
            "original_frame_url": evidence.original_frame_url,
            "annotated_frame_url": evidence.annotated_frame_url,
            "vehicle_crop_url": evidence.vehicle_crop_url,
            "plate_crop_url": evidence.plate_crop_url,
            "metadata_json": evidence.metadata_json,
            "created_at": evidence.created_at.isoformat() if evidence.created_at else None
        }
        
    return {
        "id": viol.id,
        "violation_type": viol.violation_type,
        "confidence": viol.confidence,
        "plate_number": viol.plate_number,
        "is_validated": viol.is_validated,
        "created_at": viol.created_at.isoformat() if viol.created_at else None,
        "device_id": frame.device_id,
        "timestamp": frame.timestamp.isoformat() if frame.timestamp else None,
        "latitude": frame.latitude,
        "longitude": frame.longitude,
        "speed": frame.speed,
        "heading": frame.heading,
        "evidence": evidence_detail
    }

@router.post("/violations/{violation_id}/validate")
async def toggle_violation_validation(
    violation_id: int,
    is_validated: bool,
    db: AsyncSession = Depends(get_async_db),
    current_user: DBUser = Depends(RoleChecker(["Admin", "Supervisor"]))
):
    """
    Mark a violation as validated (guilty) or invalidate it.
    """
    query = select(Violation).filter(Violation.id == violation_id)
    res = await db.execute(query)
    viol = res.scalars().first()
    if not viol:
        raise HTTPException(status_code=404, detail="Violation not found")
        
    viol.is_validated = is_validated
    await db.commit()
    await db.refresh(viol)
    return {"id": viol.id, "is_validated": viol.is_validated, "status": "updated"}

@router.get("/users")
async def list_users(
    db: AsyncSession = Depends(get_async_db),
    current_user: DBUser = Depends(RoleChecker(["Admin"]))
):
    """
    List all platform users (officers, supervisor, admin).
    """
    res = await db.execute(select(DBUser).order_by(DBUser.created_at.desc()))
    users = res.scalars().all()
    return [
        {
            "id": u.id,
            "username": u.username,
            "email": u.email,
            "role": u.role,
            "created_at": u.created_at.isoformat() if u.created_at else None
        }
        for u in users
    ]

@router.get("/models")
async def list_models(
    db: AsyncSession = Depends(get_async_db),
    current_user: DBUser = Depends(RoleChecker(["Admin", "Supervisor"]))
):
    """
    List loaded AI model versions.
    """
    res = await db.execute(select(ModelVersion).order_by(ModelVersion.loaded_at.desc()))
    models = res.scalars().all()
    return [
        {
            "id": m.id,
            "model_name": m.model_name,
            "version": m.version,
            "status": m.status,
            "loaded_at": m.loaded_at.isoformat() if m.loaded_at else None
        }
        for m in models
    ]

@router.get("/evidence/{object_path:path}")
async def proxy_evidence_file(
    object_path: str,
    current_user: DBUser = Depends(get_current_user)
):
    """
    Serve object bytes directly from S3 bucket as an HTTP response.
    This resolves CORS and internal network mapping issues.
    """
    # Fetch object bytes from storage client
    img_bytes = storage_client.get_object_bytes(object_path)
    if img_bytes is None:
         raise HTTPException(status_code=404, detail="Evidence file not found")
    
    # Return binary response
    return Response(content=img_bytes, media_type="image/jpeg")
