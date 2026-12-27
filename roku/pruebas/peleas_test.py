#!/usr/bin/env python3
"""Compara PeleasLib.brs con el resultado esperado de transforma.ts (muestras guardadas).
Uso: peleas_test.py [carpeta de muestras]  (necesita brs-node en /home/claude/rokusim)"""
import json, os, shutil, subprocess, sys, tempfile
AQUI = os.path.dirname(os.path.abspath(__file__))
M = sys.argv[1] if len(sys.argv) > 1 else os.path.join(AQUI, "muestras")
SIM = os.environ.get("ROKUSIM", "/home/claude/rokusim")
tmp = tempfile.mkdtemp()
for f in ("ufc", "pfl", "box-temporada", "box-wiki"):
    shutil.copy(f"{M}/{f}.json", tmp)
names = ["PeleasLib.brs", "SportsLib.brs", "peleas_test.brs"]
shutil.copy(f"{AQUI}/../components/PeleasLib.brs", tmp)
shutil.copy(f"{AQUI}/../components/SportsLib.brs", tmp)
shutil.copy(f"{AQUI}/peleas_test.brs", tmp)
r = subprocess.run(["node", f"{SIM}/node_modules/brs-node/bin/brs.cli.js", "-r", tmp] + names, cwd=tmp, capture_output=True, text=True, timeout=300)
out = {}
for l in r.stdout.splitlines():
    if l.startswith("@@"):
        k, v = l[2:].split("@@", 1)
        out[k] = v
mal = 0
def dif(a, b, ruta):
    global mal
    if isinstance(a, dict) and isinstance(b, dict):
        for k in sorted((set(a) | set(b)) - {"wt"}):   # wt: peso por boxeador, extra solo de la Roku
            dif(a.get(k, "<falta>"), b.get(k, "<falta>"), ruta + "." + k)
    elif isinstance(a, list) and isinstance(b, list) and len(a) == len(b):
        for i, (x, y) in enumerate(zip(a, b)):
            dif(x, y, f"{ruta}[{i}]")
    elif a != b:
        mal += 1
        if mal < 15:
            print("MAL", ruta, "obtenido", repr(a)[:80], "esperado", repr(b)[:80])
for k, f in (("board", "peleas-board"), ("box", "peleas-box"), ("card", "peleas-card"), ("final", "peleas-card-final")):
    if k not in out:
        mal += 1
        print("sin salida", k, r.stdout[-1500:], r.stderr[-1500:])
        continue
    dif(json.loads(out[k]), json.load(open(f"{M}/{f}.json")), k)
for k, v in (("pesos", "Peso paja femenino|Peso mosca femenino|Rara|"), ("box2", "Canelo|Crawford||"), ("vacio", " 0"), ("otro", "true true true")):
    if out.get(k, "").strip() != v.strip():
        mal += 1
        print("MAL", k, repr(out.get(k)))
print(f"FALLARON {mal}" if mal else "TODO BIEN")
sys.exit(1 if mal else 0)
