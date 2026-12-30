# Luna Web

Navegador para Android con Luna adentro: una IA que corre en el mismo celular, lee la página que tienes abierta y te responde encima de ella.

- Cara nueva con Material You: toma los colores de tu fondo de pantalla.
- Bloqueador de anuncios prendido desde que lo instalas, con sus listas adentro del APK.
- Google Lens a mano: en la barra, y al dejar apretada una imagen de cualquier página.
- El video te sigue en una ventanita al salir, y la música suena con otra app o con la pantalla apagada.
- Un sitio te pregunta antes de usar el micrófono, saber dónde estás o abrir otra app.
- Sin noticias, sin cuentas y sin servidores propios: lo que lees se queda en tu celular. Una imagen llega a Google solo cuando la buscas con Lens.

## De dónde viene

Luna Web es una versión modificada de [EinkBro](https://github.com/plateaukao/einkbro) 16.8.0, de Daniel Kao y su comunidad (ver [CONTRIBUTORS.md](CONTRIBUTORS.md)). Se modificó desde el 29 de diciembre de 2026: otra interfaz, otro nombre, el bloqueador de anuncios y la conexión con Luna. No es la versión oficial de EinkBro ni la mantiene su autor.

El modelo de Luna y sus dibujos no están en este repo: viven en su propia app, y el navegador se conecta con ella dentro del celular.

## Compilar

Cada cambio en `main` se compila solo en GitHub Actions (flujo «APK»). El APK queda en los artefactos de la compilación.

```bash
./gradlew assembleRelease -PbuildAbis=arm64-v8a
```

## Licencia

GPL-3.0 o posterior, como EinkBro. El texto completo está en [LICENSE](LICENSE).

También usa: AdGuard Base, AdGuard Spanish/Portuguese y AdGuard Tracking Protection como listas del bloqueador (GPL-3.0), Google Sans Flex ([OFL 1.1](licencias/GoogleSansFlex-OFL.txt)) y Material Symbols (Apache 2.0).
