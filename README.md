# MonoCreate Aeronautica Villages 1.6.12 — staged candidate

Minecraft 1.21.1 / NeoForge 21.1.265; supported saved layout 7 (release 1.6.3+).
Existing plans/IDs/reservations/seeds are retained without reroll or completed-chunk
replay. Unsupported CTOV custom parents/children/processors gracefully skip;
ordinary CTOV remains required and its ordinary generation is independent.
Required supported templates/dimensions/processors are checked before terrain writes.

Active protection retains its inherited ordinary behavior: 16 horizontal/eight below
defaults, validator maximum 32, piece bounds and heightmap tidal-depth limitations.
It can indirectly load structure chunks. This is not strict unloaded/frontier or
full-envelope protection. Inactive geometry/index utilities are included with their
matching source/tests but are not connected to active spawn decisions.
Safe-ring natural/patrol/phantom guards and regional raid hooks need runtime
acceptance. Global raid suppression remains required; this package does not enable raids.
Preview commands are destructive: use only an empty disposable test area.

## Walled inspection search

`/fortvillage walled` now returns immediately and searches across server ticks,
with one global job and at most one outstanding asynchronous chunk request.
Use `/fortvillage status` or `/fortvillage cancel`. Disconnect, dimension/permission
changes, shutdown or the ten-minute wall-clock limit cancel the job. Completion
checks a genuinely generated start and asynchronously prepares the arrival chunk.
It can generate candidate structure metadata and new terrain at the destination;
it is not a read-only world audit. Within the first matching placement ring it
chooses the closest generated start, not a promise of globally nearest distance.
Other styles and vanilla `/locate` retain their existing synchronous paths.
No layouts, generation eligibility, spawn protection, asset or saved-data formats
change. Search scheduling is not a hard real-time guarantee for every modpack.

## Offline build

Use Python 3.11+ and JDK 21 (`java`, `javac`, `javap` on PATH; --release 21).
Independently provision named Minecraft 1.21.1 / NeoForge 21.1.265 libraries
(https://neoforged.net/) and official Create 6.0.10 (https://modrinth.com/mod/create).
BUILD-DEPENDENCIES.json locks exact external relative paths/hashes, not permission
to redistribute dependencies. Supply the library root and a separate mod-dependency
directory; no live instance, private fixture or world is required.

```text
python -B -m unittest discover -s . -p "test_*.py" -v
python -B build.py --libraries /path/to/libraries --mods /path/to/dependencies --output /path/to/empty-stage
```

Quote paths on Windows. Output must be empty. The builder freshly compiles explicit
production inputs, runs the manifest's offline tests/bytecode checks, and emits
`monocreate-aeronautica-villages-1.6.13.jar` and `monocreate-aeronautica-villages-1.6.13-source.zip`.
Extract the source ZIP and repeat these commands with the same toolchain/dependencies.
Build logs/results are private, not release payload. No download/install/game launch,
config lookup, world access or migration is performed.

All 49 prepared editable NBT assets are retained. generate_assets.py and
authored_infill.py plus INFILL-SPECIFICATION.md are preferred procedural source;
tests regenerate all 34 procedural assets byte-for-byte. No raw captures are needed.
Internal IDs, world-generation gameplay, Java/resource namespaces and dependencies are unchanged.

## License and acceptance

Retain LICENSE, PROVENANCE.md, THIRD-PARTY-NOTICES.txt, DEPENDENCY-SCOPE.md and
notices/natures-spirit-data-MIT.txt. Local MIT cannot relicense dependencies.
Supply this exact matching source beside any authorized binary download.
Runtime referencing is not blanket adaptation/output clearance; the specific
integration/source limitations in DEPENDENCY-SCOPE.md remain unresolved.
Offline checks do not prove game startup, Mixin application, resource reload,
gate mechanics, generation, C2ME or integrated/dedicated acceptance.
This candidate is not installed, runtime-accepted or approved for publication.

## Canonical packaging

Canonical build stem: `monocreate-aeronautica-villages-1.6.13`. The walled inspection
command is repaired; runtime IDs, dependency pins, saved data and generation are preserved.
Output must be empty; both binary/data downloads and matching source
must retain all scoped licenses/notices. PACKAGING-PROVENANCE.json records
parent hashes. Historical export records describe parents, not current hashes.
Source-only build/test instructions above use external dependencies only.
No publication, installation or runtime acceptance is implied.


## Loader declaration repair — 1.6.13

Original Materie/AI-assisted metadata/documentation change, 2026-12-06, scoped MIT.
NeoForge requirement is now `[21.1.265,21.1.266]`, not an unbounded future-version claim.
Gameplay Java and functional resources are unchanged. The build remains pinned to
the retained NeoForge 265 compile inputs; broader declaration is NOT runtime proof.
Keep existing licenses/notices and distribute this exact matching preferred source.
Outputs: `monocreate-aeronautica-villages-1.6.13.jar` and `monocreate-aeronautica-villages-1.6.13-source.zip`.
Actual full-pack 266 startup/gameplay acceptance is still pending.
