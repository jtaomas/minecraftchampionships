import sys,os,json; sys.path.insert(0,r'C:\Users\LeonS\AppData\Local\Temp\claude\3ce71e194a20101d\adb21d58-93cf-493d-abe5-7c5a160bc899\scratchpad\tsftools')
from interior import *
x0,x1,z0,z1,y0,y1=240,420,660,2100,0,250
w=tw.load(FOLDER,{0},{1,2,3,4}); b=w.get_box(x0,y0,z0,x1,y1,z1); al=airset(w); I=interior(b,al)
def clearance(M,cap=24):
    C=np.zeros(M.shape,np.int16); cur=M.copy()
    for k in range(1,cap):
        C[cur]=k
        p=np.pad(cur,1)
        cur=cur&p[:-2,1:-1]&p[2:,1:-1]&p[1:-1,:-2]&p[1:-1,2:]&p[:-2,:-2]&p[2:,2:]&p[:-2,2:]&p[2:,:-2]
        if not cur.any(): break
    return C
start=(323,229); path=[]; prev=start
for z in range(672,2096):
    M=I[:,z-z0,:]
    C=clearance(M)
    py,px=prev[1]-y0,prev[0]-x0
    ys,xs=np.nonzero(C>=1)
    if len(ys)==0: print('empty',z); break
    # candidates near previous within 9
    d=np.hypot(ys-py,xs-px)
    near=d<=9
    if not near.any(): print('lost',z,prev); break
    cy,cx=ys[near],xs[near]; cc=C[cy,cx]
    score=cc*3-np.hypot(cy-py,cx-px)*0.5
    i=np.argmax(score); prev=(int(cx[i])+x0,int(cy[i])+y0)
    path.append((prev[0],prev[1],z,int(cc[i])))
print(len(path),path[0],path[-1])
cl=np.array([p[3] for p in path]); print('clearance min/median',cl.min(),np.median(cl),'frac<3',(cl<3).mean(),'frac<5',(cl<5).mean())
json.dump(path,open('tsfimg/t1_path.json','w'))
