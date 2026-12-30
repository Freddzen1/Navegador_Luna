// Vive en cada cuadro de la página: encuentra el video o la música que suena, lo cuenta y obedece.
(() => {
  if (window.__lunaSuena) return;
  const arriba = window === top, puente = window.lunaSuena;
  const manejadores = {};
  let ficha = null, actual = null, cine = false, avisado = '';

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
  // Al achicarse, YouTube cree que su reproductor ya no se ve y lo para: en la ventanita, o con la app
  // escondida, solo pausa quien toca los botones.
  let manda = false, escondida = false;
  HTMLMediaElement.prototype.pause = function () {
    if (!this.paused) console.log('luna-pausa ' + ((cine || escondida) && !manda ? 'no: ' : 'sí: ') + new Error().stack.split('\n').slice(3, 14).map(l => (l.match(/at ([^(]+)/) || [0, l])[1].trim()).join(' < ').slice(0, 700));
    if ((cine || escondida) && !manda) return; return pausar.call(this);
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

  // Para la ventanita: que se vea solo el video, sin moverlo de su sitio en la página.
  function ponerCine(si, marco) {
    cine = si; const habia = document.getElementById('luna-cine'); if (habia) habia.remove();
    document.querySelectorAll('[data-luna-cine]').forEach(e => e.removeAttribute('data-luna-cine'));
    const v = marco || elegir();
    if (!si || !v) return !si;
    for (let e = v.parentElement; e; e = e.parentElement || e.getRootNode().host) e.setAttribute('data-luna-cine', 'camino');
    v.setAttribute('data-luna-cine', 'video');
    const s = document.createElement('style'); s.id = 'luna-cine';
    s.textContent = `[data-luna-cine=camino]{transform:none!important;filter:none!important;backdrop-filter:none!important;perspective:none!important;contain:none!important;container-type:normal!important;will-change:auto!important;clip-path:none!important;mask:none!important;overflow:visible!important;opacity:1!important;visibility:visible!important;z-index:2147483646!important;content-visibility:visible!important}
[data-luna-cine=video]{position:fixed!important;top:0!important;left:0!important;right:0!important;bottom:0!important;width:100vw!important;height:100vh!important;max-width:none!important;max-height:none!important;min-width:0!important;min-height:0!important;margin:0!important;padding:0!important;border:0!important;transform:none!important;object-fit:contain!important;background:#000!important;z-index:2147483647!important;opacity:1!important;visibility:visible!important}
html,body{background:#000!important;overflow:hidden!important}
[data-luna-cine=camino]>:not([data-luna-cine]){visibility:hidden!important}`;
    (document.head || document.documentElement).append(s);
    return true;
  }
  function mandar(que, dato) {
    if (que === 'escondida') { escondida = !!dato; return false; }
    if (que === 'cine') return ponerCine(!!dato);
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
    if (mandar(o.que, o.dato) === false || o.que === 'cine') [...frames].forEach(f => f.postMessage(e.data, '*'));
  });
  window.__lunaSuena = {
    estado, contar,
    mandar(que, dato) {
      if (que === 'escondida') mandar(que, dato); else if (elegir()) return mandar(que, dato);
      const marco = [...document.querySelectorAll('iframe')].sort((a, b) => b.offsetWidth * b.offsetHeight - a.offsetWidth * a.offsetHeight)[0];
      if (que === 'cine') ponerCine(!!dato, marco);
      [...frames].forEach(f => f.postMessage({ lunaOrden: { que, dato } }, '*'));
      return true;
    },
  };
})();
