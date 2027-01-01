#!/usr/bin/env python3
"""Desenha o logotipo do Lume em vetor. Precisa de shapely e pillow.

    python3 design/logo/gerar.py

O "m" é o mascote: dois arcos, base reta e os olhos em pílula do Lume. Medidas em unidades do desenho, com a linha de
base em y = 0 e y crescendo para baixo. Outras partes do projeto podem importar logo(), que aceita expressões.
"""
import math, pathlib
from PIL import Image, ImageDraw, ImageFont
from shapely.geometry import LineString, Point, Polygon, box
from shapely.ops import unary_union
from shapely import affinity

X, CAP, GAP = 112, 156, 8            # altura das minúsculas, do L e espaço entre as letras
MW, MH = 172, 122                    # o mascote passa um pouco das outras letras
EYE_W, EYE_H, EYE_X, EYE_Y = 27, 52, 28, -63
WHITE, ACCENT, DARK = "#ffffff", "#c8b5ff", "#100e19"
INK, DEEP, PAPER = "#1c1534", "#7c5ce6", "#f4f1fb"


def dome(x0, x1, y0, y1, r):
    return unary_union([box(x0, y0 + r, x1, y1), box(x0 + r, y0, x1 - r, y1),
                        Point(x0 + r, y0 + r).buffer(r, 64), Point(x1 - r, y0 + r).buffer(r, 64)])


def outer(p, r): return p.buffer(-r, 64).buffer(r, 64)     # arredonda as pontas
def inner(p, r): return p.buffer(r, 64).buffer(-r, 64)     # arredonda os cantos de dentro


def pill(cx, cy, w, h):
    r = min(w, h) / 2
    line = [(cx, cy - h / 2 + r), (cx, cy + h / 2 - r)] if h > w else [(cx - w / 2 + r, cy), (cx + w / 2 - r, cy)]
    return Point(cx, cy).buffer(r, 64) if abs(h - w) < .01 else LineString(line).buffer(r, 64)


def letter_l():
    return inner(outer(unary_union([box(0, -CAP, 43, 0), box(0, -39, 88, 0)]), 13), 8), 88


def letter_u(w=116, slot=30):
    cup = affinity.scale(dome(0, w, -X, 0, 54), 1, -1, origin=(0, -X / 2))
    end = -39 - slot / 2
    hole = box(w / 2 - slot / 2, -X - 30, w / 2 + slot / 2, end).union(Point(w / 2, end).buffer(slot / 2, 64))
    return outer(cup.difference(hole), 13), w


def letter_e():
    r, cy = X / 2 + 3, -X / 2
    top = outer(Point(r, cy).buffer(25, 64).intersection(box(0, cy - 60, 2 * r, cy - 5)), 4)
    slot = box(r + 4, cy + 14, 2 * r + 30, cy + 29).union(Point(r + 4, cy + 21.5).buffer(7.5, 64))
    return outer(Point(r, cy).buffer(r, 128).difference(top).difference(slot), 5), 2 * r


def body():
    b = dome(0, MW / 2 + 5, -MH, 0, 45).union(dome(MW / 2 - 5, MW, -MH, 0, 45))
    return outer(b.union(inner(b, 24).intersection(box(20, -MH - 5, MW - 20, -20))), 13)


def mascot(lid=1, happy=False, dx=0, dy=0):
    """O corpo com os olhos recortados. lid vai de 0 (fechado) a 1."""
    eyes = []
    for side in (-1, 1):
        cx = MW / 2 + side * EYE_X + dx
        if happy:
            arc = [(cx + 16 * math.cos(a), EYE_Y + 8 + dy - 17 * math.sin(a)) for a in (math.pi * i / 40 for i in range(41))]
            eyes.append(LineString(arc).buffer(4.8, 32))
        else:
            eyes.append(pill(cx, EYE_Y + dy, EYE_W + 4 * (1 - lid), max(8, EYE_H * lid)))
    return body().difference(unary_union(eyes))


