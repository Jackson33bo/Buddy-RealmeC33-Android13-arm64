import React from 'react';
import {AbsoluteFill} from 'remotion';
import {at, INOUT, Nebula, Particles, useScene} from './lib';

const I: Record<string, React.ReactNode> = {
  Mensajes: <path d="M4 5h16v11H9l-5 4z" />, Mapas: <><path d="M12 21s7-6.5 7-12a7 7 0 0 0-14 0c0 5.500 7 12 7 12z" /><circle cx="12" cy="9" r="2.500" /></>,
  Buscar: <><circle cx="10.500" cy="10.500" r="6.500" /><path d="M15.500 15.500 21 21" /></>, Calendario: <><rect x="4" y="5" width="16" height="15" rx="2" /><path d="M4 10h16M8 3v4M16 3v4" /></>,
  Compras: <><path d="M5 8h14l-1 12H6zM9 8a3 3 0 0 1 6 0" /></>, Correo: <><rect x="3" y="5" width="18" height="14" rx="2" /><path d="m3 7 9 7 9-7" /></>,
  Notas: <path d="M6 3h9l4 4v14H6zM9 11h7M9 15h5" />, Fotos: <><rect x="3" y="5" width="18" height="14" rx="2" /><path d="m3 17 6-6 5 5 3-3 4 4" /></>,
  Alarmas: <><circle cx="12" cy="13" r="7" /><path d="M12 9v4l3 2M4 5l3-2M20 5l-3-2" /></>, Ajustes: <path d="M4 7h10M18 7h2M4 17h2M10 17h10M14 4v6M8 14v6" />,
};
// name, when (s), angle, distance, turn
const CARDS: [string, number, number, number, number][] = [
  ['Mensajes', 0.6, 200, 1, 16], ['Mapas', 1.35, -22, 1.02, -14], ['Buscar', 2.1, 168, 0.8, 10], ['Calendario', 2.85, 14, 0.78, -12], ['Compras', 3.55, 228, 0.86, 12],
  ['Correo', 4.25, -50, 0.88, -10], ['Notas', 4.95, 148, 1.14, 18], ['Fotos', 5.9, 34, 1.12, -18], ['Alarmas', 6.6, 250, 0.72, 6], ['Ajustes', 7.3, -72, 0.74, -6],
];

