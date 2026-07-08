from __future__ import annotations

from abc import ABC, abstractmethod
from typing import Any, Dict, List, Optional


Box = List[float]
Detection = Dict[str, Any]


class ViolationEvaluator(ABC):
    rule_key: str
    name: str

    @abstractmethod
    def evaluate(
        self,
        detections: List[Detection],
        telemetry: Dict[str, Any],
        rule_config: Dict[str, Any],
    ) -> List[Dict[str, Any]]:
        raise NotImplementedError


class TripleRidingEvaluator(ViolationEvaluator):
    rule_key = "triple_riding"
    name = "Triple Riding"

    TRIPLE_RIDING_CLASSES = {
        "triple_riding",
        "triple_rider",
        "triple_riders",
        "triple-riding",
        "triple-rider",
        "triple-riders",
    }

    def evaluate(
        self,
        detections: List[Detection],
        telemetry: Dict[str, Any],
        rule_config: Dict[str, Any],
        **kwargs
    ) -> List[Dict[str, Any]]:
        threshold = float(rule_config.get("confidence_threshold", 0.70))
        min_riders = int(rule_config.get("min_riders", 3))

        # Prefer explicit model output if the detector already emits a triple-riding class.
        explicit_hits = [
            d for d in detections
            if self._class_key(d) in self.TRIPLE_RIDING_CLASSES and self._confidence(d) >= threshold
        ]
        if explicit_hits:
            return [
                {
                    "type": self.name,
                    "confidence": self._confidence(hit),
                    "track_id": hit.get("track_id"),
                    "box": self._box(hit),
                    "metadata": {
                        "rider_count": min_riders,
                    },
                }
                for hit in explicit_hits
            ]

        motorcycles = [
            d for d in detections
            if self._class_key(d) == "motorcycle" and self._confidence(d) >= threshold
        ]
        riders = [
            d for d in detections
            if self._class_key(d) == "rider" and self._confidence(d) >= threshold
        ]

        violations: List[Dict[str, Any]] = []
        for bike in motorcycles:
            bike_box = self._box(bike)
            if bike_box is None:
                continue

            associated_riders = [
                rider for rider in riders
                if self._matches_bike(rider, bike_box)
            ]

            if len(associated_riders) >= min_riders:
                violations.append({
                    "type": self.name,
                    "confidence": max(self._confidence(bike), max(self._confidence(r) for r in associated_riders)),
                    "track_id": bike.get("track_id"),
                    "box": bike_box,
                    "metadata": {
                        "rider_count": len(associated_riders),
                    },
                })

        return violations

    def _matches_bike(self, detection: Detection, bike_box: Box) -> bool:
        det_box = self._box(detection)
        if det_box is None:
            return False

        center_y = (det_box[0] + det_box[2]) / 2.0
        center_x = (det_box[1] + det_box[3]) / 2.0
        bike_top, bike_left, bike_bottom, bike_right = bike_box
        bike_height = max(bike_bottom - bike_top, 0.0001)
        bike_width = max(bike_right - bike_left, 0.0001)

        within_bounds = (
            bike_left - 0.10 * bike_width <= center_x <= bike_right + 0.10 * bike_width
            and bike_top - 0.05 * bike_height <= center_y <= bike_bottom + 0.20 * bike_height
        )
        return within_bounds or self._iou(det_box, bike_box) >= 0.08

    @staticmethod
    def _class_key(detection: Detection) -> str:
        return str(detection.get("class_name", "")).replace("-", "_").replace(" ", "_").lower()

    @staticmethod
    def _confidence(detection: Optional[Detection]) -> float:
        if not detection:
            return 0.0
        return float(detection.get("confidence", 0.0) or 0.0)

    @staticmethod
    def _box(detection: Detection) -> Optional[Box]:
        box = detection.get("box")
        if not isinstance(box, list) or len(box) != 4:
            return None
        return [float(v) for v in box]

    @staticmethod
    def _iou(a: Box, b: Box) -> float:
        y1 = max(a[0], b[0])
        x1 = max(a[1], b[1])
        y2 = min(a[2], b[2])
        x2 = min(a[3], b[3])
        intersection = max(0.0, y2 - y1) * max(0.0, x2 - x1)
        if intersection == 0.0:
            return 0.0
        area_a = max(0.0, a[2] - a[0]) * max(0.0, a[3] - a[1])
        area_b = max(0.0, b[2] - b[0]) * max(0.0, b[3] - b[1])
        union = area_a + area_b - intersection
        return intersection / union if union > 0.0 else 0.0


