"""Prende Luna Web en un celular de prueba (emulador) y la usa como la usaría alguien.

Uso: probar.py <luna_web.apk> <luna_de_mentira.apk> <parte>. Las capturas salen en el registro.
"""
import base64, json, os, re, subprocess, sys, time, urllib.parse, urllib.request, zipfile
import xml.etree.ElementTree as ET
import websocket
import sitio

APK, LUNA, PARTE = sys.argv[1:4]
AQUI = os.path.dirname(os.path.abspath(__file__))
P = "com.freddzen.lunaweb"
fallas = []


def adb(*a, bytes_=False, t=60):
    try: r = subprocess.run(["adb", *a], capture_output=True, timeout=t)
    except subprocess.TimeoutExpired:
        print("tardó demasiado:", " ".join(a)[:120]); return b"" if bytes_ else ""
    return r.stdout if bytes_ else (r.stdout + r.stderr).decode(errors="replace")


def sh(c, **k): return adb("shell", c, **k)


API = int(sh("getprop ro.build.version.sdk").strip() or 0)
W, H = 1080, 2400
PUNTO = 2.625  # píxeles por dp
ARRIBA = 142 if API >= 31 else 63  # donde empieza la página, debajo de la hora


def foto(nombre, caja=(0, 0, 1, 1), ancho=420):
    f = f"/tmp/{nombre}.png"
    open(f, "wb").write(adb("exec-out", "screencap", "-p", bytes_=True))
    r = subprocess.run(["java", f"{AQUI}/Achicar.java", f, f"{API}_{nombre}", str(ancho), *map(str, caja)], capture_output=True, text=True)
    print(r.stdout if r.returncode == 0 else "sin captura " + r.stderr[:300])


def cierres(donde):
    c = adb("logcat", "-b", "crash", "-d")
    if P in c:
        fallas.append(f"se cerró en {donde}"); print(f"### CIERRE en {donde}\n" + c[:7000])
    adb("logcat", "-b", "crash", "-c")
    w = [l for l in adb("logcat", "-d", "-v", "brief", "prueba:V", "Logos:V", "Lens:V", "AndroidRuntime:E", "ActivityManager:E", "*:S").splitlines() if l and "beginning of" not in l]
    if w: print(f"--- registro en {donde}\n" + "\n".join(w[:30]))
    adb("logcat", "-c")


def pantalla():
    for _ in range(3):
        sh("rm -f /sdcard/u.xml; uiautomator dump /sdcard/u.xml >/dev/null 2>&1")
        x = adb("exec-out", "cat", "/sdcard/u.xml", bytes_=True).decode(errors="replace")
        try: return list(ET.fromstring(x).iter("node"))
        except ET.ParseError: time.sleep(1)
    return []


def textos(): return [n.get("text") or "«" + n.get("content-desc") + "»" for n in pantalla() if n.get("text") or n.get("content-desc")]


def tocar(texto, espera=1.5, largo=False, cual=0, exacto=True, obligado=True):
    for intento in range(4):
        ns = [n for n in pantalla() if (texto in (n.get("text"), n.get("content-desc")) if exacto else texto in (n.get("text") or "") + (n.get("content-desc") or ""))]
        if len(ns) > cual:
            a, b, c, d = map(int, re.findall(r"\d+", ns[cual].get("bounds")))
            x, y = (a + c) // 2, (b + d) // 2
            sh(f"input swipe {x} {y} {x} {y} 900" if largo else f"input tap {x} {y}"); time.sleep(espera); return True
        time.sleep(1.5)
    if obligado: fallas.append(f"no encontré «{texto}»"); print("!!! no encontré", texto, "en", textos()[:60])
    return False


def atras(t=1.5): sh("input keyevent BACK"); time.sleep(t)


def ver(nombre, *deben, **k):
    foto(nombre, **k); t = textos(); print("«" + nombre + "»", " | ".join(t)[:1500])
    for d in deben:
        if not any(d in x for x in t): fallas.append(f"{nombre}: falta «{d}»"); print("!!! falta", d)
    cierres(nombre)


def abrir(url, t=9): sh(f"am start -a android.intent.action.VIEW -d '{url}' -p {P} >/dev/null"); time.sleep(t)


def barra():
    """Al bajar por la página la barra se esconde; con un tironcito vuelve."""
    if "«Menú»" not in textos(): sh("input swipe 540 900 540 1250 200"); time.sleep(1.2)


def del_menu(cual, t=2.5):
    barra(); tocar("Menú", 2)
    if cual not in textos(): sh("input swipe 540 1900 540 900 300"); time.sleep(1)
    tocar(cual, t)


def boton_de_luna(t=4):
    """La carita de la barra, que va dos lugares antes del menú."""
    for n in pantalla():
        if n.get("content-desc") == "Menú":
            a, b, c, d = map(int, re.findall(r"\d+", n.get("bounds")))
            sh(f"input tap {(a + c) // 2 - int(89 * PUNTO)} {(b + d) // 2}"); time.sleep(t); return
    fallas.append("no está la barra"); print("!!! no está la barra", textos()[:40])


def campo():
    """Donde se le escribe a Luna, al lado del más."""
    for n in pantalla():
        if n.get("content-desc") == "Más cosas":
            a, b, c, d = map(int, re.findall(r"\d+", n.get("bounds"))); sh(f"input tap 540 {(b + d) // 2}"); time.sleep(2); return
    fallas.append("no está el campo de Luna")


def pagina(js, busca=""):
    """Corre algo dentro de la página abierta (los emuladores dejan mirar los WebView)."""
    pid = sh(f"pidof {P}").split()
    if not pid: return "sin proceso"
    adb("forward", "tcp:9333", f"localabstract:webview_devtools_remote_{pid[0]}")
    try:
        hojas = [h for h in json.load(urllib.request.urlopen("http://127.0.0.1:9333/json", timeout=10)) if h["type"] == "page" and busca in h["url"]]
        hojas.sort(key=lambda h: '"visible":true' not in h.get("description", "").replace(" ", "") )
        ws = websocket.create_connection(hojas[0]["webSocketDebuggerUrl"], timeout=20, suppress_origin=True)
        ws.send(json.dumps({"id": 1, "method": "Runtime.evaluate", "params": {"expression": js, "returnByValue": True, "awaitPromise": True}}))
        while True:
            m = json.loads(ws.recv())
            if m.get("id") == 1: ws.close(); return m["result"]["result"].get("value", m["result"])
    except Exception as e: return f"no pude mirar la página: {e!r}"


