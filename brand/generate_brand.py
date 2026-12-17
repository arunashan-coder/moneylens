"""RupeeThread brand generator.

One geometry source for every brand asset: SVG library, PNG renders, Android VectorDrawables and the
numbers used by the Compose BrandMark (app/.../DesignSystem.kt). Run from the repository root:

    python3 brand/generate_brand.py

Requires rsvg-convert (librsvg) and Plus Jakarta Sans (OFL, brand/PlusJakartaSans-OFL.txt) installed for PNG text.
All artwork here is original; no third-party graphics are used.
"""
import os, subprocess

ROOT = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(ROOT, "rupeethread")
RES = os.path.join(ROOT, "..", "app", "src", "main", "res", "drawable")

# ---------------------------------------------------------------- tokens (docs/brand/BRAND_BOOK.md)
MIDNIGHT = "#0B1525"; MIDNIGHT_2 = "#101C2E"; CARD = "#162235"; BORDER = "#294052"
MINT = "#4CE5BA"; EMERALD = "#0D9488"; ACCENT = "#7FFFE2"; LAVENDER = "#A89CFF"
TEXT = "#F8FAFC"; TEXT_2 = "#9EB8C9"; INK = "#0B1525"; PAPER = "#FFFFFF"; INK_2 = "#4A5D70"

# ---------------------------------------------------------------- mark geometry (founder-supplied logo, 120 x 120 grid)
# Two threads start at separate transaction points, cross once and meet at a shared node: separate
# transactions joined into one story. Paths, stroke and colours are taken unchanged from the supplied SVG.
GRID = 120.0
THREADS = ["M27 83 C18 33 98 42 88 21", "M29 97 C97 90 25 21 88 21"]
NODES = [(27, 83, 5), (29, 97, 5), (88, 21, 6)]
SW = 8.0
TILE_BG = "#122B38"; TILE_EDGE = "#26515B"; NODE = "#5CF3CC"
GRAD = ("#7FFFE2", "#0D9488")            # thread gradient on dark
GRAD_LIGHT = ("#0D9488", "#0A6B62")      # deeper variant so the mark holds contrast on white
NODE_LIGHT = "#0D9488"
_gid = [0]

def mark(s, dx, dy, on="dark", mono=None):
    """The mark (no tile) scaled from the 120 grid by s and placed at (dx, dy)."""
    _gid[0] += 1; gid = f"tg{_gid[0]}"
    if mono:
        stroke, node, defs = mono, mono, ""
    else:
        g0, g1 = GRAD if on == "dark" else GRAD_LIGHT
        defs = (f'<defs><linearGradient id="{gid}" x1="0" y1="0" x2="1" y2="1"><stop offset="0%" stop-color="{g0}"/>'
                f'<stop offset="100%" stop-color="{g1}"/></linearGradient></defs>')
        stroke, node = f"url(#{gid})", NODE if on == "dark" else NODE_LIGHT
    paths = "".join(f'<path d="{d}" fill="none" stroke="{stroke}" stroke-width="{SW}" stroke-linecap="round"/>' for d in THREADS)
    dots = "".join(f'<circle cx="{x}" cy="{y}" r="{r}" fill="{node}"/>' for x, y, r in NODES)
    return f'{defs}<g transform="translate({dx:.2f},{dy:.2f}) scale({s:.4f})">{paths}{dots}</g>'

def tile(s, dx, dy, edge=True):
    """The supplied rounded tile with the mark, as in the original file."""
    e = f' stroke="{TILE_EDGE}" stroke-width="1"' if edge else ""
    return (f'<g transform="translate({dx:.2f},{dy:.2f}) scale({s:.4f})"><rect x="4" y="4" width="112" height="112" rx="30" fill="{TILE_BG}"{e}/></g>'
            + mark(s, dx, dy))

