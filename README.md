# TrafficGuard (UNCLE Platform)

[![Platform - Android](https://img.shields.io/badge/Platform-Android_Kotlin-3DDC84?logo=android&logoColor=white)](#)
[![Backend - FastAPI](https://img.shields.io/badge/Backend-FastAPI_Python-009688?logo=fastapi&logoColor=white)](#)
[![Inference - ONNX Runtime](https://img.shields.io/badge/Inference-ONNX_Runtime-005C99?logo=onnx&logoColor=white)](#)
[![Infrastructure - Docker](https://img.shields.io/badge/Infrastructure-Docker_Compose-2496ED?logo=docker&logoColor=white)](#)

TrafficGuard (UNCLE - Universal Network for Civic Logic & Enforcement) is an enterprise-grade, edge-to-cloud, AI-powered real-time traffic violation detection and enforcement system. 

It integrates an **Android edge mobile client** for real-time video ingestion, telemetry, and local caching with a **high-throughput Python FastAPI backend** running multi-object tracking, ONNX model inference, rule-based validation, OCR plate recognition, and automated evidence management.

---

## 🏗 System Architecture

```mermaid
graph TD
    subgraph "Edge Client (Android - Kotlin)"
        Camera[CameraX Feed] --> Sampler[Frame Sampler]
        Sampler --> WSClient[OkHttp WebSocket Client]
        GPS[Location Manager] --> Telemetry[Telemetry Aggregator]
        Telemetry --> WSClient
        Sampler -- Offline Mode --> RoomDB[Room Local SQLite Buffer]
        RoomDB --> SyncWorker[WorkManager Sync Service]
    end

    subgraph "Backend Server (Python FastAPI)"
        WSClient --> WSGateway[WebSocket Gateway]
        SyncWorker --> RESTGateway[REST API Gateway]
        WSGateway --> LivePipeline[Live Tracking Pipeline]
        RESTGateway --> OfflinePipeline[Offline Celery Pipeline]
        
        LivePipeline --> ONNX[ONNX Runtime / TensorRT]
        LivePipeline --> Tracker[Kalman Filter Multi-Object Tracker]
        LivePipeline --> RulesEngine[Violation Decision Engine]
        RulesEngine --> OCR[FastOCR License Plate Engine]
        RulesEngine --> EvidenceGen[Evidence Artifact Generator]
    end

    subgraph Storage & Infrastructure
        EvidenceGen --> MinIO[MinIO S3 Object Storage]
        LivePipeline --> Postgres[("PostgreSQL DB")]
        LivePipeline --> Redis[("Redis Cache & Broker")]
        FastAPI --> Prom[Prometheus & Grafana Metrics]
    end
```

---

## 🌟 Core Subsystem Features

### 1. Edge Client (Android Application)
* **Real-time Camera Ingestion**: CameraX integration with smart frame sampling to optimize bandwidth.
* **Modern Neumorphic Design**: Sleek, immersive dark/light-mode UI built using Jetpack Compose, featuring custom neumorphic modifiers and interactive elements.
* **Custom UI Shapes**: Built-in specialized elements like the [HexagonShape.kt](file:///C:/Users/rajay/ASTR%20AI/TafficGaurd/app/src/main/java/com/astr/uncle/ui/components/HexagonShape.kt) for vehicle/violation counts and telemetry stats.
* **Robust Offline Ingestion**: Room SQLite database to store sampled frames when network connection drops, automatically synchronized via [SyncWorker.kt](file:///C:/Users/rajay/ASTR%20AI/TafficGaurd/app/src/main/java/com/astr/uncle/app/src/main/java/com/astr/uncle/features/sync/SyncWorker.kt) (WorkManager) when connectivity is restored.
* **Hardware-Accelerated UI**: Highly customizable, dynamic cards and indicators to show live device telemetry, connection status, and AI analysis pipelines.

### 2. Backend Server (Python AI Engine)
* **WebSocket Ingestion**: Blazing fast, low-latency communication gateway handling concurrent streams from multiple edge devices.
* **Computer Vision Pipeline**: Multi-object vehicle tracking powered by a Kalman-filter-based tracking engine.
* **ONNX Runtime Inference**: Eager ONNX model execution with fallback emulation configurations for vehicle detection, helmet verification, and license plates.
* **Decision Engine**: Rule-based validator to verify double/triple riding, no-helmet, and speed limit violations dynamically.
* **Evidence Generator**: Crops violating bounding boxes, runs OCR for license plate extraction, generates PDF/JSON evidence artifacts, and uploads them to MinIO Object Storage.

---

## 📁 Repository Structure

* [app/](file:///C:/Users/rajay/ASTR%20AI/TafficGaurd/app/) — Clean Architecture Android App (Kotlin + Jetpack Compose)
* [server/](file:///C:/Users/rajay/ASTR%20AI/TafficGaurd/server/) — Python Backend Service (FastAPI + Celery + ONNX Runtime)
* [docs/](file:///C:/Users/rajay/ASTR%20AI/TafficGaurd/docs/) — Complete System & Architecture Documentation Suite

---

## 🔍 Subsystem Directory & Component Index

This section outlines the purpose of each key file in the repository, how they connect, and what is used where.

### 🐍 Python Backend Server (`/server`)

| File / Component | Purpose | How it is used & Connections |
| :--- | :--- | :--- |
| **[main.py](file:///C:/Users/rajay/ASTR%20AI/TafficGaurd/server/app/main.py)** | Application Entry Point | Exposes endpoints (REST/WebSockets), registers middleware (CORS), and mounts the WebSocket route (`/ws/{device_id}`). It accepts connection streams and routes them to [ConnectionManager](file:///C:/Users/rajay/ASTR%20AI/TafficGaurd/server/app/api/websocket/connection_manager.py). |
| **[connection_manager.py](file:///C:/Users/rajay/ASTR%20AI/TafficGaurd/server/app/api/websocket/connection_manager.py)** | Active Connection Registry | Manages live WebSocket connection states and decodes incoming frame byte packets, passing them to the real-time AI [LivePipeline](file:///C:/Users/rajay/ASTR%20AI/TafficGaurd/server/app/pipelines/live_pipeline.py). |
| **[live_pipeline.py](file:///C:/Users/rajay/ASTR%20AI/TafficGaurd/server/app/pipelines/live_pipeline.py)** | Core AI Ingestion Pipeline | Orchestrates the frame processing workflow: runs ONNX object detection ([ModelLoader](file:///C:/Users/rajay/ASTR%20AI/TafficGaurd/server/app/services/inference/model_loader.py)), updates vehicle paths ([Tracker](file:///C:/Users/rajay/ASTR%20AI/TafficGaurd/server/app/services/tracking/tracker.py)), applies violation checks ([ViolationEngine](file:///C:/Users/rajay/ASTR%20AI/TafficGaurd/server/app/services/violations/engine.py)), performs plate text extraction ([OCRService](file:///C:/Users/rajay/ASTR%20AI/TafficGaurd/server/app/services/ocr/ocr_service.py)), and initiates [EvidenceGenerator](file:///C:/Users/rajay/ASTR%20AI/TafficGaurd/server/app/services/evidence/generator.py). |
| **[model_loader.py](file:///C:/Users/rajay/ASTR%20AI/TafficGaurd/server/app/services/inference/model_loader.py)** | ONNX Runtime Manager | Handles loading target ONNX model weights (`vehicle_detector`, `helmet_detector`, etc.) using execution providers (CPU/CUDA) and runs pre-processing transformations (such as image resize / letterbox scaling). |
| **[tracker.py](file:///C:/Users/rajay/ASTR%20AI/TafficGaurd/server/app/services/tracking/tracker.py)** | Kalman Multi-Object Tracker | Tracks unique vehicles across video frames using bounding boxes. Computes Intersection-over-Union (IoU) scores to maintain vehicle identities, preventing duplicate alerts for the same vehicle. |
| **[engine.py](file:///C:/Users/rajay/ASTR%20AI/TafficGaurd/server/app/services/violations/engine.py)** | Violation Rules Engine | Loads active detection guidelines (`storage/violation_rules.json`) and runs individual evaluators to check if the current vehicle violates safety laws. |
| **[evaluators.py](file:///C:/Users/rajay/ASTR%20AI/TafficGaurd/server/app/services/violations/evaluators.py)** | Violation Condition Evaluators | Houses specific validation logic classes (like `NoHelmetEvaluator` and `SpeedLimitEvaluator`) to filter out false positives based on confidence scores and frame persistence thresholds. |
| **[ocr_service.py](file:///C:/Users/rajay/ASTR%20AI/TafficGaurd/server/app/services/ocr/ocr_service.py)** | License Plate Reader | Decodes character structures from license plate image crops and runs aggregate voting metrics to ensure accurate character extraction. |
| **[generator.py](file:///C:/Users/rajay/ASTR%20AI/TafficGaurd/server/app/services/evidence/generator.py)** | Evidence Artifact Constructor | Assembles the final violation reports: draws bounding box overlays on images, generates PDF certificates, and coordinates data uploads to MinIO. |
| **[minio_client.py](file:///C:/Users/rajay/ASTR%20AI/TafficGaurd/server/app/services/storage/minio_client.py)** | MinIO S3 Object Storage API | Interface wrapper for S3 data storage. Handles bucket verification, byte-stream uploads for images and files, and generates temporary presigned URLs for client reviews. |
| **[models.py](file:///C:/Users/rajay/ASTR%20AI/TafficGaurd/server/app/core/models.py)** | SQLAlchemy DB Schema Model | Defines declarative models (`Device`, `Frame`, `Track`, `Violation`, `Evidence`, `AuditLog`) mapped directly to the PostgreSQL database. |
| **[config.py](file:///C:/Users/rajay/ASTR%20AI/TafficGaurd/server/app/core/config.py)** | System Configurations | Pydantic model configurations which parse environment parameters (`.env`) for database connections, debug options, and security keys. |

---

### 📱 Android Compose Client (`/app`)

| File / Component | Purpose | How it is used & Connections |
| :--- | :--- | :--- |
| **[MainActivity.kt](file:///C:/Users/rajay/ASTR%20AI/TafficGaurd/app/src/main/java/com/astr/uncle/MainActivity.kt)** | Client Application Entry | Launches the application container, handles dependency injections via Hilt (`@AndroidEntryPoint`), and sets up Navigation graphs. |
| **[FrameSampler.kt](file:///C:/Users/rajay/ASTR%20AI/TafficGaurd/app/src/main/java/com/astr/uncle/core/camera/FrameSampler.kt)** | CameraX Image Processor | Collects video frames from CameraX, down-samples the framerate to limit server overload, encodes frames as JPEG byte streams, and determines whether to upload directly or buffer locally. |
| **[BufferedFrameEntity.kt](file:///C:/Users/rajay/ASTR%20AI/TafficGaurd/app/src/main/java/com/astr/uncle/data/local/room/BufferedFrameEntity.kt)** | Local SQLite Database Entity | Room SQLite schema specifying the table layout for offline image storage (e.g. frame files, location coordinates, timestamps) during connectivity losses. |
| **[SyncWorker.kt](file:///C:/Users/rajay/ASTR%20AI/TafficGaurd/app/src/main/java/com/astr/uncle/features/sync/SyncWorker.kt)** | WorkManager Synchronization | Asynchronous worker task triggered periodically by Android WorkManager. It queries the local Room database for offline frames and pushes them in batches to the backend REST route `/api/v1/frames/sync`. |
| **[DashboardScreen.kt](file:///C:/Users/rajay/ASTR%20AI/TafficGaurd/app/src/main/java/com/astr/uncle/features/dashboard/DashboardScreen.kt)** | Main Dashboard Layout | Renders the primary user interface containing active telemetry gauges, violation logs, and connection status badges. Uses custom [HexagonShape.kt](file:///C:/Users/rajay/ASTR%20AI/TafficGaurd/app/src/main/java/com/astr/uncle/ui/components/HexagonShape.kt) components. |
| **[NeumorphicModifier.kt](file:///C:/Users/rajay/ASTR%20AI/TafficGaurd/app/src/main/java/com/astr/uncle/ui/components/NeumorphicModifier.kt)** | Custom UI Styling Modifier | Draws custom double shadow projections (light and dark shadows) in Jetpack Compose to achieve a modern, premium glass/neumorphic look on UI cards. |
| **[TokenStore.kt](file:///C:/Users/rajay/ASTR%20AI/TafficGaurd/app/src/main/java/com/astr/uncle/core/security/TokenStore.kt)** | Encrypted Token Manager | Securely writes and retrieves JSON Web Tokens (JWT) inside Android `EncryptedSharedPreferences`. |
| **[DynamicBaseUrlInterceptor.kt](file:///C:/Users/rajay/ASTR%20AI/TafficGaurd/app/src/main/java/com/astr/uncle/core/network/DynamicBaseUrlInterceptor.kt)** | Network Gateway Modifier | Intercepts OkHttp requests and overwrites base destination URLs dynamically at runtime, enabling seamless developer hot-swapping between server IP nodes. |

---

## 🚀 Quick Start Guide

### 1. Run Backend Server via Docker
From the [server/](file:///C:/Users/rajay/ASTR%20AI/TafficGaurd/server/) directory, bootstrap the entire multi-container service:
```bash
cd server
docker-compose up --build -d
```
The server will spin up and expose the following endpoints:
* **FastAPI Server**: `http://localhost:8000` (Interactive API docs at `http://localhost:8000/docs`)
* **Admin Web Console**: `http://localhost:8000/admin`
* **Prometheus Metrics**: `http://localhost:9090`
* **Grafana Dashboards**: `http://localhost:3000` (Login: `admin` / `admin`)
* **MinIO Object Storage Console**: `http://localhost:9001` (Login: `minioadmin` / `minioadminpassword`)

### 2. Run Android Client
1. Open the [app/](file:///C:/Users/rajay/ASTR%20AI/TafficGaurd/app/) directory in **Android Studio (Koala+)**.
2. Configure the server IP and WebSocket staging settings inside the [app/build.gradle.kts](file:///C:/Users/rajay/ASTR%20AI/TafficGaurd/app/build.gradle.kts) file.
3. Select the `stagingDebug` build variant.
4. Deploy the app to your physically connected device or Android Emulator.