def instalar(con_luna=True):
    # Al cambiar de idioma Android se reinicia por dentro: esperar a que vuelva del todo.
    for i in range(40):
        if "package:" in sh("pm path android") and sh("getprop sys.boot_completed").strip() == "1" and "mCurrentFocus=Window" in sh("dumpsys window"):
            r = adb("install", "-r", "-g", APK, t=180).strip()
            if "Success" in r: break
            print(r)
        time.sleep(3)
    time.sleep(8); print("instalado", i)
    if con_luna: print(adb("install", "-r", LUNA).strip())
    sh("settings put secure show_ime_with_hard_keyboard 0"); sh("settings put global window_animation_scale 1")
    sh("cmd uimode night yes" if API >= 29 else "true")
    for i in range(5):
        print(sh(f"am start -W -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n {P}/info.plateaukao.einkbro.activity.BrowserActivity").strip().replace("\n", " | ")); time.sleep(9)
        if "no responde" in " ".join(textos()[:3]): print("Android dice que no responde, con el emulador recién prendido"); tocar("Esperar", 5, obligado=False)
        if P in sh("dumpsys activity activities | grep -E 'mResumedActivity|topResumedActivity|ResumedActivity'"): break
        # A veces Android se reinicia a media instalación y deja la app sin su carpeta de datos.
        if i in (1, 3): print("otra vez:", adb("uninstall", P).strip(), adb("install", "-g", APK, t=180).strip()); time.sleep(5)
    adb("logcat", "-b", "crash", "-c")


def cara():
    instalar(False)
    ver("inicio", "Luna Web", "Busca o escribe una web", "Pregúntale a Luna")
    tocar("Busca o escribe una web", 2); sh("input text 'aves%sde%scuenca'"); time.sleep(3)
    ver("buscar", "Preguntarle a Luna")
    sh("input keyevent ENTER"); time.sleep(10); ver("resultado", "Inicio")
    abrir("https://es.m.wikipedia.org/wiki/Vultur_gryphus"); ver("pagina", "wikipedia")
    sh("input swipe 540 1700 540 700 250"); time.sleep(1.5); ver("bajando")
    sh("input swipe 540 900 540 1500 250"); time.sleep(1.5); ver("subiendo", "wikipedia")
    tocar("Menú", 2); ver("menu", "Buscar en la página")
    tocar("Buscar en la página", 2); sh("input text condor"); time.sleep(2); ver("encontrar"); atras(); atras()
    tocar("Inicio", 3); tocar("Pestañas", 2); ver("pestanas"); tocar("Incógnito", 2); ver("pestanas_incognito"); atras()
    print("escala de letra", sh("settings get system font_scale").strip())


def mas():
    instalar(False)
    abrir("https://esto-no-existe.lunaweb.invalid/hola", 6); print("error:", pagina("document.body.innerText")); foto("error")
    abrir("https://expired.badssl.com/", 7)
    for _ in range(3):  # ese sitio a veces corta la conexión
        if any("no es segura" in x for x in textos()): break
        abrir("https://expired.badssl.com/", 9)
    ver("certificado", "no es segura"); tocar("ACEPTAR", 5, obligado=False) or tocar("Aceptar", 5)
    ver("certificado_aceptado", "Conexión no segura")
    abrir("https://es.m.wikipedia.org/wiki/Vultur_gryphus"); abrir("https://es.m.wikipedia.org/wiki/Cuenca_(Ecuador)")
    tocar("Inicio", 2); ver("inicio_con_paginas", "Sigue donde ibas")
    tocar("Agregar", 2); tocar("Dirección", 2, obligado=False); sh("input text ebird.org"); time.sleep(1); ver("agregar", "ebird.org", "Listo"); tocar("Listo", 2); ver("agregado", "ebird")
    tocar("Ajustes", 2); ver("ajustes", "Bloquear anuncios"); sh("input swipe 540 1900 540 700 300"); time.sleep(1); ver("ajustes_abajo")
    atras(); tocar("Historial", 2, obligado=False); ver("historial"); atras()
    tocar("Pestaña de incógnito", 2); ver("incognito", "Incógnito")
    sh("cmd uimode night no"); time.sleep(3); ver("claro")
    abrir("https://es.m.wikipedia.org/wiki/Trochilidae"); ver("pagina_clara", "wikipedia")
    atras(2); atras(2); atras(2); ver("atras")
    sh(f"am start -a android.settings.APPLICATION_DETAILS_SETTINGS -d package:{P}"); time.sleep(4); foto("icono", (0, 0, 1, .5))


def luna():
    instalar(False)
    abrir("https://es.m.wikipedia.org/wiki/Vultur_gryphus"); boton_de_luna(); ver("luna_sin_app", "Instálala"); atras()
    print(adb("install", "-r", LUNA).strip())
    boton_de_luna(6); ver("luna_panel", "Leyendo esta página")
    tocar("Resúmemela en cortito", 3); ver("luna_escribe", "Luna E4B")
    time.sleep(12); ver("luna_responde", "1", "2")
    print("marcas en la página:", pagina("JSON.stringify([...document.querySelectorAll('mark.luna-marca')].map(m=>m.textContent.slice(0,60)))", "wikipedia"))
    print("dónde va la página:", pagina("scrollY", "wikipedia")); tocar("2", 3, obligado=False); print("dónde quedó:", pagina("scrollY", "wikipedia")); ver("luna_en_la_pagina")
    campo(); sh("input text 'y%sdonde%svive'"); time.sleep(1); ver("luna_escribiendo"); tocar("Enviar", 2); tocar("Parar", 2, obligado=False); ver("luna_parada")
    tocar("Cerrar", 2); tocar("Inicio", 2); tocar("Pregúntale a Luna", 3); ver("luna_suelta")
    sh("am force-stop com.freddzen.luna"); time.sleep(4); ver("luna_cerrada", "Luna E4B"); t = textos()
    if any("no sabe hablar" in x for x in t): fallas.append("cree que la app es vieja")
    campo(); sh("input text hola"); time.sleep(1); tocar("Enviar", 7); ver("luna_vuelve", "converso")


CUENTA = """JSON.stringify({
  googletag: !!(window.googletag && googletag.apiReady), adsbygoogle: !!(window.adsbygoogle && adsbygoogle.loaded),
  cuadros: [...document.querySelectorAll('iframe')].filter(e => e.offsetHeight > 40 && e.offsetWidth > 100).map(e => (e.id || e.src || '?').slice(0, 60)),
  cookies: ''})"""
SITIOS = {
    "anuncios": [("probador", "https://adblock.turtlecute.org/"), ("diccionario", "https://www.merriam-webster.com/dictionary/moon"), ("curso", "https://www.w3schools.com/html/html_intro.asp")],
    "anuncios2": [("universo", "https://www.eluniverso.com/"), ("comercio", "https://www.elcomercio.com/"), ("clima", "https://www.accuweather.com/")],
}


