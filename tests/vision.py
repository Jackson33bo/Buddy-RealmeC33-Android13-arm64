#!/usr/bin/env python3
"""Buddy Vision on a computer: draws two phone screens (light and dark) and checks what is found, and where.
Usage: tests/vision.py <hosttest binary> <tessdata dir> <output dir>. Needs Pillow and the DejaVu font."""
import json, os, subprocess, sys
from PIL import Image, ImageDraw, ImageFont

binary, tessdata, out = sys.argv[1:4]
FONT = "/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf"
failures = 0


def check(name, ok):
    global failures
    print(("ok   " if ok else "FAIL ") + name)
    failures += 0 if ok else 1


def screen(dark):
    bg, fg = ((18, 18, 18), (235, 235, 235)) if dark else ((255, 255, 255), (30, 30, 30))
    im = Image.new("RGB", (720, 1600), bg)
    d = ImageDraw.Draw(im)
    f = ImageFont.truetype(FONT, 30)
    d.text((40, 120), "Ajustes del sistema", font=ImageFont.truetype(FONT, 40), fill=fg)
    d.text((140, 260), "Conexiones", font=f, fill=fg)
    d.text((140, 370), "Pantalla y brillo", font=f, fill=fg)
    d.text((140, 415), "Tema, fondo y tamaño de letra", font=ImageFont.truetype(FONT, 22), fill=fg)
    # two icons without text
    d.ellipse((50, 250, 100, 300), outline=fg, width=6)
    d.rectangle((52, 365, 98, 411), fill=(230, 120, 40))
    # a filled button and an outlined one
    d.rounded_rectangle((160, 600, 560, 690), radius=44, fill=(30, 90, 210))
    d.text((360, 645), "Continuar", font=f, fill=(255, 255, 255), anchor="mm")
    d.rounded_rectangle((160, 740, 560, 830), radius=16, outline=fg, width=3)
    d.text((360, 785), "Cancelar", font=f, fill=fg, anchor="mm")
    return im


for dark in (False, True):
    label = "dark" if dark else "light"
    path = f"{out}/{label}.{os.environ.get('IMG_EXT', 'png')}"
    screen(dark).save(path)
    r = subprocess.run([binary, tessdata, path], capture_output=True, text=True)
    if r.returncode != 0:
        print(label, "exit", r.returncode, r.stderr[-2000:])
        sys.exit(1)
    els = json.loads(r.stdout)["elements"]
    print(label, r.stderr.strip(), [(e["type"], e["text"], e["x"], e["y"], e["w"], e["h"]) for e in els])

    def at(kind, text, x, y):
        return any(e["type"] == kind and text in e["text"] and e["x"] <= x <= e["x"] + e["w"]
                   and e["y"] <= y <= e["y"] + e["h"] for e in els)

    check(label + ": title", at("text", "Ajustes del sistema", 200, 142))
    check(label + ": rows", at("text", "Conexiones", 200, 278) and at("text", "Pantalla y brillo", 220, 388))
    check(label + ": small text", at("text", "fondo", 250, 428))
    check(label + ": filled button", at("button", "Continuar", 360, 645))
    check(label + ": outlined button", at("button", "Cancelar", 360, 785))
    check(label + ": icons", at("icon", "", 75, 275) and at("icon", "", 75, 388))

sys.exit(1 if failures else 0)
