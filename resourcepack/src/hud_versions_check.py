"""owner 2026-12-15 ("make sure every single hud change is compatible with every version 1.21.1+"): checks the HUD shader
overlays of the pack against the real client jars, without a client.

    python resourcepack/src/hud_versions_check.py [--zip PACK.zip]      (default: the live pack)
    python resourcepack/src/hud_versions_check.py --fresh               (what overlay_hud.py would write, on a temp copy)

1. pack.mcmeta: which overlay each client jar on disk would load (its pack format from version.json, the overlay rules
   of 1.21.1 ("formats") and 1.21.9+ (min_format / max_format, "formats" required with equal bounds once any entry
   reaches a pre-65 format; read from 26.3's PackFormat$IntermediaryFormat)).
2. Compiles every overlay shader the way its client does:
   1.21.1 / 1.21.11  this PC's OpenGL driver (#moj_import resolved from the jar's shaders/include), linked with the
                     jar's vanilla fragment shader, so the vertex outputs must match;
   26.3              shaderc for Vulkan 1.2 like the 26.3 client (GlslCompiler), once per define set of every pipeline
                     that uses core/text, plus the vanilla file as a control; the GUI variant is also linked on GL.
3. Runs the vertex shaders on the GPU (transform feedback) on sample boss bar glyph quads (every marker, shadows, the
   Meltdown minimap, the Bingo card, plain text, world text, 1.21.1 TAB list vertices) at several window sizes / GUI
   scales and checks them against the layout in com.mcm.McmTopHud's javadoc (Bingo card: bingo_hud.py / CardHud) and
   against the previous (HEAD) 1.21.1 shader.

Needs the Minecraft launcher's files only (client jars in ~/.minecraft/versions, LWJGL in ~/.minecraft/libraries) and
the JDK at C:/Users/LeonS/Desktop/java. Downloads nothing. Exit code 0 = everything passed.
"""
import json
import math
import os
import re
import struct
import subprocess
import sys
import tempfile
import zipfile

HERE = os.path.dirname(os.path.abspath(__file__))
REPO = os.path.dirname(os.path.dirname(HERE))
sys.path.insert(0, HERE)
import overlay_hud as oh   # noqa: E402
import bingo_hud as bh     # noqa: E402

MC = os.path.join(os.path.expanduser('~'), 'AppData', 'Roaming', '.minecraft')
VERSIONS = ['1.21.1', '1.21.11', '26.3']
JAVA_HOME = r'C:\Users\LeonS\Desktop\java'
LIB = os.path.join(MC, 'libraries', 'org', 'lwjgl')
WANT = {'1.21.1': 'mcm_hud_1211', '1.21.11': 'mcm_hud_12111', '26.3': 'mcm_hud_263'}
# pipelines that use core/text in 26.3 (RenderPipelines: TEXT, TEXT_GRAYSCALE, GUI_TEXT, GUI_TEXT_GRAYSCALE,
# TEXT_POLYGON_OFFSET, TEXT_SEE_THROUGH, TEXT_GRAYSCALE_SEE_THROUGH and their OIT variants)
DEFINE_SETS_26 = [[], ['IS_GRAYSCALE'], ['IS_GUI'], ['IS_GUI', 'IS_GRAYSCALE'], ['IS_SEE_THROUGH'],
                  ['IS_GRAYSCALE', 'IS_SEE_THROUGH'], ['OIT', 'OIT_ACCUMULATE'], ['OIT', 'OIT_ALPHA_ONLY'],
                  ['OIT', 'OIT_ACCUMULATE', 'IS_GRAYSCALE']]

fails = []


def check(ok, what):
    print(('  ok   ' if ok else '  FAIL ') + what)
    if not ok:
        fails.append(what)