def anuncios():
    instalar(False)
    for quitar in (True, False):
        if not quitar:
            tocar("Inicio", 2); tocar("Ajustes", 2); tocar("Bloquear anuncios", 2); foto("bloqueador_apagado"); atras()
        for n, u in SITIOS[PARTE]:
            abrir(u, 18); k = "con" if quitar else "sin"
            print(f"{n} {k} bloqueador:", pagina(CUENTA, u.split('/')[2].replace('www.', '')))
            foto(f"{n}_{k}")
            if n == "probador": print("  dice:", str(pagina("document.body.innerText", "turtlecute"))[:700].replace("\n", " | "))
            sh("input swipe 540 1800 540 600 300"); time.sleep(3); foto(f"{n}_{k}_abajo")
            tocar("Menú", 2, obligado=False) or (sh("input swipe 540 900 540 1300 300"), time.sleep(1), tocar("Menú", 2))
            print("  menú:", [t for t in textos() if "bloqueado" in t or "limpia" in t or "permitidos" in t]); cierres(n)
            if n == "universo" and quitar: foto("menu_con_cuenta")
            atras()


anuncios2 = anuncios


def youtube():
    instalar(False)
    miro = """JSON.stringify({video: [...document.querySelectorAll('video')].map(v => [v.currentTime, v.duration, v.paused]), anuncio: !!document.querySelector('.ad-showing,.ad-interrupting'),
      datos: typeof ytInitialPlayerResponse === 'undefined' || !ytInitialPlayerResponse ? null : ['adPlacements', 'playerAds', 'adSlots'].map(k => k + ':' + (ytInitialPlayerResponse[k] ? 'sí' : 'no'))})"""
    for quitar in (True, False):
        if not quitar:
            tocar("Inicio", 2); tocar("Ajustes", 2); tocar("Bloquear anuncios", 2); atras()
        abrir("https://m.youtube.com/", 10)
        for n, u in [("yt_rick", "https://m.youtube.com/watch?v=dQw4w9WgXcQ")]:
            abrir(u, 12); k = "con" if quitar else "sin"
            print(n, k, pagina(miro, "youtube")); foto(f"{n}_{k}")
            sh("input tap 540 520"); time.sleep(8); print(n, k, "al tocar", pagina(miro, "youtube")); foto(f"{n}_{k}_tocado"); cierres(n)


def logos():
    """El logo del buscador elegido en la barra, y el de cada uno en Ajustes."""
    instalar(False); foto("logo_google", (0, .12, 1, .4), 900)
    tocar("Busca o escribe una web", 2); foto("logo_al_escribir", (0, 0, 1, .2), 900); atras(); atras()
    tocar("Ajustes", 2); sh("input swipe 540 1900 540 900 300"); time.sleep(9); foto("logos_en_ajustes", ancho=700)
    for b in ("DuckDuckGo", "Bing", "Startpage", "Ecosia"):
        tocar(b, 2); atras(2); foto("logo_" + b, (0, .12, 1, .4), 900); cierres(b)
        tocar("Ajustes", 2); sh("input swipe 540 1900 540 900 300"); time.sleep(1)
    tocar("Google", 2); atras(2); sh("svc wifi disable; svc data disable"); sh(f"am force-stop {P}"); time.sleep(2)
    sh(f"am start -n {P}/info.plateaukao.einkbro.activity.BrowserActivity"); time.sleep(8); ver("logo_sin_internet", "Luna Web")
    sh("svc wifi enable; svc data enable")


def apretar_imagen(busca="wikipedia"):
    """Deja apretada la primera imagen grande de la página, como con el dedo."""
    r = str(pagina("""(() => { const i = [...document.images].find(e => e.offsetWidth > 90 && e.offsetHeight > 70); if (!i) return 'sin imagen de ' + document.images.length;
      i.scrollIntoView({block: 'center'}); const b = i.getBoundingClientRect();
      return JSON.stringify([(b.left + b.width / 2) * devicePixelRatio, (b.top + b.height / 2) * devicePixelRatio, i.currentSrc]) })()""", busca))
    print("imagen:", r)
    if not r.startswith("["): fallas.append("no encontré una imagen"); return
    x, y, _ = json.loads(r); time.sleep(1.5); x, y = int(x), int(y) + ARRIBA
    sh(f"input swipe {x} {y} {x} {y} 1200"); time.sleep(4)


def lens():
    """Google Lens desde la barra y desde una imagen, y lo demás que se hace con ella."""
    dice = lambda: print("lens dice:", str(pagina("document.body.innerText.slice(0, 600)", "google")).replace("\n", " / "))
    instalar(False)
    foto("barra_pintada", (0, .12, 1, .4), 900); sh("cmd uimode night no"); time.sleep(3); foto("barra_pintada_clara", (0, .12, 1, .4), 900); sh("cmd uimode night yes"); time.sleep(3)
    abrir("https://es.m.wikipedia.org/wiki/Placa_conmemorativa"); apretar_imagen(); ver("imagen", "Buscar con Google Lens", "Guardar imagen", "Más opciones del enlace")
    tocar("Más opciones del enlace", 3); ver("imagen_enlace"); atras()
    apretar_imagen(); tocar("Guardar imagen", 2); ver("imagen_guardada"); print("galería:", sh("content query --uri content://media/external/images/media --projection _display_name:relative_path:is_pending").strip())
    apretar_imagen(); tocar("Compartir imagen", 4); ver("imagen_compartir"); atras()
    apretar_imagen(); tocar("Buscar con Google Lens", 18); ver("imagen_lens", "google.com"); dice()
    print("respuesta en:", str(pagina("location.host + location.pathname + ' ' + [...new URLSearchParams(location.search).keys()].join(',')", "google")))
    time.sleep(8); foto("imagen_lens_2"); dice()
    abrir("https://lens.google.com/uploadbyurl?url=https%3A%2F%2Fupload.wikimedia.org%2Fwikipedia%2Fcommons%2F7%2F79%2FCervantes_casa_madrid_lou1.jpg", 15); foto("imagen_lens_por_direccion"); dice()
    abrir("https://www.google.com/images/branding/googlelogo/2x/googlelogo_color_272x92dp.png"); sh("input swipe 540 1230 540 1230 1200"); time.sleep(4); ver("imagen_sola"); atras()
    arranques = lambda: print("\n".join(l[:900] for l in adb("logcat", "-d", "-s", "ActivityTaskManager:*").splitlines() if "START" in l or "lens" in l.lower()))
    tocar("Inicio", 3); adb("logcat", "-c"); tocar("Google Lens", 1); foto("lens_barra_1"); time.sleep(8); print("al tocar Lens en la barra:"); arranques(); ver("lens_barra")
    if tocar("Solo esta vez", 6, obligado=False): ver("lens_barra_2")
    abrir("https://www.google.com/"); print("cámara de la web:", pagina("[...document.querySelectorAll('a,[data-href]')].map(e => e.href || e.dataset.href || '').filter(h => /lens/i.test(h)).join(' ').slice(0, 900)", "google"))
    t = [n for n in pantalla() if "cámara o fotos" in (n.get("content-desc") or "")]; print("botón de la cámara en la web:", len(t))
    if t:
        adb("logcat", "-c"); a, b, c, d = map(int, re.findall(r"\d+", t[0].get("bounds"))); sh(f"input tap {(a + c) // 2} {(b + d) // 2}"); time.sleep(6); print("al tocar la cámara de la web:"); arranques(); ver("lens_web_camara")
        if tocar("Solo esta vez", 6, obligado=False): ver("lens_web_camara_2")


