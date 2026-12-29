"""Un sitio de ejemplo para las pruebas: páginas cortas y archivos que bajan lento, que fallan o que nacen en la misma página."""
import http.server, math, struct, threading, time, urllib.parse, zlib

PUERTO = 8099
CASA = f"http://localhost:{PUERTO}"
pedidos = {}


def png(w=640, h=420):
    """Un cielo de atardecer con un cerro, hecho aquí mismo."""
    filas = bytearray()
    for y in range(h):
        filas.append(0)
        for x in range(w):
            lejos = h * .62 - 60 * math.sin(x / 95) - 16 * math.sin(x / 31); cerca = h * .8 - 34 * math.sin(x / 140 + 2) - 9 * math.sin(x / 23)
            t = y / h
            filas += bytes((46, 38, 66)) if y > cerca else bytes((98, 78, 128)) if y > lejos else bytes((int(110 + 145 * t), int(90 + 110 * t), int(165 + 10 * t)))
    trozo = lambda n, d: struct.pack(">I", len(d)) + n + d + struct.pack(">I", zlib.crc32(n + d))
    return b"\x89PNG\r\n\x1a\n" + trozo(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 2, 0, 0, 0)) + trozo(b"IDAT", zlib.compress(bytes(filas), 6)) + trozo(b"IEND", b"")


FOTO = png()
PDF = b"%PDF-1.1\n1 0 obj<</Type/Catalog/Pages 2 0 R>>endobj\n2 0 obj<</Type/Pages/Kids[3 0 R]/Count 1>>endobj\n3 0 obj<</Type/Page/Parent 2 0 R/MediaBox[0 0 300 300]>>endobj\ntrailer<</Root 1 0 R>>\n%%EOF\n" + b"% " + b"x" * 180_000
HOJA = """<!doctype html><html lang="%s"><meta charset="utf-8"><meta name="viewport" content="width=device-width"><title>%s</title>
<style>body{font:18px/1.6 sans-serif;margin:22px;color:#26223a;background:#fbf9ff}h1{font:500 30px serif}a{color:#5b45b0;display:block;margin:16px 0}img{width:100%%;border-radius:18px}</style><article>%s</article></html>"""
PAGINAS = {
    "/": ("es", "Aves del páramo", """<h1>Aves del páramo</h1><p>Archivos para llevar al campo, preparados por el club de observadores de aves del barrio.</p><img src="/paramo.png" alt="Atardecer en el páramo">
<a id="guia" href="/bajar/guia">Guía de aves del páramo</a><a id="video" href="/bajar/video">Video del vuelo de la mañana</a><a id="falla" href="/bajar/falla">Mapa de los senderos</a>
<a id="lista" href="#" onclick="hacer();return false">Lista de aves en una hoja</a><a id="canto" href="data:audio/wav;base64,UklGRiQAAABXQVZFZm10IBAAAAABAAEAQB8AAEAfAAABAAgAZGF0YQAAAAA=" download="canto.wav">Canto del curiquingue</a>
<a id="condor" href="/condor">The Andean condor</a><a id="correo" href="mailto:club@example.org">Escribir al club</a><p style="height:900px"></p>
<script>function hacer(){const a=document.createElement('a');a.href=URL.createObjectURL(new Blob(['especie,cuantas\\ncondor,2\\n'],{type:'text/csv'}));a.download='lista de aves.csv';document.body.append(a);a.click();}</script>"""),
    "/condor": ("en", "The Andean condor", """<h1>The Andean condor</h1><p id="uno">The Andean condor is one of the largest flying birds in the world. Its wings can open more than three meters.</p>
<p>It hardly flaps: it rides the warm air that climbs the mountains, and it can glide for hours without spending energy.</p><p>A pair raises a single chick every two years, so every nest counts.</p>"""),
    "/texto": ("es", "Vuelo del cóndor", """<style>p a{display:inline}</style><h1>Vuelo del cóndor</h1><p id="uno">El <a href="/condor">cóndor andino</a> planea sobre el <b>páramo</b>.<sup>[1]</sup> Casi nunca aletea. Vive en <i>las alturas</i>, lejos de todo.</p>
<p id="dos">Cada pareja cría un solo pichón cada dos años. Por eso cada nido cuenta mucho.</p><p id="tres">Primero sube con el aire caliente.<br>Después baja despacio hasta la quebrada.</p>
<p id="cuatro">amarillo verdoso celeste rosado subrayado</p><p style="height:1800px"></p><p id="fin">Aquí se acaba.</p>"""),
    "/medir": ("es", "Para medir", """<h1>Para medir</h1><p id="guion">sin guiones</p><script>document.getElementById('guion').textContent='con guiones';document.cookie='prueba=1'</script><p id="uno">Una línea de texto para medir la letra.</p><img src="/paramo.png" alt="Atardecer"><p style="height:1500px"></p>"""),
}
BAJAR = {"guia": ("guia-aves-del-paramo.pdf", "application/pdf"), "video": ("vuelo de la mañana.mp4", "video/mp4"), "falla": ("mapa-senderos.zip", "application/zip")}


class Sitio(http.server.BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"

    def log_message(self, *a): pass
    def do_HEAD(self): self.do_GET()

    def cabeza(self, codigo, tipo, largo, **mas):
        self.send_response(codigo); self.send_header("Content-Type", tipo); self.send_header("Content-Length", str(largo))
        for k, v in mas.items(): self.send_header(k.replace("_", "-"), v)
        self.end_headers()

    def do_GET(self):
        ruta = self.path.split("?")[0]; quien = self.headers.get("User-Agent", "")[:40]
        if ruta != "/favicon.ico": print("  sitio:", self.command, ruta, quien, flush=True)
        try:
            if ruta in PAGINAS: c = (HOJA % PAGINAS[ruta]).encode(); self.cabeza(200, "text/html; charset=utf-8", len(c)); return self.command == "HEAD" or self.wfile.write(c)
            if ruta == "/paramo.png": self.cabeza(200, "image/png", len(FOTO)); return self.command == "HEAD" or self.wfile.write(FOTO)
            cual = ruta.rsplit("/", 1)[-1]
            if cual not in BAJAR: return self.cabeza(404, "text/plain", 0)
            pedidos[ruta] = n = pedidos.get(ruta, 0) + 1
            nombre, tipo = BAJAR[cual]; dispo = f"attachment; filename*=UTF-8''{urllib.parse.quote(nombre)}"
            # La primera visita es la del navegador; la segunda, la de quien baja.
            if cual == "falla" and n == 2: return self.cabeza(404, "text/plain", 0)
            if cual == "guia": self.cabeza(200, tipo, len(PDF), Content_Disposition=dispo); return self.command == "HEAD" or self.wfile.write(PDF)
            if cual == "falla": self.cabeza(200, tipo, 50_000, Content_Disposition=dispo); return self.command == "HEAD" or self.wfile.write(b"z" * 50_000)
            self.cabeza(200, tipo, 24_000_000, Content_Disposition=dispo)
            if self.command != "HEAD":
                for _ in range(240): self.wfile.write(b"v" * 100_000); time.sleep(.25)
        except OSError: self.close_connection = True


def prender():
    s = http.server.ThreadingHTTPServer(("127.0.0.1", PUERTO), Sitio); s.daemon_threads = True
    threading.Thread(target=s.serve_forever, daemon=True).start()
