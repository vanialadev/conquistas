#!/usr/bin/env python3
"""Desenhos originais do app (troféu e personagens).

Uma fonte só gera o vetor do Android (drawable) e o PNG do iOS (precisa de macOS).
Rode da raiz do projeto: python3 shared/art/generate.py
"""
import pathlib
import subprocess
import tempfile

ROOT = pathlib.Path(__file__).resolve().parents[2]
ANDROID = ROOT / "android/app/src/main/res/drawable"
IOS = ROOT / "ios/iosApp/Art"

INK, WHITE = "#1B1D26", "#FFFFFF"


def circle(cx, cy, r, color):
    return color, f"M{cx - r},{cy}a{r},{r} 0 1,0 {2 * r},0a{r},{r} 0 1,0 {-2 * r},0z"


def path(d, color):
    return color, d


def rect(x, y, w, h, r, color):
    return color, (f"M{x + r},{y}h{w - 2 * r}a{r},{r} 0 0,1 {r},{r}v{h - 2 * r}a{r},{r} 0 0,1 {-r},{r}"
                   f"h{-(w - 2 * r)}a{r},{r} 0 0,1 {-r},{-r}v{-(h - 2 * r)}a{r},{r} 0 0,1 {r},{-r}z")


def eyes(y=52, gap=14, r=5, color=INK):
    return [circle(50 - gap, y, r, color), circle(50 + gap, y, r, color)]


def smile(y=66, color=INK):
    return path(f"M38,{y}q12,12 24,0q-12,5 -24,0z", color)


TROPHY = [
    path("M28,16h44v22a22,22 0 0,1 -44,0z", "#FFC53D"),
    path("M28,22H14v6a18,18 0 0,0 18,18l-2,-8a10,10 0 0,1 -8,-10v0h6zM72,22h14v6a18,18 0 0,1 -18,18l2,-8a10,10 0 0,0 8,-10h-6z", "#E5A417"),
    rect(44, 58, 12, 16, 2, "#E5A417"),
    rect(32, 72, 36, 12, 4, "#FFC53D"),
    path("M50,24l4,9 10,1 -8,7 2,10 -8,-5 -8,5 2,-10 -8,-7 10,-1z", WHITE),
]

