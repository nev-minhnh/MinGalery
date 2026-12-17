import numpy as np, onnxruntime as ort, subprocess
def note(m): print(f"::notice::{m}", flush=True)
subprocess.run(["curl","-sfL","-o","e.pth","https://github.com/xinntao/Real-ESRGAN/releases/download/v0.2.5.0/realesr-general-x4v3.pth"])
r=subprocess.run(["python","tools/export_esrgan.py","e.pth","esrgan.onnx"],capture_output=True,text=True)
note(f"esrgan export rc={r.returncode} {r.stdout.strip()} {r.stderr.strip()[-400:].replace(chr(10)," | ")}")
e=ort.InferenceSession("esrgan.onnx")
x=np.random.rand(1,3,40,50).astype(np.float32)
y=e.run(None,{"input":x})[0]
note(f"esrgan out {y.shape} range {y.min():.2f}..{y.max():.2f}")
