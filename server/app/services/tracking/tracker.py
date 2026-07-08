import numpy as np
import datetime
import math
from typing import List, Dict, Any
from app.core.logger import logger

def expand_box(box: List[float], scale: float = 2.0) -> List[float]:
    """
    Expand a bounding box [ymin, xmin, ymax, xmax] around its center by a scale factor.
    """
    ymin, xmin, ymax, xmax = box
    h = ymax - ymin
    w = xmax - xmin
    cy = (ymin + ymax) / 2.0
    cx = (xmin + xmax) / 2.0
    new_h = h * scale
    new_w = w * scale
    return [
        cy - new_h / 2.0,
        cx - new_w / 2.0,
        cy + new_h / 2.0,
        cx + new_w / 2.0
    ]

def calculate_iou(box1: List[float], box2: List[float]) -> float:
    """
    Calculate Intersection over Union (IoU) of two bounding boxes [ymin, xmin, ymax, xmax].
    """
    ymin1, xmin1, ymax1, xmax1 = box1
    ymin2, xmin2, ymax2, xmax2 = box2

    ymin_inter = max(ymin1, ymin2)
    xmin_inter = max(xmin1, xmin2)
    ymax_inter = min(ymax1, ymax2)
    xmax_inter = min(xmax1, xmax2)

    inter_w = max(0.0, xmax_inter - xmin_inter)
    inter_h = max(0.0, ymax_inter - ymin_inter)
    intersection_area = inter_w * inter_h

    area1 = (xmax1 - xmin1) * (ymax1 - ymin1)
    area2 = (xmax2 - xmin2) * (ymax2 - ymin2)
    union_area = area1 + area2 - intersection_area

    return intersection_area / union_area if union_area > 0.0 else 0.0


class KalmanFilter:
    """
    Kalman filter tracking bounding boxes in normalized space.
    State representation: [cx, cy, w, h, v_cx, v_cy, v_w, v_h]
    """
    def __init__(self, bbox: List[float]):
        ymin, xmin, ymax, xmax = bbox
        w = max(1e-3, xmax - xmin)
        h = max(1e-3, ymax - ymin)
        cx = xmin + w / 2.0
        cy = ymin + h / 2.0
        
        self.x = np.array([cx, cy, w, h, 0, 0, 0, 0], dtype=np.float32)
        
        self.F = np.eye(8, dtype=np.float32)
        for i in range(4):
            self.F[i, i + 4] = 1.0
            
        self.H = np.zeros((4, 8), dtype=np.float32)
        for i in range(4):
            self.H[i, i] = 1.0
            
        self.P = np.eye(8, dtype=np.float32) * 10.0
        self.P[4:, 4:] *= 10.0
        
        self.Q = np.eye(8, dtype=np.float32) * 0.01
        self.Q[4:, 4:] *= 0.1
        
        self.R = np.eye(4, dtype=np.float32) * 0.1

    def predict(self) -> List[float]:
        self.x = np.dot(self.F, self.x)
        self.P = np.dot(np.dot(self.F, self.P), self.F.T) + self.Q
        return self.get_bbox()

    def update(self, bbox: List[float]):
        ymin, xmin, ymax, xmax = bbox
        w = max(1e-3, xmax - xmin)
        h = max(1e-3, ymax - ymin)
        cx = xmin + w / 2.0
        cy = ymin + h / 2.0
        z = np.array([cx, cy, w, h], dtype=np.float32)
        
        y = z - np.dot(self.H, self.x)
        S = np.dot(np.dot(self.H, self.P), self.H.T) + self.R
        K = np.dot(np.dot(self.P, self.H.T), np.linalg.inv(S))
        
        self.x = self.x + np.dot(K, y)
        I = np.eye(8, dtype=np.float32)  # noqa: E741
        self.P = np.dot(I - np.dot(K, self.H), self.P)

    def get_bbox(self) -> List[float]:
        cx, cy, w, h = self.x[:4]
        w = max(1e-4, w)
        h = max(1e-4, h)
        xmin = float(cx - w / 2.0)
        ymin = float(cy - h / 2.0)
        xmax = float(cx + w / 2.0)
        ymax = float(cy + h / 2.0)
        return [ymin, xmin, ymax, xmax]


