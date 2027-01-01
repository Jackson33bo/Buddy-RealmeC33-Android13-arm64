set -e; cd "$(dirname "$0")"
# the voice: warmth, presence, soft s, even level, a little room
ffmpeg -v error -y -i seca.wav -af "aresample=48000,highpass=f=65,equalizer=f=130:t=q:w=1:g=2,equalizer=f=320:t=q:w=1.2:g=-2,equalizer=f=3600:t=q:w=1:g=2,treble=g=-1:f=8000,deesser=i=.25,acompressor=threshold=-22dB:ratio=3:attack=8:release=160:makeup=2,aecho=0.9:0.25:38|61|97:0.16|0.11|0.07,loudnorm=I=-16:TP=-2:LRA=9,aresample=48000,pan=stereo|c0=c0|c1=c0,apad=whole_dur=90,atrim=0:90" narracion.wav
ffmpeg -v error -y -i narracion.wav -i musica.wav -i efectos.wav -filter_complex "[0:a]asplit=2[v][k];[1:a]volume=-5.5dB,equalizer=f=1800:t=q:w=.9:g=-3[m];[m][k]sidechaincompress=threshold=.02:ratio=5:attack=60:release=520:makeup=1[d];[2:a]volume=-4dB,volume=.45:enable='between(t,2.9,7.4)'[e];[v][d][e]amix=inputs=3:normalize=0,loudnorm=I=-14:TP=-1.2:LRA=12,aresample=48000,alimiter=limit=.88:level=0,atrim=0:90" mezcla.wav
cp mezcla.wav ../remotion/public/mezcla.wav
