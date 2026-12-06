"""Local MIT, AI-assisted offline boundary checks; synthetic inputs only."""
import unittest
from pathlib import Path
ROOT=Path(__file__).resolve().parent
JAVA=ROOT/'src/main/java/local/monocreate/villages'

class LayoutBoundaryTests(unittest.TestCase):
    def test_no_obsolete_wall_assets_or_generator(self):
        self.assertFalse((ROOT/'src/main/resources/data/monocreate_villages/structure/walls').exists())
        generator=(ROOT/'generate_assets.py').read_text()
        for obsolete in ('def module(', 'def assemble(', 'validate_dense_layout', 'legacy_dense_file'):
            self.assertNotIn(obsolete,generator)

    def test_saved_plan_reader_not_new_selection(self):
        piece=(JAVA/'WalledVillagePiece.java').read_text()
        reader=(JAVA/'SavedVillagePlan.java').read_text()
        for forbidden in ('forNewPlans', 'BuildingCatalog', 'DenseVillageLayout.create', 'ctov:'):
            self.assertNotIn(forbidden,reader)
        self.assertIn('densePlan=SavedVillagePlan.readPlan(tag)',piece)
        self.assertIn('safeFences=tag.getBoolean("SafeFences")',piece)
        self.assertIn('tag.getList("FenceMerges",10)',piece)
        for field in ('LayoutVersion','SafeFences','SouthDrop','PlanSeed','Theme','Paths','Buildings','FenceMerges'):
            self.assertIn('"'+field+'"',piece)

    def test_ctov_skip_coordinated_before_writes(self):
        details=(JAVA/'TemplateDetails.java').read_text()
        self.assertIn('TemplateAttachments.place(level,clip,part,origin,data,seed)',details)
        self.assertIn('TemplateAttachments.snapshotAttachments',details)
        self.assertIn('Registries.PROCESSOR_LIST',details)
        self.assertNotIn('boolean corrected',details)
        self.assertNotIn('LegacyIndex',details)
        runtime=(JAVA/'RuntimeBuildingDiscovery.java').read_text()
        self.assertNotIn('LegacyIndex',runtime)
        self.assertNotIn('LegacySkip',runtime)
        self.assertIn('SupportedVillageView.supported(item.getKey())',runtime)
        self.assertIn('"minecraft","natures_spirit"',runtime)
        piece=(JAVA/'WalledVillagePiece.java').read_text()
        self.assertLess(piece.index('var plannedFences=PlannedFenceSafety.plan'),piece.index('int max=80'))
        self.assertIn('for(var b:supported.placement().buildings())',piece)
        self.assertIn('for(var resident:supported.residents())',piece)
        attachments=(JAVA/'TemplateAttachments.java').read_text()
        self.assertLess(attachments.index('if(!SupportedVillageView.supported(id))'),attachments.index('boolean animals=marker.getBoolean',attachments.index('private static Placement resolve')))

if __name__=='__main__': unittest.main()