# ============================================================ jars
class Jar:
    def __init__(self, v):
        self.v = v
        self.z = zipfile.ZipFile(os.path.join(MC, 'versions', v, v + '.jar'))
        pv = json.loads(self.z.read('version.json'))['pack_version']
        self.fmt = (pv['resource'], 0) if 'resource' in pv else (pv['resource_major'], pv['resource_minor'])

    def shader(self, path):
        return self.z.read('assets/minecraft/shaders/' + path).decode()

    def include_dir(self, tmp):
        d = os.path.join(tmp, 'inc_' + self.v)
        if not os.path.isdir(d):
            for n in self.z.namelist():
                if n.startswith('assets/minecraft/shaders/include/') and not n.endswith('/'):
                    p = os.path.join(d, n.rsplit('/', 1)[1])
                    os.makedirs(d, exist_ok=True)
                    with open(p, 'wb') as f:
                        f.write(self.z.read(n))
        return d

    def preprocess(self, src, defines=()):
        """#moj_import / #include from the jar (each file once, #version lines of includes dropped), defines after the
        #version / #extension lines, as the client's preprocessors do."""
        seen = set()
        pat = re.compile(r'^#(?:moj_import|include) <([^>]*)>[^\n]*$', re.M)

        def inc(m):
            name = m.group(1).split(':')[-1]
            if name in seen:
                return ''
            seen.add(name)
            body = re.sub(r'^#version.*$', '', self.shader('include/' + name), flags=re.M)
            return pat.sub(inc, body)

        lines = pat.sub(inc, src).split('\n')
        at = max(i for i, l in enumerate(lines[:6]) if l.startswith('#version') or l.startswith('#extension')) + 1
        return '\n'.join(lines[:at] + [f'#define {d}' for d in defines] + lines[at:])


# ============================================================ 1. pack.mcmeta
def overlays_for(meta, fmt):
    """Directories a client of pack format fmt (major, minor) loads, under its own rules."""
    out = []
    for e in meta.get('overlays', {}).get('entries', []):
        if fmt[0] >= 65 and 'min_format' in e:
            lo, hi = e['min_format'], e['max_format']
            lo = tuple(lo) if isinstance(lo, list) else (lo, 0)
            hi = tuple(hi) if isinstance(hi, list) else (hi, 2 ** 31 - 1)
            if lo <= fmt <= hi:
                out.append(e['directory'])
        else:
            f = e['formats']
            lo, hi = (f, f) if isinstance(f, int) else (f['min_inclusive'], f['max_inclusive']) if isinstance(f, dict) else (f[0], f[-1])
            if lo <= fmt[0] <= hi:
                out.append(e['directory'])
    return out


def check_meta(meta, jars):
    print('pack.mcmeta overlays')
    entries = meta['overlays']['entries']
    old = any((e['formats'][0] if isinstance(e['formats'], list) else e['formats']) <= 64 for e in entries if 'formats' in e)
    for e in entries:
        if 'min_format' in e:
            f = e.get('formats')
            ok = not old or (isinstance(f, list) and f[0] == e['min_format'] and f[-1] in (e['max_format'], 64))
            check(ok, f"{e['directory']}: min/max_format {e['min_format']}..{e['max_format']} with matching 'formats' {f} (1.21.9+ rule)")
        else:
            check('formats' in e and (e['formats'][-1] if isinstance(e['formats'], list) else e['formats']) <= 64,
                  f"{e['directory']}: old-style entry only below format 65")
    p = meta['pack']
    for j in jars.values():
        ok_range = p['min_format'] <= j.fmt[0] <= p['max_format']
        got = overlays_for(meta, j.fmt)
        check(ok_range and got == [WANT[j.v]], f'{j.v} (pack format {j.fmt[0]}.{j.fmt[1]}): pack accepted, loads {got}')


# ============================================================ java helpers
def cp(*jars):
    return ';'.join(os.path.join(LIB, *j.split('/')) for j in jars)


GL_CP = cp('lwjgl/3.3.3/lwjgl-3.3.3.jar', 'lwjgl/3.3.3/lwjgl-3.3.3-natives-windows.jar',
           'lwjgl-glfw/3.3.3/lwjgl-glfw-3.3.3.jar', 'lwjgl-glfw/3.3.3/lwjgl-glfw-3.3.3-natives-windows.jar',
           'lwjgl-opengl/3.3.3/lwjgl-opengl-3.3.3.jar', 'lwjgl-opengl/3.3.3/lwjgl-opengl-3.3.3-natives-windows.jar')
