#!/usr/bin/env python3
"""Makes the app's icons, TV banner and store pictures from the Opossum Play SVGs in svg/.

    python scripts/brand/make_brand.py

Needs Python 3 and Chrome or Edge (set CHROME to its path if it isn't found). No packages.
The art is only placed, scaled and converted, never redrawn: to change it, replace the SVGs with
new ones from the brand's files and run this again. Results are committed.

Which build of the mark (the brand's rule, in pixels on screen): small up to 48, "64" below 128,
full from 128. The one-colour mark has no "64" build, so the small one is used there.
"""
import base64
import json
import os
import re
import shutil
import subprocess
import sys
import tempfile
import xml.etree.ElementTree as ET
from pathlib import Path

HERE = Path(__file__).resolve().parent
ROOT = HERE.parent.parent
RES = ROOT / "app/src/main/res"
STORE = ROOT / "fastlane/metadata/android/en-US/images"

PLUM = "#3B1F3A"
CENTRE = (512, 597)         # of the mark, as in play-app-icon.svg
CORNER = 224                # of 1024: the tile of play-app-icon-64.svg
SAFE = 0.59                 # keeps the ears inside a circle of 66 of an adaptive icon's 108 dp
CIRCLE = 0.78               # the brand's scale for a tile that is cut to a circle
DENSITIES = {"mdpi": 1, "hdpi": 1.5, "xhdpi": 2, "xxhdpi": 3, "xxxhdpi": 4}
NS = "{http://www.w3.org/2000/svg}"


def svg(name):
    return (HERE / "svg" / (name + ".svg")).read_text(encoding="utf-8")


def art(name):
    """What is inside the <svg> element, without its title."""
    inner = re.search(r"<svg[^>]*>(.*)</svg>", svg(name), re.S).group(1)
    return re.sub(r"<title>.*?</title>", "", inner, flags=re.S)


def mark(build):
    """The mark for a plum tile, in its own 1024 grid."""
    if build == "64":
        return re.search(r"<g [^>]*>(.*)</g>", art("play-app-icon-64"), re.S).group(1)
    return art({"small": "play-mark-small-on-dark", "full": "play-mark-on-dark"}[build])


def build_for(pixels):
    return "small" if pixels <= 48 else "64" if pixels < 128 else "full"


def page(width, height, body):
    return (f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {width} {height}" '
            f'width="{width}" height="{height}">{body}</svg>')


def placed(content, scale, size=1024, centre=CENTRE):
    return (f'<g transform="translate({size / 2:g} {size / 2:g}) scale({scale:g}) '
            f'translate({-centre[0]:g} {-centre[1]:g})">{content}</g>')


def tile(content):
    return page(1024, 1024, f'<rect width="1024" height="1024" rx="{CORNER}" fill="{PLUM}"/>' + content)


def white(content):
    """The one-colour marks are a plum sheet seen through a mask."""
    assert content.count(f'fill="{PLUM}"') == 1
    return content.replace(f'fill="{PLUM}"', 'fill="#FFFFFF"')


def lockup(name, width, height, lockup_width):
    x, y, w, h = map(float, re.search(r'viewBox="([^"]+)"', svg(name)).group(1).split())
    scale = lockup_width / w
    return page(width, height, f'<rect width="{width}" height="{height}" fill="{PLUM}"/>'
                f'<g transform="translate({(width - w * scale) / 2:g} {(height - h * scale) / 2:g}) '
                f'scale({scale:g}) translate({-x:g} {-y:g})">{art(name)}</g>')


# --- Android vectors ---------------------------------------------------------------------------

def num(value):
    return f"{value:.4f}".rstrip("0").rstrip(".")


def ellipse(cx, cy, rx, ry):
    return (f"M{num(cx - rx)} {num(cy)}a{num(rx)} {num(ry)} 0 1 0 {num(2 * rx)} 0"
            f"a{num(rx)} {num(ry)} 0 1 0 {num(-2 * rx)} 0Z")


