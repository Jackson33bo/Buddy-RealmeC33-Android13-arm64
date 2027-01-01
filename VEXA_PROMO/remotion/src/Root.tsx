import React from 'react';
import {Composition} from 'remotion';
import {Promo} from './Promo';

export const RemotionRoot: React.FC = () => (
  <>
    <Composition id="Horizontal" component={Promo} durationInFrames={2700} fps={30} width={1920} height={1080} />
    <Composition id="Vertical" component={Promo} durationInFrames={2700} fps={30} width={1080} height={1920} />
  </>
);
