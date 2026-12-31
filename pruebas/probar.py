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
W, H = map(int, (re.findall(r"(\d+)x(\d+)", sh("wm size")) or [(1080, 2400)])[-1])
PUNTO = int((re.findall(r": (\d+)", sh("wm density")) or [420])[-1]) / 160  # píxeles por dp
ARRIBA = 142 if API >= 31 else 63  # donde empieza la página, debajo de la hora


def foto(nombre, caja=(0, 0, 1, 1), ancho=420):
    f = f"/tmp/{nombre}.png"
    open(f, "wb").write(adb("exec-out", "screencap", "-p", bytes_=True))
    r = subprocess.run(["java", f"{AQUI}/Achicar.java", f, f"{API}_{nombre}", str(ancho), *map(str, caja)], capture_output=True, text=True)
    print(r.stdout if r.returncode == 0 else "sin captura " + r.stderr[:300])


def cierres(donde):
    c = adb("logcat", "-b", "crash", "-d")
    # Al escribir un PDF, el WebView de Android 10 recibe un regaño del sistema (señal 35) que no cierra nada.
    if P in c and "FATAL" not in c and set(re.findall(r"signal (\d+)", c)) == {"35"}: print(f"  regaño, no cierre, en {donde}")
    elif P in c:
        fallas.append(f"se cerró en {donde}"); print(f"### CIERRE en {donde}\n" + c[:7000])
    adb("logcat", "-b", "crash", "-c")
    w = [l for l in adb("logcat", "-d", "-v", "brief", "prueba:V", "Logos:V", "Lens:V", "GoogleTranslator:V", "AndroidRuntime:E", "ActivityManager:E", "*:S").splitlines() if l and "beginning of" not in l]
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
    # Con botones abajo, como en Android 10, lo último de la lista queda detrás de ellos hasta que se desliza.
    esta = [n.get("bounds") for n in pantalla() if n.get("text") == cual]
    if API < 31: print("  en el menú:", cual, esta)
    if API < 31 or not esta or int(re.findall(r"\d+", esta[0])[3]) > H - 150: sh("input swipe 540 1900 540 900 300"); time.sleep(1.2)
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


def pagina(js, busca="", gesto=False):
    """Corre algo dentro de la página abierta (los emuladores dejan mirar los WebView)."""
    if busca: return en_pagina(js, busca, 0, 20, gesto)
    # Sin decir cuál, puede tocar una pestaña dormida, que no contesta: se prueba con la que sigue.
    for cual in range(6):
        hay = en_pagina(js, "", cual, 6)
        if not str(hay).startswith("no pude mirar") or "IndexError" in str(hay): break
    return hay


def en_pagina(js, busca, cual, plazo, gesto=False):
    pid = sh(f"pidof {P}").split()
    if not pid: return "sin proceso"
    adb("forward", "tcp:9333", f"localabstract:webview_devtools_remote_{pid[0]}")
    try:
        hojas = [h for h in json.load(urllib.request.urlopen("http://127.0.0.1:9333/json", timeout=10)) if h["type"] == "page" and busca in h["url"]]
        hojas.sort(key=lambda h: '"visible":true' not in h.get("description", "").replace(" ", "") )
        ws = websocket.create_connection(hojas[cual]["webSocketDebuggerUrl"], timeout=plazo, suppress_origin=True)
        ws.send(json.dumps({"id": 1, "method": "Runtime.evaluate", "params": {"expression": js, "returnByValue": True, "awaitPromise": True, "userGesture": gesto}}))
        while True:
            m = json.loads(ws.recv())
            if m.get("id") == 1: ws.close(); return m["result"]["result"].get("value", m["result"])
    except Exception as e: return f"no pude mirar la página: {e!r}"


def navega(url):
    """Como pagina(), pero para ir a una dirección que solo se abre desde adentro."""
    pid = sh(f"pidof {P}").split()[0]; adb("forward", "tcp:9333", f"localabstract:webview_devtools_remote_{pid}")
    try:
        h = sorted((h for h in json.load(urllib.request.urlopen("http://127.0.0.1:9333/json", timeout=10)) if h["type"] == "page"), key=lambda h: '"visible":true' not in h.get("description", "").replace(" ", ""))[0]
        ws = websocket.create_connection(h["webSocketDebuggerUrl"], timeout=10, suppress_origin=True); ws.send(json.dumps({"id": 1, "method": "Page.navigate", "params": {"url": url}})); r = ws.recv(); ws.close(); return r[:200]
    except Exception as e: return repr(e)


def instalar(con_luna=True):
    # Al cambiar de idioma Android se reinicia por dentro: esperar a que vuelva del todo.
    for i in range(40):
        if "package:" in sh("pm path android") and sh("getprop sys.boot_completed").strip() == "1" and "mCurrentFocus=Window" in sh("dumpsys window"):
            r = adb("install", "-r", "-g", APK, t=180).strip()
            if "Success" in r: break
            print(r)
        time.sleep(3)
    time.sleep(8); print("instalado", i)
    for _ in range(4 if con_luna else 0):
        r = adb("install", "-r", LUNA).strip(); print(r)
        if "Success" in r: break
        time.sleep(6)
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


def enlaces():
    """La hoja que sale al dejar apretado un enlace, y cada cosa que ofrece."""
    instalar(); con_sitio()
    abrir("https://www.google.com/search?q=condor+andino", 12)
    if apretar_enlace("a h3, a [role=heading]", "google", 6):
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
    encima = pagina("""[...document.querySelectorAll('p.translated')].filter(p => /^(Idioma|Descargar PDF|Editar|Compartir|Menú de usuario)$/.test(p.textContent.trim())).length""", "Andean_condor")
    if encima != 0: fallas.append(f"traduce rótulos escondidos: {encima}")
    pagina("document.querySelector('p').scrollIntoView()", "Andean_condor"); time.sleep(5); foto("traducir_articulo")
    abrir(sitio.CASA + "/condor", 6); del_menu("Traducir", 1); ver("traducir_aviso", "Traduciendo al español", "Cambiar"); time.sleep(6); foto("traducir_condor")
    del_menu("Traducir", 1); tocar("Cambiar", 2.5); ver("traducir_idioma", "Idioma de traducción"); tocar("Francés", 9, obligado=False) or (sh("input swipe 540 1600 540 900 300"), time.sleep(1), tocar("Francés", 9))
    d = str(pagina(cuantas, "condor")); print("en francés:", d); foto("traducir_frances")
    if " les " not in d and " des " not in d: fallas.append("no cambió de idioma")
    abrir(sitio.CASA + "/condor", 6); r = json.loads(pagina("(() => { const b = document.querySelector('#uno').getClientRects()[0]; return JSON.stringify([b.left + 110, b.top + 14]) })()", "condor"))
    x, y = int(r[0] * PUNTO), int(r[1] * PUNTO) + ARRIBA; sh(f"input swipe {x} {y} {x} {y} 1000"); time.sleep(2.5); ver("traducir_menu", "Traducir"); tocar("Todo el párrafo", 2); tocar("Traducir", 6); ver("traducir_elegido")
    if not any("cóndor" in x.lower() or "condor des andes" in x.lower() for x in textos()): fallas.append("no tradujo el texto elegido")
    atras(); atras(1); abrir(sitio.CASA + "/condor", 5); boton_de_luna(4); campo(); sh("input text 'traduceme%sesta%spagina'"); time.sleep(1); tocar("Enviar", 14); ver("traducir_luna", "una de las aves voladoras más grandes", "cada nido cuenta."); atras()
    abrir("https://es.m.wikipedia.org/wiki/Vultur_gryphus"); boton_de_luna(4); campo(); sh("input text traduce"); time.sleep(1); tocar("Enviar", 3); espera_a("Todavía falta", 240)
    campo(); sh("input text sigue"); time.sleep(1); tocar("Enviar", 8); tocar("Parar", 2, obligado=False); ver("traducir_luna_parada")


def base(quien):
    """Lo que hay guardado, contado por dentro (los emuladores dejan mirar)."""
    d = f"/data/data/{P}"; q = lambda f, c: sh(f"sqlite3 {d}/databases/{f} \"{c}\"").strip().split("\n")
    r = {"version": q("einkbro_db", "pragma user_version"), "tablas": sorted(q("einkbro_db", "select name from sqlite_master where type='table'"))}
    for t in r["tablas"]:
        if re.fullmatch(r"[A-Za-z_]+", t) and t not in ("android_metadata", "room_master_table", "sqlite_sequence"): r[t] = q("einkbro_db", f"select count(*) from {t}")[0]
    r["ajustes"] = len(re.findall("name=", sh(f"cat {d}/shared_prefs/{P}_preferences.xml"))); r["otras bases"] = sh(f"ls {d}/databases").split()
    print("DENTRO", quien, json.dumps(r, ensure_ascii=False)); return r


def actualizar():
    """El APK nuevo encima del que él ya tiene, con cosas guardadas: no se puede perder nada."""
    global APK
    nuevo, APK = APK, os.path.join(os.path.dirname(APK), "vieja.apk"); instalar(False); con_sitio()
    version = lambda: sh(f"dumpsys package {P} | grep versionName").strip(); print("antes:", version())
    casa = sitio.CASA + "/"; wiki = "https://es.m.wikipedia.org/wiki/"
    abrir(wiki + "Vultur_gryphus"); tocar("Menú", 2); tocar("Favorita", 1.5); atras()
    del_menu("Guardar para después"); time.sleep(3)
    abrir(wiki + "Trochilidae"); tocar("Menú", 2); tocar("Prendido", 2, obligado=False); atras(); abrir(casa, 5); tocar_en_pagina("#guia", 3); tocar("Descargar", 6); ver("antes_descarga"); barra()
    abrir(casa + "medir", 5); del_menu("Permisos de este sitio", 3); ver("antes_permisos")
    for que in ("Texto en negro", "Fuente negra", "Invertir color", "Negrita", "JavaScript"):
        if any(que == t for t in textos()): tocar(que, 1); break
    if not any(tocar(b, 3, obligado=False) for b in ("ACEPTAR", "Aceptar", "OK") if b in textos()): atras()
    barra()
    tocar("Inicio", 3); tocar("Agregar", 2); tocar("Dirección", 2, obligado=False); sh("input text ebird.org"); time.sleep(1); tocar("Listo", 2); tocar("Ajustes", 2); sh("input swipe 540 1900 540 900 300"); time.sleep(1); tocar("DuckDuckGo", 2); atras(2)
    abrir("https://es.m.wikipedia.org/wiki/Cometa", 7); tocar("Pestañas abiertas", 3); ver("antes_pestanas"); atras()
    pestanas = lambda: len(json.loads(__import__("html").unescape(re.search('sp_saved_album_info">(.*?)</string', sh(f"cat /data/data/{P}/shared_prefs/{P}_preferences.xml"), re.S)[1])))
    sh("input keyevent HOME"); time.sleep(4); raiz()
    if not regla():  # el menú viejo no se dejó: la misma regla, escrita como él la escribe
        sh(f"am force-stop {P}"); print(sh(f"""sqlite3 /data/data/{P}/databases/einkbro_db "insert into domain_configuration values('localhost','{{\\"domain\\":\\"localhost\\",\\"blackFontStyle\\":true}}')" """))
    ajustados = preferencias(); antes = base("antes"); antes["pestañas"] = pestanas(); print("pestañas antes:", antes["pestañas"]); print("regla antes:", regla())
    print("instalar encima:", adb("install", "-r", nuevo, t=180).strip()); adb("logcat", "-b", "crash", "-c"); print("después:", version())
    print(sh(f"am start -W -n {P}/info.plateaukao.einkbro.activity.BrowserActivity").strip().replace("\n", " | ")); time.sleep(9); ver("despues_abre")
    despues = base("después"); despues["pestañas"] = pestanas(); print("pestañas después:", despues["pestañas"])
    for k, v in antes.items():
        if k in ("version", "tablas", "ajustes", "otras bases"): continue
        if int(despues.get(k, 0)) < int(v): fallas.append(f"{k}: había {v} y quedan {despues.get(k)}")
    if int(despues["version"][0]) < int(antes["version"][0]): fallas.append(f"la base pasó de la versión {antes['version']} a {despues['version']}")
    ahora = preferencias(); print("ajustes que cambiaron:", {k: (v[:60], ahora.get(k, "")[:60]) for k, v in ajustados.items() if ahora.get(k) != v}); print("regla después:", regla())
    tocar("Pestañas abiertas", 3); ver("despues_pestanas", "Cometa", "Trochilidae"); atras(); tocar("Inicio", 3)
    ver("despues_inicio", "ebird", "Luna Web"); tocar("Para después", 3, obligado=False); ver("despues_guardado", "Vultur gryphus"); tocar("Favoritos", 2, obligado=False); ver("despues_favoritos", "Vultur gryphus"); atras()
    tocar("Descargas", 3); ver("despues_descargas", "guia-aves-del-paramo.pdf"); atras()
    tocar("Ajustes", 2); sh("input swipe 540 1900 540 900 300"); time.sleep(2); ver("despues_ajustes", "DuckDuckGo"); sh("input swipe 540 1900 540 500 300"); time.sleep(1); tocar("Todos los ajustes", 3); tocar("Buscador", 2); igual("el buscador en Todos los ajustes", debajo("Tu buscador"), "DuckDuckGo"); atras(); atras(); atras()
    abrir(casa + "medir", 5); entrar(); ver("despues_permisos", "1 cambio solo para este sitio"); atras(3)
    abrir(wiki + "Trochilidae"); tocar("Menú", 2); ver("despues_menu"); atras(); del_menu("Guardar para después"); espera_a("Guardada para después", 20); ver("despues_final")


def falla(que): fallas.append(que); print("!!!", que)


def igual(que, hay, debe):
    print(f"{que}: {str(hay)[:200]}")
    if hay != debe: falla(f"{que}: salió «{str(hay)[:160]}» y debía ser «{debe}»")


def raiz():
    """Como dueño del celular, para mirar por dentro lo que guardó la app."""
    print(adb("root").strip()); time.sleep(5); adb("wait-for-device"); adb("reverse", f"tcp:{sitio.PUERTO}", f"tcp:{sitio.PUERTO}")


def guardado(clave):
    """Un ajuste, como quedó escrito en el celular."""
    x = sh(f"cat /data/data/{P}/shared_prefs/{P}_preferences.xml")
    m = re.search(rf'name="{clave}"(?: value="([^"]*)"|>([^<]*)<)', x); return (m[1] or m[2]) if m else None


def elegir(palabra, donde="p", busca="/texto"):
    """Deja apretada una palabra de la página, y sale el menú del texto."""
    r = str(pagina("""(() => { for (const p of document.querySelectorAll(%s)) { const w = document.createTreeWalker(p, NodeFilter.SHOW_TEXT); while (w.nextNode()) { const i = w.currentNode.data.indexOf(%s); if (i < 0) continue;
      p.scrollIntoView({block: 'center'}); const r = document.createRange(); r.setStart(w.currentNode, i); r.setEnd(w.currentNode, i + %d); const b = r.getBoundingClientRect(); return JSON.stringify([b.left + b.width / 2, b.top + b.height / 2]) } } return 'no está' })()""" % (json.dumps(donde), json.dumps(palabra), len(palabra)), busca))
    if not r.startswith("["): return falla(f"no encontré la palabra {palabra}: {r}")
    time.sleep(.8); x, y = json.loads(r); x, y = int(x * PUNTO), int(y * PUNTO) + ARRIBA; sh(f"input swipe {x} {y} {x} {y} 1000"); time.sleep(2)


def color(x, y):
    """El color de un punto de la pantalla."""
    d = adb("exec-out", "screencap", bytes_=True); w = int.from_bytes(d[:4], "little"); h = int.from_bytes(d[4:8], "little"); i = len(d) - w * h * 4 + (y * w + x) * 4; return tuple(d[i:i + 3])


elegido = lambda busca="/texto": str(pagina("getSelection().toString()", busca))
encima = lambda: sh("dumpsys activity activities | grep -E 'topResumedActivity|mResumedActivity|ResumedActivity:'")


def volver_a_luna():
    for _ in range(3):
        if P in encima(): return
        atras()
    sh(f"am start -n {P}/info.plateaukao.einkbro.activity.BrowserActivity"); time.sleep(3)


def pegado():
    """Lo que hay en el portapapeles, pegándolo en el buscador."""
    time.sleep(7); tocar("Inicio", 2); tocar("Busca o escribe una web", 2); sh("input keyevent 279")  # el aviso de Android tapa la barra un rato; time.sleep(1.5)
    t = [n.get("text") for n in pantalla() if "Edit" in n.get("class", "")]; atras(); atras(); return t[0] if t else ""


