import React from 'react';
import {AbsoluteFill, Img, random, Sequence, staticFile, useCurrentFrame} from 'remotion';
import {Audio} from '@remotion/media';
import {loadFont} from '@remotion/fonts';
import {Gancho} from './Gancho';
import {Problema} from './Problema';
import {Aparicion} from './Aparicion';
import {Demo} from './Demo';
import {Final} from './Final';
import {Subtitulos} from './Subtitulos';

loadFont({family: 'Geist', url: staticFile('geist.woff2'), weight: '100 900'});
loadFont({family: 'Michroma', url: staticFile('michroma.woff2')});

const Lens: React.FC = () => {
  const f = useCurrentFrame();
  return (
    <>
      <AbsoluteFill style={{background: 'radial-gradient(ellipse at center, transparent 52%, rgba(0,0,6,.62))'}} />
<Img src={staticFile('grano.png')} style={{position: 'absolute', left: -Math.floor(random('x' + f) * 300), top: -Math.floor(random('y' + f) * 300), mixBlendMode: 'overlay', opacity: 0.55, maxWidth: 'none'}} />
    </>
  );
};

// Scenes start on the music's bars (2.5 s). Lines and words come from audio/montar.py, in time.json.
export const Promo: React.FC = () => (
  <AbsoluteFill style={{backgroundColor: '#000'}}>
    <Sequence name="1. El gancho" durationInFrames={450}><Gancho /></Sequence>
    <Sequence name="2. El problema" from={450} durationInFrames={450}><Problema /></Sequence>
    <Sequence name="3. La aparición" from={900} durationInFrames={600}><Aparicion /></Sequence>
    <Sequence name="4. La demostración" from={1500} durationInFrames={525}><Demo /></Sequence>
    <Sequence name="5. El gran final" from={2025} durationInFrames={675}><Final /></Sequence>
    <Lens />
    <Subtitulos />
    <Audio name="Voz, música y efectos" src={staticFile('mezcla.wav')} />
  </AbsoluteFill>
);
