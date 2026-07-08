import time
import datetime
from typing import Dict, Any, List, Optional, Tuple
import cv2
import numpy as np
from sqlalchemy.ext.asyncio import AsyncSession
from sqlalchemy.future import select

from app.core.logger import logger
from app.core.models import Frame, Track, Violation, Evidence, Device
from app.services.inference.model_loader import model_loader
from app.services.tracking.tracker import Tracker, TrackState, calculate_iou
from app.services.violations.engine import violation_engine
from app.services.ocr.ocr_service import ocr_service
from app.services.evidence.generator import evidence_generator
from app.services.notifications.notification_service import notification_service
from app.models.responses.detections import DetectionResponse, BoundingBox

class TrackerRegistry:
    """
    Manages active tracker instances per camera/device session.
    """
    def __init__(self):
        self.trackers: Dict[str, Tracker] = {}

    def get_tracker(self, device_id: str) -> Tracker:
        if device_id not in self.trackers:
            self.trackers[device_id] = Tracker(iou_threshold=0.2, max_lost_frames=30)
            logger.info(f"Initialized new production tracker session for device: {device_id}")
        return self.trackers[device_id]

    def remove_tracker(self, device_id: str):
        if device_id in self.trackers:
            del self.trackers[device_id]
            logger.info(f"Cleared tracker session for device: {device_id}")

tracker_registry = TrackerRegistry()

