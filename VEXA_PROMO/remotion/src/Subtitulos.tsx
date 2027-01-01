import React from 'react';
import {at, useScene} from './lib';
import time from './time.json';

/** The phrase being said, each word lit when it is heard. The last one is the logo itself. */
export const Subtitulos: React.FC = () => {
  const {t, h, w, V, u} = useScene();
  const L = time.subs.filter((s) => s.id !== 'e5'), i = L.findIndex((s, n) => t >= s.start - 0.12 && t < Math.min(s.end + 0.45, (L[n + 1]?.start ?? 1e9) - 0.12));
  if (i < 0) return null;
  const s = L[i];
  return (
    <div style={{position: 'absolute', left: 80 * u, width: w - 160 * u, top: V ? h * 0.8 : undefined, bottom: V ? undefined : 62 * u, textAlign: 'center', textWrap: 'balance', font: `600 ${(V ? 58 : 50) * u}px/1.25 Geist`, letterSpacing: '-.015em', opacity: at(t, [s.start - 0.12, s.start + 0.1], [0, 1]), textShadow: `0 ${2 * u}px ${14 * u}px #000, 0 0 ${40 * u}px rgba(0,0,10,.95), 0 0 ${4 * u}px rgba(0,0,0,.8)`}}>
      {(s.words as [string, number][]).map(([word, when], k) => (
        <React.Fragment key={k}><span style={{color: word.startsWith('VEXA') ? '#7fe4ff' : '#fff', opacity: at(t, [when - 0.06, when + 0.14], [0.36, 1])}}>{word}</span>{' '}</React.Fragment>
      ))}
    </div>
  );
};
