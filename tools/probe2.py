import numpy as np, onnxruntime as ort, subprocess
def note(m): print(f"::notice::{m}", flush=True)
subprocess.run(["curl","-sfL","-o","migan.onnx","https://huggingface.co/andraniksargsyan/migan/resolve/main/migan_pipeline_v2.onnx"])
s = ort.InferenceSession("migan.onnx")
H=W=256
img=np.zeros((1,3,H,W),np.uint8); img[:,0]=200
for hole in (0,255):
    mask=np.full((1,1,H,W),255-hole,np.uint8); mask[:,:,96:160,96:160]=hole
    out=s.run(None,{"image":img,"mask":mask})[0]
    # put a blue square inside the region to see if it is preserved or replaced
    img2=img.copy(); img2[:,2,120:136,120:136]=255; img2[:,0,120:136,120:136]=0
    out2=s.run(None,{"image":img2,"mask":mask})[0]
    note(f"migan hole={hole} shape={out.shape} center_after_blue={out2[0,:,128,128].tolist()} corner={out2[0,:,5,5].tolist()}")
subprocess.run(["curl","-sfL","-o","e.pth","https://github.com/xinntao/Real-ESRGAN/releases/download/v0.2.5.0/realesr-general-x4v3.pth"])
r=subprocess.run(["python","tools/export_esrgan.py","e.pth","esrgan.onnx"],capture_output=True,text=True)
note(f"esrgan export rc={r.returncode} {r.stdout.strip()} {r.stderr.strip()[-200:]}")
e=ort.InferenceSession("esrgan.onnx")
x=np.random.rand(1,3,40,50).astype(np.float32)
y=e.run(None,{"input":x})[0]
note(f"esrgan out {y.shape} range {y.min():.2f}..{y.max():.2f}")
