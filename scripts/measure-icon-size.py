#!/usr/bin/env python3
"""SIZE-01 read-only icon size measurement helpers (pure stdlib, no third-party deps).

Modes:
  archive <theme-icons.zip> [out.json] [alpha_threshold]
      Per res/drawable-xxhdpi/*.png: canvas size, alpha bbox (alpha >= threshold), bbox ratios,
      alpha coverage, alpha-weighted centroid offset and margins.
  bbox <screenshot.png> x0,y0,x1,y1 [...]
      Visible glyph bounding box inside cell crops of a full-resolution launcher screenshot
      (gradient-based; wallpaper is smooth, icons are crisp). Crop above the label row.
  diff <a.png> <b.png> x0 y0 x1 y1
      Changed-pixel count between two screenshots inside a region.
"""
import json
import struct
import sys
import zipfile
import zlib


def read_png(path):
    with open(path, 'rb') as f:
        data = f.read()
    assert data[:8] == b'\x89PNG\r\n\x1a\n', 'not a png'
    pos = 8
    width = height = bitdepth = colortype = None
    idat = bytearray()
    while pos < len(data):
        length = struct.unpack('>I', data[pos:pos + 4])[0]
        ctype = data[pos + 4:pos + 8]
        chunk = data[pos + 8:pos + 8 + length]
        pos += 12 + length
        if ctype == b'IHDR':
            width, height, bitdepth, colortype, comp, filt, interlace = struct.unpack('>IIBBBBB', chunk)
            assert bitdepth == 8 and interlace == 0, (bitdepth, interlace)
        elif ctype == b'IDAT':
            idat += chunk
        elif ctype == b'IEND':
            break
    channels = {0: 1, 2: 3, 4: 2, 6: 4}[colortype]
    raw = zlib.decompress(bytes(idat))
    stride = width * channels
    out = bytearray(height * stride)
    prev = bytearray(stride)
    p = 0
    for y in range(height):
        ft = raw[p]
        p += 1
        line = bytearray(raw[p:p + stride])
        p += stride
        if ft == 1:
            for i in range(channels, stride):
                line[i] = (line[i] + line[i - channels]) & 0xFF
        elif ft == 2:
            for i in range(stride):
                line[i] = (line[i] + prev[i]) & 0xFF
        elif ft == 3:
            for i in range(stride):
                left = line[i - channels] if i >= channels else 0
                line[i] = (line[i] + ((left + prev[i]) >> 1)) & 0xFF
        elif ft == 4:
            for i in range(stride):
                a = line[i - channels] if i >= channels else 0
                b = prev[i]
                c = prev[i - channels] if i >= channels else 0
                pa, pb, pc = abs(b - c), abs(a - c), abs(a + b - 2 * c)
                pr = a if (pa <= pb and pa <= pc) else (b if pb <= pc else c)
                line[i] = (line[i] + pr) & 0xFF
        out[y * stride:(y + 1) * stride] = line
        prev = line
    return width, height, channels, out


def pixel(img, x, y):
    w, h, ch, buf = img
    i = (y * w + x) * ch
    return buf[i], buf[i + 1], buf[i + 2], (buf[i + 3] if ch == 4 else 255)


def diff_count(a, b, x0, y0, x1, y1, threshold=24):
    w, h, ch, _ = a
    changed = 0
    total = 0
    for y in range(y0, y1, 2):
        for x in range(x0, x1, 2):
            ra, ga, ba, _ = pixel(a, x, y)
            rb, gb, bb, _ = pixel(b, x, y)
            total += 1
            if abs(ra - rb) + abs(ga - gb) + abs(ba - bb) > threshold:
                changed += 1
    return changed, total


def luma(img, x, y):
    r, g, b, _ = pixel(img, x, y)
    return (r * 299 + g * 587 + b * 114) // 1000


