"""Makes what the app needs to learn a phrase that the user recorded, and measures how well such a phrase wakes Ultron.

Two ways of telling the phrase from other sounds are added up, because they make different mistakes:
  a direction in the numbers of the sound, which is computed on the phone from the user's six recordings (once 1, "lda" below), and
  a small network that puts the same phrase by the same person close together, and everything else far away (twice).

Run it in a folder that holds he/ and en/ (parts of FLEURS), voices/ (see wakeword.py), mel.onnx, embedding.onnx, room-0.parquet to room-2.parquet,
and he-train.npy, he-dev.npy, he-test.npy and the same for en (made by wakeword.py):
  python own_words.py features          88 phrases of 14 test speakers to numbers, about four minutes
  python own_words.py rooms             room sounds to numbers: "dev" clips to learn and choose from, "eval" clips only for the last test
  python own_words.py speak 1 1500      short phrases by the training voices, for 1500 seconds. Run it a few times with another first number
  python own_words.py train 420         trains the network for 420 seconds and writes own_net.pt and own_net.onnx
  python own_words.py measure choose    half of the speakers and the sounds for choosing. Every choice was made with this one
  python own_words.py measure test      everyone, and sounds that were not used for anything before
  python own_words.py pack              writes own_words.bin
OwnWord.kt in the app learns with the same steps.
"""
import glob, io, os, pickle, struct, sys, time, warnings
import numpy as np
import wakeword as w
warnings.filterwarnings('ignore')
from multiprocessing import Pool
ROOT=os.getcwd()
W,D,K,LAM=16,48,256,.3      # moments, numbers for each, directions kept, firmness
DIM=64                      # numbers that the network gives
CUT=13500                   # room clips from here on are only for choosing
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
    fs={l:sorted(glob.glob(f'{l}/**/*.wav',recursive=True)) for l in ('he','en')}
    rng=np.random.default_rng(1); pick=[(l,f) for l in fs for f in rng.permutation(fs[l])[:330]]
    jobs=[(v,sp,k,t,14) for v,ss in (('en_GB-vctk-medium',range(3,99,12)),('en_US-l2arctic-medium',range(0,24,4))) for sp in ss for k,t in enumerate(EN+(HE if 'vctk' in v else []))]
    with Pool(4) as p:
        ph=p.map_async(one,jobs,1); ng=p.map(neg,[str(f) for _,f in pick],8); ph=ph.get()
    pickle.dump(([(l,)+n for (l,_),n in zip(pick,ng)],[x for x in ph if x]),open('f.pkl','wb'))
    print(sum(n[0] for n in ng)/3600,'hours',len(ph),'phrases')


# ---------------------------------------------------------------- room sounds
def loudness(a): n=len(a)//w.CHUNK; return np.sqrt(((a[:n*w.CHUNK].reshape(n,-1)*32767)**2).mean(1))
def room(job):
    """One clip of FSD50K, loud and quiet, over a soft room noise."""
    import soundfile
    from scipy.signal import resample_poly
    data,seed=job; r=np.random.default_rng(seed)
    def hiss(n):
        s=np.fft.rfft(r.normal(size=n)); s/=np.maximum(np.arange(len(s)),1)**r.uniform(0,1.1); a=np.fft.irfft(s,n); return (a/(a.std()+1e-9)).astype('f4')
    try: a,rate=soundfile.read(io.BytesIO(data),dtype='float32',always_2d=True)
    except Exception: return None
    a=a.mean(1)
    if rate!=w.RATE: a=resample_poly(a,w.RATE,rate).astype('f4')
    a=a[:w.RATE*8]; p=np.sqrt((a**2).mean())
    if p<1e-5 or len(a)<800: return None
    out=[]
    for quiet in (False,True):
        lead=int(r.uniform(.5,2.2)*w.RATE); x=np.zeros(lead+len(a)+int(.4*w.RATE),'f4')
        x[lead:lead+len(a)]=a/p*np.exp(r.uniform(np.log(20),np.log(400)) if quiet else r.uniform(np.log(400),np.log(6000)))
        x+=hiss(len(x))*np.exp(r.uniform(np.log(3),np.log(60))); x=np.round(np.clip(x,-32767,32767))/32767
        f=w.features(x,ROOT); out.append((f,loudness(x)[:len(f)].astype('f4')))
    return out
