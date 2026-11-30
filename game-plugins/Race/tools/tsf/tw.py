import sys,os
sys.path.insert(0,r'C:\Users\LeonS\Desktop\Mcc\game-plugins\SurvivalGames\map_build')
import mcaworld
from mcaworld import World
def load(folder, rxs, rzs):
    w=World.__new__(World)
    w.folder=folder; w.pal=mcaworld.Palette(); w.chunks={}; w.region_files={}
    rd=os.path.join(folder,'region')
    for f in os.listdir(rd):
        if f.endswith('.mca'):
            p=f.split('.'); rx,rz=int(p[1]),int(p[2])
            if rx in rxs and rz in rzs:
                w.region_files[(rx,rz)]=os.path.join(rd,f)
    for (rx,rz),path in w.region_files.items(): w._load_region(rx,rz,path)
    return w
