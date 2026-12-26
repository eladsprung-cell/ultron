"""Measures how well a phrase that the user recorded can wake Ultron, and makes own_words.bin for the app.

Run it in a folder that holds he/ and en/ (parts of FLEURS), voices/ (see wakeword.py), mel.onnx, embedding.onnx and room-0.parquet to room-2.parquet (see room_sounds in wakeword.py):
  python own_words.py features   sounds to numbers, about four minutes
  python own_words.py measure    learns 88 phrases from six recordings each, and counts misses and false wakes
  python own_words.py pack       writes own_words.bin
OwnWord.kt in the app learns with the same steps.
"""
import glob, os, pickle, struct, sys, warnings
import numpy as np
import wakeword as w
warnings.filterwarnings('ignore')
from multiprocessing import Pool
ROOT=os.getcwd()
def rooms(count=20000, piece=32):
    """Pieces of 2.6 seconds from all the room sounds. Without them a recorded phrase woke up to 21 times an hour from a door or music."""
    R=np.concatenate(w.room_sounds(ROOT)); starts=np.random.default_rng(5).choice(len(R)//piece,count//piece,replace=False)*piece
    return np.concatenate([R[i:i+piece] for i in starts]).astype('f4')
def neg(p):
    a=w.read(p); return len(a)/w.RATE, w.features(np.concatenate([np.zeros(8000,'f4'),a]),ROOT)
EN=["Okay computer","Hello my robot","Wake up buddy","Listen to me now"]
HE=["[[ʃalˈom ʁobˈot]]","[[hˈaj maχʃˈev]]","[[bˈokeʁ tˈov ʁobˈot]]","[[titʔoʁˈeʁ χavˈeʁ]]"]
def one(job):
    voice,sp,k,text,n=job; rng=np.random.default_rng(sp*100+k+(7 if 'l2' in voice else 0))
    from piper import PiperVoice,SynthesisConfig
    from scipy.signal import resample_poly
    t=w.for_voice(voice,text)
    clips=[]
    for i in range(n):
        a=None
        # The same person: only speed and tone of saying it change, not the pitch.
        class R:
            def uniform(s,a,b,*x): return rng.uniform(max(a,.85) if b==1.35 else a, 1.2 if b==1.35 else b)
            def choice(s,x): return 1
        a=w.speak(ROOT,voice,t,sp,R())
        if a is None: return None
        clips.append(a/np.abs(a).max()*rng.uniform(.1,.35))
    out=[]
    for i,a in enumerate(clips):
        rows=[]
        for noisy in (False,True):
            x=w.in_room(a,rng) if noisy or i%2 else a
            x=np.concatenate([np.zeros(int(w.RATE*2.2)+int(rng.integers(0,1280)),'f4'),x,np.zeros(8000,'f4')])
            p=np.sqrt((a**2).mean()); nz=w.noise(len(x),rng,[]); nz/=np.sqrt((nz**2).mean())+1e-9
            x=x+nz*p*10**(-(rng.uniform(5,12) if noisy else rng.uniform(22,35))/20)
            rows.append(w.features(x.astype('f4'),ROOT))
        out.append((len(a)/w.RATE,rows[0],rows[1]))
    return (voice,sp,k,out)
def make_features():
    import pickle
    fs={l:sorted(glob.glob(f'{l}/**/*.wav',recursive=True)) for l in ('he','en')}
    rng=np.random.default_rng(1); pick=[(l,f) for l in fs for f in rng.permutation(fs[l])[:330]]
    jobs=[(v,sp,k,t,14) for v,ss in (('en_GB-vctk-medium',range(3,99,12)),('en_US-l2arctic-medium',range(0,24,4))) for sp in ss for k,t in enumerate(EN+(HE if 'vctk' in v else []))]
    with Pool(4) as p:
        ph=p.map_async(one,jobs,1); ng=p.map(neg,[str(f) for _,f in pick],8); ph=ph.get()
    pickle.dump(([(l,)+n for (l,_),n in zip(pick,ng)],[x for x in ph if x]),open('f.pkl','wb'))
    print(sum(n[0] for n in ng)/3600,'hours',len(ph),'phrases')

mode=sys.argv[1] if __name__=='__main__' else ''
if mode=='features': make_features()
if mode in ('measure','pack'):
    neg,ph=pickle.load(open('f.pkl','rb')); rng=np.random.default_rng(0)
    neg=[(l,h,f.astype('f4')) for l,h,f in neg]
    idx=rng.permutation(len(neg)); cal=[neg[i] for i in idx[:len(neg)//2]]; ev=[neg[i] for i in idx[len(neg)//2:]]
    hours=sum(n[1] for n in ev)/3600
    C=np.concatenate([n[2] for n in cal]+[rooms()]); mu,sd=C.mean(0),C.std(0)+1e-3
    D,K,LAM=48,256,.1
    Z=(C-mu)/sd; Z/=np.linalg.norm(Z,axis=1,keepdims=True)+1e-6
    _,_,Vt=np.linalg.svd(Z-0,full_matrices=False) if D<96 else (0,0,np.eye(96)); V=Vt[:D].T.astype('f4')
    W=16
    def red(f):
        z=(f.astype('f4')-mu)/sd; z/=np.linalg.norm(z,axis=1,keepdims=True)+1e-6; return z@V
    Q=127/np.abs(Z@V).max()
    bigC=(np.round((Z@V)*Q)/Q).astype('f4'); bigE=np.concatenate([red(n[2]) for n in ev])
    def flat(F): return np.lib.stride_tricks.sliding_window_view(F,(W,D))[:,0].reshape(-1,W*D)
    X=flat(bigC)[::2].astype('f4'); nm=X.mean(0); Xc=X-nm; S=(Xc.T@Xc)/len(X)
    s,U=np.linalg.eigh(S); s,U=s[::-1][:K],U[:,::-1][:,:K]
    lam=LAM*np.trace(S)/len(S)
    lam_rest=(np.trace(S)-s.sum())/(len(S)-K)+lam
    def inv(x): p=U.T@x; return U@(p/(s+lam))+(x-U@p)/lam_rest
    lo=lambda z: np.minimum(z[1:],z[:-1])
    def slide(F,b): # same as flat(F)@b
        return flat(F)@b
if mode=='measure':
    res={}
    for v,sp,k,clips in ph:
        en=clips[:6]; te=clips[6:]
        P=np.concatenate([flat(red(h))[-7:-2] for d,f,g in en for h in (f,g)])
        b=inv(P.mean(0)-nm); b/=np.linalg.norm(b); b=b.astype('f4')
        c=lo(slide(bigC,b)); e=lo(slide(bigE,b)); pos=np.median([lo(slide(red(f),b)).max() for _,f,_ in en])
        oth=[c2 for (v2,s2,k2,cl) in ph if (v2,s2)==(v,sp) and k2!=k for c2 in cl[:4]]
        for m in (.1,.2,.3,.4):
            th=c.max()+m*max(0,pos-c.max()); fa=0; last=-99
            for h in np.flatnonzero(e>=th):
                fa+=h-last>25; last=h
            res.setdefault(m,[]).append((np.mean([lo(slide(red(t[1]),b)).max()<th for t in te]),np.mean([lo(slide(red(t[2]),b)).max()<th for t in te]),fa/hours,np.mean([lo(slide(red(o[1]),b)).max()>=th for o in oth]),(pos-c.max())/pos))
    for m,r in res.items():
        a=np.array(r); print(D,K,LAM,'m',m,'miss %.1f noisy %.1f false/h %.2f worst %.1f other %.1f'%(a[:,0].mean()*100,a[:,1].mean()*100,a[:,2].mean(),a[:,2].max(),a[:,3].mean()*100),'worst miss %.0f'%(a[:,:2].mean(1).max()*100),'lowest margin %.2f'%a[:,4].min())
if mode=='pack':
    with open('own_words.bin','wb') as f:
        f.write(struct.pack('<4i3f',D,K,W,len(bigC),float(Q),float(lam),float(lam_rest)))
        for a in (mu,sd,V.T.reshape(-1),nm,s): f.write(np.asarray(a,'<f4').tobytes())
        f.write(np.asarray(U.T.reshape(-1),'<f2').tobytes()); f.write(np.round(bigC*Q).clip(-127,127).astype('i1').tobytes())
    print(os.path.getsize('own_words.bin'),len(bigC))
