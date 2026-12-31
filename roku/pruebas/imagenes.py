#!/usr/bin/env python3
"""Vuelve a generar las imágenes propias de la interfaz (iconos Lucide, paneles, degradados).
Uso: imagenes.py <carpeta de iconos lucide>"""
import io, os, sys
from PIL import Image, ImageDraw, ImageFilter
import cairosvg

OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "images")
ICONS = sys.argv[1] if len(sys.argv) > 1 else "/home/claude/noche/iconos/lucide"
BG = (0x1C, 0x1C, 0x1E)
W = (255, 255, 255, 255)

NAMES = """search house tv calendar-days film clapperboard trophy swords bookmark settings play info plus
check rotate-ccw star user key-round smartphone circle-help refresh-cw eraser delete space message-circle
server trash-2 bell eye circle-alert skip-forward pause captions audio-lines monitor-play list-video
arrow-down-a-z log-in""".split()

for n in NAMES:
    s = open(f"{ICONS}/{n}.svg").read().replace("currentColor", "#FFFFFF")
    png = cairosvg.svg2png(bytestring=s.encode(), output_width=88, output_height=88)
    Image.open(io.BytesIO(png)).save(f"{OUT}/ic_{n}.png")
# estrella rellena (favoritos) y triángulo de reproducir relleno
for n in ("star", "play"):
    s = open(f"{ICONS}/{n}.svg").read().replace("currentColor", "#FFFFFF").replace('fill="none"', 'fill="#FFFFFF"')
    png = cairosvg.svg2png(bytestring=s.encode(), output_width=88, output_height=88)
    Image.open(io.BytesIO(png)).save(f"{OUT}/ic_{n}_full.png")


def rr(w, h, r, fill=W, k=4):
    im = Image.new("RGBA", (w * k, h * k), (255, 255, 255, 0))
    ImageDraw.Draw(im).rounded_rectangle([0, 0, w * k - 1, h * k - 1], r * k, fill=fill)
    return im.resize((w, h), Image.LANCZOS)


def nine(im, edge, name):
    w, h = im.size
    c = Image.new("RGBA", (w + 2, h + 2), (0, 0, 0, 0))
    c.paste(im, (1, 1))
    d = ImageDraw.Draw(c)
    d.line([(edge + 1, 0), (w - edge, 0)], fill=(0, 0, 0, 255))
    d.line([(0, edge + 1), (0, h - edge)], fill=(0, 0, 0, 255))
    d.line([(1, h + 1), (w, h + 1)], fill=(0, 0, 0, 255))
    d.line([(w + 1, 1), (w + 1, h)], fill=(0, 0, 0, 255))
    c.save(f"{OUT}/{name}.9.png")


nine(rr(48, 48, 12), 16, "round")
nine(rr(64, 64, 24), 28, "pill")
# borde blanco de 4 px (el foco)
def ring(size, r, t, k=4):
    im = Image.new("RGBA", (size * k, size * k), (255, 255, 255, 0))
    ImageDraw.Draw(im).rounded_rectangle([0, 0, size * k - 1, size * k - 1], r * k, outline=W, width=t * k)
    return im.resize((size, size), Image.LANCZOS)


nine(ring(64, 14, 4), 20, "ring")
nine(ring(64, 14, 4), 20, "focus")
sh = Image.new("RGBA", (96, 96), (0, 0, 0, 0))
ImageDraw.Draw(sh).rounded_rectangle([24, 24, 71, 71], 12, fill=(0, 0, 0, 190))
nine(sh.filter(ImageFilter.GaussianBlur(10)), 36, "shadow")

# círculos
c = Image.new("RGBA", (880, 880), (255, 255, 255, 0))
ImageDraw.Draw(c).ellipse([0, 0, 879, 879], fill=W)
c.resize((440, 440), Image.LANCZOS).save(f"{OUT}/circ.png")
c = Image.new("RGBA", (944, 944), (255, 255, 255, 0))
ImageDraw.Draw(c).ellipse([0, 0, 943, 943], outline=W, width=14)
c.resize((472, 472), Image.LANCZOS).save(f"{OUT}/circ_ring.png")
# máscara: blanco fuera del círculo (se tiñe del color del fondo) para fotos redondas
a = Image.new("L", (880, 880), 255)
ImageDraw.Draw(a).ellipse([6, 6, 873, 873], fill=0)
m = Image.new("RGBA", (440, 440), W)
m.putalpha(a.resize((440, 440), Image.LANCZOS))
m.save(f"{OUT}/circ_mask.png")

# girito
s = Image.new("RGBA", (384, 384), (255, 255, 255, 0))
d = ImageDraw.Draw(s)
d.arc([12, 12, 371, 371], 0, 360, fill=(255, 255, 255, 50), width=40)
d.arc([12, 12, 371, 371], 270, 360, fill=W, width=40)
s.resize((96, 96), Image.LANCZOS).save(f"{OUT}/spinner.png")


def smooth(x):
    x = min(1.0, max(0.0, x))
    return x * x * (3 - 2 * x)


def shade(w, h, f, name):
    im = Image.new("RGBA", (w, h))
    px = im.load()
    for x in range(w):
        for y in range(h):
            px[x, y] = BG + (int(round(255 * f(x, y))),)
    im.save(f"{OUT}/{name}.png")


# portada: limpio a la izquierda y abajo, sin cortes
shade(960, 320, lambda x, y: 1 - (1 - (1 - smooth((x - 360) / 380)) * 0.97) * (1 - smooth((y - 150) / 168)), "hero_shade")
shade(960, 540, lambda x, y: 1 - (1 - (0.94 - 0.62 * smooth((x - 380) / 520))) * (1 - 0.9 * smooth((y - 250) / 280)), "detail_shade")
shade(80, 8, lambda x, y: 0.55 * (1 - smooth(x / 79)), "menu_shadow")

# cartel de relleno
p = Image.new("RGBA", (232, 348), (0x2C, 0x2C, 0x2E, 255))
ic = Image.open(f"{OUT}/ic_film.png").convert("RGBA")
ic.putalpha(ic.getchannel("A").point(lambda v: v * 28 // 100))
p.alpha_composite(ic, ((232 - 88) // 2, (348 - 88) // 2))
p.save(f"{OUT}/poster.png")
print("imágenes listas")

# pantalla de arranque 2.0 (grafito, mismo color que splash_color)
def _splash():
    import os
    from PIL import Image, ImageDraw, ImageFont
    raiz = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..")
    im = Image.new("RGB", (1920, 1080), (28, 28, 30))
    d = ImageDraw.Draw(im)
    f = ImageFont.truetype(os.path.expanduser("/home/claude/rokusim/node_modules/brs-node/bin/common/Fonts/Metropolis-SemiBold.ttf"), 96) if os.path.exists("/home/claude/rokusim/node_modules/brs-node/bin/common/Fonts/Metropolis-SemiBold.ttf") else ImageFont.truetype("DejaVuSans-Bold.ttf", 96)
    d.text((960, 520), "CineCasa", font=f, fill=(245, 245, 247), anchor="mm")
    d.rounded_rectangle((900, 604, 1020, 612), 4, fill=(76, 155, 255))
    im.save(os.path.join(raiz, "images", "splash_fhd.png"))


_splash()
