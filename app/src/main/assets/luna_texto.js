// Cómo se escribe en texto corrido lo que va elevado o abajito: 10<sup>14</sup> es
// 10¹⁴ y no 1014. Las llamadas de nota, como [1], no se leen: devuelve vacío.
function lunaElevado(e) {
  var t = e.textContent.replace(/[\s\u200b]+/g, ' ').trim(), arriba = e.tagName === 'SUP';
  var antes = (e.previousSibling ? e.previousSibling.textContent : '').trim();
  if (!t) return '';
  if (arriba) {
    if (/^(\[[^\]]{1,30}\][\s,]*)+$/.test(t) || e.matches('.reference,[role="doc-noteref"]')) return '';
    if (t.length < 7 && e.querySelector('a[href*="#"]')) return '';
    if (/^\d{1,3}(\s?[,;–-]\s?\d{1,3})+$/.test(t) && /(\p{L}{3}|[.,;:)»”"])$/u.test(antes)) return '';
  }
  var formula = /[\p{L}\p{N})\]]$/u.test(antes);
  var de = '0123456789+-−–=()' + (formula && t.length < 4 ? 'nix' : '');
  var a = Array.from(arriba ? '⁰¹²³⁴⁵⁶⁷⁸⁹⁺⁻⁻⁻⁼⁽⁾ⁿⁱˣ' : '₀₁₂₃₄₅₆₇₈₉₊₋₋₋₌₍₎ₙᵢₓ');
  var junto = Array.from(t.replace(/ /g, ''));
  if (junto.every(function (c) { return de.indexOf(c) >= 0; })) return junto.map(function (c) { return a[de.indexOf(c)]; }).join('');
  // Los que no tienen letra propia, como 10^(14,5). «1er», «3a» o «5h» se quedan como están.
  if (formula && /[\d+\-−=/*]/.test(t) && !/\p{L}{2}/u.test(t)) return (arriba ? '^(' : '_(') + t + ')';
  return t;
}

// El texto de [raiz] con cada bloque en su renglón, y las fichas con su etiqueta
// al lado: «Masa: 2,2 × 10¹⁴ kg». Cambia [raiz], así que se le pasa una copia.
function lunaRenglones(raiz) {
  var paseo = document.createTreeWalker(raiz, NodeFilter.SHOW_TEXT), n;
  while ((n = paseo.nextNode())) if (!n.parentElement || !n.parentElement.closest('pre')) n.data = n.data.replace(/\s+/g, ' ');
  raiz.querySelectorAll('sup,sub').forEach(function (e) { e.replaceWith(lunaElevado(e)); });
  raiz.querySelectorAll('p,li,h1,h2,h3,h4,h5,h6,tr,dt,dd,blockquote,figure,figcaption,pre,div,section,br').forEach(function (e) { e.before('\n'); e.after('\n'); });
  raiz.querySelectorAll('td,th').forEach(function (e) {
    var antes = e.previousElementSibling, ficha = antes && antes.tagName === 'TH' && e.tagName === 'TD' && e.parentElement.children.length === 2;
    if (antes) e.before(ficha && antes.textContent.trim() && e.textContent.trim() ? '\u0001' : '\u0002');
  });
  return raiz.textContent.replace(/\s*\u0002\s*/g, ' ').replace(/\s*:?\s*\u0001\s*/g, ': ').replace(/\s*\n\s*/g, '\n').trim();
}

// Lo que no es de leer: las notas al pie son de dónde salió cada dato, y Luna las tomaba por contenido.
function lunaSinNotas(raiz) {
  raiz.querySelectorAll('ol.references,.mw-references-wrap,[role="doc-endnotes"]').forEach(function (e) { e.remove(); });
}

// El modo lectura bota los párrafos con muchos enlaces, creyendo que son un menú: «Se alimenta de escarabajos,
// hormigas y lombrices», con un enlace en cada bicho. En una frase de verdad, el enlace pasa a ser texto común.
function lunaFrases(raiz) {
  raiz.querySelectorAll('p,li,dd,blockquote,div').forEach(function (e) {
    var enlaces = e.querySelectorAll('a');
    if (!enlaces.length || e.querySelector('p,li,div,table,ul,ol,h1,h2,h3,h4,h5,h6,button,input')) return;
    var t = e.textContent.replace(/\[[^\]]{1,9}\]/g, '').replace(/\s+/g, ' ').trim(), sin = t;
    if (t.length < 40 || !/[.!?…][»”")]?$/.test(t)) return;
    enlaces.forEach(function (a) { sin = sin.replace(a.textContent.replace(/\s+/g, ' ').trim(), ''); });
    if ((sin.match(/\p{L}{2,}/gu) || []).length < 3) return;
    enlaces.forEach(function (a) { if (!a.querySelector('img,sup')) a.replaceWith(a.textContent); });
  });
}

// Un título sin nada debajo hace que Luna invente lo que falta. Se busca en la página lo que iba ahí, y si no
// hay nada que leer, el título se va.
function lunaTitulos(raiz, pagina) {
  var TITULOS = 'h1,h2,h3,h4,h5,h6';
  function llano(t) { return t.replace(/\[[^\]]*\]/g, '').replace(/\s+/g, ' ').trim().toLowerCase(); }
  function debajo(titulos, i, fin) {
    var r = titulos[i].ownerDocument.createRange();
    r.setStartAfter(titulos[i]);
    if (titulos[i + 1]) r.setEndBefore(titulos[i + 1]); else r.setEnd(fin, fin.childNodes.length);
    return r;
  }
  var suyos = Array.from(raiz.querySelectorAll(TITULOS)), todos = pagina ? Array.from(pagina.querySelectorAll(TITULOS)) : [];
  suyos.map(function (h, i) {
    return !debajo(suyos, i, raiz).toString().trim() && !(suyos[i + 1] && suyos[i + 1].tagName > h.tagName);
  }).forEach(function (vacio, i) {
    if (!vacio) return;
    var h = suyos[i], k = todos.findIndex(function (t) { return llano(t.textContent) === llano(h.textContent); }), t = '';
    if (k >= 0) {
      var caja = h.ownerDocument.createElement('div');
      caja.appendChild(debajo(todos, k, pagina).cloneContents());
      caja.querySelectorAll('script,style,noscript,template,nav,footer,button,select,textarea,figure,table,.mw-editsection,.wikidata-link,.luna-numero').forEach(function (e) { e.remove(); });
      lunaSinNotas(caja);
      t = lunaRenglones(caja).slice(0, 3000);
    }
    if (!/\p{L}{3}[^\n]{20,}[.!?…]/u.test(t)) { h.remove(); return; }
    t.split('\n').reverse().forEach(function (linea) { var p = h.ownerDocument.createElement('p'); p.textContent = linea; h.after(p); });
  });
}
