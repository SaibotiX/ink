import subprocess,sys,os,re,xml.etree.ElementTree as ET
from concurrent.futures import ThreadPoolExecutor
out=sys.argv[1];want=[x.split(':') for x in sys.argv[2:]] # group:artifact:version; none: the Onyx pen SDK
REPOS=['https://repo1.maven.org/maven2/','https://dl.google.com/android/maven2/','https://repo.boox.com/repository/maven-public/']
SKIP=re.compile('junit' if want else r'batik|xmlgraphics|saxon|xmlresolver|twelvemonkeys|poi|fop|junit|test|lint|retrofit|okhttp|glide|dbflow|material|compose|jackson-databind|objenesis|javassist')
def curl(u,o=None):
    a=['curl','-fsSL','-m','180','--retry','2','--ciphers','ECDHE+AESGCM:ECDHE+CHACHA20',u]
    if o:a+=['-o',o]
    p=subprocess.run(a,capture_output=True);return p.stdout if p.returncode==0 else None
def ver(v):return [int(x) for x in re.findall(r'\d+',v or '')]
best={};skipped=set();missing=[]
def pom(k,v):
    g,a=k
    order=REPOS[::-1] if 'onyx' in g else REPOS
    for r in order:
        b=f"{r}{g.replace('.','/')}/{a}/{v}/{a}-{v}"
        d=curl(b+'.pom')
        if d:return b,d
    return None,None
todo=[((g,a),v) for g,a,v in want] or [(('com.onyx.android.sdk','onyxsdk-pen'),'1.5.9'),(('com.onyx.android.sdk','onyxsdk-device'),'1.3.7'),(('org.lsposed.hiddenapibypass','hiddenapibypass'),'4.3')]
urls={};pk={}
with ThreadPoolExecutor(12) as ex:
    while todo:
        batch=[]
        for k,v in todo:
            if SKIP.search(':'.join(k)):skipped.add(':'.join(k));continue
            if k in best and ver(best[k])>=ver(v):continue
            best[k]=v;batch.append((k,v))
        todo=[]
        for (k,v),(b,d) in zip(batch,ex.map(lambda x:pom(*x),batch)):
            if not d:missing.append((k,v));continue
            t=ET.fromstring(re.sub(rb'xmlns(:\w+)?="[^"]*"|xsi:schemaLocation="[^"]*"',b'',d))
            props={p.tag:p.text for p in (t.find('properties') if t.find('properties') is not None else [])}
            props.update({'project.version':v,'project.groupId':k[0]})
            sub=lambda s:re.sub(r'\$\{(.*?)\}',lambda m:props.get(m[1]) or m[0],s or '').strip()
            urls[k]=b;pk[k]=(t.findtext('packaging') or 'jar').strip()
            for e in t.findall('dependencies/dependency'):
                if e.findtext('scope') in('test','provided','system') or e.findtext('optional')=='true':continue
                vv=sub(e.findtext('version')).strip('[]()').split(',')[0]
                if vv and '$' not in vv:todo.append(((sub(e.findtext('groupId')),sub(e.findtext('artifactId'))),vv))
    def get(k):
        p=pk[k]
        if p=='pom':return None
        for e in (['aar','jar'] if p=='aar' else ['jar','aar']):
            f=f"{out}/{k[1]}-{best[k]}.{e}"
            if os.path.exists(f) or curl(urls[k]+'.'+e,f) is not None:return f
        missing.append((k,best[k]))
    fs=[f for f in ex.map(get,list(urls)) if f]
for f in sorted(fs):print(os.path.getsize(f)//1024,'K',os.path.basename(f))
print('SKIPPED',sorted(skipped));print('MISSING',missing)
