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
