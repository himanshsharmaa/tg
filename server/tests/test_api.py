import pytest
import numpy as np
from unittest.mock import patch
from app.services.tracking.tracker import Tracker, calculate_iou
from app.services.violations.engine import ViolationEngine
from app.services.ocr.ocr_service import OCRService

def test_iou_calculation():
    box1 = [0.0, 0.0, 1.0, 1.0]
    box2 = [0.0, 0.0, 1.0, 1.0]
    assert calculate_iou(box1, box2) == 1.0

    box3 = [0.0, 0.0, 0.5, 0.5]
    # Intersection is 0.25, union is 1.0
    assert calculate_iou(box1, box3) == 0.25

    box4 = [2.0, 2.0, 3.0, 3.0]
    assert calculate_iou(box1, box4) == 0.0

def test_tracker_updates():
    tracker = Tracker(iou_threshold=0.3)
    
    # Frame 1: Detection of motorcycle
    detections_f1 = [
        {"box": [10, 10, 100, 100], "class_name": "motorcycle", "confidence": 0.9}
    ]
    tracked_f1 = tracker.update(detections_f1)
    assert len(tracked_f1) == 1
    assert tracked_f1[0]["track_id"] == 1

    # Frame 2: Move box slightly, track ID must remain consistent
    detections_f2 = [
        {"box": [12, 12, 98, 98], "class_name": "motorcycle", "confidence": 0.92}
    ]
    tracked_f2 = tracker.update(detections_f2)
    assert len(tracked_f2) == 1
    assert tracked_f2[0]["track_id"] == 1

    # Frame 3: Move box far away, should trigger a new track ID
    detections_f3 = [
        {"box": [200, 200, 300, 300], "class_name": "motorcycle", "confidence": 0.88}
    ]
    tracked_f3 = tracker.update(detections_f3)
    assert len(tracked_f3) == 1
    assert tracked_f3[0]["track_id"] == 2

def test_violation_engine():
    engine = ViolationEngine()
    
    bike_box = [0.2, 0.2, 0.8, 0.8]

    # 2. Test No Helmet
    # Setup motorcycle, one rider, no helmet
    detections_no_helmet = [
        {"class_name": "motorcycle", "box": bike_box, "confidence": 0.95, "track_id": 10},
        {"class_name": "rider", "box": [0.25, 0.25, 0.6, 0.6], "confidence": 0.90, "track_id": 11}
        # No helmet box overlapping rider head
    ]
    violations = engine.evaluate_frame_violations(detections_no_helmet)
    no_helmet_violations = [v for v in violations if v["type"] == "No Helmet"]
    assert len(no_helmet_violations) == 1

    detections_explicit_no_helmet = [
        {"class_name": "motorcycle", "box": bike_box, "confidence": 0.95, "track_id": 10},
        {"class_name": "rider", "box": [0.25, 0.25, 0.6, 0.6], "confidence": 0.90, "track_id": 11},
        {"class_name": "no_helmet", "box": [0.27, 0.32, 0.38, 0.45], "confidence": 0.91, "track_id": 12},
    ]
    violations = engine.evaluate_frame_violations(detections_explicit_no_helmet)
    no_helmet_violations = [v for v in violations if v["type"] == "No Helmet"]
    assert len(no_helmet_violations) == 1

    detections_with_helmet = [
        {"class_name": "motorcycle", "box": bike_box, "confidence": 0.95, "track_id": 20},
        {"class_name": "rider", "box": [0.25, 0.25, 0.6, 0.6], "confidence": 0.90, "track_id": 21},
        {"class_name": "helmet", "box": [0.27, 0.32, 0.38, 0.45], "confidence": 0.92, "track_id": 22},
    ]
    violations = engine.evaluate_frame_violations(detections_with_helmet)
    no_helmet_violations = [v for v in violations if v["type"] == "No Helmet"]
    assert len(no_helmet_violations) == 0


