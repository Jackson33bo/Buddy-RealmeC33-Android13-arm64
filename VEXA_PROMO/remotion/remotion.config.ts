import {Config} from '@remotion/cli/config';

Config.setRspack(true);
Config.setVideoImageFormat('jpeg');
Config.setJpegQuality(95);
Config.setOverwriteOutput(true);
Config.setDefaultPremountInSeconds(2);
Config.setCrf(18);
Config.setColorSpace('bt709');
// Only where Remotion can't download its own browser
if (process.env.NAVEGADOR) Config.setBrowserExecutable(process.env.NAVEGADOR);
