// node leer.js <url> <assets>: el texto de una página, sacado como lo saca el navegador.
const { JSDOM } = require('jsdom'); const fs = require('fs');
(async () => {
  const [, , url, assets] = process.argv;
  const html = await (await fetch(url, { headers: { 'User-Agent': 'Mozilla/5.0 (Linux; Android 15) prueba-de-lectura' } })).text();
  const w = new JSDOM(html, { url, runScripts: 'outside-only' }).window;
  for (const f of ['MozReadability.js', 'luna_texto.js']) w.eval(fs.readFileSync(assets + '/' + f, 'utf8') + (f[0] === 'M' ? ';window.Readability=Readability' : ''));
  process.stdout.write(w.eval(`(function () {
    var d = document.cloneNode(true); d.querySelectorAll('.mw-editsection,.wikidata-link').forEach(function (e) { e.remove(); });
    lunaSinNotas(d); lunaFrases(d);
    var a = new Readability(d).parse();
    var b = new DOMParser().parseFromString(a.content, 'text/html').body; lunaTitulos(b, document.body);
    return document.title + '\\n' + a.title + '\\n' + lunaRenglones(b);
  })()`));
})();