def apretar_enlace(cual, busca="", espera=2.5):
    """Deja apretado un enlace de la página, por su dirección o su número de selector."""
    r = str(pagina("""(() => { const a = [...document.querySelectorAll(%s)].find(e => e.getClientRects().length && e.innerText.trim().length > 3); if (!a) return 'sin enlace';
      a.scrollIntoView({block: 'center'}); const b = a.getClientRects()[0]; return JSON.stringify([b.left + Math.min(b.width / 2, 60), b.top + b.height / 2, a.innerText.slice(0, 60), a.closest('a').href.slice(0, 90)]) })()""" % json.dumps(cual), busca))
    print("enlace:", r)
    if not r.startswith("["): fallas.append(f"no encontré el enlace {cual}"); return False
    time.sleep(1.2); x, y = json.loads(r)[:2]; x, y = int(x * PUNTO), int(y * PUNTO) + ARRIBA
    sh(f"input swipe {x} {y} {x} {y} 1000"); time.sleep(espera); return True


def tocar_en_pagina(cual, espera=2.5):
    r = str(pagina("(() => { const a = document.querySelector(%s); a.scrollIntoView({block: 'center'}); const b = a.getClientRects()[0]; return JSON.stringify([b.left + 40, b.top + b.height / 2]) })()" % json.dumps(cual), "localhost"))
    if not r.startswith("["): fallas.append(f"no encontré {cual}"); print("!!!", r); return
    time.sleep(1); x, y = json.loads(r); sh(f"input tap {int(x * PUNTO)} {int(y * PUNTO) + ARRIBA}"); time.sleep(espera)


def espera_a(texto, seg=30):
    for _ in range(seg):
        if any(texto in t for t in textos()): return True
        time.sleep(1)
    fallas.append(f"no llegó «{texto}»"); print("!!! no llegó", texto, "en", textos()[:40]); return False


def con_sitio():
    sitio.prender(); adb("reverse", f"tcp:{sitio.PUERTO}", f"tcp:{sitio.PUERTO}")


def google():
    """De paso: qué enlace trae cada resultado de Google, y qué rótulos esconde Wikipedia."""
    import urllib.request as q
    class Quieto(q.HTTPRedirectHandler):
        def redirect_request(self, *a): return None
    instalar(False); abrir("https://www.google.com/search?q=condor+andino", 12); foto("google_antes")
    print("enlaces:", pagina("""JSON.stringify([...document.querySelectorAll('a[href*="/goto"], a[href*="wikipedia"]')].slice(0, 12).map(a => [a.innerText.trim().slice(0, 40), a.className, a.href.length, a.href.slice(0, 60), a.offsetWidth, a.offsetHeight, a.querySelectorAll('img').length]))""", "google"))
    apretar_enlace("a h3, a [role=heading]", "google", 7); ver("google_hoja")
    r = json.loads(pagina("""(() => { const a = [...document.querySelectorAll('a h3, a [role=heading]')].find(e => e.getClientRects().length && e.innerText.trim().length > 3); const b = a.getClientRects()[0]; const x = b.left + Math.min(b.width / 2, 60), y = b.top + b.height / 2; const c = []; for (let e = document.elementFromPoint(x, y); e && c.length < 9; e = e.parentElement) c.push(e.tagName + '.' + e.className + ' ' + e.offsetHeight + ' ' + (e.getAttribute('href') || '').slice(0, 40) + ' a:' + e.querySelectorAll('a[href]').length); return JSON.stringify([x, y, scrollY, visualViewport.height, innerHeight, c, a.closest('a').href]) })()""", "google"))
    print("debajo del dedo:", json.dumps(r[:-1]))
    for ua in (None, sh("getprop ro.build.version.release") and "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/140.0.0.0 Mobile Safari/537.36"):
        try: x = q.build_opener(Quieto).open(q.Request(r[-1], headers={"User-Agent": ua} if ua else {"User-Agent": "okhttp/5.0"}), timeout=10); print("pide", ua, x.status, dict(x.headers).get("Location"), x.read()[:1500])
        except q.HTTPError as e: print("pide", ua, e.code, e.headers.get("Location"), e.read()[:300])
        except Exception as e: print("pide", ua, repr(e))
    print("con fetch:", pagina("fetch(%s, {redirect: 'manual'}).then(x => x.type + ' ' + x.status + ' ' + x.url.slice(0, 80)).catch(String)" % json.dumps(r[-1]), "google"))
    abrir("https://en.m.wikipedia.org/wiki/Andean_condor", 10)
    print("rótulos:", pagina("""JSON.stringify([...document.querySelectorAll('span, h1, h2, a, label')].filter(e => /^(Download PDF|Language|Edit|Share|User menu|Fundraising banner)$/.test(e.textContent.trim()) && !e.children.length).slice(0, 8).map(e => { const c = [e.textContent.trim()]; for (let i = 0; i < 4 && e; i++, e = e.parentElement) { const s = getComputedStyle(e); c.push([e.tagName, e.className.slice(0, 60), s.position, s.clip, s.clipPath, s.overflow, s.fontSize, s.textIndent, e.offsetWidth, e.offsetHeight].join(' ')) } return c }))""", "Andean"))


