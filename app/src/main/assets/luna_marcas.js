function (puntos) {
  // Busca en la página de dónde salió cada punto de Luna, lo pinta y le pone su
  // número. Devuelve los números que sí encontró.
  var CLASE = 'luna-marca';
  document.querySelectorAll('.luna-numero').forEach(function (e) { e.remove(); });
  document.querySelectorAll('.' + CLASE).forEach(function (e) {
    var padre = e.parentNode;
    while (e.firstChild) padre.insertBefore(e.firstChild, e);
    padre.removeChild(e);
    padre.normalize();
  });

  function plano(c) {
    var x = c.toLowerCase().normalize('NFD').replace(/[\u0300-\u036f]/g, '');
    return /[\p{L}\p{N}]/u.test(x) ? x.charAt(0) : ' ';
  }

  // Todo el texto que se ve, sin tildes ni signos, y de qué letra viene cada letra.
  var nodos = [], texto = '', de = [], frases = [], inicio = 0, bloque = null;
  function cerrar() { if (texto.length - inicio > 12) frases.push([inicio, texto.length]); inicio = texto.length; }
  function caja(e) {
    while (e && e !== document.body) {
      var d = getComputedStyle(e).display;
      if (d && d.indexOf('inline') !== 0 && d !== 'contents') return e;
      e = e.parentElement;
    }
    return e;
  }
  var paseo = document.createTreeWalker(document.body, NodeFilter.SHOW_TEXT, {
    acceptNode: function (n) {
      if (!n.data.trim()) return NodeFilter.FILTER_REJECT;
      var p = n.parentElement;
      if (!p || /^(SCRIPT|STYLE|NOSCRIPT|TEXTAREA|TEMPLATE|OPTION|BUTTON)$/.test(p.tagName)) return NodeFilter.FILTER_REJECT;
      if (p.closest('nav,header,footer,[aria-hidden="true"]') && !p.closest('article,main')) return NodeFilter.FILTER_REJECT;
      if (p.checkVisibility && !p.checkVisibility()) return NodeFilter.FILTER_REJECT;
      return NodeFilter.FILTER_ACCEPT;
    }
  });
  while (paseo.nextNode() && nodos.length < 6000) {
    var nodo = paseo.currentNode, k = nodos.push(nodo) - 1, b = caja(nodo.parentElement);
    if (b !== bloque) { cerrar(); if (texto && texto.slice(-1) !== ' ') { texto += ' '; de.push([k, 0]); inicio = texto.length; } bloque = b; }
    for (var i = 0; i < nodo.data.length; i++) {
      var c = nodo.data.charAt(i), x = plano(c);
      if (x !== ' ' || texto.slice(-1) !== ' ') { texto += x; de.push([k, i]); }
      if (/[.!?…]/.test(c) && /\s|$/.test(nodo.data.charAt(i + 1))) cerrar();
    }
  }
  cerrar();

  function limpio(t) { return Array.from(t || '').map(plano).join('').replace(/ +/g, ' ').trim(); }
  var VACIAS = ' para como este esta esto estos estas pero porque cuando donde desde hasta sobre entre tiene tienen puede pueden sus del los las una unos unas que con por mas muy son fue ser hay the and that with from this have which ';
  function claves(t) {
    return Array.from(new Set(limpio(t).split(' ').filter(function (p) { return (p.length > 3 || /\d/.test(p)) && VACIAS.indexOf(' ' + p + ' ') < 0; })));
  }
  function exacta(cita) {
    var q = limpio(cita), palabras = q.split(' ');
    for (var n = palabras.length; n >= 3; n--) {
      var trozo = palabras.slice(0, n).join(' ');
      if (trozo.length < 9) break;
      var i = (' ' + texto).indexOf(' ' + trozo);
      if (i >= 0) return [i, i + trozo.length];
    }
    return null;
  }
  function parecida(t) {
    var c = claves(t), mejor = null, nota = 0;
    if (c.length < 3) return null;
    frases.forEach(function (f) {
      if (f[1] - f[0] > 420) return;
      var s = ' ' + texto.slice(f[0], f[1]) + ' ', van = 0;
      c.forEach(function (p) { if (s.indexOf(' ' + p) >= 0 || (p.length > 5 && s.indexOf(' ' + p.slice(0, -2)) >= 0)) van++; });
      var suya = van / c.length - (f[1] - f[0]) / 6000;
      if (van >= 3 && suya > nota) { nota = suya; mejor = f; }
    });
    return nota >= .55 ? mejor : null;
  }

  var usados = [], hallados = [], cortes = {};
  puntos.forEach(function (p) {
    var r = exacta(p.cita) || parecida(p.texto + ' ' + (p.cita || ''));
    if (!r) return;
    var a = r[0], z = r[1];
    while (a < z && texto[a] === ' ') a++;
    while (z > a && texto[z - 1] === ' ') z--;
    if (z - a < 4 || usados.some(function (u) { return a < u[1] && z > u[0]; })) return;
    usados.push([a, z]);
    hallados.push(p.n);
    var d = de[a], h = de[z - 1];
    for (var k = d[0]; k <= h[0]; k++) {
      (cortes[k] = cortes[k] || []).push({
        desde: k === d[0] ? d[1] : 0, hasta: k === h[0] ? h[1] + 1 : nodos[k].data.length, n: p.n, fin: k === h[0]
      });
    }
  });

  // De atrás para adelante, para que partir un nodo no mueva los cortes que faltan.
  Object.keys(cortes).forEach(function (k) {
    cortes[k].sort(function (a, b) { return b.desde - a.desde; }).forEach(function (c) {
      var nodo = nodos[k];
      if (c.hasta < nodo.data.length) nodo.splitText(c.hasta);
      var medio = c.desde ? nodo.splitText(c.desde) : nodo;
      if (!medio.data.trim() && !c.fin) return;
      var marca = document.createElement('mark');
      marca.className = CLASE;
      marca.setAttribute('data-luna', c.n);
      marca.style.cssText = 'background:#dfd0ff!important;color:#241a38!important;border-radius:4px;padding:0 1px;transition:background .5s';
      medio.parentNode.insertBefore(marca, medio);
      marca.appendChild(medio);
      if (c.fin) {
        var num = document.createElement('span');
        num.className = 'luna-numero';
        num.textContent = c.n;
        num.style.cssText = 'display:inline-block;min-width:18px;height:18px;line-height:18px;border-radius:9px;background:#6a4bb0;color:#fff;font:700 12px/18px sans-serif;text-align:center;margin:0 3px;vertical-align:text-top;text-indent:0';
        marca.parentNode.insertBefore(num, marca.nextSibling);
      }
    });
  });

  window.__lunaIr = function (n) {
    var e = document.querySelector('.' + CLASE + '[data-luna="' + n + '"]');
    if (!e) return;
    e.scrollIntoView({ block: 'start', behavior: 'instant' });
    // Que quede en la parte de la página que el panel no tapa.
    window.scrollBy({ top: -window.innerHeight * .16, behavior: 'instant' });
    document.querySelectorAll('.' + CLASE + '[data-luna="' + n + '"]').forEach(function (m) {
      m.style.setProperty('background', '#b79bff', 'important');
      setTimeout(function () { m.style.setProperty('background', '#dfd0ff', 'important'); }, 700);
    });
  };
  return hallados;
}
