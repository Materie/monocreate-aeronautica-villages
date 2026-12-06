"""Portable stage-only builder. Locally authored with AI assistance, 2026-11-24.
MIT for local packaging logic; see LICENSE and component notices for payload scope.
No installer, network, launcher lookup, config edits, game startup or world access.
"""
import argparse
import hashlib
import json
import os
from pathlib import Path, PurePosixPath
import subprocess
import tempfile
import zipfile
from verify_hooks import verify

ROOT = Path(__file__).resolve().parent

def sha(data): return hashlib.sha256(data).hexdigest()
def encoded(data): return (json.dumps(data, indent=2) + '\n').encode()
def safe(name):
    p = PurePosixPath(name)
    if p.is_absolute() or '..' in p.parts or '\\' in name or ':' in name or p.as_posix() != name:
        raise ValueError('Unsafe path: ' + name)
    return name

def archive(path, payload):
    with zipfile.ZipFile(path, 'x') as z:
        for name, data in sorted(payload.items()):
            info = zipfile.ZipInfo(safe(name), (2026, 11, 24, 0, 0, 0))
            info.create_system = 3
            info.external_attr = 0o100644 << 16
            z.writestr(info, data, compress_type=zipfile.ZIP_DEFLATED, compresslevel=9)

def run(tool, args, folder, name):
    argfile = folder / (name + '.args')
    argfile.write_text('\n'.join('"' + str(a).replace('\\', '/') + '"' for a in args), encoding='utf-8')
    result = subprocess.run([tool, '@' + str(argfile)], capture_output=True, text=True)
    if result.returncode:
        raise RuntimeError(name + '\n' + result.stdout + result.stderr)
    return result.stdout + result.stderr

def dependencies(libraries, mods, work):
    lock = json.loads((ROOT / 'BUILD-DEPENDENCIES.json').read_bytes())
    paths = []
    for row in lock['classpath']:
        base = libraries if row['base'] == 'libraries' else mods
        p = base / safe(row['path'])
        if 'member' in row:
            with zipfile.ZipFile(p) as z: raw = z.read(safe(row['member']))
            p = work / ('compile-dep-' + str(len(paths)) + '.jar')
            p.write_bytes(raw)
        if sha(p.read_bytes()) != row['sha256']:
            raise ValueError('Reviewed dependency changed: ' + row['path'])
        paths.append(p)
    return os.pathsep.join(map(str, paths))

def build(libraries, mods, output):
    spec = json.loads((ROOT / 'SOURCE-MANIFEST.json').read_bytes())
    sources = {name: (ROOT / safe(name)).read_bytes() for name in spec['source_files']}
    output.mkdir(parents=True, exist_ok=True)
    if any(output.iterdir()):
        raise ValueError('Output must be empty; existing files preserved')
    log = []
    with tempfile.TemporaryDirectory(prefix='compile-', dir=output) as directory:
        work = Path(directory)
        cp = dependencies(libraries, mods, work)
        log.extend(verify(cp, spec.get('bytecode_edges', [])))
        classes = work / 'classes'
        classes.mkdir()
        log.append(run('javac', ['--release', '21', '-proc:none', '-cp', cp, '-d', classes,
                                *(ROOT / n for n in spec['java_files'])], work, 'production'))
        payload = {}
        for row in spec['resources']:
            raw = sources[row['source']]
            if sha(raw) != row['sha256']:
                raise ValueError('Reviewed resource changed: ' + row['source'])
            payload[safe(row['archive'])] = raw
        for source in spec['java_files']:
            relative = Path(source.removeprefix('src/main/java/')).with_suffix('.class')
            for p in [classes / relative, *sorted((classes / relative.parent).glob(relative.stem + '$*.class'))]:
                name = p.relative_to(classes).as_posix()
                if name in payload:
                    raise ValueError('Duplicate class')
                payload[name] = p.read_bytes()
        tests = work / 'tests'
        tests.mkdir()
        # Only the explicit test inputs; never package test or dependency classes.
        for i, test in enumerate(spec['java_tests']):
            testcp = os.pathsep.join([str(classes), str(ROOT / 'src/main/resources'), cp])
            log.append(run('javac', ['--release', '21', '-proc:none', '-cp', testcp, '-d', tests,
                                    *(ROOT / n for n in test['sources'])], work, 'test-compile-' + str(i)))
            args = [a.replace('{output}', str(work)).replace('{mods}', str(mods)) for a in test['args']]
            log.append(run('java', ['-ea', '-Djava.io.tmpdir=' + str(work), '-cp', str(tests) + os.pathsep + testcp,
                                   test['main'], *args], work, 'test-run-' + str(i)))
        for cls, markers in spec['contracts'].items():
            text = subprocess.run(['javap', '-p', '-s', '-c', '-cp', cp, cls],
                                  check=True, capture_output=True, text=True).stdout
            if not all(m in text for m in markers):
                raise ValueError('Pinned bytecode contract changed: ' + cls)
            log.append('PASS contract: ' + cls)
    jar = output / (spec['name'] + '.jar')
    source = output / (spec['name'] + '-source.zip')
    archive(jar, payload)
    archive(source, sources)
    (output / 'OFFLINE-TESTS.txt').write_text('\n'.join(log) + '\nRuntime acceptance: NOT TESTED\n', encoding='utf-8')
    (output / 'BUILD-RESULT.json').write_bytes(encoded({
        'source_sha256': {n: sha(d) for n, d in sources.items()},
        'archives': {p.name: sha(p.read_bytes()) for p in (jar, source)},
        'installed': False, 'published': False, 'runtime_acceptance': 'NOT TESTED'}))
    return jar, source

if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--libraries', type=Path, required=True)
    parser.add_argument('--mods', type=Path, required=True)
    parser.add_argument('--output', type=Path, default=ROOT / 'build')
    args = parser.parse_args()
    for p in build(args.libraries, args.mods, args.output):
        print(p.name + ' SHA-256 ' + sha(p.read_bytes()) + ' (staged only)')
