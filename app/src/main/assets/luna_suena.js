// Vive en cada cuadro de la página: encuentra el video o la música que suena, lo cuenta y obedece.
(function () {
  'use strict';
  var puente = window.lunaSuena;
  if (!puente || window.__lunaSuena) return;
  var quien = Math.random().toString(36).slice(2), arriba = window === window.top;
  var conocidos = [], sueltos = new WeakSet(), sonaron = new WeakSet();
  var actual = null, hijo = null, avisado = 'nada', ficha = null, manejadores = {};

  function decir(o) {
    o.quien = quien;
    var t = JSON.stringify(o);
    try { if (puente.postMessage) puente.postMessage(t); else puente.dice(t); } catch (e) {}
  }

  // El WebView no trae navigator.mediaSession: con esto los sitios cuentan su título, su portada y sus botones.
  if (!('mediaSession' in navigator)) {
    window.MediaMetadata = window.MediaMetadata || function (d) { Object.assign(this, { title: '', artist: '', album: '', artwork: [] }, d); };
    try {
      Object.defineProperty(navigator, 'mediaSession', { configurable: true, value: {
        playbackState: 'none', setPositionState: function () {}, setCameraActive: function () {}, setMicrophoneActive: function () {},
        setActionHandler: function (que, hacer) { if (hacer) manejadores[que] = hacer; else delete manejadores[que]; contar(); },
        get metadata() { return ficha; }, set metadata(m) { ficha = m; contar(); },
      } });
    } catch (e) {}
  }

  function fuerte(v) { return v.muted || !v.volume ? 0 : 1; }
  // Los sonidos cortitos de los botones no cuentan; una transmisión en vivo no tiene fin.
  function largo(v) { return isFinite(v.duration) ? v.duration >= 5 : v.readyState > 0; }
  function area(v) { return (v.offsetWidth || 0) * (v.offsetHeight || 0); }

  // Entre una canción y la que sigue, el reproductor queda vacío un momento: hasta pasado un rato no se da por acabado.
  var HUECO = 30000, sonaba = false, seCallo = 0, mirarLuego = 0;
  function enElHueco() { return sonaba || Date.now() - seCallo < HUECO; }

  function elegir() {
    var todos = conocidos.slice();
    [].forEach.call(document.querySelectorAll('video,audio'), function (v) { if (todos.indexOf(v) < 0) todos.push(v); });
    var suenan = todos.filter(function (v) {
      if (v.paused || v.ended || v.readyState < 2 || !largo(v)) return false;
      if (fuerte(v)) sonaron.add(v);
      return sonaron.has(v);
    });
    if (sonaba && !suenan.length) seCallo = Date.now();
    sonaba = suenan.length > 0;
    if (suenan.length) actual = suenan.sort(function (a, b) { return fuerte(b) - fuerte(a) || area(b) - area(a); })[0];
    // Sin nada que suene se queda el último, por si lo mandan a seguir; si la página lo quitó, ya no está.
    else if (actual && (actual.readyState < 1 || !actual.isConnected && !sueltos.has(actual))) {
      if (!enElHueco()) actual = null;
      else if (!mirarLuego) mirarLuego = setTimeout(function () { mirarLuego = 0; contar(); }, HUECO + 200);
    }
    return actual;
  }

  /** La parte del video que tiene imagen, sin las franjas negras que le ponga su caja. */
  function cajaDe(v) {
    var b = v.getBoundingClientRect(), w = b.width, h = b.height;
    if (v.videoWidth && v.videoHeight && w && h && getComputedStyle(v).objectFit === 'contain') {
      var r = v.videoWidth / v.videoHeight;
      if (w / h > r) w = h * r; else h = w / r;
    }
    return [b.left + (b.width - w) / 2, b.top + (b.height - h) / 2, w, h];
  }
  /** En partes de lo que se ve de la página: así no importa si está acercada. El alto sale del ancho,
      porque en la ventanita los WebView nuevos dicen que se ve menos alto del que hay. */
  function enPartes(c) {
    var p = window.visualViewport || { offsetLeft: 0, offsetTop: 0, width: innerWidth }, alto = innerHeight * p.width / innerWidth;
    return [(c[0] - p.offsetLeft) / p.width, (c[1] - p.offsetTop) / alto, c[2] / p.width, c[3] / alto].map(function (x) { return Math.round(x * 1e4) / 1e4; });
  }

  function portada(v) {
    var a = ficha && ficha.artwork && ficha.artwork.length && ficha.artwork[ficha.artwork.length - 1].src;
    var m = a || v.poster ? null : document.querySelector('meta[property="og:image"],meta[name="twitter:image"]');
    try { return new URL(a || v.poster || m && m.content || '', a || v.poster || m ? location.href : undefined).href; } catch (e) { return ''; }
  }

  function contar(forzar) {
    var v = elegir();
    if (!v || !sonaron.has(v)) {
      if (avisado !== 'nada') { avisado = 'nada'; decir({ nada: true }); }
      return;
    }
    var e = {
      suena: !v.paused && !v.ended, mudo: !fuerte(v), espera: !v.paused && v.readyState < 3,
      video: v.videoWidth > 0, ancho: v.videoWidth || 0, alto: v.videoHeight || 0,
      dura: isFinite(v.duration) ? Math.round(v.duration) : 0, paso: v.playbackRate,
      titulo: String(ficha && ficha.title || document.title || '').slice(0, 200), de: String(ficha && ficha.artist || '').slice(0, 120), foto: portada(v),
      sig: !!manejadores.nexttrack, ant: !!manejadores.previoustrack,
    };
    var c = e.video ? cajaDe(v) : null;
    if (arriba && c) e.caja = enPartes(c);
    var clave = JSON.stringify(e) + (arriba ? '' : c);
    if (forzar !== true && clave === avisado) return;
    avisado = clave;
    e.va = v.currentTime;
    decir(e);
    if (!arriba && c) parent.postMessage({ lunaCaja: c }, '*');
  }

  // ── Enterarse ──
  var CAMBIOS = ['playing', 'pause', 'ended', 'emptied', 'durationchange', 'ratechange', 'volumechange', 'resize', 'seeked', 'waiting'];
  function conocer(v) {
    if (!(v instanceof HTMLMediaElement) || conocidos.indexOf(v) >= 0) return;
    if (!v.isConnected) sueltos.add(v);
    conocidos.push(v);
    if (conocidos.length > 24) conocidos = conocidos.filter(function (x) { return !x.paused || x === actual || x === v; });
    CAMBIOS.forEach(function (que) { v.addEventListener(que, function () { setTimeout(contar, 60, que === 'seeked' || que === 'playing'); }); });
  }
  document.addEventListener('play', function (e) { conocer(e.target); }, true);
  document.addEventListener('playing', function (e) { conocer(e.target); setTimeout(contar, 60, true); }, true);
  // Los reproductores que no están en la página, o que viven en una pieza cerrada, solo se conocen al darles play.
  var tocar = HTMLMediaElement.prototype.play;
  HTMLMediaElement.prototype.play = function () { conocer(this); return tocar.apply(this, arguments); };

  // La página no se entera de que la escondieron mientras algo suena: si no, YouTube lo para.
  function suenaAqui() { return !!(actual && sonaron.has(actual) && (actual.isConnected || sueltos.has(actual) || enElHueco())); }
  ['visibilitychange', 'webkitvisibilitychange', 'blur'].forEach(function (que) {
    [window, document].forEach(function (donde) {
      donde.addEventListener(que, function (e) { if ((e.target === window || e.target === document) && suenaAqui()) e.stopImmediatePropagation(); }, true);
    });
  });
  [['hidden', false], ['visibilityState', 'visible'], ['webkitHidden', false], ['webkitVisibilityState', 'visible']].forEach(function (x) {
    var suyo = Object.getOwnPropertyDescriptor(Document.prototype, x[0]);
    if (suyo && suyo.get) try { Object.defineProperty(document, x[0], { configurable: true, get: function () { return suenaAqui() ? x[1] : suyo.get.call(document); } }); } catch (e) {}
  });

  // ── Dónde está el video ──
  function donde(c) { if (arriba) decir({ donde: enPartes(c) }); else parent.postMessage({ lunaCaja: c }, '*'); }
  function delHijo() {
    var f = hijo && [].filter.call(document.querySelectorAll('iframe,frame'), function (x) { return x.contentWindow === hijo.cual; })[0];
    if (!f) { hijo = null; return; }
    var r = f.getBoundingClientRect(), k = f.offsetWidth ? r.width / f.offsetWidth : 1, c = hijo.caja;
    donde([r.left + (f.clientLeft + c[0]) * k, r.top + (f.clientTop + c[1]) * k, c[2] * k, c[3] * k]);
  }
  addEventListener('message', function (e) {
    var c = e.data && e.data.lunaCaja;
    if (!Array.isArray(c) || c.length !== 4 || !c.every(function (x) { return typeof x === 'number' && isFinite(x); }) || e.source === window) return;
    e.stopImmediatePropagation();
    hijo = { cual: e.source, caja: c };
    delHijo();
  }, true);
  var luego = 0;
  function seMovio() { if (!luego && (actual || hijo)) luego = setTimeout(function () { luego = 0; contar(); delHijo(); }, 250); }
  addEventListener('scroll', seMovio, true);
  addEventListener('resize', seMovio);
  document.addEventListener('fullscreenchange', seMovio);
  addEventListener('pagehide', function () { if (avisado !== 'nada') { avisado = 'nada'; decir({ nada: true }); } });

  // ── Obedecer ──
  function mandar(que, dato) {
    if (que === 'contar') { contar(true); delHijo(); return; }
    var v = elegir(), suyo = manejadores[que];
    if (suyo && que !== 'play' && que !== 'pause') {
      try { suyo({ action: que, seekOffset: 10, seekTime: dato }); } catch (e) {}
    } else if (v) {
      if (que === 'play') { var p = v.play(); if (p && p.catch) p.catch(function () {}); }
      else if (que === 'pause') v.pause();
      else if (que === 'seekto') v.currentTime = dato;
      else if (que === 'seekbackward') v.currentTime = Math.max(0, v.currentTime - 10);
      else if (que === 'seekforward') v.currentTime = Math.min(isFinite(v.duration) ? v.duration : 1e9, v.currentTime + 10);
    }
    setTimeout(contar, 300, true);
  }
  if (puente.postMessage) puente.onmessage = function (e) { try { var o = JSON.parse(e.data); mandar(o.que, o.dato); } catch (x) {} };
  Object.defineProperty(window, '__lunaSuena', { value: { mandar: mandar } });
})();
