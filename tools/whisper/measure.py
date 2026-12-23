"""How often a whisper is guessed wrong. The same rule as core/speech/Whisper.kt.

Usage: python measure.py FOLDER, with FLEURS recordings (CC BY 4.0) in FOLDER/he and FOLDER/en, 16 kHz.
The whispers are made from the same recordings: the pitch is replaced by noise. No real whisper was measured.
"""
import numpy as np, glob, sys
from scipy.io import wavfile
from scipy.signal import lfilter
from multiprocessing import Pool
R=16000; F=320; rng=np.random.default_rng(1)
def voicing(f):
    f=f-f.mean(); best=0
    for lag in range(R//350, 161):
        a=f[:F-lag]; b=f[lag:]; d=np.sqrt((a@a)*(b@b)); best=max(best,(a@b)/d if d>0 else 0)
    return best
def lpc(x,o=16):
    r=np.correlate(x,x,'full')[len(x)-1:len(x)+o]; r[0]=r[0]*1.001+1e-6
    a=np.zeros(o+1);a[0]=1;e=r[0]
    for i in range(1,o+1):
        k=-(r[i]+a[1:i]@r[i-1:0:-1])/e; n=a.copy(); n[1:i]+=k*a[i-1:0:-1]; n[i]=k; a=n; e*=1-k*k
    return a,max(e,0)
def whisper(x):
    out=np.zeros(len(x)); z=np.zeros(16); g=np.random.default_rng(3)
    for i in range(0,len(x)-F,F):
        a,e=lpc(x[i:i+F]*np.hanning(F)); y,z=lfilter([1],a,g.standard_normal(F)*np.sqrt(e/F*2.6),zi=z); out[i:i+F]=y
    return lfilter([1,-0.7],[1],out)*0.35
def share(x,cut):
    fr=x[:len(x)//F*F].reshape(-1,F); rms=np.sqrt((fr**2).mean(1)); floor=np.sort(rms)[len(rms)//10]
    act=np.where(rms>max(2.2*floor,60))[0]
    if len(act)<15: return None
    v=np.array([voicing(fr[i]) for i in act]); return [(v>c).mean() for c in cut]
CUT=[.65,.7,.75]
def one(p):
    _,x=wavfile.read(p); x=x.astype(float)
    if x.max()<=1.01: x*=32768
    x=x[:R*6]; g=np.random.default_rng(5); out=[]
    for room in (20,120):
        n=g.standard_normal(len(x))*room; out.append((share(x+n,CUT),share(whisper(x)+n,CUT)))
    return out
if __name__=='__main__':
    d=sys.argv[1]+'/'; ps=sum((sorted(glob.glob(d+l+'/**/*.wav',recursive=True))[:95] for l in('he','en')),[])
    with Pool(4) as p: res=p.map(one,ps)
    for r,room in enumerate((20,120)):
        n=np.array([x[r][0] for x in res if x[r][0]]); w=np.array([x[r][1] for x in res if x[r][1]])
        print('room',room,'normal',len(n),'whisper',len(w))
        for i,c in enumerate(CUT): 
            for t in (.2,.25,.3,.35,.4): print(f'  cut {c} share<{t}: normal called whisper {(n[:,i]<t).mean():.3f}  whisper missed {(w[:,i]>=t).mean():.3f}', end='' if t!=.4 else '\n')
