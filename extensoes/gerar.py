"""Torii: a small extension index with only the chosen extensions of another repository.

The entries are copied as they come, with the author's own download links and signing key, so the app checks the
author's signature like it does for any other repository. Run by .github/workflows/extensoes.yml.
"""
import gzip
import pathlib
import sys
import urllib.request

ORIGIN = "https://raw.githubusercontent.com/ProjectNox-org/manga-extensoes/repo/index.pb"
SIGNING_KEY = "144f44e865cbfae6bde110489ef7ec142f0b1681f627a093a218650e21db5dad"
DOWNLOADS = "https://github.com/ProjectNox-org/manga-extensoes/releases/download/"
WANTED = {
    "eu.kanade.tachiyomi.extension.pt.gomangas",
    "eu.kanade.tachiyomi.extension.pt.reinomanga",
}
OUT = pathlib.Path(__file__).with_name("index.pb")


def varint(data, at):
    value = shift = 0
    while True:
        byte = data[at]
        at += 1
        value |= (byte & 127) << shift
        shift += 7
        if byte < 128:
            return value, at


def encode(value):
    out = bytearray()
    while value >= 128:
        out.append(value & 127 | 128)
        value >>= 7
    out.append(value)
    return bytes(out)


def fields(data):
    """Each field of a message: its number, its content and its bytes as they are."""
    at = 0
    while at < len(data):
        start = at
        tag, at = varint(data, at)
        kind = tag & 7
        if kind == 0:
            content, at = varint(data, at)
        elif kind == 2:
            size, at = varint(data, at)
            content, at = data[at:at + size], at + size
        elif kind in (1, 5):
            size = 8 if kind == 1 else 4
            content, at = data[at:at + size], at + size
        else:
            sys.exit(f"unexpected wire type {kind}")
        if at > len(data):
            sys.exit("the index is cut short")
        yield tag >> 3, content, data[start:at]


def main():
    with urllib.request.urlopen(ORIGIN, timeout=60) as answer:
        data = answer.read()
    if data[:2] == b"\x1f\x8b":
        data = gzip.decompress(data)

    out = bytearray()
    found = set()
    key = None
    for number, content, raw in fields(data):
        if number == 3:
            key = content.decode()
        if number != 101:
            out += raw
            continue
        kept = bytearray()
        for _, extension, entry in fields(content):
            info = {n: c for n, c, _ in fields(extension)}
            package = info[2].decode()
            if package not in WANTED:
                continue
            link = {n: c for n, c, _ in fields(info[3])}[1].decode()
            if not link.startswith(DOWNLOADS):
                sys.exit(f"{package}: unexpected download address {link}")
            found.add(package)
            kept += entry
        out += encode(101 << 3 | 2) + encode(len(kept)) + kept

    if key != SIGNING_KEY:
        sys.exit("the signing key changed: check by hand before accepting it")
    if found != WANTED:
        sys.exit(f"missing: {WANTED - found}")
    if not OUT.exists() or OUT.read_bytes() != bytes(out):
        OUT.write_bytes(bytes(out))
        print("updated")


if __name__ == "__main__":
    main()
