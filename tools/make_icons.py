"""把生成的方形图标处理成 Android mipmap 各密度 PNG。

步骤：
1. 裁掉图标外侧白底，找到圆角方块本体
2. 按圆角矩形做 alpha 遮罩，四角透明
3. 输出 mdpi/hdpi/xhdpi/xxhdpi/xxxhdpi 五个尺寸
"""
from PIL import Image, ImageDraw
import os

SRC = r"H:\PHONE-KB AND MOUSE\tools\icon_src.png"
RES = r"H:\PHONE-KB AND MOUSE\app\res"
SIZES = {
    "mipmap-mdpi": 48,
    "mipmap-hdpi": 72,
    "mipmap-xhdpi": 96,
    "mipmap-xxhdpi": 144,
    "mipmap-xxxhdpi": 192,
}

img = Image.open(SRC).convert("RGB")
w, h = img.size

# 找非白底的包围盒
px = img.load()
left, top, right, bottom = w, h, 0, 0
for y in range(0, h, 2):
    for x in range(0, w, 2):
        r, g, b = px[x, y]
        if not (r > 244 and g > 244 and b > 244):
            if x < left:
                left = x
            if x > right:
                right = x
            if y < top:
                top = y
            if y > bottom:
                bottom = y

# 少量外扩，保留图标自身的圆角过渡
pad = 2
left = max(0, left - pad)
top = max(0, top - pad)
right = min(w - 1, right + pad)
bottom = min(h - 1, bottom + pad)

crop = img.crop((left, top, right + 1, bottom + 1))
cw, ch = crop.size
side = min(cw, ch)
crop = crop.crop(((cw - side) // 2, (ch - side) // 2, (cw - side) // 2 + side, (ch - side) // 2 + side))

MASTER = 512
base = crop.resize((MASTER, MASTER), Image.LANCZOS)

# 圆角遮罩（半径约 22%，贴合原图的圆角方块）
radius = int(MASTER * 0.22)
mask = Image.new("L", (MASTER, MASTER), 0)
d = ImageDraw.Draw(mask)
d.rounded_rectangle([0, 0, MASTER - 1, MASTER - 1], radius=radius, fill=255)

base_rgba = base.convert("RGBA")
base_rgba.putalpha(mask)

print(f"source {w}x{h}, crop box=({left},{top},{right},{bottom}), side={side}")

for folder, size in SIZES.items():
    out_dir = os.path.join(RES, folder)
    os.makedirs(out_dir, exist_ok=True)
    out = base_rgba.resize((size, size), Image.LANCZOS)
    path = os.path.join(out_dir, "ic_launcher.png")
    out.save(path, "PNG", optimize=True)
    print("wrote", path, size)

# 一份 512 预览，给说明文档用
base_rgba.save(r"H:\PHONE-KB AND MOUSE\tools\icon_512.png", "PNG")
print("done")
