"""Minimal PNG reader/writer - stdlib only, no Pillow.

Images are handled as a list of rows of (r, g, b, a) tuples, which is the same
shape `generate_ores.py` already uses, so helpers can be shared between the two.

The reader has to cope with whatever Mojang ships inside the client jar: that
includes 4-bit palettised PNGs, so every bit depth and colour type in the spec
is supported (bar interlacing, which vanilla never uses).
"""

import struct
import zlib

MAGIC = b"\x89PNG\r\n\x1a\n"

# colour type -> samples per pixel
_CHANNELS = {0: 1, 2: 3, 3: 1, 4: 2, 6: 4}


class PngError(Exception):
    """A PNG we could not read."""


# ---------------------------------------------------------------------------
# Reading
# ---------------------------------------------------------------------------

def _unfilter(raw, width, height, channels, depth):
    """Undo the per-scanline filters, returning one bytearray per row."""
    bits = channels * depth
    stride = (width * bits + 7) // 8
    step = max(1, bits // 8)          # filter unit, in bytes
    rows = []
    prev = bytearray(stride)
    pos = 0
    for _ in range(height):
        if pos >= len(raw):
            raise PngError("truncated image data")
        filter_type = raw[pos]
        pos += 1
        line = bytearray(raw[pos:pos + stride])
        if len(line) != stride:
            raise PngError("truncated scanline")
        pos += stride
        if filter_type == 0:
            pass
        elif filter_type == 1:
            for i in range(step, stride):
                line[i] = (line[i] + line[i - step]) & 0xFF
        elif filter_type == 2:
            for i in range(stride):
                line[i] = (line[i] + prev[i]) & 0xFF
        elif filter_type == 3:
            for i in range(stride):
                left = line[i - step] if i >= step else 0
                line[i] = (line[i] + ((left + prev[i]) >> 1)) & 0xFF
        elif filter_type == 4:
            for i in range(stride):
                a = line[i - step] if i >= step else 0
                b = prev[i]
                c = prev[i - step] if i >= step else 0
                p = a + b - c
                pa, pb, pc = abs(p - a), abs(p - b), abs(p - c)
                if pa <= pb and pa <= pc:
                    pred = a
                elif pb <= pc:
                    pred = b
                else:
                    pred = c
                line[i] = (line[i] + pred) & 0xFF
        else:
            raise PngError("unknown filter type %d" % filter_type)
        rows.append(line)
        prev = line
    return rows


def _samples(line, width, channels, depth):
    """Expand one unfiltered scanline into a flat list of 8-bit samples."""
    if depth == 8:
        return list(line[:width * channels])
    if depth == 16:
        return [line[i] for i in range(0, width * channels * 2, 2)]
    per_byte = 8 // depth
    mask = (1 << depth) - 1
    out = []
    for byte in line:
        for k in range(per_byte):
            out.append((byte >> (8 - depth * (k + 1))) & mask)
    return out[:width * channels]


def read_png(data):
    """Decode PNG bytes into (width, height, rows of RGBA tuples)."""
    if data[:8] != MAGIC:
        raise PngError("not a PNG file")
    pos = 8
    idat = []
    width = height = depth = color = None
    palette = None
    alphas = None
    while pos + 8 <= len(data):
        length = struct.unpack(">I", data[pos:pos + 4])[0]
        tag = data[pos + 4:pos + 8]
        body = data[pos + 8:pos + 8 + length]
        pos += 12 + length
        if tag == b"IHDR":
            width, height, depth, color, _, _, interlace = struct.unpack(">IIBBBBB", body)
            if interlace:
                raise PngError("interlaced PNGs are not supported")
            if color not in _CHANNELS:
                raise PngError("unknown colour type %d" % color)
        elif tag == b"PLTE":
            palette = body
        elif tag == b"tRNS":
            alphas = body
        elif tag == b"IDAT":
            idat.append(body)
        elif tag == b"IEND":
            break
    if width is None:
        raise PngError("missing IHDR")
    if color == 3 and palette is None:
        raise PngError("palettised image without a palette")

    channels = _CHANNELS[color]
    raw = zlib.decompress(b"".join(idat))
    scale = 255 // ((1 << depth) - 1) if depth < 8 else 1

    pixels = []
    for line in _unfilter(raw, width, height, channels, depth):
        flat = _samples(line, width, channels, depth)
        row = []
        for x in range(width):
            px = flat[x * channels:(x + 1) * channels]
            if color == 3:
                i = px[0]
                if (i + 1) * 3 > len(palette):
                    raise PngError("palette index out of range")
                a = alphas[i] if alphas is not None and i < len(alphas) else 255
                row.append((palette[i * 3], palette[i * 3 + 1], palette[i * 3 + 2], a))
                continue
            if depth < 8:
                px = [v * scale for v in px]
            if color == 6:
                row.append((px[0], px[1], px[2], px[3]))
            elif color == 2:
                row.append((px[0], px[1], px[2], 255))
            elif color == 0:
                row.append((px[0], px[0], px[0], 255))
            else:                                    # 4: grey + alpha
                row.append((px[0], px[0], px[0], px[1]))
        pixels.append(row)
    return width, height, pixels


# ---------------------------------------------------------------------------
# Writing
# ---------------------------------------------------------------------------

def _chunk(tag, body):
    return (struct.pack(">I", len(body)) + tag + body
            + struct.pack(">I", zlib.crc32(tag + body) & 0xFFFFFFFF))


def encode_png(pixels):
    """Encode rows of RGBA tuples as 8-bit RGBA PNG bytes."""
    height = len(pixels)
    width = len(pixels[0]) if height else 0
    raw = bytearray()
    for row in pixels:
        raw.append(0)                                # filter: none
        for r, g, b, a in row:
            raw += bytes((r & 255, g & 255, b & 255, a & 255))
    return (MAGIC
            + _chunk(b"IHDR", struct.pack(">IIBBBBB", width, height, 8, 6, 0, 0, 0))
            + _chunk(b"IDAT", zlib.compress(bytes(raw), 9))
            + _chunk(b"IEND", b""))


def upscale(pixels, factor):
    """Nearest-neighbour zoom, for human-readable previews."""
    out = []
    for row in pixels:
        wide = []
        for px in row:
            wide.extend([px] * factor)
        out.extend([list(wide) for _ in range(factor)])
    return out
