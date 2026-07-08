# UNCLE Platform: Complete Technical & Architectural Documentation

Welcome to the comprehensive documentation for the **UNCLE Platform (Universal Network for Civic Logic & Enforcement)**. This document covers the architecture, components, design decisions, data models, and operational workflows of the entire project.

---

## 1. System Architecture Overview

The UNCLE Platform is a real-time, AI-powered traffic enforcement system designed to detect and log traffic violations (such as riding without a helmet or speeding) using mobile-mounted cameras. It consists of a high-performance **Kotlin Android Client**, a **SwiftUI iOS Client**, and a scalable, containerized **Python AI Backend Server**.

### System Flow & Architecture Diagram

```mermaid
graph TD
    %% Client Side (Android)
    subgraph Android_Client [Android Client App]
        A[CameraX Capture] --> B{Network Status}
        B -- Online --> C[WebSocket Stream Ingestion]
        B -- Offline --> D[SQLite Local Cache]
        D --> E[Sync Queue]
        E -->|Connection Restored| C
    end

    %% Client Side (iOS)
    subgraph iOS_Client [iOS Client App]
        A_iOS[AVFoundation Capture] --> B_iOS{Network Status}
        B_iOS -- Online --> C_iOS[WebSocket Stream Ingestion]
        B_iOS -- Offline --> D_iOS[SwiftData Local Cache]
        D_iOS --> E_iOS[Sync Queue]
        E_iOS -->|Connection Restored| C_iOS
    end

    %% Gateway & Broker
    subgraph Gateway_Broker [API Gateway & Messaging]
        C --> F[FastAPI WebSockets /api/v1/ws]
        C_iOS --> F
        F --> G{Offline Flag?}
        G -- No (Live) --> H[Live Pipeline]
        G -- Yes (Offline) --> I[Celery Task Queue]
    end

    %% Storage & Worker
    subgraph Worker_Services [Celery Workers & OCR]
        I --> J[Celery Worker]
        J --> H
    end

    %% AI Pipeline
    subgraph AI_Pipeline [AI Inference & Processing]
        H --> K[ONNX Runtime Predictor]
        K --> L[Multi-Object Tracker]
        L --> M[Violation Engine]
        M -->|Violation Triggered| N[EasyOCR Plate Service]
        M -->|Violation Triggered| O[Evidence Generator]
    end

    %% Persistence & Storage
    subgraph Data_Storage [Storage & Databases]
        O --> P[(MinIO S3 Object Storage)]
        O --> Q[(PostgreSQL Database)]
    end

    %% Monitoring
    subgraph Monitoring [Monitoring & Analytics]
        F -->|Prometheus Metrics| R[(Prometheus Exporter)]
        R --> S[Grafana Dashboard]
    end

    classDef client fill:#e1f5fe,stroke:#01579b,stroke-width:2px;
    classDef gateway fill:#e8f5e9,stroke:#1b5e20,stroke-width:2px;
    classDef ai fill:#fff3e0,stroke:#e65100,stroke-width:2px;
    classDef db fill:#f3e5f5,stroke:#4a148c,stroke-width:2px;
    classDef monitor fill:#ffebee,stroke:#b71c1c,stroke-width:2px;

    class Android_Client,A,B,C,D,E client;
    class iOS_Client,A_iOS,B_iOS,C_iOS,D_iOS,E_iOS client;
    class Gateway_Broker,F,G,I,J,Worker_Services gateway;
    class AI_Pipeline,H,K,L,M,N,O ai;
    class Data_Storage,P,Q db;
    class Monitoring,R,S monitor;
```

---

## 2. Component Analysis

### 2.1 Android Client App (`/app`)
* **Technology**: Kotlin, Jetpack Compose, CameraX, Room SQLite Database.
* **Role**:
  * Captures real-time camera frames and logs current GPS coordinates, heading, and speed telemetry.
  * Packets metadata and frames into a custom binary layout (metadata size + JSON + JPEG bytes).
  * Implements **Offline Caching**: If network connection drops, frames are written to a local Room SQLite database. Upon reconnection, a background thread syncs the buffered frames as a batch.
* **Why Kotlin & Room?**
  * Kotlin Coroutines ensure non-blocking UI rendering while capturing high-frame-rate video.
  * Room SQLite provides safe, robust database interactions to cache frames during periods without cellular connectivity.

