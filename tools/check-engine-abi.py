#!/usr/bin/env python3
"""Compare the add-on API in two packaged AbilityWar JARs without loading classes.

Python 3.9+, no dependencies. Read class-file declarations (JVMS 4) rather
than javap output so the comparison is independent of JDK and server versions.
Also check runtime-annotated non-public members of exported classes, e.g.
event subscribers. Internal classes, method bodies and shaded libraries are
outside this check. New API is reported separately.
"""
import argparse
from io import BytesIO
from pathlib import Path
from zipfile import BadZipFile, ZipFile

PUBLIC, PROTECTED, STATIC, FINAL = 0x01, 0x04, 0x08, 0x10
BRIDGE, ABSTRACT, ENUM = 0x40, 0x400, 0x4000
EXPORTED = PUBLIC | PROTECTED
# CONSTANT_Utf8 has a variable size; long and double each use two slots.
CP_BYTES = {3: 4, 4: 4, 5: 8, 6: 8, 7: 2, 8: 2, 9: 4, 10: 4, 11: 4,
            12: 4, 15: 3, 16: 2, 17: 4, 18: 4, 19: 2, 20: 2}
# JVMS 4.7.20.1: declaration type annotations only. Local variable and
# expression targets are inside Code and do not describe the add-on API.
TARGET_BYTES = {0x00: 1, 0x01: 1, 0x10: 2, 0x11: 2, 0x12: 2,
                0x13: 0, 0x14: 0, 0x15: 0, 0x16: 1, 0x17: 2}


class ClassFile:
    def __init__(self, data):
        self.stream = BytesIO(data)
        if self.take(4) != b'\xca\xfe\xba\xbe':
            raise ValueError('invalid class header')
        self.take(2)  # minor version
        self.major = self.number()
        self.pool = [None]
        count = self.number()
        while len(self.pool) < count:
            tag = self.number(1)
            if tag == 1:
                # Modified UTF-8 represents NUL with two bytes and permits surrogate pairs.
                text = self.take(self.number()).replace(b'\xc0\x80', b'\0')
                self.pool.append(text.decode('utf-8', 'surrogatepass'))
            else:
                if tag not in CP_BYTES:
                    raise ValueError(f'unknown constant pool tag {tag}')
                self.pool.append(self.take(CP_BYTES[tag]))
                if tag in (5, 6):
                    self.pool.append(None)

    def take(self, size):
        data = self.stream.read(size)
        if len(data) != size:
            raise ValueError('truncated class file')
        return data

    def number(self, size=2):
        return int.from_bytes(self.take(size), 'big')

    def constant(self):
        return self.pool[self.number()]

    def reference(self):
        # CONSTANT_Class and CONSTANT_String point at UTF-8 constants.
        ref = self.constant()
        return self.pool[int.from_bytes(ref, 'big')] if ref else None

    def annotation(self):
        name = self.constant()
        return name, dict((self.constant(), self.element()) for _ in range(self.number()))

    def element(self):
        tag = self.take(1)
        if tag == b'@':
            value = self.annotation()
        elif tag == b'[':
            value = [self.element() for _ in range(self.number())]
        elif tag == b'e':
            value = (self.constant(), self.constant())
        elif tag in b'BCDFIJSZsc':
            value = self.constant()
        else:
            raise ValueError(f'invalid annotation element {tag!r}')
        return tag, value

    def annotations(self):
        return [self.annotation() for _ in range(self.number())]

    def type_annotation(self):
        target = self.number(1)
        if target not in TARGET_BYTES:
            raise ValueError(f'invalid type annotation target {target}')
        info = self.take(TARGET_BYTES[target])
        path = self.take(2 * self.number(1))
        return target, info, path, self.annotation()

    def attributes(self, descriptor='', owner=None):
        attrs = {}
        for _ in range(self.number()):
            name, size = self.constant(), self.number(4)
            end = self.stream.tell() + size
            if name == 'Signature':
                attrs[name] = self.constant()
            elif name == 'ConstantValue':
                attrs[name] = self.reference() if descriptor == 'Ljava/lang/String;' else self.constant()
            elif name in ('Exceptions', 'PermittedSubclasses'):
                attrs[name] = [self.reference() for _ in range(self.number())]
            elif name in ('RuntimeVisibleAnnotations', 'RuntimeInvisibleAnnotations'):
                attrs[name] = self.annotations()
            elif name in ('RuntimeVisibleParameterAnnotations', 'RuntimeInvisibleParameterAnnotations'):
                attrs[name] = [self.annotations() for _ in range(self.number(1))]
            elif name in ('RuntimeVisibleTypeAnnotations', 'RuntimeInvisibleTypeAnnotations'):
                attrs[name] = [self.type_annotation() for _ in range(self.number())]
            elif name == 'AnnotationDefault':
                attrs[name] = self.element()
            elif name == 'InnerClasses':
                for _ in range(self.number()):
                    inner, outer = self.reference(), self.reference()
                    simple, flags = self.constant(), self.number()
                    if inner == owner:
                        attrs['nested'] = (outer, simple)
                        attrs['nestedFlags'] = flags
            else:
                self.take(size)  # including Code, debug information and bootstrap methods
            if self.stream.tell() != end:
                raise ValueError(f'invalid {name} size')
        return attrs

    def read(self):
        flags, owner, parent = self.number(), self.reference(), self.reference()
        interfaces = [self.reference() for _ in range(self.number())]
        members, constants = {}, []
        for kind in ('field', 'method'):
            for _ in range(self.number()):
                access, name, descriptor = self.number(), self.constant(), self.constant()
                attrs = self.attributes(descriptor)
                if access & EXPORTED or 'RuntimeVisibleAnnotations' in attrs:
                    members[(kind, name, descriptor)] = dict(attrs, flags=access)
                if kind == 'field' and access & ENUM:
                    constants.append(name)
        meta = self.attributes(owner=owner)
        # A protected member class is marked public in the header. Static and
        # protected are available only on its own InnerClasses entry.
        nested = meta.pop('nestedFlags', flags)
        meta.update(flags=(flags & ~EXPORTED) | (nested & (EXPORTED | STATIC)),
                    parent=parent, interfaces=interfaces, constants=constants, major=self.major)
        return owner, meta, members


