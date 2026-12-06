"""Original local MIT regression guards, Materie/AI assistance, 2026-12-02.
Static guards supplement actual API compilation and disposable runtime, not replace them.
"""
from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parent


class SearchContract(unittest.TestCase):
    def test_no_blocking_wrapper_or_world_worker(self):
        source = (ROOT / "src/main/java/local/monocreate/villages/WalledVillageSearch.java").read_text()
        for forbidden in (".getChunkFuture(", ".join(", ".getChunkAt(", "findNearestMapStructure(", "supplyAsync("):
            self.assertNotIn(forbidden, source)
        self.assertIn(".monocreate$requestSearchChunk(", source)
        self.assertIn("if (!current.pending.isDone()) return;", source)

    def test_bridge_is_only_an_invoker(self):
        source = (ROOT / "src/main/java/local/monocreate/villages/mixin/AsyncSearchChunkAccess.java").read_text()
        self.assertIn('@Invoker("getChunkFutureMainThread")', source)
        self.assertNotIn("@Overwrite", source)
        self.assertNotIn("@Inject", source)

    def test_ticket_lifecycle_and_no_shared_future_cancellation(self):
        source = (ROOT / "src/main/java/local/monocreate/villages/WalledVillageSearch.java").read_text()
        self.assertIn("old.release();", source)
        self.assertIn("removeTicket(TICKET, held, heldLevel, held.toLong())", source)
        self.assertNotIn(".cancel(", source)
        self.assertIn("player.serverLevel() != current.level", source)
        self.assertIn("ServerStoppingEvent", source)


if __name__ == "__main__":
    unittest.main()