def wordmark(x, y, size, rupee=TEXT, thread=MINT, anchor="start"):
    return (f'<text x="{x}" y="{y}" text-anchor="{anchor}" font-family="Plus Jakarta Sans" font-weight="800" '
            f'font-size="{size}" letter-spacing="{-0.02*size:.2f}" fill="{rupee}">Rupee<tspan dx="{-0.045*size:.2f}" fill="{thread}">Thread</tspan></text>')

def text(x, y, size, s, fill, weight=500, anchor="start"):
    return f'<text x="{x}" y="{y}" text-anchor="{anchor}" font-family="Plus Jakarta Sans" font-weight="{weight}" font-size="{size}" fill="{fill}">{s}</text>'

def rect(w, h, fill, r=0): return f'<rect width="{w}" height="{h}" rx="{r}" fill="{fill}"/>'

def svg(name, w, h, body):
    os.makedirs(os.path.dirname(os.path.join(OUT, name)), exist_ok=True)
    with open(os.path.join(OUT, name), "w") as f:
        f.write(f'<svg xmlns="http://www.w3.org/2000/svg" width="{w}" height="{h}" viewBox="0 0 {w} {h}">{body}</svg>\n')

def png(name, w=None, h=None, out=None):
    src = os.path.join(OUT, name)
    dst = os.path.join(OUT, out or name.replace("svg/", "png/").replace(".svg", ".png"))
    os.makedirs(os.path.dirname(dst), exist_ok=True)
    cmd = ["rsvg-convert", src, "-o", dst]
    if w: cmd += ["-w", str(w)]
    if h: cmd += ["-h", str(h)]
    subprocess.run(cmd, check=True)

TAG = "Every rupee has a story."
DESC = "Your Personal Financial Intelligence App"