def test_triple_riding_violation():
    engine = ViolationEngine()
    detections = [
        {"class_name": "motorcycle", "box": [0.2, 0.2, 0.8, 0.8], "confidence": 0.96, "track_id": 31},
        {"class_name": "rider", "box": [0.22, 0.22, 0.58, 0.38], "confidence": 0.92, "track_id": 32},
        {"class_name": "rider", "box": [0.24, 0.36, 0.60, 0.56], "confidence": 0.93, "track_id": 33},
        {"class_name": "rider", "box": [0.25, 0.54, 0.61, 0.74], "confidence": 0.91, "track_id": 34},
    ]

    violations = engine.evaluate_frame_violations(detections)
    triple_riding = [v for v in violations if v["type"] == "Triple Riding"]
    assert len(triple_riding) == 1
    assert triple_riding[0]["metadata"]["rider_count"] >= 3

def test_ocr_plate_validation():
    service = OCRService()
    
    # Valid Indian plates
    is_valid, _ = service.validate_indian_plate("MH02AB1234")
    assert is_valid
    
    is_valid, _ = service.validate_indian_plate("DL3CBA1234")
    assert is_valid
    
    is_valid, _ = service.validate_indian_plate("BH12AB3456")
    assert is_valid

    # Invalid structures
    is_valid, _ = service.validate_indian_plate("123ABC45")
    assert not is_valid
    
    is_valid, _ = service.validate_indian_plate("XYZ123")
    assert not is_valid

def test_model_inference_and_mapping():
    from app.services.inference.model_loader import model_loader
    
    detector = model_loader.get_active_model()
    assert detector is not None
    assert detector.is_loaded
    
    dummy_frame = np.zeros((480, 640, 3), dtype=np.uint8)
    res = detector.predict(dummy_frame)
    assert isinstance(res, list)

def test_upload_frame_route():
    from fastapi.testclient import TestClient
    from unittest.mock import patch, MagicMock, AsyncMock
    import base64
    from app.main import app
    from app.core.database import get_async_db
    from app.core.models import Device

    # Clear startup/shutdown event handlers to avoid database connection attempts during tests
    app.router.on_startup = []
    app.router.on_shutdown = []

    mock_db = MagicMock()
    mock_result = MagicMock()
    mock_result.scalars.return_value.first.return_value = Device(id="test-device-123", name="Test Device", status="active")
    mock_db.execute = AsyncMock(return_value=mock_result)

    async def mock_get_async_db():
        yield mock_db

    app.dependency_overrides[get_async_db] = mock_get_async_db

    with patch("app.api.rest.frames.process_offline_frame_task.delay") as mock_delay:
        client = TestClient(app)
        
        headers = {
            "X-Device-ID": "test-device-123",
            "X-Frame-ID": "frame-999",
            "X-Timestamp": "1718712345000",
            "X-GPS-Lat": "12.9716",
            "X-GPS-Lng": "77.5946"
        }
        image_data = b"fake-jpeg-bytes-here"

        response = client.post(
            "/api/v1/frames/upload",
            headers=headers,
            content=image_data
        )

        assert response.status_code == 202
        res_json = response.json()
        assert res_json["frame_id"] == "frame-999"
        assert res_json["status"] == "queued"
        
        mock_delay.assert_called_once()
        called_args = mock_delay.call_args[0]
        assert base64.b64decode(called_args[0]) == image_data
        
        telemetry = called_args[1]
        assert telemetry["device_id"] == "test-device-123"
        assert telemetry["frame_id"] == "frame-999"
        assert telemetry["latitude"] == 12.9716
        assert telemetry["longitude"] == 77.5946
        assert telemetry["offline"] is True
        assert "2024-06-18" in telemetry["timestamp"]

    app.dependency_overrides.clear()


