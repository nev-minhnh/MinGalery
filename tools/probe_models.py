import os, subprocess, numpy as np
import onnxruntime as ort

def note(msg): print(f"::notice::{msg}", flush=True)

URLS = {
 "migan": "https://huggingface.co/andraniksargsyan/migan/resolve/main/migan_pipeline_v2.onnx",
 "lama": "https://huggingface.co/Carve/LaMa-ONNX/resolve/main/lama_fp32.onnx",
 "depth_q": "https://huggingface.co/onnx-community/depth-anything-v2-small/resolve/main/onnx/model_quantized.onnx",
 "depth_fp16": "https://huggingface.co/onnx-community/depth-anything-v2-small/resolve/main/onnx/model_fp16.onnx",
 "esrgan_qc": "https://huggingface.co/qualcomm/Real-ESRGAN-General-x4v3/resolve/main/Real-ESRGAN-General-x4v3.onnx",
 "esrgan_pth": "https://github.com/xinntao/Real-ESRGAN/releases/download/v0.2.5.0/realesr-general-x4v3.pth",
 "selfie": "https://storage.googleapis.com/mediapipe-models/image_segmenter/selfie_segmenter/float16/latest/selfie_segmenter.tflite",
 "selfie_mc": "https://storage.googleapis.com/mediapipe-models/image_segmenter/selfie_multiclass_256x256/float32/latest/selfie_multiclass_256x256.tflite",
 "facelm": "https://storage.googleapis.com/mediapipe-models/face_landmarker/face_landmarker/float16/latest/face_landmarker.task",
 "deeplab": "https://storage.googleapis.com/mediapipe-models/image_segmenter/deeplab_v3/float32/latest/deeplab_v3.tflite",
}
os.makedirs("m", exist_ok=True)
for k, u in URLS.items():
    p = f"m/{k}"
    r = subprocess.run(["curl", "-sfL", "-o", p, u])
    if r.returncode != 0 or not os.path.exists(p):
        note(f"{k} MISSING {u}"); continue
    sz = os.path.getsize(p)
    if p.endswith(("pth",)) or not open(p,"rb").read(4): pass
    try:
        s = ort.InferenceSession(p)
        ins = [(i.name, i.shape, i.type) for i in s.get_inputs()]
        outs = [(o.name, o.shape, o.type) for o in s.get_outputs()]
        note(f"{k} OK {sz//1024}KB in={ins} out={outs}")
    except Exception as e:
        note(f"{k} downloaded {sz//1024}KB (not onnx or failed: {str(e)[:80]})")

# MI-GAN mask convention test
try:
    s = ort.InferenceSession("m/migan")
    H = W = 256
    img = np.zeros((1,3,H,W), np.uint8); img[:, 0] = 200  # red image
    for val_hole in (0, 255):
        mask = np.full((1,1,H,W), 255 - val_hole, np.uint8)
        mask[:, :, 96:160, 96:160] = val_hole
        names = [i.name for i in s.get_inputs()]
        out = s.run(None, {names[0]: img, names[1]: mask})[0]
        note(f"migan hole={val_hole} out shape={out.shape} dtype={out.dtype} center={out[0,:,128,128].tolist()} corner={out[0,:,5,5].tolist()} min={out.min()} max={out.max()}")
except Exception as e:
    note(f"migan test failed {str(e)[:150]}")
