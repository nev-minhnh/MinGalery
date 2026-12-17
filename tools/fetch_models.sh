#!/usr/bin/env bash
# Downloads the on-device AI models into app/src/main/assets/models (run by CI).
set -euo pipefail
OUT=app/src/main/assets/models
mkdir -p "$OUT"
# MI-GAN inpainting pipeline (MIT) — object eraser
curl -sfL -o "$OUT/migan.onnx" https://huggingface.co/andraniksargsyan/migan/resolve/main/migan_pipeline_v2.onnx
# Depth Anything V2 Small, int8 (Apache-2.0) — Portrait Glow, background blur
curl -sfL -o "$OUT/depth.onnx" https://huggingface.co/onnx-community/depth-anything-v2-small/resolve/main/onnx/model_quantized.onnx
# Real-ESRGAN general x4v3 (BSD-3) — exported to ONNX here
pip install -q torch --index-url https://download.pytorch.org/whl/cpu
pip install -q onnx
curl -sfL -o /tmp/esrgan.pth https://github.com/xinntao/Real-ESRGAN/releases/download/v0.2.5.0/realesr-general-x4v3.pth
python tools/export_esrgan.py /tmp/esrgan.pth "$OUT/esrgan.onnx"
ls -la "$OUT"