@pytest.mark.asyncio
@patch("app.services.evidence.generator.storage_client")
async def test_spatial_association_multiple_riders_and_plates(mock_storage_client):
    import cv2
    from app.services.evidence.generator import EvidenceGenerator

    mock_storage_client.upload_bytes.side_effect = lambda filename, data, content_type: f"http://fake-minio/{filename}"

    generator = EvidenceGenerator()

    # Create dummy frame bytes
    dummy_img = np.zeros((480, 640, 3), dtype=np.uint8)
    _, dummy_bytes = cv2.imencode(".jpg", dummy_img)
    frame_bytes = dummy_bytes.tobytes()

    # Two motorcycles, two plates
    # Motorcycle 1 at [0.1, 0.1, 0.4, 0.4] -> overlaps with Plate 1
    # Plate 1 at [0.35, 0.15, 0.39, 0.25]
    # Motorcycle 2 at [0.5, 0.5, 0.9, 0.9] -> overlaps with Plate 2
    # Plate 2 at [0.85, 0.55, 0.89, 0.65]
    detections = [
        {"class_name": "motorcycle", "box": [0.1, 0.1, 0.4, 0.4], "confidence": 0.9, "track_id": 1},
        {"class_name": "license_plate", "box": [0.35, 0.15, 0.39, 0.25], "confidence": 0.85},
        {"class_name": "motorcycle", "box": [0.5, 0.5, 0.9, 0.9], "confidence": 0.95, "track_id": 2},
        {"class_name": "license_plate", "box": [0.85, 0.55, 0.89, 0.65], "confidence": 0.8},
    ]

    violations = [
        {"type": "No Helmet", "track_id": 1, "box": [0.1, 0.1, 0.4, 0.4], "confidence": 0.9},
        {"type": "No Helmet", "track_id": 2, "box": [0.5, 0.5, 0.9, 0.9], "confidence": 0.85},
    ]

    telemetry = {
        "device_id": "test-cam-001",
        "timestamp": "2026-06-22T17:41:51Z",
        "latitude": 12.9716,
        "longitude": 77.5946
    }

    evidence = generator.generate_evidence(frame_bytes, detections, violations, telemetry)

    assert len(evidence) == 2

    # Check mapping for first violation (track_id 1)
    ev1 = next(e for e in evidence if e["track_id"] == "1")
    assert ev1["metadata_json"]["plate_box"] == [0.35, 0.15, 0.39, 0.25]

    # Check mapping for second violation (track_id 2)
    ev2 = next(e for e in evidence if e["track_id"] == "2")
    assert ev2["metadata_json"]["plate_box"] == [0.85, 0.55, 0.89, 0.65]


