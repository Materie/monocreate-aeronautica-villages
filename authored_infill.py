"""Fresh procedural designs from the user's 2026-11-22 specification.

No structure files, upstream resources, or old geometry are read here. The four
legacy footprints/entrances are compatibility constraints, not design sources.
"""

SIZES = {"farm_5x5": (5, 4, 5), "farm_3x5": (3, 4, 5),
         "pen_4x4": (4, 4, 4), "garden_3x3": (3, 3, 3)}
WOODS = {"plains": "oak", "desert": "birch", "savanna": "acacia",
         "snowy": "dark_oak", "taiga": "spruce"}
FLOWERS = (
    ((0, 0, "dandelion"), (2, 1, "cornflower"), (1, 2, "poppy")),
    ((0, 0, "oxeye_daisy"), (2, 0, "azure_bluet"), (0, 2, "allium"), (2, 2, "oxeye_daisy")),
    ((0, 1, "orange_tulip"), (1, 1, "white_tulip"), (2, 2, "red_tulip")),
)
CROPS = (("wheat", 7), ("carrots", 7), ("potatoes", 7), ("beetroots", 3))


def design(name, block, encode, theme="plains", variant=0):
    """Return fresh NBT and block map; all coordinates stay within the footprint."""
    w, h, d = SIZES[name]
    air = block("air")
    states = {(x, y, z): air for x in range(w) for y in range(h) for z in range(d)}
    for x in range(w):
        for z in range(d):
            states[x, 0, z] = block("grass_block", snowy=False)

    if name == "garden_3x3":
        for x, z, flower in FLOWERS[variant]:
            states[x, 1, z] = block(flower)
    else:
        wood = WOODS[theme]
        gate_x = (w - 1) // 2
        perimeter = {(x, z) for x in range(w) for z in range(d)
                     if x in (0, w - 1) or z in (0, d - 1)}
        gate = (gate_x, 0)
        for x, z in perimeter:
            if (x, z) == gate:
                states[x, 1, z] = block(wood + "_fence_gate", facing="north", in_wall=False,
                                         open=False, powered=False)
            else:
                def connected(dx, dz):
                    neighbour = (x + dx, z + dz)
                    # North-facing gate connects to the fences on its east/west sides.
                    return neighbour in perimeter and (neighbour != gate or dz == 0)
                states[x, 1, z] = block(wood + "_fence", north=connected(0, -1),
                                         south=connected(0, 1), east=connected(1, 0),
                                         west=connected(-1, 0), waterlogged=False)
        if name.startswith("farm_"):
            # A single central water cell irrigates every farmland cell in either footprint.
            water = (w // 2, d // 2)
            states[water[0], 0, water[1]] = block("water", level=0)
            offset = list(WOODS).index(theme)
            for x in range(1, w - 1):
                for z in range(1, d - 1):
                    if (x, z) == water:
                        continue
                    states[x, 0, z] = block("farmland", moisture=7)
                    crop, age = CROPS[(x + z + offset) % len(CROPS)]
                    states[x, 1, z] = block(crop, age=age)
        # Pen intentionally has grass only: no tray block was identified in installed assets.
    return encode((w, h, d), states), states


def resources():
    """Archive-relative suffix, base design, theme and flower variant."""
    for name in SIZES:
        yield name, name, "plains", 0  # Saved IDs resolve to NEW designs, never old geometry.
    for theme in WOODS:
        for name in ("farm_5x5", "farm_3x5", "pen_4x4"):
            yield f"authored_v2/{theme}/{name}", name, theme, 0
        for variant in range(len(FLOWERS)):
            yield f"authored_v2/{theme}/flowers_{variant}", "garden_3x3", theme, variant