def read_api(path):
    classes = {}
    with ZipFile(path) as jar:
        for entry in jar.infolist():
            if not (entry.filename.startswith('daybreak/abilitywar/') and entry.filename.endswith('.class')):
                continue
            name, meta, members = ClassFile(jar.read(entry)).read()
            if name in classes or name + '.class' != entry.filename:
                raise ValueError(f'duplicate or misnamed class {entry.filename}')
            if meta['flags'] & EXPORTED:
                classes[name] = (meta, members)
    if not classes:
        raise ValueError(f'{path} has no public AbilityWar classes')
    return classes


def differences(before, after):
    for key in sorted(before.keys() | after.keys()):
        old, new = before.get(key), after.get(key)
        if old == new:
            continue
        if key == 'flags':
            # Allow widening access, making a class/method concrete or removing final.
            if old & PROTECTED and new & PUBLIC:
                old = old & ~PROTECTED | PUBLIC
            if old & ~new & ~(FINAL | ABSTRACT) == 0 and new & ~old == 0:
                continue
        elif key == 'constants' and new[:len(old)] == old:
            continue  # appending enum constants preserves existing ordinals
        elif key == 'major' and new < old:
            continue
        yield key


def compare(baseline, candidate):
    failures, additions = [], []
    for name in sorted(baseline.keys() | candidate.keys()):
        if name not in candidate:
            failures.append(f'removed class {name}')
            continue
        if name not in baseline:
            additions.append(f'class {name}')
            continue
        before, old = baseline[name]
        after, new = candidate[name]
        for key in differences(before, after):
            failures.append(f'{name} changed {key}')
        for member in sorted(old.keys() | new.keys()):
            kind, ident, descriptor = member
            label = f'{kind} {name}.{ident} {descriptor}'
            if member not in new:
                failures.append(f'removed {label}')
            elif member not in old:
                if new[member]['flags'] & ABSTRACT and 'AnnotationDefault' not in new[member]:
                    failures.append(f'new abstract {label}')
                else:
                    additions.append(label)
            else:
                for key in differences(old[member], new[member]):
                    failures.append(f'{label} changed {key}')
    return failures, additions


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('baseline', type=Path)
    parser.add_argument('candidate', type=Path)
    args = parser.parse_args()
    try:
        baseline, candidate = read_api(args.baseline), read_api(args.candidate)
    except (BadZipFile, OSError, IndexError, ValueError) as error:
        parser.error(str(error))
    failures, additions = compare(baseline, candidate)
    for addition in additions:
        print('+', addition)
    for failure in failures:
        print('!', failure)
    members = [(kind, attrs['flags']) for _, entries in baseline.values()
               for (kind, _, _), attrs in entries.items()]
    print(f"ABI: {len(baseline)} classes, {len(members)} members "
          f"({sum(1 for kind, flags in members if kind == 'method' and flags & BRIDGE)} bridges), "
          f"{len(additions)} additions, {len(failures)} incompatibilities")
    return int(bool(failures))


if __name__ == '__main__':
    raise SystemExit(main())
