"""Turns the models of Map.AR Android into the files that GeoAR reads.

    python3 convert.py models.bin ../../Sources/GeoAR/AR3D

models.bin comes from android/app/src/main/assets/ar3d (built by android/tools/ar3d).
Solid parts keep their geometry. RealityKit's materials ignore vertex colors, so soft lights
and shadows become white images whose alpha is the light; the app adds the color.
Needs numpy, scipy and Pillow.
"""
import struct
import sys

import numpy as np
from PIL import Image
from scipy.interpolate import LinearNDInterpolator

SKIP = {"mote"}


def read(path):
    data, at = open(path, "rb").read(), 0

    def take(kind, count):
        nonlocal at
        values = np.frombuffer(data, kind, count, at)
        at += values.nbytes
        return values

    def text():
        nonlocal at
        size = int(take("<i4", 1)[0])
        value = data[at:at + size].decode()
        at += (size + 3) // 4 * 4
        return value

    assert int(take("<i4", 1)[0]) == 0x3352414D, "not a models.bin"
    meshes = {}
    for _ in range(int(take("<i4", 1)[0])):
        name = text()
        colored, vertices, indices = (int(v) for v in take("<i4", 3))
        take("<f4", 6)
        points = take("<f4", vertices * 3).reshape(-1, 3)
        x, y, z, w = (take("<i2", vertices * 4).reshape(-1, 4) / 32767).T
        normals = np.stack([2 * (x * z + w * y), 2 * (y * z - w * x), 1 - 2 * (x * x + y * y)], 1)
        colors = take("u1", vertices * 4).reshape(-1, 4) if colored else None
        faces = take("<u2", indices + indices % 2)[:indices]
        meshes[name] = points, normals, colors, faces
    widths = {}
    for _ in range(int(take("<i4", 1)[0])):
        glyph = text()
        widths[glyph] = float(take("<f4", 1)[0])
    assert at == len(data)
    return meshes, widths


def glow(points, colors):
    """The mesh seen from above, or from the front when it stands upright."""
    upright = np.ptp(points[:, 1]) > np.ptp(points[:, 2])
    plane = np.stack([points[:, 0], -points[:, 1] if upright else points[:, 2]], 1)
    low, high = plane.min(0), plane.max(0)
    width, height = 128, 256 if upright else 128
    u = low[0] + (np.arange(width) + 0.5) / width * (high[0] - low[0])
    v = low[1] + (np.arange(height) + 0.5) / height * (high[1] - low[1])
    alpha = LinearNDInterpolator(plane, colors[:, 3].astype(float), fill_value=0)(*np.meshgrid(u, v))
    image = np.full((height, width, 4), 255, "u1")
    image[..., 3] = np.clip(np.rint(alpha), 0, 255)
    return Image.fromarray(image), high - low


def main(source, folder):
    meshes, widths = read(source)
    solids = {name: mesh for name, mesh in meshes.items() if mesh[2] is None and name not in SKIP}
    out = [struct.pack("<4sI", b"GAR1", len(solids))]

    def text(value):
        raw = value.encode()
        out.append(struct.pack("<I", len(raw)) + raw.ljust((len(raw) + 3) // 4 * 4, b"\0"))

    for name, (points, normals, _, faces) in solids.items():
        text(name)
        out.append(struct.pack("<II", len(points), len(faces)))
        out.append(points.astype("<f4").tobytes())
        packed = np.zeros((len(points), 4), "i1")
        packed[:, :3] = np.rint(normals / np.linalg.norm(normals, axis=1, keepdims=True) * 127)
        out.append(packed.tobytes())
        out.append(np.append(faces, [0] * (len(faces) % 2)).astype("<u2").tobytes())
    out.append(struct.pack("<I", len(widths)))
    for glyph, width in widths.items():
        text(glyph)
        out.append(struct.pack("<f", width))
    open(f"{folder}/ar3d.bin", "wb").write(b"".join(out))
    for name, (points, _, colors, _) in meshes.items():
        if colors is not None:
            image, size = glow(points, colors)
            image.save(f"{folder}/ar3d-{name.replace('_', '-')}.png")
            print(name, "%.2f x %.2f m" % tuple(size))


main(*sys.argv[1:])
