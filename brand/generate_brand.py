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

# ---------------------------------------------------------------- mark geometry, 100 x 100 grid
# "Thread" (mint): T crossbar flowing into the R bowl and leg, one continuous line.
# "Stem" (primary text colour): the upright shared by R and T.
SW = 10.0
STEM = ((41.0, 19.0), (41.0, 81.0))
THREAD = [("M", 19, 19), ("H", 65), ("A", 16, 65, 51), ("H", 47), ("L", 77, 81)]

def thread_d(s=1.0, dx=0.0, dy=0.0):
    f = lambda v: f"{v:.2f}"
    out = []
    for seg in THREAD:
        if seg[0] == "M": out.append(f"M{f(seg[1]*s+dx)},{f(seg[2]*s+dy)}")
        elif seg[0] == "H": out.append(f"H{f(seg[1]*s+dx)}")
        elif seg[0] == "A": out.append(f"A{f(seg[1]*s)},{f(seg[1]*s)} 0 0,1 {f(seg[2]*s+dx)},{f(seg[3]*s+dy)}")
        elif seg[0] == "L": out.append(f"L{f(seg[1]*s+dx)},{f(seg[2]*s+dy)}")
    return " ".join(out)

def stem_d(s=1.0, dx=0.0, dy=0.0):
    (x1, y1), (x2, y2) = STEM
    return f"M{x1*s+dx:.2f},{y1*s+dy:.2f} L{x2*s+dx:.2f},{y2*s+dy:.2f}"

def mark(s, dx, dy, stem=TEXT, thread=MINT):
    st = f'stroke-width="{SW*s:.2f}" stroke-linecap="round" stroke-linejoin="round" fill="none"'
    return (f'<path d="{stem_d(s,dx,dy)}" stroke="{stem}" {st}/>'
            f'<path d="{thread_d(s,dx,dy)}" stroke="{thread}" {st}/>')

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
    # icon-only marks (transparent)
    svg("svg/mark-on-dark.svg", 100, 100, mark(1, 0, 0))
    svg("svg/mark-on-light.svg", 100, 100, mark(1, 0, 0, stem=INK, thread=EMERALD))
    svg("svg/mark-mono-white.svg", 100, 100, mark(1, 0, 0, stem=PAPER, thread=PAPER))
    svg("svg/mark-mono-black.svg", 100, 100, mark(1, 0, 0, stem=INK, thread=INK))
    # app-icon tile (rounded square) used for Play, social and favicon
    tile = rect(512, 512, MIDNIGHT, 112) + mark(3.4, 86, 86)
    svg("svg/app-icon-512.svg", 512, 512, tile)
    svg("svg/play-store-icon-512.svg", 512, 512, rect(512, 512, MIDNIGHT) + mark(3.4, 86, 86))  # Play applies its own mask
    svg("svg/favicon.svg", 64, 64, rect(64, 64, MIDNIGHT, 14) + mark(0.52, 6, 6))
    # wordmarks
    svg("svg/wordmark-on-dark.svg", 620, 110, wordmark(0, 82, 96))
    svg("svg/wordmark-on-light.svg", 620, 110, wordmark(0, 82, 96, rupee=INK, thread=EMERALD))
    # horizontal lockups (transparent)
    def horiz(stem, thread, rupee, thr, tag_fill):
        return mark(1.2, 0, 0, stem, thread) + wordmark(140, 76, 72, rupee, thr) + text(142, 112, 22, TAG, tag_fill, 500)
    svg("svg/logo-horizontal-on-dark.svg", 640, 124, horiz(TEXT, MINT, TEXT, MINT, TEXT_2))
    svg("svg/logo-horizontal-on-light.svg", 640, 124, horiz(INK, EMERALD, INK, EMERALD, INK_2))
    svg("svg/logo-horizontal-mono-white.svg", 640, 124, horiz(PAPER, PAPER, PAPER, PAPER, PAPER))
    svg("svg/logo-horizontal-mono-black.svg", 640, 124, horiz(INK, INK, INK, INK, INK))
    # stacked lockups
    def stacked(stem, thread, rupee, thr, tag_fill):
        return mark(1.6, 140, 0, stem, thread) + wordmark(220, 236, 68, rupee, thr, "middle") + text(220, 276, 22, TAG, tag_fill, 500, "middle")
    svg("svg/logo-stacked-on-dark.svg", 440, 296, stacked(TEXT, MINT, TEXT, MINT, TEXT_2))
    svg("svg/logo-stacked-on-light.svg", 440, 296, stacked(INK, EMERALD, INK, EMERALD, INK_2))
    # with background (dark / light)
    svg("svg/logo-horizontal-dark-background.svg", 760, 220, rect(760, 220, MIDNIGHT) + f'<g transform="translate(60,48)">{horiz(TEXT, MINT, TEXT, MINT, TEXT_2)}</g>')
    svg("svg/logo-horizontal-light-background.svg", 760, 220, rect(760, 220, PAPER) + f'<g transform="translate(60,48)">{horiz(INK, EMERALD, INK, EMERALD, INK_2)}</g>')
    # social, Play feature graphic, presentation title slide
    svg("svg/social-profile-400.svg", 400, 400, rect(400, 400, MIDNIGHT) + mark(2.6, 70, 70))
    svg("svg/social-cover-1500x500.svg", 1500, 500, rect(1500, 500, MIDNIGHT) + thread_motif(1500, 500)
        + mark(2.2, 150, 140) + wordmark(420, 250, 110) + text(424, 310, 36, TAG, TEXT_2))
    svg("svg/play-feature-graphic-1024x500.svg", 1024, 500, rect(1024, 500, MIDNIGHT) + thread_motif(1024, 500)
        + mark(2.0, 90, 150) + wordmark(330, 245, 88) + text(333, 300, 30, TAG, TEXT_2) + text(333, 345, 24, DESC, MINT, 600))
    svg("svg/presentation-title-1920x1080.svg", 1920, 1080, rect(1920, 1080, MIDNIGHT) + thread_motif(1920, 1080)
        + mark(2.4, 180, 380) + wordmark(470, 520, 132) + text(476, 600, 44, TAG, TEXT_2)
        + text(476, 1000, 26, "RupeeThread™ · Your money. Your story. Your control.", TEXT_2))
    # concept sheet: the three directions explored
    svg("svg/concept-directions.svg", 1200, 520, concept_sheet())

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