SPV_CP = cp('lwjgl/3.4.3/lwjgl-3.4.3.jar', 'lwjgl/3.4.3/lwjgl-3.4.3-natives-windows.jar',
            'lwjgl-shaderc/3.4.3/lwjgl-shaderc-3.4.3.jar', 'lwjgl-shaderc/3.4.3/lwjgl-shaderc-3.4.3-natives-windows.jar')


def javac(tmp):
    for cls, path in (('GlCheck', GL_CP), ('SpvCheck', SPV_CP)):
        d = os.path.join(tmp, cls)
        os.makedirs(d, exist_ok=True)
        r = subprocess.run([os.path.join(JAVA_HOME, 'bin', 'javac'), '-d', d, '-cp', path,
                            os.path.join(HERE, 'hud_check', cls + '.java')], capture_output=True, text=True)
        if r.returncode:
            raise SystemExit(r.stdout + r.stderr)


def java(tmp, cls, args):
    path = os.path.join(tmp, cls) + ';' + (GL_CP if cls == 'GlCheck' else SPV_CP)
    r = subprocess.run([os.path.join(JAVA_HOME, 'bin', 'java'), '-cp', path, cls] + args, capture_output=True, text=True)
    return r.returncode, (r.stdout + r.stderr).strip()


def write(tmp, name, text):
    p = os.path.join(tmp, name)
    with open(p, 'w', encoding='utf-8', newline='\n') as f:
        f.write(text)
    return p


# ============================================================ 2. compile
def compile_all(tmp, pack, jars):
    print('compile')
    j1, j11, j26 = jars['1.21.1'], jars['1.21.11'], jars['26.3']
    for name in oh.TAB_SHADERS:
        vs = pack.read(f'mcm_hud_1211/assets/minecraft/shaders/core/{name}.vsh').decode()
        prog = json.loads(pack.read(f'mcm_hud_1211/assets/minecraft/shaders/core/{name}.json'))
        fs = j1.shader('core/' + prog['fragment'].split(':')[-1].split('/')[-1] + '.fsh')
        rc, log = java(tmp, 'GlCheck', ['link', write(tmp, f'121_{name}.vsh', j1.preprocess(vs)), write(tmp, f'121_{name}.fsh', j1.preprocess(fs))])
        check(rc == 0, f'1.21.1 {name}: GL compile + link with the vanilla fragment shader' + ('' if rc == 0 else '\n' + log))
        used = set(re.findall(r'uniform\s+\w+\s+(\w+)\s*;', vs))
        declared = {u['name'] for u in prog['uniforms']} | {s['name'] for s in prog.get('samplers', [])}
        check(used <= declared, f'1.21.1 {name}.json declares every uniform the shader uses {sorted(used - declared) or ""}')
    vs = pack.read('mcm_hud_12111/assets/minecraft/shaders/core/rendertype_text.vsh').decode()
    rc, log = java(tmp, 'GlCheck', ['link', write(tmp, '12111_text.vsh', j11.preprocess(vs)),
                                    write(tmp, '12111_text.fsh', j11.preprocess(j11.shader('core/rendertype_text.fsh')))])
    check(rc == 0, '1.21.11 rendertype_text: GL compile + link with the vanilla fragment shader' + ('' if rc == 0 else '\n' + log))

    vs = pack.read('mcm_hud_263/assets/minecraft/shaders/core/text.vsh').decode()
    ours, vanilla = write(tmp, '263_text.vsh', vs), write(tmp, '263_vanilla_text.vsh', j26.shader('core/text.vsh'))
    inc = j26.include_dir(tmp)
    for defs in DEFINE_SETS_26:
        rc0, _ = java(tmp, 'SpvCheck', [inc, vanilla, 'vert'] + defs)
        rc, log = java(tmp, 'SpvCheck', [inc, ours, 'vert'] + defs)
        check(rc0 == 0 and rc == 0, f'26.3 text.vsh, shaderc Vulkan 1.2, defines {defs or "none"} (vanilla control: {"ok" if rc0 == 0 else "FAILED"})'
              + ('' if rc == 0 else '\n' + log))
    broken = write(tmp, '263_broken.vsh', vs.replace('vec4 col = mcm_hud(pos, Color);', 'vec4 col = mcm_hud(pos, Colour);'))
    rc, _ = java(tmp, 'SpvCheck', [inc, broken, 'vert', 'IS_GUI'])
    check(rc != 0, '26.3 negative control: a deliberately broken copy is rejected by the shaderc check')
    rc, log = java(tmp, 'GlCheck', ['link', write(tmp, '263_gui.vsh', j26.preprocess(vs, ['IS_GUI'])),
                                    write(tmp, '263_gui.fsh', j26.preprocess(j26.shader('core/text.fsh'), ['IS_GUI']))])
    check(rc == 0, '26.3 text (IS_GUI): GL compile + link with the vanilla fragment shader' + ('' if rc == 0 else '\n' + log))