### 2.2 iOS Client App (`/ios`)
* **Technology**: Swift 5.10, SwiftUI, SwiftData, CoreLocation, AVFoundation.
* **Role**:
  * Captures real-time camera frames and logs GPS coordinates and speed telemetry using CoreLocation.
  * Packets metadata and frames into binary format for WebSocket streaming.
  * Implements **Offline Caching**: Automatically saves frames to SwiftData local database if network drops. Upon reconnection, syncs buffered frames via the APIService REST client.
* **Why Swift, SwiftUI & SwiftData?**
  * SwiftUI offers a modern, high-performance declarative UI framework.
  * SwiftData integrates seamlessly with the Swift concurrency model to cache frames efficiently and safely.
  * AVFoundation provides low-level control over the camera hardware for optimal frame capture.

### 2.3 FastAPI Web Server (`/server/app/main.py`)
* **Technology**: FastAPI, Uvicorn, Websockets, Pydantic.
* **Role**:
  * Serves as the API gateway for devices to register and login using JWT Authentication.
  * Maintains high-concurrency WebSocket channels via the `ConnectionManager` to ingest real-time binary streams.
  * Routes live frames directly to the `LivePipeline`, and offloads offline-synced frames to Celery workers.
* **Why FastAPI?**
  * Async/Await design handles thousands of concurrent WebSocket connections on minimal overhead.
  * Built-in request validation (Pydantic) and automatic OpenAPI (Swagger) generation accelerate frontend-backend integration.

### 2.3 AI Inference Engine (`/server/app/services/inference`)
* **Technology**: ONNX Runtime, OpenCV, NumPy.
* **Role**:
  * Loads the compiled target detection model (`final_model.onnx`).
  * Runs inference on the decoded frames to detect categories (`rider`, `motorcycle`, `license_plate`, `helmet`, `no_helmet`, etc.).
* **Why ONNX Runtime?**
  * ONNX (Open Neural Network Exchange) acts as a universal intermediate representation. It permits training models in PyTorch or TensorFlow, and executing them with hardware-level optimizations (CUDA on GPU, OpenVINO on CPU) without framework overhead.

### 2.4 Multi-Object Tracker (`/server/app/services/tracking/tracker.py`)
* **Technology**: IoU (Intersection over Union) matching, Greedy box assignment.
* **Role**:
  * Tracks individual riders and vehicles across consecutive frames by evaluating bounding box overlap.
  * Associates a persistent `track_id` with each unique rider/vehicle, maintaining history even during temporary frame dropouts (using a frame tolerance index of up to 10 lost frames).

### 2.5 Violation Engine (`/server/app/services/violations`)
* **Technology**: Rule-based evaluator logic.
* **Role**:
  * Inspects tracked objects against configurable rules (defined in `violation_rules.json`).
  * `NoHelmetEvaluator` checks if a `rider` box overlaps with a `no_helmet` box (or lacks any `helmet` box in the upper head region) and triggers a violation.
  * `SpeedingEvaluator` flags vehicles exceeding regional speed limits.

### 2.6 OCR Service (`/server/app/services/ocr/ocr_service.py`)
* **Technology**: EasyOCR.
* **Role**:
  * When a violation is triggered, this service crops the license plate bounding box and extracts the alphanumeric plate text to identify the offender.

### 2.7 Evidence Generator & Storage (`/server/app/services/evidence`)
* **Technology**: OpenCV, MinIO client SDK, S3 bucket storage.
* **Role**:
  * Generates an annotated output frame (drawing colorful bounding boxes, tracking labels, and a red violation header banner).
  * Creates crops of the vehicle and the license plate.
  * Uploads all assets to MinIO object storage and generates URLs to record in the database.
* **Why MinIO?**
  * High-performance, self-hosted, S3-compatible object storage. It handles high-write volumes of raw images with easy migration path to AWS S3 if required.

### 2.8 Celery Worker Queue (`/server/app/workers`)
* **Technology**: Celery, Redis (broker & cache).
* **Role**:
  * Processes offline-synced frames in the background to ensure real-time stream ingestion is never blocked by database bottlenecks or heavy OCR pipelines.
* **Why Celery & Redis?**
  * Offloading time-consuming OCR operations and file uploads to Celery background workers keeps the main FastAPI WebSocket loop responsive.

### 2.9 Relational DB (`/server/app/core/database.py`)
* **Technology**: PostgreSQL, SQLAlchemy (Async engine).
* **Role**:
  * Stores relational entities: device records, frames metadata, tracks, violations, and evidence links.

