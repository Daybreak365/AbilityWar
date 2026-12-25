import runpy
import tempfile
import unittest
from pathlib import Path

compare = runpy.run_path(str(Path(__file__).resolve().parents[1] / 'compare-engine-runs.py'))['compare']


class RunTest(unittest.TestCase):
    def test_detect_trace_and_fixture_changes(self):
        with tempfile.TemporaryDirectory() as tmp:
            a, b = [Path(tmp, name) for name in ('a', 'b')]
            trace = '[00:00:00 INFO]: ENGINE TRACE 4/O3\n' * 6 + '[00:00:00 INFO]: [EngineSmoke] ENGINE RESULT failed=0\n'
            for folder in (a, b):
                (folder / 'plugins').mkdir(parents=True)
                (folder / 'plugins' / 'EngineSmoke.jar').write_bytes(b'same')
                (folder / 'server.log').write_text(trace)
            self.assertEqual(compare('engine', a, b), 7)
            for changed in [trace.replace('4/O3', '5/O3', 1), trace.replace('failed=0', 'failed=1'), '']:
                (b / 'server.log').write_text(changed)
                with self.assertRaises(ValueError):
                    compare('engine', a, b)
            (b / 'server.log').write_text(trace)
            (b / 'plugins' / 'EngineSmoke.jar').write_bytes(b'changed')
            with self.assertRaises(ValueError):
                compare('engine', a, b)

    def test_missing_final_actionbar_clear(self):
        with tempfile.TemporaryDirectory() as tmp:
            a, b = [Path(tmp, name) for name in ('a', 'b')]
            for folder in (a, b):
                (folder / 'plugins').mkdir(parents=True)
                (folder / 'plugins' / 'GameplaySmoke.jar').write_bytes(b'same')
                clear = 'PASS actionbar ""\n' if folder == a else ''
                (folder / 'server.log').write_text('PASS actionbar "A"\n' + clear + 'SMOKE RESULT passed=2 failed=0\n')
            with self.assertRaises(ValueError):
                compare('gameplay', a, b)
