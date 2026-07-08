import cv2
import pytesseract
import os
import numpy as np

img_path = "/app/storage/last_plate_crop.jpg"
if not os.path.exists(img_path):
    img_path = r"C:\Users\rajay\ASTR AI\TafficGaurd\server\storage\last_plate_crop.jpg"

print("Image path:", img_path)
img = cv2.imread(img_path)
if img is None:
    print("Failed to read image")
    exit(1)

# Preprocessing variations
gray = cv2.cvtColor(img, cv2.COLOR_BGR2GRAY)
_, otsu = cv2.threshold(gray, 0, 255, cv2.THRESH_BINARY + cv2.THRESH_OTSU)

variations = {
    "Original BGR": img,
    "Grayscale": gray,
    "Otsu Thresh": otsu,
    "Otsu Thresh Inverted": cv2.bitwise_not(otsu),
    "Resized 3x Grayscale": cv2.resize(gray, (0, 0), fx=3, fy=3, interpolation=cv2.INTER_CUBIC),
    "Resized 3x Otsu": cv2.resize(otsu, (0, 0), fx=3, fy=3, interpolation=cv2.INTER_NEAREST),
}

for name, var in variations.items():
    print(f"\n--- VARIATION: {name} ---")
    for psm in [3, 4, 6, 8, 11, 12, 13]:
        config = f"--psm {psm} -c tessedit_char_whitelist=ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789"
        txt = pytesseract.image_to_string(var, config=config).strip()
        txt = txt.replace("\n", " ")
        if txt:
            print(f"  PSM {psm}: {repr(txt)}")
