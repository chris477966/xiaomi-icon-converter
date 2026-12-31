"""Measure three Settings returns in the K90 dark-wallpaper fixture only.

Usage: python3 scripts/check-k90-transition.py clip.mp4
Requires ffmpeg on PATH. See docs/p0-k90.md for capture geometry and limits.
"""
import argparse
import subprocess


def bright_areas(video):
    # Resample to a common time grid. Do not treat duplicates as fresh samples.
    command = [
        "ffmpeg", "-v", "error", "-nostdin", "-i", video,
        "-vf", "crop=184:192:36:1286,fps=120",
        "-pix_fmt", "rgb24", "-f", "rawvideo", "-",
    ]
    threshold = bytes(int(value > 110) for value in range(256))
    size = 184 * 192 * 3
    with subprocess.Popen(command, stdout=subprocess.PIPE) as process:
        while frame := process.stdout.read(size):
            if len(frame) != size:
                raise ValueError("Truncated frame")
            yield frame[1::3].translate(threshold).count(1)
        if process.wait():
            raise RuntimeError("Video decoding failed")


def measure(areas):
    # The bright Settings window leaves the crop before the gear settles.
    for i, (before, after) in enumerate(zip(areas, areas[1:])):
        if not (before > 26000 >= after):
            continue
        if i + 125 >= len(areas) or areas[i + 125] < 8000:
            continue
        j = max(range(i + 65, i + 125), key=lambda k: abs(areas[k + 1] - areas[k]))
        yield j, areas[j], areas[j + 1]


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("video")
    results = list(measure(list(bright_areas(parser.parse_args().video))))
    for index, left, right in results:
        print(f"{index / 120:.3f}s  {left} -> {right}  delta={right - left:+d}")
    if len(results) != 3:
        raise SystemExit("Inconclusive: expected three returns. Inspect the clip.")
