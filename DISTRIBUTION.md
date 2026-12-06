# monocreate-aeronautica-villages — distribution notes

Original Materie release documentation with AI assistance, 2026-12-02.

These distribution notes alone are MIT; see LICENSE-DISTRIBUTION.txt.

Not an official Minecraft product; not approved by or associated with Mojang or Microsoft.
This project does not imply endorsement by its installed dependencies.

## Downloads and source

Keep the following artifacts and matching source archives together in the same release.
The repository contains readable preferred source; each component README describes its build.
SHA256SUMS records the exact release assets. Dependency JARs are not included.

- `monocreate-aeronautica-villages-1.6.12-source.zip`
- `monocreate-aeronautica-villages-1.6.12.jar`

Preserve all scoped licenses, notices and provenance. No repository-wide MIT
notice supersedes a component or upstream file's terms.

## Important limits

Villages 1.6.12 retains saved layout 7. Only the walled inspection command
was changed to tick-batched searching. Actual search/teleport and one exact
generated plan's save/reopen were exercised on a disposable world.
Pending-request cancellation was not separately runtime-tested.
Vanilla /locate and other inspection styles remain synchronous: avoid broad
walled locate. Generation source, assets and protection algorithms are unchanged.
Existing-world compatibility has not yet been accepted; back up the complete
world and matching installation before any separately approved deployment.
Read DEPENDENCY-SCOPE.md and THIRD-PARTY-NOTICES.txt. Unsupported CTOV custom
completion is skipped without rewriting saved plans; no output/world export
or private legacy provider is supplied. Review of this exact 1.6.12 pair
identified independent compatibility/policy code and no adapted CTOV
material blocker; historical/future outputs are outside that finding.

Earlier assembly-stage acceptance wording in the unchanged source README
does not describe the later bounded disposable results above; neither is
a claim of full gameplay or existing-world acceptance.

## Reproducing the selected artifact

The retained matching-source build used Temurin 21.0.13+9, targeting Java 21
with --release 21. Use that compiler version for byte comparisons; other
compilers may produce different synthetic/lambda classes. This is a build
toolchain statement, not a requirement to run Minecraft on that JDK.

## Compatibility

Use the exact Minecraft/NeoForge/dependency versions described by the component
source. Packaging/build evidence does not certify every gameplay path or an
existing world's safe migration. Do not combine older same-ID helper JARs
with their replacements.


## Loader declaration repair — 1.6.13

Original Materie/AI-assisted metadata/documentation change, 2026-12-06, scoped MIT.
NeoForge requirement is now `[21.1.265,21.1.266]`, not an unbounded future-version claim.
Gameplay Java and functional resources are unchanged. The build remains pinned to
the retained NeoForge 265 compile inputs; broader declaration is NOT runtime proof.
Keep existing licenses/notices and distribute this exact matching preferred source.
Outputs: `monocreate-aeronautica-villages-1.6.13.jar` and `monocreate-aeronautica-villages-1.6.13-source.zip`.
Actual full-pack 266 startup/gameplay acceptance is still pending.