def path_data(e):
    def get(name):
        return float(e.get(name, 0))
    tag = e.tag.replace(NS, "")
    if tag == "path":
        return e.get("d")
    if tag == "circle":
        return ellipse(get("cx"), get("cy"), get("r"), get("r"))
    if tag == "ellipse":
        return ellipse(get("cx"), get("cy"), get("rx"), get("ry"))
    if tag == "rect":
        x, y, w, h, r = get("x"), get("y"), get("width"), get("height"), get("rx")
        if not r:
            return f"M{num(x)} {num(y)}h{num(w)}v{num(h)}h{num(-w)}Z"
        a = f"a{num(r)} {num(r)} 0 0 1 "
        return (f"M{num(x + r)} {num(y)}h{num(w - 2 * r)}{a}{num(r)} {num(r)}v{num(h - 2 * r)}"
                f"{a}{num(-r)} {num(r)}h{num(2 * r - w)}{a}{num(-r)} {num(-r)}v{num(2 * r - h)}"
                f"{a}{num(r)} {num(-r)}Z")
    raise ValueError("no conversion for <" + tag + ">")


def convert(e, indent):
    pad = "    " * indent
    if e.tag == NS + "g":
        out, closing = [], []
        for name, args in re.findall(r"(\w+)\(([^)]*)\)", e.get("transform", "")):
            v = [float(a) for a in args.replace(",", " ").split()]
            attrs = {"translate": 'android:translateX="{}" android:translateY="{}"',
                     "scale": 'android:scaleX="{}" android:scaleY="{}"'}[name].format(num(v[0]), num(v[-1]))
            out.append(f"{'    ' * indent}<group {attrs}>")
            closing.insert(0, f"{'    ' * indent}</group>")
            indent += 1
        for child in e:
            out += convert(child, indent)
        return out + closing
    unknown = set(e.attrib) - {"d", "fill", "cx", "cy", "r", "rx", "ry", "x", "y", "width", "height"}
    if unknown:
        raise ValueError(f"no conversion for {unknown}")
    return [f'{pad}<path android:fillColor="{e.get("fill")}"', f'{pad}    android:pathData="{path_data(e)}" />']


def vector(file, source, dp, image):
    root = ET.fromstring(image)
    size = root.get("width")
    lines = ['<?xml version="1.0" encoding="utf-8"?>',
             f"<!-- {source}, converted by scripts/brand/make_brand.py. Don't edit. -->",
             '<vector xmlns:android="http://schemas.android.com/apk/res/android"',
             f'    android:width="{dp}dp" android:height="{dp}dp"',
             f'    android:viewportWidth="{size}" android:viewportHeight="{size}">']
    for child in root:
        lines += convert(child, 1)
    write(file, "\n".join(lines + ["</vector>", ""]).encode())


# --- Pictures ----------------------------------------------------------------------------------

def browser():
    names = [os.environ.get("CHROME"), "chrome", "google-chrome", "chromium", "msedge",
             r"C:\Program Files\Google\Chrome\Application\chrome.exe",
             r"C:\Program Files (x86)\Microsoft\Edge\Application\msedge.exe",
             "/Applications/Google Chrome.app/Contents/MacOS/Google Chrome"]
    for name in filter(None, names):
        found = shutil.which(name)
        if found:
            return found
    sys.exit("Chrome or Edge not found: set CHROME to its path")


def draw(pictures):
    """Each picture is (file, svg, width, height). The browser draws each at its final size."""
    jobs = [["data:image/svg+xml;base64," + base64.b64encode(s.encode()).decode(), w, h]
            for _, s, w, h in pictures]
    html = """<body><script>
const jobs = %s;
Promise.all(jobs.map(([url, w, h]) => new Promise((done, fail) => {
  const image = new Image();
  image.onload = () => {
    const canvas = document.createElement('canvas');
    canvas.width = w; canvas.height = h;
    canvas.getContext('2d').drawImage(image, 0, 0, w, h);
    done(canvas.toDataURL('image/png').split(',')[1]);
  };
  image.onerror = () => fail('a picture did not load');
  image.src = url;
}))).then(all => document.body.innerHTML = '<pre>PNG:' + all.join(' ') + ':END</pre>');
</script>""" % json.dumps(jobs)
    with tempfile.TemporaryDirectory(ignore_cleanup_errors=True) as folder:
        source = Path(folder, "draw.html")
        source.write_text(html, encoding="utf-8")
        out = subprocess.run([browser(), "--headless", "--disable-gpu", "--no-first-run",
                              f"--user-data-dir={Path(folder, 'profile')}", "--virtual-time-budget=20000",
                              "--dump-dom", source.as_uri()], capture_output=True, timeout=120).stdout.decode()
    found = re.search(r"PNG:([A-Za-z0-9+/= ]+):END", out)
    if not found:
        sys.exit("the browser drew nothing")
    images = found.group(1).split(" ")
    assert len(images) == len(pictures)
    for (file, *_), data in zip(pictures, images):
        write(file, base64.b64decode(data))


