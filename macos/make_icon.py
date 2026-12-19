"""macos/AppIcon.png from the website's app icon (website/public/app-icon.png): the picture scaled to 824 px (whole
GBA-style pixels kept: nearest) inside macOS's rounded square on a 1024 px canvas, as the Mac's own app icons are laid
out since Big Sur. macos/package.sh turns it into PokeDaisy.icns. Run after the app icon changes (needs Pillow):
python3 macos/make_icon.py"""
from pathlib import Path
from PIL import Image, ImageDraw

repo = Path(__file__).resolve().parents[1]
src = Image.open(repo / 'website/public/app-icon.png').convert('RGBA')
canvas, side, radius = 1024, 824, 185
art = src.resize((side, side), Image.NEAREST)
mask = Image.new('L', (side, side), 0)
ImageDraw.Draw(mask).rounded_rectangle((0, 0, side - 1, side - 1), radius=radius, fill=255)
icon = Image.new('RGBA', (canvas, canvas), (0, 0, 0, 0))
icon.paste(art, ((canvas - side) // 2, (canvas - side) // 2), mask)
icon.save(repo / 'macos/AppIcon.png', optimize=True)