def icon_bbox(img, x0, y0, x1, y1, grad_threshold=40):
    """Bounding box of sharp edges inside a cell (wallpaper is smooth/blurred, icons are crisp)."""
    w, h, ch, _ = img
    xs, ys = [], []
    for y in range(max(1, y0 + 1), min(h - 1, y1 - 1), 2):
        for x in range(max(1, x0 + 1), min(w - 1, x1 - 1), 2):
            gx = abs(luma(img, x + 1, y) - luma(img, x - 1, y))
            gy = abs(luma(img, x, y + 1) - luma(img, x, y - 1))
            if gx + gy >= grad_threshold:
                xs.append(x)
                ys.append(y)
    if not xs:
        return None
    # robust bbox: trim isolated noise by requiring a minimum count per row/column
    from collections import Counter
    cx = Counter(xs)
    cy = Counter(ys)
    min_count = 2
    xs = [x for x in xs if cx[x] >= min_count]
    ys = [y for y in ys if cy[y] >= min_count]
    if not xs:
        return None
    return min(xs), min(ys), max(xs), max(ys)


def decode_png(data):
    assert data[:8] == b'\x89PNG\r\n\x1a\n', 'not a png'
    pos = 8
    width = height = colortype = None
    idat = bytearray()
    while pos < len(data):
        length = struct.unpack('>I', data[pos:pos + 4])[0]
        ctype = data[pos + 4:pos + 8]
        chunk = data[pos + 8:pos + 8 + length]
        pos += 12 + length
        if ctype == b'IHDR':
            width, height, bitdepth, colortype, comp, filt, interlace = struct.unpack('>IIBBBBB', chunk)
            assert bitdepth == 8 and interlace == 0, (bitdepth, interlace)
        elif ctype == b'IDAT':
            idat += chunk
        elif ctype == b'IEND':
            break
    channels = {0: 1, 2: 3, 4: 2, 6: 4}[colortype]
    raw = zlib.decompress(bytes(idat))
    stride = width * channels
    out = bytearray(height * stride)
    prev = bytearray(stride)
    p = 0
    for y in range(height):
        ft = raw[p]
        p += 1
        line = bytearray(raw[p:p + stride])
        p += stride
        if ft == 1:
            for i in range(channels, stride):
                line[i] = (line[i] + line[i - channels]) & 0xFF
        elif ft == 2:
            for i in range(stride):
                line[i] = (line[i] + prev[i]) & 0xFF
        elif ft == 3:
            for i in range(stride):
                left = line[i - channels] if i >= channels else 0
                line[i] = (line[i] + ((left + prev[i]) >> 1)) & 0xFF
        elif ft == 4:
            for i in range(stride):
                a = line[i - channels] if i >= channels else 0
                b = prev[i]
                c = prev[i - channels] if i >= channels else 0
                pa, pb, pc = abs(b - c), abs(a - c), abs(a + b - 2 * c)
                pr = a if (pa <= pb and pa <= pc) else (b if pb <= pc else c)
                line[i] = (line[i] + pr) & 0xFF
        out[y * stride:(y + 1) * stride] = line
        prev = line
    return width, height, channels, out


