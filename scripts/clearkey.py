#!/usr/bin/env python3
"""Recreates the encrypted sample of the Media3 study with its manifest.

Needs ffmpeg and the package cryptography. FFmpeg itself does not write what fragments need to say
about their encryption, so that is done here (ISO 23001-7, scheme cenc). The key is part of the
test, not a secret.
"""
import pathlib
import struct
import subprocess
import tempfile

from cryptography.hazmat.primitives.ciphers import Cipher, algorithms, modes

KEY = bytes.fromhex("00112233445566778899aabbccddeeff")
KID = bytes.fromhex("a7e61c373e219033c21091fa607bf3b8")
CLEAR = 96  # The beginning of a NAL unit, which decoders and extractors have to read.
FOLDER = pathlib.Path(__file__).resolve().parent.parent / "app/src/androidTest/assets"


def box(name, *content):
    body = b"".join(content)
    return struct.pack(">I4s", len(body) + 8, name) + body


def boxes(data):
    at = 0
    while at < len(data):
        size, name = struct.unpack(">I4s", data[at : at + 8])
        yield name, data[at + 8 : at + size]
        at += size


def protect_entry(stsd):
    [(name, entry)] = boxes(stsd[8:])
    tenc = struct.pack(">I4B", 0, 0, 0, 1, 8) + KID
    sinf = box(
        b"sinf",
        box(b"frma", name),
        box(b"schm", struct.pack(">I4sI", 0, b"cenc", 0x10000)),
        box(b"schi", box(b"tenc", tenc)),
    )
    return stsd[:8] + box(b"encv", entry, sinf)


def protect_header(data):
    result = b""
    for name, body in boxes(data):
        if name in (b"trak", b"mdia", b"minf", b"stbl"):
            body = protect_header(body)
        elif name == b"stsd":
            body = protect_entry(body)
        result += box(name, body)
    return result


def encrypt(sample, number):
    start = struct.pack(">Q", number)
    cipher = Cipher(algorithms.AES(KEY), modes.CTR(start + bytes(8))).encryptor()
    result, parts, at = b"", [], 0
    while at < len(sample):
        size = 4 + struct.unpack(">I", sample[at : at + 4])[0]
        hidden = max(0, size - CLEAR) // 16 * 16
        clear = size - hidden
        result += sample[at : at + clear] + cipher.update(sample[at + clear : at + size])
        parts.append(struct.pack(">HI", clear, hidden))
        at += size
    return result, start + struct.pack(">H", len(parts)) + b"".join(parts)


def sizes(trun, default):
    flags, count = struct.unpack(">II", trun[:8])
    assert flags & 1, "No data offset"
    at = 12 + (4 if flags & 4 else 0)
    step = 4 * bin(flags & 0xF00).count("1")
    skip = 4 if flags & 0x100 else 0
    for i in range(count):
        place = at + i * step + skip
        yield struct.unpack(">I", trun[place : place + 4])[0] if flags & 0x200 else default


def default_size(tfhd):
    flags = struct.unpack(">I", tfhd[:4])[0]
    at = 8 + (8 if flags & 1 else 0) + (4 if flags & 2 else 0) + (4 if flags & 8 else 0)
    return struct.unpack(">I", tfhd[at : at + 4])[0] if flags & 0x10 else 0


def protect_fragment(moof, mdat, number):
    header, traf = dict(boxes(moof))[b"mfhd"], dict(boxes(moof))[b"traf"]
    parts = dict(boxes(traf))
    data, about, at = b"", [], 0
    for size in sizes(parts[b"trun"], default_size(parts[b"tfhd"])):
        hidden, info = encrypt(mdat[at : at + size], number + len(about))
        data += hidden
        about.append(info)
        at += size
    assert at == len(mdat)
    saiz = box(b"saiz", struct.pack(">IBI", 0, 0, len(about)), bytes(map(len, about)))
    senc = box(b"senc", struct.pack(">II", 2, len(about)), *about)

    def build(offset, start):
        trun = parts[b"trun"][:8] + struct.pack(">i", offset) + parts[b"trun"][12:]
        saio = box(b"saio", struct.pack(">III", 0, 1, start))
        rest = [box(name, trun if name == b"trun" else body) for name, body in boxes(traf)]
        return box(b"moof", box(b"mfhd", header), box(b"traf", *rest, saiz, saio, senc))

    length = len(build(0, 0))
    first = length - sum(map(len, about))
    return build(length + 8, first) + box(b"mdat", data), len(about)


def main():
    with tempfile.TemporaryDirectory() as folder:
        clear = pathlib.Path(folder) / "clear.mp4"
        subprocess.run(
            "ffmpeg -v error -f lavfi -i testsrc2=size=160x90:rate=12:duration=12 -c:v libx264"
            " -profile:v baseline -g 24 -b:v 40k -pix_fmt yuv420p"
            " -movflags +frag_keyframe+empty_moov+default_base_moof".split() + [clear],
            check=True,
        )
        source = clear.read_bytes()
    output, ranges, moof, number = b"", [], None, 1
    for name, body in boxes(source):
        if name == b"ftyp":
            output += box(name, body)
        elif name == b"moov":
            output += box(name, protect_header(body))
            header = len(output) - 1
        elif name == b"moof":
            moof = body
        elif name == b"mdat":
            fragment, count = protect_fragment(moof, body, number)
            number += count
            ranges.append(f"{len(output)}-{len(output) + len(fragment) - 1}")
            output += fragment
    (FOLDER / "clearkey.mp4").write_bytes(output)
    kid = KID.hex()
    kid = "-".join((kid[:8], kid[8:12], kid[12:16], kid[16:20], kid[20:]))
    segments = "\n".join(f'          <SegmentURL mediaRange="{each}"/>' for each in ranges)
    (FOLDER / "clearkey.mpd").write_text(f"""<?xml version="1.0" encoding="UTF-8"?>
<MPD xmlns="urn:mpeg:dash:schema:mpd:2011" xmlns:cenc="urn:mpeg:cenc:2013" type="static" profiles="urn:mpeg:dash:profile:isoff-main:2011" minBufferTime="PT2S" mediaPresentationDuration="PT12S">
  <Period>
    <AdaptationSet contentType="video" mimeType="video/mp4">
      <ContentProtection schemeIdUri="urn:mpeg:dash:mp4protection:2011" value="cenc" cenc:default_KID="{kid}"/>
      <ContentProtection schemeIdUri="urn:uuid:e2719d58-a985-b3c9-781a-b030af78d30e" value="ClearKey1.0"/>
      <Representation id="1" bandwidth="60000" codecs="avc1.42C00B" width="160" height="90">
        <BaseURL>clearkey.mp4</BaseURL>
        <SegmentList duration="2" timescale="1">
          <Initialization range="0-{header}"/>
{segments}
        </SegmentList>
      </Representation>
    </AdaptationSet>
  </Period>
</MPD>
""")


main()
