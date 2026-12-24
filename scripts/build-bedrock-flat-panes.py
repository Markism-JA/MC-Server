#!/usr/bin/env python3
"""Generate CrossplayFlatPanes.mcpack and Geyser v2 custom item mappings.

Creates crisp 16x16 Java-style (JAPPA 1.14+) flat 2D glass pane icons for all
17 vanilla glass pane variants, packages them into a Bedrock resource pack for
Geyser, and writes the matching Geyser v2 custom item mapping JSON.

Pure Python standard library (no Pillow or external dependencies).
"""

from __future__ import annotations

import json
import struct
import zipfile
import zlib
from pathlib import Path

REPO_ROOT = Path(__file__).resolve().parent.parent
PACK_PATH = REPO_ROOT / "data/plugins/Geyser-Spigot/packs/CrossplayFlatPanes.mcpack"
MAPPING_PATH = REPO_ROOT / "data/plugins/Geyser-Spigot/custom_mappings/flat_glass_panes.json"

HEADER_UUID = "8b7c4e2a-6f1d-4a9b-9c3e-1f5a7d8b2e01"
MODULE_UUID = "8b7c4e2a-6f1d-4a9b-9c3e-1f5a7d8b2e02"

# Authentic Minecraft dye / stained glass RGB colors (JAPPA 1.14+ palette)
STAINED_COLORS: dict[str, tuple[int, int, int]] = {
    "white_stained_glass_pane": (249, 255, 254),
    "orange_stained_glass_pane": (216, 127, 51),
    "magenta_stained_glass_pane": (178, 76, 216),
    "light_blue_stained_glass_pane": (102, 153, 216),
    "yellow_stained_glass_pane": (229, 229, 51),
    "lime_stained_glass_pane": (127, 204, 25),
    "pink_stained_glass_pane": (242, 127, 165),
    "gray_stained_glass_pane": (76, 76, 76),
    "light_gray_stained_glass_pane": (153, 153, 153),
    "cyan_stained_glass_pane": (76, 127, 153),
    "purple_stained_glass_pane": (127, 63, 178),
    "blue_stained_glass_pane": (51, 76, 178),
    "brown_stained_glass_pane": (102, 76, 51),
    "green_stained_glass_pane": (102, 127, 51),
    "red_stained_glass_pane": (153, 51, 51),
    "black_stained_glass_pane": (25, 25, 25),
}

ALL_PANES: list[str] = ["glass_pane", *STAINED_COLORS.keys()]


def clamp_byte(value: float) -> int:
    return max(0, min(255, int(round(value))))


def mix_rgb(a: tuple[int, int, int], b: tuple[int, int, int], t: float) -> tuple[int, int, int]:
    return (
        clamp_byte(a[0] * (1.0 - t) + b[0] * t),
        clamp_byte(a[1] * (1.0 - t) + b[1] * t),
        clamp_byte(a[2] * (1.0 - t) + b[2] * t),
    )


def title_case_pane(key: str) -> str:
    return " ".join(word.capitalize() for word in key.split("_"))


def encode_png_rgba(width: int, height: int, pixels: list[tuple[int, int, int, int]]) -> bytes:
    """Encode a flat row-major list of (r, g, b, a) pixels into a 32-bit RGBA PNG."""
    raw = bytearray()
    for y in range(height):
        raw.append(0)  # filter type 0 (None)
        row_start = y * width
        for x in range(width):
            r, g, b, a = pixels[row_start + x]
            raw.extend((r, g, b, a))

    def chunk(tag: bytes, data: bytes) -> bytes:
        crc = zlib.crc32(tag + data) & 0xFFFFFFFF
        return struct.pack(">I", len(data)) + tag + data + struct.pack(">I", crc)

    ihdr = struct.pack(">IIBBBBB", width, height, 8, 6, 0, 0, 0)
    idat = zlib.compress(bytes(raw), level=9)
    return b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", ihdr) + chunk(b"IDAT", idat) + chunk(b"IEND", b"")


def render_clear_glass_pane() -> list[tuple[int, int, int, int]]:
    """Render a 16x16 JAPPA-style clear glass pane icon."""
    pixels: list[tuple[int, int, int, int]] = [(0, 0, 0, 0)] * (16 * 16)
    border_light = (218, 240, 244, 235)
    border_base = (196, 226, 232, 235)
    border_dark = (168, 208, 218, 235)
    corner = (232, 248, 250, 235)
    shine_bright = (255, 255, 255, 230)
    shine_soft = (224, 244, 248, 200)

    for y in range(16):
        for x in range(16):
            on_edge = x == 0 or y == 0 or x == 15 or y == 15
            if on_edge:
                if (x in (0, 15)) and (y in (0, 15)):
                    pixels[y * 16 + x] = corner
                elif x == 0 or y == 0:
                    pixels[y * 16 + x] = border_light
                elif x == 15 or y == 15:
                    pixels[y * 16 + x] = border_dark
                else:
                    pixels[y * 16 + x] = border_base

    # Classic diagonal glass highlight pixels
    for x, y in ((2, 3), (3, 2), (4, 2), (12, 13), (13, 12)):
        pixels[y * 16 + x] = shine_bright
    for x, y in ((2, 4), (3, 3), (13, 11)):
        pixels[y * 16 + x] = shine_soft

    return pixels


