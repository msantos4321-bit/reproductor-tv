#!/usr/bin/env python3
"""Teclas al azar durante N segundos (300 de fábrica). Falla si la app truena.
Uso: ./build_test.sh && python3 azar.py [segundos] [semilla]   (con mock.py prendido)
Si la app se cierra porque el azar aceptó «Salir», se vuelve a abrir y sigue."""
import os, pty, random, re, select, shutil, subprocess, sys, time

dur = int(sys.argv[1]) if len(sys.argv) > 1 else 300
seed = int(sys.argv[2]) if len(sys.argv) > 2 else 1
random.seed(seed)
KEYS = {"up": b"\x1b[A", "down": b"\x1b[B", "right": b"\x1b[C", "left": b"\x1b[D", "ok": b"\r",
        "back": b"\x1b[3~", "options": b"\x1b[2~", "play": b"\x1b[F"}
PESOS = {"up": 12, "down": 18, "right": 18, "left": 12, "ok": 22, "back": 9, "options": 3, "play": 3}
# copia de prueba que anota cada sección abierta, para saber qué se recorrió
nav = "/tmp/rokutest/components/sec/Nav.brs"
s = open(nav).read()
s = re.sub(r"(sub openSection\([^\n]*\n)", r'\1    print "SEC "; id\n', s, count=1)
open(nav, "w").write(s)
subprocess.run("cd /tmp/rokutest && rm -f ../rokutest.zip && zip -qr ../rokutest.zip .", shell=True, check=True)
deep = "lic=CC-TEST-0001,srv=http://127.0.0.1:8099,usr=demo,pwd=demo,hh=HH,hs=SS"
log = b""
pid = fd = None


def abre():
    global pid, fd
    pid, fd = pty.fork()
    if pid == 0:
        os.chdir("/home/claude/rokusim")
        os.execvpe("node", ["node", "node_modules/brs-node/bin/brs.cli.js", "-s", "shot.png", "-c", "0", "-k", deep, "/tmp/rokutest.zip"], dict(os.environ, TZ="America/Tijuana"))
    pump(6)


def pump(sec):
    """Lee la salida; devuelve False si el simulador terminó."""
    global log
    end = time.time() + sec
    while time.time() < end:
        r, _, _ = select.select([fd], [], [], 0.05)
        if r:
            try:
                d = os.read(fd, 65536)
            except OSError:
                return False
            if not d:
                return False
            log += d
    return True


abre()
fin = time.time() + dur
teclas = reinicios = 0
falla = None
marca = 0
cola = []
while time.time() < fin and not falla:
    if not cola:
        if random.random() < 0.05:
            # salta a otra sección por el menú, para recorrerlas todas
            cola = ["back", "left", "left", "left", "left"] + [random.choice(["up", "down"])] * random.randint(1, 9) + ["ok", "down", "ok"]
        else:
            cola = [random.choices(list(PESOS), weights=list(PESOS.values()))[0]]
    k = cola.pop(0)
    try:
        os.write(fd, KEYS[k])
    except OSError:
        pass
    teclas += 1
    vivo = pump(random.choice([0.1, 0.2, 0.35, 0.6]))
    nuevo = log[marca:].decode("utf8", "replace")
    if "EXIT_BRIGHTSCRIPT" in nuevo or "Dot Operator" in nuevo or "Member function not found" in nuevo or "Type Mismatch" in nuevo:
        falla = nuevo[-2000:]
    elif not vivo or "Finished 'rokutest.zip'" in nuevo:
        if "EXIT_USER_NAV" in nuevo:
            reinicios += 1
            marca = len(log)
            abre()
            cola = []
        else:
            falla = nuevo[-2000:] or "el simulador terminó sin explicación"
try:
    os.kill(pid, 9)
except OSError:
    pass
txt = log.decode("utf8", "replace")
open("/home/claude/rokusim/console-azar.log", "w").write(txt)
secs = {}
for n in re.findall(r"^SEC (\w+)", txt, re.M):
    secs[n] = secs.get(n, 0) + 1
errores = [l for l in txt.splitlines() if "BRIGHTSCRIPT: ERROR" in l and "ParseJSON" not in l]
print(f"semilla {seed}: {teclas} teclas, {int(dur - max(0, fin - time.time()))} s, reinicios por «Salir»: {reinicios}")
print("secciones:", ", ".join(f"{k} {v}" for k, v in sorted(secs.items())))
print("errores de BrightScript:", len(errores))
for l in sorted(set(errores))[:5]:
    print("  ", l[:200])
print("FALLA:\n" + falla if falla else "SIN CIERRES")
sys.exit(1 if falla else 0)