def enlaces():
    """La hoja que sale al dejar apretado un enlace, y cada cosa que ofrece."""
    instalar(); con_sitio()
    abrir("https://www.google.com/search?q=condor+andino", 12)
    if apretar_enlace("a h3, a [role=heading]", "google", 5):
        ver("enlace_google", "Otra pestaña", "De fondo", "Incógnito", "Que Luna te la resuma", "Vista previa", "Copiar su dirección")
        if any("google." in t and "/goto" in t for t in textos()): fallas.append("no averiguó a dónde lleva el enlace de Google")
        atras()
    wiki = "https://es.m.wikipedia.org/wiki/Vultur_gryphus"; ave = "a[href$='/wiki/Cathartidae'], p a[href*='/wiki/']:not([href*=':'])"
    abrir(wiki); apretar_enlace(ave, "Vultur"); ver("enlace", "wikipedia.org/wiki/", "Guardar para después", "Descargar", "Seleccionar su texto", "Abrir en otra app")
    atras()
    apretar_enlace(ave, "Vultur"); tocar("Vista previa", 7); ver("enlace_vista_previa", "Abrir en otra pestaña", "Cerrar"); tocar("Cerrar", 2)
    apretar_enlace(ave, "Vultur"); tocar("Que Luna te la resuma", 4); foto("enlace_luna_lee"); time.sleep(18); ver("enlace_luna", "Punto 1"); atras(); barra()
    boton_de_luna(4); ver("enlace_luna_despues", "Leyendo esta página"); atras()
    if any("Punto 1" in t for t in textos()): fallas.append("la charla del enlace se quedó en la pestaña")
    apretar_enlace(ave, "Vultur"); tocar("Guardar para después", 2)
    if espera_a("Guardada para después", 40): foto("enlace_guardado")
    apretar_enlace(ave, "Vultur"); tocar("Compartir", 4); ver("enlace_compartir"); atras()
    apretar_enlace(ave, "Vultur"); tocar("Copiar su dirección", 2); foto("enlace_copiado")
    apretar_enlace(ave, "Vultur"); tocar("Seleccionar su texto", 2.5); ver("enlace_texto"); atras()
    apretar_enlace(ave, "Vultur"); tocar("Abrir en otra app", 3); ver("enlace_afuera"); atras()
    if P not in sh("dumpsys activity activities | grep -E 'topResumedActivity|mResumedActivity'"): atras()
    apretar_enlace(ave, "Vultur"); tocar("Incógnito", 7); ver("enlace_incognito", "wikipedia")
    abrir(sitio.CASA + "/", 5); apretar_enlace("#correo", "localhost"); ver("enlace_correo", "Copiar su dirección", "club@example.org")
    if any("Que Luna te la resuma" in t for t in textos()): fallas.append("ofrece resumir un correo")
    atras(); apretar_enlace("#guia", "localhost"); tocar("Descargar", 5); ver("enlace_descargar", "¿Descargar este archivo?", "guia-aves-del-paramo", "180 kB"); tocar("Ahora no", 1.5)
    apretar_enlace("#condor", "localhost"); tocar("Otra pestaña", 5); ver("enlace_otra_pestana", "localhost"); print("abierta:", pagina("location.href", "condor"))
    abrir(sitio.CASA + "/?otra", 5); apretar_enlace("#condor", "?otra"); tocar("De fondo", 1); ver("enlace_de_fondo", "Se abrió de fondo", "Ver"); time.sleep(6)
    sh("cmd uimode night no"); time.sleep(3); abrir(wiki); apretar_enlace(ave, "Vultur"); foto("enlace_claro")


def descargas():
    """Descargas dentro del navegador: vacías, bajando, listas, con fallos, y lo que se hace con cada archivo."""
    instalar(False); con_sitio(); casa = sitio.CASA + "/"
    tocar("Descargas", 3); ver("descargas_vacias", "Aquí van a estar tus descargas", "en uso"); tocar("Ajustes de descargas", 2); ver("descargas_ajustes", "Preguntar antes de bajar", "Solo con wifi"); atras(); atras()
    abrir(casa, 6); foto("sitio")
    tocar_en_pagina("#guia"); ver("descarga_pregunta", "¿Descargar este archivo?", "guia-aves-del-paramo", ".pdf", "180 kB", "localhost"); tocar("Descargar", .6); foto("descarga_empieza"); time.sleep(6)
    tocar_en_pagina("#video"); ver("descarga_video", "24 MB"); tocar("Descargar", 1); foto("descarga_aviso"); del_menu("Descargas", 6)
    ver("descargas_bajando", "vuelo de la mañana.mp4", "de 24 MB", "Parar", "guia-aves-del-paramo.pdf", "Hoy"); tocar("Parar", 3); t = textos()
    if any("mañana.mp4" in x for x in t): fallas.append("no paró la descarga")
    atras(); tocar_en_pagina("#falla"); tocar("Descargar", 6); del_menu("Descargas", 3); espera_a("No se pudo bajar", 40); ver("descargas_fallo", "mapa-senderos.zip")
    tocar("mapa-senderos.zip", 6); ver("descargas_otra_vez", "50 kB"); atras()
    tocar_en_pagina("#lista"); ver("descarga_de_la_pagina"); tocar("Descargar", 4, obligado=False)
    tocar_en_pagina("#canto", 4); ver("descarga_data"); tocar("Descargar", 3, obligado=False)
    apretar_imagen("localhost"); tocar("Guardar imagen", 2); foto("descarga_imagen")
    del_menu("Descargas", 4)
    ver("descargas_llenas", "Todo", "Imágenes", "Documentos", "en uso")
    print("en el celular:", sh("ls -la /sdcard/Download /sdcard/Pictures /sdcard/Pictures/* 2>/dev/null").strip())
    tocar("Documentos", 2); ver("descargas_documentos"); tocar("Todo", 1.5)
    tocar("guia-aves-del-paramo.pdf", 2, largo=True); ver("descarga_opciones", "Abrir", "Compartir", "Cambiar el nombre", "Ir a la página de donde salió", "Borrar del celular")
    tocar("Cambiar el nombre", 2); n = [n for n in pantalla() if "guia-aves" in (n.get("text") or "") and "Edit" in n.get("class", "")]; print("campo:", len(n))
    if n: a, b, c, d = map(int, re.findall(r"\d+", n[0].get("bounds"))); sh(f"input tap {(a + c) // 2} {(b + d) // 2}"); time.sleep(1); sh("input keyevent MOVE_END"); sh("input text '%s2026'"); time.sleep(1)
    ver("descarga_nombre", "Listo"); tocar("Listo", 3); ver("descarga_renombrada", "guia-aves-del-paramo 2026.pdf"); print("en el celular:", sh("ls /sdcard/Download").strip().replace("\n", " | "))
    tocar("guia-aves-del-paramo 2026.pdf", 2, largo=True); tocar("Compartir", 4); ver("descarga_compartir"); atras()
    tocar("guia-aves-del-paramo 2026.pdf", 7); ver("descarga_abrir")
    if P not in sh("dumpsys activity activities | grep -E 'topResumedActivity|mResumedActivity'"): atras()
    tocar("mapa-senderos.zip", 2, largo=True, obligado=False); tocar("Borrar del celular", 2); ver("descarga_borrar", "Se borra del celular", "Borrar"); tocar("Borrar", 3); ver("descarga_borrada")
    if "mapa-senderos" in sh("ls /sdcard/Download"): fallas.append("no borró el archivo")
    if any("mapa-senderos.zip" == x for x in textos()): fallas.append("el archivo borrado sigue en la lista")
    tocar("guia-aves-del-paramo 2026.pdf", 2, largo=True); tocar("Ir a la página de donde salió", 5); ver("descarga_su_pagina", "localhost")
    del_menu("Descargas", 3); tocar("Ajustes de descargas", 2); tocar("Preguntar antes de bajar", 1.5); ver("descargas_sin_preguntar"); atras(); atras()
    tocar_en_pagina("#guia", 3); ver("descarga_directa"); t = textos()
    if any("¿Descargar este archivo?" in x for x in t): fallas.append("pregunta aunque se le dijo que no")
    sh("input keyevent HOME"); time.sleep(1); sh("cmd statusbar expand-notifications"); time.sleep(3); ver("descarga_avisos"); sh("cmd statusbar collapse"); sh("input keyevent BACK"); time.sleep(1)
    sh(f"am start -n {P}/info.plateaukao.einkbro.activity.BrowserActivity"); time.sleep(3); tocar("Inicio", 3); ver("descargas_en_el_inicio")
    sh("cmd uimode night no"); time.sleep(3); tocar("Descargas", 3); foto("descargas_claras"); atras(); tocar("Ajustes", 3); foto("ajustes_claros")


