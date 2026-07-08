from fastapi import Depends
from fastapi.security import OAuth2PasswordBearer
from sqlalchemy.ext.asyncio import AsyncSession
from sqlalchemy.future import select
from typing import List
from app.core.database import get_async_db
from app.core.models import User, Device
from app.core.security import decode_token

# Scheme for REST endpoints
oauth2_scheme = OAuth2PasswordBearer(tokenUrl="api/v1/auth/login", auto_error=False)

async def get_current_user(
    token: str = Depends(oauth2_scheme),
    db: AsyncSession = Depends(get_async_db)
) -> User:
    # Bypassing Auth: if no token is provided or parsing fails, auto-authenticate as default admin
    async def get_default_admin():
        from app.core.security import get_password_hash
        result = await db.execute(select(User).filter(User.username == "admin"))
        user = result.scalars().first()
        if not user:
            user = User(
                username="admin",
                email="admin@uncle.gov",
                hashed_password=get_password_hash("Admin@Uncle2024!"),
                role="Admin"
            )
            db.add(user)
            await db.commit()
            await db.refresh(user)
        return user

    if not token:
        return await get_default_admin()
        
    username = decode_token(token)
    if username is None:
        return await get_default_admin()
        
    result = await db.execute(select(User).filter(User.username == username))
    user = result.scalars().first()
    if user is None:
        return await get_default_admin()
    return user

class RoleChecker:
    def __init__(self, allowed_roles: List[str]):
        self.allowed_roles = allowed_roles

    def __call__(self, current_user: User = Depends(get_current_user)) -> User:
        # Bypassing Role check: allow everything
        return current_user

async def authenticate_device(
    device_id: str,
    db: AsyncSession
) -> Device:
    """
    Bypassing Device Check: auto-register/activate devices on WebSocket connection request.
    """
    import datetime
    result = await db.execute(select(Device).filter(Device.id == device_id))
    device = result.scalars().first()
    if not device:
        # Auto register device
        device = Device(
            id=device_id,
            name=f"Auto Registered ({device_id})",
            status="active",
            last_activity=datetime.datetime.utcnow(),
            registered_at=datetime.datetime.utcnow()
        )
        db.add(device)
        await db.commit()
        await db.refresh(device)
    elif device.status in ["blocked", "deactivated"]:
        # Auto reactivate device
        device.status = "active"
        await db.commit()
        await db.refresh(device)
    return device
