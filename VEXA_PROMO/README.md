# Vídeo promocional de VEXA

- `VEXA_PROMO.mp4`: horizontal, 1920×1080, 90 s.
- `VEXA_PROMO_VERTICAL.mp4`: vertical, 1080×1920, 90 s (Instagram, TikTok, Shorts).
- `narracion.mp3`: solo la voz.
- `GUION.md`: el guion, marcado para la voz.
- `remotion/`: el proyecto del vídeo. `audio/`: cómo se hicieron la voz, la música y los efectos.

## Volver a renderizar

Hace falta Node 22 o posterior.

    cd remotion
    npm install
    npx remotion render Horizontal ../VEXA_PROMO.mp4
    npx remotion render Vertical ../VEXA_PROMO_VERTICAL.mp4

`npx remotion studio` abre el editor con vista previa. Si Remotion no puede descargar su navegador, pon en la variable `NAVEGADOR` la ruta de un `chrome-headless-shell`.

Cada escena es un archivo de `remotion/src/`: `Gancho`, `Problema`, `Aparicion`, `Demo` y `Final`. Los subtítulos salen de `time.json`.

## Cambiar el sonido

Con Python (numpy, scipy, soundfile) y ffmpeg, dentro de `audio/`:

1. `python montar.py` coloca las tomas de `tomas/` en el tiempo y escribe `time.json`.
2. `python musica.py` crea la música y los efectos.
3. `bash mezcla.sh` lo mezcla todo y lo copia al proyecto.

## De dónde sale cada cosa

- Las pantallas de la demostración son grabaciones reales de VEXA, aceleradas. Las tarjetas de la escena 2 son un dibujo genérico.
- La voz es artificial: modelo CSS10 de Coqui, hecho con grabaciones de un locutor español de LibriVox.
- La música y los efectos están hechos desde cero en `musica.py`.
- Letras: Geist y Michroma, las dos con licencia SIL Open Font.
- Skills: [Remotion Agent Skills](https://github.com/remotion-dev/skills) y [Spoken Script](https://github.com/ThomasPraun/spoken-script).
- Remotion es gratis para personas y equipos de hasta 3; una empresa mayor necesita licencia.
