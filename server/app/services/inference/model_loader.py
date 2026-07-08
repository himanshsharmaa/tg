import os
import shutil
import json
from typing import Dict, Any, List, Optional
import cv2
import numpy as np
from app.core.logger import logger

class ModelInterface:
    """
    Base interface that all models must implement.
    """
    def __init__(self, name: str, version: str, weights_path: Optional[str] = None):
        self.name = name
        self.version = version
        self.weights_path = weights_path
        self.is_loaded = False

    def load(self) -> bool:
        raise NotImplementedError

    def predict(self, frame: np.ndarray, conf_threshold: float = 0.25) -> Any:
        raise NotImplementedError

    def unload(self):
        self.is_loaded = False
        logger.info(f"Unloaded model {self.name}:{self.version}")


class ONNXModel(ModelInterface):
    """
    ONNX Runtime implementation for model loading.
    """
    def __init__(self, name: str, version: str, weights_path: Optional[str] = None):
        super().__init__(name, version, weights_path)
        self.session = None

    def load(self) -> bool:
        if not self.weights_path or not os.path.exists(self.weights_path):
            logger.error(f"Weights file not found for {self.name} at {self.weights_path}.")
            return False
        try:
            import onnxruntime as ort
            # Support GPU execution provider if available, fallback to CPU
            providers = ['CUDAExecutionProvider', 'CPUExecutionProvider']
            self.session = ort.InferenceSession(self.weights_path, providers=providers)
            self.is_loaded = True
            logger.info(f"Successfully loaded ONNX model {self.name}:{self.version} on {self.session.get_providers()}")
            return True
        except Exception as e:
            logger.error(f"Failed to load ONNX model {self.name} from {self.weights_path}: {e}")
            return False

    def predict(self, frame: np.ndarray, conf_threshold: float = 0.25) -> List[Dict[str, Any]]:

        if not self.is_loaded:
            raise RuntimeError(f"Model {self.name} is not loaded.")
        
        if self.session is None:
            raise RuntimeError(f"Model {self.name} session is not initialized.")

        # Real ONNX inference
        try:
            h, w = frame.shape[:2]
            
            # Preprocess: resize to 640x640, BGR to RGB, normalize, transpose, and expand dimensions
            input_size = 640
            img_resized = cv2.resize(frame, (input_size, input_size))
            img_rgb = cv2.cvtColor(img_resized, cv2.COLOR_BGR2RGB)
            img_transposed = img_rgb.transpose(2, 0, 1)
            input_tensor = img_transposed.astype(np.float32) / 255.0
            input_tensor = np.expand_dims(input_tensor, axis=0)
            
            input_name = self.session.get_inputs()[0].name
            outputs = self.session.run(None, {input_name: input_tensor})
            output = outputs[0]  # shape: [1, num_channels, 8400]
            
            predictions = output[0]  # shape: [num_channels, 8400]
            num_channels, num_boxes = predictions.shape
            
            # Parse class names from model metadata if not already done
            if not hasattr(self, "class_names"):
                self.class_names = {}
                try:
                    meta = self.session.get_modelmeta()
                    custom_metadata = meta.custom_metadata_map
                    if 'names' in custom_metadata:
                        import ast
                        self.class_names = ast.literal_eval(custom_metadata['names'])
                except Exception as e:
                    logger.warning(f"Failed to parse class names from model metadata for {self.name}: {e}")
            
            # Default fallback if class names couldn't be parsed
            if not self.class_names:
                if num_channels == 6:
                    self.class_names = {0: 'double-riders', 1: 'single-rider'}
                elif num_channels == 9:
                    self.class_names = {0: 'numberPlate', 1: 'faceWithNoHelmet', 2: 'faceWithGoodHelmet', 3: 'faceWithBadHelmet', 4: 'rider'}
                else:
                    self.class_names = {i: f"class_{i}" for i in range(num_channels - 4)}
            
            confidences = []
            class_ids = []
            conf_threshold = float(conf_threshold)

            
            x_centers = predictions[0, :]
            y_centers = predictions[1, :]
            widths = predictions[2, :]
            heights = predictions[3, :]
            scores_matrix = predictions[4:, :]
            
            # Vectorized class detection
            class_indices = np.argmax(scores_matrix, axis=0)
            confidences_array = scores_matrix[class_indices, np.arange(num_boxes)]
            
            valid_indices = np.where(confidences_array >= conf_threshold)[0]

            
            pixel_boxes = []
            for idx in valid_indices:
                x_c = x_centers[idx]
                y_c = y_centers[idx]
                width = widths[idx]
                height = heights[idx]
                
                # Convert center-based box coordinates to pixel x_min, y_min, w, h
                x_min = (x_c - width / 2.0) / input_size * w
                y_min = (y_c - height / 2.0) / input_size * h
                box_w = width / input_size * w
                box_h = height / input_size * h
                
                pixel_boxes.append([int(x_min), int(y_min), int(box_w), int(box_h)])
                confidences.append(float(confidences_array[idx]))
                class_ids.append(int(class_indices[idx]))
                
            indices = []
            if len(pixel_boxes) > 0:
                # Group box indices by class ID to run class-specific NMS
                class_to_indices = {}
                for i, class_id in enumerate(class_ids):
                    if class_id not in class_to_indices:
                        class_to_indices[class_id] = []
                    class_to_indices[class_id].append(i)
                
                for class_id, idxs in class_to_indices.items():
                    class_boxes = [pixel_boxes[i] for i in idxs]
                    class_confs = [confidences[i] for i in idxs]
                    class_nms_indices = cv2.dnn.NMSBoxes(
                        class_boxes, class_confs, score_threshold=conf_threshold, nms_threshold=0.45
                    )
                    if len(class_nms_indices) > 0:
                        class_nms_indices = np.array(class_nms_indices).flatten().tolist()
                        for c_idx in class_nms_indices:
                            indices.append(idxs[c_idx])
            
            final_detections = []
            for idx in indices:
                class_id = class_ids[idx]
                class_name = self.class_names.get(class_id, f"class_{class_id}")
                confidence = confidences[idx]
                
                x_min, y_min, box_w, box_h = pixel_boxes[idx]
                x_max = x_min + box_w
                y_max = y_min + box_h
                
                ymin_norm = float(np.clip(y_min / h, 0.0, 1.0))
                xmin_norm = float(np.clip(x_min / w, 0.0, 1.0))
                ymax_norm = float(np.clip(y_max / h, 0.0, 1.0))
                xmax_norm = float(np.clip(x_max / w, 0.0, 1.0))
                
                norm_box = [ymin_norm, xmin_norm, ymax_norm, xmax_norm]
                
                # Class mapping logic to standard classes expected by violation/tracking engine
                if class_name == "single-rider":
                    final_detections.append({
                        "class_name": "motorcycle",
                        "confidence": confidence,
                        "box": norm_box
                    })
                    rider_box = [
                        ymin_norm,
                        float(np.clip(xmin_norm + 0.1 * (xmax_norm - xmin_norm), 0.0, 1.0)),
                        float(np.clip(ymin_norm + 0.7 * (ymax_norm - ymin_norm), 0.0, 1.0)),
                        float(np.clip(xmin_norm + 0.9 * (xmax_norm - xmin_norm), 0.0, 1.0))
                    ]
                    final_detections.append({
                        "class_name": "rider",
                        "confidence": confidence,
                        "box": rider_box
                    })
                elif class_name == "double-riders":
                    final_detections.append({
                        "class_name": "motorcycle",
                        "confidence": confidence,
                        "box": norm_box
                    })
                    box_w_norm = xmax_norm - xmin_norm
                    box_h_norm = ymax_norm - ymin_norm
                    
                    rider1_box = [
                        ymin_norm,
                        float(np.clip(xmin_norm + 0.05 * box_w_norm, 0.0, 1.0)),
                        float(np.clip(ymin_norm + 0.7 * box_h_norm, 0.0, 1.0)),
                        float(np.clip(xmin_norm + 0.65 * box_w_norm, 0.0, 1.0))
                    ]
                    rider2_box = [
                        float(np.clip(ymin_norm + 0.05 * box_h_norm, 0.0, 1.0)),
                        float(np.clip(xmin_norm + 0.35 * box_w_norm, 0.0, 1.0)),
                        float(np.clip(ymin_norm + 0.75 * box_h_norm, 0.0, 1.0)),
                        float(np.clip(xmin_norm + 0.95 * box_w_norm, 0.0, 1.0))
                    ]
                    final_detections.append({
                        "class_name": "rider",
                        "confidence": confidence,
                        "box": rider1_box
                    })
                    final_detections.append({
                        "class_name": "rider",
                        "confidence": confidence,
                        "box": rider2_box
                    })
                elif class_name in ("triple-riders", "triple_riders", "triple-riding", "triple rider", "triple_rider"):
                    final_detections.append({
                        "class_name": "motorcycle",
                        "confidence": confidence,
                        "box": norm_box
                    })
                    box_w_norm = xmax_norm - xmin_norm
                    box_h_norm = ymax_norm - ymin_norm

                    rider1_box = [
                        ymin_norm,
                        float(np.clip(xmin_norm + 0.04 * box_w_norm, 0.0, 1.0)),
                        float(np.clip(ymin_norm + 0.68 * box_h_norm, 0.0, 1.0)),
                        float(np.clip(xmin_norm + 0.38 * box_w_norm, 0.0, 1.0)),
                    ]
                    rider2_box = [
                        float(np.clip(ymin_norm + 0.02 * box_h_norm, 0.0, 1.0)),
                        float(np.clip(xmin_norm + 0.31 * box_w_norm, 0.0, 1.0)),
                        float(np.clip(ymin_norm + 0.75 * box_h_norm, 0.0, 1.0)),
                        float(np.clip(xmin_norm + 0.68 * box_w_norm, 0.0, 1.0)),
                    ]
                    rider3_box = [
                        float(np.clip(ymin_norm + 0.04 * box_h_norm, 0.0, 1.0)),
                        float(np.clip(xmin_norm + 0.62 * box_w_norm, 0.0, 1.0)),
                        float(np.clip(ymin_norm + 0.78 * box_h_norm, 0.0, 1.0)),
                        float(np.clip(xmin_norm + 0.96 * box_w_norm, 0.0, 1.0)),
                    ]
                    final_detections.append({
                        "class_name": "rider",
                        "confidence": confidence,
                        "box": rider1_box
                    })
                    final_detections.append({
                        "class_name": "rider",
                        "confidence": confidence,
                        "box": rider2_box
                    })
                    final_detections.append({
                        "class_name": "rider",
                        "confidence": confidence,
                        "box": rider3_box
                    })
                elif class_name in ("numberPlate", "license_plate", "licence"):
                    final_detections.append({
                        "class_name": "license_plate",
                        "confidence": confidence,
                        "box": norm_box
                    })
                elif class_name in ("faceWithGoodHelmet", "faceWithBadHelmet", "helmet", "With Helmet"):
                    final_detections.append({
                        "class_name": "helmet",
                        "confidence": confidence,
                        "box": norm_box
                    })
                elif class_name in ("faceWithNoHelmet", "Without Helmet", "no_helmet"):
                    final_detections.append({
                        "class_name": "no_helmet",
                        "confidence": confidence,
                        "box": norm_box
                    })
                elif class_name == "rider":
                    final_detections.append({
                        "class_name": "motorcycle",
                        "confidence": confidence,
                        "box": norm_box
                    })
                    final_detections.append({
                        "class_name": "rider",
                        "confidence": confidence,
                        "box": norm_box
                    })
                else:
                    final_detections.append({
                        "class_name": class_name,
                        "confidence": confidence,
                        "box": norm_box
                    })
            return final_detections
        except Exception as e:
            logger.error(f"ONNX inference failed: {e}")
            import traceback
            logger.error(traceback.format_exc())
            return []


