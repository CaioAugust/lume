#!/usr/bin/env python3
"""O mascote do Lume de corpo inteiro. Precisa de shapely e pillow.

    python3 design/logo/mascote.py

É uma forma só, de uma cor. Em cima, as duas curvas do "m" do logotipo; embaixo, as mesmas curvas espelhadas viram
os pés. Escondido, ele se abaixa atrás da linha do nome e o que sobra acima dela é exatamente o "m".
"""
import pathlib, sys
from PIL import Image, ImageDraw, ImageFont
from shapely import affinity
from shapely.geometry import box

sys.dont_write_bytecode = True
sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent))
import gerar as logo

MW, MH, MID = logo.MW, logo.MH, logo.MW / 2
BODY = 50                            # quanto do corpo fica abaixo do m


def whole():
    """O corpo com os pés em y = 0."""
    tall = MH + BODY
    top = affinity.translate(logo.body(), 0, -BODY).intersection(box(0, -tall, MW, -tall / 2))
    feet = logo.dome(0, MID + 3, -tall, 0, 43).union(logo.dome(MID - 3, MW, -tall, 0, 43))
    feet = affinity.scale(logo.inner(feet, 9), 1, -1, origin=(0, -tall / 2)).intersection(box(0, -tall / 2 - 1, MW, 0))
    return top.union(feet)


WHOLE = whole()


def figure(sink=0, squash=0, lean=0, y=0, clip=True, **look):
    """(corpo, olhos) com os pés em y = 0. sink de 0 a 1 o abaixa atrás da linha; squash achata ou estica."""
    eyes = affinity.translate(logo.body().difference(logo.mascot(**look)), 0, -BODY)
    out = []
    for p in (WHOLE.difference(eyes), eyes):
        if squash: p = affinity.scale(p, 1 + squash * .7, 1 - squash, origin=(MID, 0))
        if lean: p = affinity.rotate(p, lean, origin=(MID, 0))
        p = affinity.translate(p, 0, BODY * sink + y)
        out.append(p.intersection(box(-400, -900, 900, 0)) if clip else p)
    # Quanto mais escondido, mais a base cortada pela linha ganha os cantos do m.
    corner = 13 * min(1, max(0, sink))
    if clip and corner > .1:
        filled = logo.outer(out[0].union(out[1]).buffer(.01), corner)
        out[0] = filled.difference(out[1])
    return out


def main():
    here = pathlib.Path(__file__).resolve().parent
    k = 2; img = Image.new("RGB", (1400 * k, 860 * k), logo.DARK); d = ImageDraw.Draw(img)
    font = ImageFont.truetype(str(here.parents[1] / "common/src/main/res/font/manrope.ttf"), 20 * k)
    font.set_variation_by_axes([600])
    letters, _, width = logo.logo()
    mx = width - (logo.X + 6) - logo.GAP + 1 - MW

    def put(x, base, s, **pose):
        for p, c in zip(figure(**pose), (logo.ACCENT, logo.DARK)): logo.paint(img, p, x * k, base * k, s * k, c)

    def text(x, y, t): d.text((x * k, y * k), t, font=font, fill="#bcb6d1", anchor="mm")

    def word(cx, base, s, t, **pose):
        x = cx - width * s / 2
        logo.paint(img, letters, x * k, base * k, s * k, logo.WHITE)
        put(x + mx * s, base, s, **pose); text(cx, base + 42, t)

    put(130, 360, 1.5); text(130 + MID * 1.5, 412, "De pé")
    for x, t, pose in ((560, "Feliz", dict(happy=True)), (830, "Curioso", dict(dx=11, lean=7, clip=False)),
                       (1100, "Pulando", dict(y=-36, squash=-.1))):
        put(x, 360, .95, **pose); text(x + MID * .95, 412, t)
    word(250, 760, .72, "Fora do esconderijo")
    word(700, 760, .72, "Se abaixando", sink=.55)
    word(1150, 760, .72, "Escondido: vira o m", sink=1)
    img.resize((1400, 860), Image.LANCZOS).save(here / "mascote.png")
    b, e = figure()
    logo.svg(here / "mascote.svg", [(b, logo.ACCENT), (e, logo.DARK)], f"-10 {-MH - BODY - 10} {MW + 20} {MH + BODY + 20}")


if __name__ == "__main__":
    main()
