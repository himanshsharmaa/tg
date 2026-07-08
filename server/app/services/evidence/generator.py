import cv2
import numpy as np
import datetime
import uuid
from typing import Dict, Any, List, Tuple
from app.core.logger import logger
from app.services.storage.minio_client import storage_client

class EvidenceGenerator:
    def generate_evidence(
        self,
        frame_bytes: bytes,
        detections: List[Dict[str, Any]],
        violations: List[Dict[str, Any]],
        telemetry: Dict[str, Any]
    ) -> List[Dict[str, Any]]:
        """
        Creates crops, overlays bounding boxes/text annotations, uploads elements to MinIO,
        and generates evidence schemas for database record inserts.
        """
        evidence_records = []
        if not violations:
            return evidence_records

        # Decode image to OpenCV Mat for cropping and annotating
        nparr = np.frombuffer(frame_bytes, np.uint8)
        img = cv2.imdecode(nparr, cv2.IMREAD_COLOR)
        if img is None:
            logger.error("Evidence Generator: Failed to decode frame bytes to image.")
            return evidence_records

        h, w = img.shape[:2]
        device_id = telemetry.get("device_id", "unknown_device")
        timestamp_str = telemetry.get("timestamp", datetime.datetime.utcnow().isoformat())
        lat = telemetry.get("latitude")
        lon = telemetry.get("longitude")

        # Create a unique transaction id for file prefixes
        tx_id = f"{device_id}_{int(datetime.datetime.utcnow().timestamp())}_{uuid.uuid4().hex[:8]}"

        # 1. Upload original frame to MinIO
        orig_filename = f"frames/{tx_id}_original.jpg"
        try:
            orig_url = storage_client.upload_bytes(orig_filename, frame_bytes, "image/jpeg")
        except Exception as e:
            logger.error(f"Failed to upload original frame: {e}")
            orig_url = ""

        # 2. Generate annotated frame (Draw boxes)
        annotated_img = img.copy()
        
        # Color palettes for drawing
        # BGR format: Green (helmet), Red (violation), Yellow (plate), Orange (rider/motorcycle)
        colors = {
            "helmet": (0, 255, 0),        # Green
            "rider": (255, 165, 0),       # Orange
            "motorcycle": (255, 128, 0),  # Deep Orange
            "license_plate": (0, 255, 255),# Yellow
            "violation": (0, 0, 255)      # Red
        }

        # Draw detections
        for det in detections:
            box = det["box"]
            class_name = det["class_name"]
            track_id = det.get("track_id")
            
            # De-normalize box bounds to pixel space if normalized
            ymin, xmin, ymax, xmax = box
            # If coordinates are float fraction, de-normalize
            if all(0.0 <= coord <= 1.0 for coord in box):
                y1, x1, y2, x2 = int(ymin * h), int(xmin * w), int(ymax * h), int(xmax * w)
            else:
                y1, x1, y2, x2 = int(ymin), int(xmin), int(ymax), int(xmax)

            # Safeguard boundaries
            y1, x1 = max(0, y1), max(0, x1)
            y2, x2 = min(h, y2), min(w, x2)

            color = colors.get(class_name, (255, 255, 255))
            cv2.rectangle(annotated_img, (x1, y1), (x2, y2), color, 2)
            
            label = f"{class_name}"
            if track_id is not None:
                label += f" #{track_id}"
            
            cv2.putText(
                annotated_img, label, (x1, max(15, y1 - 5)),
                cv2.FONT_HERSHEY_SIMPLEX, 0.5, color, 1, cv2.LINE_AA
            )

        # Draw banner for active violations
        banner_text = f"UNCLE VIOLATION DETECTED: {', '.join(v['type'] for v in violations)}"
        cv2.rectangle(annotated_img, (0, 0), (w, 40), (0, 0, 0), -1)
        cv2.putText(
            annotated_img, banner_text, (10, 26),
            cv2.FONT_HERSHEY_SIMPLEX, 0.7, (0, 0, 255), 2, cv2.LINE_AA
        )

        # Overlay telemetry info on bottom
        telemetry_text = f"Device: {device_id} | GPS: {lat or 0.0}, {lon or 0.0} | Time: {timestamp_str}"
        cv2.rectangle(annotated_img, (0, h - 30), (w, h), (0, 0, 0), -1)
        cv2.putText(
            annotated_img, telemetry_text, (10, h - 10),
            cv2.FONT_HERSHEY_SIMPLEX, 0.5, (255, 255, 255), 1, cv2.LINE_AA
        )

        # Encode and upload annotated frame
        _, annotated_bytes = cv2.imencode(".jpg", annotated_img)
        annotated_filename = f"evidence/{tx_id}_annotated.jpg"
        try:
            annotated_url = storage_client.upload_bytes(
                annotated_filename, annotated_bytes.tobytes(), "image/jpeg"
            )
        except Exception as e:
            logger.error(f"Failed to upload annotated frame: {e}")
            annotated_url = ""

        # 3. Create Crops for each violation
        for idx, viol in enumerate(violations):
            violation_type = viol["type"]
            track_id = viol.get("track_id")
            
            vehicle_crop_url = None
            plate_crop_url = None

            # Find matching vehicle/motorcycle crop
            matched_bike = None
            if track_id is not None:
                # Find motorcycle matching track ID
                for det in detections:
                    if det["class_name"] == "motorcycle" and det.get("track_id") == track_id:
                        matched_bike = det
                        break

            if not matched_bike and len(detections) > 0:
                # Fallback to first motorcycle or rider
                for det in detections:
                    if det["class_name"] in ["motorcycle", "rider"]:
                        matched_bike = det
                        break

            # Find matching plate crop securely
            matched_plate = None
            bike_box = matched_bike["box"] if matched_bike else viol.get("box")
            
            plate_detections = [d for d in detections if d["class_name"] == "license_plate"]
            
            # 1. Use the explicit plate box strictly matched by the violation engine
            engine_plate_box = viol.get("metadata", {}).get("plate_box")
            if engine_plate_box:
                for det in plate_detections:
                    if det["box"] == engine_plate_box:
                        matched_plate = det
                        break

            # 2. Only fallback to 10% spatial intersection if engine didn't provide one
            if not matched_plate and bike_box and plate_detections:
                by1, bx1, by2, bx2 = bike_box
                best_overlap = 0.0
                for det in plate_detections:
                    py1, px1, py2, px2 = det["box"]
                    iy1 = max(by1, py1)
                    ix1 = max(bx1, px1)
                    iy2 = min(by2, py2)
                    ix2 = min(bx2, px2)
                    
                    intersection = max(0.0, ix2 - ix1) * max(0.0, iy2 - iy1)
                    plate_area = max(0.0, px2 - px1) * max(0.0, py2 - py1)
                    overlap_ratio = intersection / plate_area if plate_area > 0 else 0.0
                    
                    if overlap_ratio > 0.1 and overlap_ratio > best_overlap:
                        best_overlap = overlap_ratio
                        matched_plate = det

            # Perform vehicle crop (union of vehicle/rider and license plate if both exist)
            if matched_bike:
                y1, x1, y2, x2 = self._denormalize_coords(matched_bike["box"], h, w)
                if matched_plate:
                    py1, px1, py2, px2 = self._denormalize_coords(matched_plate["box"], h, w)
                    y1 = min(y1, py1)
                    x1 = min(x1, px1)
                    y2 = max(y2, py2)
                    x2 = max(x2, px2)
                    logger.info(f"Vehicle crop union coordinates: y1={y1}, x1={x1}, y2={y2}, x2={x2}")

                crop_img = img[y1:y2, x1:x2]
                if crop_img.size > 0:
                    _, crop_bytes = cv2.imencode(".jpg", crop_img)
                    crop_filename = f"crops/{tx_id}_vehicle_v{idx}.jpg"
                    try:
                        vehicle_crop_url = storage_client.upload_bytes(
                            crop_filename, crop_bytes.tobytes(), "image/jpeg"
                        )
                    except Exception as e:
                        logger.error(f"Failed to upload vehicle crop: {e}")


            # Perform plate crop
            if matched_plate:
                y1, x1, y2, x2 = self._denormalize_coords(matched_plate["box"], h, w)
                plate_img = img[y1:y2, x1:x2]
                if plate_img.size > 0:
                    try:
                        cv2.imwrite("storage/last_plate_crop.jpg", plate_img)
                    except Exception as ex:
                        logger.warning(f"Could not save debug plate image: {ex}")
                    _, plate_bytes = cv2.imencode(".jpg", plate_img)
                    plate_filename = f"crops/{tx_id}_plate_v{idx}.jpg"
                    try:
                        plate_crop_url = storage_client.upload_bytes(
                            plate_filename, plate_bytes.tobytes(), "image/jpeg"
                        )
                    except Exception as e:
                        logger.error(f"Failed to upload plate crop: {e}")

            # Assemble evidence meta structure
            evidence_records.append({
                "violation_type": violation_type,
                "confidence": viol["confidence"],
                "track_id": str(track_id) if track_id else None,
                "original_frame_url": orig_url,
                "annotated_frame_url": annotated_url,
                "vehicle_crop_url": vehicle_crop_url,
                "plate_crop_url": plate_crop_url,
                "metadata_json": {
                    "device_id": device_id,
                    "timestamp": timestamp_str,
                    "latitude": lat,
                    "longitude": lon,
                    "violation_details": viol.get("metadata", {}),
                    "plate_box": matched_plate["box"] if matched_plate else None,
                    "detections_summary": [
                        {"class": d["class_name"], "confidence": d["confidence"], "track_id": d.get("track_id")}
                        for d in detections
                    ]
                }
            })

        return evidence_records

    def _denormalize_coords(self, box: List[float], h: int, w: int) -> Tuple[int, int, int, int]:
        ymin, xmin, ymax, xmax = box
        if all(0.0 <= coord <= 1.0 for coord in box):
            y1, x1, y2, x2 = int(ymin * h), int(xmin * w), int(ymax * h), int(xmax * w)
        else:
            y1, x1, y2, x2 = int(ymin), int(xmin), int(ymax), int(xmax)
        
        y1, x1 = max(0, y1), max(0, x1)
        y2, x2 = min(h, y2), min(w, x2)
        return y1, x1, y2, x2

# Global evidence generator singleton
evidence_generator = EvidenceGenerator()
