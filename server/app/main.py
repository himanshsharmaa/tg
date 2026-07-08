import os
from fastapi import FastAPI, Depends, WebSocket, HTTPException
from fastapi.middleware.cors import CORSMiddleware
from fastapi.responses import RedirectResponse, Response, FileResponse
from fastapi.staticfiles import StaticFiles
from prometheus_client import CONTENT_TYPE_LATEST, generate_latest, Counter, Histogram, Gauge

from app.core.config import settings
from app.core.logger import setup_logging, logger
from app.core.database import Base, async_engine, get_async_db
from app.api.rest.auth import router as auth_router
from app.api.rest.devices import router as device_router
from app.api.rest.frames import router as frames_router
from app.api.rest.admin import router as admin_router
from app.api.websocket.connection_manager import connection_manager

# Setup structured logging
setup_logging()

# In production (DEBUG=False), disable auto-generated API docs to prevent API discovery
_docs_url = "/docs" if settings.DEBUG else None
_redoc_url = "/redoc" if settings.DEBUG else None

# Initialize FastAPI App
app = FastAPI(
    title=settings.APP_NAME,
    description="Backend Server for Civic Logic & Enforcement (UNCLE) Platform",
    version="1.0.0",
    docs_url=_docs_url,
    redoc_url=_redoc_url,
)

# Mount static files at "/admin" to serve index.html, style.css, and app.js
static_dir = os.path.join(os.path.dirname(__file__), "static")
os.makedirs(static_dir, exist_ok=True)
app.mount("/admin", StaticFiles(directory=static_dir, html=True), name="admin")

# Enable CORS for frontend and API integration
# In production, restrict allow_origins to specific domains
ALLOW_ORIGINS = os.environ.get("ALLOW_ORIGINS", "").split(",")
ALLOW_ORIGINS = [o.strip() for o in ALLOW_ORIGINS if o.strip()]
if not ALLOW_ORIGINS:
    # If no origins configured and DEBUG is on, allow localhost only for dev
    ALLOW_ORIGINS = ["http://localhost:3000", "http://127.0.0.1:3000"] if settings.DEBUG else []

app.add_middleware(
    CORSMiddleware,
    allow_origins=ALLOW_ORIGINS,
    allow_credentials=True,
    allow_methods=["GET", "POST", "PUT", "DELETE"],
    allow_headers=["Authorization", "Content-Type", "Accept", "X-Device-ID", "X-Frame-ID", "X-Timestamp", "X-GPS-Lat", "X-GPS-Lng"],
)

# Custom Prometheus Metrics
PROMETHEUS_FRAME_COUNTER = Counter("uncle_frames_processed_total", "Total count of processed video frames", ["device_id", "status"])
PROMETHEUS_VIOLATION_COUNTER = Counter("uncle_violations_detected_total", "Total count of traffic infractions", ["type"])
PROMETHEUS_INFERENCE_LATENCY = Histogram("uncle_inference_latency_seconds", "Inference duration for frame pipeline")
PROMETHEUS_ACTIVE_DEVICES = Gauge("uncle_active_connections_count", "Current active WebSocket connections")

# Register routers
app.include_router(auth_router, prefix="/api/v1")
app.include_router(device_router, prefix="/api/v1")
app.include_router(frames_router, prefix="/api/v1")
app.include_router(admin_router, prefix="/api/v1")

@app.on_event("startup")
async def on_startup():
    logger.info("Starting up UNCLE Backend Server...")
    
    # Auto-initialize database tables in development mode
    try:
        async with async_engine.begin() as conn:
            # Create all tables defined in models
            await conn.run_sync(Base.metadata.create_all)
            logger.info("Database schemas verified/created successfully.")
    except Exception as e:
        logger.error(f"Failed to auto-create database schemas: {e}")

@app.on_event("shutdown")
async def on_shutdown():
    logger.info("Shutting down UNCLE Backend Server...")


@app.get("/", include_in_schema=False)
async def root():
    # Redirect to docs in development; return basic status in production
    if settings.DEBUG:
        return RedirectResponse(url="/docs")
    return {"status": "operational", "service": settings.APP_NAME}

@app.get("/download-apk", include_in_schema=False)
async def download_apk():
    apk_path = "/app/storage/app-production-debug.apk"
    if os.path.exists(apk_path):
        return FileResponse(
            apk_path,
            media_type="application/vnd.android.package-archive",
            filename="uncle-app-production.apk"
        )
    raise HTTPException(status_code=404, detail="APK not found on server storage")

@app.get("/metrics")
def get_metrics():
    """
    Exposes Prometheus system and application metrics.
    """
    # Track current active connections in the gauge
    PROMETHEUS_ACTIVE_DEVICES.set(len(connection_manager.active_connections))
    
    return Response(content=generate_latest(), media_type=CONTENT_TYPE_LATEST)

@app.websocket("/ws/{device_id}")
async def websocket_endpoint(
    websocket: WebSocket,
    device_id: str,
    db=Depends(get_async_db)
):
    """
    WebSocket gateway for Android clients to upload video frames in real-time.
    Requires device verification check.
    """
    # Authenticate and accept connection
    connected = await connection_manager.connect(device_id, websocket, db)
    if not connected:
        return

    # Enter stream processing loop
    try:
        await connection_manager.handle_stream(device_id, websocket, db)
    except Exception as e:
        logger.error(f"WebSocket session crash for device {device_id}: {e}")
    finally:
        connection_manager.disconnect(device_id)

if __name__ == "__main__":
    import uvicorn
    logger.info(f"Running FastAPI on http://{settings.APP_HOST}:{settings.APP_PORT}")
    uvicorn.run(
        "main:app",
        host=settings.APP_HOST,
        port=settings.APP_PORT,
        reload=settings.DEBUG
    )
