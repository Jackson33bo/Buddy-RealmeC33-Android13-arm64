# Narration + timing of every scene, line and word -> narracion.wav, ../remotion/src/time.json
import json,numpy as np,soundfile as sf
R=44100;BAR=2.5;n=441
# scene: start (in bars of the music), lines: (id, seconds after the scene starts or None = after the previous one + gap, gap, subtitles)
SC=[('gancho',0,[('a1',1.5,0,['Imagina tener una inteligencia artificial','que no necesite que hagas todo por ella...']),('a2',None,.55,['Que no se limite a darte respuestas.']),('a3',None,.55,['Sino que pueda pasar a la acción.'])]),
('problema',6,[('b1',.5,0,['Estamos acostumbrados a utilizar asistentes','que hablan, responden preguntas','y nos dan instrucciones.']),('b2',None,.6,['Pero... ¿por qué tenemos que hacerlo todo nosotros?'])]),
('vexa',12,[('c1',1.1,0,['Por eso nació VEXA.']),('c2',None,.9,['Un proyecto con una misión:','llevar la inteligencia artificial un paso más allá.']),('c3',None,.5,['Una IA que pueda comprender la pantalla,','interactuar con aplicaciones','y ayudarte a realizar tareas.'])]),
('demo',20,[('d1',1.2,0,['Desde controlar aplicaciones','hasta realizar tareas mediante instrucciones.']),('d2',9.4,0,['VEXA combina visión, inteligencia y autonomía','para convertir tus palabras en acciones.'])]),
('final',27,[('e1',.7,0,['Esto es mucho más que un asistente.']),('e2',None,.45,['Es una nueva manera','de interactuar con la tecnología.']),('e3',None,.5,['Todavía queda mucho por descubrir.']),('e4',None,.5,['Pero el futuro ya tiene nombre.']),('e5',15.0,0,['VEXA.'])])]
END=36
mix=np.zeros(int(END*BAR*R),np.float32);out=dict(end=END*BAR,bar=BAR,scenes=[],subs=[]);dur={}
for name,b,lines in SC:
    t0=b*BAR;out['scenes'].append(dict(name=name,start=t0));at=t0
    for k,off,gap,subs in lines:
        y,_=sf.read(f'tomas/{k}.wav',dtype='float32');q=np.where(np.abs(y)>.008)[0];y=y[max(0,q[0]-600):q[-1]+5000]
        e=np.array([np.sqrt((y[i:i+n]**2).mean()) for i in range(0,len(y)-n,n)]);y=y*.11/np.sqrt((e[e>.02]**2).mean());y*=np.minimum(1,np.arange(len(y))[::-1]/2500);y=.95*np.tanh(y/.95)
        at=t0+off if off is not None else at+gap;i0=int(at*R);mix[i0:i0+len(y)]+=y
        v=e>.018*(1 if e.max()<.5 else 1);runs=[];a=None
        for i,x in enumerate(v):
            if not x and a is None:a=i
            if x and a is not None:runs.append((i-a,a,i));a=None
        L=np.array([len(s.replace('IA','inteligenci'))for s in subs],float);ex=np.cumsum(L)/L.sum();cuts=[0];ends=[]
        for x in ex[:-1]:
            c=max(runs,key=lambda u:min(u[0],45)-abs((u[1]+u[2])/2/len(v)-x)*260);ends.append(c[1]);cuts.append(c[2])
        ends.append(len(v))
        for a,b_,s in zip(cuts,ends,subs):
            cv=np.cumsum(v[a:b_]);cv=cv/cv[-1];W=s.split();g=np.cumsum([0]+[len('i a' if w=='IA' else w)+1.5+(3 if w.endswith('...') else 0) for w in W]);g=g/g[-1]
            ws=[round(at+(a+int(np.searchsorted(cv,g[i]+1e-6)))*n/R,3) for i in range(len(W))]
            out['subs'].append(dict(id=k,start=round(at+a*n/R,3),end=round(at+b_*n/R,3),words=[[w,t] for w,t in zip(W,ws)]))
        at+=len(y)/R;dur[k]=round(at,2)
sf.write('seca.wav',mix,R);json.dump(out,open('../remotion/src/time.json','w'),ensure_ascii=False,indent=0)
for s in out['scenes']:print(s)
for s in out['subs']:print(s['id'],s['start'],s['end'],' '.join(w for w,_ in s['words']))
