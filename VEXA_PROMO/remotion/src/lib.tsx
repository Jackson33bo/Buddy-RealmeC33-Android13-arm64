import React, {useLayoutEffect, useRef} from 'react';
import {AbsoluteFill, Easing, Img, interpolate, random, staticFile, useCurrentFrame, useVideoConfig} from 'remotion';

export const BLUE = '#2f6bff';
export const CYAN = '#54dfff';
export const VIOLET = '#9a4dff';
export const OUT = Easing.bezier(0.16, 1, 0.3, 1);
export const INOUT = Easing.bezier(0.7, 0, 0.2, 1);
const clamp = {extrapolateLeft: 'clamp', extrapolateRight: 'clamp'} as const;

/** Value of t (seconds) between keyframes, held at both ends. */
export const at = (t: number, i: number[], o: number[], easing: (n: number) => number = OUT) => interpolate(t, i, o, {...clamp, easing});

/** Seconds since the scene began, and a unit that makes both formats share one layout. */
export const useScene = () => {
  const frame = useCurrentFrame();
  const {fps, width: w, height: h} = useVideoConfig();
  return {t: frame / fps, w, h, V: h > w, u: Math.min(w, h) / 1080};
};

type Dust = {n?: number; speed?: number; opacity?: number; burst?: number; pull?: number; seed?: string};
/** Particles in depth. burst: seconds since an explosion at the centre. pull: 0..1, how far they have been sucked in. */
export const Particles: React.FC<Dust> = ({n = 170, speed = 1, opacity = 1, burst, pull = 0, seed = 'p'}) => {
  const ref = useRef<HTMLCanvasElement>(null);
  const {t, w, h, u} = useScene();
  useLayoutEffect(() => {
    const g = ref.current!.getContext('2d')!;
    g.clearRect(0, 0, w, h);
    g.globalCompositeOperation = 'lighter';
    const R = Math.hypot(w, h) / 2;
    for (let i = 0; i < n; i++) {
      const r = (k: string) => random(seed + k + i);
      const hue = r('c') < 0.45 ? '154,77,255' : r('c') < 0.9 ? '64,128,255' : '150,230,255';
      let x: number, y: number, s: number, a: number, tail = 0, dx = 0, dy = 0;
      if (burst !== undefined) {
        if (burst < 0) return;
        const an = r('a') * 6.283, v = 0.25 + r('v') ** 2 * 1.5, d = R * v * (1 - Math.exp(-burst * 2.1));
        dx = Math.cos(an); dy = Math.sin(an) * 0.8;
        x = w / 2 + dx * d; y = h / 2 + dy * d + burst * burst * 7 * u;
        s = (1 + r('s') * 3.2) * u; a = Math.max(0, 1 - burst / (1.2 + r('l') * 2.6)); tail = R * v * 0.16 * Math.exp(-burst * 2.1);
      } else {
        const z = ((r('z') + t * 0.018 * speed * (0.5 + r('v'))) % 1 + 1) % 1, k = (0.22 + z * 1.15) * (1 - pull) ** 1.6;
        const an = r('a') * 6.283 + pull * 2.4 + t * 0.012, d = R * (0.12 + r('d')) * k;
        x = w / 2 + Math.cos(an) * d; y = h / 2 + Math.sin(an) * d;
        s = (0.5 + z * z * 3.4) * u; a = Math.sin(z * Math.PI) * (0.4 + 0.6 * Math.sin(t * (0.6 + r('b')) + i) ** 2);
      }
      a *= opacity;
      if (a < 0.01) continue;
      if (tail > 4) {
        const l = g.createLinearGradient(x, y, x - dx * tail, y - dy * tail);
        l.addColorStop(0, `rgba(${hue},${a})`); l.addColorStop(1, `rgba(${hue},0)`);
        g.strokeStyle = l; g.lineWidth = s; g.beginPath(); g.moveTo(x, y); g.lineTo(x - dx * tail, y - dy * tail); g.stroke();
      }
      const c = g.createRadialGradient(x, y, 0, x, y, s * 4);
      c.addColorStop(0, `rgba(255,255,255,${a})`); c.addColorStop(0.18, `rgba(${hue},${a * 0.8})`); c.addColorStop(1, `rgba(${hue},0)`);
      g.fillStyle = c; g.beginPath(); g.arc(x, y, s * 4, 0, 6.3); g.fill();
    }
  });
  return <canvas ref={ref} width={w} height={h} style={{position: 'absolute', inset: 0}} />;
};

/** Two slow clouds of light on black. */
export const Nebula: React.FC<{k?: number; x?: number}> = ({k = 1, x = 0}) => {
  const {t, w, h} = useScene();
  const d = Math.max(w, h);
  const cloud = (c: string, cx: number, cy: number, s: number) => (
    <div style={{position: 'absolute', left: w * cx - (d * s) / 2, top: h * cy - (d * s) / 2, width: d * s, height: d * s, background: `radial-gradient(circle, ${c} 0%, transparent 66%)`}} />
  );
  return (
    <AbsoluteFill style={{opacity: k, mixBlendMode: 'screen'}}>
      {cloud('rgba(28,74,255,.42)', 0.3 + x + 0.05 * Math.sin(t * 0.3), 0.58 + 0.05 * Math.cos(t * 0.26), 0.95)}
      {cloud('rgba(132,46,255,.40)', 0.72 + x + 0.05 * Math.cos(t * 0.22), 0.4 + 0.06 * Math.sin(t * 0.31), 0.9)}
    </AbsoluteFill>
  );
};

