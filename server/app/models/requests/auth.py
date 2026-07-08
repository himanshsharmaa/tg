from pydantic import BaseModel, EmailStr, Field
from typing import Optional
from datetime import datetime

class UserCreate(BaseModel):
    username: str = Field(..., min_length=3, max_length=50)
    email: EmailStr
    password: str = Field(..., min_length=6)
    role: str = Field(default="Enforcement Officer")

class UserLogin(BaseModel):
    username: Optional[str] = None
    email: Optional[str] = None
    password: str

class Token(BaseModel):
    access_token: str
    token_type: str

class DeviceRegister(BaseModel):
    device_id: str = Field(..., description="Unique hardware identifier")
    name: str = Field(..., description="Device name/model")

class DeviceStatusUpdate(BaseModel):
    status: str = Field(..., description="active, blocked, deactivated")

class DeviceResponse(BaseModel):
    id: str
    name: str
    status: str
    last_activity: datetime
    registered_at: datetime

    class Config:
        from_attributes = True
