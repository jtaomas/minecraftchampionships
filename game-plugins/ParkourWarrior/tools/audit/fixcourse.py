import re,sys,shutil,os
m=sys.argv[1]; srcdir="maps/"+m; outdir="fixed/"+m; val=sys.argv[2]
bad=set()
for l in open(val,encoding='utf8'):
    mm=re.match(r"\s+ERROR ([A-Z0-9-]+)( step .*IMPOSSIBLE|: ending length)",l)
    if mm: bad.add(mm.group(1))
extra=set(sys.argv[3:])
bad|=extra
if os.path.exists(outdir): shutil.rmtree(outdir)
shutil.copytree(srcdir,outdir)
lines=open(srcdir+"/course.txt",encoding='utf8').read().split("\n")
out=[];skip=False;dropped=[];reset=[]
for l in lines:
    t=l.split()
    if t and t[0]=="section":
        if t[1] in bad: skip=True;dropped.append(t[1]);continue
    if skip:
        if l.strip()=="end": skip=False
        continue
    if t and t[0]=="builtin" and t[1] in bad: dropped.append(t[1]+"(builtin)");continue
    if t and t[0]=="classic":
        if t[1] in bad or t[1]!=t[2]: reset.append(t[1]+"<-"+t[2]);continue
    out.append(l)
open(outdir+"/course.txt","w",encoding='utf8').write("\n".join(out))
print(m,"bad:",sorted(bad));print(" dropped sections:",dropped);print(" classic remix lines removed:",reset)
