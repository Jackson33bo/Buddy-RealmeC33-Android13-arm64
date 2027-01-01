import React from 'react';
import {at, CYAN, useScene} from './lib';

/** VEXA, letter by letter out of the light. t0: when it starts, in the scene's seconds. */
export const Logo: React.FC<{size: number; t0: number}> = ({size, t0}) => {
  const {t} = useScene();
  const sweep = at(t, [t0 + 1.1, t0 + 2.6], [-60, 160], (n) => n);
  return (
    <div style={{position: 'relative', display: 'flex', font: `400 ${size}px/1 Michroma`, letterSpacing: size * at(t, [t0, t0 + 2.6], [0.62, 0.16]), paddingLeft: size * 0.16}}>
      {[...'VEXA'].map((c, i) => {
        const k = at(t, [t0 + i * 0.11, t0 + 1.0 + i * 0.11], [0, 1]);
        return (
          <span key={i} style={{display: 'block', opacity: k, filter: k < 0.98 ? `blur(${(1 - k) * size * 0.16}px)` : undefined, scale: String(1.5 - 0.5 * k),
            backgroundImage: `linear-gradient(100deg, transparent ${sweep - 26}%, #fff ${sweep}%, transparent ${sweep + 26}%), linear-gradient(180deg, #fff 12%, #bcd6ff 46%, #8c8bff 74%, #c07bff)`, WebkitBackgroundClip: 'text', backgroundClip: 'text', color: 'transparent',
            WebkitFilter: k < 0.98 ? undefined : `drop-shadow(0 0 ${size * 0.13}px rgba(80,120,255,.75))`}}>{c}</span>
        );
      })}
      <div style={{position: 'absolute', left: '8%', right: '8%', bottom: -size * 0.34, height: size * 0.02, background: `linear-gradient(90deg, transparent, ${CYAN}, #b06bff, transparent)`, scale: `${at(t, [t0 + 0.7, t0 + 1.9], [0, 1])} 1`}} />
    </div>
  );
};
