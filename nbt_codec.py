"""Typed NBT codec from local MonoCreate tooling. Local MIT scope; see LICENSE.
AI-assisted source packaging, 2026-11-24. No upstream NBT resources included.
"""
import gzip, io, struct
from dataclasses import dataclass
def require(condition,message):
    if not condition: raise ValueError(message)
def compressed_nbt(raw):
    # Python 3.11/3.12 can expose zlib's host OS byte; pin it for cross-host builds.
    encoded = bytearray(gzip.compress(raw, compresslevel=9, mtime=0))
    encoded[9] = 255
    return bytes(encoded)


@dataclass
class Tag:
    kind: int
    value: object


class NBT:
    """Typed, lossless NBT reader/writer; retain raw string bytes and array data.

    Raw strings preserve Java modified UTF-8, including unusual untouched text.
    Lists retain their element type even when empty; numeric tag types survive.
    """

    FORMATS = {1: "b", 2: "h", 3: "i", 4: "q", 5: "f", 6: "d"}

    @staticmethod
    def load(data):
        raw = gzip.decompress(data) if data[:2] == b"\x1f\x8b" else data
        stream = io.BytesIO(raw)

        def take(size):
            chunk = stream.read(size)
            require(len(chunk) == size, "Truncated NBT")
            return chunk

        def number(fmt):
            return struct.unpack(">" + fmt, take(struct.calcsize(">" + fmt)))[0]

        def string():
            return take(number("H"))

        def payload(kind):
            if kind in NBT.FORMATS:
                value = number(NBT.FORMATS[kind])
            elif kind == 8:
                value = string()
            elif kind in (7, 11, 12):
                count = number("i")
                require(count >= 0, "Negative NBT array size")
                value = (count, take(count * {7: 1, 11: 4, 12: 8}[kind]))
            elif kind == 9:
                subtype, count = number("B"), number("i")
                require(count >= 0, "Negative NBT list size")
                value = (subtype, [payload(subtype) for _ in range(count)])
            elif kind == 10:
                value = {}
                while (subtype := number("B")) != 0:
                    name = string()
                    require(name not in value, "Duplicate NBT compound key")
                    value[name] = payload(subtype)
            else:
                raise ValueError(f"Unsupported NBT tag {kind}")
            return Tag(kind, value)

        kind = number("B")
        name = string()
        root = payload(kind)
        require(stream.read() == b"", "Trailing bytes after NBT root")
        return name, root, raw

    @staticmethod
    def dump(name, root):
        stream = io.BytesIO()

        def number(fmt, value):
            stream.write(struct.pack(">" + fmt, value))

        def string(value):
            number("H", len(value))
            stream.write(value)

        def payload(tag):
            if tag.kind in NBT.FORMATS:
                number(NBT.FORMATS[tag.kind], tag.value)
            elif tag.kind == 8:
                string(tag.value)
            elif tag.kind in (7, 11, 12):
                count, data = tag.value
                number("i", count)
                stream.write(data)
            elif tag.kind == 9:
                subtype, children = tag.value
                number("B", subtype)
                number("i", len(children))
                for child in children:
                    require(child.kind == subtype, "NBT list type changed")
                    payload(child)
            elif tag.kind == 10:
                for key, child in tag.value.items():
                    number("B", child.kind)
                    string(key)
                    payload(child)
                number("B", 0)
            else:
                raise ValueError(f"Unsupported NBT tag {tag.kind}")

        number("B", root.kind)
        string(name)
        payload(root)
        return stream.getvalue()


def walk_nbt(tag, path="$"):
    yield path, tag
    if tag.kind == 10:
        for key, child in tag.value.items():
            yield from walk_nbt(child, path + "." + key.decode("ascii", "backslashreplace"))
    elif tag.kind == 9:
        for index, child in enumerate(tag.value[1]):
            yield from walk_nbt(child, f"{path}[{index}]")

