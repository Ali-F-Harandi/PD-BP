"""switch/icon.jpg, the Homebrew Menu's icon for pokedaisy.nro: the Android launcher icon (its lattice background + the
flower foreground, the part Android's adaptive-icon mask shows) as a full 256x256 square, a JPEG as the NRO format
wants. Our own art only: no console maker's icon style or logo (docs/plans/switch-port.md). Run after the launcher icon
changes (needs Pillow): python3 switch/make_icon.py [out.jpg]"""
from pathlib import Path
import sys
from PIL import Image
repo = Path(__file__).resolve().parents[1]
res = repo / 'app/src/main/res'
fg = Image.open(res / 'mipmap-xxxhdpi/ic_launcher_foreground.png').convert('RGBA')
bg = Image.open(res / 'mipmap-xxxhdpi/ic_launcher_background.png').convert('RGBA')
size = 256
# An adaptive icon shows the middle 72 of its 108 dp: the middle two thirds of each layer.
crop = fg.width * 2 // 3
off = (fg.width - crop) // 2
square = bg.crop((off, off, off + crop, off + crop)).resize((size, size), Image.NEAREST)
square.alpha_composite(fg.crop((off, off, off + crop, off + crop)).resize((size, size), Image.NEAREST))
out = Path(sys.argv[1]) if len(sys.argv) > 1 else repo / 'switch/icon.jpg'
square.convert('RGB').save(out, quality=95)
print(out)
