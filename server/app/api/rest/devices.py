from fastapi import APIRouter, Depends, HTTPException, status
from sqlalchemy.ext.asyncio import AsyncSession
from sqlalchemy.future import select
from typing import List
import datetime

from app.core.database import get_async_db
from app.core.models import Device, User
from app.models.requests.auth import DeviceRegister, DeviceStatusUpdate, DeviceResponse
from app.api.auth.jwt import get_current_user, RoleChecker

router = APIRouter(prefix="/devices", tags=["Devices"])

@router.post("/register", response_model=DeviceResponse)
async def register_device(
    device_in: DeviceRegister,
    db: AsyncSession = Depends(get_async_db),
    current_user: User = Depends(get_current_user)  # Require authenticated user to register device
):
    """
    Register a device. Requires a valid JWT token.
    If the device is blocked, registration will reject.
    """
    result = await db.execute(select(Device).filter(Device.id == device_in.device_id))
    device = result.scalars().first()
    
    if device:
        if device.status in ["blocked", "deactivated"]:
            raise HTTPException(
                status_code=status.HTTP_403_FORBIDDEN,
                detail=f"Device registration rejected. Device status is: {device.status}"
            )
        device.last_activity = datetime.datetime.utcnow()
        await db.commit()
        await db.refresh(device)
        return device
        
    db_device = Device(
        id=device_in.device_id,
        name=device_in.name,
        status="active",
        last_activity=datetime.datetime.utcnow(),
        registered_at=datetime.datetime.utcnow()
    )
    db.add(db_device)
    await db.commit()
    await db.refresh(db_device)
    return db_device

@router.get("", response_model=List[DeviceResponse])
async def list_devices(
    db: AsyncSession = Depends(get_async_db),
    current_user: User = Depends(RoleChecker(["Admin", "Supervisor"]))
):
    """
    List all registered devices.
    """
    result = await db.execute(select(Device).order_by(Device.registered_at.desc()))
    return result.scalars().all()

@router.put("/{device_id}/status", response_model=DeviceResponse)
async def update_device_status(
    device_id: str,
    status_in: DeviceStatusUpdate,
    db: AsyncSession = Depends(get_async_db),
    current_user: User = Depends(RoleChecker(["Admin"]))
):
    """
    Update device status (active, blocked, deactivated).
    Only Admins can block or deactivate devices.
    """
    result = await db.execute(select(Device).filter(Device.id == device_id))
    device = result.scalars().first()
    
    if not device:
        raise HTTPException(
            status_code=status.HTTP_404_NOT_FOUND,
            detail="Device not found"
        )
        
    if status_in.status not in ["active", "blocked", "deactivated"]:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail="Invalid status. Must be active, blocked, or deactivated."
        )
        
    device.status = status_in.status
    device.last_activity = datetime.datetime.utcnow()
    await db.commit()
    await db.refresh(device)
    return device