def make_rooms():
    import pyarrow.parquet as pq
    jobs={'dev':[],'eval':[]}
    for i in range(3):
        for row in pq.read_table(f'room-{i}.parquet').to_pylist(): jobs['eval' if 'eval' in str(row['split']) else 'dev'].append((row['audio']['bytes'],len(jobs['dev'])+10**6*len(jobs['eval'])))
    for part,js in jobs.items():
        with Pool(4) as p: got=[g for g in p.imap(room,js,chunksize=16) if g]
        for q,kind in ((0,'loud'),(1,'quiet')): np.savez(f'cc0-{part}-{kind}.npz',f=np.concatenate([g[q][0] for g in got]),l=np.concatenate([g[q][1] for g in got]),n=np.array([len(g[q][0]) for g in got]))

# ---------------------------------------------------------------- phrases to train the network with
WORDS="hey hello okay yes please open close start stop good morning night dear little big happy brave silver golden dragon tiger monkey pilot captain doctor master friend brother sister garden window kitchen music radio thunder lightning ocean river mountain forest sunny winter summer apple banana cookie chicken pepper butter coffee water magic wizard rocket planet jupiter saturn venus galaxy shadow phoenix falcon eagle wolf charlie oliver emma sophia daniel michael jasper luna bella rosie max turbo nova atlas iris echo zero seven eleven ready steady go now then here there come back sit down stand up jump over listen carefully talk to me tell me something find my keys play the song what's new who are you where is it sparky ziggy pumpkin noodle pickle waffle bubbles sweetheart darling genius boss chief".split()
def phrases():
    r=np.random.default_rng(99); C="b v g d z ʒ χ t j k l m n s f p ts tʃ ʃ ʁ h".split(); V="a e i o u".split()
    def invented(): # The sounds of Hebrew
        n=int(r.choice([1,2,2,3])); s=[r.choice(C)+r.choice(V)+(r.choice(C) if r.random()<.35 else '') for _ in range(n)]; k=int(r.integers(max(0,n-2),n)); s[k]='ˈ'+s[k]; return ''.join(s)
    hebrew=[invented() for _ in range(90)]
    def phrase(i):
        n=int(r.choice([1,2,2,3,3,4]))
        if i%5>=3: return '[['+' '.join(r.choice(hebrew,min(n,3)))+']]'
        q=list(r.choice(WORDS,n))
        while sum(map(len,q))<7: q.append(str(r.choice(WORDS)))
        return ' '.join(q).capitalize()
    return [phrase(i) for i in range(900)]
# Voices whose recordings may be used, and of the shared one only the speakers that are not in the test.
VOICES=[('en_US-libritts_r-medium',904)]*6+[('en_GB-vctk-medium',109)]*3+[('en_US-arctic-medium',18)]
OTHER=[('es_ES-sharvard-medium',2),('pt_BR-faber-medium',1),('ro_RO-mihai-medium',1),('de_DE-thorsten_emotional-medium',8)]
def speak(shard,limit):
    begin=time.time(); every=phrases(); rng=np.random.default_rng(1000+shard); out=[]; part=0; os.makedirs('gen',exist_ok=True)
    def save(): pickle.dump(out,open(f'gen/{shard}-{part}.pkl','wb'))
    while time.time()-begin<limit:
        v,ns=VOICES[rng.integers(len(VOICES))]; he=rng.random()<.4
        if he and rng.random()<.35: v,ns=OTHER[rng.integers(len(OTHER))]
        sp=int(rng.integers(ns)); sp=sp//2*2 if v in w.SHARED else sp; pace=rng.uniform(.8,1.25)
        class Same: # one person: the speed changes only a little
            def uniform(s,a,b,*x): return pace*rng.uniform(.9,1.12) if b==1.35 else rng.uniform(a,b)
            def choice(s,x): return 1
        for i in rng.choice([i for i in range(900) if every[i].startswith('[[')==he],4,replace=False):
            text=w.for_voice(v,every[i])
            if text is None: continue
            for _ in range(5):
                a=w.speak(ROOT,v,text,sp,Same())
                if a is None or not w.RATE*.25<=len(a)<=w.RATE*2.2: continue
                a=a/np.abs(a).max()*rng.uniform(.03,.4); rows=[]
                for noisy in (False,True):
                    x=w.in_room(a,rng) if noisy or rng.random()<.5 else a
                    x=np.concatenate([np.zeros(w.RATE*2+int(rng.integers(0,1280)),'f4'),x,np.zeros(8000,'f4')]); nz=w.noise(len(x),rng,[]); nz/=np.sqrt((nz**2).mean())+1e-9
                    x=x+nz*np.sqrt((a**2).mean())*10**(-(rng.uniform(3,14) if noisy else rng.uniform(18,38))/20)
                    rows.append(w.features(np.clip(x,-1,1).astype('f4'),ROOT)[-26:])
                out.append((int(i),(v,sp),len(a)/w.RATE,rows[0],rows[1]))
        if len(out)>400: save(); part+=1; out=[]
    if out: save()