# ---------------------------------------------------------------- core logo set
def build_svgs():
    import shutil
    shutil.rmtree(os.path.join(OUT, "svg"), ignore_errors=True); shutil.rmtree(os.path.join(OUT, "png"), ignore_errors=True)
    # the supplied file, kept verbatim as the master
    svg("svg/master-logo-tile.svg", 120, 120, tile(1, 0, 0))
    # icon-only marks (transparent)
    svg("svg/mark-on-dark.svg", 120, 120, mark(1, 0, 0))
    svg("svg/mark-on-light.svg", 120, 120, mark(1, 0, 0, on="light"))
    svg("svg/mark-mono-white.svg", 120, 120, mark(1, 0, 0, mono=PAPER))
    svg("svg/mark-mono-black.svg", 120, 120, mark(1, 0, 0, mono=INK))
    # app icon tile, Play icon (full square: Play applies its own mask), favicon
    svg("svg/app-icon-512.svg", 512, 512, tile(512/120, 0, 0))
    svg("svg/play-store-icon-512.svg", 512, 512, rect(512, 512, TILE_BG) + mark(3.6, 40, 40))
    svg("svg/favicon.svg", 64, 64, tile(64/120, 0, 0, edge=False))
    # wordmarks
    svg("svg/wordmark-on-dark.svg", 620, 110, wordmark(0, 82, 96))
    svg("svg/wordmark-on-light.svg", 620, 110, wordmark(0, 82, 96, rupee=INK, thread=EMERALD))
    # horizontal lockups (transparent): mark 120 grid at s=1.0 → 120 px tall
    def horiz(on, rupee, thr, tag_fill, mono=None):
        return mark(1.3, -24, -12, on=on, mono=mono) + wordmark(124, 78, 72, rupee, thr) + text(126, 114, 22, TAG, tag_fill, 500)
    svg("svg/logo-horizontal-on-dark.svg", 640, 128, horiz("dark", TEXT, MINT, TEXT_2))
    svg("svg/logo-horizontal-on-light.svg", 640, 128, horiz("light", INK, EMERALD, INK_2))
    svg("svg/logo-horizontal-mono-white.svg", 640, 128, horiz("dark", PAPER, PAPER, PAPER, mono=PAPER))
    svg("svg/logo-horizontal-mono-black.svg", 640, 128, horiz("light", INK, INK, INK, mono=INK))
    # stacked lockups
    def stacked(on, rupee, thr, tag_fill):
        return mark(1.4, 136, 0, on=on) + wordmark(220, 236, 68, rupee, thr, "middle") + text(220, 276, 22, TAG, tag_fill, 500, "middle")
    svg("svg/logo-stacked-on-dark.svg", 440, 296, stacked("dark", TEXT, MINT, TEXT_2))
    svg("svg/logo-stacked-on-light.svg", 440, 296, stacked("light", INK, EMERALD, INK_2))
    # with background (dark / light)
    svg("svg/logo-horizontal-dark-background.svg", 760, 220, rect(760, 220, MIDNIGHT) + f'<g transform="translate(60,46)">{horiz("dark", TEXT, MINT, TEXT_2)}</g>')
    svg("svg/logo-horizontal-light-background.svg", 760, 220, rect(760, 220, PAPER) + f'<g transform="translate(60,46)">{horiz("light", INK, EMERALD, INK_2)}</g>')
    # social, Play feature graphic, presentation title slide
    svg("svg/social-profile-400.svg", 400, 400, rect(400, 400, TILE_BG) + mark(2.6, 44, 46))
    svg("svg/social-cover-1500x500.svg", 1500, 500, rect(1500, 500, MIDNIGHT) + thread_motif(1500, 500)
        + tile(2.2, 140, 118) + wordmark(440, 250, 110) + text(444, 310, 36, TAG, TEXT_2))
    svg("svg/play-feature-graphic-1024x500.svg", 1024, 500, rect(1024, 500, MIDNIGHT) + thread_motif(1024, 500)
        + tile(1.9, 80, 136) + wordmark(340, 245, 88) + text(343, 300, 30, TAG, TEXT_2) + text(343, 345, 24, DESC, MINT, 600))
    svg("svg/presentation-title-1920x1080.svg", 1920, 1080, rect(1920, 1080, MIDNIGHT) + thread_motif(1920, 1080)
        + tile(2.4, 170, 356) + wordmark(490, 520, 132) + text(496, 600, 44, TAG, TEXT_2)
        + text(496, 1000, 26, "RupeeThread™ · Your money. Your story. Your control.", TEXT_2))

def thread_motif(w, h):
    """A faint single thread with three transaction points on it, used only as a background accent."""
    y = h * 0.78
    segs = [((-20, y), (w*0.25, y-60), (w*0.45, y+50), (w*0.62, y-10)),
            ((w*0.62, y-10), (w*0.79, y-70), (w*0.9, y-80), (w+20, y-40))]
    def at(seg, t):
        (x0, y0), (x1, y1), (x2, y2), (x3, y3) = seg; u = 1 - t
        return (u**3*x0 + 3*u*u*t*x1 + 3*u*t*t*x2 + t**3*x3, u**3*y0 + 3*u*u*t*y1 + 3*u*t*t*y2 + t**3*y3)
    d = f"M{segs[0][0][0]:.0f},{segs[0][0][1]:.0f}" + "".join(
        f" C{a[0]:.0f},{a[1]:.0f} {b2[0]:.0f},{b2[1]:.0f} {c[0]:.0f},{c[1]:.0f}" for (_, a, b2, c) in segs)
    pts = [at(segs[0], 0.45), at(segs[1], 0.0), at(segs[1], 0.6)]
    dots = "".join(f'<circle cx="{x:.0f}" cy="{yy:.0f}" r="6" fill="{MINT}" fill-opacity="0.45"/>' for x, yy in pts)
    return f'<path d="{d}" fill="none" stroke="{MINT}" stroke-opacity="0.18" stroke-width="3"/>' + dots

