(function () {
    // YouTube trae la lista de anuncios de cada video junto con el video. Se le
    // quita antes de que el reproductor la lea. Sin eval: su CSP no lo permite.
    if (window.top !== window && !/embed/.test(location.pathname)) return;
    if (!{{BRIDGE}}.isOn(document.location.href)) return;
    var CLAVES = ['adPlacements', 'adSlots', 'playerAds'];

    function quitar(o) {
        if (!o || typeof o !== 'object') return;
        CLAVES.forEach(function (k) { if (k in o) delete o[k]; });
    }

    function limpiar(o) {
        try {
            if (!o || typeof o !== 'object') return o;
            (Array.isArray(o) ? o.slice(0, 20) : [o]).forEach(function (x) {
                if (!x) return;
                quitar(x);
                quitar(x.playerResponse);
                if (Array.isArray(x.entries)) x.entries = x.entries.filter(function (e) {
                    var r = e && e.command && e.command.reelWatchEndpoint;
                    return !(r && r.adClientParams && r.adClientParams.isAd);
                });
            });
        } catch (e) { /* si cambió de forma, que el video siga igual */ }
        return o;
    }

    var parse = JSON.parse;
    JSON.parse = function () { return limpiar(parse.apply(this, arguments)); };

    var json = Response.prototype.json;
    Response.prototype.json = function () { return json.apply(this, arguments).then(limpiar); };

    var respuesta = limpiar(window.ytInitialPlayerResponse);
    Object.defineProperty(window, 'ytInitialPlayerResponse', {
        configurable: true,
        enumerable: true,
        get: function () { return respuesta; },
        set: function (v) { respuesta = limpiar(v); }
    });
})();