def traducir():
    """El traductor de Google en la página y en el texto elegido, y Luna si se lo piden en su panel."""
    cuantas = """JSON.stringify({ traducidos: document.querySelectorAll('p.translated').length, dicen: [...document.querySelectorAll('p.translated')].map(p => p.textContent).filter(t => t.length > 60).slice(0, 3) })"""
    instalar(); con_sitio(); abrir("https://en.m.wikipedia.org/wiki/Andean_condor", 10); foto("ingles")
    del_menu("Traducir", 1.5); foto("traducir_aviso_wiki"); time.sleep(12); foto("traducir_pagina")
    d = str(pagina(cuantas, "Andean_condor")); print("traducción:", d)
    if " de " not in d or '"traducidos":0' in d: fallas.append("no tradujo la página")
    sh("input swipe 540 1700 540 500 300"); time.sleep(6); foto("traducir_pagina_abajo"); print("más abajo:", pagina("document.querySelectorAll('p.translated').length", "Andean_condor"))
    print("escondidos:", pagina("""JSON.stringify([...document.querySelectorAll('nav a span, nav button span, #p-associated-pages, #page-actions span')].filter(e => e.textContent.trim() && !e.children.length).slice(0, 8).map(e => { const s = getComputedStyle(e); return [e.textContent.trim().slice(0, 20), s.position, s.clip, s.clipPath, s.fontSize, e.offsetWidth] }))""", "Andean_condor"))
    pagina("document.querySelector('p').scrollIntoView()", "Andean_condor"); time.sleep(5); foto("traducir_articulo")
    abrir(sitio.CASA + "/condor", 6); del_menu("Traducir", 1); ver("traducir_aviso", "Traduciendo al español", "Cambiar"); time.sleep(6); foto("traducir_condor")
    del_menu("Traducir", 1); tocar("Cambiar", 2.5); ver("traducir_idioma", "Idioma de traducción"); tocar("Francés", 9, obligado=False) or (sh("input swipe 540 1600 540 900 300"), time.sleep(1), tocar("Francés", 9))
    d = str(pagina(cuantas, "condor")); print("en francés:", d); foto("traducir_frances")
    if " les " not in d and " des " not in d: fallas.append("no cambió de idioma")
    abrir(sitio.CASA + "/condor", 6); r = json.loads(pagina("(() => { const b = document.querySelector('#uno').getClientRects()[0]; return JSON.stringify([b.left + 110, b.top + 14]) })()", "condor"))
    x, y = int(r[0] * PUNTO), int(r[1] * PUNTO) + ARRIBA; sh(f"input swipe {x} {y} {x} {y} 1000"); time.sleep(2.5); ver("traducir_menu", "Traducir"); tocar("Seleccionar párrafo", 2, obligado=False); tocar("Traducir", 6); ver("traducir_elegido")
    if not any("cóndor" in x.lower() or "condor des andes" in x.lower() for x in textos()): fallas.append("no tradujo el texto elegido")
    atras(); atras(1); abrir(sitio.CASA + "/condor", 5); boton_de_luna(4); campo(); sh("input text 'traduceme%sesta%spagina'"); time.sleep(1); tocar("Enviar", 14); ver("traducir_luna", "una de las aves voladoras más grandes", "cada nido cuenta."); atras()
    abrir("https://es.m.wikipedia.org/wiki/Vultur_gryphus"); boton_de_luna(4); campo(); sh("input text traduce"); time.sleep(1); tocar("Enviar", 3); espera_a("Todavía falta", 240)
    campo(); sh("input text sigue"); time.sleep(1); tocar("Enviar", 8); tocar("Parar", 2, obligado=False); ver("traducir_luna_parada")


def base(quien):
    """Lo que hay guardado, contado por dentro (los emuladores dejan mirar)."""
    d = f"/data/data/{P}"; q = lambda f, c: sh(f"sqlite3 {d}/databases/{f} \"{c}\"").strip().split("\n")
    r = {"version": q("einkbro_db", "pragma user_version"), "tablas": sorted(q("einkbro_db", "select name from sqlite_master where type='table'"))}
    for t in r["tablas"]:
        if re.fullmatch(r"[a-z_]+", t) and t not in ("android_metadata", "room_master_table", "sqlite_sequence"): r[t] = q("einkbro_db", f"select count(*) from {t}")[0]
    r["ajustes"] = len(re.findall("name=", sh(f"cat {d}/shared_prefs/{P}_preferences.xml"))); r["otras bases"] = sh(f"ls {d}/databases").split()
    print("DENTRO", quien, json.dumps(r, ensure_ascii=False)); return r


