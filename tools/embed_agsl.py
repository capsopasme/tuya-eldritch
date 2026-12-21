#!/usr/bin/env python3
"""把 tools/shaders/*.agsl 嵌成 Java 文本块（gfx/Agsl_*.java）。改了着色器之后重新跑一遍：python3 tools/embed_agsl.py"""
import os, sys

ROOT = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(ROOT, '..', 'android', 'app', 'src', 'main', 'java', 'io', 'github', 'capsopasme', 'tuya', 'gfx')
PKG = 'io.github.capsopasme.tuya.gfx'

for name in sorted(os.listdir(os.path.join(ROOT, 'shaders'))):
    if not name.endswith('.agsl'):
        continue
    base = name[:-5]
    cls = 'Agsl' + base[0].upper() + base[1:]
    src = open(os.path.join(ROOT, 'shaders', name), encoding='utf-8').read()
    assert '"""' not in src and '\\' not in src, name
    body = src.rstrip('\n')
    java = (f'package {PKG};\n\n'
            f'/** 由 tools/embed_agsl.py 从 tools/shaders/{name} 生成，不要手改。 */\n'
            f'final class {cls} {{\n'
            f'    private {cls}() {{\n    }}\n\n'
            f'    static final String SRC = """\n{body}\n""";\n}}\n')
    open(os.path.join(OUT, cls + '.java'), 'w', encoding='utf-8').write(java)
    print('wrote', cls + '.java', len(src), 'bytes')
