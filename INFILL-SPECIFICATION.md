# Fresh local infill designs — 2026-11-22

## Provenance

These designs were specified by the user in this session and implemented locally
with AI assistance in `authored_infill.py`. They are NOT the user's captured
personal builds. No upstream structure, old infill NBT, schematic, or old geometry
is read by that module. The old infill construction function was replaced, not
retained as a compatibility geometry source.

The old four resource IDs, footprints, height bounds and gate/access positions
are retained as functional save-compatibility constraints. A generator/output
match alone would not prove originality; the additional provenance here is the
explicit new specification and new implementation history. This is not a legal
guarantee about the copyright status of every simple block arrangement.

## User-specified forms

Dimensions include fences, gates and air clearance. Ground is local Y=0.

| Design | Bounds X/Y/Z | Entrance X/Y/Z | Form |
| --- | --- | --- | --- |
| Narrow planting plot | 3/4/5 | 1/1/0 | Closed fence perimeter, one north-facing gate, central water, two irrigated mixed-crop cells. |
| Larger planting plot | 5/4/5 | 2/1/0 | Closed fence perimeter, one north-facing gate, central water, eight irrigated mixed-crop cells. |
| Animal pen | 4/4/4 | 1/1/0 | Closed fence perimeter and one gate; grass base and empty interior. |
| Flowerbed | 3/3/3 | 1/1/0 access edge | Grass with three or four flowers in one of three sparse arrangements; no border. Access edge remains clear. |

- All non-farmland/non-water ground is grass, including beneath fence/gate blocks.
- Crops use vanilla wheat, carrots, potatoes and beetroot with valid growth ages.
- No old composter, hay decoration or mossy-cobblestone flowerbed base is retained.
- No suitable feeding-tray model was identified in the installed asset-name
  survey; no tray or new dependency was added. This survey is not proof that
  no installed mod has any feeding feature.
- Vanilla fence/gate palette: plains oak, desert birch, savanna acacia, snowy
  dark oak, taiga spruce. These are local styling choices, not upstream extracts.

There are 34 generated resources: four newly designed saved-ID replacements,
plus six themed fixtures per theme (two planted plots, one pen, three flowerbeds).
Themed IDs are `monocreate_villages:infill/authored_v2/<theme>/...`.

## Stocking and shared/merged pens

- New pen chooses one species: cow, pig, sheep or chicken.
- Each contributing footprint allocates 2-4 adults, or 4-6 for chickens.
- Seeded choices/counts/positions are deterministic. Only the generating chunk
  owning an animal's position inserts it; no upstream animal template is loaded
  for these local pens. External spawn hooks can still cancel an animal.
- Overlap is permitted only between compatible new pen FENCE cells. Gates,
  interiors, roads, incompatible materials and other structures cannot overlap.
- Different species retain the shared divider, producing separate enclosures.
- Same-species pens may have INTERNAL divider cells removed; outer fences and
  gates remain. Each member contributes its own stocking allocation, so counts
  add without independently rerolling a species for the merged enclosure.
- Saved old pen IDs retain pig stocking because their previous implementation
  used pigs and could already merge pens without regard to new species rules.
- Standing pens are not replaced or restocked. A saved unfinished structure may
  mix old/new blocks or animal-placement behavior across chunk boundaries; the
  user explicitly accepts the geometry seam. Existing livestock is never removed
  to enforce a new count. Live copy-world tests remain required.

No active world, server, Prism or packwiz file was modified to implement this.
