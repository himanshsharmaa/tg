import pytest
from fastapi.testclient import TestClient
from unittest.mock import patch, MagicMock, AsyncMock
from app.main import app
from app.core.database import get_async_db
from app.api.auth.jwt import get_current_user
from app.core.models import User, Frame, Violation, Evidence, ModelVersion
import datetime

# Clean startup/shutdown registers to avoid db connection attempts
app.router.on_startup = []
app.router.on_shutdown = []

@pytest.fixture
def mock_admin_user():
    return User(
        id=1,
        username="admin_test",
        email="admin@uncle.gov",
        role="Admin"
    )

@pytest.fixture
def client(mock_admin_user):
    # Override authentication to always return our mock admin user
    async def override_get_current_user():
        return mock_admin_user

    app.dependency_overrides[get_current_user] = override_get_current_user
    yield TestClient(app)
    app.dependency_overrides.clear()

@pytest.mark.asyncio
@patch("app.api.rest.admin.get_async_db")
async def test_get_stats(mock_db_dep, client):
    # Mock database session
    mock_db = MagicMock()
    
    # 1. Device count response mock
    mock_dev_res = MagicMock()
    mock_dev_res.scalar.return_value = 5
    
    # 2. Violation count response mock
    mock_viol_res = MagicMock()
    mock_viol_res.scalar.return_value = 12
    
    # 3. Unvalidated count response mock
    mock_unval_res = MagicMock()
    mock_unval_res.scalar.return_value = 3
    
    # 4. Frame count response mock
    mock_frame_res = MagicMock()
    mock_frame_res.scalar.return_value = 1500
    
    # 5. Group by type mock
    mock_group_res = MagicMock()
    mock_group_res.all.return_value = [("No Helmet", 8), ("Triple Riding", 4)]

    # 6. Recent violations mock query
    mock_recent_res = MagicMock()
    mock_recent_res.all.return_value = [
        (
            Violation(id=1, frame_id=10, track_id=2, violation_type="No Helmet", confidence=0.89, plate_number="MH02AB1234", is_validated=False, created_at=datetime.datetime.utcnow()),
            "device-abc",
            datetime.datetime.utcnow()
        )
    ]

    # Configure mock db executing responses in chronological order
    mock_db.execute = AsyncMock(side_effect=[
        mock_dev_res,
        mock_viol_res,
        mock_unval_res,
        mock_frame_res,
        mock_group_res,
        mock_recent_res
    ])

    async def override_db():
        yield mock_db
    app.dependency_overrides[get_async_db] = override_db

    response = client.get("/api/v1/admin/stats")
    assert response.status_code == 200
    
    data = response.json()
    assert data["active_devices"] == 5
    assert data["total_violations"] == 12
    assert data["unvalidated_violations"] == 3
    assert data["processed_frames"] == 1500
    assert data["violations_by_type"] == {"No Helmet": 8, "Triple Riding": 4}
    assert len(data["recent_violations"]) == 1
    assert data["recent_violations"][0]["device_id"] == "device-abc"

@pytest.mark.asyncio
@patch("app.api.rest.admin.get_async_db")
async def test_list_violations(mock_db_dep, client):
    mock_db = MagicMock()
    
    mock_res = MagicMock()
    mock_res.all.return_value = [
        (
            Violation(id=42, frame_id=100, track_id=5, violation_type="Wrong Lane", confidence=0.92, plate_number="DL3CBA1111", is_validated=False, created_at=datetime.datetime.utcnow()),
            "device-xyz",
            datetime.datetime.utcnow(),
            12.9716,
            77.5946,
            None,
            None,
            None
        )
    ]
    mock_db.execute = AsyncMock(return_value=mock_res)

    async def override_db():
        yield mock_db
    app.dependency_overrides[get_async_db] = override_db

    response = client.get("/api/v1/admin/violations?violation_type=Wrong+Lane&is_validated=false")
    assert response.status_code == 200
    
    data = response.json()
    assert len(data) == 1
    assert data[0]["id"] == 42
    assert data[0]["device_id"] == "device-xyz"
    assert data[0]["latitude"] == 12.9716

@pytest.mark.asyncio
@patch("app.api.rest.admin.get_async_db")
async def test_get_violation_details(mock_db_dep, client):
    mock_db = MagicMock()
    
    mock_res = MagicMock()
    
    # Setup row response: Violation, Frame, Evidence
    viol = Violation(id=5, frame_id=20, track_id=1, violation_type="No Helmet", confidence=0.95, plate_number="KA01EF1234", is_validated=False)
    frame = Frame(id=20, device_id="dev-1", timestamp=datetime.datetime.utcnow(), latitude=13.0, longitude=78.0, speed=45.0, heading=90.0)
    evidence = Evidence(
        id=1,
        violation_id=5,
        original_frame_url="http://minio:9000/uncle/violations/5/original.jpg",
        annotated_frame_url="http://minio:9000/uncle/violations/5/annotated.jpg",
        vehicle_crop_url="http://minio:9000/uncle/violations/5/vehicle.jpg",
        plate_crop_url="http://minio:9000/uncle/violations/5/plate.jpg",
        metadata_json="{}"
    )
    
    mock_res.first.return_value = (viol, frame, evidence)
    mock_db.execute = AsyncMock(return_value=mock_res)

    async def override_db():
        yield mock_db
    app.dependency_overrides[get_async_db] = override_db

    response = client.get("/api/v1/admin/violations/5")
    assert response.status_code == 200
    
    data = response.json()
    assert data["id"] == 5
    assert data["evidence"]["vehicle_crop_url"] == "http://minio:9000/uncle/violations/5/vehicle.jpg"
    assert data["speed"] == 45.0