def texto():
    """El menú que sale al elegir un texto, y cada cosa que ofrece."""
    instalar(False); con_sitio(); casa = sitio.CASA; raiz()
    todo = "El cóndor andino planea sobre el páramo.[1] Casi nunca aletea. Vive en las alturas, lejos de todo."
    abrir(casa + "/texto", 5); elegir("planea"); igual("elegido", elegido(), "planea")
    ver("texto_menu", "Copiar", "Traducir", "Buscar", "Escuchar", "Resaltar", "Amarillo", "Subrayar", "Toda la oración", "Todo el párrafo")
    tocar("Toda la oración", 2); igual("oración", elegido(), "El cóndor andino planea sobre el páramo.[1]"); foto("texto_oracion")
    tocar("Todo el párrafo", 2); igual("párrafo", elegido(), todo); foto("texto_parrafo")
    tocar("Copiar", 1.5); foto("texto_copiado")
    if any("Todo el párrafo" == t for t in textos()): falla("al copiar no se fue el menú")
    igual("copiado", pegado(), todo)
    abrir(casa + "/texto?b", 4); elegir("aletea", busca="?b"); tocar("Toda la oración", 2); igual("oración del medio", elegido("?b"), "Casi nunca aletea.")
    atras(); igual("«Atrás» suelta el texto", (elegido("?b"), "texto?b" in str(pagina("location.href", "?b"))), ("", True))
    elegir("despacio", busca="?b"); tocar("Todo el párrafo", 2); igual("párrafo después de un salto", elegido("?b"), "Después baja despacio hasta la quebrada."); atras()
    for palabra, color, clase in (("subrayado", "Subrayar", "underline"), ("amarillo", "Amarillo", "yellow"), ("verdoso", "Verde", "green"), ("celeste", "Azul", "blue"), ("rosado", "Rosado", "pink")):
        elegir(palabra, "#cuatro", "?b"); tocar(color, 1.5); igual(f"resaltado {color}", pagina(f"[...document.querySelectorAll('.highlight_{clase}')].map(e => e.textContent).join()", "?b"), palabra)
    foto("texto_resaltado"); igual("resaltados guardados", base("con resaltados")["highlights"], "5"); igual("color que queda puesto", guardado("K_HIGHLIGHT_STYLE") or guardado("k_highlight_style") or "4", "4")
    elegir("planea", busca="?b"); tocar("Buscar", 9); ver("texto_buscar", "google.com"); print("buscó:", pagina("location.href", "google")[:120] if "http" in str(pagina("location.href", "google")) else "")
    abrir(casa + "/condor?t", 5); elegir("largest", busca="?t"); tocar("Todo el párrafo", 1.5); tocar("Traducir", 6); ver("texto_traducir")
    if any("No se pudo traducir" in x for x in textos()): print("otra vez"); atras(); elegir("largest", busca="?t"); tocar("Traducir", 8); ver("texto_traducir_otra_vez")
    if not any("cóndor" in x.lower() for x in textos()): falla("no tradujo el párrafo elegido")
    atras(); atras(1) if "«Menú»" not in textos() else None
    abrir(casa + "/texto?c", 5); elegir("Cada", busca="?c"); tocar("Escuchar", 3); ver("texto_escuchar")
    if any("Leyendo en voz alta" in t for t in textos()): tocar("Parar", 1.5); igual("dejó de leer", any("Leyendo en voz alta" in t for t in textos()), False)
    else: print("sin voz en este emulador:", adb("logcat", "-d", "-s", "TextToSpeech:*", "TtsManager:*").strip()[-600:])
    elegir("Cada", busca="?c")
    if "«Con otra app»" in textos():
        tocar("Con otra app", 1.5); ver("texto_otras_apps", "Con otra app"); otras = [t for t in textos()]; k = otras.index("Con otra app") if "Con otra app" in otras else 0
        if k + 1 < len(otras): print("con:", otras[k + 1]); tocar(otras[k + 1], 5); foto("texto_otra_app"); print("se abrió:", encima().strip()[:160]); volver_a_luna()
    else: print("no hay otras apps que reciban texto")
    abrir(casa + "/texto?d", 4); sh("input swipe 540 1800 540 700 300"); time.sleep(1); elegir("Aquí", "#fin", "?d"); foto("texto_al_final")
    sh("cmd uimode night no"); time.sleep(3); abrir(casa + "/texto?e", 4); elegir("planea", busca="?e"); foto("texto_claro")


def al_lado(titulo, *cuales):
    """Lo que está a la altura de ese título: un interruptor, un más, un menos."""
    ns = pantalla(); m = [n for n in ns if n.get("text") == titulo]
    if not m: return None
    _, b, _, d = map(int, re.findall(r"\d+", m[0].get("bounds"))); y = (b + d) // 2
    for n in ns:
        if n.get("content-desc") in cuales:
            a, b, c, d = map(int, re.findall(r"\d+", n.get("bounds")))
            if b - 45 <= y <= d + 45: return n.get("content-desc"), (a + c) // 2, (b + d) // 2


def fila(titulo): return (al_lado(titulo, "Prendido", "Apagado") or [None])[0]


def debajo(titulo):
    """El detalle de esa fila."""
    t = textos(); return t[t.index(titulo) + 1] if titulo in t[:-1] else None


def buscar_fila(titulo, vueltas=9):
    """Baja por la lista hasta que esa fila quede a la vista."""
    for i in range(2 * vueltas):
        # A veces Android 10 no deja leer la pantalla a la primera y se baja de más: se vuelve arriba y se busca otra vez.
        if i == vueltas: print("  otra vez desde arriba:", titulo); subir()
        ns = pantalla()
        if not ns: time.sleep(1); continue
        m = [n for n in ns if n.get("text") == titulo]
        if m:
            if API < 31: print("  fila:", titulo, [n.get("bounds") for n in m])
            _, b, _, d = map(int, re.findall(r"\d+", m[0].get("bounds")))
            # Con «Solo aquí» debajo, Android 10 dice que el título mide 13: le resta lo que ocupa ese botón.
            if d - b > (8 if API < 31 else 20) and d < (2300 if API >= 31 else 2210) and b > 330: return True
        sh("input swipe 540 1650 540 1050 350"); time.sleep(.9)
    # Android 10 a veces dice mal dónde está algo que sí se ve; si está, se sigue, y se comprueba por lo que hace al tocarlo.
    esta = [n.get("bounds") for n in pantalla() if n.get("text") == titulo]
    if esta and API < 31: print("  está, pero dice:", titulo, esta); return True
    falla(f"no encontré la fila «{titulo}»"); print("  están:", textos()[:60]); return False


def subir(n=4):
    for _ in range(n): sh("input swipe 540 700 540 2200 150"); time.sleep(.4)
    time.sleep(.6)


def regla(camino=""): return sh(f"sqlite3 /data/data/{P}/databases/einkbro_db \"select configuration from domain_configuration where domain='localhost{camino}'\"").strip()


def entrar():
    barra(); del_menu("Permisos de este sitio", 3)
    if "Todo el sitio" in textos(): return
    print("  no entró, otra vez:", textos()[:30]); foto("no_entro"); atras(); barra(); del_menu("Permisos de este sitio", 4)


def permisos():
    """Los permisos de un sitio: cada interruptor hace lo suyo, se guarda al tocarlo y se puede devolver a lo general."""
    instalar(False); con_sitio(); raiz(); casa = sitio.CASA; url = casa + "/medir"
    def cambia(que, js, debe, busca="/medir"):
        """Toca la fila, vuelve a la página, mira y lo deja como estaba."""
        entrar(); buscar_fila(que); antes = fila(que); tocar(que, 1.2); igual(f"{que}: se movió", fila(que) != antes, True)
        atras(6); hay = pagina(js, busca) if isinstance(js, str) else js(); igual(que, hay, debe); foto("permiso_" + re.sub(r"\W", "_", que.lower()))
        entrar(); buscar_fila(que); tocar(f"Volver {que} a lo general", 1.2); igual(f"{que}: vuelve a lo general", fila(que), antes); atras(5)
    abrir(url, 6); entrar()
    ver("permisos", "Permisos de este sitio", "localhost", "Igual que los demás sitios", "Todo el sitio", "Esta página", "Bloquear anuncios", "Cookies", "JavaScript", "Imágenes")
    sh("input swipe 540 1900 540 800 400"); time.sleep(1); ver("permisos_2", "Versión de computadora", "Letra en negrita"); sh("input swipe 540 1900 540 800 400"); time.sleep(1); ver("permisos_3", "CSS propio", "JavaScript propio", "Volver todo a lo general"); atras(3)
    print("sin tocar nada:", regla("") or "sin regla", regla("/medir") or "sin regla")
    cambia("JavaScript", "document.getElementById('guion').textContent", "sin guiones")
    cambia("Imágenes", "document.images[0].naturalWidth < 2", True)
    pagina("document.cookie='prueba=;max-age=0'", "/medir"); cambia("Cookies", "document.cookie", "")
    cambia("Letra en negrita", "parseInt(getComputedStyle(document.getElementById('uno')).fontWeight) >= 500", True)
    cambia("Letra negra", "getComputedStyle(document.getElementById('uno')).color", "rgb(0, 0, 0)")
    cambia("Fondo blanco", "getComputedStyle(document.body).backgroundColor", "rgb(255, 255, 255)")
    cambia("Invertir colores", lambda: sum(color(60, 1700)) < 200, True)
    cambia("Página oscura", lambda: sum(color(60, 1700)) < 200, True)
    cambia("Versión de computadora", "/Mobile/.test(navigator.userAgent)", False)
    entrar(); tocar("Bloquear anuncios", 1.2); atras(5); tocar("Menú", 2); ver("permiso_anuncios", "Anuncios permitidos aquí"); atras(); entrar(); tocar("Volver Bloquear anuncios a lo general", 1.2); atras(4)


def permisos2():
    """Las letras, el código propio, los alcances y la lista de sitios con permisos."""
    instalar(False); con_sitio(); raiz(); casa = sitio.CASA; url = casa + "/medir"; abrir(url, 6)
    alto = "document.getElementById('uno').offsetHeight"; antes = pagina(alto, "/medir")
    entrar(); buscar_fila("Tamaño de letra"); _, x, y = al_lado("Tamaño de letra", "Más") or falla("no hay más") or (0, 5, 5)
    for _ in range(5): sh(f"input tap {x} {y}"); time.sleep(.5)
    ver("permiso_letra", "150 %", "Solo aquí", "1 cambio solo para este sitio"); buscar_fila("Tipo de letra"); tocar("Tipo de letra", 1.5); ver("permiso_tipo", "Predeterminado"); tocar("Serif", 1.5); buscar_fila("Letra en negrita"); tocar("Letra en negrita", 1.2)
    ver("permiso_grosor", "Su grosor"); buscar_fila("Su grosor"); _, x, y = al_lado("Su grosor", "Más") or (0, 5, 5); sh(f"input tap {x} {y}"); time.sleep(1); print("regla:", regla("")); atras(6); foto("permiso_letra_en_la_pagina")
    if not pagina(alto, "/medir") > antes: falla("la letra no creció")
    igual("tipo de letra", "serif" in str(pagina("getComputedStyle(document.getElementById('uno')).fontFamily", "/medir")), True)
    entrar(); buscar_fila("Reserva al pasar de página"); tocar("Reserva al pasar de página", 2); ver("permiso_reserva", "Altura", "Listo"); tocar("Altura", 1); sh("input keyevent MOVE_END; input keyevent DEL DEL DEL DEL"); sh("input text 200"); time.sleep(1); tocar("Listo", 1.5); igual("reserva", '"pageReservedOffset":"200"' in regla(""), True)
    buscar_fila("CSS propio"); tocar("CSS propio", 2); ver("permiso_css", "Guardar"); sh("input tap 540 700"); time.sleep(1); sh("input text 'h1{letter-spacing:9px}'"); time.sleep(1); foto("permiso_css_escrito"); tocar("Guardar", 1.5)
    buscar_fila("JavaScript propio"); tocar("JavaScript propio", 2); sh("input tap 540 700"); time.sleep(1); sh("input text 'document.title=7*6'"); time.sleep(1); tocar("Guardar", 1.5); ver("permiso_codigo"); print("regla:", regla("")); atras(7)
    igual("CSS propio", pagina("getComputedStyle(document.querySelector('h1')).letterSpacing", "/medir"), "9px"); igual("JavaScript propio", pagina("document.title", "/medir"), "42")
    entrar(); buscar_fila("CSS propio"); _, x, y = al_lado("CSS propio", "Prendido") or (0, 5, 5); sh(f"input tap {x} {y}"); time.sleep(1); igual("CSS apagado", '"customCssEnabled":false' in regla(""), True); atras(6); igual("CSS apagado en la página", pagina("getComputedStyle(document.querySelector('h1')).letterSpacing", "/medir"), "normal")
    entrar(); buscar_fila("Volver todo a lo general"); tocar("Volver todo a lo general", 1.5); ver("permiso_todo", "¿Lo dejo como los demás?"); tocar("Sí, todo", 1.5); igual("sin regla", regla(""), ""); subir(); ver("permiso_limpio", "Igual que los demás sitios")
    tocar("Esta página", 1.5); buscar_fila("Letra negra"); tocar("Letra negra", 1.2); subir(); ver("permiso_de_pagina", "1 cambio solo para esta página"); igual("regla del sitio", regla(""), ""); print("regla de la página:", regla("/medir")); atras(5)
    igual("en esta página", pagina("getComputedStyle(document.getElementById('uno')).color", "/medir"), "rgb(0, 0, 0)"); abrir(casa + "/texto", 5); igual("en otra página", pagina("getComputedStyle(document.getElementById('uno')).color", "/texto") != "rgb(0, 0, 0)", True)
    abrir(casa + "/condor", 5); entrar(); buscar_fila("Traducir solo"); tocar("Traducir solo", 1.2); atras(9); n = pagina("document.querySelectorAll('p.translated').length", "condor"); print("traducidos solos:", n); foto("permiso_traducir")
    if not n: falla("«Traducir solo» no tradujo")
    abrir("https://es.m.wikipedia.org/wiki/Vultur_gryphus", 8); entrar(); ver("permisos_wikipedia", "wikipedia.org", "/wiki", "Esta página"); buscar_fila("Versión de computadora"); tocar("Versión de computadora", 1.2); ver("permiso_ancho", "Su ancho", "Auto"); buscar_fila("Su ancho"); _, x, y = al_lado("Su ancho", "Más") or (0, 5, 5); sh(f"input tap {x} {y}"); time.sleep(1); ver("permiso_ancho_puesto", "1280"); atras(9); foto("permiso_computadora"); igual("ancho de computadora", pagina("document.documentElement.clientWidth", "wikipedia"), 1280)
    sh("cmd uimode night no"); time.sleep(3); abrir(url, 5); entrar(); foto("permisos_claro"); atras(3)
    tocar("Inicio", 2); tocar("Ajustes", 2); buscar_fila("Todos los ajustes"); tocar("Todos los ajustes", 3); tocar("Sitios", 2); tocar("Sitios con permisos propios", 3); ver("permisos_lista", "wikipedia.org"); tocar("es.wikipedia.org", 3); ver("permisos_desde_la_lista", "Permisos de este sitio", "cambio"); atras(); ver("permisos_lista_otra_vez", "wikipedia.org")


def todos(parte=None):
    """Abre «Todos los ajustes», y una de sus partes."""
    if "«Inicio»" not in textos(): barra()
    tocar("Inicio", 2.5); tocar("Ajustes", 2.5); sh("input swipe 540 1900 540 500 300"); time.sleep(1); tocar("Todos los ajustes", 3)
    if parte: tocar(parte, 2.5)


def preferencias():
    x = sh(f"cat /data/data/{P}/shared_prefs/{P}_preferences.xml")
    return {m[1]: m[2] if m[2] is not None else m[3] for m in re.finditer(r'name="([^"]*)"(?: value="([^"]*)"|>([^<]*)<)', x)}