def measure_png(data, alpha_threshold=16):
    w, h, ch, buf = decode_png(data)
    if ch != 4:
        # opaque formats: full canvas
        return dict(w=w, h=h, alpha_min=255, bbox=[0, 0, w - 1, h - 1], bbox_w=w, bbox_h=h,
                    bbox_ratio_w=1.0, bbox_ratio_h=1.0, alpha_coverage=1.0, centroid_offset=[0.0, 0.0],
                    margins=[0, 0, 0, 0], opaque_ratio=1.0)
    xs0 = ys0 = 10 ** 9
    xs1 = ys1 = -1
    alpha_sum = 0
    opaque = 0
    count = 0
    cx_sum = cy_sum = 0.0
    wsum = 0.0
    for y in range(h):
        base = y * w * 4
        for x in range(w):
            a = buf[base + x * 4 + 3]
            if a >= alpha_threshold:
                if x < xs0: xs0 = x
                if x > xs1: xs1 = x
                if y < ys0: ys0 = y
                if y > ys1: ys1 = y
                alpha_sum += a
                count += 1
                cx_sum += x * a
                cy_sum += y * a
                wsum += a
            if a == 255:
                opaque += 1
    total = w * h
    if count == 0:
        return dict(w=w, h=h, alpha_min=0, bbox=None, bbox_w=0, bbox_h=0, bbox_ratio_w=0.0, bbox_ratio_h=0.0,
                    alpha_coverage=0.0, centroid_offset=None, margins=None, opaque_ratio=0.0)
    bbox_w = xs1 - xs0 + 1
    bbox_h = ys1 - ys0 + 1
    cx = cx_sum / wsum
    cy = cy_sum / wsum
    return dict(
        w=w, h=h,
        bbox=[xs0, ys0, xs1, ys1], bbox_w=bbox_w, bbox_h=bbox_h,
        bbox_ratio_w=round(bbox_w / w, 4), bbox_ratio_h=round(bbox_h / h, 4),
        alpha_coverage=round(count / total, 4),
        centroid_offset=[round(cx - (w - 1) / 2, 2), round(cy - (h - 1) / 2, 2)],
        margins=[xs0, ys0, w - 1 - xs1, h - 1 - ys1],
        opaque_ratio=round(opaque / total, 4),
    )


def main():
    archive = sys.argv[1]
    out = sys.argv[2] if len(sys.argv) > 2 else None
    threshold = int(sys.argv[3]) if len(sys.argv) > 3 else 16
    results = {}
    with zipfile.ZipFile(archive) as z:
        for name in z.namelist():
            if name.startswith('res/drawable-xxhdpi/') and name.endswith('.png'):
                data = z.read(name)
                try:
                    results[name] = measure_png(data, threshold)
                except Exception as e:  # noqa
                    results[name] = {'error': str(e)}
    if out:
        with open(out, 'w') as f:
            json.dump(results, f, ensure_ascii=False, indent=1)
    # summary
    vals = [r for r in results.values() if 'bbox_w' in r and r['bbox_w'] > 0]
    print(f'entries={len(results)} measured={len(vals)} threshold={threshold}')
    if vals:
        for key in ('bbox_ratio_w', 'bbox_ratio_h', 'alpha_coverage'):
            s = sorted(v[key] for v in vals)
            print(f'{key}: min={s[0]} p25={s[len(s)//4]} median={s[len(s)//2]} p75={s[3*len(s)//4]} max={s[-1]}')
        sizes = {}
        for v in vals:
            sizes[(v['w'], v['h'])] = sizes.get((v['w'], v['h']), 0) + 1
        print('canvas sizes:', sizes)
        print('alpha_bbox == canvas (full bleed):', sum(1 for v in vals if v['bbox_ratio_w'] >= 0.999 and v['bbox_ratio_h'] >= 0.999), '/', len(vals))

if __name__ == '__main__':
    cmd = sys.argv[1]
    if cmd == 'archive':
        sys.argv = [sys.argv[0]] + sys.argv[2:]
        main()
    elif cmd == 'bbox':
        img = read_png(sys.argv[2])
        print(img[0], img[1], img[2])
        for spec in sys.argv[3:]:
            x0, y0, x1, y1 = map(int, spec.split(','))
            box = icon_bbox(img, x0, y0, x1, y1)
            print(spec, box, None if box is None else (box[2] - box[0] + 1, box[3] - box[1] + 1))
    elif cmd == 'diff':
        a = read_png(sys.argv[2])
        b = read_png(sys.argv[3])
        x0, y0, x1, y1 = map(int, sys.argv[4:8])
        print(diff_count(a, b, x0, y0, x1, y1))
    else:
        raise SystemExit('unknown mode: ' + cmd)
