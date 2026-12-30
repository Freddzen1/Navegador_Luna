// Vive en cada cuadro de la página: encuentra el video o la música que suena, lo cuenta y obedece.
(() => {
  if (window.__lunaSuena) return;
  const arriba = window === top, puente = window.lunaSuena;
  const manejadores = {};
  let ficha = null, actual = null, avisado = '';

  // El WebView no trae navigator.mediaSession: con esto los sitios cuentan su título, su portada y sus botones.
  if (!('mediaSession' in navigator)) {
    window.MediaMetadata = window.MediaMetadata || function (d) { Object.assign(this, { title: '', artist: '', album: '', artwork: [] }, d); };
    const sesion = {
      playbackState: 'none', setPositionState() {}, setCameraActive() {}, setMicrophoneActive() {},
      setActionHandler(que, hacer) { if (hacer) manejadores[que] = hacer; else delete manejadores[que]; contar(); },
      get metadata() { return ficha; }, set metadata(m) { ficha = m; contar(); },
    };
    Object.defineProperty(navigator, 'mediaSession', { value: sesion, configurable: true });
  }

  // La página no se entera de que la escondieron: si no, YouTube para el video.
  for (const que of ['visibilitychange', 'webkitvisibilitychange', 'blur', 'pagehide', 'freeze'])
    for (const donde of [window, document]) donde.addEventListener(que, e => { if (e.target === window || e.target === document) { console.log('luna-tapa ' + que); e.stopImmediatePropagation(); } }, true);
  try { for (const [k, v] of [['hidden', false], ['visibilityState', 'visible'], ['webkitHidden', false], ['webkitVisibilityState', 'visible']]) Object.defineProperty(document, k, { get: () => v, configurable: true }); } catch (e) {}
  const pausar = HTMLMediaElement.prototype.pause;
  // Solo para enterarse de si la página para el video por su cuenta.
  let manda = false;
  HTMLMediaElement.prototype.pause = function () {
    if (!this.paused) console.log('luna-pausa ' + (manda ? 'botón: ' : 'página: ') + new Error().stack.split('\n').slice(3, 14).map(l => (l.match(/at ([^(]+)/) || [0, l])[1].trim()).join(' < ').slice(0, 700));
    return pausar.call(this);
  };

  const cuenta = v => v.muted || !v.volume ? 0 : 1;
  function elegir() {
    const todos = [...document.querySelectorAll('video,audio')].filter(v => !v.paused && !v.ended && v.readyState > 1);
    if (todos.length) actual = todos.sort((a, b) => cuenta(b) - cuenta(a) || b.offsetWidth * b.offsetHeight - a.offsetWidth * a.offsetHeight)[0];
    if (actual && !actual.isConnected && actual.paused) actual = null;
    return actual;
  }
  function estado() {
    const v = elegir();
    if (!v) return null;
    const b = v.getBoundingClientRect(), foto = ficha && ficha.artwork && [...ficha.artwork].pop();
    return {
      suena: !v.paused && !v.ended, mudo: !cuenta(v), video: v.videoWidth > 0, ancho: v.videoWidth, alto: v.videoHeight,
      dura: isFinite(v.duration) ? v.duration : 0, va: v.currentTime, paso: v.playbackRate,
      titulo: ficha && ficha.title || document.title, de: ficha && ficha.artist || '', foto: foto && new URL(foto.src, location.href).href || v.poster || '',
      caja: [b.left, b.top, b.width, b.height], botones: Object.keys(manejadores), sitio: location.host,
    };
  }
  function contar(forzar) {
    const e = estado(), clave = JSON.stringify(e && [e.suena, e.mudo, e.video, e.ancho, e.alto, Math.round(e.dura), e.titulo, e.de, e.foto, e.botones.join(), e.paso]);
    if (!forzar && clave === avisado) return;
    avisado = clave; puente.dice(JSON.stringify(e));
  }
  for (const que of ['play', 'playing', 'pause', 'ended', 'emptied', 'durationchange', 'ratechange', 'volumechange', 'resize', 'seeked'])
    document.addEventListener(que, e => { if (e.target instanceof HTMLMediaElement) { if (que === 'playing' || que === 'play') actual = actual && !actual.paused && cuenta(actual) > cuenta(e.target) ? actual : e.target; setTimeout(contar, 60, que === 'seeked'); } }, true);

  function mandar(que, dato) {
    const v = elegir(), suyo = manejadores[que];
    if (suyo && que !== 'play' && que !== 'pause') { suyo({ action: que, seekTime: dato, seekOffset: 10 }); return true; }
    if (!v) return false;
    if (que === 'play') v.play(); else if (que === 'pause') { manda = true; try { v.pause(); } finally { manda = false; } }
    else if (que === 'seekto') v.currentTime = dato;
    else if (que === 'seekbackward') v.currentTime -= 10; else if (que === 'seekforward') v.currentTime += 10;
    else return false;
    return true;
  }
  // Los cuadros de adentro (un video de YouTube puesto en otra página) reciben las órdenes por el de arriba.
  addEventListener('message', e => {
    const o = e.data && e.data.lunaOrden; if (!o || e.source !== parent) return;
    if (mandar(o.que, o.dato) === false) [...frames].forEach(f => f.postMessage(e.data, '*'));
  });
  window.__lunaSuena = {
    estado, contar,
    mandar(que, dato) {
      if (elegir()) return mandar(que, dato);
      [...frames].forEach(f => f.postMessage({ lunaOrden: { que, dato } }, '*'));
      return true;
    },
  };
})();
