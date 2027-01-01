import React from 'react';
import {AbsoluteFill} from 'remotion';
import {at, Center, Flare, INOUT, Nebula, Orb, Particles, Phone, useScene} from './lib';

/** Black. Light draws the edge of a phone, its screen wakes, and the camera falls into it. */
export const Gancho: React.FC = () => {
  const {t, h, V, u} = useScene();
  const W = (V ? 490 : 345) * u, H = (W * 1200) / 540, b = W * 0.026;
  const draw = at(t, [0.5, 3.1], [0, 1], INOUT), wake = at(t, [3.0, 4.6], [0, 1]), act = at(t, [11.3, 12.1], [0, 1]), dive = at(t, [13.7, 15], [0, 1], INOUT);
  const beat = Math.exp(-((t % 2.5) * 5)) + 0.7 * Math.exp(-(((t + 2.18) % 2.5) * 5));
  return (
    <AbsoluteFill style={{backgroundColor: '#000'}}>
      <Nebula k={wake * (0.45 + 0.4 * act)} />
      <AbsoluteFill style={{scale: String(at(t, [0, 13.7], [0.94, 1.1], (n) => n) + dive * 7)}}>
        <Center y={V ? -h * 0.07 : -58 * u}>
          <Phone
            width={W} rx={at(t, [0, 12], [14, 2], (n) => n)} ry={at(t, [0.3, 12], [-52, -6], INOUT) * (1 - dive)} rz={at(t, [0, 12], [6, 0], (n) => n)}
            glow={wake * (0.7 + 0.5 * act)} outline={0.16 * draw + 0.84 * wake} lit={wake}
            over={
              <svg width={W + b * 2} height={H + b * 2} style={{position: 'absolute', left: -b, top: -b, overflow: 'visible', opacity: at(t, [3.6, 6], [1, 0.25]) * (1 - dive)}}>
                <defs><linearGradient id="e" x1="0" y1="0" x2="1" y2="1"><stop stopColor="#8fd8ff" /><stop offset=".5" stopColor="#3b6dff" /><stop offset="1" stopColor="#b25cff" /></linearGradient></defs>
                {[14, 5, 2].map((s, i) => (
                  <rect key={s} x={1} y={1} width={W + b * 2 - 2} height={H + b * 2 - 2} rx={W * 0.135} fill="none" stroke={i === 2 ? '#fff' : 'url(#e)'} strokeOpacity={[0.22, 0.6, 0.95][i]} strokeWidth={s * u} pathLength={1} strokeDasharray={`${draw} 1`} strokeLinecap="round" />
                ))}
              </svg>
            }
          >
            <AbsoluteFill style={{background: `radial-gradient(circle at 50% 48%, rgba(38,86,255,${0.5 + 0.2 * beat}), rgba(90,30,190,.34) 45%, #02030a 78%)`}} />
            <Center style={{opacity: t < 13.7 ? 1 : 0}}><div style={{scale: String(0.3 + 0.7 * wake + 0.05 * beat + 0.3 * act)}}><Orb size={W * 0.42} glow={0.7 + 0.3 * beat + 0.6 * act} /></div></Center>
          </Phone>
        </Center>
      </AbsoluteFill>
      {t >= 13.7 && (
        <Center y={(V ? -h * 0.07 : -58 * u) * (1.1 + dive * 7)}><Orb size={W * 0.42 * 1.3 * (1.1 + dive * 7)} glow={1.3} /></Center>
      )}
      <Particles n={120} opacity={wake * 0.9} speed={1 + 2 * act} seed="g" />
      <Flare k={at(t, [3.0, 3.5, 6], [0, 0.9, 0.12]) + at(t, [11.3, 11.7, 13.4], [0, 1.1, 0.1])} y={V ? 0.43 : 0.446} />
      <AbsoluteFill style={{backgroundColor: '#000', opacity: at(t, [14.45, 14.98], [0, 1], (n) => n)}} />
    </AbsoluteFill>
  );
};