@pytest.mark.asyncio
@patch("app.api.rest.admin.get_async_db")
async def test_toggle_validation(mock_db_dep, client):
    mock_db = MagicMock()
    
    viol = Violation(id=10, is_validated=False)
    
    mock_res = MagicMock()
    mock_res.scalars.return_value.first.return_value = viol
    mock_db.execute = AsyncMock(return_value=mock_res)
    mock_db.commit = AsyncMock()
    mock_db.refresh = AsyncMock()

    async def override_db():
        yield mock_db
    app.dependency_overrides[get_async_db] = override_db

    response = client.post("/api/v1/admin/violations/10/validate?is_validated=true")
    assert response.status_code == 200
    
    data = response.json()
    assert data["is_validated"] is True
    assert data["status"] == "updated"
    mock_db.commit.assert_called_once()

@pytest.mark.asyncio
@patch("app.api.rest.admin.get_async_db")
async def test_list_users(mock_db_dep, client):
    mock_db = MagicMock()
    
    mock_res = MagicMock()
    mock_res.scalars.return_value.all.return_value = [
        User(id=1, username="admin", email="admin@uncle.gov", role="Admin", created_at=datetime.datetime.utcnow()),
        User(id=2, username="officer_john", email="john@uncle.gov", role="Enforcement Officer", created_at=datetime.datetime.utcnow())
    ]
    mock_db.execute = AsyncMock(return_value=mock_res)

    async def override_db():
        yield mock_db
    app.dependency_overrides[get_async_db] = override_db

    response = client.get("/api/v1/admin/users")
    assert response.status_code == 200
    
    data = response.json()
    assert len(data) == 2
    assert data[1]["username"] == "officer_john"

@pytest.mark.asyncio
@patch("app.api.rest.admin.get_async_db")
async def test_list_models(mock_db_dep, client):
    mock_db = MagicMock()
    
    mock_res = MagicMock()
    mock_res.scalars.return_value.all.return_value = [
        ModelVersion(id=1, model_name="vehicle_detector", version="v1.0.0", status="active", loaded_at=datetime.datetime.utcnow())
    ]
    mock_db.execute = AsyncMock(return_value=mock_res)

    async def override_db():
        yield mock_db
    app.dependency_overrides[get_async_db] = override_db

    response = client.get("/api/v1/admin/models")
    assert response.status_code == 200
    
    data = response.json()
    assert len(data) == 1
    assert data[0]["model_name"] == "vehicle_detector"

@pytest.mark.asyncio
@patch("app.api.rest.admin.storage_client")
async def test_proxy_evidence_file(mock_storage_client, client):
    # Mock MinIO Storage client
    mock_storage_client.get_object_bytes.return_value = b"fake-binary-image-data-here"
    
    response = client.get("/api/v1/admin/evidence/violations/12/annotated.jpg")
    assert response.status_code == 200
    assert response.content == b"fake-binary-image-data-here"
    assert response.headers["content-type"] == "image/jpeg"
    mock_storage_client.get_object_bytes.assert_called_once_with("violations/12/annotated.jpg")

@pytest.mark.asyncio
@patch("app.api.rest.admin.get_async_db")
@patch("app.api.rest.admin.storage_client")
async def test_export_violations_zip(mock_storage_client, mock_db_dep, client):
    mock_db = MagicMock()
    mock_res = MagicMock()
    
    viol = Violation(
        id=42, 
        frame_id=100, 
        track_id=5, 
        violation_type="Wrong Lane", 
        confidence=0.92, 
        plate_number="DL3CBA1111", 
        is_validated=False, 
        created_at=datetime.datetime.utcnow()
    )
    
    row = (
        viol,
        "device-xyz",
        datetime.datetime.utcnow(),
        12.9716,
        77.5946,
        "http://minio/original.jpg",
        "http://minio/vehicle.jpg",
        "http://minio/plate.jpg"
    )
    mock_res.all.return_value = [row]
    mock_db.execute = AsyncMock(return_value=mock_res)

    async def override_db():
        yield mock_db
    app.dependency_overrides[get_async_db] = override_db

    mock_storage_client.get_object_bytes.return_value = b"image-bytes"

    response = client.get("/api/v1/admin/violations/export")
    assert response.status_code == 200
    assert response.headers["content-type"] == "application/zip"

    # Test query params
    response2 = client.get("/api/v1/admin/violations/export?is_validated=true")
    assert response2.status_code == 200

    response3 = client.get("/api/v1/admin/violations/export?is_validated=false")
    assert response3.status_code == 200

    response4 = client.get("/api/v1/admin/violations/export?violation_type=Wrong%20Lane")
    assert response4.status_code == 200

    # Test trailing empty values
    response5 = client.get("/api/v1/admin/violations/export?is_validated=")
    print("Response 5 status:", response5.status_code)
    print("Response 5 body:", response5.text)

    response6 = client.get("/api/v1/admin/violations/export?violation_type=&is_validated=")
    print("Response 6 status:", response6.status_code)
    print("Response 6 body:", response6.text)
