# System Architecture - Role of Redis and MinIO

This document explains the architectural decisions behind using **Redis** and **MinIO** in the UNCLE (Civic Logic & Enforcement) Backend Platform.

---

## Architecture Overview

The system uses a decoupled, distributed task-based architecture to handle high-frequency video frames and asynchronous enforcement logic.

```mermaid
graph TD
    A[Android Client App] -->|1. Real-time Frames| B(FastAPI Web Server)
    B -->|2. Offload Tasks| C[Redis Queue / Broker]
    C -->|3. Consume Tasks| D[Celery Workers]
    D -->|4. Store Evidence Media| E[(MinIO Object Storage)]
    D -->|5. Save Violation Logs| F[(PostgreSQL Database)]
```

---

## 1. Redis (`redis:7-alpine`)

### Role in the System
Redis operates as the **Message Broker** and **Result Backend** for **Celery**, which runs the backend's heavy asynchronous processing queue.

### Why We Use It
1. **Decoupling and Non-Blocking APIs**: 
   Real-time video processing requires extremely low latency. If the FastAPI web server ran deep learning inference (YOLO, OCR, helmet checking) directly inside the API requests, it would get blocked, leading to socket timeouts and dropped frames. By sending the frames into a Redis queue, the API responds instantly, maintaining high frame rates.
2. **Task Buffering and Load Balancing**:
   During peak traffic (e.g., multiple cameras uploading frames simultaneously), Redis acts as a buffer. Celery workers fetch tasks from Redis at a rate they can safely handle, protecting the system from crashes due to sudden spikes in CPU/GPU load.
3. **Task State and Result Tracking**:
   Redis stores temporary statuses and results of asynchronous tasks, allowing the system to verify when an offline frame has finished processing.

---

## 2. MinIO (`minio/minio:latest`)

### Role in the System
MinIO serves as the S3-compatible **Object Storage Engine** for the platform's binary assets and evidence files.

### Why We Use It
1. **Preventing Database Bloat**:
   Storing binary files (such as JPEGs, cropped license plate photos, and MP4 violation videos) directly in a relational database (PostgreSQL) using `BYTEA` or `BLOB` fields is a bad practice. It balloons the database file size, slows down backups, degrades caching layers, and reduces query performance.
2. **S3-Compatible and Cloud-Ready**:
   MinIO implements the Amazon S3 API specification. By utilizing MinIO locally, the code is 100% ready to be deployed to AWS S3, Google Cloud Storage, or Microsoft Azure Blob Storage without modifying any Python code.
3. **High Throughput and File Streaming**:
   MinIO is built for high-performance object retrieval and storage. It allows the web application and frontend dashboards to stream evidence videos and fetch cropped images directly and asynchronously with signed URLs.

---

## Summary Comparison

| Service | Primary Technology | Core Function in UNCLE Platform | Data Type Stored | Lifetime of Data |
| :--- | :--- | :--- | :--- | :--- |
| **PostgreSQL** | Relational Database | Relational metadata, user accounts, device records, violation telemetry logs, and station associations. | Structured tables (SQL) | Permanent |
| **Redis** | In-Memory Key-Value | Celery task queue broker, pub/sub coordinator, and temporary task result tracker. | Serialized tasks & states | Ephemeral (Short-lived) |
| **MinIO** | Object Storage (S3 API) | Evidence storage (full frames, cropped license plates, recorded violation videos). | Binary Large Objects (BLOBs / Media files) | Semi-Permanent (archived per policy) |
