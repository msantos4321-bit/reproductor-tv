import json, os, sys, time
from xml.sax.saxutils import escape
os.makedirs("prefs", exist_ok=True); now = int(time.time() * 1000); B = "http://127.0.0.1:8099"
def w(n, **k):
    o = "<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n<map>\n"
    for a, v in k.items():
        if isinstance(v, bool): o += f'<boolean name="{a}" value="{str(v).lower()}" />\n'
        elif isinstance(v, int): o += f'<long name="{a}" value="{v}" />\n'
        else: o += f'<string name="{a}">{escape(v if isinstance(v, str) else json.dumps(v, ensure_ascii=False), {chr(34): "&quot;"})}</string>\n'
    open(f"prefs/{n}.xml", "w", encoding="utf8").write(o + "</map>\n")
if len(sys.argv) > 1:
    w("avisos_app", list=[{"id": "fight:x", "t": "Prueba vs. Aviso", "at": now + 100_000, "ev": now + 1_900_000, "timed": True, "shown": False, "posted": False}])
else:
    w("cinecasa", server=B, user="prueba", **{"pass": "prueba"}, ua="IPTVSmartersPro", vendorSrv=False, tvLayout=os.environ.get("TV") == "1")
    w("cloud", licCode="CC-TEST-0001", licOkAt=now, deviceId="humo0001")
    w("profiles", list={"p1": {"name": "Prueba", "color": 0, "pin": "", "kids": False, "admin": True, "created": 1}}, deviceDefault="p1")
    w("library_p1", progress={"movie:503": {"kind": "movie", "id": 503, "sid": 0, "t": "Mar de fondo", "st": "", "img": f"{B}/poster/P3.png", "pos": 20000, "dur": 120000, "up": now, "s": 0, "e": 0}},
      mylist=[{"kind": "movie", "id": 503, "title": "Mar de fondo", "image": f"{B}/poster/P3.png", "added": now}, {"kind": "series", "id": 701, "title": "Serie", "image": f"{B}/poster/S1.png", "added": now}],
      favch=[101], recentch=[101])
