"""Offline typed-NBT, exact source and procedural-regeneration checks. Local MIT."""
from pathlib import Path
import unittest
from nbt_codec import NBT, walk_nbt
from generate_assets import infill_module
from authored_infill import resources
ROOT=Path(__file__).resolve().parent
RES=ROOT/'src/main/resources'
class AssetTests(unittest.TestCase):
    def test_all_49_templates_typed_and_portable(self):
        files=list(RES.rglob('*.nbt')); self.assertEqual(len(files),49)
        forbidden={'Owner','UUID','UniqueId','Network','Source','LastKnownPos','Controller','Anchor','ConnectedPlayers','ConnectedInventories'}
        for p in files:
            name,root,raw=NBT.load(p.read_bytes()); self.assertEqual(NBT.dump(name,root),raw)
            self.assertEqual(set(root.value),{b'DataVersion',b'size',b'palette',b'blocks',b'entities'})
            self.assertFalse(root.value[b'entities'].value[1])
            size=[v.value for v in root.value[b'size'].value[1]]
            positions=set()
            for b in root.value[b'blocks'].value[1]:
                pos=tuple(v.value for v in b.value[b'pos'].value[1])
                self.assertNotIn(pos,positions); positions.add(pos)
                self.assertTrue(all(0<=v<size[i] for i,v in enumerate(pos)))
                self.assertTrue(0<=b.value[b'state'].value<len(root.value[b'palette'].value[1]))
                if b'nbt' in b.value:
                    d=b.value[b'nbt'].value
                    self.assertFalse(set(d)&{b'x',b'y',b'z'})
                    if b'Items' in d: self.assertFalse(d[b'Items'].value[1])
            for path,tag in walk_nbt(root):
                self.assertNotIn(path.rsplit('.',1)[-1],forbidden)
                if tag.kind==8:
                    self.assertNotIn(b'\\',tag.value); self.assertNotIn(b'C:',tag.value)
    def test_34_procedural_assets_regenerate_exactly(self):
        for relative,name,theme,variant in resources():
            raw,_=infill_module(name,theme,variant)
            self.assertEqual(raw,(RES/('data/monocreate_villages/structure/infill/'+relative+'.nbt')).read_bytes())
    def test_functional_gate_settings_not_stripped(self):
        d=NBT.load((RES/'data/monocreate_villages/structure/authored/v1/gatehouse.nbt').read_bytes())[1].value
        machines=[b.value[b'nbt'].value for b in d[b'blocks'].value[1] if b'nbt' in b.value]
        self.assertEqual(len(machines),33)
        pulleys=[m for m in machines if m[b'id'].value==b'bits_n_bobs:chain_pulley']
        self.assertEqual(len(pulleys),2)
        for m in pulleys:
            for key in (b'InitialOffset',b'Offset',b'MirrorChildren',b'Running',b'ScrollValue',b'Waiting'): self.assertIn(key,m)
        palette=d[b'palette'].value[1]
        self.assertEqual(sum(palette[b.value[b'state'].value].value[b'Name'].value==b'create:white_sail' for b in d[b'blocks'].value[1]),8)
if __name__=='__main__': unittest.main()