# ---------------------------------------------------------------- the sounds that are not the phrase
def moments(name): return np.load(f'{name}.npy',mmap_mode='r')
def speech(): return np.concatenate([moments('he-train'),moments('en-train')])
def clips(z,a=0,b=10**9):
    at=np.concatenate([[0],np.cumsum(z['n'])]); f=z['f']; l=z['l']; return [(f[at[i]:at[i+1]],heard(l[at[i]:at[i+1]])) for i in range(a,min(b,len(at)-1))]
def roomy(): return np.concatenate([z['f'][:np.cumsum(z['n'])[CUT-1]] for z in (np.load(f'cc0-dev-{k}.npz') for k in ('loud','quiet'))])
def pieces(x,count,seed,p=32): st=np.random.default_rng(seed).choice(len(x)//p,count//p,replace=False)*p; return np.concatenate([x[s:s+p] for s in st]).astype('f4')
def others(): return np.concatenate([pieces(speech(),40000,1),pieces(roomy(),20000,5)])

# ---------------------------------------------------------------- the network
def network(mu,sd):
    import torch; n=torch.nn
    class Net(n.Module):
        def __init__(s,h=96):
            super().__init__(); s.register_buffer('mu',torch.tensor(mu)); s.register_buffer('sd',torch.tensor(sd))
            s.a=n.Conv1d(96,h,1); s.b=n.Conv1d(h,h,3,padding=1); s.c=n.Conv1d(h,h,3,padding=1,stride=2); s.n1,s.n2,s.n3=n.BatchNorm1d(h),n.BatchNorm1d(h),n.BatchNorm1d(h); s.d=n.Linear(h*8,DIM); s.drop=n.Dropout(.15)
        def forward(s,x): # how many, 16, 96
            x=((x-s.mu)/s.sd).transpose(1,2); x=torch.relu(s.n1(s.a(x))); x=x+torch.relu(s.n2(s.b(x))); x=torch.relu(s.n3(s.c(s.drop(x)))); return n.functional.normalize(s.d(s.drop(x.flatten(1))),dim=1)
    return Net()
def train(limit,seed=2):
    import torch
    torch.manual_seed(seed); rng=np.random.default_rng(seed); by={}
    for f in glob.glob('gen/*.pkl'):
        for i,sp,_,a,b in pickle.load(open(f,'rb')): by.setdefault(sp,{}).setdefault(i,[]).append((a,b))
    people=[p for p in by if sum(len(q)>=3 for q in by[p].values())>=2]; rt=roomy(); st=speech(); mix=np.concatenate([pieces(st,60000,1),pieces(rt,30000,2)])
    net=network(mix.mean(0),mix.std(0)+1e-3); scale=torch.nn.Parameter(torch.tensor(2.7)); opt=torch.optim.AdamW(net.parameters(),2e-3,weight_decay=1e-2); opt.add_param_group({'params':[scale]}); begin=time.time(); k=0
    while time.time()-begin<limit:
        for q in opt.param_groups: q['lr']=2e-3*min(1,(k+1)/200)*(.5+.5*np.cos(np.pi*min(1,(time.time()-begin)/limit)))+1e-5
        X=[]; y=[]; c=0
        for j in rng.choice(len(people),min(24,len(people)),replace=False):
            sp=by[people[j]]
            for i in rng.permutation([i for i,q in sp.items() if len(q)>=3])[:3]:
                q=sp[i]
                for n in rng.choice(len(q),3,replace=False): f=q[n][rng.integers(2)]; e=len(f)-int(rng.integers(2,7)); X.append(f[e-W:e].astype('f4')); y.append(c)
                # The first half of the phrase is not the phrase.
                if rng.random()<.5: f=q[0][0]; e=len(f)-int(rng.integers(9,11)); X.append(f[e-W:e].astype('f4')); y.append(-2-len(y))
                c+=1
        X+=[st[s:s+W].astype('f4') for s in rng.integers(0,len(st)-W,500)]+[rt[s:s+W].astype('f4') for s in rng.integers(0,len(rt)-W,400)]; y+=[-10**6-i for i in range(900)]
        net.train(); e=net(torch.from_numpy(np.stack(X))); y=torch.tensor(y); s=e[y>=0]@e.T*scale.exp(); same=y[y>=0][:,None]==y[None]; self=torch.zeros_like(same); at=torch.nonzero(y>=0)[:,0]; self[torch.arange(len(at)),at]=True
        # Every pair of the same phrase against everything that is not that phrase.
        far=torch.logsumexp(s.masked_fill(same,-1e4),1,keepdim=True); loss=torch.nn.functional.softplus(far-s)[same&~self].mean(); opt.zero_grad(); loss.backward(); opt.step(); scale.data.clamp_(1.5,4); k+=1
    net.eval(); torch.save(net.state_dict(),'own_net.pt'); export()
def trained():
    import torch; net=network(np.zeros(96,'f4'),np.ones(96,'f4')); net.load_state_dict(torch.load('own_net.pt')); return net.eval()
def export():
    import torch; torch.onnx.export(trained(),torch.zeros(1,W,96),'own_net.onnx',input_names=['x'],output_names=['y'],dynamic_axes={'x':{0:'n'},'y':{0:'n'}},opset_version=17,dynamo=False)

# ---------------------------------------------------------------- learning one phrase, as the phone does it
def flat(F): return np.lib.stride_tricks.sliding_window_view(F,(W,F.shape[1]))[:,0].reshape(-1,W*F.shape[1])
def lower(z): return np.minimum(z[1:],z[:-1])
class Learner:
    def __init__(s):
        s.net=w.session('own_net.onnx'); C=others(); s.mu,s.sd=C.mean(0),C.std(0)+1e-3; z=s.normal(C); e,v=np.linalg.eigh(z.T@z); s.V=v[:,::-1][:,:D].astype('f4')
        s.Q=127/np.abs(z@s.V).max(); s.C=(np.round(z@s.V*s.Q)/s.Q).astype('f4'); X=flat(s.C)[::2]; s.nm=X.mean(0); S=np.zeros((W*D,W*D))
        for i in range(0,len(X),20000): q=X[i:i+20000]-s.nm; S+=q.T@q
        S/=len(X); e,U=np.linalg.eigh(S); s.e,s.U=e[::-1][:K].astype('f4'),U[:,::-1][:,:K].astype('f4'); s.lam=LAM*np.trace(S)/len(S); s.rest=(np.trace(S)-s.e.sum())/(len(S)-K)+s.lam
        s.N=(np.round(s.net_of(C)*127)/127).astype('f4'); s.memo={}
    def normal(s,f): z=(np.asarray(f,'f4')-s.mu)/s.sd; return z/(np.linalg.norm(z,axis=1,keepdims=True)+1e-6)
    def net_of(s,f): x=flat(np.asarray(f,'f4')).reshape(-1,W,96); return np.concatenate([s.net.run(None,{s.net.get_inputs()[0].name:x[i:i+4096]})[0] for i in range(0,len(x),4096)])
    def both(s,f):
        """The two kinds of numbers of every moment."""
        if id(f) not in s.memo: s.memo[id(f)]=(flat(s.normal(f)@s.V),s.net_of(f),f)
        return s.memo[id(f)][:2]
    def directions(s,x,b):
        """x, b: the numbers of the phrase, of both kinds. Each is measured by how much other sounds move it, and the network counts twice."""
        x=x-s.nm; p=s.U.T@x; a=(s.U@(p/(s.e+s.lam))+(x-s.U@p)/s.rest).astype('f4'); a=a/(flat(s.C)@a).std(); b=2*b/(s.N@b).std(); return a,b,lower(flat(s.C)@a+s.N@b).max()
    def learn(s,recordings):
        """recordings: pairs of a clean and a noisy version. Returns the two directions, and the scores of other sounds and of the phrase."""
        P=[s.both(h) for r in recordings for h in r]; a,b,low=s.directions(*(np.concatenate([p[k][-7:-2] for p in P]).mean(0) for k in (0,1)))
        high=np.median([lower(q[0]@a+q[1]@b).max() for q in P[::2]]); return a,b,low,max(high,low+1e-6)
def heard(l):
    """The moments that the phone listens to: it waits while it is quiet."""
    out=[]; floor=0.; q=0
    for x in l: floor=x if floor==0 else floor*.7+x*.3 if x<floor else floor*1.01; q=0 if x>max(floor*1.5,12) else q+1; out.append(q<=8)
    return np.array(out)
def wakes(z,ok,t):
    before=rest=n=0
    for x,o in zip(z,ok):
        if not o: continue
        if rest: rest-=1; before=-9; continue
        if x>=t and before>=t: n+=1; rest=25
        before=x
    return n
def measure(which):
    s=Learner(); _,ph=pickle.load(open('f.pkl','rb')); people=sorted({p[:2] for p in ph}); whole=lambda n: (np.asarray(moments(n)),np.ones(len(moments(n)),bool))
    if which=='choose':
        ph=[p for p in ph if people.index(p[:2])%2==0]; sets={'room':clips(np.load('cc0-dev-loud.npz'),CUT)+clips(np.load('cc0-dev-quiet.npz'),CUT),'speech':[whole('he-dev'),whole('en-dev')]}
    else: sets={'loud':clips(np.load('cc0-eval-loud.npz')),'quiet':clips(np.load('cc0-eval-quiet.npz')),'speech':[whole('he-test'),whole('en-test')]}
    ones=np.repeat(w.session('embedding.onnx').run(None,{'input_1':np.ones((1,76,32,1),'f4')})[0].reshape(1,96),15,0); limits=(1,.5,0) # the sensitivity
    rules=[s.learn([(f,g) for _,f,g in cl[:6]]) for *_,cl in ph]; at=[(.95-.6*m+.05)/2 for m in limits]
    miss=np.array([[[lower(s.both(c[k])[0]@a+s.both(c[k])[1]@b).max() for c in cl[6:]] for k in (1,2)] for (a,b,_,_),(*_,cl) in zip(rules,ph)]); lo_,hi_=(np.array([r[i] for r in rules])[:,None,None] for i in (2,3)); miss=(miss-lo_)/(hi_-lo_)
    A=np.stack([r[0] for r in rules],1); B=np.stack([r[1] for r in rules],1); false={}
    for name,sounds in sets.items():
        n=np.zeros((3,len(ph))); hours=sum(len(f) for f,_ in sounds)*.08/3600
        for f,ok in sounds:
            f=np.concatenate([ones,np.asarray(f,'f4')]); z=((flat(s.normal(f)@s.V)@A+s.net_of(f)@B)-lo_[:,0,0])/(hi_-lo_)[:,0,0]
            for i,t in enumerate(at):
                for j in np.flatnonzero((z>=t).sum(0)>1): n[i,j]+=wakes(z[:,j],ok,t)
        false[name]=n/hours
    for i,m in enumerate(limits): print('sensitivity',m,'missed %.1f%%, noisy %.1f%%, worst phrase %.0f%%'%(*(100*(miss<at[i]).mean((0,2))),100*(miss<at[i]).mean((1,2)).max()),'| false wakes an hour (worst phrase):',', '.join('%s %.2f (%.1f)'%(k,v[i].mean(),v[i].max()) for k,v in false.items()))
def pack():
    s=Learner()
    with open('own_words.bin','wb') as f:
        f.write(struct.pack('<5i3f',D,K,W,len(s.C),DIM,float(s.Q),float(s.lam),float(s.rest)))
        for a in (s.mu,s.sd,s.V.T.reshape(-1),s.nm,s.e): f.write(np.asarray(a,'<f4').tobytes())
        f.write(np.asarray(s.U.T.reshape(-1),'<f2').tobytes()); f.write(np.round(s.C*s.Q).clip(-127,127).astype('i1').tobytes()); f.write(np.round(s.N*127).astype('i1').tobytes())
    # The numbers that WakeTest compares with.
    x=np.sin(np.arange(W*96)*.37).astype('f4').reshape(W,96); q=s.both(x); print('small',q[0][0,:4],'net',q[1][0,:4])
    a,b,low=s.directions(q[0][0],q[1][0]); print('direction',a[:4],a[-1],'net',b[:4],'low',low)
if __name__=='__main__':
    mode,*rest=sys.argv[1:]
    {'features':make_features,'rooms':make_rooms,'speak':lambda:speak(int(rest[0]),float(rest[1])),'train':lambda:train(float(rest[0])),'measure':lambda:measure(rest[0]),'pack':pack}[mode]()
