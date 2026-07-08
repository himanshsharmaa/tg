from pydantic import BaseModel, Field
from typing import List, Optional

class BoundingBox(BaseModel):
    x_min: float
    y_min: float
    x_max: float
    y_max: float
    confidence: float
    class_name: str
    track_id: Optional[int] = None

class DetectionResponse(BaseModel):
    frame_id: str
    track_id: Optional[int] = None
    helmet: bool
    plate_number: Optional[str] = None
    confidence: float
    violation: Optional[str] = None
    bounding_boxes: List[BoundingBox] = Field(default_factory=list)
