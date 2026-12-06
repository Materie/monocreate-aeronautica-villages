"""Local infill encoding helpers. Obsolete layout-1..4 wall generator omitted.
Locally authored with AI assistance; local LICENSE scope only.
"""
from nbt_codec import NBT, Tag, compressed_nbt


def integer(value):
    return Tag(3, value)


def string(value):
    return Tag(8, value.encode())


def compound(value):
    return Tag(10, {key.encode(): item for key, item in value.items()})


def listing(kind, values):
    return Tag(9, (kind, list(values)))


def block(name, **properties):
    result = {"Name": string("minecraft:" + name)}
    if properties:
        result["Properties"] = compound({key: string(str(value).lower()) for key, value in properties.items()})
    return compound(result)


def encode(size,blocks):
    palette = []
    entries = []
    for pos, state in sorted(blocks.items()):
        if state not in palette:
            palette.append(state)
        entries.append(compound({"pos": listing(3, map(integer, pos)), "state": integer(palette.index(state))}))
    root = compound({"DataVersion": integer(3955), "size": listing(3, map(integer, size)),
                     "palette": listing(10, palette), "blocks": listing(10, entries), "entities": listing(10, [])})
    return compressed_nbt(NBT.dump(b"", root))


def infill_module(name,theme="plains",variant=0):
    from authored_infill import design
    return design(name,block,encode,theme,variant)
