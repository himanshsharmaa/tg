"""
Deep model benchmark: run actual inference on a real video frame
to measure speed, output quality, and best fit for the UNCLE pipeline.
"""
import onnxruntime as ort
import cv2
import numpy as np
import time
import ast
import os

VIDEO_PATH = r"20220824144307_0060.mp4"
CONF_THRESHOLD = 0.25

def load_model(path, label):
    if not os.path.exists(path):
        return None, label, "NOT FOUND"
    try:
        sess = ort.InferenceSession(path, providers=['CPUExecutionProvider'])
        meta = sess.get_modelmeta()
        class_names = {}
        if 'names' in meta.custom_metadata_map:
            try:
                class_names = ast.literal_eval(meta.custom_metadata_map['names'])
            except Exception:
                pass
        return sess, label, class_names
    except Exception as e:
        return None, label, str(e)

def preprocess(frame):
    img = cv2.resize(frame, (640, 640))
    img = cv2.cvtColor(img, cv2.COLOR_BGR2RGB)
    img = img.transpose(2, 0, 1).astype(np.float32) / 255.0
    return np.expand_dims(img, 0)

def postprocess(output, class_names, frame_h, frame_w, conf=0.25):
    # output shape: [num_channels, 8400] — already squeezed from [1, num_channels, 8400]
    pred = output  # shape [num_channels, 8400]
    if pred.ndim == 3:
        pred = pred[0]  # squeeze batch dim if still present
    num_ch, num_boxes = pred.shape
    scores_matrix = pred[4:, :]
    class_idx = np.argmax(scores_matrix, axis=0)
    confidences = scores_matrix[class_idx, np.arange(num_boxes)]
    valid = np.where(confidences >= conf)[0]

    detections = []
    for idx in valid:
        cid = class_idx[idx]
        cname = class_names.get(int(cid), f"cls_{cid}")
        conf_val = float(confidences[idx])
        xc, yc, w, h = pred[0,idx], pred[1,idx], pred[2,idx], pred[3,idx]
        x1 = int((xc - w/2) / 640 * frame_w)
        y1 = int((yc - h/2) / 640 * frame_h)
        x2 = int((xc + w/2) / 640 * frame_w)
        y2 = int((yc + h/2) / 640 * frame_h)
        detections.append({
            'class': cname, 'conf': round(conf_val, 3),
            'box': [x1, y1, x2, y2]
        })
    return detections

# ─── Extract a representative frame from the video ───────────────
cap = cv2.VideoCapture(VIDEO_PATH)
total_frames = int(cap.get(cv2.CAP_PROP_FRAME_COUNT))
fps = cap.get(cv2.CAP_PROP_FPS)
w = int(cap.get(cv2.CAP_PROP_FRAME_WIDTH))
h = int(cap.get(cv2.CAP_PROP_FRAME_HEIGHT))
print(f"\nVideo: {VIDEO_PATH}")
print(f"  Frames: {total_frames}  FPS: {fps:.1f}  Resolution: {w}x{h}")

# Sample 5 frames spread across the video for a robust benchmark
sample_indices = [int(total_frames * p) for p in [0.1, 0.25, 0.5, 0.65, 0.8]]
frames = []
for fi in sample_indices:
    cap.set(cv2.CAP_PROP_POS_FRAMES, fi)
    ret, frame = cap.read()
    if ret:
        frames.append(frame)
cap.release()
print(f"  Sampled {len(frames)} frames for benchmarking.\n")

# ─── Models to benchmark ─────────────────────────────────────────
MODELS = [
    ('storage/models/final_model.onnx',        'Final Model (42.7MB) — plate+helmet+face'),
]

SEP = '=' * 70
results = []

for path, label in MODELS:
    print(SEP)
    print(f"MODEL: {label}")
    print(f"Path : {path}")

    sess, _, class_names = load_model(path, label)
    if sess is None:
        print(f"  ERROR: {class_names}")
        continue

    size_mb = round(os.path.getsize(path) / 1024 / 1024, 2)

    # Warm-up pass
    dummy = np.random.rand(1,3,640,640).astype(np.float32)
    inp_name = sess.get_inputs()[0].name
    sess.run(None, {inp_name: dummy})

    # Benchmark on all sampled frames
    latencies = []
    all_detections = []
    for frame in frames:
        tensor = preprocess(frame)
        t0 = time.perf_counter()
        out = sess.run(None, {inp_name: tensor})
        latency = (time.perf_counter() - t0) * 1000
        latencies.append(latency)
        dets = postprocess(out[0], class_names, frame.shape[0], frame.shape[1], CONF_THRESHOLD)
        all_detections.extend(dets)

    avg_ms = round(np.mean(latencies), 1)
    max_ms = round(np.max(latencies), 1)
    min_ms = round(np.min(latencies), 1)

    # Count detections by class
    class_counts = {}
    for d in all_detections:
        class_counts[d['class']] = class_counts.get(d['class'], 0) + 1
    total_dets = len(all_detections)
    avg_dets = round(total_dets / len(frames), 1)

    print(f"  Size     : {size_mb} MB")
    print(f"  Classes  : {list(class_names.values()) if isinstance(class_names,dict) else class_names}")
    print(f"  Speed    : avg={avg_ms}ms  min={min_ms}ms  max={max_ms}ms  (target < 100ms for 10fps)")
    print(f"  Max FPS  : ~{round(1000/avg_ms, 1)}")
    print(f"  Detections per frame (conf>={CONF_THRESHOLD}): {avg_dets}")
    print(f"  Class breakdown (5 frames total): {class_counts}")

    results.append({
        'label': label,
        'path': path,
        'size_mb': size_mb,
        'class_names': class_names,
        'avg_ms': avg_ms,
        'fps': round(1000/avg_ms, 1),
        'avg_dets': avg_dets,
        'class_counts': class_counts,
    })

# ─── RECOMMENDATION ──────────────────────────────────────────────
print(f"\n{SEP}")
print("ANALYSIS SUMMARY & BEST-FIT RECOMMENDATION")
print(SEP)
for r in results:
    viability = "✅" if r['avg_ms'] < 150 else "⚠️ SLOW"
    print(f"{viability}  {r['label']}")
    print(f"      Speed: {r['avg_ms']}ms ({r['fps']} FPS)  |  Avg detections/frame: {r['avg_dets']}")
    print(f"      Classes: {list(r['class_names'].values()) if isinstance(r['class_names'],dict) else r['class_names']}")
    print()
print(SEP)