# ============================================================ 3. transform
def ortho(gw, gh, near, far):
    return [2 / gw, 0, 0, 0, 0, -2 / gh, 0, 0, 0, 0, -2 / (far - near), 0, -1, 1, -(far + near) / (far - near), 1]


PERSP = [1.0, 0, 0, 0, 0, 1.7, 0, 0, 0, 0, -1.0002, -1, 0, 0, -0.10001, 0]
IDENT_Z = lambda z: [1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, z, 1]   # noqa: E731

SCREENS = [(1920, 1080, 3), (1366, 768, 2), (2560, 1440, 4), (1365, 767, 2), (1280, 720, 1), (1920, 1080, 2), (1920, 1080, 4),
           (1024, 768, 3)]   # owner 2026-12-18: + 1080p at GUI scale 2 / 4 and a narrow 4:3 screen (Bingo card lifted)
MARK = {0: (254, 1, 100), 1: (254, 1, 112), 2: (254, 1, 124), 3: (254, 1, 136), 4: (254, 1, 148)}


def shadow_of(c):
    return tuple(int(v * 0.25) for v in c)


class Case:
    """One glyph quad (4 vertices TL, BL, BR, TR as the font emits them) with its expected screen rectangle."""

    def __init__(self, what, verts, expect):
        self.what, self.verts, self.expect = what, verts, expect


def quad(x0, y0, w, h, z, rgb, a=255):
    return [(x0, y0, z, rgb, a), (x0, y0 + h, z, rgb, a), (x0 + w, y0 + h, z, rgb, a), (x0 + w, y0, z, rgb, a)]


TLX = 40  # owner 2026-12-18: top-left pieces (team row, minimap, skin faces) sit 40 GUI px further right (overlay_hud.py tlx)