class TrackState:
    """
    Maintains the state of a single tracked object (Motorcycle/Vehicle)
    representing the absolute source of truth across its lifetime.
    """
    def __init__(self, track_id: int, bbox: List[float], class_name: str, confidence: float):
        self.track_id = track_id
        self.created_at = datetime.datetime.utcnow()
        self.updated_at = datetime.datetime.utcnow()
        self.status = "NEW"
        
        # Latest frame bounding box states
        self.motorcycle_bbox = bbox
        self.rider_bbox = None
        self.helmet_bbox = None
        self.plate_bbox = None
        self.face_bbox = None
        
        self.class_name = class_name
        self.confidence = confidence
        self.confidence_history = [confidence]
        self.visibility_score = 0.0
        
        # Telemetry
        self.speed = 0.0
        self.gps = None
        self.heading = None
        self.distance_estimate = None
        
        # Association confidence & history
        self.rider_association_confidence = 0.0
        self.plate_association_confidence = 0.0
        self.last_rider_box = None
        self.last_plate_box = None
        
        # Tracking metrics
        self.track_age = 1
        self.lost_frames = 0
        self.time_since_update = 0
        
        # Kalman filter
        self.kf = KalmanFilter(bbox)
        
        # Frame and quality buffers (RAM only)
        self.frame_history = []
        self.max_history_size = 60
        
        # Best frame records
        self.best_frame = None
        self.best_score = 0.0
        self.best_frames_history = []
        self.best_plate_crop = None
        self.best_rider_crop = None
        self.best_vehicle_crop = None
        self.best_helmet_crop = None
        
        # OCR records
        self.plate_candidates = []
        self.ocr_history = []
        self.plate_text = None
        self.plate_confidence = 0.0
        self.last_ocr_age = 0
        self.plate_locked = False
        
        # State indicators & One Rider = One Violation rule
        self.helmet_state = "unknown"
        self.violation_type = None
        self.violation_state = "NEW"
        self.evidence_generated = False
        self.database_saved = False
        self.violation_completed = False
        self.last_rejection_reason = "Tracking initializing"

    def update(self, bbox: List[float], confidence: float, class_name: str = None):
        self.motorcycle_bbox = bbox
        self.confidence = confidence
        if not hasattr(self, "confidence_history"):
            self.confidence_history = []
        self.confidence_history.append(confidence)
        if len(self.confidence_history) > self.max_history_size:
            self.confidence_history.pop(0)
        self.track_age += 1
        self.lost_frames = 0
        self.time_since_update = 0
        self.updated_at = datetime.datetime.utcnow()
        if class_name is not None:
            self.class_name = class_name
        self.kf.update(bbox)

    def predict(self) -> List[float]:
        self.time_since_update += 1
        return self.kf.predict()


