"""Export Real-ESRGAN realesr-general-x4v3 (SRVGGNetCompact, BSD-3) to ONNX."""
import sys, torch, torch.nn as nn, torch.nn.functional as F

class SRVGGNetCompact(nn.Module):
    def __init__(self, num_in_ch=3, num_out_ch=3, num_feat=64, num_conv=32, upscale=4):
        super().__init__()
        self.upscale = upscale
        self.body = nn.ModuleList()
        self.body.append(nn.Conv2d(num_in_ch, num_feat, 3, 1, 1))
        self.body.append(nn.PReLU(num_parameters=num_feat))
        for _ in range(num_conv):
            self.body.append(nn.Conv2d(num_feat, num_feat, 3, 1, 1))
            self.body.append(nn.PReLU(num_parameters=num_feat))
        self.body.append(nn.Conv2d(num_feat, num_out_ch * upscale * upscale, 3, 1, 1))
        self.upsampler = nn.PixelShuffle(upscale)

    def forward(self, x):
        out = x
        for m in self.body:
            out = m(out)
        out = self.upsampler(out)
        base = F.interpolate(x, scale_factor=self.upscale, mode="nearest")
        return out + base

src, dst = sys.argv[1], sys.argv[2]
net = SRVGGNetCompact()
sd = torch.load(src, map_location="cpu", weights_only=False)
sd = sd.get("params_ema", sd.get("params", sd))
net.load_state_dict(sd, strict=True)
net.eval()
x = torch.rand(1, 3, 64, 64)
kw = dict(input_names=["input"], output_names=["output"],
          dynamic_axes={"input": {2: "h", 3: "w"}, "output": {2: "h4", 3: "w4"}}, opset_version=17)
try:
    torch.onnx.export(net, x, dst, dynamo=False, **kw)
except TypeError:
    torch.onnx.export(net, x, dst, **kw)
print("exported", dst)