def render_stained_glass_pane(rgb: tuple[int, int, int]) -> list[tuple[int, int, int, int]]:
    """Render a 16x16 JAPPA-style stained glass pane icon with alpha > 128 interior."""
    pixels: list[tuple[int, int, int, int]] = []
    white = (255, 255, 255)
    black = (0, 0, 0)

    # Crisp 1px tinted border with subtle top/left highlight and bottom/right shade
    border_light = (*mix_rgb(rgb, white, 0.24), 230)
    border_mid = (*rgb, 230)
    border_dark = (*mix_rgb(rgb, black, 0.24), 230)
    corner = (*mix_rgb(rgb, white, 0.34), 230)

    # Semi-transparent interior (>128 alpha so it stays visible even under alpha-test)
    interior = (*rgb, 145)
    # Subtle diagonal specular shine blended toward white
    shine_strong = (*mix_rgb(rgb, white, 0.58), 215)
    shine_soft = (*mix_rgb(rgb, white, 0.36), 190)

    strong_coords = {(2, 3), (3, 2), (4, 2), (12, 13), (13, 12)}
    soft_coords = {(2, 4), (3, 3), (11, 13), (13, 11)}

    for y in range(16):
        for x in range(16):
            if (x in (0, 15)) and (y in (0, 15)):
                pixels.append(corner)
            elif x == 0 or y == 0:
                pixels.append(border_light if (x + y) <= 15 else border_mid)
            elif x == 15 or y == 15:
                pixels.append(border_dark)
            elif (x, y) in strong_coords:
                pixels.append(shine_strong)
            elif (x, y) in soft_coords:
                pixels.append(shine_soft)
            else:
                pixels.append(interior)

    return pixels


def upscale_nearest(
    pixels: list[tuple[int, int, int, int]], src_w: int, src_h: int, scale: int
) -> list[tuple[int, int, int, int]]:
    out: list[tuple[int, int, int, int]] = []
    for y in range(src_h):
        row = pixels[y * src_w : (y + 1) * src_w]
        scaled_row: list[tuple[int, int, int, int]] = []
        for p in row:
            scaled_row.extend([p] * scale)
        for _ in range(scale):
            out.extend(scaled_row)
    return out


def build_pack() -> None:
    manifest = {
        "format_version": 2,
        "header": {
            "name": "Crossplay SMP Flat GUI Panes",
            "description": "Java-style flat 2D glass pane icons for Bedrock chest GUIs",
            "uuid": HEADER_UUID,
            "version": [1, 0, 0],
            "min_engine_version": [1, 21, 0],
        },
        "modules": [
            {
                "type": "resources",
                "uuid": MODULE_UUID,
                "version": [1, 0, 0],
            }
        ],
    }

    texture_data = {
        f"crossplay_flat_{pane}": {"textures": f"textures/items/flat_{pane}"}
        for pane in ALL_PANES
    }
    item_texture_json = {
        "resource_pack_name": "crossplay_flat_panes",
        "texture_name": "atlas.items",
        "texture_data": texture_data,
    }

    PACK_PATH.parent.mkdir(parents=True, exist_ok=True)
    with zipfile.ZipFile(PACK_PATH, "w", compression=zipfile.ZIP_DEFLATED) as zf:
        zf.writestr("manifest.json", json.dumps(manifest, indent=2) + "\n")
        zf.writestr("textures/item_texture.json", json.dumps(item_texture_json, indent=2) + "\n")

        cyan_pixels: list[tuple[int, int, int, int]] = []
        for pane in ALL_PANES:
            if pane == "glass_pane":
                px = render_clear_glass_pane()
            else:
                px = render_stained_glass_pane(STAINED_COLORS[pane])
                if pane == "cyan_stained_glass_pane":
                    cyan_pixels = px
            zf.writestr(f"textures/items/flat_{pane}.png", encode_png_rgba(16, 16, px))

        pack_icon_px = upscale_nearest(cyan_pixels, 16, 16, 4)
        zf.writestr("pack_icon.png", encode_png_rgba(64, 64, pack_icon_px))


def build_mappings() -> None:
    items: dict[str, list[dict[str, object]]] = {}
    for pane in ALL_PANES:
        items[f"minecraft:{pane}"] = [
            {
                "type": "definition",
                "bedrock_identifier": f"geyser_custom:flat_{pane}",
                "model": f"crossplay:flat_{pane}",
                "display_name": title_case_pane(pane),
                "bedrock_options": {
                    "icon": f"crossplay_flat_{pane}",
                    "allow_offhand": False,
                    "display_handheld": False,
                },
            }
        ]

    mapping = {
        "format_version": 2,
        "items": items,
    }
    MAPPING_PATH.parent.mkdir(parents=True, exist_ok=True)
    MAPPING_PATH.write_text(json.dumps(mapping, indent=2) + "\n", encoding="utf-8")


def main() -> None:
    build_pack()
    build_mappings()
    print(f"Generated {PACK_PATH} ({PACK_PATH.stat().st_size} bytes)")
    print(f"Generated {MAPPING_PATH} ({len(ALL_PANES)} pane definitions)")


if __name__ == "__main__":
    main()