class Tracker:
    """
    ByteTrack-style Multi-Object Tracker utilizing Kalman filtering
    and bipartite greedy assignment.
    """
    def __init__(self, iou_threshold: float = 0.2, max_lost_frames: int = 30):
        self.iou_threshold = iou_threshold
        self.max_lost_frames = max_lost_frames
        self.next_track_id = 1
        self.tracks: List[TrackState] = []
        self.finished_tracks: List[TrackState] = []

    def update(self, detections: List[Dict[str, Any]]) -> List[Dict[str, Any]]:
        """
        ByteTrack-style association.
        Matches active tracks with new detections based on Kalman predictions.
        """
        self.finished_tracks.clear()
        
        # 1. Predict track positions
        for track in self.tracks:
            track.predict()

        # 2. Filter trackable vehicle detections
        trackable_classes = ["motorcycle", "bicycle", "car", "truck"]
        trackable_dets = [d for d in detections if d["class_name"] in trackable_classes]
        other_dets = [d for d in detections if d["class_name"] not in trackable_classes]

        # Split detections by confidence threshold
        high_conf_thresh = 0.35
        high_dets = [d for d in trackable_dets if d["confidence"] >= high_conf_thresh]
        low_dets = [d for d in trackable_dets if d["confidence"] < high_conf_thresh and d["confidence"] >= 0.1]

        # 3. Step 1: Match active tracks with high-confidence detections
        matched_high_dets = []
        unmatched_tracks = list(range(len(self.tracks)))
        unmatched_high_dets = list(range(len(high_dets)))

        if len(self.tracks) > 0 and len(high_dets) > 0:
            iou_matrix = np.zeros((len(self.tracks), len(high_dets)))
            for t_idx, track in enumerate(self.tracks):
                tb = track.kf.get_bbox()
                t_cy, t_cx = (tb[0] + tb[2]) / 2.0, (tb[1] + tb[3]) / 2.0
                t_diag = max(1e-4, math.sqrt((tb[2] - tb[0])**2 + (tb[3] - tb[1])**2))
                for d_idx, det in enumerate(high_dets):
                    is_compatible = (
                        track.class_name == det["class_name"] or
                        (track.class_name in ["motorcycle", "bicycle"] and det["class_name"] in ["motorcycle", "bicycle"]) or
                        (track.class_name in ["car", "truck"] and det["class_name"] in ["car", "truck"])
                    )
                    if is_compatible:
                        iou = calculate_iou(tb, det["box"])
                        db = det["box"]
                        d_cy, d_cx = (db[0] + db[2]) / 2.0, (db[1] + db[3]) / 2.0
                        center_dist = math.sqrt((t_cy - d_cy)**2 + (t_cx - d_cx)**2) / t_diag
                        dist_score = max(0.0, 1.0 - center_dist)
                        # Composite match score: 70% IoU + 30% center proximity
                        iou_matrix[t_idx, d_idx] = 0.7 * iou + 0.3 * dist_score if iou > 0.05 else 0.0

            while True:
                max_iou = np.max(iou_matrix)
                if max_iou < self.iou_threshold:
                    break
                t_idx, d_idx = np.unravel_index(np.argmax(iou_matrix), iou_matrix.shape)
                
                self.tracks[t_idx].update(high_dets[d_idx]["box"], high_dets[d_idx]["confidence"], high_dets[d_idx]["class_name"])
                high_dets[d_idx]["track_id"] = self.tracks[t_idx].track_id
                matched_high_dets.append(high_dets[d_idx])
                
                iou_matrix[t_idx, :] = -1.0
                iou_matrix[:, d_idx] = -1.0
                
                if t_idx in unmatched_tracks:
                    unmatched_tracks.remove(t_idx)
                if d_idx in unmatched_high_dets:
                    unmatched_high_dets.remove(d_idx)

        # 4. Step 2: Match remaining unmatched tracks with low-confidence detections
        matched_low_dets = []
        unmatched_low_dets = list(range(len(low_dets)))

        if len(unmatched_tracks) > 0 and len(low_dets) > 0:
            iou_matrix = np.zeros((len(unmatched_tracks), len(low_dets)))
            for i, t_idx in enumerate(unmatched_tracks):
                track = self.tracks[t_idx]
                tb = track.kf.get_bbox()
                t_cy, t_cx = (tb[0] + tb[2]) / 2.0, (tb[1] + tb[3]) / 2.0
                t_diag = max(1e-4, math.sqrt((tb[2] - tb[0])**2 + (tb[3] - tb[1])**2))
                for d_idx, det in enumerate(low_dets):
                    is_compatible = (
                        track.class_name == det["class_name"] or
                        (track.class_name in ["motorcycle", "bicycle"] and det["class_name"] in ["motorcycle", "bicycle"]) or
                        (track.class_name in ["car", "truck"] and det["class_name"] in ["car", "truck"])
                    )
                    if is_compatible:
                        iou = calculate_iou(tb, det["box"])
                        db = det["box"]
                        d_cy, d_cx = (db[0] + db[2]) / 2.0, (db[1] + db[3]) / 2.0
                        center_dist = math.sqrt((t_cy - d_cy)**2 + (t_cx - d_cx)**2) / t_diag
                        dist_score = max(0.0, 1.0 - center_dist)
                        iou_matrix[i, d_idx] = 0.7 * iou + 0.3 * dist_score if iou > 0.05 else 0.0

            while True:
                max_iou = np.max(iou_matrix)
                if max_iou < self.iou_threshold:
                    break
                i, d_idx = np.unravel_index(np.argmax(iou_matrix), iou_matrix.shape)
                t_idx = unmatched_tracks[i]
                
                self.tracks[t_idx].update(low_dets[d_idx]["box"], low_dets[d_idx]["confidence"], low_dets[d_idx]["class_name"])
                low_dets[d_idx]["track_id"] = self.tracks[t_idx].track_id
                matched_low_dets.append(low_dets[d_idx])
                
                iou_matrix[i, :] = -1.0
                iou_matrix[:, d_idx] = -1.0
                
                unmatched_tracks.remove(t_idx)
                if d_idx in unmatched_low_dets:
                    unmatched_low_dets.remove(d_idx)

        # 5. Handle remaining unmatched tracks (aging / lost tracks)
        remaining_tracks = []
        for t_idx in range(len(self.tracks)):
            if t_idx in unmatched_tracks:
                self.tracks[t_idx].lost_frames += 1
                self.tracks[t_idx].status = "LOST"
                
                if self.tracks[t_idx].lost_frames > self.max_lost_frames:
                    self.tracks[t_idx].status = "FINISHED"
                    self.finished_tracks.append(self.tracks[t_idx])
                    logger.info(f"Track {self.tracks[t_idx].track_id} finalized and finished (exceeded max lost frames).")
                else:
                    remaining_tracks.append(self.tracks[t_idx])
            else:
                self.tracks[t_idx].status = "TRACKING"
                remaining_tracks.append(self.tracks[t_idx])

        # 6. Create new tracks for unmatched high-confidence detections
        for d_idx in unmatched_high_dets:
            det = high_dets[d_idx]
            new_track = TrackState(
                track_id=self.next_track_id,
                bbox=det["box"],
                class_name=det["class_name"],
                confidence=det["confidence"]
            )
            self.next_track_id += 1
            remaining_tracks.append(new_track)
            det["track_id"] = new_track.track_id
            matched_high_dets.append(det)

        self.tracks = remaining_tracks

        # Return all updated detections for the current frame
        return matched_high_dets + matched_low_dets + other_dets