def actualizar():
    """El APK nuevo encima del 0.1.24, con cosas guardadas: no se puede perder nada."""
    global APK
    nuevo, APK = APK, os.path.join(os.path.dirname(APK), "vieja.apk"); instalar(False); con_sitio()
    version = lambda: sh(f"dumpsys package {P} | grep versionName").strip(); print("antes:", version())
    casa = sitio.CASA + "/"; wiki = "https://es.m.wikipedia.org/wiki/"
    abrir(wiki + "Vultur_gryphus"); tocar("Menú", 2); tocar("Favorita", 1.5); atras()
    del_menu("Guardar para después"); time.sleep(3); del_menu("Traducir"); time.sleep(4); ver("antes_traducir"); atras()
    if "«Menú»" not in textos(): atras()
    abrir(wiki + "Trochilidae"); tocar("Menú", 2); tocar("Prendido", 2, obligado=False); atras(); abrir(casa, 5); tocar_en_pagina("#guia", 3)
    if not tocar("ACEPTAR", 6, obligado=False): tocar("Aceptar", 6, obligado=False)
    time.sleep(3); ver("antes_descarga")
    if P not in sh("dumpsys activity activities | grep -E 'topResumedActivity|mResumedActivity'"): atras(2)  # la vieja abría el archivo en otra app
    barra()
    tocar("Inicio", 3); tocar("Agregar", 2); tocar("Dirección", 2, obligado=False); sh("input text ebird.org"); time.sleep(1); tocar("Listo", 2); tocar("Ajustes", 2); sh("input swipe 540 1900 540 900 300"); time.sleep(1); tocar("DuckDuckGo", 2); atras(2)
    abrir("https://es.m.wikipedia.org/wiki/Cometa", 7); tocar("Pestañas abiertas", 3); ver("antes_pestanas"); atras()
    if P not in sh("dumpsys activity activities | grep -E 'topResumedActivity|mResumedActivity'"): sh(f"am start -n {P}/info.plateaukao.einkbro.activity.BrowserActivity"); time.sleep(5)
    pestanas = lambda: len(json.loads(__import__("html").unescape(re.search('sp_saved_album_info">(.*?)</string', sh(f"cat /data/data/{P}/shared_prefs/{P}_preferences.xml"), re.S)[1])))
    sh("input keyevent HOME"); time.sleep(4)
    print(adb("root").strip()); time.sleep(6); adb("wait-for-device"); adb("reverse", f"tcp:{sitio.PUERTO}", f"tcp:{sitio.PUERTO}"); antes = base("antes"); antes["pestañas"] = pestanas(); print("pestañas antes:", antes["pestañas"])
    print("instalar encima:", adb("install", "-r", nuevo, t=180).strip()); adb("logcat", "-b", "crash", "-c"); print("después:", version())
    print(sh(f"am start -W -n {P}/info.plateaukao.einkbro.activity.BrowserActivity").strip().replace("\n", " | ")); time.sleep(9); ver("despues_abre")
    despues = base("después"); despues["pestañas"] = pestanas(); print("pestañas después:", despues["pestañas"])
    for k, v in antes.items():
        if k in ("version", "tablas", "ajustes", "otras bases"): continue
        if k in ("chat_gpt_query", "video_transcripts", "chat_sessions"):
            if k in despues["tablas"]: fallas.append(f"sigue la tabla {k}")
        elif int(despues.get(k, 0)) < int(v): fallas.append(f"{k}: había {v} y quedan {despues.get(k)}")
    if despues["version"] != ["15"]: fallas.append(f"la base quedó en la versión {despues['version']}")
    tocar("Pestañas abiertas", 3); ver("despues_pestanas", "Cometa", "Trochilidae"); atras(); tocar("Inicio", 3)
    ver("despues_inicio", "ebird", "Luna Web"); tocar("Para después", 3, obligado=False); ver("despues_guardado", "Vultur gryphus"); tocar("Favoritos", 2, obligado=False); ver("despues_favoritos", "Vultur gryphus"); atras()
    tocar("Descargas", 3); ver("despues_descargas", "guia-aves-del-paramo.pdf"); atras()
    tocar("Ajustes", 2); sh("input swipe 540 1900 540 900 300"); time.sleep(2); ver("despues_ajustes", "DuckDuckGo"); atras()
    abrir(wiki + "Trochilidae"); tocar("Menú", 2); ver("despues_menu"); atras(); del_menu("Guardar para después"); espera_a("Guardada para después", 20); ver("despues_final")


def viejos():
    """Lo que todavía sale con la cara de EinkBro."""
    def del_menu(cual, nombre):
        tocar("Menú", 2)
        if not any(cual == t for t in textos()): sh("input swipe 540 1900 540 900 300"); time.sleep(1)
        tocar(cual, 3); ver("viejo_" + nombre)
    instalar(); wiki = "https://es.m.wikipedia.org/wiki/Vultur_gryphus"; abrir(wiki)
    sh("input swipe 300 760 300 760 1000"); time.sleep(2); ver("viejo_seleccion"); atras(); abrir(wiki, 3)
    for cual, nombre in (("Permisos de este sitio", "permisos"), ("Guardar como PDF", "pdf"), ("Guardar para después", "despues"), ("Modo lectura", "lectura")):
        del_menu(cual, nombre)
        if nombre in ("permisos", "pdf"): atras()
        if "«Menú»" not in textos(): atras()
    abrir("https://es.m.wikipedia.org/wiki/Cuenca_(Ecuador)")
    for js, nombre in (("setTimeout(() => alert('Hola'), 10)", "aviso"), ("setTimeout(() => navigator.geolocation.getCurrentPosition(() => {}), 10)", "ubicacion")):
        pagina(js, "wikipedia"); time.sleep(3); ver("viejo_" + nombre); atras()
    abrir("https://httpbin.org/basic-auth/a/b", 8); ver("viejo_clave"); atras()
    tocar("Inicio", 2, obligado=False); tocar("Ajustes", 2); sh("input swipe 540 1900 540 500 300"); time.sleep(1); tocar("Todos los ajustes", 3); ver("viejo_ajustes"); sh("input swipe 540 1900 540 700 300"); time.sleep(1); ver("viejo_ajustes_abajo")
    if any("IA generativa" in x for x in textos()): fallas.append("siguen los ajustes de las IA de fuera")


def centro(texto, cual=0):
    for _ in range(4):
        ns = [n for n in pantalla() if texto in (n.get("text"), n.get("content-desc"))]
        if len(ns) > cual: a, b, c, d = map(int, re.findall(r"\d+", ns[cual].get("bounds"))); return (a + c) // 2, (b + d) // 2
        time.sleep(1)
    fallas.append(f"no encontré «{texto}»"); print("!!! no encontré", texto, "en", textos()[:40]); return 540, 5


def dedo(xy): sh(f"input tap {xy[0]} {xy[1]}")


def escala(x):
    for k in ("window_animation_scale", "transition_animation_scale", "animator_duration_scale"): sh(f"settings put global {k} {x}")


def cuadros():
    """Los cuadros que la app dibujó desde el último reinicio, y cuánto trabajó en cada uno el hilo principal."""
    x = sh(f"dumpsys gfxinfo {P} framestats"); mejor = []
    for trozo in x.split("---PROFILEDATA---")[1::2]:
        filas = [l.strip(",").split(",") for l in trozo.strip().splitlines()]
        if len(filas) < 2: continue
        k = {n: i for i, n in enumerate(filas[0])}
        m = [(int(f[k["SyncQueued"]]) - int(f[k["HandleInputStart"]])) / 1e6 for f in filas[1:] if f[0] == "0"]
        if len(m) > len(mejor): mejor = m
    return sorted(mejor), int((re.search(r"Total frames rendered: (\d+)", x) or [0, 0])[1])


