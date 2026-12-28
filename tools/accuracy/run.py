"""Asks a Gemini model the questions of docs/ACCURACY.md, with the requests that the app itself makes.

python3 run.py MODEL MOST_QUESTIONS SECONDS_BETWEEN FOLDER
FOLDER has bodies.jsonl: one line for each question with kind, q, want, phone (what the phone did alone) and body (the app's request).
The key is not here. The network adds it to requests for Google's server.
"""
import json,sys,time,urllib.request,urllib.error,re,concurrent.futures as cf
D=sys.argv[4].rstrip('/')+'/'
model,most,gap=sys.argv[1],int(sys.argv[2]),float(sys.argv[3])
rows=[json.loads(l) for l in open(D+'bodies.jsonl')]
# commands the phone does alone never reach Gemini
rows=[r for r in rows if r['kind']!='commands' or not r['phone']]
if most<len(rows):
    c=[r for r in rows if r['kind']=='commands']; f=[r for r in rows if r['kind']=='facts' and not r['phone']]; rows=c[::4][:most//2]+f[::3][:most-most//2]
out=D+model+'.jsonl'
try: done={json.loads(l)['q'] for l in open(out)}
except FileNotFoundError: done=set()
def low(x):
    if isinstance(x,dict): return {k:(v.lower() if k=='type' and isinstance(v,str) else low(v)) for k,v in x.items()}
    return [low(v) for v in x] if isinstance(x,list) else x
def ask(r):
    b=r['body']; s=b.get('systemInstruction') or b.get('system_instruction')
    m=[{'role':'system','content':''.join(p.get('text','') for p in s['parts'])}]
    for c in b['contents']: m.append({'role':'user' if c['role']=='user' else 'assistant','content':''.join(p.get('text','') for p in c['parts'])})
    t=[{'type':'function','function':low(f)} for x in b.get('tools',[]) for f in x.get('functionDeclarations',[])]
    q={'model':model,'messages':m,'reasoning_effort':'low'}
    if t: q['tools']=t
    for n in range(4):
        t0=time.time()
        try:
            a=json.load(urllib.request.urlopen(urllib.request.Request('https://generativelanguage.googleapis.com/v1beta/openai/chat/completions',json.dumps(q).encode(),{'Content-Type':'application/json'}),timeout=60))
            c=a['choices'][0]['message']; return {'q':r['q'],'kind':r['kind'],'want':r['want'],'phone':r['phone'],'calls':[(x['function']['name'],x['function']['arguments']) for x in c.get('tool_calls') or []],'text':c.get('content') or '','s':round(time.time()-t0,2)}
        except urllib.error.HTTPError as e:
            x=e.read().decode(); print(model,e.code,' '.join(re.findall(r'"quotaId": "([^"]+)"|"quotaValue": "([^"]+)"|"message": "([^"]{0,140})',x)[-1]) if 'quotaId' in x else x[:250],flush=True)
            if e.code==429 and 'PerDay' in x or e.code in(400,404): return 'stop'
            time.sleep(15)
        except Exception as e: print(model,type(e).__name__,flush=True)
    return None
f=open(out,'a'); n=0; stop=False
with cf.ThreadPoolExecutor(4) as ex:
    futs=[]
    for r in rows:
        if r['q'] in done: continue
        if any(x.done() and x.result()=='stop' for x in futs): break
        futs.append(ex.submit(ask,r)); time.sleep(gap)
    for x in futs:
        v=x.result()
        if isinstance(v,dict): f.write(json.dumps(v,ensure_ascii=False)+'\n'); n+=1
print(model,'answered',n,'of',len(rows)-len(done))