MODEL_CLASSES = {
    "onnx": ONNXModel
}


class ModelLoader:
    """
    Dynamic Loader that manages active model instances, handles versioning, and performs hot swapping.
    """
    def __init__(self, config_path: str = "storage/models_config.json", models_dir: str = "storage/models"):
        self.config_path = config_path
        self.models_dir = models_dir
        self.registry: Dict[str, ModelInterface] = {}
        self.active_model_key: Optional[str] = None
        os.makedirs(self.models_dir, exist_ok=True)
        self._auto_setup_weights()
        self.load_configuration()

    def _auto_setup_weights(self):
        """
        Check for raw weights in server root and copy them to storage/models if needed.
        """
        final_onnx_source = "final_model.onnx"
        target_path = os.path.join(self.models_dir, "final_model.onnx")
        src_final = os.path.join("server", "storage", "final_model.onnx")
        alt_final = os.path.join(os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__)))), "storage", "final_model.onnx")

        if not os.path.exists(target_path):
            try:
                if os.path.exists(final_onnx_source):
                    shutil.copy(final_onnx_source, target_path)
                    logger.info(f"Copied {final_onnx_source} to {target_path}")
                elif os.path.exists(src_final):
                    shutil.copy(src_final, target_path)
                    logger.info(f"Copied {src_final} to {target_path}")
                elif os.path.exists(alt_final):
                    shutil.copy(alt_final, target_path)
                    logger.info(f"Copied {alt_final} to {target_path}")
            except Exception as e:
                logger.error(f"Failed to copy final_model.onnx: {e}")

    def load_configuration(self):
        """
        Load model configurations from JSON and register/load active model.
        """
        if not os.path.exists(self.config_path):
            logger.error(f"Models configuration file not found at {self.config_path}")
            return

        try:
            with open(self.config_path, "r") as f:
                config = json.load(f)
            
            self.active_model_key = config.get("active_model")
            models_list = config.get("models", [])

            for m_info in models_list:
                m_key = m_info["key"]
                m_type = m_info.get("type", "onnx")
                m_name = m_info.get("name", m_key)
                m_version = m_info.get("version", "1.0.0")
                m_weights = m_info.get("weights_path")

                model_cls = MODEL_CLASSES.get(m_type)
                if not model_cls:
                    logger.error(f"Unsupported model type '{m_type}' for model key '{m_key}'")
                    continue

                model_instance = model_cls(
                    name=m_name,
                    version=m_version,
                    weights_path=m_weights
                )
                self.register_model(m_key, model_instance)

        except Exception as e:
            logger.error(f"Failed to load model configurations: {e}")

    def register_model(self, model_key: str, model: ModelInterface):
        self.registry[model_key] = model
        # Load the model eagerly
        success = model.load()
        if success:
            logger.info(f"Registered and loaded model: {model_key} (v{model.version})")
        else:
            logger.error(f"Failed to load registered model: {model_key}")

    def get_model(self, model_key: str) -> Optional[ModelInterface]:
        return self.registry.get(model_key)

    def get_active_model(self) -> Optional[ModelInterface]:
        if not self.active_model_key:
            return None
        return self.registry.get(self.active_model_key)

    def hot_swap_model(self, model_key: str, new_model: ModelInterface) -> bool:
        """
        Hot-swap an active model with a new version without halting the server.
        """
        logger.info(f"Initiating hot-swap for {model_key} to version {new_model.version}")
        # Try loading new model first
        if not new_model.load():
            logger.error(f"Hot-swap aborted: New model {model_key} failed to load.")
            return False
        
        # Unload old model and replace
        old_model = self.registry.get(model_key)
        if old_model:
            old_model.unload()
            
        self.registry[model_key] = new_model
        logger.info(f"Hot-swap complete. {model_key} is now on version {new_model.version}")
        return True

# Initialize global model loader
model_loader = ModelLoader()
