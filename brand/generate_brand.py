"""MoneyLens brand generator: one geometry source for SVGs, Android vectors and the Compose mark."""
import math, os, sys
OUT = sys.argv[1] if len(sys.argv) > 1 else "."

# ---- palette
MID = "#0A1120"; MID2 = "#0F1C2E"; SURF = "#141F33"
MINT = "#4BE8BC"; TEAL = "#14B892"; LAV = "#A99BFF"; WHITE = "#EEF2F8"; MUTED = "#8C9AB3"; INK = "#0B1426"

# ---- mark geometry in a 100x100 box
CX, CY, R, SW = 46.0, 55.0, 30.0, 9.0
GAP_FROM, GAP_TO = -84.0, -16.0          # degrees, y-down; ring is open at the top right
SPARK = (77.0, 21.0, 12.5)               # centre x, y, outer radius
BARS = [(34.0, 10.0), (46.0, 17.0), (58.0, 25.0)]  # centre x, height
BAR_W, BASE = 8.0, 67.0

def pt(a): return (CX + R * math.cos(math.radians(a)), CY + R * math.sin(math.radians(a)))

def ring_path(s=1.0, dx=0.0, dy=0.0):
    x1, y1 = pt(GAP_TO); x2, y2 = pt(GAP_FROM + 360)
    f = lambda v: f"{v:.2f}"
    return f"M{f(x1*s+dx)},{f(y1*s+dy)} A{f(R*s)},{f(R*s)} 0 1,1 {f(x2*s+dx)},{f(y2*s+dy)}"

def spark_path(s=1.0, dx=0.0, dy=0.0):
    x, y, r = SPARK; x, y, r = x*s+dx, y*s+dy, r*s
    k = 0.18 * r  # pinch
    return (f"M{x:.2f},{y-r:.2f} Q{x+k:.2f},{y-k:.2f} {x+r:.2f},{y:.2f} Q{x+k:.2f},{y+k:.2f} {x:.2f},{y+r:.2f} "
            f"Q{x-k:.2f},{y+k:.2f} {x-r:.2f},{y:.2f} Q{x-k:.2f},{y-k:.2f} {x:.2f},{y-r:.2f} Z")

def bar_path(cx, h, s=1.0, dx=0.0, dy=0.0):
    w = BAR_W*s; x = (cx - BAR_W/2)*s + dx; y = (BASE - h)*s + dy; hh = h*s; rr = w/2
    return (f"M{x:.2f},{y+rr:.2f} A{rr:.2f},{rr:.2f} 0 0,1 {x+w:.2f},{y+rr:.2f} L{x+w:.2f},{y+hh:.2f} "
            f"L{x:.2f},{y+hh:.2f} Z")

def mark_svg_group(s=1.0, dx=0.0, dy=0.0, mono=None):
    ring = mono or "url(#ringGrad)"; spark = mono or "url(#sparkGrad)"; bars = mono or MINT
    g = [f'<path d="{ring_path(s,dx,dy)}" fill="none" stroke="{ring}" stroke-width="{SW*s:.2f}" stroke-linecap="round"/>']
    g += [f'<path d="{bar_path(cx,h,s,dx,dy)}" fill="{bars}"/>' for cx, h in BARS]
    g.append(f'<path d="{spark_path(s,dx,dy)}" fill="{spark}"/>')
    return "\n".join(g)

DEFS = f'''<defs>
<linearGradient id="ringGrad" x1="0" y1="1" x2="1" y2="0"><stop offset="0" stop-color="{TEAL}"/><stop offset="1" stop-color="{MINT}"/></linearGradient>
<linearGradient id="sparkGrad" x1="0" y1="1" x2="1" y2="0"><stop offset="0" stop-color="{LAV}"/><stop offset="1" stop-color="#FFFFFF"/></linearGradient>
<linearGradient id="bg" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="{MID2}"/><stop offset="1" stop-color="{MID}"/></linearGradient>
</defs>'''

def wordmark(x, y, size, dark=True):
    c = WHITE if dark else INK; acc = MINT if dark else TEAL
    return (f'<text x="{x}" y="{y}" font-family="Plus Jakarta Sans" font-weight="800" font-size="{size}" letter-spacing="-1" fill="{c}">'
            f'Money<tspan fill="{acc}">Lens</tspan></text>')

def write(name, body, w, h):
    with open(os.path.join(OUT, name), "w") as f:
        f.write(f'<svg xmlns="http://www.w3.org/2000/svg" width="{w}" height="{h}" viewBox="0 0 {w} {h}">{DEFS}{body}</svg>')

# ---- concept sheet
def concept_rupee(dx, dy):  # A: ring + rupee
    return (f'<circle cx="{dx+50}" cy="{dy+50}" r="30" fill="none" stroke="url(#ringGrad)" stroke-width="8"/>'
            f'<text x="{dx+50}" y="{dy+64}" text-anchor="middle" font-family="Plus Jakarta Sans" font-weight="800" font-size="40" fill="{WHITE}">₹</text>'
            f'<path d="M{dx+72},{dy+72} L{dx+86},{dy+86}" stroke="url(#ringGrad)" stroke-width="8" stroke-linecap="round"/>')
