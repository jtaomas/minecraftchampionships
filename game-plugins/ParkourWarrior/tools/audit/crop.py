import gzip, struct, sys
# usage: crop.py in.mcmi.gz out.mcmdump.gz x0 y0 z0 x1 y1 z1
def read(path):
    with gzip.open(path,"rb") as f:
        assert f.read(4)==b"MCMI"; f.read(4)
        n=struct.unpack(">i",f.read(4))[0]; names=[]
        for _ in range(n):
            ln=struct.unpack(">H",f.read(2))[0]; names.append(f.read(ln).decode())
        m=struct.unpack(">i",f.read(4))[0]; d=f.read(m*10)
    for i in range(m):
        x,y,z,p=struct.unpack_from(">hhhi",d,i*10); yield x,y,z,names[p]
a=sys.argv; x0,y0,z0,x1,y1,z1=map(int,a[3:9])
out=[]
for x,y,z,nm in read(a[1]):
    if x0<=x<=x1 and y0<=y<=y1 and z0<=z<=z1:
        if "air" in nm.split("[")[0] : continue
        out.append("%d %d %d %s"%(x-x0,y-y0,z-z0,nm))
with gzip.open(a[2],"wt") as f:
    f.write("MCMDUMP 1 %d %d %d\n"%(x1-x0+1,y1-y0+1,z1-z0+1)); f.write("\n".join(out)+"\n")
print(len(out),"blocks")
