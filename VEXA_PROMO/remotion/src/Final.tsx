import React from 'react';
import {AbsoluteFill, random} from 'remotion';
import {at, Center, CYAN, Flare, INOUT, Nebula, Orb, Particles, useScene, VIOLET} from './lib';
import {Logo} from './Logo';

const HIT = 15;
/** A great instrument wakes ring by ring, draws everything in, and lets the name out. */
export const Final: React.FC = () => {
  const {t, w, h, V, u} = useScene();
  const pull = at(t, [11.9, HIT - 0.12], [0, 1], (n) => n * n * n), after = at(t, [HIT, HIT + 1.3], [0, 1]), S = (V ? 1000 : 940) * u, R = Math.hypot(w, h);
  return (
    <AbsoluteFill style={{backgroundColor: '#01020a'}}>
      <Nebula k={at(t, [0, 3, 12, HIT - 0.1, HIT + 0.2], [0, 0.55, 0.9, 0.25, 1], (n) => n)} />
      <Particles n={230} seed="f" speed={1.6} pull={pull} opacity={(t < HIT ? 1 : 0) * at(t, [0, 2], [0, 1])} />
      <Center y={-(V ? 90 : 40) * u} style={{scale: String(at(t, [0, 12], [0.86, 1.06], (n) => n) * (1 - 0.94 * pull)), opacity: t < HIT ? 1 - 0.4 * pull : 0}}>
        <svg width={S} height={S} viewBox="-500 -500 1000 1000" style={{overflow: 'visible', transform: `perspective(${1500 * u}px) rotateX(${at(t, [0, 11], [58, 6], INOUT)}deg)`}}>
          {new Array(9).fill(0).map((_, i) => {
            const r = 150 + i * 39, k = at(t, [0.3 + i * 0.85, 1.9 + i * 0.85], [0, 1]), c = i % 3 === 0 ? CYAN : i % 3 === 1 ? '#5b7dff' : VIOLET, dir = i % 2 ? -1 : 1, arc = 0.28 + random('r' + i) * 0.5;
            return (
              <g key={i} transform={`rotate(${dir * (t * (7 + i * 1.3) + i * 47 + pull * 260)})`} opacity={k}>
                <circle r={r} fill="none" stroke={c} strokeOpacity={0.2} strokeWidth={1.5} />
                <circle r={r} fill="none" stroke={c} strokeOpacity={0.24} strokeWidth={15} pathLength={1} strokeDasharray={`${arc * k} 1`} strokeLinecap="round" />
                <circle r={r} fill="none" stroke={i % 3 ? c : '#dff6ff'} strokeWidth={i % 4 === 1 ? 7 : 3} pathLength={1} strokeDasharray={i % 4 === 2 ? '.004 .012' : `${arc * k} ${0.09} ${0.03} 1`} />
                <circle cx={r} r={7} fill="#fff" />
              </g>
            );
          })}
        </svg>
        <div style={{position: 'absolute', left: S / 2 - 105 * u, top: S / 2 - 105 * u, scale: String(at(t, [0.1, 1.6], [0, 1]))}}><Orb size={210 * u} glow={0.9 + 0.25 * Math.sin(t * 2.5)} spin={20} /></div>
      </Center>

      {t >= HIT && (
        <>
          <Particles n={V ? 280 : 360} burst={t - HIT} seed="h" />
          <Particles n={120} seed="k" opacity={after} />
          {[0, 0.2].map((d, i) => { const s = R * at(t, [HIT + d, HIT + d + 2.2], [0, 1]); return <div key={i} style={{position: 'absolute', left: w / 2 - s / 2, top: h / 2 - s / 2, width: s, height: s, borderRadius: '50%', border: `${10 * u * at(t, [HIT, HIT + 2], [1, 0.1])}px solid ${i ? VIOLET : CYAN}`, opacity: at(t, [HIT + d, HIT + d + 1.9], [0.9, 0], (n) => n)}} />; })}
          <AbsoluteFill style={{scale: String(1 + (t - HIT) * 0.012)}}>
            <Center y={-(V ? 290 : 250) * u} style={{opacity: after}}><Orb size={(V ? 230 : 180) * u} spin={18} /></Center>
            <Center y={-(V ? 30 : 34) * u}><Logo size={(V ? 176 : 216) * u} t0={HIT - 0.02} /></Center>
            <Center y={(V ? 200 : 222) * u}>
              <div style={{width: w - 120 * u, textAlign: 'center', textWrap: 'balance', color: '#fff', font: `600 ${(V ? 50 : 46) * u}px/1.3 Geist`, letterSpacing: `${at(t, [HIT + 1.7, HIT + 3.4], [0.34, 0.14])}em`, opacity: at(t, [HIT + 1.7, HIT + 2.7], [0, 1])}}>LA INTELIGENCIA QUE PASA A LA ACCIÓN.</div>
            </Center>
            <Center y={(V ? 350 : 318) * u}>
              <div style={{whiteSpace: 'nowrap', color: CYAN, font: `400 ${(V ? 30 : 27) * u}px/1 Michroma`, letterSpacing: '.3em', opacity: at(t, [HIT + 3.2, HIT + 4.2], [0, 1])}}>THE FUTURE STARTS HERE.</div>
            </Center>
          </AbsoluteFill>
          <Flare k={at(t, [HIT, HIT + 0.1, HIT + 2.8], [0, 1.5, 0.3])} y={V ? 0.485 : 0.48} />
          <AbsoluteFill style={{backgroundColor: '#eaf3ff', opacity: at(t, [HIT, HIT + 0.04, HIT + 0.7], [0, 1, 0], (n) => n)}} />
        </>
      )}
      <AbsoluteFill style={{backgroundColor: '#000', opacity: Math.max(at(t, [14.7, 14.86], [0, 1], (n) => n) * (t < HIT ? 1 : 0), at(t, [21.3, 22.4], [0, 1], (n) => n))}} />
    </AbsoluteFill>
  );
};