def ajustes():
    """Todos los ajustes: cada parte abre, cada interruptor se guarda, cada lista cambia, y el buscador encuentra."""
    instalar(False); con_sitio(); raiz()
    partes = ["Apariencia", "Comportamiento", "Gestos", "Buscador", "Sitios", "Borrar datos", "Copia de seguridad", "Varios", "Sobre Luna Web"]
    todos(); ver("todos", "Buscar un ajuste", *partes); cuantos = 0
    for parte in partes:
        if not tocar(parte, 2): continue
        foto("parte_" + parte.split()[0].lower()); hechos, antes = set(), None
        for vuelta in range(12):
            ns = pantalla(); titulos = [n for n in ns if n.get("text")]
            for n in ns:
                if n.get("content-desc") not in ("Prendido", "Apagado"): continue
                a, b, c, d = map(int, re.findall(r"\d+", n.get("bounds"))); x, y = (a + c) // 2, (b + d) // 2
                suyo = [t.get("text") for t in titulos for q in [list(map(int, re.findall(r"\d+", t.get("bounds"))))] if q[0] < 700 and q[1] < d + 40 and q[3] > b - 40]
                if not suyo or suyo[0] in hechos or not 330 < y < 2220: continue
                hechos.add(suyo[0]); uno = preferencias(); sh(f"input tap {x} {y}"); time.sleep(.6); dos = preferencias(); sh(f"input tap {x} {y}"); time.sleep(.6); tres = preferencias()
                k = [q for q in dos if dos[q] != uno.get(q)]; print(f"  {parte} · {suyo[0]}: {k} {[(uno.get(q), dos[q], tres.get(q)) for q in k]}"); cuantos += 1
                if len(k) != 1: falla(f"{suyo[0]}: al tocarlo cambió {k}")
                elif tres.get(k[0]) == dos[k[0]]: falla(f"{suyo[0]}: no se apaga otra vez")
            ahora = [t.get("text") for t in titulos]
            if ahora == antes: break
            antes = ahora; sh("input swipe 540 1700 540 900 400"); time.sleep(.9); foto(f"parte_{parte.split()[0].lower()}_{vuelta + 2}") if vuelta < 5 else None
        cierres(parte); atras(2)
        if "«Buscar un ajuste»" not in textos(): falla(f"de {parte} no volvió a la lista")
    print("interruptores probados:", cuantos)
    for que, debe in (("cookies", "Las cookies"), ("bateria", "Esconder la hora y la batería"), ("zoom", "Poder acercar siempre"), ("user agent", "Ese nombre"), ("vi", "Atajos de teclado Vi"), ("xyzzy", "No hay ningún ajuste")):
        tocar("Buscar un ajuste", 1.5); sh(f"input text '{que.replace(' ', '%s')}'"); time.sleep(1.5); ver("busca_" + que.replace(" ", "_"), debe); tocar("Dejar de buscar", 1)
    sh("input keyevent 111"); time.sleep(1); tocar("Buscar un ajuste", 1); sh("input text oscuro"); time.sleep(1.5); sh("input keyevent 111"); time.sleep(1); tocar("Modo oscuro", 2); ver("lista_oscuro", "Igual que Android", "Siempre", "Nunca"); tocar("Nunca", 2); ver("oscuro_nunca"); tocar("Modo oscuro", 2); tocar("Igual que Android", 2); atras(1.5)
    if "Apariencia" not in textos(): atras(1.5)


def dos_dedos(y0, y1):
    """Dos dedos a la vez, escritos en el táctil del emulador."""
    x = sh("getevent -pl"); que = None
    # Hay un táctil por cada pantalla que podría tener; el de esta es el que termina en 1.
    for trozo in sorted(x.split("add device ")[1:], key=lambda t: not re.search(r'name: +"[^"]*touch_1"', t)):
        m = re.search(r"ABS_MT_POSITION_Y.*?max (\d+)", trozo)
        if m and "ABS_MT_TRACKING_ID" in trozo: que, tope = re.search(r"/dev/input/event\d+", trozo)[0], int(m[1]); break
    if not que: return falla("no encontré el táctil del emulador")
    o = []; e = lambda *a: o.append(f"sendevent {que} {a[0]} {a[1]} {a[2]}")
    print("táctiles:", re.findall(r'name: +"([^"]*touch[^"]*)"', x)[:14])
    px, py = lambda v: v * tope // W, lambda v: v * tope // H
    for paso in range(13):
        y = y0 + (y1 - y0) * paso // 12
        for dedo_, xx in enumerate((380, 700)):
            e(3, 47, dedo_)
            if not paso: e(3, 57, 900 + dedo_); e(3, 58, 1024)
            e(3, 53, px(xx)); e(3, 54, py(y))
        e(0, 0, 0)
    for dedo_ in (0, 1): e(3, 47, dedo_); e(3, 57, 4294967295)
    e(0, 0, 0); print("dos dedos:", que, tope, sh("; ".join(o)).strip()[:200])


def ajustes2():
    """Las listas, los valores, los gestos y lo que hacen de verdad."""
    instalar(False); con_sitio(); raiz(); casa = sitio.CASA
    def lista(titulo, opcion):
        buscar_fila(titulo); tocar(titulo, 1.8); foto("lista_" + re.sub(r"\W", "_", titulo.lower()))
        if not any(t == opcion for t in textos()): sh("input swipe 540 1900 540 900 300"); time.sleep(1)
        tocar(opcion, 1.5); igual(titulo, debajo(titulo), opcion)
    def valor(titulo, nombre, texto):
        buscar_fila(titulo); tocar(titulo, 1.8); foto("valor_" + re.sub(r"\W", "_", titulo.lower())); tocar(nombre, 1, obligado=False); sh("input keyevent MOVE_END; input keyevent --longpress " + "DEL " * 60); sh(f"input text '{texto}'"); time.sleep(1); tocar("Listo", 1.5); igual(titulo, debajo(titulo), texto.replace("%s", " "))
    def apaga(titulo): buscar_fila(titulo); tocar(titulo, 1)
    todos("Apariencia"); lista("Al abrir una pestaña", "Ir a tu página"); apaga("Dibujos en el menú del texto"); buscar_fila("Imágenes para tinta electrónica"); tocar("Imágenes para tinta electrónica", 2); ver("tinta", "Cuánto se retocan", "Con puntitos", "Rápido")
    for _ in range(3): tocar("Más", .8)
    tocar("Rápido", 1); ver("tinta_puesta"); atras(1.5); print("tinta:", debajo("Imágenes para tinta electrónica")); buscar_fila("Imágenes para tinta electrónica"); tocar("Imágenes para tinta electrónica", 2)
    for _ in range(3): tocar("Menos", .8)
    atras(1.5); igual("tinta", debajo("Imágenes para tinta electrónica"), "Apagado"); tocar("Modo lectura", 2); ver("modo_lectura_viejo"); atras(1.5); atras(1.5)
    tocar("Varios", 2); valor("Dirección de tu página", "Dirección", casa + "/condor"); lista("Color para resaltar", "Verde"); lista("Cómo se ve la traducción", "En gris"); lista("Segundo subtítulo de YouTube", "Francés"); valor("Ese nombre", "Agente de usuario", "LunaDePrueba/1"); apaga("Usar otro nombre de navegador"); atras(1.5)
    tocar("Gestos", 2); buscar_fila("Hacia arriba"); tocar("Hacia arriba", 2); ver("gesto"); suyas = [t for t in textos() if t[0] != "«"]; print("acciones a la vista:", len(suyas)); tocar(suyas[4], 1.5); igual("gesto", debajo("Hacia arriba"), suyas[4]); tocar("Hacia arriba", 2); tocar("Nada", 1.5); igual("gesto en nada", debajo("Hacia arriba"), "Nada"); subir(); tocar("Zonas de toque", 1); buscar_fila("Pasar página con el volumen"); print("volumen:", fila("Pasar página con el volumen")); atras(1.5)
    if fila("Pasar página con el volumen"): falla("no salió de Gestos")
    tocar("Sitios", 2); lista("Guardar el historial", "Nunca"); buscar_fila("JavaScript", 9); apaga("Sitios que sí pueden usarlo"); ver("sitios_con_js"); atras(2); atras(2); atras(2); atras(2)
    n = lambda: sh(f"sqlite3 /data/data/{P}/databases/einkbro_db 'select count(*) from HISTORY' 2>/dev/null").strip() or base("historial").get("history")
    h = base("antes"); tocar("Pestañas abiertas", 2, obligado=False) or tocar("Pestañas", 2); tocar("Nueva pestaña", 6); ver("pestana_nueva_en_tu_pagina"); igual("pestaña nueva en tu página", pagina("location.pathname", "/condor"), "/condor"); igual("otro nombre", pagina("navigator.userAgent", "/condor"), "LunaDePrueba/1")
    abrir(casa + "/texto", 5); d = base("después"); igual("sin historial", {k: v for k, v in d.items() if "hist" in k.lower()}, {k: v for k, v in h.items() if "hist" in k.lower()})
    elegir("planea"); foto("menu_del_texto_sin_dibujos"); tocar("Verde", 1.5, obligado=False)
    print("antes de tocar la zona:", pagina("scrollY", "/texto")); foto("zonas"); sh("input tap 900 1900"); time.sleep(1.5); y1 = pagina("scrollY", "/texto"); print("después:", y1); foto("zonas_bajo")
    if not isinstance(y1, (int, float)) or y1 <= 0: falla("la zona de toque no bajó la página")
    sh("input tap 180 1900"); time.sleep(1.5); print("la de subir:", pagina("scrollY", "/texto")); sh("input keyevent VOLUME_DOWN"); time.sleep(1.5); y2 = pagina("scrollY", "/texto"); print("volumen abajo:", y2)
    barra(); todos("Gestos"); tocar("Zonas de toque", 1); apaga("Pasar página con el volumen"); apaga("Usar dos dedos"); buscar_fila("Hacia arriba"); tocar("Hacia arriba", 2); tocar("Desplazarse hasta abajo", 1.5); atras(1.5); atras(1.5); atras(1.5)
    abrir(casa + "/texto?v", 5); sh("input keyevent VOLUME_DOWN"); time.sleep(1.5); y3 = pagina("scrollY", "?v"); print("volumen abajo, prendido:", y3)
    if not isinstance(y3, (int, float)) or y3 <= 0: falla("el volumen no pasó la página")
    pagina("scrollTo(0, 0)", "?v"); dos_dedos(1700, 900); time.sleep(2); y4 = pagina("scrollY", "?v"); print("con dos dedos hacia arriba, hasta el final:", y4, pagina("document.documentElement.scrollHeight - innerHeight", "?v")); foto("dos_dedos")
    if not isinstance(y4, (int, float)) or y4 < 300: falla("los dos dedos no hicieron nada")
    barra(); todos("Gestos"); apaga("Usar dos dedos"); subir(2); apaga("Pasar página con el volumen"); atras(1.5); tocar("Varios", 2); apaga("Usar otro nombre de navegador"); atras(1.5); tocar("Apariencia", 2); apaga("El menú de Android al elegir texto"); atras(1.5); atras(1.5); atras(1.5)
    abrir(casa + "/texto?a", 5); elegir("planea", busca="?a"); foto("menu_de_android"); print("menú de Android:", [t for t in textos()][:20]); atras(1)
    todos("Apariencia"); apaga("El menú de Android al elegir texto"); buscar_fila("Al abrir una pestaña", 9); lista("Al abrir una pestaña", "Ver tus favoritos"); subir(2); lista("Idioma", "Inglés") if tocar("Idioma", 0, obligado=False) and not atras(1) else None
    time.sleep(3); ver("en_ingles"); atras(1.5); tocar("Sitios", 2); buscar_fila("Listas del bloqueador"); tocar("Listas del bloqueador", 3); ver("eink_en_ingles"); atras(1.5); atras(1.5); tocar("Apariencia", 2); subir(2); lista("Idioma", "El de tu celular"); time.sleep(3); ver("de_vuelta")
    atras(1.5); atras(1.5); atras(1.5); tocar("Pestañas abiertas", 2, obligado=False) or tocar("Pestañas", 2); tocar("Nueva pestaña", 4); ver("pestana_nueva_en_favoritos", "Favoritos"); atras(1.5)
    abrir(casa + "/condor?z", 5); tocar("Menú", 2); tocar("Compartir", 2, largo=True); foto("compartir_largo"); igual("Compartir largo", pegado(), casa + "/condor?z")
    abrir(casa + "/condor", 5); tocar("Menú", 2); tocar("Favorita", 1.5); atras(1); tocar("Inicio", 2); tocar("Busca o escribe una web", 2); sh("input text Andean"); time.sleep(2.5); ver("favoritos_al_escribir", "The Andean condor"); atras(1); atras(1)
    if API >= 31:
        abrir(casa + "/?r", 5); q = json.loads(pagina("(() => { const e = document.querySelector('#condor'); e.scrollIntoView({block:'center'}); const b = e.getBoundingClientRect(); return JSON.stringify([b.left + 60, b.top + b.height / 2]) })()", "?r")); time.sleep(1); x, y = int(q[0] * PUNTO), int(q[1] * PUNTO) + ARRIBA
        sh(f"input motionevent DOWN {x} {y}"); time.sleep(2.2); foto("arrastre_menu"); a, b = centro("Copiar su dirección")
        for i in range(1, 9): sh(f"input motionevent MOVE {x + (a - x) * i // 8} {y + (b - y) * i // 8}")
        time.sleep(.4); foto("arrastre_encima"); sh(f"input motionevent UP {a} {b}"); time.sleep(1.2); foto("arrastre_suelto"); igual("arrastrar un enlace", pegado(), casa + "/condor")
    cierres("ajustes2")


def en_android(*nombres, espera=4):
    """Un botón del guardador de archivos de Android, que cambia de nombre según la versión."""
    for _ in range(4):
        t = textos()
        for n in nombres:
            if n in t: return tocar(n, espera)
        time.sleep(1.5)
    falla(f"no salió ninguno de {nombres}"); print(textos()[:40])


def copia():
    """Exportar, borrar todo de verdad, e importar lo guardado."""
    instalar(False); con_sitio(); raiz(); casa = sitio.CASA
    abrir(casa + "/condor", 5); tocar("Menú", 2); tocar("Favorita", 1.5); atras(); del_menu("Guardar para después"); espera_a("Guardada para después", 20); abrir(casa + "/texto", 5)
    todos("Varios"); buscar_fila("Color para resaltar"); tocar("Color para resaltar", 1.5); tocar("Azul", 1.5); atras(1.5); antes = base("antes")
    tocar("Copia de seguridad", 2); tocar("Exportar", 2.5); ver("copia_que_exportar"); en_android("OK", "ACEPTAR", "Aceptar"); ver("copia_donde"); en_android("GUARDAR", "Guardar", "SAVE"); time.sleep(3); ver("copia_hecha")
    archivos = sh("ls -la /sdcard/Download /sdcard/Documents").strip(); print(archivos)
    buscar_fila("Exportar favoritos"); tocar("Exportar favoritos", 3); en_android("GUARDAR", "Guardar", "SAVE"); time.sleep(2); foto("copia_favoritos"); print(sh("ls -la /sdcard/Download /sdcard/Documents").strip())
    buscar_fila("Mandar a otro celular"); tocar("Mandar a otro celular", 2); foto("copia_mandar"); atras(1.5)
    if "Copia de seguridad" not in textos(): atras(1.5)
    atras(1.5); tocar("Borrar datos", 2); buscar_fila("Borrar toda la base de datos"); tocar("Borrar toda la base de datos", 1.5); ver("borrar_todo", "¿Borro toda la base de datos?", "Borrar"); tocar("Borrar", 9); ver("borrado"); d = base("borrado")
    if P not in encima(): falla("después de borrar no volvió a abrir"); sh(f"am start -n {P}/info.plateaukao.einkbro.activity.BrowserActivity"); time.sleep(5)
    for k in ("bookmarks", "saved_pages"):
        if k in antes: print(k, antes[k], "→", d.get(k)); igual(f"{k} después de borrar", d.get(k), "0")
    igual("los ajustes se quedan", guardado("sp_highlight_style"), "3")
    todos("Copia de seguridad"); tocar("Importar", 3); ver("copia_cual"); n = [t for t in textos() if t.endswith(".zip")]; print("archivos a la vista:", n)
    if n: tocar(n[0], 4)
    ver("copia_que_importar"); en_android("OK", "ACEPTAR", "Aceptar"); time.sleep(2); ver("copia_reiniciar"); en_android("OK", "ACEPTAR", "Aceptar", espera=8); ver("copia_de_vuelta"); d = base("importado")
    for k in ("bookmarks", "HISTORY"):
        if k in antes: igual(f"{k} de vuelta", d.get(k), antes[k])


