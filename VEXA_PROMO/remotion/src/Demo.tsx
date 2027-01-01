import React from 'react';
import {AbsoluteFill, staticFile} from 'remotion';
import {Video} from '@remotion/media';
import {at, Center, CYAN, Flare, INOUT, Nebula, Particles, Phone, useScene} from './lib';

const full = {position: 'absolute', width: '100%', height: '100%'} as const;
// real recordings: file, when it comes in and goes out (s), what is seen in it, side
const CLIPS: [string, number, number, string, string, number][] = [
  ['alarma.mp4', 0, 6.5, '«Abre el Reloj y pon una alarma a las 7:30 con la etiqueta Gimnasio»', 'Lo hace paso a paso', 1],
  ['permiso.mp4', 6.5, 9.7, '«Activa el tema oscuro en los Ajustes…»', 'Antes de tocarlo, te pide permiso', -1],
  ['ajedrez.mp4', 9.7, 13, 'Gana una partida de ajedrez', 'En un móvil de verdad', 1],
];

/** Nothing drawn here: these are Vexa's own recordings, sped up. */
export const Demo: React.FC = () => {
  const {t, w, h, V, u} = useScene();
  const W = (V ? 425 : 336) * u, trio = at(t, [12.9, 13.9], [0, 1]);
  return (
    <AbsoluteFill style={{backgroundColor: '#01020a'}}>
      <Nebula k={0.9} x={0.08 * Math.sin(t * 0.5)} />
      <Particles n={150} seed="d" speed={2.2} />
      {CLIPS.map(([file, a, z, said, note, side]) => {
        if (t < a - 0.1 || t > z + 0.4) return null;
        const k = at(t, [a, a + 0.9], [0, 1]), o = at(t, [z - 0.05, z + 0.35], [0, 1], INOUT), f = t - a;
        return (
          <React.Fragment key={file}>
            <Center x={(V ? 0 : side * 430 * u) + side * ((1 - k) * 900 - o * 260) * u} y={V ? 30 * u : -38 * u} style={{opacity: k * (1 - o), scale: String((0.84 + 0.16 * k) * (1 + f * 0.012))}}>
              <Phone width={W} rx={4} ry={-side * (14 + 46 * (1 - k)) + side * f * 1.5} rz={side * 1.5} glow={1.1}>
                <Video src={staticFile(file)} muted from={Math.round(a * 30)} trimBefore={file === 'permiso.mp4' ? 24 : 0} style={full} />
              </Phone>
            </Center>
            <div style={{position: 'absolute', top: V ? 165 * u : h / 2 - 250 * u, left: V || side > 0 ? (V ? 80 : 150) * u : w * 0.47, width: V ? w - 160 * u : 800 * u, textAlign: V ? 'center' : 'left', color: '#fff', opacity: at(t, [a + 0.15, a + 0.8], [0, 1]) * (1 - o), translate: `0 ${(1 - k) * 50 * u}px`}}>
              <div style={{font: `650 ${(said.length > 40 ? (V ? 58 : 68) : V ? 82 : 96) * u}px/1.12 Geist`, letterSpacing: '-.035em', textWrap: 'balance'}}>{said}</div>
              <div style={{font: `500 ${(V ? 42 : 40) * u}px/1.3 Geist`, color: CYAN, marginTop: 22 * u}}>{note}</div>
            </div>
          </React.Fragment>
        );
      })}
      {t > 12.8 && (
        <>
          {([['permiso.mp4', -1, 60], ['ajedrez.mp4', 1, 60], ['alarma.mp4', 0, 105]] as const).map(([file, side, trim]) => (
            <Center key={file} x={side * (V ? 300 : 470) * u * trio} y={(V ? -60 : -42) * u + Math.abs(side) * 34 * u} style={{opacity: at(t, [12.95, 13.4], [0, 1]), scale: String((side ? 0.8 : 1) * (0.72 + 0.28 * trio) * (1 + (t - 13) * 0.014))}}>
              <Phone width={(V ? 430 : 322) * u} rx={3} ry={-side * 26 * trio} rz={side * 3} glow={side ? 0.6 : 1.3}>
                <Video src={staticFile(file)} muted from={Math.round(12.9 * 30)} trimBefore={trim} durationInFrames={145} style={full} />
              </Phone>
            </Center>
          ))}
        </>
      )}
      {[0, 6.45, 9.65, 12.95].map((a) => <Flare key={a} k={at(t, [a, a + 0.12, a + 1], [0, 0.95, 0])} y={0.5} />)}
      <div style={{position: 'absolute', top: (V ? 92 : 54) * u, left: 0, right: 0, textAlign: 'center', font: `500 ${(V ? 31 : 27) * u}px Geist`, color: 'rgba(214,224,255,.78)', opacity: at(t, [0.5, 1.2], [0, 1])}}>Grabaciones reales de VEXA, aceleradas</div>
      <AbsoluteFill style={{backgroundColor: '#dfe9ff', opacity: at(t, [0, 0.3], [0.8, 0], (n) => n)}} />
      <AbsoluteFill style={{backgroundColor: '#01020a', opacity: at(t, [16.9, 17.5], [0, 1], (n) => n)}} />
    </AbsoluteFill>
  );
};