def concept_sheet():
    out = rect(1200, 520, MIDNIGHT)
    # A: continuous thread through three transaction points
    a = (f'<path d="M40,150 C80,150 80,90 120,90 C160,90 160,40 200,40" fill="none" stroke="{MINT}" stroke-width="12" stroke-linecap="round"/>'
         + "".join(f'<circle cx="{x}" cy="{y}" r="13" fill="{TEXT}"/>' for x, y in [(40, 150), (120, 90), (200, 40)]))
    # B: rupee sign drawn as one thread
    b = (f'<path d="M50,40 H190 M50,80 H190 M80,40 C150,40 150,120 80,120 L180,190" fill="none" stroke="{MINT}" stroke-width="12" stroke-linecap="round" stroke-linejoin="round"/>')
    # C: RT monogram (selected)
    c = mark(1.9, 25, 0)
    for i, (g, title, note) in enumerate([
        (a, "A · The Financial Thread", ["Connected points.", "Reads as a generic growth icon."]),
        (b, "B · The Rupee Thread", ["Recognisable ₹, but close to", "payment-app iconography."]),
        (c, "C · RT Monogram (selected)", ["One thread forms T, R bowl and leg;", "shared stem. Clear at 24 px."]),
    ]):
        x = 40 + i * 390
        out += f'<g transform="translate({x+60},90)">{g}</g>'
        out += text(x, 360, 24, title, MINT if i == 2 else TEXT, 700)
        for k, ln in enumerate(note): out += text(x, 395 + k * 24, 17, ln, TEXT_2, 500)
    out += text(40, 50, 28, "RupeeThread · logo directions", TEXT, 800)
    return out

# ---------------------------------------------------------------- Android VectorDrawables
def vector(path, size_dp, viewport, paths):
    body = "".join(paths)
    xml = (f'<?xml version="1.0" encoding="utf-8"?>\n<!-- Generated by brand/generate_brand.py. Do not edit by hand. -->\n'
           f'<vector xmlns:android="http://schemas.android.com/apk/res/android" android:width="{size_dp}dp" android:height="{size_dp}dp" '
           f'android:viewportWidth="{viewport}" android:viewportHeight="{viewport}">\n{body}</vector>\n')
    for d in (RES, os.path.join(OUT, "android")):
        os.makedirs(d, exist_ok=True)
        with open(os.path.join(d, path), "w") as f: f.write(xml)

def vpath(d, color, w):
    return (f'  <path android:pathData="{d}" android:strokeColor="{color}" android:strokeWidth="{w:.2f}" '
            f'android:strokeLineCap="round" android:strokeLineJoin="round"/>\n')

def build_vectors():
    # Adaptive icon: 108 viewport, content inside the 66 safe zone → mark scaled to 60 units.
    s, o = 0.60, 24.0
    vector("ic_launcher_foreground.xml", 108, 108, [vpath(stem_d(s, o, o), TEXT, SW*s), vpath(thread_d(s, o, o), MINT, SW*s)])
    vector("ic_launcher_monochrome.xml", 108, 108, [vpath(stem_d(s, o, o), "#FFFFFFFF", SW*s), vpath(thread_d(s, o, o), "#FFFFFFFF", SW*s)])
    vector("ic_launcher_background.xml", 108, 108, [f'  <path android:pathData="M0,0h108v108h-108z" android:fillColor="{MIDNIGHT}"/>\n'])
    # Splash icon: the system masks to a circle of 2/3 the size; keep the mark within it.
    s2, o2 = 0.46, 31.0
    vector("ic_splash_mark.xml", 108, 108, [vpath(stem_d(s2, o2, o2), TEXT, SW*s2), vpath(thread_d(s2, o2, o2), MINT, SW*s2)])
    # Notification icon: white silhouette, 24 dp, full-bleed (status bar tints it).
    s3, o3 = 0.24, 0.0
    vector("ic_stat_rupeethread.xml", 24, 24, [vpath(stem_d(s3, o3, o3), "#FFFFFFFF", 2.6), vpath(thread_d(s3, o3, o3), "#FFFFFFFF", 2.6)])

def build_pngs():
    for f in sorted(os.listdir(os.path.join(OUT, "svg"))):
        png("svg/" + f)
    for size in (16, 32, 48, 192):
        png("svg/favicon.svg", size, size, f"png/favicon-{size}.png")
    for size in (24, 48, 96, 192, 512):
        png("svg/app-icon-512.svg", size, size, f"png/app-icon-{size}.png")
    png("svg/mark-on-dark.svg", 1024, 1024, "png/mark-on-dark-1024.png")
    png("svg/logo-horizontal-on-dark.svg", 1920, None, "png/logo-horizontal-on-dark-1920.png")

if __name__ == "__main__":
    build_svgs(); build_vectors(); build_pngs()
    print("Wrote", OUT, "and Android drawables in", os.path.normpath(RES))
