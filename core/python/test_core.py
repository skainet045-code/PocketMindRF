import tempfile
import unittest
from pathlib import Path

from jarvis_core import JarvisCore
from dream_engine import DreamEngine


class JarvisCoreTests(unittest.TestCase):
    def test_memory_and_introspection(self):
        with tempfile.TemporaryDirectory() as directory:
            db = Path(directory) / "test.db"
            core = JarvisCore(db)
            core.remember("Проверка памяти", "test")
            self.assertEqual(core.recall("test")[0]["content"], "Проверка памяти")
            self.assertEqual(core.introspect()["counts"]["memories"], 1)
            core.close()

    def test_dream_engine_empty_database(self):
        with tempfile.TemporaryDirectory() as directory:
            db = Path(directory) / "test.db"
            engine = DreamEngine(db)
            report = engine.dream()
            self.assertEqual(report["experiences_reviewed"], 0)
            engine.close()


if __name__ == "__main__":
    unittest.main()
