import os
import cv2
import sys
import glob
import time

# Add server directory to path to import app module
sys.path.append(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))

from app.services.inference.model_loader import model_loader
from app.services.ocr.ocr_service import ocr_service

# Path inside docker container
TRAIN_IMAGES_DIR = "/app/storage/train_images"
OUTPUT_REPORT = "/app/storage/bulk_ocr_results.md"

def run_bulk_ocr():
    print("Initializing YOLO model and Tesseract OCR...")
    active_model = model_loader.get_active_model()
    if not active_model:
        print("Error: Could not load active YOLO model.")
        return
        
    image_files = glob.glob(os.path.join(TRAIN_IMAGES_DIR, "*.jpg"))
    print(f"Found {len(image_files)} images to process.")
    
    results = []
    
    start_time = time.time()
    for idx, img_path in enumerate(sorted(image_files)):
        filename = os.path.basename(img_path)
        img = cv2.imread(img_path)
        if img is None:
            print(f"Skipping unreadable image: {filename}")
            continue
            
        height, width = img.shape[:2]
        
        # Run YOLO inference
        detections = active_model.predict(img)
        
        # Filter license plate detections
        plates = [d for d in detections if d["class_name"] == "license_plate"]
        
        img_results = []
        for p_idx, plate_det in enumerate(plates):
            # Coordinates are normalized [ymin, xmin, ymax, xmax]
            ymin, xmin, ymax, xmax = plate_det["box"]
            y1 = int(ymin * height)
            x1 = int(xmin * width)
            y2 = int(ymax * height)
            x2 = int(xmax * width)
            
            # Clamp coordinates to image boundaries
            y1, x1 = max(0, y1), max(0, x1)
            y2, x2 = min(height, y2), min(width, x2)
            
            if (y2 - y1) <= 0 or (x2 - x1) <= 0:
                continue
                
            plate_crop = img[y1:y2, x1:x2]
            
            # Resize and run OCR
            preprocessed_plate = cv2.resize(plate_crop, (150, 50))
            txt, conf = ocr_service.extract_plate_text(preprocessed_plate)
            
            img_results.append({
                "box": [y1, x1, y2, x2],
                "confidence": plate_det["confidence"],
                "text": txt or "None",
                "ocr_conf": conf
            })
            
        results.append({
            "filename": filename,
            "plates": img_results
        })
        
        if (idx + 1) % 25 == 0 or (idx + 1) == len(image_files):
            print(f"Processed {idx + 1}/{len(image_files)} images...")
            
    # Compile the Markdown report
    with open(OUTPUT_REPORT, "w", encoding="utf-8") as f:
        f.write("# Roboflow Train Dataset - Bulk OCR Extraction Report\n\n")
        f.write(f"Processed **{len(results)}** images in **{time.time() - start_time:.2f}** seconds.\n\n")
        f.write("| Image Filename | BBoxes Detected | Extracted Plate Texts | OCR Confidence |\n")
        f.write("| :--- | :--- | :--- | :--- |\n")
        
        for r in results:
            if not r["plates"]:
                f.write(f"| {r['filename']} | *No Plate Detected* | - | - |\n")
            else:
                boxes_str = "<br>".join(f"`{p['box']}` (conf: {p['confidence']:.2f})" for p in r["plates"])
                texts_str = "<br>".join(f"**`{p['text']}`**" for p in r["plates"])
                confs_str = "<br>".join(f"{p['ocr_conf']:.2f}" for p in r["plates"])
                f.write(f"| {r['filename']} | {boxes_str} | {texts_str} | {confs_str} |\n")
                
    print(f"Completed! Bulk OCR results report saved successfully at: {OUTPUT_REPORT}")

if __name__ == "__main__":
    run_bulk_ocr()