/** Somebody alone with a phone, and one more app at every turn of the phrase. */
export const Problema: React.FC = () => {
  const {t, w, h, V, u} = useScene();
  const but = at(t, [7.8, 8.6], [0, 1]), press = at(t, [9.4, 11.2], [0, 1], INOUT), gone = at(t, [13.4, 14.62], [0, 1], (n) => n * n * n);
  const cy = h * (V ? 0.4 : 0.44), rx = V ? w * 0.36 : w * 0.34, ry = V ? h * 0.27 : h * 0.33;
  return (
    <AbsoluteFill style={{backgroundColor: '#010208'}}>
      <AbsoluteFill style={{scale: String(at(t, [0, 14], [1, 1.14], (n) => n)), opacity: at(t, [0, 0.8], [0, 1])}}>
        <Nebula k={0.62 - 0.3 * but} />
        <div style={{position: 'absolute', left: w / 2 - 520 * u, top: cy - 480 * u, width: 1040 * u, height: 1040 * u, background: `radial-gradient(closest-side, rgba(120,170,255,${0.75 - 0.3 * but}), rgba(64,80,255,.34) 42%, transparent)`, opacity: 1 - gone}} />
        {CARDS.map(([name, when, a, d, turn], i) => {
          const k = at(t, [when, when + 0.9], [0, 1]), f = t - when;
          if (k <= 0) return null;
          const live = 1 - but, an = ((a + Math.min(f, 7.8 - when) * (i % 2 ? 1.4 : -1.4)) * Math.PI) / 180, q = d * (1.55 - 0.55 * k) * (1 - 0.2 * press) * (1 - gone);
          const x = w / 2 + Math.cos(an) * rx * q, y = cy - Math.sin(an) * ry * q + Math.sin(f * 1.3 + i) * 7 * u * live, W = (V ? 250 : 268) * u;
          return (
            <div key={name} style={{position: 'absolute', left: x - W / 2, top: y - W * 0.34, width: W, perspective: 900 * u, opacity: k * (1 - gone), scale: String((0.5 + 0.5 * k + 0.1 * press) * (1 - 0.85 * gone))}}>
              <div style={{transform: `rotateY(${turn * (1 + press)}deg) rotateZ(${turn * -0.16}deg)`, borderRadius: 26 * u, padding: 20 * u, background: `linear-gradient(150deg, rgba(50,66,150,${0.92 - 0.3 * but}), rgba(22,16,62,.94))`, boxShadow: `inset 0 0 0 ${1.5 * u}px rgba(150,170,255,.5), 0 ${20 * u}px ${50 * u}px rgba(0,0,0,.6)`, color: '#eaf0ff', filter: `saturate(${1 - 0.55 * but})`}}>
                <div style={{display: 'flex', alignItems: 'center', gap: 13 * u, font: `600 ${29 * u}px Geist`}}>
                  <svg width={42 * u} height={42 * u} viewBox="0 0 24 24" fill="none" stroke={i % 2 ? '#c69bff' : '#84c4ff'} strokeWidth={1.8} strokeLinecap="round" strokeLinejoin="round">{I[name]}</svg>{name}
                </div>
                <div style={{height: 9 * u, borderRadius: 9, background: 'rgba(190,205,255,.34)', marginTop: 20 * u, width: '92%'}} />
                <div style={{height: 9 * u, borderRadius: 9, background: 'rgba(190,205,255,.2)', marginTop: 11 * u, width: `${48 + ((i * 17) % 34)}%`}} />
              </div>
            </div>
          );
        })}
        {/* the person, from behind, against the light of the screen */}
        <svg viewBox="0 0 1000 900" style={{position: 'absolute', width: 1000 * u * (V ? 1.05 : 0.92), height: 900 * u * (V ? 1.05 : 0.92), left: w / 2 - 500 * u * (V ? 1.05 : 0.92), top: cy - (V ? 235 : 190) * u, opacity: 1 - gone, overflow: 'visible'}}>
          <defs>
            <linearGradient id="rim" x1="0" x2="1"><stop stopColor="#4d8dff" /><stop offset=".5" stopColor="#cfe4ff" stopOpacity=".9" /><stop offset="1" stopColor="#b063ff" /></linearGradient>
            <linearGradient id="body" x1="0" y1="0" x2="0" y2="1"><stop stopColor="#070a1a" /><stop offset="1" stopColor="#010208" /></linearGradient>
            <filter id="soft"><feGaussianBlur stdDeviation="7" /></filter>
          </defs>
          <g style={{transform: `translateY(${10 * but + Math.sin(t * 1.5) * 3}px)`}}>
            {[0, 1].map((k) => (
              <path key={k} filter={k ? undefined : 'url(#soft)'} fill="url(#body)" stroke="url(#rim)" strokeWidth={k ? 2.5 : 15} strokeOpacity={k ? 0.85 : 0.55}
                d="M500 52 C522 40 548 44 560 58 C584 52 606 72 610 94 C630 108 638 138 632 160 C636 174 632 186 628 196 C640 196 644 216 639 236 C635 254 626 262 618 260 C606 306 586 336 566 352 C566 392 574 412 606 428 C700 462 790 486 838 548 C896 628 920 780 930 1700 L70 1700 C80 780 104 628 162 548 C210 486 300 462 394 428 C426 412 434 392 434 352 C414 336 394 306 382 260 C374 262 365 254 361 236 C356 216 360 196 374 196 C364 184 362 168 368 154 C362 128 374 104 392 94 C396 70 420 54 444 60 C458 44 484 42 500 52 Z" />
            ))}
          </g>
        </svg>
      </AbsoluteFill>
      <Particles n={90} opacity={0.7 * (1 - gone)} seed="b" pull={gone} />
      <div style={{position: 'absolute', left: w / 2 - 300 * u, top: h / 2 - 300 * u, width: 600 * u, height: 600 * u, background: 'radial-gradient(closest-side, #fff, rgba(110,150,255,.8) 12%, rgba(110,70,255,.3) 40%, transparent)', scale: String(at(t, [13.6, 14.5, 14.68], [0, 0.9, 0], (n) => n))}} />
      <AbsoluteFill style={{backgroundColor: '#000', opacity: at(t, [14.55, 14.68], [0, 1], (n) => n) * 0.96}} />
    </AbsoluteFill>
  );
};