def mide(nombre, hacer, seg, lento=None):
    sh(f"dumpsys gfxinfo {P} reset"); hacer(1); time.sleep(seg)
    m, n = cuadros()
    if m: print(f"cuadros {nombre}: {n}, hilo principal: mitad {m[len(m) // 2]:.1f} ms, noventa {m[len(m) * 9 // 10]:.1f} ms, peor {m[-1]:.1f} ms; de más de 8 ms: {sum(x > 8.3 for x in m)}, de más de 16: {sum(x > 16.6 for x in m)}")
    else: print(f"cuadros {nombre}: {n}, sin detalle")


def graba(nombre, hacer, seg, lento=4):
    """Graba con las animaciones más lentas, para que el emulador alcance a dibujarlas; después el video se acelera igual."""
    escala(lento)
    r = subprocess.Popen(["adb", "shell", f"screenrecord --bit-rate 6000000 --time-limit 90 /sdcard/{nombre}.mp4"]); time.sleep(2)
    hacer(lento); time.sleep(seg * lento + 5); sh("pkill -INT screenrecord")  # la grabación va atrasada: sin ese rato pierde el final
    try: r.wait(15)
    except subprocess.TimeoutExpired: r.kill()
    time.sleep(1); d = base64.b64encode(adb("exec-out", "cat", f"/sdcard/{nombre}.mp4", bytes_=True)).decode()
    print(f"video {nombre} x{lento}: {len(d) * 3 // 4} bytes")
    for i in range(0, len(d), 12000): print(f"VID {nombre}_x{lento} {d[i:i + 12000]}")


def pantalla_chica(ancho, alto, densidad):
    """El emulador dibuja sin tarjeta de video: con menos píxeles se nota lo que tarda la app y no lo que tarda él."""
    global PUNTO
    PUNTO = densidad / 160; sh(f"wm size {ancho}x{alto}; wm density {densidad}"); time.sleep(6)


def recorrido(toma, *medidas):
    """Las diez animaciones, una tras otra."""
    instalar(); pantalla_chica(*medidas); sh("setprop debug.luna.lenta 4")
    perfil = [n for n in zipfile.ZipFile(APK).namelist() if "baseline.prof" in n]; print("perfil de arranque en el APK:", perfil)
    print("compilada:", sh(f"cmd package compile -m speed -f {P}", t=180).strip())
    for x in ("Cuenca_(Ecuador)", "Trochilidae", "Cometa"): abrir("https://es.m.wikipedia.org/wiki/" + x, 7)
    xy = centro("Inicio"); toma("1_vuelve", lambda x: dedo(xy), 1.3, 8); time.sleep(2); sh(f"am force-stop {P}"); time.sleep(2)
    toma("1_inicio", lambda x: sh(f"am start -n {P}/info.plateaukao.einkbro.activity.BrowserActivity"), 4, 8); time.sleep(3)
    xy1 = centro("Busca o escribe una web"); toma("2_buscar", lambda x: dedo(xy1), 1.3, 8); time.sleep(2)
    sh("input text 'es.m.wikipedia.org/wiki/Vultur_gryphus'"); time.sleep(3)
    toma("3_pagina", lambda x: sh("input keyevent ENTER"), 2.5); time.sleep(8)
    a, b = centro("Menú"); luna_ = (a - int(89 * PUNTO), b); toma("4_luna", lambda x: dedo(luna_), 2); time.sleep(2)
    ver("movimiento_luna", "Leyendo esta página")
    xy2 = centro("Resúmemela en cortito"); toma("5_piensa", lambda x: dedo(xy2), 2.4); time.sleep(1); foto("movimiento_piensa")
    for _ in range(40):
        if "«Otra respuesta»" in textos(): break
        time.sleep(3)
    sh("setprop debug.luna.lenta 1"); xy3 = centro("Otra respuesta"); toma("6_marca", lambda x: dedo(xy3), 12, 1); foto("movimiento_marca")
    print("marcas:", pagina("JSON.stringify([...document.querySelectorAll('mark.luna-marca')].map(m => [m.textContent.slice(0, 40), getComputedStyle(m).backgroundColor, getComputedStyle(m).color]))", "wikipedia"), "altura", pagina("scrollY", "wikipedia"))
    tocar("Cerrar", 3); xy4 = centro("Pestañas abiertas"); toma("7_pestanas", lambda x: dedo(xy4), 1.3, 8); time.sleep(2); foto("movimiento_pestanas")
    xy5 = centro("Cerrar pestaña"); toma("8_cierra", lambda x: dedo(xy5), 1.2, 8); time.sleep(2); foto("movimiento_cerrada")
    actual = centro("Vultur gryphus - Wikipedia, la enciclopedia libre") if any("Vultur gryphus - W" in t for t in textos()) else centro("Cerrar pestaña", 1)
    toma("9_crece", lambda x: dedo((actual[0], actual[1] + int(114 * PUNTO))), 1.2, 8); time.sleep(3); ver("movimiento_crece", "Luna")

    menu_ = centro("Menú"); toma("10_menu", lambda x: dedo(menu_), 1, 8); time.sleep(1); fav = centro("Favorita"); blo = centro("Prendido")
    def botones(x):
        for q in (fav, blo, blo): dedo(q); time.sleep(.8 * x)
    toma("10_botones", botones, .4); atras(); ver("movimiento_fin")


def movimiento():
    """Cuánto pesan las animaciones, y que «Quitar animaciones» de Android las apague."""
    escala(1); recorrido(mide, 540, 1200, 210)
    escala(0); print("sin animaciones"); sh("setprop debug.luna.lenta 8")
    sh(f"am force-stop {P}"); time.sleep(1); sh(f"am start -n {P}/info.plateaukao.einkbro.activity.BrowserActivity"); time.sleep(6)
    tocar("Inicio", 1); ver("quieto_inicio", "Luna Web")
    xy = centro("Busca o escribe una web"); dedo(xy); ver("quieto_buscar", "Preguntarle a Luna"); atras()
    abrir("https://es.m.wikipedia.org/wiki/Vultur_gryphus"); boton_de_luna(2); ver("quieto_luna", "Leyendo esta página"); tocar("Resúmemela en cortito", 2); foto("quieto_piensa")
    sh(f"dumpsys gfxinfo {P} reset"); time.sleep(3); n = cuadros()[1]; print("cuadros en 3 segundos mientras piensa:", n)
    if n > 40: fallas.append(f"sin animaciones y aun así dibuja {n} cuadros")
    tocar("Cerrar", 1); tocar("Pestañas abiertas", 1); ver("quieto_pestanas", "Nueva pestaña", "Trochilidae", "Vultur gryphus", "Cuenca"); escala(1)


def pelicula(): recorrido(graba, 720, 1600, 280); escala(1)


globals()[PARTE]()
cierres("el final")
print("\n=== " + PARTE + ": " + ("todo bien" if not fallas else "fallas: " + "; ".join(fallas)))
sys.exit(1 if fallas else 0)