def concept_m(dx, dy):  # B: aperture M
    return (f'<path d="M{dx+18},{dy+78} L{dx+18},{dy+34} Q{dx+18},{dy+22} {dx+30},{dy+30} L{dx+50},{dy+50} L{dx+70},{dy+30} Q{dx+82},{dy+22} {dx+82},{dy+34} L{dx+82},{dy+78}" '
            f'fill="none" stroke="url(#ringGrad)" stroke-width="10" stroke-linecap="round" stroke-linejoin="round"/>'
            f'<circle cx="{dx+50}" cy="{dy+74}" r="6" fill="{LAV}"/>')

def tile(dx, dy, inner, title, sub, chosen=False):
    border = MINT if chosen else "#22304A"
    return (f'<rect x="{dx}" y="{dy}" width="300" height="330" rx="28" fill="{SURF}" stroke="{border}" stroke-width="{3 if chosen else 1.5}"/>'
            f'<g transform="translate({dx+50},{dy+30}) scale(2)">{inner}</g>'
            f'<text x="{dx+24}" y="{dy+268}" font-family="Plus Jakarta Sans" font-weight="700" font-size="22" fill="{WHITE}">{title}</text>'
            f'<text x="{dx+24}" y="{dy+298}" font-family="Plus Jakarta Sans" font-weight="500" font-size="15" fill="{MUTED}">{sub}</text>')

sheet = [f'<rect width="1040" height="1340" fill="{MID}"/>',
         f'<text x="40" y="70" font-family="Plus Jakarta Sans" font-weight="800" font-size="34" fill="{WHITE}">MoneyLens identity</text>',
         f'<text x="40" y="104" font-family="Plus Jakarta Sans" font-weight="500" font-size="18" fill="{MUTED}">Three directions explored · C selected</text>',
         tile(40, 140, concept_rupee(0, 0), "A · Rupee lens", "Literal; reads as a search icon"),
         tile(370, 140, concept_m(0, 0), "B · Aperture M", "Abstract; weak money/insight cue"),
         tile(700, 140, mark_svg_group(), "C · Lens Spark", "Lens + rising insight + spark", True)]
# final logo system
y0 = 520
sheet.append(f'<text x="40" y="{y0}" font-family="Plus Jakarta Sans" font-weight="700" font-size="22" fill="{WHITE}">Final logo system</text>')
sheet.append(f'<rect x="40" y="{y0+24}" width="620" height="170" rx="28" fill="url(#bg)" stroke="#22304A"/>')
sheet.append(f'<g>{mark_svg_group(1.25, 70, y0+42)}</g>{wordmark(215, y0+128, 64)}')
sheet.append(f'<text x="217" y="{y0+164}" font-family="Plus Jakarta Sans" font-weight="500" font-size="20" fill="{MUTED}">Your money, clearly</text>')
sheet.append(f'<rect x="680" y="{y0+24}" width="320" height="170" rx="28" fill="#F6F8FB"/>')
sheet.append(f'<g>{mark_svg_group(0.8, 700, y0+70)}</g>{wordmark(775, y0+124, 36, dark=False)}')
# icon variants row
y1 = y0 + 230
labels = ["Launcher icon", "Themed (mono)", "Mono on light", "Splash"]
for i, lab in enumerate(labels):
    x = 40 + i * 250
    if i == 0:
        sheet.append(f'<rect x="{x}" y="{y1}" width="200" height="200" rx="46" fill="url(#bg)"/><g>{mark_svg_group(1.5, x+25, y1+18)}</g>')
    elif i == 1:
        sheet.append(f'<rect x="{x}" y="{y1}" width="200" height="200" rx="100" fill="#2B3A33"/><g>{mark_svg_group(1.5, x+25, y1+18, mono="#CDEFE3")}</g>')
    elif i == 2:
        sheet.append(f'<rect x="{x}" y="{y1}" width="200" height="200" rx="46" fill="#FFFFFF"/><g>{mark_svg_group(1.5, x+25, y1+18, mono=INK)}</g>')
    else:
        sheet.append(f'<rect x="{x}" y="{y1}" width="200" height="200" rx="24" fill="{MID}" stroke="#22304A"/><g>{mark_svg_group(1.1, x+45, y1+30)}</g>'
                     f'<text x="{x+100}" y="{y1+178}" text-anchor="middle" font-family="Plus Jakarta Sans" font-weight="800" font-size="20" fill="{WHITE}">Money<tspan fill="{MINT}">Lens</tspan></text>')
    sheet.append(f'<text x="{x}" y="{y1+232}" font-family="Plus Jakarta Sans" font-weight="600" font-size="16" fill="{MUTED}">{lab}</text>')