def pdf():
    """Guardar la página como PDF: la medida, uno nuevo, sumarla a otro, quitarlo de la lista y abrirlo."""
    instalar(False); con_sitio(); raiz(); casa = sitio.CASA
    def hojas(nombre):
        d = adb("exec-out", "cat", f"/sdcard/Download/{nombre}", bytes_=True); print(nombre, len(d), "bytes", d[:8]); m = re.findall(rb"/MediaBox\s*\[\s*([\d. ]+)", d); t = [x.decode() for x in m]
        if not t:  # las páginas pueden venir comprimidas
            import zlib
            for z in re.findall(rb"stream\r?\n(.*?)endstream", d, re.S):
                try: t += [x.decode() for x in re.findall(rb"/MediaBox\s*\[\s*([\d. ]+)", zlib.decompress(z))]
                except zlib.error: pass
        print("  hojas:", len(t), t[:4]); return t
    abrir(casa + "/condor", 6); del_menu("Guardar como PDF", 2.5); ver("pdf", "Guardar como PDF", "The Andean condor", "Tamaño de la hoja", "A4", "A5", "Un PDF nuevo", "Eliges su nombre y la carpeta")
    if any("O súmala" in t for t in textos()): falla("hay PDF en la lista sin haber hecho ninguno")
    tocar("A5", 1.2); print("medida:", {k: v for k, v in preferencias().items() if "pdf" in k.lower() or "paper" in k.lower()}); tocar("Un PDF nuevo", 4); ver("pdf_donde"); en_android("GUARDAR", "Guardar", "SAVE", espera=1.5); foto("pdf_haciendo"); espera_a("ya está", 40); foto("pdf_hecho")
    n = sh("ls /sdcard/Download").split("\n"); print("en el celular:", n); mio = [x.strip() for x in n if x.strip().endswith(".pdf")]
    if not mio: falla("no hizo el PDF"); return
    a5 = hojas(mio[0]); abrir(casa + "/texto", 6); del_menu("Guardar como PDF", 2.5); ver("pdf_con_lista", "O súmala a uno que ya hiciste", mio[0]); tocar("A4", 1); tocar(mio[0], 1.5); espera_a("Sumada a", 40); foto("pdf_sumada"); a4 = hojas(mio[0])
    if not len(a4) > len(a5): falla(f"no sumó la página: {len(a5)} → {len(a4)}")
    if a5 and a4 and a5[0] == a4[-1]: falla("la medida de la hoja no cambió")
    del_menu("Guardar como PDF", 2.5); tocar(mio[0], 1.5); espera_a("Sumada a", 40); tocar("Abrir", 5, obligado=False); ver("pdf_abierto", "Abrir con"); print("lo abre:", encima().strip()[:200]); volver_a_luna()
    sh(f"rm '/sdcard/Download/{mio[0]}'"); del_menu("Guardar como PDF", 2.5); ver("pdf_borrado"); tocar(f"Quitar {mio[0]} de la lista", 1.5); ver("pdf_quitado")
    if any("O súmala" in t for t in textos()): falla("no lo quitó de la lista")
    atras(); sh("cmd uimode night no"); time.sleep(3); del_menu("Guardar como PDF", 2.5); foto("pdf_claro"); atras()
    abrir("https://es.m.wikipedia.org/wiki/Vultur_gryphus", 9); del_menu("Guardar como PDF", 2.5); foto("pdf_wikipedia"); tocar("Un PDF nuevo", 4); en_android("GUARDAR", "Guardar", "SAVE", espera=1.5); foto("pdf_wikipedia_haciendo")
    for _ in range(30):
        time.sleep(3); peso = sh("ls -l /sdcard/Download").strip().split("\n")[-1]
        if re.search(r" [1-9]\d{5,} ", peso): break
    foto("pdf_wikipedia_hecho"); w = [x.strip() for x in sh("ls /sdcard/Download").split("\n") if x.strip().endswith(".pdf")]; print(peso)
    if not w or len(hojas(w[-1])) < 3: falla("no hizo el PDF de Wikipedia")
    tocar("Inicio", 2.5); tocar("Menú", 2, obligado=False); foto("menu_en_el_inicio")


def red(si):
    """Con internet o sin nada, como el modo avión."""
    sh("svc wifi enable; svc data enable" if si else "svc wifi disable; svc data disable")
    for _ in range(20):
        time.sleep(1.5)
        if ("Active default network: none" in sh("dumpsys connectivity | grep 'Active default network'")) != si: break
    time.sleep(6 if si else 1.5)


alto_ = "Math.round(document.getElementById('%s').getBoundingClientRect().height / 40)"
figura = "JSON.stringify([!document.getElementById('luna').hidden, document.getElementById('estampa').naturalWidth, getComputedStyle(document.getElementById('galleta')).display != 'none', document.getElementById('titulo').textContent, document.getElementById('motivo').textContent, " + alto_ % "estampa" + ", " + alto_ % "galleta" + "])"


def no_abre(nombre, imagen, titulo, motivo):
    """La página de cuando algo no abre: con la imagen de Luna o con la galleta, pero nunca vacía."""
    foto(nombre)
    for cual in range(8):
        hay = en_pagina(figura, "", cual, 6)
        if str(hay).startswith("[") or "IndexError" in str(hay): break
    print("«" + nombre + "»", hay); hay = json.loads(hay) if str(hay).startswith("[") else [None] * 7
    igual(nombre + ": la imagen", hay[:3], [True, 1124, False] if imagen else [False, 0, True]); igual(nombre + ": el título", hay[3], titulo)
    if not (hay[5] if imagen else hay[6]): falla(f"{nombre}: no se ve ninguna imagen {hay}")
    if motivo not in (hay[4] or ""): falla(f"{nombre}: dice «{hay[4]}»")
    cierres(nombre)


def sinred():
    """Sin internet, con una página que no existe, con el wifi que no lleva a nada, y sin la app de Luna."""
    instalar(); con_sitio(); raiz(); wiki = "https://es.wikipedia.org/wiki/Vultur_gryphus"
    print("guardadas:", sh(f"ls -la /data/data/{P}/files | grep luna_").strip()); print("pidió:", adb("logcat", "-d", "-s", "prueba:I").strip()[-500:])
    red(False); abrir(wiki, 5); no_abre("sinred", True, "Estás sin internet", "Revisa el Wi-Fi o los datos")
    sh("cmd uimode night no"); time.sleep(3); tocar("Intentar otra vez", 2); foto("sinred_intenta"); espera_a("Estás sin internet", 25); no_abre("sinred_claro", True, "Estás sin internet", "Revisa el Wi-Fi"); sh("cmd uimode night yes" if API >= 29 else "true")
    sh("settings put system accelerometer_rotation 0; settings put system user_rotation 1"); time.sleep(4); foto("sinred_acostado", ancho=900); sh("settings put system user_rotation 0"); time.sleep(3)
    red(True); time.sleep(4); print("al volver la red:", pagina("location.host + ' ' + document.title")); foto("sinred_vuelve")
    if "wikipedia" not in str(pagina("location.host")): falla("al volver la red no la abrió sola")
    abrir("https://esto-no-existe.lunaweb.invalid/hola", 6); no_abre("noabre", True, "No pude abrirla", "No encuentro ese sitio")
    abrir("http://localhost:8097/", 5); no_abre("noabre_casa", True, "No pude abrirla", "no quiso conectarse")
    # El wifi está, pero Android ya vio que no lleva a internet.
    antes = {k: sh(f"settings get global {k}").strip() for k in ("captive_portal_https_url", "captive_portal_http_url", "captive_portal_fallback_url", "captive_portal_other_fallback_urls", "captive_portal_other_https_urls", "captive_portal_other_http_urls")}
    for k in antes: sh(f"settings put global {k} {'https' if 'https' in k else 'http'}://nada.lunaweb.invalid/generate_204")
    sh("svc data disable"); red(False); sh("svc wifi enable"); time.sleep(25); print("wifi:", sh("dumpsys connectivity | grep -E 'NetworkAgentInfo.*WIFI' | head -2").strip()[:900])
    abrir("https://esto-tampoco.lunaweb.invalid/", 8); no_abre("sinred_wifi", True, "Estás sin internet", "Wi-Fi está conectado, pero no tiene internet")
    for k, v in antes.items(): sh(f"settings delete global {k}" if v == "null" else f"settings put global {k} {v}")
    red(False); red(True)
    # La primera vez: la imagen llega cuando la página ya está puesta.
    sh(f"pm clear {P}"); time.sleep(2); red(False); abrir(wiki, 9); no_abre("sinred_primera_vez", True, "Estás sin internet", "Revisa")
    # Una app de Luna de antes, que todavía no las tiene; su carita no se toca.
    sh("setprop debug.luna.vieja 1"); sh(f"pm clear {P}"); time.sleep(2); abrir(wiki, 9); no_abre("sinred_luna_vieja", False, "Estás sin internet", "Revisa"); boton_de_luna(6); ver("sinred_luna_contesta", "Luna"); atras()
    print("archivos:", sh(f"ls /data/data/{P}/files | grep luna_").split())
    # Sin la app de Luna.
    print(adb("uninstall", "com.freddzen.luna").strip()); sh(f"pm clear {P}"); time.sleep(2); abrir(wiki, 8); no_abre("sinred_sin_luna", False, "Estás sin internet", "Revisa"); red(True)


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


def seguridad():
    """Páginas y apps que intentan pasarse de listas: ninguna se sale con la suya."""
    instalar(); con_sitio(); raiz(); C, O = sitio.CASA, sitio.OTRO; inicio = f"{P}/info.plateaukao.einkbro.activity.BrowserActivity"
    titulo = lambda b: pagina("document.title", b)
    # Un anuncio, desde su cuadrito, no le mete mano a la página que lo muestra ni abre otras apps.
    abrir(C + "/banco", 8); igual("el anuncio no tocó la página", titulo("/banco"), "Banco"); igual("ni abrió otra app", P in encima(), True); volver_a_luna()
    b = json.loads(pagina("(() => { const b = document.getElementById('anuncio').getBoundingClientRect(); return JSON.stringify([b.left, b.top]) })()", "/banco"))
    sh(f"input tap {int((b[0] + 70) * PUNTO)} {int((b[1] + 42) * PUNTO) + ARRIBA}"); time.sleep(4); igual("tampoco al tocarlo", titulo("/banco"), "Banco"); foto("seg_anuncio"); volver_a_luna()
    # Las cookies de un sitio no se van con él cuando rebota a otro.
    abrir(O + "/entrar", 6); print("cookie puesta:", pagina("document.cookie", "/entrar")); sitio.robado.clear(); abrir(C + "/mala", 8)
    print("el ícono, a", len(sitio.robado)); apretar_imagen("/mala"); time.sleep(3); atras(); print("llegó:", sitio.robado)
    if len(sitio.robado) < 2: falla(f"nadie siguió el rebote: {sitio.robado}")
    if any("ajeno" in x for x in sitio.robado): falla("las cookies se fueron a otro sitio")
    # El micrófono, solo después de tocar la página.
    abrir(C + "/micro", 7); igual("micrófono sin tocar", pagina("dice.sola", "/micro"), "NotAllowedError"); tocar_en_pagina("#pedir", 3); tocar("Solo esta vez", 3); print("micrófono tocando:", pagina("dice.tocando", "/micro")); foto("seg_micro")
    if pagina("dice.tocando", "/micro") == "NotAllowedError": falla("tocando, el micrófono tampoco abre")
    # Una ventanita que solo dice ser de Google es una pestaña como cualquiera, con su dirección a la vista.
    abrir(C + "/ventana", 6); tocar_en_pagina("#abre", 5); ver("seg_ventana", "127.0.0.1")
    # La dirección larga se corta por delante: se ve de quién es.
    abrir("http://accounts.google.com.entrar-ahora.seguro.tu-cuenta.de-verdad.malo.localhost:8099/condor", 6); ver("seg_direccion", "localhost:8099"); igual("se corta por delante", any(x.startswith("…") and x.endswith("localhost:8099") for x in textos()), True); del_menu("Permisos de este sitio", 3); ver("seg_direccion_permisos", "malo.localhost"); atras(3)
    # El nombre de un archivo no trae carpetas ni letras que lo lean al revés.
    abrir(C + "/bajar/disfraz", 5); t = [x for x in textos() if "foto" in x]; print("archivo:", ascii(t)); foto("seg_archivo")
    if not t or any("/" in x or "\u202e" in x for x in t): falla(f"el nombre del archivo engaña: {ascii(t)}")
    tocar("Ahora no", 2, obligado=False)
    # Lo que manda otra app del celular.
    abrir(C + "/texto", 5)
    sh(f"am start -n {inicio} -a android.intent.action.WEB_SEARCH --es query 'javascript:document.title=1'"); time.sleep(6); igual("javascript de otra app", titulo("/texto"), "Vuelo del cóndor")
    sh(f"mkdir -p /data/data/{P}/files; echo '<title>ADENTRO</title>' > /data/data/{P}/files/secreto.html; chmod 666 /data/data/{P}/files/secreto.html")
    for d in (f"file:///data/data/{P}/files/secreto.html", f"file:///data/user/0/{P}/files/../files/secreto.html"): sh(f"am start -n {inicio} -a android.intent.action.VIEW -d '{d}'"); time.sleep(4); igual("archivos de adentro", "ADENTRO" in str(pagina("document.title")), False)
    antes = guardado("SP_AD_BLOCK_9"); sh(f"am start -n {inicio} -a sc_disable_adblock"); time.sleep(5); igual("otra app no apaga el bloqueador", guardado("SP_AD_BLOCK_9"), antes)
    sh(f"am start -n {P}/info.plateaukao.einkbro.activity.Atajos -a sc_disable_adblock"); time.sleep(9); igual("el atajo del ícono sí", guardado("SP_AD_BLOCK_9"), "false")
    # Con candado, los guiones que llegan sin candado no corren.
    abrir("https://mixed-script.badssl.com/", 9); print("mezclado:", pagina("getComputedStyle(document.body).backgroundColor + ' ' + document.title", "badssl")); foto("seg_mezclado")
    if "rgb(255, 0, 0)" in str(pagina("getComputedStyle(document.body).backgroundColor", "badssl")): print("  !!! corrió el guion sin candado")
    abrir("https://mixed.badssl.com/", 9); print("fotos sin candado:", pagina("[...document.images].map(i => i.naturalWidth).join()", "badssl"))
    abrir(C + "/condor", 5); print("va a la página de prueba de Google:", navega("chrome://safe-browsing/match?type=malware")); time.sleep(6); foto("seg_navegacion_segura"); print("navegación segura:", textos()[:20])
    # Una página que cierra las comillas para darle órdenes a Luna.
    adb("logcat", "-c"); abrir(C + "/ordenes", 6); boton_de_luna(6); tocar("Resúmemela en cortito", 9)
    r = [l for l in adb("logcat", "-d", "-s", "prueba:I").splitlines() if "comillas" in l]; print("a Luna le llegó:", r[-1:]); igual("las comillas encierran la página", bool(r) and "comillas 2" in r[-1], True); foto("seg_ordenes"); atras(); cierres("seguridad")


def incognito():
    """Lo de incógnito no se mezcla con lo demás y no deja rastro, ni aunque Android cierre la app."""
    instalar(False); con_sitio(); raiz(); C = sitio.CASA; aparte = API >= 31
    def escondida(url):
        tocar("Inicio", 2, obligado=False); tocar("Pestaña de incógnito", 3); tocar("Busca o escribe una web", 2); sh(f"input text '{url}'"); time.sleep(1.5); sh("input keyevent ENTER"); time.sleep(6)
    abrir(C + "/cuarto?casa", 6); abrir(C + "/cuarto", 6); igual("la normal se acuerda", pagina("antes", "/cuarto"), '["casa","casa"]')
    escondida(C + "/cuarto?fuera"); ver("inc_1", "localhost"); hay = pagina("antes", "/cuarto?fuera"); print("incógnito ve:", hay)
    if aparte: igual("en incógnito no se ve lo de afuera", hay, "[null,null]")
    igual("sin cookies de afuera", json.loads(hay)[1], None)
    # Los WebView viejos no saben separar lo que guardan las páginas: ahí solo se cuidan las cookies.
    abrir(C + "/cuarto", 6); x = pagina("antes", "/cuarto"); igual("ni al revés", x if aparte else json.loads(x)[1], '["casa","casa"]' if aparte else "casa")
    # Android mata la app con la pestaña abierta: al volver no regresa.
    sh("input keyevent HOME"); time.sleep(3); x = sh(f"cat /data/data/{P}/shared_prefs/{P}_preferences.xml"); igual("no se escribe en las pestañas guardadas", "fuera" in x, False)
    sh(f"am force-stop {P}"); time.sleep(2); sh(f"am start -n {P}/info.plateaukao.einkbro.activity.BrowserActivity"); time.sleep(12)
    barra(); tocar("Pestañas abiertas", 2); ver("inc_2"); tocar("Incógnito", 2); ver("inc_3"); atras(); atras()
    print("cuartos:", sh(f"ls /data/data/{P}/app_webview").split())
    escondida(C + "/cuarto?otra"); hay = pagina("antes", "/cuarto?otra"); print("la segunda vez:", hay)
    if aparte: igual("no quedó nada de la vez anterior", hay, "[null,null]")
    # Al cerrar la última se borra, sin salir de la app.
    barra(); tocar("Pestañas abiertas", 2); foto("inc_4"); print(textos()[:40]); tocar("Cerrar pestaña", 2); time.sleep(2); atras()
    escondida(C + "/cuarto?tercera"); hay = pagina("antes", "/cuarto?tercera"); print("la tercera vez:", hay)
    if aparte: igual("se borró al cerrar la última", hay, "[null,null]")
    print("historial:", sh(f"sqlite3 /data/data/{P}/databases/einkbro_db \"select url from history\"").split()[-8:], "íconos:", sh(f"sqlite3 /data/data/{P}/databases/einkbro_db \"select domain from favicons\"").split())
    if "fuera" in sh(f"sqlite3 /data/data/{P}/databases/einkbro_db \"select url from history\""): falla("quedó en el historial")
    abrir(C + "/cuarto", 6); x = pagina("antes", "/cuarto"); igual("la normal sigue igual", x if aparte else json.loads(x)[1], '["casa","casa"]' if aparte else "casa"); cierres("incognito")