class LivePipeline:
    async def process_frame(
        self,
        frame_bytes: bytes,
        telemetry: Dict[str, Any],
        db: AsyncSession
    ) -> DetectionResponse:
        """
        UNCLE Track-Centric Core Pipeline.
        Observes motorcycles over persistent object tracks, maintains temporal consensus,
        associates riders & license plates hierarchically, captures evidence from the single
        highest-quality frame, and enforces the strict rule: ONE RIDER = ONE VIOLATION.
        """
        start_time = time.time()
        just_finalized_track_id = None
        just_finalized_frame_id = None
        
        device_id = telemetry.get("device_id")
        frame_id = telemetry.get("frame_id")
        timestamp_raw = telemetry.get("timestamp")
        telemetry.get("latitude")
        telemetry.get("longitude")
        speed = telemetry.get("speed", 0.0)
        telemetry.get("heading")
        debug_mode = bool(telemetry.get("debug_mode", False) or telemetry.get("debug", False))

        logger.debug(f"Ingesting live frame {frame_id} for device {device_id}")

        # Parse timestamp and ensure it is timezone-naive (UTC) for Postgres
        try:
            timestamp = datetime.datetime.fromisoformat(timestamp_raw.replace('Z', '+00:00'))
            if timestamp.tzinfo is not None:
                timestamp = timestamp.astimezone(datetime.timezone.utc).replace(tzinfo=None)
        except Exception:
            timestamp = datetime.datetime.utcnow()

        # 1. Decode Frame Image
        nparr = np.frombuffer(frame_bytes, np.uint8)
        img = cv2.imdecode(nparr, cv2.IMREAD_COLOR)
        if img is None:
            logger.error("Live Pipeline: Failed to decode frame image.")
            return DetectionResponse(
                frame_id=frame_id,
                helmet=True,
                confidence=0.0,
                bounding_boxes=[]
            )

        h, w = img.shape[:2]

        # 2. Run AI Detections & Apply Configurable Detection Range / Area Thresholds
        raw_detections = []
        conf_threshold = 0.35
        best_model = model_loader.get_active_model()
        if best_model and best_model.session is not None:
            raw_detections.extend(best_model.predict(img, conf_threshold=conf_threshold))

        rule_config = violation_engine.rules.get("no_helmet", {})
        min_moto_area_ratio = float(rule_config.get("min_motorcycle_area_ratio", 0.004))
        min_plate_area_ratio = float(rule_config.get("min_plate_area_ratio", 0.0001))
        min_rider_area_ratio = float(rule_config.get("min_rider_area_ratio", 0.002))

        # Filter out far-away vehicles that cannot produce reliable evidence
        filtered_detections = []
        for det in raw_detections:
            box = det["box"]
            area_ratio = max(0.0, (box[2] - box[0])) * max(0.0, (box[3] - box[1]))
            cls_name = det["class_name"]
            if cls_name in ["motorcycle", "bicycle"] and area_ratio < min_moto_area_ratio:
                continue
            if cls_name in ["rider"] and area_ratio < min_rider_area_ratio:
                continue
            if cls_name in ["license_plate"] and area_ratio < min_plate_area_ratio:
                continue
            filtered_detections.append(det)

        raw_detections = filtered_detections

        # 3. Update Persistent Multi-Object Tracker
        tracker = tracker_registry.get_tracker(device_id)
        tracked_detections = tracker.update(raw_detections)

        riders = [d for d in raw_detections if d["class_name"] == "rider"]
        plates = [d for d in raw_detections if d["class_name"] == "license_plate"]
        helmets = [d for d in raw_detections if d["class_name"] == "helmet"]
        no_helmets = [d for d in raw_detections if d["class_name"] == "no_helmet"]

        # 4. Hierarchical Association Engine (Rider ↔ Motorcycle and Plate ↔ Motorcycle)
        active_tracks = tracker.tracks
        matched_riders, rider_scores = self._associate_objects(active_tracks, riders, threshold=0.35, expand_y=0.0, obj_type="rider")
        matched_plates, plate_scores = self._associate_objects(active_tracks, plates, threshold=0.1, expand_y=0.25, obj_type="plate")

        # 5. Track State Machine, Temporal Consensus & Best Frame Evaluation
        min_observation_frames = int(rule_config.get("min_observation_frames", 1))
        calibration_constant = float(rule_config.get("camera_calibration_constant", 1.75))

        for track in active_tracks:
            if track.class_name not in ["motorcycle", "rider"]:
                continue
                
            # ONE RIDER = ONE VIOLATION: Skip finished/saved tracks to prevent duplicates
            if track.violation_completed or track.database_saved:
                track.last_rejection_reason = "Violation registered (Track Completed)"
                continue

            associated_plate = matched_plates.get(track.track_id)
            associated_rider = matched_riders.get(track.track_id)

            if associated_plate:
                track.plate_bbox = associated_plate["box"]
                track.last_plate_box = associated_plate["box"]
                track.plate_association_confidence = plate_scores.get(track.track_id, 0.5)
            if associated_rider:
                track.rider_bbox = associated_rider["box"]
                track.last_rider_box = associated_rider["box"]
                track.rider_association_confidence = rider_scores.get(track.track_id, 0.5)
                
                r_height = associated_rider["box"][2] - associated_rider["box"][0]
                if r_height > 0:
                    track.distance_estimate = calibration_constant / r_height
                
                rider_box = associated_rider["box"]
                rider_helmets = [h for h in helmets if self._matches_rider_head(h, rider_box)]
                rider_no_helmets = [nh for nh in no_helmets if self._matches_rider_head(nh, rider_box)]

                if rider_helmets:
                    track.helmet_bbox = rider_helmets[0]["box"]
                    track.helmet_state = "compliant"
                    track.frame_history.append(True)
                elif rider_no_helmets:
                    track.helmet_bbox = rider_no_helmets[0]["box"]
                    track.helmet_state = "violating"
                    track.frame_history.append(False)
                else:
                    if bool(rule_config.get("trigger_on_missing_helmet", False)):
                        track.helmet_state = "violating"
                        track.frame_history.append(False)
                    else:
                        track.helmet_state = "unknown"
                        track.frame_history.append(None)
            else:
                track.helmet_state = "unknown"
                track.frame_history.append(None)

            if len(track.frame_history) > track.max_history_size:
                track.frame_history.pop(0)

            # State Machine & Temporal Consensus Verification
            no_helmet_count = len([f for f in track.frame_history if f is False])
            compliant_count = len([f for f in track.frame_history if f is True])
            
            if track.track_age < min_observation_frames:
                track.last_rejection_reason = f"Tracking initializing (Age {track.track_age}/{min_observation_frames})"
            elif track.rider_bbox is None:
                track.last_rejection_reason = "No rider associated"
            elif compliant_count >= no_helmet_count and compliant_count > 0:
                track.last_rejection_reason = f"Rider compliant (Helmets={compliant_count})"
            elif no_helmet_count < min_observation_frames:
                track.last_rejection_reason = f"Helmet consensus pending ({no_helmet_count}/{min_observation_frames})"
            elif track.plate_bbox is None:
                track.last_rejection_reason = "License plate pending association"
            else:
                is_distance_ok = True
                if bool(rule_config.get("distance_filter_enabled", True)):
                    min_dist = float(rule_config.get("min_distance_meters", 1.5))
                    max_dist = float(rule_config.get("max_distance_meters", 10.0))
                    if track.distance_estimate is not None:
                        is_distance_ok = (min_dist <= track.distance_estimate <= max_dist)
                    else:
                        is_distance_ok = False
                if not is_distance_ok:
                    track.last_rejection_reason = f"Vehicle out of range ({track.distance_estimate:.1f}m)"
                else:
                    track.violation_state = "NO_HELMET_CONFIRMED"
                    track.violation_type = "No Helmet"
                    track.last_rejection_reason = "Violation confirmed - evaluating best frame"

            # Compute Multi-Factor Frame Quality Score
            q_score, vis_score = self._calculate_frame_quality(img, track.motorcycle_bbox, track.plate_bbox, track.confidence)
            track.visibility_score = vis_score
            
            p_crop, r_crop, m_crop, h_crop = self._get_crops(img, track)

            frame_entry = {
                "frame_id": frame_id,
                "timestamp": timestamp,
                "frame_bytes": frame_bytes,
                "detections": tracked_detections,
                "score": q_score,
                "plate_crop": p_crop,
                "rider_crop": r_crop,
                "vehicle_crop": m_crop,
                "helmet_crop": h_crop
            }
            track.best_frames_history.append(frame_entry)
            track.best_frames_history.sort(key=lambda x: x["score"], reverse=True)
            if len(track.best_frames_history) > 5:
                track.best_frames_history.pop()

            if q_score > track.best_score:
                track.best_score = q_score
                track.best_frame = frame_entry
                track.best_plate_crop = p_crop
                track.best_rider_crop = r_crop
                track.best_vehicle_crop = m_crop
                track.best_helmet_crop = h_crop
                
                # Real-time OCR execution for live display feedback (Throttled to once every 25 frames, except the very first plate crop)
                last_age = getattr(track, "last_ocr_age", 0)
                if p_crop is not None and p_crop.size > 0 and (last_age == 0 or (track.track_age - last_age >= 25)):
                    try:
                        track.last_ocr_age = track.track_age
                        txt, conf = ocr_service.extract_plate_text(p_crop)
                        if txt:
                            track.plate_text = txt
                            track.plate_confidence = conf
                    except Exception as e:
                        logger.error(f"Real-time OCR display update failed: {e}")

            # Strict Violation Decision Gate (Trigger exactly once per track)
            if track.violation_state in ["NO_HELMET_CONFIRMED", "PLATE_CONFIRMED"] and track.best_frame is not None and track.best_score >= 0.02:
                # Active close-range threshold: finalize actively when the vehicle is within 4.0 meters
                is_close_enough = (track.distance_estimate is not None and track.distance_estimate <= 4.0)
                if is_close_enough:
                    track.last_rejection_reason = "Finalizing evidence & DB record (Close Range)"
                    await self.finalize_track_violation(track, db, telemetry)
                    track.violation_completed = True
                    track.last_rejection_reason = "Violation generated successfully"
                    just_finalized_track_id = track.track_id
                    if track.best_frame:
                        just_finalized_frame_id = track.best_frame.get("frame_id")

        # 6. Clean up finished/lost tracks
        for track in tracker.finished_tracks:
            if track.violation_type and not track.database_saved and not track.violation_completed:
                await self.finalize_track_violation(track, db, telemetry)
                track.violation_completed = True
                just_finalized_track_id = track.track_id
                if track.best_frame:
                    just_finalized_frame_id = track.best_frame.get("frame_id")
            
            track.frame_history.clear()
            track.best_frames_history.clear()
            track.best_frame = None
            track.best_plate_crop = None
            track.best_rider_crop = None
            track.best_vehicle_crop = None
            track.best_helmet_crop = None
            track.violation_state = "FINISHED"

        # 7. Evaluate Violations (JSON rules engine)
        violations = violation_engine.evaluate_frame_violations(
            tracked_detections, speed_telemetry=speed, tracker=tracker
        )

        # Optional Debug Overlay Rendering
        if debug_mode:
            self._render_debug_overlay(img, tracker, violations)
            # Encode debug overlay to frame_bytes or logger if required

        # 8. Build Detection Response
        main_track_id = None
        main_vehicle = next((d for d in tracked_detections if d["class_name"] == "motorcycle"), None)
        if not main_vehicle:
            main_vehicle = next((d for d in tracked_detections if d["class_name"] == "rider"), None)
        if main_vehicle:
            main_track_id = main_vehicle.get("track_id")

        helmet_violation_active = any(v["type"] == "No Helmet" for v in violations)
        plate_number = None
        primary_violation = None
        primary_confidence = 0.0
        is_violation_event = False

        if main_track_id:
            track = next((t for t in tracker.tracks if t.track_id == main_track_id), None)
            if track:
                plate_number = track.plate_text
                primary_violation = track.violation_type if track.violation_state in ["NO_HELMET_CONFIRMED", "PLATE_CONFIRMED", "BEST_FRAME_READY", "OCR_COMPLETE", "EVIDENCE_READY", "DATABASE_WRITE"] or track.violation_completed else None
                primary_confidence = track.confidence
                if just_finalized_track_id == track.track_id:
                    is_violation_event = True
        elif just_finalized_track_id is not None:
            is_violation_event = True

        resp_frame_id = frame_id
        if is_violation_event and just_finalized_frame_id:
            resp_frame_id = just_finalized_frame_id

        resp_boxes = []
        for det in tracked_detections:
            ymin, xmin, ymax, xmax = det["box"]
            resp_boxes.append(
                BoundingBox(
                    x_min=xmin,
                    y_min=ymin,
                    x_max=xmax,
                    y_max=ymax,
                    confidence=det["confidence"],
                    class_name=det["class_name"],
                    track_id=det.get("track_id")
                )
            )

        latency = (time.time() - start_time) * 1000
        logger.info(f"Processed frame {frame_id} in {latency:.2f} ms")

        return DetectionResponse(
            frame_id=resp_frame_id,
            track_id=main_track_id,
            helmet=not helmet_violation_active,
            plate_number=plate_number,
            confidence=primary_confidence if primary_confidence > 0 else (violations[0]["confidence"] if violations else 0.0),
            violation=primary_violation or (violations[0]["type"] if violations else None),
            violation_type=primary_violation or (violations[0]["type"] if violations else None),
            is_violation_event=is_violation_event,
            bounding_boxes=resp_boxes
        )

    async def finalize_track_violation(self, track: TrackState, db: AsyncSession, telemetry: Dict[str, Any]):
        """
        Finalizes a violation for a track: runs OCR only on top-quality plate crops with voting,
        generates an evidence packet from the single best frame, and writes exactly one record to Postgres.
        """
        if track.database_saved or not track.best_frame:
            return

        device_id = telemetry.get("device_id")
        full_track_id = f"{device_id}_{track.track_id}"

        # 1. OCR Confidence-Weighted Voting Engine (Run only on stored best frames)
        ocr_candidates = []
        for f_entry in track.best_frames_history[:5]:
            p_crop = f_entry["plate_crop"]
            f_score = f_entry.get("score", 1.0)
            if p_crop is not None and p_crop.size > 0:
                try:
                    txt, conf = ocr_service.extract_plate_text(p_crop)
                    if txt:
                        ocr_candidates.append((txt, conf, conf * f_score))
                except Exception as e:
                    logger.error(f"OCR candidate extraction failed: {e}")

        plate_text = "UNKNOWN"
        plate_conf = 0.0

        if ocr_candidates:
            weighted_votes = {}
            max_confs = {}
            for txt, conf, w_score in ocr_candidates:
                weighted_votes[txt] = weighted_votes.get(txt, 0.0) + w_score
                max_confs[txt] = max(max_confs.get(txt, 0.0), conf)
            
            sorted_votes = sorted(weighted_votes.items(), key=lambda x: x[1], reverse=True)
            best_txt = sorted_votes[0][0]
            best_conf = max_confs[best_txt]
            
            plate_text = best_txt
            plate_conf = best_conf

        track.plate_text = plate_text
        track.plate_confidence = plate_conf
        track.plate_locked = True
        track.violation_state = "OCR_COMPLETE"

        # 2. Evidence Packager (Uses highest-scoring best frame)
        bf = track.best_frame
        evidence_data = evidence_generator.generate_evidence(
            frame_bytes=bf["frame_bytes"],
            detections=bf["detections"],
            violations=[{
                "type": track.violation_type,
                "confidence": track.confidence,
                "track_id": track.track_id,
                "box": track.motorcycle_bbox,
                "metadata": {
                    "plate_box": track.plate_bbox,
                    "distance": track.distance_estimate
                }
            }],
            telemetry=telemetry
        )

        if not evidence_data:
            logger.error(f"Failed to generate evidence for track {full_track_id}")
            return

        ev_rec = evidence_data[0]
        track.violation_state = "EVIDENCE_READY"

        # 3. Relational DB Inserts (Transactional)
        frame_id = bf["frame_id"]
        timestamp = bf["timestamp"]

        # Deduplicate check: query DB for existing violation for this track
        existing_violation = await db.execute(
            select(Violation).filter(
                Violation.track_id == full_track_id,
                Violation.violation_type == track.violation_type
            )
        )
        db_viol = existing_violation.scalars().first()
        if db_viol:
            logger.info(f"Violation already registered in DB for track {full_track_id}. Skipping insert.")
            track.database_saved = True
            track.violation_completed = True
            track.violation_state = "DATABASE_WRITE"
            return

        # Ensure device active
        device_result = await db.execute(select(Device).filter(Device.id == device_id))
        device = device_result.scalars().first()
        if device:
            device.last_activity = datetime.datetime.utcnow()

        # Save Frame — guard against duplicate frame_id
        existing_frame = await db.execute(select(Frame).filter(Frame.id == frame_id))
        if existing_frame.scalars().first() is None:
            db_frame = Frame(
                id=frame_id,
                device_id=device_id,
                timestamp=timestamp,
                latitude=telemetry.get("latitude"),
                longitude=telemetry.get("longitude"),
                speed=telemetry.get("speed", 0.0),
                heading=telemetry.get("heading"),
                image_url=ev_rec["original_frame_url"]
            )
            db.add(db_frame)

        # Upsert Track
        track_result = await db.execute(select(Track).filter(Track.id == full_track_id))
        db_track = track_result.scalars().first()
        if not db_track:
            db_track = Track(
                id=full_track_id,
                device_id=device_id,
                start_time=timestamp,
                end_time=timestamp
            )
            db.add(db_track)
        else:
            db_track.end_time = timestamp

        # Insert Violation
        db_violation = Violation(
            frame_id=frame_id,
            track_id=full_track_id,
            violation_type=track.violation_type,
            confidence=track.confidence,
            plate_number=plate_text if plate_text != "UNKNOWN" else None,
            is_validated=False,
            created_at=datetime.datetime.utcnow()
        )
        db.add(db_violation)
        await db.flush()

        # Insert Evidence
        db_evidence = Evidence(
            violation_id=db_violation.id,
            original_frame_url=ev_rec["original_frame_url"],
            annotated_frame_url=ev_rec["annotated_frame_url"],
            vehicle_crop_url=ev_rec["vehicle_crop_url"],
            plate_crop_url=ev_rec["plate_crop_url"],
            metadata_json=ev_rec["metadata_json"],
            created_at=datetime.datetime.utcnow()
        )
        db.add(db_evidence)
        await db.commit()

        # Push Alert Notification
        await notification_service.notify_violation({
            "violation_type": track.violation_type,
            "plate_number": plate_text if plate_text != "UNKNOWN" else None,
            "confidence": track.confidence
        })

        track.database_saved = True
        track.violation_completed = True
        track.violation_state = "DATABASE_WRITE"
        logger.info(f"Successfully finalized and inserted single violation record for track {full_track_id} to database.")

    def _associate_objects(
        self, 
        tracks: List[TrackState], 
        objects: List[Dict[str, Any]], 
        threshold: float = 0.35, 
        expand_y: float = 0.0,
        obj_type: str = "rider"
    ) -> Tuple[Dict[int, Dict[str, Any]], Dict[int, float]]:
        """
        Robust bipartite spatial and historical association engine.
        Combines bounding box containment, center proximity, and historical tracking continuity.
        """
        matched = {}
        matched_scores = {}
        used_objects = set()
        
        candidates = []
        for t_idx, track in enumerate(tracks):
            ty1, tx1, ty2, tx2 = track.motorcycle_bbox
            tcx = (tx1 + tx2) / 2.0
            (ty1 + ty2) / 2.0
            t_width = max(1e-4, tx2 - tx1)
            t_height = max(1e-4, ty2 - ty1)
            ty2_exp = ty2 + expand_y * t_height
            
            last_box = track.last_rider_box if obj_type == "rider" else track.last_plate_box
            
            for o_idx, obj in enumerate(objects):
                if o_idx in used_objects:
                    continue
                oy1, ox1, oy2, ox2 = obj["box"]
                ocx = (ox1 + ox2) / 2.0
                ocy = (oy1 + oy2) / 2.0
                
                if tx1 - 0.20 * t_width <= ocx <= tx2 + 0.20 * t_width and ty1 - 0.15 * t_height <= ocy <= ty2_exp:
                    inter_y1 = max(ty1, oy1)
                    inter_x1 = max(tx1, ox1)
                    inter_y2 = min(ty2_exp, oy2)
                    inter_x2 = min(tx2, ox2)
                    
                    inter_area = max(0.0, inter_x2 - inter_x1) * max(0.0, inter_y2 - inter_y1)
                    obj_area = max(1e-5, (ox2 - ox1) * (oy2 - oy1))
                    overlap_ratio = inter_area / obj_area
                    
                    h_offset_penalty = abs(ocx - tcx) / (t_width / 2.0)
                    alignment_score = max(0.0, 1.0 - 0.5 * h_offset_penalty)
                    
                    history_bonus = 0.0
                    if last_box is not None:
                        history_iou = calculate_iou(obj["box"], last_box)
                        history_bonus = 0.3 * history_iou
                        
                    composite_score = 0.5 * overlap_ratio + 0.3 * alignment_score + history_bonus
                    
                    if overlap_ratio >= threshold or composite_score >= threshold:
                        candidates.append({
                            "track_id": track.track_id,
                            "obj_idx": o_idx,
                            "score": composite_score,
                            "obj": obj
                        })
                        
        candidates.sort(key=lambda x: x["score"], reverse=True)
        
        for cand in candidates:
            tid = cand["track_id"]
            oid = cand["obj_idx"]
            if tid not in matched and oid not in used_objects:
                matched[tid] = cand["obj"]
                matched_scores[tid] = cand["score"]
                used_objects.add(oid)
                
        return matched, matched_scores

    def _matches_rider_head(self, helmet_det: Dict[str, Any], rider_box: List[float]) -> bool:
        """
        Check if the center of the helmet lies within the top 55% of the rider box.
        """
        hy1, hx1, hy2, hx2 = helmet_det["box"]
        hcx = (hx1 + hx2) / 2.0
        hcy = (hy1 + hy2) / 2.0
        
        ry1, rx1, ry2, rx2 = rider_box
        r_height = max(ry2 - ry1, 1e-4)
        head_bottom = ry1 + r_height * 0.55
        
        return rx1 <= hcx <= rx2 and ry1 <= hcy <= head_bottom

    def _calculate_frame_quality(self, img: np.ndarray, track_box: List[float], plate_box: Optional[List[float]], detection_conf: float) -> Tuple[float, float]:
        """
        Computes multi-factor frame quality score considering Laplacian Sharpness, Brightness, Plate Area & Aspect Ratio.
        Returns: (composite_frame_score, visibility_score)
        """
        h, w = img.shape[:2]
        ymin, xmin, ymax, xmax = track_box
        y1, x1, y2, x2 = int(ymin * h), int(xmin * w), int(ymax * h), int(xmax * w)
        y1, x1 = max(0, y1), max(0, x1)
        y2, x2 = min(h, y2), min(w, x2)
        
        crop = img[y1:y2, x1:x2]
        if crop.size == 0:
            return 0.0, 0.0
            
        # 1. Motorcycle Sharpness (Variance of Laplacian)
        gray = cv2.cvtColor(crop, cv2.COLOR_BGR2GRAY)
        var = cv2.Laplacian(gray, cv2.CV_64F).var()
        sharpness_score = 1.0 if var == 0.0 else 1.0 - np.exp(-var / 150.0)
        
        # 2. Brightness / Illumination
        brightness = np.mean(gray) / 255.0
        if brightness == 0.0:
            brightness_score = 1.0
        elif brightness < 0.15:
            brightness_score = brightness / 0.15
        elif brightness > 0.85:
            brightness_score = (1.0 - brightness) / 0.15
        else:
            brightness_score = 1.0
            
        # 3. Motorcycle Visibility Score
        box_area_ratio = (ymax - ymin) * (xmax - xmin)
        visibility_score = min(1.0, box_area_ratio * 10.0) * brightness_score

        # 4. License Plate Quality Score
        plate_score = 0.05
        if plate_box:
            p_ymin, p_xmin, p_ymax, p_xmax = plate_box
            py1, px1, py2, px2 = int(p_ymin * h), int(p_xmin * w), int(p_ymax * h), int(p_xmax * w)
            py1, px1 = max(0, py1), max(0, px1)
            py2, px2 = min(h, py2), min(w, px2)
            plate_crop = img[py1:py2, px1:px2]
            if plate_crop.size > 0:
                p_gray = cv2.cvtColor(plate_crop, cv2.COLOR_BGR2GRAY)
                p_var = cv2.Laplacian(p_gray, cv2.CV_64F).var()
                p_sharpness = 1.0 if p_var == 0.0 else 1.0 - np.exp(-p_var / 150.0)
                
                p_w = max(1e-4, px2 - px1)
                p_h = max(1e-4, py2 - py1)
                aspect_ratio = p_w / p_h
                aspect_score = 1.0 if (1.5 <= aspect_ratio <= 5.0) else 0.5
                
                p_area = (p_ymax - p_ymin) * (p_xmax - p_xmin)
                area_score = min(1.0, p_area * 2000.0)
                plate_score = 1.0 + 2.0 * p_sharpness * area_score * aspect_score
                
        composite_score = float(detection_conf * sharpness_score * brightness_score * plate_score)
        return max(0.01, composite_score), float(visibility_score)

    def _preprocess_plate(self, plate_crop: np.ndarray) -> np.ndarray:
        """
        Enhance plate contrast, sharpen characters, and remove noise for high-accuracy OCR.
        """
        if len(plate_crop.shape) == 3:
            gray = cv2.cvtColor(plate_crop, cv2.COLOR_BGR2GRAY)
        else:
            gray = plate_crop.copy()
            
        clahe = cv2.createCLAHE(clipLimit=3.0, tileGridSize=(8, 8))
        gray = clahe.apply(gray)
        
        gaussian = cv2.GaussianBlur(gray, (0, 0), 3.0)
        sharpened = cv2.addWeighted(gray, 1.5, gaussian, -0.5, 0)
        denoised = cv2.fastNlMeansDenoising(sharpened, h=4)
        
        return cv2.cvtColor(denoised, cv2.COLOR_GRAY2BGR)

    def _get_crops(self, img: np.ndarray, track: TrackState) -> Tuple[Optional[np.ndarray], Optional[np.ndarray], Optional[np.ndarray], Optional[np.ndarray]]:
        """
        Get crops of the vehicle, plate, rider, and helmet.
        """
        h, w = img.shape[:2]
        
        def crop_box(box):
            if box is None:
                return None
            ymin, xmin, ymax, xmax = box
            y1, x1, y2, x2 = int(ymin * h), int(xmin * w), int(ymax * h), int(xmax * w)
            y1, x1 = max(0, y1), max(0, x1)
            y2, x2 = min(h, y2), min(w, x2)
            c = img[y1:y2, x1:x2]
            return c if c.size > 0 else None

        p_crop = crop_box(track.plate_bbox)
        r_crop = crop_box(track.rider_bbox)
        m_crop = crop_box(track.motorcycle_bbox)
        h_crop = crop_box(track.helmet_bbox)
        
        return p_crop, r_crop, m_crop, h_crop

    def _render_debug_overlay(self, img: np.ndarray, tracker: Tracker, violations: List[Dict[str, Any]]) -> np.ndarray:
        """
        Renders an informative real-time debug overlay showing Track IDs, Helmet Status,
        Plate Status, Visibility, Best Frame Scores, and Violation Decision Reasons.
        """
        overlay = img.copy()
        h, w = overlay.shape[:2]

        cv2.rectangle(overlay, (0, 0), (w, 40), (0, 0, 0), -1)
        cv2.putText(overlay, f"UNCLE CORE VISION PIPELINE | Active Tracks: {len(tracker.tracks)} | Triggered: {len(violations)}", 
                    (15, 26), cv2.FONT_HERSHEY_SIMPLEX, 0.65, (0, 255, 255), 2, cv2.LINE_AA)

        for track in tracker.tracks:
            ymin, xmin, ymax, xmax = track.motorcycle_bbox
            y1, x1, y2, x2 = int(ymin * h), int(xmin * w), int(ymax * h), int(xmax * w)

            color = (0, 0, 255) if (track.helmet_state == "violating" or track.violation_completed) else ((0, 255, 0) if track.helmet_state == "compliant" else (255, 255, 0))
            cv2.rectangle(overlay, (x1, y1), (x2, y2), color, 2)

            if track.rider_bbox:
                ry1, rx1, ry2, rx2 = track.rider_bbox
                cv2.rectangle(overlay, (int(rx1*w), int(ry1*h)), (int(rx2*w), int(ry2*h)), (255, 165, 0), 1)

            if track.plate_bbox:
                py1, px1, py2, px2 = track.plate_bbox
                cv2.rectangle(overlay, (int(px1*w), int(py1*h)), (int(px2*w), int(py2*h)), (255, 0, 255), 2)

            hud_y = max(20, y1 - 10)
            text_lines = [
                f"Track ID #{track.track_id} | Age:{track.track_age} | Vis:{track.visibility_score:.2f}",
                f"Helmet: {track.helmet_state.upper()} | Best Score: {track.best_score:.2f}",
                f"Plate: {track.plate_text or 'SEARCHING'} | Conf: {track.plate_confidence:.2f}",
                f"Reason: {track.last_rejection_reason}"
            ]

            card_h = len(text_lines) * 18 + 8
            card_w = 330
            cv2.rectangle(overlay, (x1, max(0, hud_y - card_h)), (x1 + card_w, hud_y), (15, 15, 15), -1)

            for i, line in enumerate(text_lines):
                line_y = max(15, hud_y - card_h + 16 + i * 18)
                cv2.putText(overlay, line, (x1 + 5, line_y), cv2.FONT_HERSHEY_SIMPLEX, 0.45, (255, 255, 255), 1, cv2.LINE_AA)

        return overlay

# Global live pipeline instance
live_pipeline = LivePipeline()
