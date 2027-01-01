# Music and effects, written from zero (no samples): musica.wav and efectos.wav, 48 kHz stereo
import numpy as np,soundfile as sf
from scipy.signal import butter,sosfilt,fftconvolve
R=48000;T=90;BAR=2.5;B=BAR/4;N=T*R;rng=np.random.default_rng(7)
def hz(m):return 440*2**((m-69)/12)
def flt(x,k,f,o=2):return sosfilt(butter(o,np.array(f)/(R/2),k,output='sos'),x,axis=0)
def bus():return np.zeros((N+R*6,2),np.float32)
def put(b,x,t,g=1,pan=0):
    i=int(t*R);
    if x.ndim==1:x=np.stack([x*np.cos((pan+1)*np.pi/4),x*np.sin((pan+1)*np.pi/4)],1)*1.3
    j=min(len(b),i+len(x));b[i:j]+=(x[:j-i]*g).astype(np.float32)
def tt(d):return np.arange(int(d*R))/R
def adsr(n,a,r):
    e=np.ones(n);a=int(a*R);r=int(r*R);e[:a]=np.linspace(0,1,a)**1.5;e[-r:]*=np.linspace(1,0,r)**1.5;return e
def saw(f,d,v=7,det=.11):
    t=tt(d);out=np.zeros((len(t),2))
    for k in range(v):
        q=f*2**((k-(v-1)/2)*det/12);ph=rng.random();x=2*((q*t+ph)%1)-1;p=(k/(v-1)-.5)*1.6;out[:,0]+=x*np.cos((p+1)*np.pi/4);out[:,1]+=x*np.sin((p+1)*np.pi/4)
    return out/v
def sweep(x,f0,f1,blocks=60):# low-pass that opens
    out=np.zeros_like(x);n=len(x);h=n//blocks+1;win=np.zeros(n)
    for i in range(blocks+1):
        a=max(0,(i-1)*h);b=min(n,(i+1)*h)
        if b-a<64:continue
        w=np.hanning(b-a);f=f0*(f1/f0)**(i/blocks);pre=max(0,a-2000);y=flt(x[pre:b],'low',min(f,R*.45))[a-pre:];out[a:b]+=(y.T*w).T;win[a:b]+=w
    return (out.T/np.maximum(win,.3)).T
def kick(f=46,d=.9,p=110):
    t=tt(d);return np.tanh(1.8*np.sin(2*np.pi*(f*t+p*.035*(1-np.exp(-t/.035))))*np.exp(-t*5))+.3*flt(rng.normal(size=len(t)),'high',2500)*np.exp(-t*160)
def taiko(f=72,d=1.3):
    t=tt(d);return np.sin(2*np.pi*(f*t+2.2*(1-np.exp(-t*18))))*np.exp(-t*4.2)+.5*flt(rng.normal(size=len(t)),'band',[90,700])*np.exp(-t*16)
def boom(d=5.5):
    t=tt(d);x=np.sin(2*np.pi*(33*t+4.5*(1-np.exp(-t*6))))*np.exp(-t*.9)+.55*flt(rng.normal(size=len(t)),'low',420)*np.exp(-t*2.4)+.25*flt(rng.normal(size=len(t)),'high',1800)*np.exp(-t*7);return np.tanh(1.6*x)
def braam(m,d=3.2):
    x=saw(hz(m),d,9,.2)+.8*saw(hz(m+12),d,7,.16)+.35*saw(hz(m+19),d,5,.14);t=tt(d);x=sweep(x,1800,160);return (np.tanh(2.2*x).T*np.exp(-t*.8)*adsr(len(t),.03,.9)).T
def riser(d):
    t=tt(d);k=t/d;x=rng.normal(size=(len(t),2));x=sweep(x,300,9000);return (x.T*k**2.6).T*.5+(saw(hz(38),d,7,.3).T*k**3).T*np.array([1,1])*.3
def whoosh(d=1.1,c=.55):
    t=tt(d);x=rng.normal(size=(len(t),2));e=np.where(t<c*d,(t/(c*d))**2.4,np.exp(-(t-c*d)*7/d));y=.6*sweep(x,300,5200);return (y.T*e).T
def bell(m,d=2.6):
    t=tt(d);f=hz(m);return sum(a*np.sin(2*np.pi*f*r*t)*np.exp(-t*k) for r,a,k in((1,1,2.2),(2.01,.45,3.4),(3.02,.22,5),(5.4,.1,9)))*.5
def pluck(m,d=.5,c=2400):
    t=tt(d);x=saw(hz(m),d,5,.07);return (flt(x,'low',c).T*np.exp(-t*9)).T
def hat(d=.07):
    t=tt(d);return flt(rng.normal(size=len(t)),'high',7000)*np.exp(-t*60)
def ir(d,dark=5200):
    t=tt(d);x=rng.normal(size=(len(t),2));x=flt(x,'low',dark);x=(x.T*np.exp(-t*6.9/d)).T;return x/np.sqrt((x**2).sum())*1.0
def wet(b,d,g,dark=5200):
    I=ir(d,dark);return b+g*np.stack([fftconvolve(b[:,c],I[:,c])[:len(b)] for c in(0,1)],1)
