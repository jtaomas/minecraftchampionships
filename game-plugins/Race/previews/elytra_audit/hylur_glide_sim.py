import math, sys
# vanilla elytra tick (1.21): returns new v
def tick(v,pitch,yaw,rocket):
    px=math.radians(pitch); yw=math.radians(yaw)
    lx=-math.sin(yw)*math.cos(px); ly=-math.sin(px); lz=math.cos(yw)*math.cos(px)
    vx,vy,vz=v
    if rocket:
        vx+=lx*0.1+(lx*1.5-vx)*0.5; vy+=ly*0.1+(ly*1.5-vy)*0.5; vz+=lz*0.1+(lz*1.5-vz)*0.5
    d=math.hypot(lx,lz); hv=math.hypot(vx,vz); f4=math.cos(px)**2
    vy+=-0.08*(-1+f4*0.75)
    if vy<0 and d>0:
        dd=vy*-0.1*f4; vx+=lx*dd/d; vy+=dd; vz+=lz*dd/d
    if px<0 and d>0:
        dd=hv*-math.sin(px)*0.04; vx-=lx*dd/d; vy+=dd*3.2; vz-=lz*dd/d
    if d>0:
        vx+=(lx/d*hv-vx)*0.1; vz+=(lz/d*hv-vz)*0.1
    return (vx*0.99,vy*0.98,vz*0.99)
def fly(wps, start_v=(0,0,0.5), rockets=6, refill=(), verbose=False):
    """wps: list of (x,y,z) ring centres (feet ~ y). Pilot: yaw to next ring; pitch chosen to hit it; rocket when slow and need climb."""
    x,y,z=wps[0]; v=start_v; t=0; used=0; rk=rockets; rkt=0; log=[]
    yaw=math.degrees(math.atan2(-(wps[1][0]-x),wps[1][2]-z))
    for k in range(1,len(wps)):
        tx,ty,tz=wps[k]; st=t; u0=used
        while True:
            dx,dz=tx-x,tz-z; dh=math.hypot(dx,dz)
            if dh<3 or t>6000: break
            dy=ty-y
            want=math.degrees(math.atan2(dy,dh))   # climb angle needed
            yaw=math.degrees(math.atan2(-dx,dz))
            sp=math.sqrt(v[0]**2+v[2]**2)
            # pitch: if need to climb: pitch up (negative) up to 35deg when fast, else dive for speed
            if dy>1:
                pitch=-min(35,want+8) if sp>0.9 else 12
            else:
                # descending to ring: glide with speed; dive if the path is below
                pitch=max(-10,min(35,-want*0.6+ (6 if sp<0.7 else 0)))
            fire=False
            if rkt>0: fire=True; rkt-=1
            elif rk>0 and ((dy>0 and sp<0.85) or sp<0.55):
                rk-=1; used+=1; rkt=24; fire=True
            v=tick(v,pitch,yaw,fire)
            x+=v[0];y+=v[1];z+=v[2];t+=1
            if y<ty-12: break  # fell too low (would be a miss/fail)
        miss=y<ty-4 or math.hypot(tx-x,tz-z)>=6
        log.append((k,round(dh),round(y-ty,1),round(sp*20,1),used-u0,round((t-st)/20,1),miss))
        if k in refill: rk+=2
        y=max(y,ty)  # assume a respawn-free continuation (note misses)
    return t/20,used,log
if __name__=="__main__":
    import json
    na=[(-246,104,93),(-119,67,94),(-51,63,119),(5,81,189),(130,105,264),(199,111,286),(240,98,340),(221,78,389),(196,45,437),(209,25,537),(198,38,692),(175,51,778),(166,43,865)]
    rc=[(27,114,41),(130,95,90),(142,104,178),(160,110,244),(178,117,324),(150,105,375),(92,86,458),(50,65,542),(15,45,612),(-6,27,675),(-65,21,746),(-78,28,819),(-95,35,878),(-197,3,903)]
    for nm,w,ref in (("northarc",na,{2,4,6,8,10}),("ribcage",rc,{2,5,8,11})):
        for r0 in (0,2,6):
            tt,used,log=fly(w,rockets=r0,refill=ref)
            print(nm,"rockets",r0,"time",tt,"used",used)
        tt,used,log=fly(w,rockets=6,refill=ref)
        for l in log: print("  ring",l)