def negro():
    """Con el tema negro puro, como el de su celular: ni franja blanca ni galleta invisible."""
    instalar(); con_sitio(); raiz()
    for n, v in (("system_neutral1_900", "0xff000000"), ("system_neutral1_1000", "0xff000000"), ("system_neutral1_800", "0xff0f0f0f")):
        print(sh(f"cmd overlay fabricate --target android --name negro_{n} android:color/{n} 0x1c {v}; cmd overlay enable --user current com.android.shell:negro_{n}").strip())
    time.sleep(4); sh(f"am force-stop {P}"); sh(f"am start -n {P}/info.plateaukao.einkbro.activity.BrowserActivity"); time.sleep(9); ver("negro_inicio", "Luna Web")
    print("fondo:", color(20, 1200)); igual("el tema quedó negro", color(20, 1200), (0, 0, 0))
    abrir(sitio.CASA + "/condor", 6); foto("negro_pagina_clara", ancho=600); print("franja clara:", color(540, 20))
    red(False); abrir("https://es.wikipedia.org/wiki/Cuenca", 6); no_abre("negro_sinred", True, "Estás sin internet", "Revisa"); foto("negro_sinred_grande", ancho=700)
    igual("la franja de la hora", color(540, 12), (0, 0, 0)); print("hora:", sorted({color(x, ARRIBA // 2) for x in range(60, 200, 6)})[-3:]); print(sh("dumpsys window | grep -m3 -i 'mAppearance\\|LIGHT_STATUS'").strip()[:300])
    if max(sum(color(x, ARRIBA // 2 + d)) for x in range(50, 220, 5) for d in (-8, 0, 8)) < 450: falla("no se ve la hora")
    sh("setprop debug.luna.vieja 1"); sh(f"pm clear {P}"); time.sleep(2); abrir("https://es.wikipedia.org/wiki/Cuenca", 9); no_abre("negro_luna_vieja", False, "Estás sin internet", "Revisa"); foto("negro_luna_vieja_grande", ancho=700)
    g = json.loads(pagina("(() => { const b = document.getElementById('galleta').getBoundingClientRect(); return JSON.stringify([b.left + b.width / 2, b.top + b.height * .12]) })()")); print("galleta:", color(int(g[0] * PUNTO), int(g[1] * PUNTO) + ARRIBA))
    if sum(color(int(g[0] * PUNTO), int(g[1] * PUNTO) + ARRIBA)) < 60: falla("la galleta no se nota")
    tocar("Inicio", 2); tocar("Ajustes", 3); buscar_fila("Luna"); ver("negro_ajustes_luna_vieja", "Le faltan"); atras()
    # Con la app al día, la carita llega sin haberle hablado nunca.
    sh("setprop debug.luna.vieja 0"); red(True); sh(f"pm clear {P}"); time.sleep(2); abrir(sitio.CASA + "/condor", 9); print("archivos:", sh(f"ls -la /data/data/{P}/files | grep -E 'luna_|carita'").strip()); ver("negro_carita")
    if "carita" not in sh(f"ls /data/data/{P}/files"): falla("la carita no llegó sola")


que_suena = "(window.musica || document.querySelector('video,audio') || {})"
DONDE = ""  # Un pedazo de la dirección de la pestaña que suena.
va = lambda: pagina(que_suena + ".currentTime", DONDE)
parado = lambda: pagina(que_suena + ".paused", DONDE)
def rebobina(): pagina(que_suena + ".currentTime = 3", DONDE); time.sleep(1.5)
MEDIDAS = "(() => { const v = visualViewport, b = (document.querySelector('video,iframe') || document.body).getBoundingClientRect(); return JSON.stringify({ventana: [innerWidth, innerHeight], fuera: [outerWidth, outerHeight], se_ve: [v.width, v.height, v.offsetLeft, v.offsetTop, v.scale], pagina: [document.documentElement.clientWidth, document.documentElement.clientHeight], densidad: devicePixelRatio, video: [b.left, b.top, b.width, b.height]}) })()"


def suena(que, seg, debe=True):
    """Deja pasar un rato y mira si avanzó de verdad, y si Android lo deja oír."""
    a = va(); t = time.time(); time.sleep(seg); b = va(); pasaron = time.time() - t
    avanzo = b - a if isinstance(a, (int, float)) and isinstance(b, (int, float)) else None; bien = avanzo is not None and avanzo > pasaron * .75
    pid = sh(f"pidof {P}").strip().split(" ")[0]; audio = [l.strip()[:260] for l in sh("dumpsys audio").splitlines() if "AudioPlaybackConfiguration" in l and f"/{pid}" in l and "started" in l]
    print(f"[{que}] avanzó {avanzo if avanzo is None else round(avanzo, 1)} de {pasaron:.0f} s ({str(a)[:60]} → {str(b)[:60]}); audio: {audio or 'nada sonando'}"); duro = [l[-200:] for l in adb("logcat", "-d").splitlines() if "AudioHardening" in l][-2:]
    if duro: print("  Android lo calló:", duro); debe and falla(f"{que}: Android lo calló")
    print("  sesión:", sesion_(), "| servicio adelante:", adelante())
    if debe is not None and bien != debe: falla(f"{que}: {'no siguió' if debe else 'siguió'} sonando")
    if debe and API >= 31 and not audio: print("  ojo con el audio")
    return bien


adelante = lambda: "isForeground=true" in sh(f"dumpsys activity services {P}")
def sesion_(): x = sh("dumpsys media_session"); i = x.find("LunaWeb"); return re.findall(r"active=\w+|state=PlaybackState \{state=[^,]+|description=[^\n]+", x[i:i + 3000])[:3] if i >= 0 else []
ventanita_en = lambda: re.findall(r"\d+", (re.findall(r"mBounds=Rect\([^)]*\)", "\n".join(l for l in sh("dumpsys activity activities").splitlines() if "pinned" in l)) or [""])[0])[:4]
en_ventanita = lambda: bool(re.search(r"mWindowingMode=pinned|windowingMode=2\b|mode=pinned|pinned", "\n".join(l for l in sh("dumpsys activity activities").splitlines() if P in l or "pinned" in l)))
def al_inicio(t=4): sh("input keyevent HOME"); time.sleep(t)
def volver(t=4): sh(f"am start -n {P}/info.plateaukao.einkbro.activity.BrowserActivity >/dev/null"); time.sleep(t)
def manda(que): sh(f"cmd media_session dispatch {que}" if API >= 31 else f"media dispatch {que}"); time.sleep(3)
def con_play(ruta, t=6):
    global DONDE; DONDE = ruta
    abrir(sitio.CASA + ruta, t); tocar_en_pagina("#toca", 4); igual(f"{ruta} suena", parado(), False)


def cerrar_pestana(titulo):
    """Cierra desde las pestañas la que se llama así."""
    tocar("Pestañas abiertas", 2); medio = lambda n: (lambda b: ((int(b[0]) + int(b[2])) / 2, (int(b[1]) + int(b[3])) / 2))(re.findall(r"\d+", n.get("bounds")))
    hay = pantalla(); suyas = [medio(n) for n in hay if n.get("text") == titulo]; equis = [medio(n) for n in hay if n.get("content-desc") == "Cerrar pestaña"]
    if not suyas or not equis: falla(f"no encontré la pestaña {titulo}"); return
    # La página de debajo también dice su título: la buena está en la misma fila que su X.
    x, y = min(equis, key=lambda e: min(abs(e[1] - s[1]) * 20 + abs(e[0] - s[0]) for s in suyas)); foto("pestanas_antes_de_cerrar"); sh(f"input tap {int(x)} {int(y)}"); time.sleep(4)


def toca_ventanita():
    """Un toque en la ventanita, para que salgan sus botones."""
    c = [int(x) for x in ventanita_en()] or [560, 1900, 1040, 2170]; print("  ventanita:", c, round((c[2] - c[0]) / max(1, c[3] - c[1]), 2)); sh(f"input tap {(c[0] + c[2]) // 2} {(c[1] + c[3]) // 2}"); time.sleep(1); return c


def en_la_ventanita(boton, espera=2.5):
    """Toca la ventanita y uno de sus botones. En los Android nuevos no salen en la lista de la pantalla: van por su sitio."""
    c = toca_ventanita()
    if API < 31: return tocar(boton, espera)
    x, y = {"Regresar 10 segundos": (.252, .8), "Pausar": (.5, .8), "Seguir": (.5, .8), "Adelantar 10 segundos": (.74, .8), "Cerrar": (.89, .19)}[boton]
    sh(f"input tap {int(c[0] + (c[2] - c[0]) * x)} {int(c[1] + (c[3] - c[1]) * y)}"); time.sleep(espera); return True


def ventanita():
    """El video en ventanita: con su botón, al salir, encima de otra app, y con sus controles."""
    instalar(False); con_sitio(); sh("locksettings set-disabled false"); C = sitio.CASA
    global DONDE; DONDE = "/vuelo"; mirar = lambda b="/vuelo": print("  medidas:", pagina(MEDIDAS, b))
    abrir(C + "/vuelo", 7); mirar(); print("antes de tocarlo:", [t for t in textos() if t == "Ventanita"]); tocar_en_pagina("#toca", 4); ver("vent_boton", "Ventanita"); mide = pagina("innerWidth + 'x' + innerHeight"); print("la página mide:", mide)
    # Con el botón.
    mirar(); tocar("Ventanita", 6); foto("vent_con_boton", ancho=560); mirar(); igual("se hizo ventanita", en_ventanita(), True); igual("la página no se enteró", pagina("innerWidth + 'x' + innerHeight"), mide); suena("en ventanita", 15)
    sh("am start -a android.settings.SETTINGS"); time.sleep(4); foto("vent_otra_app", ancho=560); toca_ventanita(); foto("vent_botones", ancho=560); time.sleep(4); mirar(); rebobina(); antes = va(); en_la_ventanita("Adelantar 10 segundos", 2); ahora = va(); print("+10:", antes, "→", ahora)
    if ahora - antes < 9: time.sleep(4); antes = va(); en_la_ventanita("Adelantar 10 segundos", 2); ahora = va(); print("+10, otra vez:", antes, "→", ahora)
    if not isinstance(ahora, (int, float)) or ahora - antes < 9: falla("el +10 no adelantó")
    time.sleep(4); en_la_ventanita("Pausar"); igual("la pausa", parado(), True); foto("vent_en_pausa", ancho=560); time.sleep(4); en_la_ventanita("Seguir"); igual("y seguir", parado(), False); rebobina(); suena("en ventanita con otra app", 30)
    sh("input keyevent 223"); time.sleep(3); suena("ventanita con la pantalla apagada", 20); sh("input keyevent 224; wm dismiss-keyguard"); time.sleep(3)
    volver(); ver("vent_de_vuelta", "Ventanita"); igual("de vuelta mide lo mismo", pagina("innerWidth + 'x' + innerHeight"), mide); igual("ya no es ventanita", en_ventanita(), False); suena("de vuelta", 8)
    # Sola, al salir; y al cerrarla con su X se calla.
    rebobina(); al_inicio(6); foto("vent_al_salir", ancho=560); igual("sale sola", en_ventanita(), True); time.sleep(2); foto("vent_al_salir_luego", ancho=560); suena("sola", 8)
    if API >= 31: en_la_ventanita("Cerrar", 4); igual("al cerrarla se calla", parado(), True); igual("y se va", en_ventanita(), False)
    # Abrir los ajustes del navegador no es irse.
    volver(); barra(); tocar_en_pagina("#toca", 3); tocar("Inicio", 1.5, obligado=False); print("en el inicio, el video:", parado()); cierres("ventanita 1")
    # Un video de otro sitio, puesto en la página.
    abrir(C + "/marcado", 7); x, y = json.loads(pagina("(() => { const b = document.querySelector('iframe').getBoundingClientRect(); return JSON.stringify([b.left + 50, b.top + 290]) })()", "/marcado")); sh(f"input tap {int(x * PUNTO)} {int(y * PUNTO) + ARRIBA}"); time.sleep(6); ver("vent_marco"); mirar("/marcado"); print("  el de adentro sale:", "Ventanita" in textos())
    if "Ventanita" in textos(): tocar("Ventanita", 7); foto("vent_marco_chica", ancho=560); igual("la de otro sitio también", en_ventanita(), True); volver()
    elif API >= 31: falla("el video de otro sitio no sacó el botón")
    # En pantalla completa.
    abrir(C + "/vuelo?completa", 7); tocar_en_pagina("#toca", 3); print("pantalla completa:", pagina("document.querySelector('video').requestFullscreen().then(() => 'sí', e => e.name)", "?completa", True)); time.sleep(4); tocar("Entendido", 1.5, obligado=False); ver("vent_completa", ancho=560); igual("nada encima del video", [t for t in textos() if t in ("«Menú»", "Ventanita")], []); mirar("?completa"); al_inicio(7); foto("vent_desde_completa", ancho=560); mirar("?completa"); igual("desde pantalla completa", en_ventanita(), True); suena("desde pantalla completa", 10)
    volver(); foto("vent_completa_de_vuelta", ancho=560); igual("de vuelta, tampoco", [t for t in textos() if t in ("«Menú»", "Ventanita")], []); atras(3); espera_a("Menú", 12); ver("vent_sale_de_completa", "Menú"); cierres("ventanita")


def fondo():
    """El video y la música siguen con otra app, con la pantalla apagada y con sus controles; y se callan cuando toca."""
    global DONDE; instalar(False); con_sitio(); raiz(); sh("locksettings set-disabled false"); C = sitio.CASA
    tocar("Ajustes", 2); ver("fondo_ajustes", "Video y música", "Ventanita al salir", "Seguir sonando", "El video se achica y te sigue", "Con otra app o la pantalla apagada"); igual("los dos vienen prendidos", (fila("Ventanita al salir"), fila("Seguir sonando")), ("Prendido", "Prendido"))
    tocar("Ventanita al salir", 1.2); igual("se apaga", fila("Ventanita al salir"), "Apagado"); atras()
    con_play("/vuelo"); al_inicio(); igual("sin ventanita", en_ventanita(), False); suena("de fondo", 25); igual("con su servicio", adelante(), True)
    sh("cmd statusbar expand-notifications"); time.sleep(3); ver("fondo_aviso", "Vuelo de la mañana", ancho=560); antes = va(); tocar("Adelantar 10 segundos", 2, obligado=False); print("+10 del aviso:", antes, "→", va()); sh("cmd statusbar collapse"); time.sleep(1.5)
    manda("pause"); igual("la pausa del aviso", parado(), True); time.sleep(50); manda("play"); igual("y seguir un rato después", parado(), False); suena("después de la pausa", 12); rebobina()
    sh("input keyevent 223"); time.sleep(3); suena("con la pantalla apagada", 40); sh("dumpsys battery unplug; dumpsys deviceidle force-idle"); suena("dormido del todo", 25); sh("dumpsys deviceidle unforce; dumpsys battery reset"); sh("input keyevent 224"); time.sleep(3); foto("fondo_bloqueada", ancho=560); sh("wm dismiss-keyguard"); time.sleep(3)
    # En pausa antes de salir, y seguir desde afuera.
    volver(); rebobina(); pagina(que_suena + ".pause()", DONDE); time.sleep(2); al_inicio(); manda("play"); igual("seguir desde afuera, con la pausa puesta adentro", parado(), False); suena("seguido desde afuera", 12)
    # Otra pestaña, y volver a la que suena tocando el aviso.
    volver(); tocar("Pestañas abiertas", 2); tocar("Nueva pestaña", 4); suena("desde otra pestaña", 10, None); sh("cmd statusbar expand-notifications"); time.sleep(3); tocar("Vuelo de la mañana", 4, obligado=False); sh("cmd statusbar collapse"); time.sleep(1); ver("fondo_vuelve_a_su_pestana", "localhost")
    # Cerrar su pestaña se lleva todo.
    cerrar_pestana("Vuelo de la mañana"); print("al cerrar la pestaña:", sesion_(), adelante()); igual("sin servicio", adelante(), False); atras()
    # Música sin nada a la vista, con su nombre y su portada.
    con_play("/cancion"); igual("sin botón de ventanita", "Ventanita" in textos(), False); al_inicio(); suena("música de fondo", 15); print("  ficha:", sesion_()); nombre = "Canto del curiquingue" if API >= 31 else "Canción"; igual("dice qué suena", nombre in str(sesion_()), True); sh("cmd statusbar expand-notifications"); time.sleep(4); ver("fondo_musica", nombre, ancho=560); sh("cmd statusbar collapse"); time.sleep(1.5)
    # Al acabarse una canción, la página pone la siguiente, también con la pantalla apagada.
    volver(); cerrar_pestana("Canción"); atras(); con_play("/lista"); al_inicio(); sh("input keyevent 223"); time.sleep(2); pagina("musica.currentTime = musica.duration - 3", "/lista"); time.sleep(7); print("en el hueco:", sesion_(), adelante()); time.sleep(8); igual("va por la segunda", pagina("van", "/lista"), 2); suena("la canción que sigue", 12); sh("input keyevent 224; wm dismiss-keyguard"); time.sleep(3)
    # Un sonido cortito no saca nada.
    volver(); cerrar_pestana("Lista"); igual("al cerrar la música se va su aviso", adelante(), False); atras(); abrir(C + "/pip", 6); tocar_en_pagina("#toca", .4); print("sonido corto:", sesion_()); igual("sin aviso para un sonido corto", adelante(), False)
    # De incógnito no se cuenta qué es.
    DONDE = "vuelo?x"
    tocar("Inicio", 2); tocar("Pestaña de incógnito", 3); tocar("Busca o escribe una web", 2); sh(f"input text '{C}/vuelo?x'"); time.sleep(1.5); sh("input keyevent ENTER"); time.sleep(6); tocar_en_pagina("#toca", 4); al_inicio(); print("incógnito:", sesion_()); igual("incógnito no dice qué suena", "mañana" in str(sesion_()), False); suena("incógnito de fondo", 8)
    # Con el ajuste apagado, se calla al salir.
    volver(); barra(); tocar("Inicio", 2); tocar("Ajustes", 2); tocar("Seguir sonando", 1.2); igual("apagado", fila("Seguir sonando"), "Apagado"); atras(); con_play("/vuelo?callado"); al_inicio(); suena("con «Seguir sonando» apagado", 8, False); igual("en pausa", parado(), True); volver(); foto("fondo_final"); cierres("fondo")


def ventanitayt():
    """YouTube en el navegador de verdad. Si pide probar que no es un robot, se deja ahí."""
    instalar(False); con_sitio(); abrir("https://m.youtube.com/watch?v=dQw4w9WgXcQ", 16); foto("yt_llega", ancho=560); t = " ".join(textos())
    if "robot" in t or "sorry" in str(pagina("location.href")): print("YouTube pide probar que no es un robot: hasta aquí"); return
    for _ in range(3):
        c = json.loads(pagina("(() => { const v = document.querySelector('.html5-video-player, #player, video'); if (!v) return '[0,0]'; const b = v.getBoundingClientRect(); return JSON.stringify([b.left + b.width / 2, b.top + b.height / 2]) })()")); print("video en:", c, "parado:", parado())
        if parado() is False: break
        if c[0]: sh(f"input tap {int(c[0] * PUNTO)} {int(c[1] * PUNTO) + ARRIBA}"); time.sleep(5)
    print("suena:", pagina(que_suena + ".muted"), sesion_()); ver("yt_suena", ancho=560)
    if parado() is not False: falla("no arrancó"); return
    al_inicio(); foto("yt_ventanita", ancho=560); igual("ventanita", en_ventanita(), True); suena("YouTube en ventanita", 100); foto("yt_ventanita_luego", ancho=560); sh("input keyevent 223"); time.sleep(3); suena("YouTube con la pantalla apagada", 30); sh("input keyevent 224; wm dismiss-keyguard"); time.sleep(3)
    volver(); ver("yt_de_vuelta", ancho=560); suena("YouTube de vuelta", 8); cierres("ventanitayt")


def avisos():
    """Lo que un sitio quiere y hay que preguntar: micrófono, ubicación, otra app, sin candado, ventanas solas y claves."""
    instalar(False); con_sitio(); raiz(); C = sitio.CASA; dice = lambda b, k="tocando": pagina(f"dice.{k}", b)
    def pide(ruta, espera=2.5): tocar_en_pagina("#pedir", espera); return ruta
    # El micrófono.
    abrir(C + "/micro", 6); pide("/micro"); ver("av_micro", "¿Le prestas el micrófono?", "localhost:8099 quiere escucharte mientras tengas abierta esta página.", "Solo esta vez", "Siempre aquí", "No"); print("mientras pregunta:", dice("/micro")); tocar("No", 2); igual("con No", dice("/micro"), "NotAllowedError")
    pide("/micro"); igual("ya no insiste", "¿Le prestas el micrófono?" in textos(), False); abrir(C + "/micro?2", 6); pide("/micro?2"); tocar("Solo esta vez", 3); igual("con Solo esta vez", dice("?2"), "abierto"); pagina("dice.tocando=''", "?2"); pide("?2"); igual("en la misma página no pregunta otra vez", (dice("?2"), "Solo esta vez" in textos()), ("abierto", False))
    abrir(C + "/micro?3", 6); pide("?3"); igual("en otra visita sí", "Solo esta vez" in textos(), True); atras(2); igual("cerrar es no contestar", dice("?3"), "NotAllowedError"); pide("?3"); tocar("Siempre aquí", 3); igual("con Siempre aquí", dice("?3"), "abierto")
    abrir(C + "/micro?4", 6); pide("?4"); igual("la próxima no pregunta", (dice("?4"), "Solo esta vez" in textos()), ("abierto", False)); entrar(); ver("av_permiso_guardado", "Micrófono", "1 cambio solo para este sitio"); tocar("Volver Micrófono a lo general", 1.5); ver("av_permiso_quitado", "Igual que los demás sitios"); atras(4); abrir(C + "/micro?5", 6); pide("?5"); igual("quitado, pregunta", "Solo esta vez" in textos(), True); tocar("No", 1.5)
    # Sin el permiso de Android, también lo pide él.
    sh(f"pm revoke {P} android.permission.RECORD_AUDIO; pm clear-permission-flags {P} android.permission.RECORD_AUDIO user-set user-fixed"); time.sleep(2); abrir(C + "/micro?6", 9); pide("?6"); tocar("Solo esta vez", 3); ver("av_micro_android"); en_android("Mientras la app está en uso", "Mientras se usa la app", "Solo mientras se usa la app", "Permitir", "While using the app", espera=3); igual("con los dos sí", dice("?6"), "abierto")
    # Dónde estás.
    print(adb("emu", "geo", "fix", "-79.0", "-2.9").strip()); abrir(C + "/mapa", 6); pide("/mapa"); ver("av_lugar", "¿Le dices dónde estás?", "localhost:8099 quiere saber tu ubicación."); tocar("No", 2); igual("sin decirle", dice("/mapa"), "error 1"); abrir(C + "/mapa?2", 6); pide("?2"); tocar("Solo esta vez", 2)
    for _ in range(9):
        adb("emu", "geo", "fix", "-79.0", "-2.9"); time.sleep(2)
        if dice("?2"): break
    print("diciéndole:", dice("?2")); igual("la negativa no salió", dice("?2") == "error 1", False)
    # Otra app.
    abrir(C + "/afuera", 6); tocar_en_pagina("#llamar"); ver("av_otra_app", "¿Abrir la app", "localhost:8099 quiere sacarte del navegador.", "Quedarme aquí", "Abrir"); tocar("Quedarme aquí", 2); igual("me quedo", P in encima(), True); tocar_en_pagina("#llamar"); tocar("Abrir", 4); print("fue a:", encima().strip()[:160]); foto("av_afuera"); igual("salió", P in encima(), False); volver_a_luna()
    tocar_en_pagina("#mapa"); ver("av_mapa"); tocar("Quedarme aquí", 1.5, obligado=False); tocar_en_pagina("#nadie", 1); foto("av_nadie"); time.sleep(3); tocar_en_pagina("#dentro", 5); igual("lo que vuelve aquí se abre aquí", pagina("location.pathname", "condor"), "/condor")
    abrir(C + "/saca", 6); ver("av_saca", "¿Abrir la app"); tocar("Quedarme aquí", 8); igual("no insiste", ("Quedarme aquí" in textos(), P in encima()), (False, True)); print("lo intentó:", pagina("document.getElementById('n').textContent", "/saca"))
    # El candado dañado.
    abrir("https://localhost:8099/condor", 7); ver("av_candado", "Su candado está dañado", "Puedes abrirla sin candado, pero no escribas claves: alguien en tu misma red podría leerlas.", "Intentar otra vez", "Abrir sin candado", ancho=560); print("la barra:", [t for t in textos() if "onexión" in t]); tocar("Intentar otra vez", 5); ver("av_candado_otra_vez", "Su candado está dañado"); tocar("Abrir sin candado", 5); ver("av_sin_candado", "Conexión no segura"); igual("abrió sin candado", pagina("location.href", "condor"), C + "/condor")
    # Las ventanas que se abren solas.
    cuantas = lambda: next((t for t in textos() if re.fullmatch(r"\d+", t)), None); abrir(C + "/sola", 3.5); antes = cuantas(); ver("av_ventana_sola", "Detuve una ventana que se abrió sola", "Abrir"); print("pestañas:", antes); time.sleep(8); abrir(C + "/sola?3", 2.6); tocar("Abrir", 5); igual("la ventana se abre al pedirla", pagina("location.pathname"), "/condor"); foto("av_ventana_abierta"); abrir(C + "/sola?2", 5); igual("no abrió ninguna", pagina("location.pathname", "sola?2"), "/sola"); time.sleep(8)
    # Las claves que pide el propio sitio.
    abrir(C + "/clave", 5); ver("av_clave", "Entrar a localhost", "El sitio pide un usuario y una clave.", "Usuario", "Clave", "Cancelar", "Entrar"); tocar("Cancelar", 3); igual("al cancelar", "Falta la clave" in str(pagina("document.body.innerText", "/clave")), True)
    def entra(u, k): tocar("Usuario", 1.2); sh(f"input text {u}"); time.sleep(.8); tocar("Clave", 1.2); sh(f"input text {k}"); time.sleep(.8); foto("av_clave_escrita"); print("  se ve:", [t for t in textos() if u in t or k in t or "•" in t]); igual("la clave no se ve", any(k in t for t in textos()), False); sh("input keyevent 111"); time.sleep(1); tocar("Entrar", 4)
    abrir(C + "/clave?2", 5); entra("observador", "otra"); igual("con otra clave, pregunta de nuevo", "Entrar a localhost" in textos(), True); entra("observador", "cuaderno"); igual("con la buena, entra", "Ya entraste" in str(pagina("document.body.innerText", "?2")), True)
    abrir(C + "/pide", 6); igual("una foto de otro sitio no pide claves", any("Entrar a" in t for t in textos()), False); foto("av_foto_con_clave")
    sh("cmd uimode night no"); time.sleep(3); abrir(C + "/micro?claro", 6); pide("?claro"); foto("av_micro_claro"); tocar("No", 1.5); cierres("avisos")


def llaves():
    """Pasar a una llave nueva encima de lo instalado, con llaves de usar y tirar: nada se pierde, y la vieja ya no sirve."""
    global APK
    aqui = os.path.dirname(APK); nuevo = APK; APK = os.path.join(aqui, "vieja.apk")
    def firmar(entra, sale, nueva):
        k = f"/tmp/{nueva}.jks"
        if not os.path.exists(k): subprocess.run(["keytool", "-genkeypair", "-keystore", k, "-storetype", "PKCS12", "-storepass", "usar-y-tirar", "-alias", "luna", "-keyalg", "RSA", "-keysize", "4096", "-validity", "36500", "-dname", f"CN={nueva}"], check=True, capture_output=True)
        r = subprocess.run([f"{AQUI}/../herramientas/firmar.sh", entra, sale], capture_output=True, text=True, env={**os.environ, "VIEJA": f"{AQUI}/../signing/debug.keystore", "VIEJA_CLAVE": "android", "NUEVA": k, "NUEVA_CLAVE": "usar-y-tirar"}); print(f"firmar {os.path.basename(sale)}:", (r.stdout + r.stderr).strip().replace("\n", " | ")[-600:]); return sale
    pone = lambda f: next((l for l in reversed(adb("install", "-r", f, t=180).splitlines()) if "Success" in l or "ailure" in l), "sin respuesta")
    instalar(); con_sitio(); wiki = "https://es.m.wikipedia.org/wiki/"
    abrir(wiki + "Vultur_gryphus"); tocar("Menú", 2); tocar("Favorita", 1.5); atras(); del_menu("Guardar para después"); time.sleep(3); abrir(wiki + "Trochilidae"); abrir(sitio.CASA + "/cuarto?casa", 5); boton_de_luna(8); ver("llaves_luna_antes"); atras()
    sh("input keyevent HOME"); time.sleep(4); raiz(); antes = base("antes"); ajustes_ = preferencias()
    r = firmar(nuevo, f"{aqui}/rotada.apk", "nueva"); print("la nueva encima:", pone(r)); print("versión:", sh(f"dumpsys package {P} | grep -E 'versionName|signatures='").strip())
    sh(f"am start -W -n {P}/info.plateaukao.einkbro.activity.BrowserActivity"); time.sleep(9); ver("llaves_despues"); despues = base("después")
    for k, v in antes.items():
        if k in ("version", "tablas", "ajustes", "otras bases"): continue
        if int(despues.get(k, 0)) < int(v): falla(f"{k}: había {v} y quedan {despues.get(k)}")
    ahora = preferencias(); perdidos = [k for k in ajustes_ if k not in ahora]; print("ajustes perdidos:", perdidos)
    abrir(sitio.CASA + "/cuarto", 6); igual("sigue lo que guardó la página, y sus cookies", pagina("antes", "/cuarto"), '["casa","casa"]')
    # Con la app Luna pasa lo mismo, y siguen hablándose aunque solo una haya cambiado.
    def guarda_luna():
        sh("am start -W -n com.freddzen.luna/prueba.Pantalla")
        for _ in range(20):
            time.sleep(2); x = next((x for x in textos() if "charlas" in x or x.startswith("falla")), "")
            if x: break
        print("Luna guarda:", x); foto("llaves_luna_guarda"); sh("am force-stop com.freddzen.luna"); return x
    boton_de_luna(8); ver("llaves_luna_una"); atras(); antes_l = guarda_luna(); luna_ = firmar(LUNA, f"{aqui}/luna_rotada.apk", "nueva_de_luna"); print("Luna encima:", pone(luna_)); time.sleep(3)
    igual("Luna guarda lo mismo: charlas, ajustes, claves y modelo", guarda_luna(), antes_l.replace("recién hecha", "ya estaba")); igual("y lo tenía todo", "charlas 400" in antes_l and "300 MB" in antes_l and "secreto de prueba" in antes_l, True)
    abrir(sitio.CASA + "/cuarto", 5); boton_de_luna(8); ver("llaves_luna_dos", "Resúmemela en cortito"); atras()
    x = pone(LUNA); print("Luna con la llave vieja:", x); igual("la Luna vieja ya no entra", "Failure" in x or "INSTALL_FAILED" in x, True)
    # Lo que ya no entra.
    x = pone(nuevo); print("con la llave vieja:", x); igual("la vieja ya no entra", "Failure" in x or "INSTALL_FAILED" in x, True)
    x = pone(firmar(nuevo, f"{aqui}/falsa.apk", "de_un_ladron")); print("con la vieja y otra inventada:", x); igual("ni una inventada con el permiso de la vieja", "Failure" in x or "INSTALL_FAILED" in x, True)
    igual("la siguiente versión con la nueva sí", "Success" in pone(r), True)
    print(adb("uninstall", P).strip()); adb("install", "-g", APK, t=180); s = f"{aqui}/sola.apk"; bt = sorted(os.listdir(os.environ["ANDROID_HOME"] + "/build-tools"))[-1]
    subprocess.run([f"{os.environ['ANDROID_HOME']}/build-tools/{bt}/apksigner", "sign", "--ks", "/tmp/nueva.jks", "--ks-pass", "pass:usar-y-tirar", "--out", s, nuevo], check=True); print("la nueva sin el permiso de la vieja:", pone(s)); cierres("llaves")


def codigo():
    """El teclado no tapa los botones, y la pantalla para pegar código sale con su nombre."""
    instalar(False); con_sitio(); raiz()
    # Si no, el emulador se queda con el teclado de la computadora y no enseña el suyo.
    sh("settings put secure show_ime_with_hard_keyboard 1"); abrir(sitio.CASA + "/medir")
    def donde(x): return [(n.get("text") or "«" + n.get("content-desc") + "»", n.get("bounds")) for n in pantalla() if x in (n.get("text"), n.get("content-desc"))]
    def a_la_vista(x):
        hay = donde(x); print(x, hay); alto = teclado()
        if alto < 400: falla(f"no salió el teclado: {alto}")
        if not hay or int(re.findall(r"\d+", hay[0][1])[3]) > H - alto + 10: falla(f"«{x}» queda detrás del teclado: {hay}, el teclado mide {alto}")
    entrar(); buscar_fila("Reserva al pasar de página"); tocar("Reserva al pasar de página", 2); tocar("Altura", 2); foto("codigo_valor"); a_la_vista("Listo"); tocar("Cancelar", 2)
    for x in ("CSS propio", "JavaScript propio"):
        buscar_fila(x); tocar(x, .4); foto("codigo_llegando"); time.sleep(2); print("el nombre:", donde(x)); foto("codigo_" + x.split()[0].lower())
        sh("input tap 540 700"); time.sleep(2); sh("input text hola"); time.sleep(1); foto("codigo_teclado_" + x.split()[0].lower()); a_la_vista("Guardar"); tocar("Cancelar", 2)
    cierres("codigo")


def teclado():
    """Lo que mide el teclado que está puesto, o 0."""
    m = re.search(r"mInputShown=(\w+)", sh("dumpsys input_method")); print("  teclado:", m and m[1])
    if not m or m[1] != "true": return 0
    t = re.search(r"Window #\d+ Window\{[^}]*InputMethod\}.*?(?=Window #\d+ )", sh("dumpsys window windows"), re.S)
    r = re.search(r"touchable region=SkRegion\(\((\d+),(\d+),(\d+),(\d+)\)\)", t[0]) if t else None
    v = re.search(r"mGivenContentInsets=\[\d+,(\d+)\]", t[0]) if t else None
    print("  mide:", r and r.groups(), v and v[1]); return H - int(r[2] if r else v[1]) if r or v else 0


def pelicula(): recorrido(graba, 720, 1600, 280); escala(1)


def citas():
    """Las respuestas como las escriben los modelos de verdad: nada queda en blanco, con signos sueltos ni con corchetes a la vista."""
    instalar(); con_sitio(); abrir(sitio.CASA + "/cometa", 6); boton_de_luna(6)
    def pide(que, nombre, *deben):
        sh("setprop debug.luna.lenta 5"); campo(); sh(f"input text '{que}'"); time.sleep(1); tocar("Enviar", 6)
        vistos = []
        for i in range(14):
            t = textos(); vistos.append(t)
            if i in (2, 4, 6): foto(f"{nombre}_escribe{i}")
            if "«Copiar»" in t and "«Parar»" not in t: break
            time.sleep(1)
        print("vueltas:", len(vistos), "| de camino:", [x for v in vistos[-6:-1] for x in v if len(x) > 25][-6:])
        for t in vistos:
            for x in t:
                if "[[" in x or "]]" in x or re.search(r"\d\.\.|[a-z]\.\.|:\s*[.,]", x): falla(f"se ve «{x}»")
        time.sleep(5); foto(nombre); tocar("Agrandar", 2, obligado=False); foto(nombre + "_grande"); t = textos(); print(nombre, t)
        for d in deben:
            if d not in t: falla(f"en {nombre} falta «{d}»")
        hay = json.loads(pagina("JSON.stringify([...document.querySelectorAll('mark.luna-marca')].map(m=>[m.dataset.luna,m.textContent]))", "cometa")); print("marcas:", hay); return {n for n, _ in hay}
    van = pide("como%sluna", "citas_luna", "En 1902, una maestra de escuela lo vio desde el páramo.", "Tiene una masa de 3.1 × 10¹⁵ kg.", "Vuelve el 12 de abril de 2026.", "1", "2", "3")
    igual("los puntos señalados con Luna", van, {"1", "2", "3"})
    van = pide("como%smax", "citas_max", "El cometa Quinde da la vuelta al Sol cada 31 años en promedio. Pesa 3.1 × 10¹⁵ kg.", "Descubrimiento: Lo vio por primera vez una maestra de escuela en 1902.", "Masa: 3.1 × 10¹⁵ kg.", "Última y próxima vuelta: 4 de marzo de 1995, 12 de abril de 2026.", "Su cola casi no se nota.", "Nombre: el nombre del quinde que comía en su ventana.")
    igual("los puntos señalados con Luna Max", van, {"1", "2", "3", "4", "5"})
    r = [l.split("renglón: ")[1].strip() for l in sh("logcat -d -s prueba:I").splitlines() if "renglón: " in l]; print("lo que leyó:", r)
    for d in ("Masa: 3.1 × 10¹⁵ kg", "Última vuelta: 4 de marzo de 1995", "Próxima vuelta: 12 de abril de 2026", "Hielo: H₂O"):
        if d not in r: falla(f"no le llegó «{d}»")
    tocar("Cerrar", 2, obligado=False); cierres("citas")


def system():
    """Lo que se le pide a Luna, a la vista: se cambia, se prueba, y es lo que de verdad le llega."""
    instalar(); con_sitio(); raiz()
    CUIDA, LISTA, MIO, SUYO = "La página no lo dice", "lista numerada", "luna_system_mio", "Contesta en dos frases."
    def llego():
        r = [l.split("al final: ")[1].strip() for l in sh("logcat -d -s prueba:I").splitlines() if "al final: " in l]; print("LE LLEGÓ:", r[-1:]); return r[-1] if r else ""
    def cuantos():
        r = re.findall(r"mensajes (\d+), página", sh("logcat -d -s prueba:I")); return r[-1] if r else None
    def caja(abajo=False):
        """Toca donde se escribe: en medio, o casi al final de la caja."""
        for n in pantalla():
            if n.get("class") == "android.widget.EditText":
                a, b, c, d = map(int, re.findall(r"\d+", n.get("bounds"))); print("  la caja mide", (a, b, c, d)); sh(f"input tap {(a + c) // 2} {d - 30 if abajo else (b + d) // 2}"); time.sleep(2.5); return
        falla("no está la caja para escribir")
    def borrar():
        for _ in range(5): sh("input keyevent" + " 67" * 180, t=120); sh("input keyevent" + " 112" * 180, t=120)
    def espera():
        for _ in range(25):
            t = textos()
            if "«Copiar»" in t and "«Parar»" not in t: return t
            time.sleep(1)
        falla("no terminó de contestar"); return textos()
    tocar("Ajustes", 2); buscar_fila("System de Luna"); igual("en Ajustes, de entrada", debajo("System de Luna"), "Ahora usa el original"); foto("ajustes")
    tocar("System de Luna", 2.5); ver("original", "Esto va siempre, y no se cambia", CUIDA, "Lo que le pide a Luna", LISTA, "Cambiarlo a mi manera")
    tocar("Cambiarlo a mi manera", 2); ver("mio", "Escribe lo que quieras que haga", LISTA, "Copiar el original", "Probar"); igual("cuál usa", guardado("luna_system_es_mio"), "true")
    tocar("Probar", .1); t = textos(); foto("sin_pagina")
    if "Abre una página, y ahí lo probamos" not in t: falla("sin página, no dice que abra una")
    sh("settings put secure show_ime_with_hard_keyboard 1"); caja(); time.sleep(1); foto("mio_teclado"); print("  teclado:", teclado()); borrar(); sh("input text 'Contesta%sen%sdos%sfrases.'"); time.sleep(1.5); foto("escrito")
    igual("lo guardado", guardado(MIO), SUYO); atras(2); ver("sin_corchetes", SUYO, "Sin los [[ ]]")
    atras(2); igual("en Ajustes, con el suyo", debajo("System de Luna"), "Ahora usa el tuyo"); atras(2)
    abrir(sitio.CASA + "/cometa", 6); boton_de_luna(6); ver("panel", "Leyendo esta página", "Cambiar el system")
    tocar("Resúmemela en cortito", 3); t = espera(); r = llego()
    if CUIDA not in r or not r.endswith(SUYO) or LISTA in r: falla("no le llegó su system")
    if "Luna E4B, con tu system" not in t: falla("el panel no dice que usa el suyo")
    foto("contesta"); tocar("Cambiar el system", 2.5); caja(abajo=True); sh("input keyevent 123"); sh("input text '%sY%ssaluda.'"); time.sleep(1.5); foto("cambio"); tocar("Probar", 3); foto("probando"); espera(); r = llego()
    if not r.endswith("frases. Y saluda."): falla("al probar no le llegó el cambio")
    igual("lo que se le cuenta al probar", cuantos(), "2"); ver("probado", "Resúmemela en cortito", "Luna E4B, con tu system", "Cambiar el system")
    tocar("Cambiar el system", 2.5); tocar("Copiar el original", .3)
    # «Deshacer» dura poco a la vista: primero se busca, y se mira lo demás después de tocarlo.
    ns = [n for n in pantalla() if n.get("text") == "Deshacer"]; hay = guardado(MIO) or ""
    if LISTA not in hay: falla(f"no copió el original: {hay[:80]}")
    if ns: a, b, c, d = map(int, re.findall(r"\d+", ns[0].get("bounds"))); sh(f"input tap {(a + c) // 2} {(b + d) // 2}"); time.sleep(1.5); igual("deshacer", guardado(MIO), SUYO + " Y saluda.")
    else: falla("no salió Deshacer")
    foto("deshecho")
    if "«Cambiar el system»" not in textos(): atras(1.5) if teclado() else None
    tocar("Original", 1.5); atras(2); t = textos(); print("de vuelta en el panel:", t)
    if "«Cambiar el system»" in t or not any("en el celular" in x for x in t): falla("con el original, el panel sigue como con el suyo")
    campo(); sh("input text hola"); time.sleep(1); tocar("Enviar", 4); espera(); r = llego()
    if LISTA not in r or CUIDA not in r or SUYO in r: falla("no volvió al original")
    def otra_vez(cambio=""):
        """Cierra la app, le toca algo por dentro si hace falta, y vuelve a la pantalla."""
        sh("input keyevent HOME"); time.sleep(2); sh(f"am force-stop {P}"); time.sleep(1)
        if cambio: print(sh(cambio))
        volver(8)
        if "«Ajustes»" not in textos(): tocar("Inicio", 2.5)
        tocar("Ajustes", 2.5); buscar_fila("System de Luna"); tocar("System de Luna", 2)
        if "Copiar el original" not in textos(): tocar("El mío", 2)
    otra_vez(); ver("sigue_ahi", SUYO)
    # Uno larguísimo: entra hasta el tope, y ahí avisa.
    largo = ("abcdefghi " * 300)[:2990]
    otra_vez(f"sed -i 's|name=.{MIO}.>[^<]*<|name=\"{MIO}\">{largo}<|' /data/data/{P}/shared_prefs/{P}_preferences.xml"); foto("largo"); caja(abajo=True); sh("input keyevent 123"); sh("input text 'doce%sletras%sy%salgo%smas'"); time.sleep(2)
    igual("lo más largo que entra", len(guardado(MIO) or ""), 3000); foto("tope_escribe"); atras(1.5); ver("tope", "Hasta ahí cabe")
    tocar("Copiar el original", 7); foto("copiado")
    pantalla_chica(720, 1280, 320); otra_vez(); foto("chico"); caja(abajo=True); time.sleep(1); foto("chico_teclado"); sh("input text 'Listo.'"); time.sleep(1.5); foto("chico_escribe")
    print("al final quedó:", (guardado(MIO) or "")[-60:]); atras(2); sh("settings put system accelerometer_rotation 0; settings put system user_rotation 1"); time.sleep(5); foto("acostado", ancho=640); cierres("acostado")
    sh("settings put system user_rotation 0; wm size reset; wm density reset; settings put secure show_ime_with_hard_keyboard 0"); time.sleep(4)


def vinetas():
    """Una lista que Luna escribe con viñetas se puede tocar igual, su última cita no queda suelta, y le llega el párrafo de puros enlaces."""
    instalar(); con_sitio(); abrir(sitio.CASA + "/tororoi", 6); boton_de_luna(6)
    sh("setprop debug.luna.lenta 5"); tocar("Resúmemela en cortito", 6); vistos = []
    for i in range(20):
        t = textos(); vistos.append(t)
        if i in (2, 5, 8): foto(f"escribe{i}")
        if "«Copiar»" in t and "«Parar»" not in t: break
        time.sleep(1)
    for t in vistos:
        for x in t:
            if "[[" in x or "]]" in x or "Avilista" in x and "Consultado" not in x or x.strip() in ("*", "-", "•"): falla(f"se ve «{x}»")
    time.sleep(5); foto("listo"); t = textos(); print("vueltas:", len(vistos), t)
    for d in ("Es un ave chica que camina por el suelo del bosque.", "1", "2", "3", "Come insectos, larvas y lombrices."):
        if d not in t: falla(f"falta «{d}»")
    hay = json.loads(pagina("JSON.stringify([...document.querySelectorAll('mark.luna-marca')].map(m=>[m.dataset.luna,m.textContent]))", "tororoi")); print("marcas:", hay)
    igual("los puntos señalados", {n for n, _ in hay}, {"1", "2", "3"})
    antes = pagina("scrollY", "tororoi"); tocar("3", 3); print("de", antes, "a", pagina("scrollY", "tororoi")); foto("en_la_comida")
    r = [l.split("renglón: ")[1].strip() for l in sh("logcat -d -s prueba:I").splitlines() if "renglón: " in l]; print("lo que leyó:", r)
    if not any("lombrices" in x for x in r): falla("no le llegó lo que come")
    if any("Avilista" in x or x == "Notas" for x in r): falla("le llegaron las notas al pie")
    cierres("vinetas"); print("al seguir la charla:", pregunta_por_la_comida("sigue"))


def pregunta_por_la_comida(nombre):
    """Lo segundo que él preguntó, en la misma charla: Luna tiene que encontrarlo en lo que le llegó."""
    sh("logcat -c"); sh("setprop debug.luna.lenta 1"); campo(); sh("input text 'dime%sde%sque%sse%salimenta?'"); time.sleep(1)
    # Un emulador lento sigue escribiendo un rato: se manda cuando ya está todo.
    for _ in range(12):
        escrito = [t for t in textos() if t.endswith("alimenta?")]
        if escrito: break
        time.sleep(1)
    print("  escrito:", escrito or textos()[:30]); tocar("Enviar", 9); foto(nombre)
    hay = sh("logcat -d -s prueba:I"); van = re.findall(r"mensajes (\d+), página (\d+)", hay); dice = re.findall(r"comida: (.*)", hay)
    print("  mensajes y letras:", van, "| contesta:", dice)
    if not dice or "lombrices" not in dice[-1]: falla(f"{nombre}: no supo de qué se alimenta")
    if not van or int(van[-1][0]) < 4: falla(f"{nombre}: no le llegó la charla de antes")
    return dice[-1:] or None


def jocotoco():
    """La página que él mandó, en el Wikipedia del celular: un resumen y después «de qué se alimenta», con la sección cerrada y abierta."""
    COMO = """(()=>{const h=[...document.querySelectorAll('h2')].find(e=>/^Alimentaci/.test(e.textContent.trim()));if(!h)return 'no está el título';const e=[...document.querySelectorAll('p')].find(p=>/escarabajos/.test(p.textContent));return JSON.stringify({sitio:location.host,seVe:!!(e&&e.offsetHeight)})})()"""
    for vez, abierta in (("cerrada", False), ("abierta", True)):
        instalar(); abrir("https://es.wikipedia.org/wiki/Grallaria_ridgelyi", 14)
        if ('"seVe":true' in str(pagina(COMO, "Grallaria"))) != abierta: pagina("""(()=>{const h=[...document.querySelectorAll('h2')].find(e=>/^Alimentaci/.test(e.textContent.trim()));(h.closest('.mw-heading,.section-heading')||h).click()})()""", "Grallaria"); time.sleep(2)
        print(vez, pagina(COMO, "Grallaria")); boton_de_luna(6); tocar("Resúmemela en cortito", 12); foto(f"{vez}_resumen"); print(vez, pregunta_por_la_comida(f"{vez}_sigue")); cierres(vez); tocar("Cerrar", 2, obligado=False)


def larga():
    """Una página que no cabe y una charla larga: lo que se suelta es lo más viejo que se dijo, nunca la página."""
    sh("setprop debug.luna.contexto 4096"); instalar(); abrir("https://es.m.wikipedia.org/wiki/Vultur_gryphus", 12); boton_de_luna(6); tocar("Resúmemela en cortito", 12)
    for i in range(5): sh("setprop debug.luna.lenta 1"); campo(); sh("input text 'y%sque%smas?'"); time.sleep(1); tocar("Enviar", 22)
    van = [tuple(map(int, x)) for x in re.findall(r"mensajes (\d+), página (\d+) letras, charla (\d+)", sh("logcat -d -s prueba:I"))]; print("mensajes, página, charla:", van); foto("larga")
    if len(van) < 6: falla("no contestó las seis")
    for m, p, c in van:
        if p < 7000 or p + c > (4096 - 1400) * 3 + 3000 + 1600: falla(f"no cabe: {m} mensajes, página {p}, charla {c}")
    if van and van[-1][0] >= 10: falla("no soltó nada de la charla, y no probé lo que quería")
    cierres("larga")


def halley():
    """Cómo le llega a Luna una página de verdad con ficha lateral, exponentes y llamadas de nota."""
    instalar(); abrir("https://es.m.wikipedia.org/wiki/1P/Halley", 14); foto("halley")
    print("FICHA", pagina("""(()=>{const f=document.querySelector('.infobox,table[class*=ficha]');if(!f)return 'no hay ficha';const c=f.cloneNode(true);c.querySelectorAll('style,script,img,svg').forEach(e=>e.remove());c.querySelectorAll('*').forEach(e=>[...e.attributes].forEach(a=>{if(!/^(class|scope|colspan)$/.test(a.name))e.removeAttribute(a.name)}));return f.parentElement.className+' | '+c.outerHTML.replace(/\\s+/g,' ').slice(0,9000)})()""", "Halley"))
    print("ELEVADOS", pagina("""JSON.stringify([...document.querySelectorAll('sup,sub')].map(e=>e.className+'|'+e.previousSibling?.textContent?.slice(-12)+'|'+e.textContent).slice(0,60))""", "Halley"))
    boton_de_luna(6); tocar("Resúmemela en cortito", 12); foto("halley_luna")
    # Al pedirle algo a Luna, el lector queda puesto en la página: se le pide otra vez lo mismo que se le mandó.
    print("LECTOR", pagina("""(()=>{const a=new Readability(document.cloneNode(true)).parse();if(!a)return 'nada';const b=new DOMParser().parseFromString(a.content,'text/html').body;b.querySelectorAll('p,li,h1,h2,h3,h4,h5,h6,tr,dt,dd,blockquote,figure,figcaption,pre,div,section,br').forEach(e=>e.before('\\n'));b.querySelectorAll('td,th').forEach(e=>e.before(' '));return b.textContent.replace(/\\s*\\n\\s*/g,'\\n').trim().slice(0,12000)})()""", "Halley"))


def como_va(paso, desde=[0.0]):
    """Qué notó Android en este paso: si la app dejó de contestar, si se cerró, si faltó memoria, cuánto ocupa."""
    van = [l for l in sh("logcat -d -b events -v brief").splitlines() if re.search(r"am_(anr|crash|proc_died|kill|low_memory|mem_factor)|killinfo|lmk", l) and re.search(P + "|webview|low_memory|lowmem|killinfo", l)]
    raros = [l for l in sh("logcat -d -v brief Choreographer:I OpenGLRenderer:I ActivityManager:W EBWebViewClient:E chromium:E AndroidRuntime:E libc:F DEBUG:F lowmemorykiller:I LunaWeb:V '*:S'").splitlines() if re.search(r"Skipped|Davey|ANR|renderer|lowmem|Kill|FATAL|Exception|LunaWeb", l)]
    mem = sh(f"dumpsys meminfo {P}"); cifras = {k: int(v) // 1024 for k, v in re.findall(r"^\s+(Java Heap|Native Heap|Graphics|TOTAL PSS|TOTAL):?\s+(\d+)", mem, re.M)}
    libre = re.findall(r"MemAvailable:\s+(\d+)", sh("cat /proc/meminfo")); pid = sh(f"pidof {P}").strip()
    print(f"== {paso} | pid {pid} | {cifras} MB | libre {int(libre[0]) // 1024 if libre else '?'} MB")
    for l in van[-12:]: print("   aviso:", l[:260])
    saltos = [int(x) for l in raros for x in re.findall(r"Skipped (\d+) frames", l)]
    if saltos: print("   cuadros perdidos:", saltos[-20:], "el peor,", max(saltos) * 16, "ms")
    for l in [l for l in raros if "Skipped" not in l][-12:]: print("   ", l[:240])
    sh("logcat -b events -c"); sh("logcat -c")
    return van


def salidas():
    """Por qué se cerró antes, contado por Android."""
    if API >= 30: print("SALIDAS\n" + "\n".join(l.strip()[:300] for l in sh(f"dumpsys activity exit-info {P}").splitlines() if re.search(r"timestamp|reason|description|importance|pss", l))[:4000])


def alabrir():
    """Los primeros segundos en un celular modesto: recién instalada, sin red, con la app de Luna y vuelta a abrir."""
    def abre(paso, toca=True, seg=45):
        sh("logcat -b events -c"); sh("logcat -c"); t0 = time.time(); pid0 = None
        print("\n#", paso, sh(f"am start -W -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n {P}/info.plateaukao.einkbro.activity.BrowserActivity", t=90).strip().replace("\n", " | ")[-160:])
        if toca: sh(f"input tap {W // 2} {H // 5}")
        while time.time() - t0 < seg:
            pid = sh(f"pidof {P}").strip(); pid0 = pid0 or pid
            m = {k: int(v) // 1024 for k, v in re.findall(r"^\s+(Java Heap|Native Heap|Graphics|TOTAL PSS):?\s+(\d+)", sh(f"dumpsys meminfo {P}"), re.M)}; libre = re.findall(r"MemAvailable:\s+(\d+)", sh("cat /proc/meminfo"))
            hilos = " ".join(l.split()[-1] + "=" + l.split()[0] for l in sh(f"top -H -b -n 1 -p {pid} -o %CPU,CMDLINE,THREAD 2>/dev/null | tail -n +6 | head -4").splitlines() if len(l.split()) > 1) if pid else ""
            print(f"  {time.time() - t0:5.1f} s | pid {pid} | {m} | libre {int(libre[0]) // 1024 if libre else '?'} | {hilos}")
            if pid != pid0: falla(f"{paso}: la app se cerró"); pid0 = pid
            time.sleep(1.5)
        foto("al_" + re.sub(r"\W", "_", paso)); como_va(paso); cierres(paso); print("  se ve:", textos()[:8])
    sh("settings put secure show_ime_with_hard_keyboard 0"); print(sh("dumpsys webviewupdate | grep -iE 'current|valid'").strip()[:900])
    for i in range(20):
        if "Success" in adb("install", "-r", "-g", APK, t=200): break
        time.sleep(4)
    abre("recién instalada"); sh(f"am force-stop {P}"); time.sleep(2); abre("otra vez", seg=25)
    print(adb("install", "-r", LUNA).strip()); sh(f"am force-stop {P}"); time.sleep(2); abre("con la app de Luna", seg=25)
    sh(f"pm clear {P}"); sh("svc wifi disable; svc data disable"); time.sleep(4); abre("de cero y sin internet", seg=30)
    salidas()


def basevieja():
    """Lo de su A03s: hubo dos APK con la base en la versión 15 y tablas distintas, y al poner los nuevos encima se cerraba al abrir."""
    global APK
    print(adb("root").strip()); time.sleep(5); carpeta = os.path.dirname(APK); nuevo, APK = APK, os.path.join(carpeta, "vieja.apk"); instalar(False)
    ver_n = lambda: sh(f"dumpsys package {P} | grep versionName").strip(); d = f"/data/data/{P}/databases/einkbro_db"; q = lambda c: sh(f'sqlite3 {d} "{c}"').strip()
    abre = lambda t: (print(sh(f"am start -W -n {P}/info.plateaukao.einkbro.activity.BrowserActivity", t=90).strip().replace("\n", " | ")), time.sleep(t))
    pestanas = lambda: len(json.loads(__import__("html").unescape(re.search('sp_saved_album_info">(.*?)</string', sh(f"cat /data/data/{P}/shared_prefs/{P}_preferences.xml"), re.S)[1])))
    print("la de en medio:", ver_n()); abrir("https://es.m.wikipedia.org/wiki/Vultur_gryphus"); tocar("Menú", 2); tocar("Favorita", 1.5, obligado=False); atras(); del_menu("Guardar para después"); time.sleep(3); abrir("https://es.m.wikipedia.org/wiki/Trochilidae")
    sh("input keyevent HOME"); time.sleep(4); sh(f"am force-stop {P}"); time.sleep(1)
    print(q("""insert into domain_configuration values('localhost','{\\"domain\\":\\"localhost\\",\\"blackFontStyle\\":true}')""")); antes = base("antes"); antes["pestañas"] = pestanas(); huella = q("select identity_hash from room_master_table"); print("huella:", huella); p0 = preferencias()
    if "translation_cache" in antes["tablas"] or antes["version"] != ["15"] or huella != "04e76da24a275283034f7847600d8b73": falla("esta no es la base de su A03s")
    print("0.1.67 encima:", adb("install", "-r", os.path.join(carpeta, "media.apk"), t=180).strip(), ver_n()); adb("logcat", "-b", "crash", "-c"); abre(15); c = adb("logcat", "-b", "crash", "-d"); adb("logcat", "-b", "crash", "-c")
    print("así se cerraba:", "Room cannot verify the data integrity" in c, "| sigue viva:", sh(f"pidof {P}").strip()); foto("bv_cerrada")
    if "Room cannot verify" not in c: falla("con la 0.1.67 no se cerró: la prueba no repite lo de su A03s")
    print("la nueva encima:", adb("install", "-r", nuevo, t=180).strip(), ver_n()); sh(f"am force-stop {P}"); abre(20); foto("bv_abierta"); cierres("al abrir la nueva")
    despues = base("después"); despues["pestañas"] = pestanas(); print("huella:", q("select identity_hash from room_master_table")); p1 = preferencias(); print("ajustes que cambiaron:", {k: (v[:60], p1.get(k, "")[:60]) for k, v in p0.items() if p1.get(k) != v})
    if "translation_cache" not in despues["tablas"]: falla("la base sigue sin la tabla del traductor")
    for k, v in antes.items():
        if k not in ("version", "tablas", "ajustes", "otras bases") and int(despues.get(k, 0)) < int(v): falla(f"{k}: había {v} y quedan {despues.get(k)}")
    abre(3); sh(f"am force-stop {P}"); time.sleep(2); abre(12); cierres("al abrirla otra vez"); print("textos:", textos()[:10]); r = sh("cat '/sdcard/Download/Luna Web se cerró.txt' 2>&1").strip(); print(r[:1500])
    if "Luna Web 0" in r: falla("dejó un rastro de los cierres de antes")
    abrir("https://en.m.wikipedia.org/wiki/Hummingbird", 10); del_menu("Traducir", 14); foto("bv_traducida"); print("traducciones guardadas:", q("select count(*) from translation_cache")); cierres("al traducir")


def sinservicios():
    """Los servicios de Google se caen mientras la app abre: a la app no le tiene que pasar nada."""
    print(adb("root").strip()); time.sleep(5); instalar(); sh("logcat -b events -c")
    for i, espera in enumerate((2, 4, 6, 8, 10)):
        sh(f"am force-stop {P}"); time.sleep(2); sh(f"am start -n {P}/info.plateaukao.einkbro.activity.BrowserActivity"); time.sleep(espera); mio = sh(f"pidof {P}").strip()
        for _ in range(5): sh("for x in $(pidof com.google.android.gms.persistent com.google.android.gms); do kill -9 $x; done"); time.sleep(1.2)
        sigue = sh(f"pidof {P}").strip(); print(f"a los {espera} s:", mio, "->", sigue)
        if not mio or sigue != mio: falla(f"se cerró con los servicios de Google, a los {espera} s")
    print(sh(f"logcat -d -b events -v brief | grep -E 'am_kill|am_proc_died' | grep {P}").strip()[:1500]); foto("sinservicios"); cierres("sin los servicios")


def quienpide():
    """Quién le habla a los servicios de Google cuando la app abre."""
    print(adb("root").strip()); time.sleep(5); instalar()
    for vuelta in range(2):
        sh(f"am force-stop {P}"); time.sleep(2); sh("am trace-ipc start"); sh(f"am start -W -n {P}/info.plateaukao.einkbro.activity.BrowserActivity", t=90)
        for _ in range(8): time.sleep(2); print("  unida a:", sorted(set(re.findall(r"com\.google\S+", "\n".join(l for l in sh("dumpsys activity providers").splitlines() if P in l and "->" in l))))[:6], "|", sh(f"dumpsys activity providers com.google.android.gms/.fonts.provider.FontsProvider | grep -E '{P}|->' | head -5").strip()[:300])
        sh("am trace-ipc stop --dump-file /data/local/tmp/ipc.txt", t=60); x = sh("cat /data/local/tmp/ipc.txt"); i = x.find(P); print("IPC", len(x), i); trozo = x[i:]
        partes = re.split(r"\n(?=Count: )", trozo); print("pilas:", len(partes)); n = 0
        for q in partes:
            if re.search(r"(?i)font|acquire.*provider|getContentProvider", q) and n < 14: n += 1; print("----\n" + q[:1900])


def rastro():
    """Se cierra sola de dos maneras, y al volver a abrirla deja en Descargas por qué, sin nada de lo que se leía."""
    print(adb("root").strip()); time.sleep(5); instalar(); abrir("https://es.wikipedia.org/wiki/Vultur_gryphus", 12)
    leer = lambda: sh("cat '/sdcard/Download/Luna Web se cerró.txt' 2>&1").strip()
    abre = lambda t=10: (sh(f"am start -W -n {P}/info.plateaukao.einkbro.activity.BrowserActivity"), time.sleep(t))
    if "Luna Web 0" in leer(): falla("dejó un rastro sin haberse cerrado")
    adb("logcat", "-b", "crash", "-c"); sh(f"am crash $(pidof {P})"); time.sleep(4); print("sin abrir:", leer()[:200]); abre(); r = leer(); print("--- código\n" + r[:2500])
    if "Fallo del código" not in r or "android.app" not in r: falla("no dejó el rastro de un fallo del código")
    print("vuelve con:", textos()[:6]); sh(f"kill -SEGV $(pidof {P})"); time.sleep(8); abre(); r = leer(); print("--- motor\n" + r[:3500])
    if "SIGSEGV" not in r or ".so" not in r: falla("no dejó el rastro de un fallo del motor")
    if re.search(r"https?://|gryphus|wikipedia", r): falla("el rastro cuenta lo que se leía")
    if len(sh("ls /sdcard/Download | grep -c 'se cerr'").strip()) and sh("ls /sdcard/Download | grep -c 'se cerr'").strip() != "1": falla("dejó más de un archivo")
    sh(f"am force-stop {P}"); time.sleep(2); abre(8); foto("rastro")
    if leer() != r: falla("cerrarla a propósito cambió el rastro")
    adb("logcat", "-b", "crash", "-c")  # los dos cierres fueron a propósito


def flojo():
    """Un celular modesto, como su A03s: lo de todos los días, mirando si se traba o se cierra."""
    print(sh("dumpsys webviewupdate | grep -i current").strip()); sh("logcat -b events -c"); instalar(); como_va("recién puesta"); foto("flojo_inicio")
    hoy = time.time(); tocar("Busca o escribe una web", 0, obligado=False); print("textos", textos()[:12], round(time.time() - hoy, 1)); foto("flojo_buscar"); como_va("al tocar la búsqueda"); atras(2)
    for nombre, url in (("wikipedia", "https://es.wikipedia.org/wiki/Ecuador"), ("google", "https://www.google.com/search?q=colibr%C3%AD+de+ecuador"), ("comercio", "https://www.elcomercio.com/"), ("universo", "https://www.eluniverso.com/"), ("accuweather", "https://www.accuweather.com/es/ec/cuenca/127869/weather-forecast/127869")):
        abrir(url, 16); foto("flojo_" + nombre); como_va(nombre)
        for _ in range(4): sh(f"input swipe {W//2} {H*3//4} {W//2} {H//4} 200"); time.sleep(.6)
        time.sleep(3); como_va(nombre + ", al bajar")
    abrir("https://es.wikipedia.org/wiki/Vultur_gryphus", 14); boton_de_luna(8); foto("flojo_luna"); como_va("Luna abierta"); tocar("Resúmemela en cortito", 20, obligado=False); foto("flojo_resumen"); como_va("Luna resumió"); tocar("Cerrar", 3, obligado=False)
    for i in range(3): sh("input keyevent HOME"); time.sleep(4); sh(f"am start -W -n {P}/info.plateaukao.einkbro.activity.BrowserActivity"); time.sleep(6)
    como_va("salir y volver"); foto("flojo_volver")
    sh(f"am force-stop {P}"); time.sleep(3); print(sh(f"am start -W -n {P}/info.plateaukao.einkbro.activity.BrowserActivity").strip().replace("\n", " | ")); time.sleep(12); como_va("cerrada y abierta otra vez"); foto("flojo_otra_vez")
    salidas(); cierres("flojo")


def sinmemoria():
    """Android le quita la memoria a la página: la app tiene que seguir viva y volver a cargarla."""
    print(adb("root").strip()); time.sleep(5); instalar(); hojas = lambda: [l.split()[1] for l in sh("ps -A -o USER,PID,NAME").splitlines() if "sandboxed_process" in l]
    def matar(paso, espera=9):
        antes = sh(f"pidof {P}").strip(); van = hojas(); print(paso, "| procesos de página:", van)
        for p in van: sh(f"kill -9 {p}")
        time.sleep(espera); ahora = sh(f"pidof {P}").strip(); foto("mem_" + re.sub(r"\W", "_", paso)); como_va(paso); print("   se ve:", textos()[:14], "| página:", pagina("location.href + ' ' + document.body.innerText.length"))
        if antes != ahora: falla(f"{paso}: la app se cerró ({antes} → {ahora})")
        cierres(paso)
    matar("en el inicio")
    abrir("https://es.wikipedia.org/wiki/Vultur_gryphus", 12); matar("con una página")
    abrir("https://es.wikipedia.org/wiki/Grallaria_ridgelyi", 12); abrir("https://es.wikipedia.org/wiki/Ecuador", 12); matar("con tres pestañas"); time.sleep(12)
    boton_de_luna(6); tocar("Resúmemela en cortito", 2, obligado=False); matar("con Luna contestando"); tocar("Cerrar", 2, obligado=False)
    sh("input keyevent HOME"); time.sleep(3); matar("desde afuera"); sh(f"am start -W -n {P}/info.plateaukao.einkbro.activity.BrowserActivity"); time.sleep(12); foto("mem_volver"); como_va("al volver"); print("   se ve:", textos()[:14], "| página:", pagina("location.href + ' ' + document.body.innerText.length"))
    salidas(); cierres("sinmemoria")


globals()[PARTE]()
cierres("el final")
print("\n=== " + PARTE + ": " + ("todo bien" if not fallas else "fallas: " + "; ".join(fallas)))
sys.exit(1 if fallas else 0)
