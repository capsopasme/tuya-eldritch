#!/usr/bin/env python3
"""把 tools/shaders/*.agsl 嵌成 Java 文本块（gfx/Agsl_*.java）。改了着色器之后重新跑一遍：python3 tools/embed_agsl.py"""
import os, re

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
    # 注释和缩进只给人看：嵌进 APK 的那份去掉，手机上编译着色器时少扫一遍
    lines = (re.sub(r'\s*//.*$', '', l).strip() for l in src.split('\n'))
    body = '\n'.join(l for l in lines if l)
    java = (f'package {PKG};\n\n'
            f'/** 由 tools/embed_agsl.py 从 tools/shaders/{name} 生成，不要手改。 */\n'
            f'final class {cls} {{\n'
            f'    private {cls}() {{\n    }}\n\n'
            f'    static final String SRC = """\n{body}\n""";\n}}\n')
    open(os.path.join(OUT, cls + '.java'), 'w', encoding='utf-8').write(java)
    print('wrote', cls + '.java', len(src), '->', len(body), 'chars')