### 2.10 Monitoring Stack (`/server/monitoring`)
* **Technology**: Prometheus, Grafana.
* **Role**:
  * Prometheus scrapes metrics (inference duration, active connections, violations count) exposed on FastAPI `/metrics`.
  * Grafana visualizes this data in dashboards.

---

## 3. Database Schema Design

The relational database is orchestrated using **PostgreSQL** with the following table relationships:

```mermaid
erDiagram
    DEVICES ||--o{ FRAMES : "transmits"
    DEVICES ||--o{ TRACKS : "registers"
    FRAMES ||--o{ VIOLATIONS : "triggers"
    TRACKS ||--o{ VIOLATIONS : "associates"
    VIOLATIONS ||--|| EVIDENCE : "produces"

    DEVICES {
        string id PK
        string name
        string status
        datetime last_activity
        datetime registered_at
    }

    FRAMES {
        string id PK
        string device_id FK
        datetime timestamp
        float latitude
        float longitude
        float speed
        float heading
        string image_url
    }

    TRACKS {
        string id PK
        string device_id FK
        datetime start_time
        datetime end_time
    }

    VIOLATIONS {
        int id PK
        string frame_id FK
        string track_id FK
        string violation_type
        float confidence
        string plate_number
        boolean is_validated
        datetime created_at
    }

    EVIDENCE {
        int id PK
        int violation_id FK
        string original_frame_url
        string annotated_frame_url
        string vehicle_crop_url
        string plate_crop_url
        json metadata_json
        datetime created_at
    }
```

---

## 4. Key Configurations & Setup

### Environment Variables (`.env`)
Environment variables configure database hosts, credentials, and API parameters:
* `APP_PORT=8000` (Port for FastAPI service)
* `POSTGRES_HOST=db` (Postgres service hostname inside Docker)
* `REDIS_HOST=redis` (Redis message broker hostname)
* `MINIO_ENDPOINT=minio:9000` (MinIO S3 interface endpoint)
* `VIOLATION_RULES_PATH=storage/violation_rules.json` (JSON rules configuration)

### How to Build & Run
To launch the entire platform (Web, Celery Workers, Postgres, Redis, MinIO, Prometheus, Grafana) with automated healthchecks, navigate to the project directory and run:
```bash
docker-compose up --build
```
The services will be accessible at:
* **API & WebSockets**: `http://localhost:8000`
* **API Documentation**: `http://localhost:8000/docs`
* **MinIO Object Console**: `http://localhost:9001`
* **Grafana Dashboards**: `http://localhost:3000` (Default credentials: `admin` / `admin`)
* **Prometheus Engine**: `http://localhost:9090`

---

## 5. Diagnostic Case Study: "Same Rider in Multiple Evidence"

### 5.1 The Issue
A critical bug was flagged: the system was logging the same physical rider/vehicle in **multiple separate evidence records**, creating duplicate entries in the database for a single continuous crossing.

### 5.2 Root Cause Analysis
Upon inspection of `live_pipeline.py`, the server processed frames sequentially:
1. The **Multi-Object Tracker** correctly matched the rider across frames, preserving the same `track_id` (e.g., `device_1_track_12`).
2. However, the database transaction block **unconditionally inserted** a new `Violation` and `Evidence` record for every frame in which a violation was active (e.g., if a rider rode without a helmet for 10 frames, 10 duplicate violations were logged, despite having the same `track_id`).
3. Furthermore, strict class matching in `tracker.py` (`track.class_name == det["class_name"]`) meant that if the model's classification fluctuated slightly between "rider" and "motorcycle" on adjacent frames, a new `track_id` was prematurely spawned.

### 5.3 Resolution Architecture
To fix these issues:
1. **Deduplication Check**: In the database upsert phase, a select query is executed on the `violations` table using `track_id` and `violation_type`. If a violation of that type is already registered for the active track, the pipeline updates the track's `end_time` but skips inserting duplicate violation/evidence records.
2. **Tracker Class Compatibility**: The matching logic is refined to allow matching between compatible classes (like "rider" and "motorcycle" or "bicycle" if they share a high IoU), mitigating class fluctuation issues.

---

## 6. Project Feature Breakdown & Operational Workflows

This section outlines the current active features of the UNCLE platform, categorized by client-side (Android & iOS) and server-side (FastAPI/Docker) subsystems, and how they function.

### 6.1 Kotlin Android Client Features

