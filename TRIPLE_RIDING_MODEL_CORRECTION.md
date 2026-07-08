# Triple Riding Model Correction

## Correction

The triple-riding model should **not** turn off real-time scanning.
It should run as part of the same live WebSocket detection pipeline, alongside helmet and plate detection.

## What Was Corrected

- Added a dedicated `Triple Riding` violation evaluator.
- Registered the evaluator in the backend violation engine.
- Extended the ONNX class mapping so `triple-riders` style model output is interpreted correctly.
- Kept the camera and WebSocket upload flow continuous.

## Suggested Model Names

- `uncle_license_plate_ocr_model`
- `uncle_triple_riding_detector`

These names match the UNCLE / TrafficGuard naming style already used in the repository.

## Working Status

Verified on the backend:

- The FastAPI app responds on `http://127.0.0.1:8000`
- `/metrics` returns `200`
- `/docs` returns `200`
- The new triple-riding rule test passes

### Test Result

```text
3 passed, 6 deselected
```

## Notes

- The live scan loop remains active.
- Triple-riding detection now behaves as an additional violation type instead of a scan-stopping mode switch.
- The backend still uses the existing WebSocket camera stream, so live processing continues while the new model is evaluated.