# Dm  Bb  F  C  /  Dm  Bb  Gm  A
CH={'Dm':[50,57,62,65,69],'Bb':[46,53,62,65,70],'F':[53,57,60,65,69],'C':[48,55,60,64,67],'Gm':[43,55,58,62,67],'A':[45,57,61,64,69]}
pad=bus();low=bus();arp=bus();dr=bus();big=bus();lead=bus()
def chord(c,b,bars,g,f0,f1,a=.6):
    d=bars*BAR+1.2;x=sum(saw(hz(m),d,7,.12) for m in CH[c])/3;x=sweep(x,f0,f1,40);put(pad,(x.T*adsr(len(x),a,1.2)).T,b*BAR,g)
def sub(m,b,bars,g,a=.05):
    t=tt(bars*BAR);x=np.sin(2*np.pi*hz(m)*t)+.25*np.sin(4*np.pi*hz(m)*t);put(low,np.tanh(1.3*x)*adsr(len(t),a,.15),b*BAR,g)
# 1. the hook: almost nothing, a heart
t=tt(6*BAR);put(low,(np.sin(2*np.pi*hz(26)*t)+.3*np.sin(2*np.pi*hz(38)*t+.6*np.sin(.9*t)))*adsr(len(t),4,1),0,.34)
chord('Dm',1,3,.16,200,700,3);chord('Bb',4,2,.2,300,1300,2)
for b in range(1,6):put(low,kick(40,.8,40),b*BAR,.42);put(low,kick(40,.8,40),b*BAR+.32,.26)
for tm,m,p in((3.1,81,.5),(5.6,77,-.5),(8.1,84,.3),(10.6,81,-.4),(13.1,86,.5)):put(lead,bell(m),tm,.13,p)
# 2. the problem: a clock that hurries
for b,c in zip(range(6,12),('Dm','Dm','Bb','Bb','Gm','A')):
    chord(c,b,1,.17,400,900+(b-6)*350,.2);r=CH[c][0]-12
    for e in range(8):
        put(low,pluck(r,.34,500)*1.5,b*BAR+e*B/2,.42)
        if b<11 or e<3:put(arp,pluck(CH[c][1+e%4]+12,.35,1500+(b-6)*300),b*BAR+e*B/2,.16)
    for e in range(16):
        if b>6 and(b<11 or e<6):put(dr,hat(),b*BAR+e*B/4,.10 if e%4 else .2,.3*(-1)**e)
    if b<11:put(dr,taiko(66),b*BAR,.4)
put(big,riser(3.6),12*BAR-3.7,.42)
# 3. VEXA
S3=('Dm','Bb','F','C','Dm','Bb','Gm','A');put(big,boom(),12*BAR,1.0);put(big,braam(38),12*BAR,.62);put(big,braam(38,2.4),12*BAR+3.0*B+2*BAR-3*B,.0)
for i,c in enumerate(S3):
    b=12+i;chord(c,b,1,.34 if i else .5,900,2600 if i<4 else 3400,.08);sub(CH[c][0]-12,b,1,.34)
    if i:put(dr,taiko(),b*BAR,.5);put(dr,taiko(92),b*BAR+2.5*B,.3);put(dr,taiko(80),b*BAR+3.5*B,.34)
    for e in range(16):
        if i>1:put(arp,pluck(CH[c][(0,2,3,4,3,2,1,3)[e%8]]+12,.3,2600),b*BAR+e*B/4,.10+.01*i)
for tm,m in zip((0,2,3,4,6,7),(74,77,76,72,74,77)):put(lead,(saw(hz(m),BAR*1.1,5,.08).T*adsr(int(BAR*1.1*R),.25,.9)).T,(12+tm)*BAR,.0 if tm==0 else .09)
put(big,riser(2.4),20*BAR-2.45,.3)
# 4. the demonstration: everything moves
S4=('Dm','Bb','F','C','Dm','Bb','C')
put(big,boom(3.5),20*BAR,.6)
mel=[(74,0,1.5),(77,1.5,.5),(81,2,1.5),(79,3.5,.5)]
for i,c in enumerate(S4):
    b=20+i;chord(c,b,1,.34,1800,4200,.05);last=i==6
    for e in range(8):
        if not last or e<6:put(low,pluck(CH[c][0]-12,.33,900)*1.6,b*BAR+e*B/2,.5)
    for q in range(4):
        if not last or q<3:put(dr,kick(),b*BAR+q*B,.62)
        if q%2:put(dr,taiko(150,.5)+np.pad(flt(rng.normal(size=int(.25*R)),'band',[900,6000])*np.exp(-tt(.25)*16),(0,int(.5*R)-int(.25*R))),b*BAR+q*B,.34)
    for e in range(16):
        if not last or e<12:put(arp,pluck(CH[c][(0,2,4,3,1,4,2,3)[e%8]]+12,.28,3600),b*BAR+e*B/4,.15);put(dr,hat(),b*BAR+e*B/4,.09 if e%4!=2 else .2,.35*(-1)**e)
    if i%2==0 and not last:
        for m,o,d in mel:put(lead,(saw(hz(m-(2 if i==2 else 0)),d*B*1.15+.3,5,.08).T*adsr(int((d*B*1.15+.3)*R),.03,.3)).T,b*BAR+o*B,.13)