@pytest.mark.asyncio
@patch("app.pipelines.live_pipeline.ocr_service")
@patch("app.pipelines.live_pipeline.evidence_generator")
@patch("app.pipelines.live_pipeline.model_loader")
@patch("app.pipelines.live_pipeline.notification_service")
async def test_live_pipeline_ocr_per_violation(
    mock_notify, mock_model_loader, mock_evidence_gen, mock_ocr_service
):
    from unittest.mock import MagicMock, AsyncMock
    mock_notify.notify_violation = AsyncMock()
    import cv2
    from app.pipelines.live_pipeline import LivePipeline
    from app.core.models import Device, Violation

    # Mock model
    mock_model = MagicMock()
    mock_model.session = MagicMock()
    # We return detections: two motorcycles, two plates
    mock_model.predict.return_value = [
        {"class_name": "motorcycle", "box": [0.1, 0.1, 0.4, 0.4], "confidence": 0.9},
        {"class_name": "license_plate", "box": [0.35, 0.15, 0.39, 0.25], "confidence": 0.85},
        {"class_name": "motorcycle", "box": [0.5, 0.5, 0.9, 0.9], "confidence": 0.95},
        {"class_name": "license_plate", "box": [0.85, 0.55, 0.89, 0.65], "confidence": 0.8},
        {"class_name": "rider", "box": [0.1, 0.1, 0.6, 0.3], "confidence": 0.9},
        {"class_name": "rider", "box": [0.5, 0.5, 1.0, 0.7], "confidence": 0.9},
    ]
    mock_model_loader.get_active_model.return_value = mock_model

    # Mock evidence generator to return evidence records with our plate boxes
    mock_evidence_gen.generate_evidence.return_value = [
        {
            "violation_type": "No Helmet",
            "confidence": 0.9,
            "track_id": "1",
            "original_frame_url": "http://fake/orig.jpg",
            "annotated_frame_url": "http://fake/ann.jpg",
            "vehicle_crop_url": "http://fake/veh1.jpg",
            "plate_crop_url": "http://fake/plate1.jpg",
            "metadata_json": {
                "plate_box": [0.35, 0.15, 0.39, 0.25]
            }
        },
        {
            "violation_type": "No Helmet",
            "confidence": 0.85,
            "track_id": "2",
            "original_frame_url": "http://fake/orig.jpg",
            "annotated_frame_url": "http://fake/ann.jpg",
            "vehicle_crop_url": "http://fake/veh2.jpg",
            "plate_crop_url": "http://fake/plate2.jpg",
            "metadata_json": {
                "plate_box": [0.85, 0.55, 0.89, 0.65]
            }
        }
    ]

    # Mock OCR extraction
    call_count = 0
    def mock_extract(img):
        nonlocal call_count
        call_count += 1
        if call_count in [1, 2]:
            return "MH02AB1234", 0.95
        else:
            return "DL3CBA1234", 0.90

    mock_ocr_service.extract_plate_text.side_effect = mock_extract

    # Mock database session
    mock_db = MagicMock()
    
    mock_device = Device(id="dev-1", name="Test Device")
    
    mock_res_device = MagicMock()
    mock_res_device.scalars.return_value.first.return_value = mock_device

    mock_res_frame = MagicMock()
    mock_res_frame.scalars.return_value.first.return_value = None

    mock_res_track1 = MagicMock()
    mock_res_track1.scalars.return_value.first.return_value = None

    mock_res_viol1 = MagicMock()
    mock_res_viol1.scalars.return_value.first.return_value = None

    mock_res_track2 = MagicMock()
    mock_res_track2.scalars.return_value.first.return_value = None

    mock_res_viol2 = MagicMock()
    mock_res_viol2.scalars.return_value.first.return_value = None

    mock_db.execute = AsyncMock(side_effect=[
        mock_res_viol1,
        mock_res_device,
        mock_res_frame,
        mock_res_track1,
        mock_res_viol2,
        mock_res_device,
        mock_res_frame,
        mock_res_track2,
    ])
    mock_db.add = MagicMock()
    mock_db.flush = AsyncMock()
    mock_db.commit = AsyncMock()

    pipeline = LivePipeline()
    dummy_img = np.zeros((480, 640, 3), dtype=np.uint8)
    _, dummy_bytes = cv2.imencode(".jpg", dummy_img)
    frame_bytes = dummy_bytes.tobytes()

    telemetry = {
        "device_id": "dev-1",
        "frame_id": "frame-100",
        "timestamp": "2026-06-22T17:41:51Z",
        "latitude": 12.9716,
        "longitude": 77.5946,
        "speed": 0.0,
        "heading": 0.0
    }

    await pipeline.process_frame(frame_bytes, telemetry, mock_db)
    
    # Check that OCR service extracted plate numbers
    assert mock_ocr_service.extract_plate_text.call_count >= 2

    # Assert DB additions
    added_violations = [call.args[0] for call in mock_db.add.call_args_list if isinstance(call.args[0], Violation)]
    assert len(added_violations) == 2
    
    plates = {v.plate_number for v in added_violations}
    assert "MH02AB1234" in plates
    assert "DL3CBA1234" in plates
