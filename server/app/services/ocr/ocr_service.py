import re
from typing import List, Optional, Tuple
import cv2
import numpy as np
from app.core.logger import logger

# Indian state codes list
INDIAN_STATE_CODES = {
    "AP", "AR", "AS", "BR", "CG", "GA", "GJ", "HR", "HP", "JH", "KA", "KL", "MP", "MH",
    "MN", "ML", "MZ", "NL", "OD", "PB", "RJ", "SK", "TN", "TS", "TR", "UP", "UK", "WB",
    "AN", "CH", "DN", "DD", "DL", "LD", "PY", "JK", "LA"
}

# Standard patterns:
# MH02AB1234, DL3CBA1234, DL10C1234, etc.
PLATE_REGEXES = [
    re.compile(r"^([A-Z]{2})([0-9]{2})([A-Z]{1,2})([0-9]{4})$"),  # Standard: State Code + District Code + Letters + 4 digits
    re.compile(r"^([A-Z]{2})([0-9]{1,2})([A-Z]{1,3})([0-9]{4})$"),  # Flexible standard
    re.compile(r"^BH([0-9]{2})([A-Z]{1,2})([0-9]{4})$")            # Bharat Series: e.g. 21BH1234AA
]

class OCRService:
    LETTER_TO_DIGIT = {"O": "0", "I": "1", "Z": "2", "S": "5", "G": "6", "B": "8", "T": "7", "Q": "0"}
    DIGIT_TO_LETTER = {"0": "O", "1": "I", "2": "Z", "5": "S", "6": "G", "8": "B", "7": "T"}

    def __init__(self):
        self.ocr = None
        self._initialize_ocr_libraries()

    def _initialize_ocr_libraries(self):
        """
        Attempts to initialize PaddleOCR.
        """
        try:
            # pyrefly: ignore [missing-import]
            from paddleocr import PaddleOCR
            # Initialize PaddleOCR CPU version, lang='en', and disable console logging of paddleocr
            import logging
            logging.getLogger("ppocr").setLevel(logging.WARNING)
            self.ocr = PaddleOCR(use_angle_cls=False, lang='en')
            logger.info("PaddleOCR successfully initialized.")
        except Exception as e:
            logger.warning(
                f"OCR disabled: PaddleOCR is not available: {e}. "
                "Ensure paddleocr is installed."
            )

    def _advanced_preprocess(self, plate_crop: np.ndarray) -> List[np.ndarray]:
        """
        Generates high-contrast preprocessed candidate images optimized for Tesseract OCR.
        """
        candidates = []
        try:
            # 1. Grayscale Conversion
            if len(plate_crop.shape) == 3:
                gray = cv2.cvtColor(plate_crop, cv2.COLOR_BGR2GRAY)
            else:
                gray = plate_crop.copy()

            # 2. Resize to a standardized height (120 pixels) maintaining aspect ratio
            h, w = gray.shape[:2]
            target_h = 120
            target_w = int(w * (target_h / h))
            # Use Lanczos interpolation which is superior for upscaling small images without introducing cubic ringing artifacts
            resized = cv2.resize(gray, (target_w, target_h), interpolation=cv2.INTER_LANCZOS4)

            # --- Candidate 1: Simple Otsu Threshold (No Denoising/CLAHE - Best for small/low-res crops to preserve character strokes) ---
            _, thresh_simple = cv2.threshold(resized, 0, 255, cv2.THRESH_BINARY + cv2.THRESH_OTSU)
            border_s = np.concatenate([thresh_simple[0, :], thresh_simple[-1, :], thresh_simple[:, 0], thresh_simple[:, -1]])
            if np.mean(border_s) < 127:
                thresh_simple = cv2.bitwise_not(thresh_simple)
            padded_simple = cv2.copyMakeBorder(thresh_simple, 15, 15, 15, 15, cv2.BORDER_CONSTANT, value=255)
            candidates.append(padded_simple)

            # --- Candidate 2: CLAHE + Otsu Threshold (Lighting Correction) ---
            clip_lim = 1.5 if h < 50 else 2.5
            grid_sz = (4, 4) if h < 50 else (8, 8)
            clahe = cv2.createCLAHE(clipLimit=clip_lim, tileGridSize=grid_sz)
            enhanced = clahe.apply(resized)
            _, thresh_clahe = cv2.threshold(enhanced, 0, 255, cv2.THRESH_BINARY + cv2.THRESH_OTSU)
            
            border_c = np.concatenate([thresh_clahe[0, :], thresh_clahe[-1, :], thresh_clahe[:, 0], thresh_clahe[:, -1]])
            if np.mean(border_c) < 127:
                thresh_clahe = cv2.bitwise_not(thresh_clahe)
                
            padded_clahe = cv2.copyMakeBorder(thresh_clahe, 15, 15, 15, 15, cv2.BORDER_CONSTANT, value=255)
            candidates.append(padded_clahe)

            # --- Candidate 3: Gentle Bilateral Filter + CLAHE + Adaptive Gaussian ---
            d_param = 5 if h < 50 else 7
            sig_color = 30 if h < 50 else 50
            denoised = cv2.bilateralFilter(resized, d=d_param, sigmaColor=sig_color, sigmaSpace=sig_color)
            enhanced_ad = clahe.apply(denoised)
            
            thresh_adaptive = cv2.adaptiveThreshold(
                enhanced_ad, 255, cv2.ADAPTIVE_THRESH_GAUSSIAN_C, cv2.THRESH_BINARY, 11, 2
            )
            border_a = np.concatenate([thresh_adaptive[0, :], thresh_adaptive[-1, :], thresh_adaptive[:, 0], thresh_adaptive[:, -1]])
            if np.mean(border_a) < 127:
                thresh_adaptive = cv2.bitwise_not(thresh_adaptive)
                
            padded_adaptive = cv2.copyMakeBorder(thresh_adaptive, 15, 15, 15, 15, cv2.BORDER_CONSTANT, value=255)
            candidates.append(padded_adaptive)

        except Exception as e:
            logger.warning(f"Advanced OCR preprocessing failed: {e}. Falling back to basic crop.")
            try:
                if len(plate_crop.shape) == 3:
                    gray = cv2.cvtColor(plate_crop, cv2.COLOR_BGR2GRAY)
                else:
                    gray = plate_crop.copy()
                _, thresh = cv2.threshold(gray, 0, 255, cv2.THRESH_BINARY + cv2.THRESH_OTSU)
                candidates.append(thresh)
            except Exception:
                candidates.append(plate_crop)

        return candidates

    def extract_plate_text(self, plate_crop: np.ndarray) -> Tuple[Optional[str], float]:
        """
        Extract text from a cropped image of a license plate.
        Returns: (plate_text, confidence_score)
        """
        if plate_crop is None or plate_crop.size == 0:
            return None, 0.0

        if not self.ocr:
            logger.warning("OCR: PaddleOCR engine not initialized. Cannot extract plate text.")
            return None, 0.0

        # Try raw crop first (deep learning models love color), then fall back to preprocessed variants
        candidates = [plate_crop] + self._advanced_preprocess(plate_crop)
        best_cleaned_text = ""
        best_formatted_text = ""
        best_confidence = 0.0
        is_best_valid = False

        # Determine if it's likely a multi-line plate based on aspect ratio
        h, w = plate_crop.shape[:2]
        is_multi_line = (w / h) < 2.5

        for processed_crop in candidates:
            try:
                # PaddleOCR expects color image (BGR)
                if len(processed_crop.shape) == 2 or processed_crop.shape[2] == 1:
                    processed_crop_color = cv2.cvtColor(processed_crop, cv2.COLOR_GRAY2BGR)
                else:
                    processed_crop_color = processed_crop

                raw_text = ""
                confidence = 0.0
                is_valid = False
                formatted_text = ""
                cleaned_text = ""

                # For single-line plates, try det=False (raw recognition) first
                if not is_multi_line:
                    results = self.ocr.ocr(processed_crop_color, det=False, cls=False)
                    if results and results[0]:
                        raw_text, confidence = results[0][0]
                        cleaned_text = self._clean_text(raw_text)
                        is_valid, formatted_text = self.validate_indian_plate(cleaned_text)

                # If it's multi-line, or det=False failed for single-line, use det=True
                if is_multi_line or not is_valid:
                    results_det = self.ocr.ocr(processed_crop_color, det=True, cls=False)
                    if results_det and results_det[0]:
                        blocks = []
                        for item in results_det[0]:
                            if isinstance(item, list) and len(item) == 2:
                                box, (text, conf) = item
                                blocks.append((box, text, conf))
                        
                        if blocks:
                            # Sort blocks primarily by y_center
                            blocks_sorted = sorted(blocks, key=lambda b: sum(pt[1] for pt in b[0]) / 4)
                            lines = []
                            current_line = []
                            last_y_center = None
                            
                            for box, text, conf in blocks_sorted:
                                y_center = sum(pt[1] for pt in box) / 4
                                h = max(pt[1] for pt in box) - min(pt[1] for pt in box)
                                tolerance = h * 0.5
                                
                                if last_y_center is None:
                                    current_line.append((box, text, conf))
                                    last_y_center = y_center
                                elif abs(y_center - last_y_center) < tolerance:
                                    current_line.append((box, text, conf))
                                else:
                                    current_line_sorted = sorted(current_line, key=lambda b: sum(pt[0] for pt in b[0]) / 4)
                                    lines.append(current_line_sorted)
                                    current_line = [(box, text, conf)]
                                    last_y_center = y_center
                                    
                            if current_line:
                                current_line_sorted = sorted(current_line, key=lambda b: sum(pt[0] for pt in b[0]) / 4)
                                lines.append(current_line_sorted)
                                
                            full_text = ""
                            total_conf = 0.0
                            count = 0
                            for line in lines:
                                for box, text, conf in line:
                                    full_text += text
                                    total_conf += conf
                                    count += 1
                                    
                            if count > 0:
                                cleaned_text_det = self._clean_text(full_text)
                                is_valid_det, formatted_text_det = self.validate_indian_plate(cleaned_text_det)
                                if is_valid_det or not is_valid:
                                    cleaned_text = cleaned_text_det
                                    is_valid = is_valid_det
                                    formatted_text = formatted_text_det
                                    confidence = total_conf / count

                # Prioritize valid plates, or fall back to highest confidence candidate
                if is_valid and not is_best_valid:
                    is_best_valid = True
                    best_cleaned_text = cleaned_text
                    best_formatted_text = formatted_text
                    best_confidence = confidence
                elif is_valid and is_best_valid:
                    if confidence > best_confidence:
                        best_cleaned_text = cleaned_text
                        best_formatted_text = formatted_text
                        best_confidence = confidence
                elif not is_best_valid:
                    if confidence > best_confidence or not best_cleaned_text:
                        best_cleaned_text = cleaned_text
                        best_formatted_text = formatted_text
                        best_confidence = confidence

            except Exception as e:
                logger.error(f"PaddleOCR extraction failed on candidate: {e}")

        if is_best_valid:
            logger.info(f"Successfully recognized and validated license plate: {best_formatted_text} (conf: {best_confidence:.2f})")
            return best_formatted_text, best_confidence
        else:
            logger.debug(f"OCR extracted plate '{best_cleaned_text}' failed formatting validation. Returning raw characters.")
            return best_cleaned_text if len(best_cleaned_text) >= 1 else None, best_confidence * 0.5

    def validate_indian_plate(self, text: str) -> Tuple[bool, str]:
        """
        Validate whether the text matches Indian License Plate format.
        Returns: (is_valid, formatted_text)
        """
        text = text.upper().strip()
        # Remove any non-alphanumeric chars
        text = re.sub(r"[^A-Z0-9]", "", text)

        # Check State Code Prefix
        if len(text) < 4:
            return False, text

        # Check if first 2 characters are a valid state code
        state_code = text[:2]
        is_bh = len(text) >= 4 and text[2:4] == "BH" and text[:2].isdigit()
        
        if not is_bh and state_code not in INDIAN_STATE_CODES and text[:2] != "BH":
            # Might be OCR typo like 'I' instead of '1', etc., let's do a quick validation
            return False, text

        # Attempt to match against known plate formats
        for regex in PLATE_REGEXES:
            match = regex.match(text)
            if match:
                return True, text

        # If it doesn't match standard regex, but looks close (length 9 or 10, start with state code or BH)
        if 8 <= len(text) <= 10 and (is_bh or state_code in INDIAN_STATE_CODES or text[:2] == "BH"):
            return True, text

        return False, text

    def _clean_text(self, text: str) -> str:
        """
        Removes special symbols and spaces. Standardizes OCR character confusion.
        """
        # Convert to upper
        t = text.upper().strip()
        # Remove whitespace and punctuation
        t = re.sub(r"\s+", "", t)
        t = re.sub(r"[^A-Z0-9]", "", t)
        
        # Determine if BH plate format: YY BH #### XX (length 10)
        # Check if characters 2 and 3 look like BH:
        if len(t) == 10:
            c2 = self.DIGIT_TO_LETTER.get(t[2], t[2])
            c3 = self.DIGIT_TO_LETTER.get(t[3], t[3])
            if c2 == 'B' and c3 == 'H':
                char_list = list(t)
                # YY (0, 1): digits
                char_list[0] = self.LETTER_TO_DIGIT.get(char_list[0], char_list[0])
                char_list[1] = self.LETTER_TO_DIGIT.get(char_list[1], char_list[1])
                # BH (2, 3): letters
                char_list[2] = 'B'
                char_list[3] = 'H'
                # #### (4, 5, 6, 7): digits
                for i in range(4, 8):
                    char_list[i] = self.LETTER_TO_DIGIT.get(char_list[i], char_list[i])
                # XX (8, 9): letters
                char_list[8] = self.DIGIT_TO_LETTER.get(char_list[8], char_list[8])
                char_list[9] = self.DIGIT_TO_LETTER.get(char_list[9], char_list[9])
                return "".join(char_list)

        # Standard Indian plates:
        # If length is 10: state (2 letters) + district (2 digits) + unique (2 letters) + sequential (4 digits)
        # e.g., DL10CA1234
        if len(t) == 10:
            char_list = list(t)
            # State code (0, 1): letters
            char_list[0] = self.DIGIT_TO_LETTER.get(char_list[0], char_list[0])
            char_list[1] = self.DIGIT_TO_LETTER.get(char_list[1], char_list[1])
            # District code (2, 3): digits
            char_list[2] = self.LETTER_TO_DIGIT.get(char_list[2], char_list[2])
            char_list[3] = self.LETTER_TO_DIGIT.get(char_list[3], char_list[3])
            # Unique letters (4, 5): letters
            char_list[4] = self.DIGIT_TO_LETTER.get(char_list[4], char_list[4])
            char_list[5] = self.DIGIT_TO_LETTER.get(char_list[5], char_list[5])
            # Sequential (6, 7, 8, 9): digits
            for i in range(6, 10):
                char_list[i] = self.LETTER_TO_DIGIT.get(char_list[i], char_list[i])
            return "".join(char_list)
            
        # If length is 9: state (2 letters) + district (2 digits) + unique (1 letter) + sequential (4 digits)
        # OR state (2 letters) + district (1 digit) + unique (2 letters) + sequential (4 digits)
        elif len(t) == 9:
            char_list = list(t)
            # State code (0, 1): letters
            char_list[0] = self.DIGIT_TO_LETTER.get(char_list[0], char_list[0])
            char_list[1] = self.DIGIT_TO_LETTER.get(char_list[1], char_list[1])
            
            # Determine if index 3 is digit or letter.
            idx3_is_digit_like = char_list[3].isdigit() or char_list[3] in self.LETTER_TO_DIGIT
            idx4_is_letter_like = not char_list[4].isdigit() or char_list[4] in self.DIGIT_TO_LETTER
            
            if idx3_is_digit_like and idx4_is_letter_like:
                # District (2, 3) = digits, Unique (4) = letter
                char_list[2] = self.LETTER_TO_DIGIT.get(char_list[2], char_list[2])
                char_list[3] = self.LETTER_TO_DIGIT.get(char_list[3], char_list[3])
                char_list[4] = self.DIGIT_TO_LETTER.get(char_list[4], char_list[4])
            else:
                # District (2) = digit, Unique (3, 4) = letters
                char_list[2] = self.LETTER_TO_DIGIT.get(char_list[2], char_list[2])
                char_list[3] = self.DIGIT_TO_LETTER.get(char_list[3], char_list[3])
                char_list[4] = self.DIGIT_TO_LETTER.get(char_list[4], char_list[4])
            
            # Sequential (5, 6, 7, 8): digits
            for i in range(5, 9):
                char_list[i] = self.LETTER_TO_DIGIT.get(char_list[i], char_list[i])
            return "".join(char_list)
            
        # If length is 8: state (2 letters) + district (1 digit) + unique (1 letter) + sequential (4 digits)
        # e.g., DL3C1234
        elif len(t) == 8:
            char_list = list(t)
            # State code (0, 1): letters
            char_list[0] = self.DIGIT_TO_LETTER.get(char_list[0], char_list[0])
            char_list[1] = self.DIGIT_TO_LETTER.get(char_list[1], char_list[1])
            # District (2): digit
            char_list[2] = self.LETTER_TO_DIGIT.get(char_list[2], char_list[2])
            # Unique (3): letter
            char_list[3] = self.DIGIT_TO_LETTER.get(char_list[3], char_list[3])
            # Sequential (4, 5, 6, 7): digits
            for i in range(4, 8):
                char_list[i] = self.LETTER_TO_DIGIT.get(char_list[i], char_list[i])
            return "".join(char_list)
            
        return t

    def _generate_simulated_plate_text(self) -> Tuple[str, float]:
        """
        Generates simulated plates for test environments.
        """
        import random
        state = random.choice(list(INDIAN_STATE_CODES))
        dist = f"{random.randint(1, 99):02d}"
        chars = "".join(random.choice("ABCDEFGHIJKLMNOPQRSTUVWXYZ") for _ in range(2))
        digits = f"{random.randint(1000, 9999)}"
        return f"{state}{dist}{chars}{digits}", 0.96

# Global OCR service instance
ocr_service = OCRService()
