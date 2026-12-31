"""Proveedor falso para la prueba en Android virtual: lo mismo que la prueba de Roku, más video de verdad."""
import os, sys
sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "roku", "pruebas"))
import mock
from http.server import ThreadingHTTPServer

class H(mock.H):
    def do_HEAD(self):
        self.do_GET()
    def do_GET(self):
        p = self.path.split("?")[0]
        if p.startswith(("/movie/", "/series/", "/live/")):
            vivo = p.startswith("/live/") or p.endswith(".ts")
            f = "/tmp/vivo.ts" if vivo else "/tmp/cine.mp4"
            if p.endswith(".m3u8"):
                return self.send({"error": "404"}, 404)
            d = open(f, "rb").read(); n = len(d); a, b, code = 0, n - 1, 200
            r = self.headers.get("Range", "")
            if r.startswith("bytes=") and not vivo:
                x, _, y = r[6:].partition("-")
                a = int(x or 0); b = min(int(y) if y else n - 1, n - 1); code = 206
            self.send_response(code)
            self.send_header("Content-Type", "video/mp2t" if vivo else "video/mp4")
            self.send_header("Content-Length", str(b - a + 1)); self.send_header("Accept-Ranges", "bytes")
            if code == 206: self.send_header("Content-Range", f"bytes {a}-{b}/{n}")
            self.end_headers()
            try: self.wfile.write(d[a:b + 1])
            except (BrokenPipeError, ConnectionResetError): pass
            return
        return super().do_GET()

ThreadingHTTPServer(("127.0.0.1", 8099), H).serve_forever()