CHARACTERS = {
    # grupo Nintendo
    "raposa": ("#C9000F", [path("M18,18l20,14h24l20,-14 -4,38 -28,30 -28,-30z", "#FF8A3D"), path("M22,56l28,30 28,-30 -18,2 -10,12 -10,-12z", WHITE), *eyes(48), circle(50, 76, 5, INK)]),
    "gosma": ("#C9000F", [path("M14,78c0,-34 16,-60 36,-60s36,26 36,60q-36,12 -72,0z", "#7BE0A8"), *eyes(52), smile(64), circle(32, 34, 5, WHITE)]),
    "astronauta": ("#C9000F", [circle(50, 48, 34, WHITE), rect(28, 34, 44, 28, 14, "#2B3A67"), circle(38, 44, 4, WHITE), rect(34, 80, 32, 14, 5, "#D9DEEA")]),
    "gato": ("#C9000F", [path("M18,16l20,18h24l20,-18v44a32,28 0 0,1 -64,0z", "#4A4E69"), *eyes(50, 14, 6, "#FFD93D"), *eyes(50, 14, 2), path("M45,64h10l-5,6z", "#FF9BB0")]),
    # grupo PlayStation
    "cavaleiro": ("#0070D1", [path("M22,40a28,28 0 0,1 56,0v40H22z", "#C7CEDB"), rect(28, 46, 44, 10, 5, INK), rect(46, 56, 8, 24, 2, "#8A93A6"), path("M50,12c14,-10 28,0 22,12c-6,-8 -14,-8 -22,-6z", "#FF5D5D")]),
    "robo": ("#0070D1", [rect(46, 10, 8, 16, 3, "#C7CEDB"), circle(50, 12, 6, "#FFC53D"), rect(20, 24, 60, 56, 14, "#D9DEEA"), *eyes(46, 14, 8, "#0070D1"), rect(34, 62, 32, 8, 4, INK)]),
    "ninja": ("#0070D1", [circle(50, 50, 34, INK), rect(22, 38, 56, 20, 10, "#F2C9A0"), *eyes(48, 12, 4), path("M78,36l16,-10 -6,14 8,6 -18,-2z", "#FF5D5D")]),
    "coruja": ("#0070D1", [path("M20,14l16,14h28l16,-14v50a30,26 0 0,1 -60,0z", "#8C6A4A"), circle(36, 46, 13, WHITE), circle(64, 46, 13, WHITE), *eyes(46, 14, 6), path("M43,60h14l-7,12z", "#FFC53D")]),
    # grupo Xbox
    "alien": ("#107C10", [path("M50,12c24,0 36,16 36,32c0,22 -22,44 -36,44s-36,-22 -36,-44c0,-16 12,-32 36,-32z", "#B6F27C"), path("M26,42c12,-2 20,6 20,16c-12,2 -20,-6 -20,-16zM74,42c-12,-2 -20,6 -20,16c12,2 20,-6 20,-16z", INK), rect(42, 70, 16, 4, 2, INK)]),
    "dragao": ("#107C10", [path("M26,12l10,22h28l10,-22 4,36c4,22 -10,40 -28,40s-32,-18 -28,-40z", "#FF6B4A"), *eyes(48, 14, 6, "#FFD93D"), *eyes(48, 14, 2), circle(42, 70, 3, INK), circle(58, 70, 3, INK)]),
    "mago": ("#107C10", [circle(50, 60, 24, "#F2C9A0"), path("M50,6l24,42H26z", "#6C3BF0"), rect(18, 42, 64, 10, 5, "#4B25B0"), *eyes(60, 10, 4), path("M30,68q20,36 40,0q-20,12 -40,0z", WHITE), circle(50, 28, 5, "#FFD93D")]),
    "sapo": ("#107C10", [circle(32, 32, 15, "#5FD068"), circle(68, 32, 15, "#5FD068"), path("M14,58a36,28 0 1,0 72,0a36,28 0 1,0 -72,0z", "#5FD068"), circle(32, 32, 8, WHITE), circle(68, 32, 8, WHITE), *eyes(32, 18, 4), path("M28,62q22,18 44,0q-22,8 -44,0z", INK)]),
    # grupo RetroArch
    "fantasma": ("#1F4FD8", [path("M20,86V46a30,30 0 0,1 60,0v40l-10,-8 -10,8 -10,-8 -10,8 -10,-8z", "#FFD93D"), *eyes(46, 12, 7, WHITE), *eyes(48, 12, 3)]),
    "pirata": ("#1F4FD8", [circle(50, 46, 30, WHITE), rect(36, 68, 28, 18, 5, WHITE), path("M18,34q32,-34 64,0l-6,6q-26,-14 -52,0z", INK), circle(38, 50, 8, INK), circle(63, 50, 8, INK), rect(56, 40, 26, 4, 2, INK), path("M50,58l-5,9h10z", INK)]),
    "monstro": ("#1F4FD8", [path("M24,24l8,10h36l8,-10 2,18c8,4 8,44 -28,44s-36,-40 -28,-44z", "#FF77C8"), circle(50, 48, 14, WHITE), circle(50, 48, 7, INK), path("M32,68h36l-6,10 -6,-8 -6,8 -6,-8 -6,8z", WHITE)]),
    "joystick": ("#1F4FD8", [rect(45, 22, 10, 34, 4, "#C7CEDB"), circle(50, 22, 14, "#FF5D5D"), rect(18, 52, 64, 34, 12, "#FFD93D"), *eyes(66, 14, 5), smile(74)]),
}


def android(name, shapes):
    body = "\n".join(f'    <path android:fillColor="{color}" android:pathData="{d}" />' for color, d in shapes)
    (ANDROID / f"{name}.xml").write_text(
        '<vector xmlns:android="http://schemas.android.com/apk/res/android"\n'
        '    android:width="96dp" android:height="96dp" android:viewportWidth="100" android:viewportHeight="100">\n'
        f"{body}\n</vector>\n")


def ios(name, shapes):
    # PNG solto em vez de catálogo de imagens: não depende do actool. O "sips" vem com o macOS.
    body = "".join(f'<path fill="{color}" d="{d}"/>' for color, d in shapes)
    with tempfile.TemporaryDirectory() as folder:
        svg = pathlib.Path(folder) / f"{name}.svg"
        svg.write_text(f'<svg xmlns="http://www.w3.org/2000/svg" width="480" height="480" viewBox="0 0 100 100">{body}</svg>')
        subprocess.run(["sips", "-s", "format", "png", str(svg), "--out", str(IOS / f"{name}@3x.png")],
                       check=True, capture_output=True)


IOS.mkdir(parents=True, exist_ok=True)
drawings = {"trophy": TROPHY}
drawings.update({f"avatar_{key}": [rect(0, 0, 100, 100, 0, background), *shapes] for key, (background, shapes) in CHARACTERS.items()})
for name, shapes in drawings.items():
    android(name, shapes)
    ios(name, shapes)
print(len(drawings), "desenhos")
