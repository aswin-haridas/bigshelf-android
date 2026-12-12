"""Reuse identical compressed entries while preserving every byte of the signed APK."""
import gzip
import hashlib
import struct
import sys
import zipfile
from pathlib import Path


def entries(path, data):
    with zipfile.ZipFile(path) as apk:
        for entry in apk.infolist():
            if entry.compress_size < 128:
                continue
            # Local ZIP headers can have different padding from the central directory.
            start = entry.header_offset
            name, extra = struct.unpack_from("<HH", data, start + 26)
            start += 30 + name + extra
            yield start, data[start:start + entry.compress_size]


def generate(previous, current, destination):
    old, new = previous.read_bytes(), current.read_bytes()
    offsets = {block: start for start, block in entries(previous, old)}
    # BSD1: source hash, output size, then signed big-endian lengths.
    # Negative lengths precede literal data; positive lengths precede a source offset.
    patch = bytearray(b"BSD1" + hashlib.sha256(old).digest() + struct.pack(">i", len(new)))
    cursor = 0
    for start, block in sorted(entries(current, new)):
        if block not in offsets:
            continue
        if start > cursor:
            patch.extend(struct.pack(">i", cursor - start))
            patch.extend(new[cursor:start])
        patch.extend(struct.pack(">ii", len(block), offsets[block]))
        cursor = start + len(block)
    if cursor < len(new):
        patch.extend(struct.pack(">i", cursor - len(new)))
        patch.extend(new[cursor:])
    compressed = gzip.compress(patch, mtime=0)
    if len(compressed) < len(new):
        destination.write_bytes(compressed)
        print(f"Delta {len(compressed):,} bytes vs APK {len(new):,} bytes")


if __name__ == "__main__":
    generate(*map(Path, sys.argv[1:]))