# ---------------------------------------------------------------- Android VectorDrawables
def vector(path, size_dp, viewport, body):
    xml = (f'<?xml version="1.0" encoding="utf-8"?>\n<!-- Generated by brand/generate_brand.py from the supplied RupeeThread logo. Do not edit by hand. -->\n'
           f'<vector xmlns:android="http://schemas.android.com/apk/res/android" xmlns:aapt="http://schemas.android.com/aapt" '
           f'android:width="{size_dp}dp" android:height="{size_dp}dp" android:viewportWidth="{viewport}" android:viewportHeight="{viewport}">\n{body}</vector>\n')
    for d in (RES, os.path.join(OUT, "android")):
        os.makedirs(d, exist_ok=True)
        with open(os.path.join(d, path), "w") as f: f.write(xml)

# Mark bounds in the 120 grid (stroke and nodes included): x 22.3–94.9, y 15–102 → centre (58.6, 58.5).
CX, CY = 58.6, 58.5

def vmark(scale, centre, colour=None, node_colour=None, sw=SW):
    tx, ty = centre - CX * scale, centre - CY * scale
    out = f'  <group android:translateX="{tx:.3f}" android:translateY="{ty:.3f}" android:scaleX="{scale:.4f}" android:scaleY="{scale:.4f}">\n'
    for d in THREADS:
        if colour:
            out += f'    <path android:pathData="{d}" android:strokeColor="{colour}" android:strokeWidth="{sw}" android:strokeLineCap="round"/>\n'
        else:
            out += (f'    <path android:pathData="{d}" android:strokeWidth="{sw}" android:strokeLineCap="round"><aapt:attr name="android:strokeColor">'
                    f'<gradient android:type="linear" android:startX="22" android:startY="15" android:endX="95" android:endY="102">'
                    f'<item android:offset="0" android:color="{GRAD[0]}"/><item android:offset="1" android:color="{GRAD[1]}"/></gradient></aapt:attr></path>\n')
    for x, y, r in NODES:
        out += f'    <path android:pathData="M{x - r},{y} a{r},{r} 0 1,0 {2 * r},0 a{r},{r} 0 1,0 {-2 * r},0" android:fillColor="{node_colour or colour or NODE}"/>\n'
    return out + "  </group>\n"

def build_vectors():
    # Adaptive icon (108 viewport): background is the supplied tile colour; the mark sits inside the 66 dp safe zone.
    vector("ic_launcher_background.xml", 108, 108, f'  <path android:pathData="M0,0h108v108h-108z" android:fillColor="{TILE_BG}"/>\n')
    vector("ic_launcher_foreground.xml", 108, 108, vmark(0.61, 54))
    vector("ic_launcher_monochrome.xml", 108, 108, vmark(0.61, 54, colour="#FFFFFFFF"))
    # Splash icon: the system crops to a circle 2/3 of the icon; keep the mark well inside it.
    vector("ic_splash_mark.xml", 108, 108, vmark(0.56, 54))
    # Notification icon: white silhouette, 24 dp, slightly heavier stroke so it survives status-bar size.
    vector("ic_stat_rupeethread.xml", 24, 24, vmark(0.25, 12, colour="#FFFFFFFF", sw=10))

def build_pngs():
    for f in sorted(os.listdir(os.path.join(OUT, "svg"))):
        png("svg/" + f)
    for size in (16, 32, 48, 192):
        png("svg/favicon.svg", size, size, f"png/favicon-{size}.png")
    for size in (24, 48, 96, 192, 512):
        png("svg/app-icon-512.svg", size, size, f"png/app-icon-{size}.png")
    png("svg/mark-on-dark.svg", 1024, 1024, "png/mark-on-dark-1024.png")
    png("svg/master-logo-tile.svg", 1024, 1024, "png/master-logo-tile-1024.png")
    png("svg/logo-horizontal-on-dark.svg", 1920, None, "png/logo-horizontal-on-dark-1920.png")

if __name__ == "__main__":
    build_svgs(); build_vectors(); build_pngs()
    print("Wrote", OUT, "and Android drawables in", os.path.normpath(RES))
