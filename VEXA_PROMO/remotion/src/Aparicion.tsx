import React from 'react';
import {AbsoluteFill, Img, staticFile} from 'remotion';
import {Video} from '@remotion/media';
import {at, BLUE, Center, CYAN, Flare, INOUT, Nebula, Orb, Particles, Phone, useScene, VIOLET} from './lib';
import {Logo} from './Logo';

// where each thing of the real screenshot is, in its own pixels (720 x 1584)
const SEEN = [[30, 366, 660, 96], [30, 524, 660, 104], [30, 686, 660, 104], [30, 847, 660, 104], [30, 1008, 660, 104], [30, 1170, 660, 104], [30, 1331, 660, 104]];
const SAYS: [number, string, string][] = [[9.6, 'Comprende', 'la pantalla'], [12.95, 'Interactúa', 'con aplicaciones'], [14.45, 'Realiza', 'tareas']];

/** The blow of light, the name, and what it does, on its real screens. */
export const Aparicion: React.FC = () => {
  const {t, w, h, V, u} = useScene();
  const step = at(t, [5.4, 9], [0, 1], INOUT), swap = at(t, [8.75, 9.5], [0, 1], INOUT), R = Math.hypot(w, h);
  const W = (V ? 440 : 340) * u, k = W / 720;
  return (
    <AbsoluteFill style={{backgroundColor: '#01020a'}}>
      <Nebula k={0.95} x={swap * (V ? 0 : 0.1)} />
      {/* rings that come at you: one step beyond */}
      <AbsoluteFill style={{opacity: at(t, [0.2, 1.5, 8.6, 9.6], [0, 0.55, 0.9, 0], (n) => n)}}>
        {new Array(11).fill(0).map((_, i) => {
          const z = (i / 11 + t * 0.03 + step * 1.5) % 1, s = R * 0.07 * Math.pow(16, z);
          return <div key={i} style={{position: 'absolute', left: w / 2 - s, top: h / 2 - s, width: s * 2, height: s * 2, borderRadius: '50%', border: `${(0.6 + z * 4) * u}px solid ${i % 2 ? BLUE : VIOLET}`, opacity: Math.sin(z * Math.PI) * 0.6, boxShadow: `0 0 ${30 * z * u}px ${i % 2 ? BLUE : VIOLET}`}} />;
        })}
      </AbsoluteFill>
      <Particles n={V ? 260 : 330} burst={t} seed="x" />
      <Particles n={130} seed="v" speed={1 + step * 5} opacity={at(t, [0.4, 2], [0, 1])} />
      {[0, 0.14, 0.34].map((d, i) => {
        const s = R * at(t, [d, d + 1.9], [0, 0.95]);
        return <div key={i} style={{position: 'absolute', left: w / 2 - s / 2, top: h / 2 - s / 2, width: s, height: s, borderRadius: '50%', border: `${(14 - i * 4) * u * at(t, [d, d + 1.7], [1, 0.05])}px solid ${[CYAN, VIOLET, BLUE][i]}`, opacity: at(t, [d, d + 1.7], [1, 0], (n) => n)}} />;
      })}
      <Center y={-at(t, [0.2, 1.6], [0, (V ? 165 : 128) * u]) - 20 * u} style={{opacity: 1 - swap, scale: String((1 + step * 0.16) * (1 + swap * 1.6))}}>
        <div style={{scale: String(at(t, [0, 1.3], [3.6, 1])), opacity: at(t, [0, 0.3], [0, 1])}}><Orb size={(V ? 250 : 210) * u} glow={at(t, [0, 2.4], [2, 0.95])} spin={26} /></div>
      </Center>
      <Center y={(V ? 130 : 118) * u} style={{opacity: 1 - swap, scale: String((1 + step * 0.16) * (1 + swap * 1.6))}}><Logo size={(V ? 150 : 164) * u} t0={0.85} /></Center>
      <Flare k={at(t, [0, 0.12, 2.6], [0, 1.5, 0.22]) * (1 - swap) + at(t, [8.8, 9.1, 10], [0, 0.7, 0])} y={0.49} />

      {t > 8.7 && (
        <>
          <Center x={V ? 0 : 400 * u} y={V ? 10 * u : -52 * u} style={{opacity: swap, scale: String(0.6 + 0.4 * swap)}}>
            <Phone width={W} rx={5} ry={at(t, [8.8, 17, 20], [-44, -14, -8], (n) => 1 - (1 - n) ** 2)} rz={1.5}
              over={
                <AbsoluteFill style={{opacity: 1 - at(t, [12.8, 13.1], [0, 1])}}>
                  <div style={{position: 'absolute', left: 0, right: 0, height: 120 * k, top: at(t, [10.0, 12.5], [-120, 1500], (n) => n) * k, background: `linear-gradient(transparent, rgba(84,223,255,.5))`, borderBottom: `${2.5 * u}px solid ${CYAN}`}} />
                  {SEEN.map(([x, y, a, b], i) => {
                    const q = at(t, [10.25 + i * 0.27, 10.7 + i * 0.27], [0, 1]);
                    return <div key={i} style={{position: 'absolute', left: x * k, top: y * k, width: a * k, height: b * k, borderRadius: 14 * k, border: `${2 * u}px solid ${i % 2 ? '#c08bff' : CYAN}`, boxShadow: `0 0 ${18 * u}px ${i % 2 ? VIOLET : BLUE}, inset 0 0 ${22 * u}px rgba(84,150,255,.3)`, opacity: q, scale: String(1.12 - 0.12 * q)}} />;
                  })}
                </AbsoluteFill>
              }>
              <Img src={staticFile('ajustes.jpg')} style={{position: 'absolute', width: '100%', height: '100%', objectFit: 'cover'}} />
              {t > 12.7 && <Video src={staticFile('alarma.mp4')} muted from={Math.round(12.8 * 30)} trimBefore={72} durationInFrames={60} style={{position: 'absolute', width: '100%', height: '100%', opacity: at(t, [12.8, 13.1], [0, 1])}} />}
              <Img src={staticFile('alarma-fin.jpg')} style={{position: 'absolute', width: '100%', height: '100%', opacity: at(t, [14.4, 14.7], [0, 1])}} />
            </Phone>
          </Center>
          {SAYS.map(([a, one, two], i) => {
            const q = at(t, [a, a + 0.7], [0, 1]), o = i < 2 ? at(t, [SAYS[i + 1][0] - 0.25, SAYS[i + 1][0]], [1, 0]) : 1;
            return (
              <div key={one} style={{position: 'absolute', left: (V ? 80 : 190) * u, right: V ? 80 * u : w * 0.42, top: V ? 150 * u : h / 2 - 190 * u, textAlign: V ? 'center' : 'left', color: '#fff', font: `650 ${(V ? 98 : 112) * u}px/1.04 Geist`, letterSpacing: '-.045em', opacity: q * o, translate: `${V ? 0 : (1 - q) * -70 * u}px ${V ? (1 - q) * 40 * u : 0}px`, filter: q < 0.98 ? `blur(${(1 - q) * 12 * u}px)` : undefined}}>
                {one}<br /><span style={{backgroundImage: `linear-gradient(95deg, ${CYAN}, #6f8dff 50%, #c17dff)`, WebkitBackgroundClip: 'text', backgroundClip: 'text', color: 'transparent'}}>{two}</span>
              </div>
            );
          })}
        </>
      )}
      <AbsoluteFill style={{backgroundColor: '#eaf3ff', opacity: at(t, [0, 0.05, 0.75], [0, 1, 0], (n) => n)}} />
    </AbsoluteFill>
  );
};
