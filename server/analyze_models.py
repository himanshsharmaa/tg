import onnxruntime as ort
import os
import ast

all_model_files = {
    'storage/models/final_model.onnx':       'Final Model  (plate_rider_no_helmet_model)',
}

results = []

for path, label in all_model_files.items():
    if not os.path.exists(path):
        results.append({'label': label, 'path': path, 'exists': False})
        continue

    size_mb = os.path.getsize(path) / (1024 * 1024)

    try:
        sess = ort.InferenceSession(path, providers=['CPUExecutionProvider'])
        meta = sess.get_modelmeta()
        custom = meta.custom_metadata_map

        inp = sess.get_inputs()[0]
        out = sess.get_outputs()[0]

        class_names = {}
        if 'names' in custom:
            try:
                class_names = ast.literal_eval(custom['names'])
            except Exception:
                class_names = custom['names']

        results.append({
            'label': label,
            'path': path,
            'exists': True,
            'size_mb': round(size_mb, 2),
            'input_shape': inp.shape,
            'input_dtype': inp.type,
            'output_shape': out.shape,
            'class_names': class_names,
            'num_classes': len(class_names) if isinstance(class_names, dict) else 'unknown',
            'description': meta.description,
            'version': meta.version,
        })
    except Exception as e:
        results.append({
            'label': label,
            'path': path,
            'exists': True,
            'size_mb': round(size_mb, 2),
            'error': str(e),
        })

SEP = '=' * 65
for r in results:
    print(SEP)
    print(f"MODEL : {r['label']}")
    print(f"Path  : {r['path']}")
    if not r.get('exists'):
        print("  [NOT FOUND]")
        continue
    print(f"Size  : {r.get('size_mb', '?')} MB")
    if 'error' in r:
        print(f"ERROR : {r['error']}")
        continue
    print(f"Input : shape={r['input_shape']}  dtype={r.get('input_dtype','')}")
    print(f"Output: shape={r['output_shape']}")
    print(f"Classes ({r['num_classes']}): {r['class_names']}")
    if r.get('description'):
        print(f"Desc  : {r['description']}")
print(SEP)