class NoHelmetEvaluator(ViolationEvaluator):
    rule_key = "no_helmet"
    name = "No Helmet"

    HELMET_CLASSES = {
        "helmet",
        "goodhelmet",
        "badhelmet",
        "facewithgoodhelmet",
        "facewithbadhelmet",
        "face_with_good_helmet",
        "face_with_bad_helmet",
    }
    NO_HELMET_CLASSES = {
        "no_helmet",
        "without_helmet",
        "facewithnohelmet",
        "face_with_no_helmet",
    }

    def evaluate(
        self,
        detections: List[Detection],
        telemetry: Dict[str, Any],
        rule_config: Dict[str, Any],
        **kwargs
    ) -> List[Dict[str, Any]]:
        threshold = float(rule_config.get("confidence_threshold", 0.80))
        trigger_on_missing_helmet = bool(rule_config.get("trigger_on_missing_helmet", False))

        tracker = kwargs.get("tracker")
        if tracker is not None:
            # Track-centric evaluation: inspect active track violation states
            violations = []
            for track in tracker.tracks:
                if track.class_name not in ["motorcycle", "rider"]:
                    continue
                if track.violation_completed or track.violation_state in ["NO_HELMET_CONFIRMED", "PLATE_CONFIRMED", "BEST_FRAME_READY", "OCR_COMPLETE", "EVIDENCE_READY", "DATABASE_WRITE"]:
                    violations.append({
                        "type": self.name,
                        "confidence": track.confidence,
                        "track_id": track.track_id,
                        "box": track.motorcycle_bbox,
                        "metadata": {
                            "plate_box": track.plate_bbox,
                            "distance": track.distance_estimate
                        }
                    })
            return violations

        # Fallback to frame-based logic (for compatibility and standalone unit tests)
        riders = [d for d in detections if self._class_key(d) == "rider" and self._confidence(d) >= threshold]
        helmets = [d for d in detections if self._class_key(d) in self.HELMET_CLASSES and self._confidence(d) >= threshold]
        no_helmets = [d for d in detections if self._class_key(d) in self.NO_HELMET_CLASSES and self._confidence(d) >= threshold]
        license_plates = [d for d in detections if self._class_key(d) in ("license_plate", "numberplate", "licence") and self._confidence(d) >= 0.35]

        # Distance configuration
        distance_filter_enabled = bool(rule_config.get("distance_filter_enabled", True))
        min_distance = float(rule_config.get("min_distance_meters", 3.0))
        max_distance = float(rule_config.get("max_distance_meters", 8.0))
        calibration_constant = float(rule_config.get("camera_calibration_constant", 1.75))

        # Perform greedy bipartite matching between riders and plates
        # to guarantee unique associations and prevent plate stealing.
        candidate_matches = []
        for r_idx, rider in enumerate(riders):
            rider_box = self._box(rider)
            if rider_box is None:
                continue
            r_ymin, r_xmin, r_ymax, r_xmax = rider_box
            rider_center_x = (r_xmin + r_xmax) / 2.0
            
            for p_idx, plate in enumerate(license_plates):
                plate_box = self._box(plate)
                if plate_box is None:
                    continue
                p_ymin, p_xmin, p_ymax, p_xmax = plate_box
                plate_center_x = (p_xmin + p_xmax) / 2.0
                
                # Check horizontal alignment
                if r_xmin - 0.05 <= plate_center_x <= r_xmax + 0.05:
                    # Check vertical alignment (below head, within or close below rider box)
                    if r_ymin <= p_ymin <= r_ymax + (r_ymax - r_ymin) * 1.0:
                        iou_val = self._iou(plate_box, rider_box)
                        score = iou_val if iou_val > 0 else (1.0 - abs(plate_center_x - rider_center_x))
                        candidate_matches.append({
                            "rider_idx": r_idx,
                            "plate_idx": p_idx,
                            "score": score,
                            "plate": plate
                        })

        # Sort candidates by score descending
        candidate_matches.sort(key=lambda x: x["score"], reverse=True)
        
        matched_riders = {}  # r_idx -> plate
        used_plates = set()
        for match in candidate_matches:
            r_idx = match["rider_idx"]
            p_idx = match["plate_idx"]
            if r_idx not in matched_riders and p_idx not in used_plates:
                matched_riders[r_idx] = match["plate"]
                used_plates.add(p_idx)

        violations: List[Dict[str, Any]] = []
        for r_idx, rider in enumerate(riders):
            rider_box = self._box(rider)
            if rider_box is None:
                continue

            # Calculate distance based on rider box height
            distance_val = None
            if distance_filter_enabled:
                r_ymin, r_xmin, r_ymax, r_xmax = rider_box
                rider_height = r_ymax - r_ymin
                if rider_height > 0:
                    distance_val = calibration_constant / rider_height
                    # Skip if outside range
                    if not (min_distance <= distance_val <= max_distance):
                        from app.core.logger import logger
                        logger.info(f"Skipping rider with estimated distance {distance_val:.2f}m (outside {min_distance}-{max_distance}m)")
                        continue

            # 1. Check if rider is compliant (wearing helmet)
            if any(self._matches_rider(helmet, rider_box) for helmet in helmets):
                continue

            # 2. Detect same rider's no helmet status
            explicit_no_helmet = next(
                (det for det in no_helmets if self._matches_rider(det, rider_box)),
                None,
            )
            if explicit_no_helmet is None and not trigger_on_missing_helmet:
                continue

            # 3. Get matched plate
            matched_plate = matched_riders.get(r_idx)

            confidence = self._confidence(explicit_no_helmet) if explicit_no_helmet else self._confidence(rider)

            violations.append({
                "type": self.name,
                "confidence": confidence,
                "track_id": rider.get("track_id"),
                "box": rider_box,
                "metadata": {
                    "plate_box": self._box(matched_plate) if matched_plate else None,
                    "distance": distance_val
                }
            })

        return violations

    def _matches_rider(self, detection: Detection, rider_box: Box) -> bool:
        detection_box = self._box(detection)
        if detection_box is None:
            return False

        center_y = (detection_box[0] + detection_box[2]) / 2.0
        center_x = (detection_box[1] + detection_box[3]) / 2.0
        rider_top, rider_left, rider_bottom, rider_right = rider_box
        rider_height = max(rider_bottom - rider_top, 0.0001)
        head_bottom = rider_top + rider_height * 0.55

        if rider_left <= center_x <= rider_right and rider_top <= center_y <= head_bottom:
            return True

        # Tightened IoU from 0.05 to 0.20 to prevent cross-association of adjacent riders
        return self._iou(detection_box, rider_box) >= 0.20

    @staticmethod
    def _class_key(detection: Detection) -> str:
        return str(detection.get("class_name", "")).replace("-", "_").replace(" ", "_").lower()

    @staticmethod
    def _confidence(detection: Optional[Detection]) -> float:
        if not detection:
            return 0.0
        return float(detection.get("confidence", 0.0) or 0.0)

    @staticmethod
    def _box(detection: Detection) -> Optional[Box]:
        box = detection.get("box")
        if not isinstance(box, list) or len(box) != 4:
            return None
        return [float(v) for v in box]

    @staticmethod
    def _iou(a: Box, b: Box) -> float:
        y1 = max(a[0], b[0])
        x1 = max(a[1], b[1])
        y2 = min(a[2], b[2])
        x2 = min(a[3], b[3])
        intersection = max(0.0, y2 - y1) * max(0.0, x2 - x1)
        if intersection == 0.0:
            return 0.0
        area_a = max(0.0, a[2] - a[0]) * max(0.0, a[3] - a[1])
        area_b = max(0.0, b[2] - b[0]) * max(0.0, b[3] - b[1])
        union = area_a + area_b - intersection
        return intersection / union if union > 0.0 else 0.0