# palette
y2 = y1 + 290
sheet.append(f'<text x="40" y="{y2}" font-family="Plus Jakarta Sans" font-weight="700" font-size="22" fill="{WHITE}">Colour</text>')
sw = [("Midnight", MID), ("Surface", SURF), ("Mint · brand", MINT), ("Teal", TEAL), ("Lavender", LAV), ("Income", "#3DDC97"), ("Spending", "#FF7A85"), ("Transfer", "#7AA7FF"), ("Invest", LAV), ("EMI · debt", "#FFB86B")]
for i, (n, c) in enumerate(sw):
    x = 40 + (i % 5) * 196; y = y2 + 24 + (i // 5) * 110
    sheet.append(f'<rect x="{x}" y="{y}" width="180" height="64" rx="16" fill="{c}" stroke="#22304A"/>'
                 f'<text x="{x}" y="{y+88}" font-family="Plus Jakarta Sans" font-weight="600" font-size="15" fill="{WHITE}">{n} <tspan fill="{MUTED}">{c}</tspan></text>')
write("moneylens-identity.svg", "".join(sheet), 1040, 1340)

# standalone assets
write("mark.svg", mark_svg_group(), 100, 100)
write("logo-dark.svg", f'<rect width="620" height="170" rx="28" fill="url(#bg)"/>{mark_svg_group(1.25, 30, 18)}{wordmark(175, 104, 64)}', 620, 170)
write("logo-light.svg", f'<rect width="620" height="170" rx="28" fill="#F6F8FB"/>{mark_svg_group(1.25, 30, 18)}{wordmark(175, 104, 64, dark=False)}', 620, 170)
write("mark-mono.svg", mark_svg_group(mono=INK), 100, 100)
write("launcher-icon.svg", f'<rect width="512" height="512" rx="112" fill="url(#bg)"/>{mark_svg_group(3.6, 76, 58)}', 512, 512)

# ---- Android vector drawables
def vec(name, w, vp, paths, extra_ns=True):
    ns = 'xmlns:android="http://schemas.android.com/apk/res/android" xmlns:aapt="http://schemas.android.com/aapt"'
    body = "\n".join(paths)
    with open(os.path.join(OUT, name), "w") as f:
        f.write(f'<vector {ns}\n    android:width="{w}dp" android:height="{w}dp" android:viewportWidth="{vp}" android:viewportHeight="{vp}">\n{body}\n</vector>\n')

def grad(x1, y1, x2, y2, c1, c2):
    return (f'<aapt:attr name="android:{{attr}}"><gradient android:type="linear" android:startX="{x1:.1f}" android:startY="{y1:.1f}" '
            f'android:endX="{x2:.1f}" android:endY="{y2:.1f}"><item android:offset="0" android:color="{c1}"/><item android:offset="1" android:color="{c2}"/></gradient></aapt:attr>')

def mark_vec_paths(s, dx, dy, mono=None):
    out = []
    rg = grad(dx + 16*s, dy + 85*s, dx + 76*s, dy + 25*s, TEAL, MINT).replace("{attr}", "strokeColor")
    sg = grad(dx + 65*s, dy + 33*s, dx + 89*s, dy + 9*s, LAV, "#FFFFFF").replace("{attr}", "fillColor")
    if mono:
        out.append(f'<path android:pathData="{ring_path(s,dx,dy)}" android:strokeColor="{mono}" android:strokeWidth="{SW*s:.2f}" android:strokeLineCap="round"/>')
    else:
        out.append(f'<path android:pathData="{ring_path(s,dx,dy)}" android:strokeWidth="{SW*s:.2f}" android:strokeLineCap="round">{rg}</path>')
    for cx, h in BARS:
        out.append(f'<path android:pathData="{bar_path(cx,h,s,dx,dy)}" android:fillColor="{mono or MINT}"/>')
    if mono:
        out.append(f'<path android:pathData="{spark_path(s,dx,dy)}" android:fillColor="{mono}"/>')
    else:
        out.append(f'<path android:pathData="{spark_path(s,dx,dy)}">{sg}</path>')
    return out

# adaptive icon foreground: 108 viewport, keep inside the 66-unit safe circle (scale 0.6 → 60 units)
vec("ic_launcher_foreground.xml", 108, 108, mark_vec_paths(0.6, 24, 23))
vec("ic_launcher_monochrome.xml", 108, 108, mark_vec_paths(0.6, 24, 23, mono="#FFFFFFFF"))
bgp = grad(0, 0, 108, 108, MID2, MID).replace("{attr}", "fillColor")
vec("ic_launcher_background.xml", 108, 108, [f'<path android:pathData="M0,0h108v108h-108z">{bgp}</path>'])
# splash icon: 288 viewport, mark within the central 192 circle
vec("ic_splash_mark.xml", 288, 288, mark_vec_paths(1.5, 69, 66))
print("ok")