def write(file, data):
    file.parent.mkdir(parents=True, exist_ok=True)
    file.write_bytes(data)
    print(file.relative_to(ROOT).as_posix())


# --- What the app needs ------------------------------------------------------------------------

def main():
    # Adaptive icon (Android 8 and later): the mark alone, over a plum background
    # Between two folders Android takes the denser one, so xhdpi needs its own or it would get the full build
    for density, build in (("mdpi", "small"), ("hdpi", "64"), ("xhdpi", "64"), ("xxhdpi", "full")):
        vector(RES / f"drawable-{density}/ic_launcher_foreground.xml", f"The mark, {build} build", 108,
               page(1024, 1024, placed(mark(build), SAFE)))
    # Logo of a PC's row on the TV's home screen, which the TV cuts to a circle
    vector(RES / "drawable/ic_channel.xml", "The app icon with the mark inside a circle", 80,
           page(1024, 1024, f'<rect width="1024" height="1024" fill="{PLUM}"/>' + placed(mark("full"), CIRCLE)))
    # Shortcut to a PC
    screen = art("pc-screen")
    vector(RES / "drawable/ic_pc_scut_foreground.xml", "pc-screen.svg", 108,
           page(108, 108, placed(screen, 1.75, 108, (12, 12))))

    pictures = []
    for density, scale in DENSITIES.items():
        size = round(48 * scale)
        build = build_for(size)
        # Older Android shows these as they are, so the tile has its corners
        full_scale = {"small": 0.88, "64": 0.84, "full": 0.8}[build]    # play-favicon, -icon-64, -icon
        pictures.append((RES / f"mipmap-{density}/ic_launcher.png",
                         tile(placed(mark(build), full_scale)), size, size))
        pictures.append((RES / f"mipmap-{density}/ic_pc_scut.png",
                         tile(placed(screen, 26, 1024, (12, 12))), size, size))
        # Android tints these: only their shape counts
        mono = white(art("play-mark-mono" if build == "full" else "play-mark-mono-small"))
        size = round(108 * scale)
        pictures.append((RES / f"drawable-{density}/ic_launcher_monochrome.png",
                         page(1024, 1024, placed(mono, SAFE)), size, size))
        # Notification icon: the mark is 872 high, 22 of the 24 dp
        size = round(24 * scale)
        pictures.append((RES / f"drawable-{density}/ic_stat_opossum.png",
                         page(1024, 1024, placed(white(art("play-mark-mono-small")), 1024 * 22 / 24 / 872,
                                                 centre=(512, 604))), size, size))
    stacked, flat = "lockup-opossum-play-stacked-on-dark", "lockup-opossum-play-on-dark"
    pictures += [
        (RES / "drawable-xhdpi/atv_banner.png", lockup(stacked, 640, 360, 540), 640, 360),
        (ROOT / "app/src/main/ic_launcher-web.png", svg("play-app-icon"), 512, 512),
        (STORE / "icon.png", svg("play-app-icon"), 512, 512),
        (STORE / "tvBanner.png", lockup(stacked, 1280, 720, 1080), 1280, 720),
        (STORE / "featureGraphic.png", lockup(flat, 1024, 500, 800), 1024, 500),
    ]
    draw(pictures)


if __name__ == "__main__":
    main()
