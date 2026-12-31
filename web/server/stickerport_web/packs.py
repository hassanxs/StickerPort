"""Pack files handed back to the visitor. Port of the app's data/wastickers/WastickersArchive.kt."""

import re
import zipfile
from dataclasses import dataclass
from pathlib import Path

MAX_TEXT = 128  # WhatsApp's limit for pack name and publisher


@dataclass(frozen=True)
class PackPart:
    title: str
    author: str
    tray_png: bytes
    stickers: list[Path]  # WebP files, in order
    animated: bool


def clean_text(text: str, fallback: str) -> str:
    text = re.sub(r"[\x00-\x1f\x7f]", "", text).strip()[:MAX_TEXT]
    return text or fallback


def safe_file_name(text: str) -> str:
    """A download name that works on every system."""
    name = re.sub(r'[\\/:*?"<>|\x00-\x1f]+', "", text).strip(" .")[:60]
    return name or "stickers"


def write_wastickers(path: Path, part: PackPart) -> None:
    """A zip of title.txt, author.txt, cover.png and the numbered stickers: the layout sticker apps
    (StickerPort included) share with each other."""
    width = max(len(str(len(part.stickers))), 2)
    with zipfile.ZipFile(path, "w", zipfile.ZIP_DEFLATED) as z:
        z.writestr("title.txt", part.title)
        z.writestr("author.txt", part.author)
        z.writestr("cover.png", part.tray_png)
        for i, sticker in enumerate(part.stickers, 1):
            z.write(sticker, f"sticker_{str(i).zfill(width)}.webp", zipfile.ZIP_STORED)


def write_zip(path: Path, parts: list[PackPart]) -> None:
    """All packs' WebP files and tray icons, one folder per pack when there are several."""
    with zipfile.ZipFile(path, "w", zipfile.ZIP_DEFLATED) as z:
        for n, part in enumerate(parts, 1):
            folder = f"{safe_file_name(part.title)}/" if len(parts) > 1 else ""
            if len(parts) > 1:
                folder = f"{n:02d} {folder}"
            z.writestr(f"{folder}tray.png", part.tray_png)
            width = max(len(str(len(part.stickers))), 2)
            for i, sticker in enumerate(part.stickers, 1):
                z.write(sticker, f"{folder}sticker_{str(i).zfill(width)}.webp", zipfile.ZIP_STORED)