put(big,riser(1.8),27*BAR-1.85,.3)
# 5. the end: it breathes, climbs, and says its name
put(big,boom(4.5),27*BAR,.5)
for b,c,g in((27,'Bb',.24),(28,'F',.26),(29,'C',.28),(30,'Dm',.32),(31,'Bb',.36)):
    chord(c,b,1,g,500+(b-27)*300,1400+(b-27)*700,.5);sub(CH[c][0]-12,b,1,.24+.02*(b-27),.3)
    for e in range(8):put(arp,pluck(CH[c][(0,2,3,4)[e%4]]+12,.5,1200+(b-27)*500),b*BAR+e*B/2,.11)
    if b>28:put(dr,taiko(),b*BAR,.3+.08*(b-29));put(dr,taiko(84),b*BAR+2*B,.24+.08*(b-29))
chord('C',32,1,.4,1200,5000,.1);sub(36,32,.8,.3)
for e in range(12):put(dr,taiko(70+e*2),32*BAR+e*B/4*1.0,.16+.03*e)
put(big,riser(2.3),33*BAR-2.4,.42)
put(big,boom(6.5),33*BAR,1.1);put(big,braam(38,4.5),33*BAR,.6);chord('Dm',33,2.2,.5,3500,500,.02);sub(38,33,2,.34)
for k,(m,tm) in enumerate(((74,0),(77,.3125),(81,.625),(86,.9375),(89,1.25))):put(lead,bell(m,4),33*BAR+.3+tm,.16,(-1)**k*.4)
mus=wet(pad,3.2,.5)+low+wet(arp,1.8,.45)+wet(dr,1.4,.22,3800)+wet(big,3.6,.35,3000)+wet(lead,3.4,.9)
# the low end breathes with the kick in the demonstration
g=np.ones(len(mus))
for i in range(27):
    a=int((20*BAR+i*B)*R);d=int(.3*R);g[a:a+d]*=.55+.45*np.linspace(0,1,d)**.7
mus=((mus-low).T*g).T+low;mus=flt(mus,'high',28)[:N];mus=np.tanh(mus/np.abs(mus).max()*1.9)*.8
# silence just before each blow
for h,w in((12*BAR,.34),(33*BAR,.3)):
    a=int((h-w)*R);b=int(h*R);mus[a:b]=(mus[a:b].T*np.linspace(1,0,b-a)**4).T
f=int(2.2*R);mus[-f:]=(mus[-f:].T*np.linspace(1,0,f)**1.4).T;sf.write('musica.wav',mus,R)
# effects
fx=bus()
def tick(f=2600):t=tt(.09);return np.sin(2*np.pi*f*t)*np.exp(-t*70)+.3*flt(rng.normal(size=len(t)),'high',4000)*np.exp(-t*140)
def tap():t=tt(.16);return np.sin(2*np.pi*(520*t-900*t*t))*np.exp(-t*34)+.4*flt(rng.normal(size=len(t)),'band',[1500,6000])*np.exp(-t*120)
def wake():t=tt(2.2);return sum(np.sin(2*np.pi*hz(m)*t+2*np.sin(3*t))*np.exp(-((t-.5-i*.13)/.45)**2) for i,m in enumerate((62,69,74,81)))*.3
def scan(d=1.1):t=tt(d);return np.sin(2*np.pi*(700*t+500*t*t))*adsr(len(t),.1,.3)*(.5+.5*np.sign(np.sin(2*np.pi*26*t)))*.35
put(fx,whoosh(2.6,.8),.5,.16,-.2);put(fx,wake(),3.0,.5);put(fx,whoosh(1.5,.6),11.0,.35);put(fx,whoosh(1.2),14.4,.5)
for i,tm in enumerate((15.6,16.35,17.1,17.85,18.55,19.25,19.95,20.9,21.6,22.3)):put(fx,tick(1900+(i*370)%1500),tm,.17,(-1)**i*.6)
put(fx,whoosh(.9,.85),29.0,.5)
put(fx,whoosh(1.2),38.8,.4)
for i in range(3):put(fx,scan(.8),40.1+i*.9,.13,(i-1)*.5)
for tm in(43.2,43.9):put(fx,tap(),tm,.42)
put(fx,bell(86,1.5),45.9,.14);put(fx,bell(81,1.5),45.75,.12)
for tm in(50,56.4,59.6,63):put(fx,whoosh(1.0,.5),tm-.5,.5)
for tm in(51.3,52.6,53.3,54.0,54.7,55.4,57.9,60.3,61.0,61.7,62.3):put(fx,tap(),tm,.3,.2)
put(fx,whoosh(1.4,.6),66.7,.4);put(fx,whoosh(3.2,.93),79.3,.45);put(fx,wake(),84.2,.28)
fx=wet(fx,1.9,.3)[:N];sf.write('efectos.wav',np.clip(fx,-1,1),R)
