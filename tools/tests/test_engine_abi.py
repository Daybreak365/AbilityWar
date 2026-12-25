import shutil
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path
from zipfile import ZipFile


CHECK = Path(__file__).resolve().parents[1] / "check-engine-abi.py"
SOURCE = """
package daybreak.abilitywar;
import java.lang.annotation.*;
public class Engine implements java.util.function.Supplier<String> {
    @Retention(RetentionPolicy.RUNTIME)
    public @interface Event {
        String[] value() default {"tick"};
    }
    protected class Timer {
        protected Timer(long period) {}
    }
    public enum Phase { WAIT, START }
    @Event({"first","second"}) private void onTick() {}
    public static final String KEY = "ability";
    public String get() { return "old"; }
}
"""


@unittest.skipUnless(shutil.which('javac'), 'fixture needs javac on PATH')
class EngineAbiTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.work = tempfile.TemporaryDirectory()
        cls.addClassCleanup(cls.work.cleanup)
        cls.base = cls.package('base', SOURCE)

    @classmethod
    def package(cls, name, text):
        output = Path(cls.work.name) / name
        output.mkdir()
        source = output / 'Engine.java'
        source.write_text(text)
        subprocess.run(['javac', '-proc:none', '-d', str(output), str(source)], check=True)
        with ZipFile(output.with_suffix('.jar'), 'w') as jar:
            for path in output.rglob('*.class'):
                jar.write(path, path.relative_to(output))
        return output.with_suffix('.jar')

    def compare(self, jar, code):
        result = subprocess.run([sys.executable, str(CHECK), str(self.base), str(jar)],
                                stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True)
        self.assertEqual(code, result.returncode, result.stdout)
        return result.stdout

    def test_compatible_changes(self):
        self.assertIn('1 bridges', self.compare(self.base, 0))
        changed = SOURCE.replace('"old"', '"new"').replace('WAIT, START', 'WAIT, START, END')
        changed = changed.replace('protected Timer', 'public Timer')
        changed = changed.replace('@Event(', 'private void helper() {} @Event(')
        self.assertIn('Phase.END', self.compare(self.package('compatible', changed), 0))

    def test_broken_contracts(self):
        changed = SOURCE.replace('implements java.util.function.Supplier<String>', 'extends java.util.ArrayList<String>')
        changed = changed.replace('protected class Timer', 'protected static class Timer')
        changed = changed.replace('WAIT, START', 'START, WAIT').replace('"tick"', '"end"')
        changed = changed.replace('"first","second"', '"second","first"').replace('"ability"', '"changed"')
        output = self.compare(self.package('broken', changed), 1)
        for token in ('parent', 'interfaces', 'Engine.get ()Ljava/lang/Object;', 'Engine$Timer changed flags',
                      'Engine$Timer.<init> (Ldaybreak/abilitywar/Engine;J)V', 'Engine$Phase changed constants',
                      'AnnotationDefault', 'onTick ()V changed RuntimeVisibleAnnotations', 'ConstantValue'):
            with self.subTest(token=token):
                self.assertIn(token, output)

    def test_no_engine_classes(self):
        empty = Path(self.work.name) / 'empty.jar'
        with ZipFile(empty, 'w'):
            pass
        self.assertIn('no public AbilityWar classes', self.compare(empty, 2))


if __name__ == '__main__':
    unittest.main()