* **Real-time CameraX Capture (30 FPS Target)**: Orchestrates hardware camera access via Android Jetpack CameraX using [CameraManager.kt](file:///C:/Users/rajay/ASTR%20AI/TafficGaurd/app/src/main/java/com/astr/uncle/core/camera/CameraManager.kt). Captures frames and feeds them to the image analysis loop.
* **Frame Downsampling Engine (5 FPS Target)**: Reduces transmission rate via [FrameSampler.kt](file:///C:/Users/rajay/ASTR%20AI/TafficGaurd/app/src/main/java/com/astr/uncle/core/camera/FrameSampler.kt) to prevent local CPU choking and network interface bottlenecks.
* **Telemetry & GPS Logger**: Logs real-time location data (coordinates, speed, heading) and embeds them directly into the frame payload metadata.
* **Offline Resilient Circular Buffer**:
  * Serializes JPEG frames to local device storage using [FrameFileStore.kt](file:///C:/Users/rajay/ASTR%20AI/TafficGaurd/app/src/main/java/com/astr/uncle/core/storage/FrameFileStore.kt).
  * Writes metadata (timestamp, GPS coordinates, file paths) to an encrypted Room database using SQLCipher.
  * Enforces a **200 MB disk space limit** via [StorageMonitor.kt](file:///C:/Users/rajay/ASTR%20AI/TafficGaurd/app/src/main/java/com/astr/uncle/core/storage/StorageMonitor.kt), pruning the oldest records when storage usage crosses ~180 MB to protect device memory.
* **Autoresuming Background Sync Engine**: Employs Android WorkManager's [SyncWorker.kt](file:///C:/Users/rajay/ASTR%20AI/TafficGaurd/app/src/main/java/com/astr/uncle/core/worker/SyncWorker.kt) to sync buffered offline frames to the server's REST ingestion endpoint once network connectivity (cellular/Wi-Fi) is restored.
* **Local Match Reuse & Sync Deduplication**: Implemented in [EvidenceRepositoryImpl.kt](file:///C:/Users/rajay/ASTR%20AI/TafficGaurd/app/src/main/java/com/astr/uncle/data/repository/EvidenceRepositoryImpl.kt). Uses [EvidenceDao.kt](file:///C:/Users/rajay/ASTR%20AI/TafficGaurd/app/src/main/java/com/astr/uncle/core/database/EvidenceDao.kt) to query existing local unsynced records by frame ID. Reuses local image paths to prevent redundant asset downloads and deletes the local DB record to avoid duplications.
* **On-Device Bounding Box Image Cropping (ZIP Export)**: Added in [EvidenceScreens.kt](file:///C:/Users/rajay/ASTR%20AI/TafficGaurd/app/src/main/java/com/astr/uncle/features/evidence/EvidenceScreens.kt). Calculates bounding box crop offsets and crops rider/plate images dynamically from local storage on-device prior to compression into the ZIP file.
* **JWT Authentication**: Secured session storage implemented via encrypted Android DataStore preference keys.

### 6.2 iOS SwiftUI Client Features

* **AVFoundation Camera Capture**: High-frame-rate capture featuring GPU-accelerated frame down-sampling to optimize bandwidth.
* **Telemetry & CoreLocation Aggregator**: Continuous location tracking to capture latitude, longitude, and speed telemetry in background modes.
* **Dual Ingestion Channels**:
  * **WebSocket (Online)**: Streams frame packets (JSON metadata length + JSON text + raw JPEG bytes) to the server gateway for immediate processing.
  * **REST (Offline)**: Automatically buffers captured frames in SwiftData when connection drops, pushing batches using [APIService.swift](file:///C:/Users/rajay/ASTR%20AI/TafficGaurd/ios/TrafficGuard/Core/Network/APIService.swift) upon reconnection.
* **Local Server Syncing & Bandwidth Optimization**: Triggered on view appearance in [EvidenceListView.swift](file:///C:/Users/rajay/ASTR%20AI/TafficGaurd/ios/TrafficGuard/UI/Views/EvidenceListView.swift). Downloads violations from the server, dedupes against local unsynced entries, and maps file paths locally to prevent redownloading high-res assets.
* **Keychain Secure Enclave Storage**: Encrypts and stores JWT credentials in the Apple Secure Enclave using Keychain Services.

### 6.3 Python AI Backend Server Features (Dockerized)

* **Concurreny-first WebSocket Gateway**: Ingests high-frequency frame streams from multiple registered client devices using FastAPI asynchronous WebSockets in [connection_manager.py](file:///C:/Users/rajay/ASTR%20AI/TafficGaurd/server/app/api/websocket/connection_manager.py).
* **AI Inference Pipeline**:
  * Executes object detection models on **ONNX Runtime** (optimized with concurrent thread allocation).
  * Runs a **Dual-Model Inference Strategy** to detect motorcycles, riders, helmet violations, and license plates concurrently.
* **Multi-Object Tracker**: Tracks riders/vehicles across consecutive frames by computing Intersection-over-Union (IoU) matrices. Employs a lost-frame tolerance (10 frames) to maintain track ID stability during minor prediction fluctuations or tracking gaps.
* **Violation Evaluator Engine**: Evaluates bounding box overlaps against a configurable rules schema in [violation_rules.json](file:///C:/Users/rajay/ASTR%20AI/TafficGaurd/server/storage/violation_rules.json) to flag speeding or riding without a helmet.
* **Evidence Generator & OCR**:
  * Extracts alphanumeric registration plates using an OCR helper pipeline.
  * Saves high-res annotated violation frames, vehicle crops, and plate crops.
  * Uploads binary files to **MinIO Object Storage** and creates persistent SQL records in the PostgreSQL database.
* **Automated Violation Export ZIP Endpoint**: Added to [admin.py](file:///C:/Users/rajay/ASTR%20AI/TafficGaurd/server/app/api/rest/admin.py). Generates a ZIP archive containing a metadata CSV and subdirectories containing image crops retrieved from MinIO storage. Filterable by type and validation status.
* **Relational Database Schema (PostgreSQL)**: Fully normalized models representing devices, frames, tracks, violations, and evidence links.
* **System Monitoring Stack**: Emits operational statistics (active connection count, processed frame rates, violation triggers) to Prometheus, visualized on a pre-configured Grafana dashboard.

---

## 7. Current Gaps, Issues & Needed Fixes

Below are the items that must be resolved to bring the project to a 100% production-ready status:

### 7.1 Client-Side (Android) Fixes Required

1. **Unbounded Map Growth (`WebSocketManager`)**: In [WebSocketManager.kt](file:///C:/Users/rajay/ASTR%20AI/TafficGaurd/app/src/main/java/com/astr/uncle/core/websocket/WebSocketManager.kt), the `frameSendTimes` map keeps growing without eviction, leading to a slow memory leak during extended streaming sessions.
2. **Camera Executor Thread Leak**: In [CameraManager.kt](file:///C:/Users/rajay/ASTR%20AI/TafficGaurd/app/src/main/java/com/astr/uncle/core/camera/CameraManager.kt), the camera executor thread is not explicitly shut down when Compose views/Activities are destroyed, risking background thread buildup.
3. **Missing Live Bounding Box Canvas Overlay**: The live screen currently displays detection data as a text overlay. An interactive canvas overlay drawing actual bounding boxes around riders, vehicles, and license plates is missing.
4. **HTTP Cleartext Restriction Warning**: When connecting to non-secure `http` servers, Android blocklists cleartext traffic by default. Staging builds require explicit network security configurations or SSL keys (`https` / `wss`) to work in production.

### 7.2 Server-Side (FastAPI/Docker) Fixes Required

1. **Deprecated Event Loop Calls**: In [live_tasks.py](file:///C:/Users/rajay/ASTR%20AI/TafficGaurd/server/app/workers/tasks/live_tasks.py) and [offline_tasks.py](file:///C:/Users/rajay/ASTR%20AI/TafficGaurd/server/app/workers/tasks/offline_tasks.py), the code invokes deprecated `asyncio.get_event_loop()` instead of `asyncio.get_running_loop()`.
2. **Celery Event Loop Instability**: Celery tasks use `nest_asyncio` to patch the event loop for async operations, which is fragile under load. The pipeline logic should be restructured to use native, synchronous task runs or clean async orchestration.
3. **Prometheus Security Exposure**: The `/metrics` endpoint is publicly exposed on [main.py](file:///C:/Users/rajay/ASTR%20AI/TafficGaurd/server/app/main.py) without basic auth or IP-filtering restrictions.
4. **WebSocket Connection Collection Modification**: The `ConnectionManager` modifies the `active_connections` dict during loop iteration inside the `broadcast()` method, which can raise `RuntimeError: dictionary changed size during iteration`.

---

## 8. Future Roadmap & Enhancements

Key features recommended for subsequent iterations to elevate system capability:

1. **On-Device Edge AI Inference**: Implement ONNX Mobile or TensorFlow Lite runtimes directly inside the Android client app. Exclusively upload violation clips instead of continuous frame streams, dramatically reducing bandwidth costs.
2. **Rate Limiting & IP Throttle**: Implement FastAPI middlewares (like `slowapi` or Redis-based rate limiters) to protect the backend WebSocket and API endpoints from Denial-of-Service (DoS) vectors.
3. **JWT Refresh Token Mechanism**: Introduce short-lived JWT Access Tokens combined with secure HTTP-only Refresh Tokens to prevent session hijacking.
4. **Webhook Notification Alerts**: Connect the mock notifier service to real-time notification endpoints such as Firebase Cloud Messaging (FCM) to immediately alert patrolling officers of flagged violations.
5. **Auto-scaling WebSocket Nodes**: Configure horizontal scaling for the WebSocket gateway using Kubernetes (K8s) ingress along with a Redis pub/sub backplane to share connection events across multiple web containers.

---

## 9. UNCLE Platform A-to-Z Mind Map (Complete Knowledge Tree)

The following hierarchical diagram maps out the complete structure, technologies, configurations, operational pipelines, database tables, and future goals of the UNCLE project.

```mermaid
graph TD
    root["UNCLE PLATFORM - A-to-Z MIND MAP"]
    
    %% BRANCH 1: Android Client
    root --> client["1. Kotlin Android Client (/app)"]
    client --> c_tech["Technologies"]
    c_tech --> c_tech_1["Jetpack Compose UI & Screen Views"]
    c_tech --> c_tech_2["CameraX Target 30 FPS Preview"]
    c_tech --> c_tech_3["Room SQLite with SQLCipher Encryption"]
    c_tech --> c_tech_4["Hilt DI & Retrofit HTTP Client"]
    c_tech --> c_tech_5["Encrypted Android DataStore Preferences"]
    
    client --> c_sub["Core Subsystems"]
    c_sub --> c_sub_1["FrameSampler downsamples to 5 FPS"]
    c_sub --> c_sub_2["GpsManager logs speed and coordinates"]
    c_sub --> c_sub_3["FrameFileStore buffers JPEGs to local disk"]
    c_sub --> c_sub_4["StorageMonitor circular auto-prunes at 180MB"]
    c_sub --> c_sub_5["SyncWorker handles WorkManager upload queues"]
    c_sub --> c_sub_6["WebSocketManager maintains binary sockets"]

    %% BRANCH 1.5: iOS Client
    root --> ios_client["1.5 SwiftUI iOS Client (/ios)"]
    ios_client --> i_tech["Technologies"]
    i_tech --> i_tech_1["SwiftUI Declarative UI"]
    i_tech --> i_tech_2["AVFoundation Camera Frame Capture"]
    i_tech --> i_tech_3["SwiftData Local Storage"]
    i_tech --> i_tech_4["Keychain Services for Token Storage"]
    
    ios_client --> i_sub["Core Subsystems"]
    i_sub --> i_sub_1["FrameProcessor handles GPU down-sampling"]
    i_sub --> i_sub_2["LocationManager logs speed and coordinates"]
    i_sub --> i_sub_3["WebSocketManager encodes and streams binary frames"]
    i_sub --> i_sub_4["APIService manages offline batch uploads"]

    %% BRANCH 2: FastAPI Backend
    root --> backend["2. FastAPI Backend Server (/server)"]
    backend --> b_tech["Technologies"]
    b_tech --> b_tech_1["Python 3.12 & FastAPI Framework"]
    b_tech --> b_tech_2["Uvicorn Server Execution Engine"]
    b_tech --> b_tech_3["SQLAlchemy Async Database Interface"]
    b_tech --> b_tech_4["Alembic Relational DB Migrations"]
    b_tech --> b_tech_5["Pydantic v2 Payload Validators"]

    backend --> b_routes["Routing & Gateways"]
    b_routes --> b_routes_1["WebSocket Gateway ws/device_id"]
    b_routes --> b_routes_2["REST Auth APIs login and credentials check"]
    b_routes --> b_routes_3["REST Ingestion endpoints frames/upload"]
    b_routes --> b_routes_4["REST Admin dashboard status logs"]

    %% BRANCH 3: AI Engine
    root --> ai["3. Computer Vision & OCR Engines"]
    ai --> ai_inf["ONNX Runtime Inference Predictor"]
    ai_inf --> ai_models["Model Weight Files (models/)"]
    ai_models --> m1["final_model.onnx - Plate, Rider, and Helmet"]
    ai_models --> m2["without_helmet.onnx - Helmet detector"]
    ai_models --> m3["classifier_v1.onnx - Vehicle classifier"]
    
    ai --> ai_track["IoU Tracker (SORT-lite)"]
    ai_track --> tracker_rules["Lost Frame limit (10 frames) & Class matching logic"]

    ai --> ai_viol["Violation Evaluator Engine"]
    ai_viol --> viol_rules["violation_rules.json rules parsing engine"]

    ai --> ai_ocr["EasyOCR & PaddleOCR Engines"]
    ai_ocr --> ocr_plates["Plate Bounding Box crop and OCR text extraction"]

    %% BRANCH 4: Operations & DB
    root --> data_ops["4. Data Storage & Task Queues"]
    data_ops --> db["PostgreSQL SQL Database"]
    db --> tables["Tables: devices, frames, tracks, violations, evidence"]
    data_ops --> storage["MinIO Object Storage S3 Client"]
    storage --> buckets["Buckets: original_frames, cropped_plates, cropped_vehicles"]
    
    data_ops --> queue["Celery Background Worker"]
    queue --> redis["Redis Message Broker & Cache"]
    queue --> tasks["Tasks: Live processing, Offline ingestion, Evidence compilation"]
    
    data_ops --> monitor["Prometheus & Grafana Exporters"]
    monitor --> prom_metrics["Exposed /metrics (Latency, connections, counter)"]
    monitor --> grafana_dash["Grafana visualizations (Port 3000)"]

    %% BRANCH 5: Setup & Network
    root --> setup["5. Networking Configurations"]
    setup --> net_modes["Android/iOS connection setups"]
    net_modes --> nm_1["ADB Reverse Forwarding (USB Cable - localhost:8000)"]
    net_modes --> nm_2["Ngrok Public Tunnel (Cellular Internet - https link)"]
    net_modes --> nm_3["Tailscale Mesh VPN (Private secure overlay node)"]
    net_modes --> nm_4["Local Shared Hotspot (Wireless local IP subnet)"]

    setup --> docker_compose["Docker Compose Orchestration"]
    docker_compose --> containers["Containers: db, redis, minio, web, worker, prometheus, grafana"]
```

### Knowledge Tree Reference Guide

This mind map outlines the exhaustive architectural boundaries of the project. Developers should refer to the following mapping to understand how pieces fit together:
1. **The Ingestion Pipeline**: Ingestion flows from the camera on Android (bound to `CameraX`) or iOS (bound to `AVFoundation`) -> sampling -> pushing raw binary streams via WebSocket to [connection_manager.py](file:///C:/Users/rajay/ASTR%20AI/TafficGaurd/server/app/api/websocket/connection_manager.py) -> dispatching jobs to Celery task queues in [live_tasks.py](file:///C:/Users/rajay/ASTR%20AI/TafficGaurd/server/app/workers/tasks/live_tasks.py) and [offline_tasks.py](file:///C:/Users/rajay/ASTR%20AI/TafficGaurd/server/app/workers/tasks/offline_tasks.py) -> saving data details to PostgreSQL and binary files to MinIO.
2. **The Offline Sync State**: In offline mode, the phone switches to local storage (SQLite on Android, SwiftData on iOS) and JPEG file serialization on local disk. Once network state monitor detects cellular reconnection, WorkManager (Android) or URLSession Background Sync (iOS) initiates [SyncWorker.kt](file:///C:/Users/rajay/ASTR%20AI/TafficGaurd/app/src/main/java/com/astr/uncle/core/worker/SyncWorker.kt) or APIService uploads to POST frames sequentially to the REST ingestion handler in [frames.py](file:///C:/Users/rajay/ASTR%20AI/TafficGaurd/server/app/api/rest/frames.py).
3. **The Networking Matrix**: For testing, developers can choose between local subnets (USB ADB routing or Mobile Hotspots) or remote networks (Ngrok tunnels or Tailscale private meshes). Dynamic configurations are updated inside [local.properties](file:///C:/Users/rajay/ASTR%20AI/TafficGaurd/local.properties) to prevent exposing server details in Version Control System (Git).


