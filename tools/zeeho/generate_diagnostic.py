"""Regenerate the original, labeled 1024x480 H.264 dashboard test card.

Build-only dependencies: pip install pillow imageio-ffmpeg
The generated .h264 is an app asset; ffmpeg/Pillow are not shipped in the APK.
"""

from pathlib import Path
import shutil
import subprocess
import tempfile

import imageio_ffmpeg
from PIL import Image, ImageDraw, ImageFont


ROOT = Path(__file__).resolve().parents[2]
DEST = ROOT / "app/src/main/assets/zeeho/diagnostic.h264"
PREVIEW = ROOT / "tools/zeeho/diagnostic-preview.png"
FONT = Path("C:/Windows/Fonts/arial.ttf")
CN_FONT = Path("C:/Windows/Fonts/msyh.ttc")


def font(size: int, chinese: bool = False):
    candidate = CN_FONT if chinese else FONT
    return ImageFont.truetype(str(candidate), size) if candidate.exists() else ImageFont.load_default()


def main():
    image = Image.new("RGB", (1024, 480), "#0b1828")
    draw = ImageDraw.Draw(image)
    draw.rounded_rectangle((42, 36, 982, 444), radius=27, fill="#42cfae")
    draw.rectangle((42, 36, 56, 444), fill="#ffd166")
    draw.text((92, 70), "AE5i Pro", fill="#0b1828", font=font(59), stroke_width=1)
    draw.text((92, 155), "DIAGNOSTIC TEST", fill="#0b1828", font=font(51), stroke_width=1)
    draw.text((92, 235), "NOT HONOR CARLIFE+", fill="#0b1828", font=font(32))
    draw.line((92, 303, 914, 303), fill="#0b1828", width=3)
    draw.text((92, 331), "1024 x 480  |  PXC H.264", fill="#0b1828", font=font(28))
    draw.text((92, 386), "车联仪表桥 · 独立测试图", fill="#0b1828", font=font(25, True))
    PREVIEW.parent.mkdir(parents=True, exist_ok=True)
    image.save(PREVIEW)
    DEST.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(prefix="zeeho-diagnostic-") as temp:
        input_path = Path(temp) / "card.png"
        output_path = Path(temp) / "card.h264"
        image.save(input_path)
        command = [
            imageio_ffmpeg.get_ffmpeg_exe(), "-y", "-v", "error", "-i", str(input_path),
            "-an", "-frames:v", "1", "-r", "25", "-c:v", "libx264",
            "-preset", "slow", "-crf", "20", "-pix_fmt", "yuv420p",
            "-profile:v", "baseline", "-level:v", "3.1",
            "-x264-params", "repeat-headers=1:keyint=1:min-keyint=1:scenecut=0",
            "-f", "h264", str(output_path),
        ]
        subprocess.run(command, check=True)
        shutil.copyfile(output_path, DEST)
        subprocess.run([imageio_ffmpeg.get_ffmpeg_exe(), "-v", "error", "-i", str(output_path),
                        "-f", "null", "-"], check=True)
    print(f"Generated {DEST} ({DEST.stat().st_size} bytes)")


if __name__ == "__main__":
    main()