/** The long horizontal flare of an anamorphic lens. */
export const Flare: React.FC<{k: number; y?: number; x?: number}> = ({k, y = 0.5, x = 0.5}) => {
  const {w, h, u} = useScene();
  if (k <= 0.003) return null;
  return (
    <AbsoluteFill style={{mixBlendMode: 'screen', opacity: Math.min(1, k)}}>
      <div style={{position: 'absolute', left: w * x - w * 0.9, width: w * 1.8, top: h * y - 3 * u, height: 6 * u, background: `radial-gradient(closest-side, #fff, ${CYAN} 12%, ${BLUE} 34%, transparent)`, scale: `${0.3 + 0.7 * Math.min(1.4, k)} 1`}} />
      <div style={{position: 'absolute', left: w * x - w * 0.6, width: w * 1.2, top: h * y - 46 * u, height: 92 * u, background: `radial-gradient(closest-side, rgba(110,120,255,.55), transparent)`}} />
    </AbsoluteFill>
  );
};

/** Vexa's own bubble, lit from inside. */
export const Orb: React.FC<{size: number; glow?: number; spin?: number}> = ({size, glow = 1, spin = 12}) => {
  const {t} = useScene();
  return (
    <div style={{position: 'relative', width: size, height: size}}>
      <div style={{position: 'absolute', inset: -size * 1.1, background: `radial-gradient(circle, rgba(84,200,255,${0.55 * glow}) 8%, rgba(60,90,255,${0.34 * glow}) 26%, rgba(150,60,255,${0.2 * glow}) 44%, transparent 68%)`, mixBlendMode: 'screen'}} />
      <div style={{position: 'absolute', inset: 0, borderRadius: '50%', background: 'radial-gradient(circle, #07344a, #030814 72%)'}} />
      <Img src={staticFile('core.svg')} style={{position: 'absolute', inset: 0, width: size, height: size, rotate: `${t * spin}deg`}} />
    </div>
  );
};

type PhoneProps = {width: number; rx?: number; ry?: number; rz?: number; glow?: number; outline?: number; lit?: number; children?: React.ReactNode; over?: React.ReactNode};
/** A phone with body: stacked layers make its edge, which catches blue on one side and violet on the other. */
export const Phone: React.FC<PhoneProps> = ({width: W, rx = 0, ry = 0, rz = 0, glow = 1, outline = 1, lit = 1, children, over}) => {
  const H = (W * 1200) / 540, b = W * 0.026, r = W * 0.135, D = 12, step = W * 0.0042;
  return (
    <div style={{width: W + b * 2, height: H + b * 2, perspective: W * 4.2, position: 'relative'}}>
      <div style={{position: 'absolute', inset: -W * 0.55, background: `radial-gradient(closest-side, rgba(70,90,255,${0.42 * glow}), rgba(140,60,255,${0.2 * glow}) 55%, transparent)`, mixBlendMode: 'screen'}} />
      <div style={{position: 'absolute', inset: 0, transformStyle: 'preserve-3d', transform: `rotateX(${rx}deg) rotateY(${ry}deg) rotateZ(${rz}deg)`}}>
        {new Array(D).fill(0).map((_, i) => (
          <div key={i} style={{position: 'absolute', inset: 0, borderRadius: r, transform: `translateZ(${-(D - i) * step}px)`, opacity: outline, background: `linear-gradient(100deg, #4f86ff, #141b3a 22%, #10132b 70%, #a866ff)`, filter: `brightness(${0.35 + (0.65 * i) / D})`}} />
        ))}
        <div style={{position: 'absolute', inset: 0, borderRadius: r, background: '#04050b', opacity: outline, boxShadow: `inset 0 0 0 ${W * 0.005}px rgba(150,180,255,.65), inset ${W * 0.01}px 0 ${W * 0.02}px rgba(84,140,255,.6), inset ${-W * 0.01}px 0 ${W * 0.02}px rgba(170,90,255,.6)`}} />
        <div style={{position: 'absolute', left: b, top: b, width: W, height: H, borderRadius: r - b, overflow: 'hidden', background: '#02030a', transform: 'translateZ(.5px)'}}>
          <div style={{position: 'absolute', inset: 0, opacity: lit}}>{children}</div>
          <div style={{position: 'absolute', inset: 0, background: `linear-gradient(${115 + ry}deg, transparent ${30 - ry}%, rgba(255,255,255,.11) ${41 - ry}%, rgba(255,255,255,.03) ${50 - ry}%, transparent ${51 - ry}%)`}} />
        </div>
        <div style={{position: 'absolute', left: b, top: b, width: W, height: H, transform: 'translateZ(1px)'}}>{over}</div>
      </div>
    </div>
  );
};

export const Center: React.FC<{children: React.ReactNode; x?: number; y?: number; style?: React.CSSProperties}> = ({children, x = 0, y = 0, style}) => (
  <AbsoluteFill style={{alignItems: 'center', justifyContent: 'center'}}>
    <div style={{translate: `${x}px ${y}px`, ...style}}>{children}</div>
  </AbsoluteFill>
);