def holes(m):
    """O fundo dos olhos, para pintar de escuro quando o logo vai sobre uma cor clara."""
    return unary_union([Polygon(i) for i in m.interiors])


def logo(**look):
    """Devolve (letras, mascote, largura)."""
    letters, x = [], 0
    p, w = letter_l(); letters.append(p); x += w + GAP - 6
    p, w = letter_u(); letters.append(affinity.translate(p, x)); x += w + GAP
    m = affinity.translate(mascot(**look), x)
    x += MW + GAP - 1
    p, w = letter_e(); letters.append(affinity.translate(p, x)); x += w
    return unary_union(letters), m, x


def rings(shape):
    for p in ([shape] if shape.geom_type == "Polygon" else getattr(shape, "geoms", [])):
        if not p.is_empty:
            yield p.exterior.coords, True
            for i in p.interiors: yield i.coords, False


def paint(img, shape, ox, oy, scale, color):
    mask = Image.new("L", img.size); d = ImageDraw.Draw(mask)
    for ring, solid in rings(shape):
        d.polygon([(ox + x * scale, oy + y * scale) for x, y in ring], fill=255 if solid else 0)
    img.paste(color, (0, 0), mask)


def svg(path, layers, view):
    def d(shape):
        return "".join("M" + "L".join(f"{x:.2f} {y:.2f}" for x, y in list(r)[:-1]) + "Z" for r, _ in rings(shape.simplify(.03)))
    body_ = "".join(f'<path fill="{c}" fill-rule="evenodd" d="{d(s)}"/>' for s, c in layers if not s.is_empty)
    path.write_text(f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="{view}" role="img" aria-label="Lume">{body_}</svg>\n')


def board(path):
    k = 2
    img = Image.new("RGB", (1400 * k, 900 * k), DARK); d = ImageDraw.Draw(img)
    font = ImageFont.truetype(str(pathlib.Path(__file__).parents[2] / "common/src/main/res/font/manrope.ttf"), 20 * k)
    font.set_variation_by_axes([600])

    def put(cx, by, s, ink=WHITE, tint=ACCENT, deep=DARK, **look):
        w, m, x = logo(**look); ox = cx * k - x * s * k / 2
        for shape, c in ((w, ink), (holes(m), deep), (m, tint)): paint(img, shape, ox, by * k, s * k, c)

    def alone(cx, by, s, tint, **look):
        paint(img, mascot(**look), cx * k - MW * s * k / 2, by * k, s * k, tint)

    put(700, 390, 1.9)
    for i, (t, look) in enumerate([("Olhando", dict(dx=9, dy=-2)), ("Piscando", dict(lid=0)), ("Sorrindo", dict(happy=True))]):
        cx = 150 + i * 210
        alone(cx, 640, .85, ACCENT, **look)
        d.text((cx * k, 680 * k), t, font=font, fill="#bcb6d1", anchor="mm")
    d.rounded_rectangle([720 * k, 510 * k, 900 * k, 690 * k], 42 * k, fill="#342f45")
    alone(810, 644, .72, ACCENT)
    d.rounded_rectangle([950 * k, 510 * k, 1350 * k, 690 * k], 28 * k, fill=PAPER)
    put(1150, 640, .55, INK, DEEP, INK)
    put(230, 810, .5, WHITE, WHITE); put(560, 810, .3); put(790, 810, .18)
    img.resize((1400, 900), Image.LANCZOS).save(path)


def main():
    here = pathlib.Path(__file__).parent
    w, m, x = logo()
    view = f"-8 {-CAP - 8} {x + 16:.0f} {CAP + 19}"
    svg(here / "lume.svg", [(w, WHITE), (m, ACCENT)], view)
    svg(here / "lume-fundo-claro.svg", [(w, INK), (holes(m), INK), (m, DEEP)], view)
    svg(here / "lume-simbolo.svg", [(mascot(), ACCENT)], f"-8 {-MH - 8} {MW + 16} {MH + 16}")
    board(here / "logotipo.png")


if __name__ == "__main__":
    main()