def cases(gw, gh):
    giw, gih = float(math.ceil(gw - 0.01)), float(math.ceil(gh - 0.01))
    cx = (int(giw) // 2)
    out = []
    # (mode, pen x from the overlay origin, width, ascent, height) as McmTopHud draws them (javadoc layout)
    glyphs = [(0, 5, 8, 8, 8, 'team row icon 0: x 5..13'), (0, 15, 8, 8, 8, 'team row icon 1: x 15..23'),
              (0, 2, 64, 10, 13, 'team row plate: y 4..17'), (1, -89, 9, 8, 9, 'sword at right - 89'),
              (1, -101, 6, 7, 8, 'kill digit, right-aligned to right - 95'), (2, -8, 16, 12, 16, 'team logo: top at gui height - 53'),
              (3, 0, 40, 16, 16, 'game status: centre + 10, logo row'), (4, -20, 40, 16, 16, 'hidden centring copy')]
    for row in (0, 1, 2):
        y0 = 3 + 19 * row
        for mode, a, w, asc, h, what in glyphs:
            top = y0 + 7 - asc
            v = quad(cx + a, top, w, h, 0.03, MARK[mode])
            sv = quad(cx + a + 1, top + 1, w, h, 0.0, shadow_of(MARK[mode]))
            yr = top - y0
            if mode == 0:
                ex, ey = a + TLX, yr + 7
            elif mode == 1:
                ex, ey = gw + a, yr + 7
            elif mode in (2, 3):
                ex, ey = cx + a + (10 if mode == 3 else 0), yr + gih - 48
            else:
                ex, ey = None, -100
            out.append(Case(f'row {row} {what}', v, ('rect', ex, ey, w, h, 1.0 if mode != 4 else 0.0, (1, 1, 1))))
            out.append(Case(f'row {row} {what} (shadow)', sv, ('rect', None if ex is None else ex + 1, ey + 1 if mode != 4 else -100, w, h, 0.0, None)))
        # Meltdown minimap: R 253, G = top, B = height (ascent 7), panel 89 / cell 9 / arrow 7
        for g, b, a, w in ((40, 89, -44, 89), (52, 9, -30, 9), (61, 7, 3, 7)):
            out.append(Case(f'row {row} minimap glyph G {g} B {b}', quad(cx + a, y0, w, b, 0.03, (253, g, b)),
                            ('rect', a + 4 + TLX, g, w, b, 1.0, (1, 1, 1))))
            out.append(Case(f'row {row} minimap shadow G {g} B {b}', quad(cx + a + 1, y0 + 1, w, b, 0.0, shadow_of((253, g, b))),
                            ('gone', -300) if g >= 24 else ('same',)))
        # owner 2026-12-16: skin-face pixels (1 x 9 glyph, ascent 8 - 8192): top-left like the team icons, own colour kept
        for a, rgb in ((15, (200, 150, 120)), (22, (254, 1, 100)), (16, (63, 0, 25))):
            top = y0 + 7 - (8 - 8192)
            out.append(Case(f'row {row} skin face pixel x {a} colour {rgb}', quad(cx + a, top, 1, 9, 0.03, rgb),
                            ('rect', a + TLX, -1 + 7, 1, 9, 1.0, tuple(v / 255.0 for v in rgb))))
            sh = shadow_of(rgb)
            out.append(Case(f'row {row} skin face pixel x {a} colour {rgb} (shadow)', quad(cx + a + 1, top + 1, 1, 9, 0.0, sh),
                            ('rect', a + 1 + TLX, 7, 1, 9, 1.0, tuple(v / 255.0 for v in sh))))
        # owner 2026-12-18: Bingo card (CardHud / bingo_hud.py): R 252, G / B = top inside the card (y & 255, 200 + (y >> 8)),
        # x = pen from the centre (card x 221 there); bottom-right corner, scaled to the screen (bh.card_place); shadow gone
        bx, by, f = bh.card_place(gw, gh)
        for X, Y, w, h, what in ((0, 0, 147, 147, 'frame tile'), (27, 27, 75, 75, 'square'), (31, 30, 67, 7, 'coin bar'),
                                 (48, 41, 32, 32, 'icon'), (40, 90, 6, 8, 'text'), (414, 339, 75, 75, 'square row 5'),
                                 (48, 363, 33, 28, 'check'), (2, 2, 40, 40, 'ring'), (36, 5, 16, 16, 'label')):
            col = (bh.MARK_R, Y & 255, bh.B0 + (Y >> 8))
            out.append(Case(f'row {row} bingo card {what} X {X} Y {Y}', quad(cx + X - bh.HALF, y0, w, h, 0.03, col),
                            ('rect', bx + f * X, by + f * Y, f * w, f * h, 1.0, (1, 1, 1))))
            out.append(Case(f'row {row} bingo card {what} shadow', quad(cx + X - bh.HALF + 1, y0 + 1, w, h, 0.0, shadow_of(col)),
                            ('gone', -300)))
        for X, r, rgb in ((10, 0, (180, 132, 92)), (31, 7, (59, 34, 16)), (19, 4, (254, 1, 100))):
            top = y0 + bh.FACE_LIFT + 256 * r
            out.append(Case(f'row {row} bingo card face pixel X {X} row {r}', quad(cx + X - bh.HALF, top, 3, 7, 0.03, rgb),
                            ('rect', bx + f * X, by + f * (bh.FACE_Y + 3 * r), f * 3, f * 7, 1.0, tuple(v / 255.0 for v in rgb))))
            out.append(Case(f'row {row} bingo card face pixel X {X} row {r} (shadow)', quad(cx + X - bh.HALF + 1, top + 1, 3, 7, 0.0, shadow_of(rgb)),
                            ('gone', -300)))
        out.append(Case(f'row {row} plain text (unchanged)', quad(cx - 30, y0, 6, 8, 0.03, (255, 85, 85)), ('same',)))
        out.append(Case(f'row {row} timer label white (unchanged)', quad(cx - 10, y0, 6, 8, 0.03, (255, 255, 255)), ('same',)))
    return out


def run_xfb(tmp, tag, vs_src, cs, uniforms):
    vb = bytearray()
    for c in cs:
        for (x, y, z, rgb, a) in c.verts:
            vb += struct.pack('<3f4B2f2h', x, y, z, rgb[0], rgb[1], rgb[2], a, 0.0, 0.0, 240, 240)
    vp = os.path.join(tmp, tag + '.bin')
    with open(vp, 'wb') as f:
        f.write(vb)
    up = write(tmp, tag + '.uni', '\n'.join(uniforms) + '\n')
    op = os.path.join(tmp, tag + '.out')
    rc, log = java(tmp, 'GlCheck', ['xfb', write(tmp, tag + '.vsh', vs_src), vp, up, op])
    if rc:
        return None, log
    rows = [list(map(float, l.split())) for l in open(op).read().split('\n') if l.strip()]
    return rows, log


def to_gui(r, gw, gh):
    x, y, z, w = r[0:4]
    return ((x / w + 1) / 2 * gw, (1 - y / w) / 2 * gh, r[4:8])


def verify_case(c, outs, gw, gh, persp=False):
    pts = [to_gui(o, gw, gh) for o in outs] if not persp else outs
    e = c.expect
    if persp:
        return True
    if e[0] == 'same':   # position and colour untouched
        return all(abs(p[0] - v[0]) < 1e-3 and abs(p[1] - v[1]) < 1e-3 and
                   all(abs(p[2][i] - v[3][i] / 255.0) < 1e-3 for i in range(3)) for p, v in zip(pts, c.verts))
    if e[0] == 'gone':
        return all(abs(p[1] - e[1]) < 1e-3 for p in pts)
    _, ex, ey, w, h, alpha, rgb = e
    xs = [ex, ex, ex + w, ex + w] if ex is not None else None
    ys = [ey, ey + h, ey + h, ey] if ey != -100 else [-100] * 4
    for k, p in enumerate(pts):
        if xs is not None and abs(p[0] - xs[k]) > 1e-3:
            return False
        if abs(p[1] - ys[k]) > 1e-3:
            return False
        if abs(p[2][3] - alpha * (c.verts[k][4] / 255.0)) > 1e-3:
            return False
        if rgb is not None and alpha > 0 and any(abs(p[2][i] - rgb[i]) > 1e-3 for i in range(3)):
            return False
    return True


def transform_all(tmp, pack, jars):
    print('transform (GPU, transform feedback)')
    j1, j11, j26 = jars['1.21.1'], jars['1.21.11'], jars['26.3']
    old_src = subprocess.run(['git', 'show', 'HEAD:resourcepack/src/overlay_hud.py'], cwd=REPO, capture_output=True,
                             text=True, encoding='utf-8').stdout
    old_ns = {'__name__': 'overlay_hud_head', '__file__': os.path.join(HERE, 'overlay_hud.py')}
    exec(compile(old_src, 'overlay_hud_head', 'exec'), old_ns)
    shaders = {
        'head-1.21.1': (j1, old_ns['VSH'], []),
        '1.21.1': (j1, pack.read('mcm_hud_1211/assets/minecraft/shaders/core/rendertype_text.vsh').decode(), []),
        '1.21.11': (j11, pack.read('mcm_hud_12111/assets/minecraft/shaders/core/rendertype_text.vsh').decode(), []),
        '26.3': (j26, pack.read('mcm_hud_263/assets/minecraft/shaders/core/text.vsh').decode(), ['IS_GUI']),
    }
    for (W, H, s) in SCREENS:
        gw, gh = W / s, H / s
        cs = cases(gw, gh)
        results = {}
        for tag, (jar, src, defs) in shaders.items():
            near_far = (1000, 21000) if jar.v == '1.21.1' else (1000, 11000)
            uni = [('mat4 ProjMat ' + ' '.join(map(str, ortho(gw, gh, *near_far)))),
                   'mat4 ModelViewMat ' + ' '.join(map(str, IDENT_Z(-11000))), 'int FogShape 0',
                   'vec4 ColorModulator 1 1 1 1', f'vec2 ScreenSize {W} {H}']
            res, log = run_xfb(tmp, f'xfb_{tag}_{W}x{H}', jar.preprocess(src, defs), cs, uni)
            if res is None:
                check(False, f'{tag} {W}x{H}@{s}: transform run\n{log}')
                continue
            results[tag] = res
            bad = [c.what for i, c in enumerate(cs) if not verify_case(c, res[4 * i:4 * i + 4], gw, gh)]
            if tag == 'head-1.21.1':   # reference only: the previous shader (its game-status bug is shown, not failed)
                print(f'  info {tag} {W}x{H}: quads off the layout: ' + (', '.join(sorted(set(b.split(' ', 2)[2] for b in bad))) or 'none'))
                continue
            check(not bad, f'{tag:11s} {W}x{H} GUI scale {s} (gui {gw:g} x {gh:g}): {len(cs)} glyph quads where McmTopHud puts them'
                  + ('' if not bad else ': ' + '; '.join(bad[:6])))
        # the same screen position and colour as the HEAD 1.21.1 shader, except the game status glyphs (fixed here: the
        # HEAD shader folded their top edge into the boss bar row above)
        ref = results.get('head-1.21.1')
        for tag, res in results.items():
            if tag == 'head-1.21.1' or ref is None:
                continue
            diff, fixed = [], 0
            for i in range(len(res)):
                a, b = to_gui(res[i], gw, gh), to_gui(ref[i], gw, gh)
                if abs(a[0] - b[0]) > 1e-3 or abs(a[1] - b[1]) > 1e-3 or any(abs(x - y) > 1e-4 for x, y in zip(a[2], b[2])):
                    w_ = cs[i // 4].what
                    if 'game status' in w_ or 'skin face' in w_ or 'bingo card' in w_ or (('team row' in w_ or 'minimap' in w_) and abs(a[0] - b[0] - TLX) < 1e-3):
                        fixed += 1
                    else:
                        diff.append(cs[i // 4].what)
            check(not diff, f'{tag:11s} {W}x{H}: same screen position and colour as the HEAD 1.21.1 shader for every vertex'
                  + f' ({fixed} game-status / skin-face / bingo-card / moved top-left vertices differ: the fix / new / owner 2026-12-18 shift)' + ('' if not diff else ': ' + '; '.join(sorted(set(diff))[:6])))
    # world text (perspective projection) keeps the vanilla position for marker colours too
    gw, gh = 640.0, 360.0
    world = [Case('world text with a marker colour', quad(0.2, 0.1, 0.1, 0.1, -2.0, MARK[k]), ('same',)) for k in MARK] + \
            [Case('world text with the minimap colour', quad(0.2, 0.1, 0.1, 0.1, -2.0, (253, 40, 89)), ('same',)),
             Case('world text with the Bingo card colour', quad(0.2, 0.1, 0.1, 0.1, -2.0, (252, 17, 200)), ('same',))]
    for tag in ('1.21.1', '1.21.11', '26.3'):
        jar, src, defs = shaders[tag]
        defs = []   # 26.3: the world text variant (no IS_GUI)
        uni = ['mat4 ProjMat ' + ' '.join(map(str, PERSP)), 'mat4 ModelViewMat ' + ' '.join(map(str, IDENT_Z(0))), 'int FogShape 0',
               'vec4 ColorModulator 1 1 1 1', 'vec2 ScreenSize 1920 1080']
        res, log = run_xfb(tmp, f'xfb_world_{tag}', jar.preprocess(src, defs), world, uni)
        ok = res is not None
        if ok:
            for i, c in enumerate(world):
                for k in range(4):
                    x, y, z, rgb, a = c.verts[k]
                    exp = [PERSP[0] * x, PERSP[5] * y, PERSP[10] * z + PERSP[14], -z]
                    ok &= all(abs(res[4 * i + k][j] - exp[j]) < 1e-3 for j in range(4))
                    ok &= all(abs(res[4 * i + k][4 + j] - rgb[j] / 255.0) < 1e-3 for j in range(3))
        check(ok, f'{tag:11s} world text (perspective): marker colours untouched' + ('' if res is not None else '\n' + log))
    # 1.21.1 TAB list (z 2800) is scaled exactly as before
    tab = [Case('tab text', quad(300.0, 20.0, 6, 8, 2800.03, (255, 255, 85)), ('same',)),
           Case('tab shadow', quad(301.0, 21.0, 6, 8, 2800.0, (63, 63, 21)), ('same',))]
    outs = {}
    for tag in ('head-1.21.1', '1.21.1'):
        jar, src, defs = shaders[tag]
        for (W, H, s) in SCREENS:
            gw, gh = W / s, H / s
            uni = ['mat4 ProjMat ' + ' '.join(map(str, ortho(gw, gh, 1000, 21000))), 'mat4 ModelViewMat ' + ' '.join(map(str, IDENT_Z(-11000))),
                   'int FogShape 0', f'vec2 ScreenSize {W} {H}']
            res, _ = run_xfb(tmp, f'xfb_tab_{tag}_{W}', jar.preprocess(src, defs), tab, uni)
            outs[(tag, W)] = res
    same = all(outs[('1.21.1', W)] is not None and outs[('1.21.1', W)] == outs[('head-1.21.1', W)] for (W, _, _) in SCREENS)
    moved = all(outs[('1.21.1', W)] is not None for (W, _, _) in SCREENS)
    check(same and moved, '1.21.1     TAB list vertices (z 2800): scaled exactly as by the HEAD shader at every screen size')


def main(argv):
    zpath = argv[argv.index('--zip') + 1] if '--zip' in argv else oh.LIVE
    if '--fresh' in argv:   # check what overlay_hud.py would write, on a temp copy of the live pack
        import shutil
        fresh = os.path.join(tempfile.mkdtemp(), 'fresh.zip')
        shutil.copyfile(oh.LIVE, fresh)
        oh.write_zip(fresh, oh.build(oh.LIVE, oh.JAR)[0])
        zpath = fresh
    pack = zipfile.ZipFile(zpath)
    meta = json.loads(pack.read('pack.mcmeta'))
    jars = {v: Jar(v) for v in VERSIONS}
    print('pack', zpath)
    for j in jars.values():
        print(f'  {j.v}: resource pack format {j.fmt[0]}.{j.fmt[1]}')
    check_meta(meta, jars)
    with tempfile.TemporaryDirectory() as tmp:
        javac(tmp)
        compile_all(tmp, pack, jars)
        transform_all(tmp, pack, jars)
    print('\n' + ('ALL PASSED' if not fails else f'{len(fails)} FAILED'))
    return 1 if fails else 0


if __name__ == '__main__':
    sys.exit(main(sys.argv[1:]))
