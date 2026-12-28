"""Trains the second model of a phrase, which hears it over music. The app uses it only while the phone plays something (MusicEar.kt).

    python music.py <folder> <phrase> [clips] [steps]

The folder is the one of wakeword.py after its training: voices/, the .onnx files, room-0.parquet to room-2.parquet and the numbers that
wakeword.py kept. It also needs dev_clips_info_FSD50K.json, from FSD50K.metadata.zip (zenodo.org/records/4060432), for the tags and licences.
Only CC0 songs of FSD50K's "dev" part are used, so that the "eval" part stays for testing.
"""
import inspect, io, json, os, pickle, random, re, sys
from multiprocessing import Pool
import numpy as np
import wakeword as w

TAGS = {'music', 'song', 'melody', 'beat', 'techno', 'loop', 'guitar', 'piano', 'synth', 'drum', 'drums', 'bass', 'house', 'jazz', 'rock', 'hip-hop', 'singing', 'vocal', 'vocals', 'choir'}
R = os.path.abspath(sys.argv[1]) if len(sys.argv) > 1 else '.'


def songs():
    import pyarrow.parquet as pq, soundfile
    from scipy.signal import resample_poly
    with open(f'{R}/dev_clips_info_FSD50K.json') as f:
        want = {k for k, v in json.load(f).items() if 'publicdomain/zero' in v['license'] and {t.lower() for t in v['tags']} & TAGS}
    out = []
    for i in range(3):
        for row in pq.read_table(f'{R}/room-{i}.parquet').to_pylist():
            if re.sub(r'\D', '', row['name'].split('/')[-1].split('.')[0]) not in want: continue
            try: a, rate = soundfile.read(io.BytesIO(row['audio']['bytes']), dtype='float32', always_2d=True)
            except Exception: continue
            a = a.mean(1); a = (a if rate == w.RATE else resample_poly(a, w.RATE, rate).astype('f4'))[:w.RATE * 12]
            if len(a) >= w.RATE // 2 and np.sqrt((a ** 2).mean()) > 1e-4: out.append((a / np.abs(a).max() * 30000).astype('i2'))
    return out


M=None


def music(n,r):
    """One clip again and again, sometimes two together, as loud all the time as a song is."""
    out=np.zeros(n,'f4')
    for _ in range(1 if r.random()<.5 else 2):
        a=M[r.integers(len(M))].astype('f4'); a=np.tile(a,n//len(a)+2); i=r.integers(0,len(a)-n); a=a[i:i+n]; out+=a/(np.sqrt((a**2).mean())+1e-3)*r.uniform(.4,1)
    return out/(np.sqrt((out**2).mean())+1e-6)


def one(j):
    voice,speaker,text,seed,snr,pos=j; r=np.random.default_rng(seed); c=w.speak(R,voice,text,speaker,r)
    if c is None or not w.RATE*.35<len(c)<w.RATE*(1.75 if pos else 3): return None
    before=int(r.uniform(1.6,2.4)*w.RATE); end=before+len(c); a=np.zeros(end+int(.7*w.RATE),'f4')
    wet=w.in_room(c,r) if r.random()<.6 else c; p=wet[:len(a)-before]; a[before:before+len(p)]=p
    m=music(len(a),r)
    if r.random()<.5: m=w.in_room(m,r)[:len(a)]
    if snr is None: snr=r.uniform(-7,14)
    a+=m*(np.sqrt((c**2).mean())+1e-6)/10**(snr/20)
    a=np.round(np.clip(a/np.abs(a).max()*10**(r.uniform(-22,-2)/20),-1,1)*32767)/32767
    f=w.features(a,R)
    if not pos: return snr,f
    first=-(-end//w.CHUNK)-1
    return snr,f,np.stack([f[i-w.WINDOW+1:i+1] for i in range(first,min(first+4,len(f)))])


def only_music(seed):
    """A minute of songs without the phrase. Without these, the model wakes from nearly every song."""
    r=np.random.default_rng(5000+seed); a=np.concatenate([music(w.RATE*8,r) for _ in range(8)])
    a=np.round(np.clip(a/np.abs(a).max()*10**(r.uniform(-24,-1)/20),-1,1)*32767)/32767
    return w.features(a,R)


def clips(name, count, seed, pos):
    random.seed(seed); names,weights=zip(*w.TRAIN_VOICES.items()); jobs=[]
    while len(jobs)<count:
        v,s=random.choices(names,weights)[0],random.randrange(50000)
        if v in w.SHARED: s=random.randrange(54)*2
        x=w.for_voice(v,random.choice(w.PHRASES[name]['say' if pos else 'not']))
        if x: jobs.append((v,s,x,seed*1000003+len(jobs),None,pos))
    with Pool(4) as p: return [g for g in p.imap_unordered(one,jobs,chunksize=8) if g]


if __name__=='__main__':
    name=sys.argv[2]; count=int((sys.argv+[0]*5)[3] or 7000); steps=int((sys.argv+[0]*5)[4] or 8000); M=songs(); print(len(M),'songs',flush=True)
    load=lambda n: pickle.load(open(f'{R}/{n}.pkl','rb'))
    over=np.concatenate([g[2] for g in clips(name,count,21,True) if len(g[2])==4 and g[0]>=1]) # Below 1 dB, the phrase can hardly be heard.
    with Pool(4) as p: alone=p.map(only_music,range(max(8,count//20)),chunksize=4)
    near=[g[1] for g in clips(name,count//2,22,False)]
    plain=np.concatenate([g[0] for g in load(f'{name}-train')]); extra=np.random.default_rng(0).integers(0,len(over),len(plain)//2)
    # A larger model and more good examples in every step than wakeword.py, and false wakes that weigh more at the end.
    exec(inspect.getsource(w.network).replace('width=48','width=96'),w.__dict__)
    exec(inspect.getsource(w.train).replace('len(positives), 256)','len(positives), 768)').replace('1.0 + 2.0 * step / steps','1.0 + 4.0 * step / steps'),w.__dict__)
    model=w.train(np.concatenate([plain,over[extra] if len(over)>len(extra) else over]),[*[np.load(f'{R}/{k}-train.npy') for k in('he','en')],np.concatenate(load(f'{name}-not-train')),np.load(f'{R}/words.npy'),*w.room_sounds(R),np.concatenate(near+alone)],steps,3)
    w.export(model,f'{R}/{name}_music.onnx',w.PHRASES[name]['name']); print('saved',f'{name}_music.onnx')
