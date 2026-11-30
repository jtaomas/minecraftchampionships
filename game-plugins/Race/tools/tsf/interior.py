import sys; sys.path.insert(0,r'C:\Users\LeonS\AppData\Local\Temp\claude\3ce71e194a20101d\adb21d58-93cf-493d-abe5-7c5a160bc899\scratchpad\tsftools'); sys.path.insert(0,r'C:\Users\LeonS\Desktop\Mcc\game-plugins\SurvivalGames\map_build')
import tw, numpy as np
FOLDER=r'C:\Users\LeonS\Desktop\Mcc\tsf_view'
NAMES=None
def airset(w):
    return np.array([n in ('minecraft:air','minecraft:cave_air','minecraft:void_air') for n in w.pal.names]+[True])
def interior(b, airlut):
    solid=~airlut[b]       # [y,z,x]
    # enclosure by solid in -x,+x,-y,+y within each z slice
    l=np.maximum.accumulate(solid,axis=2)
    r=np.maximum.accumulate(solid[:,:,::-1],axis=2)[:,:,::-1]
    d=np.maximum.accumulate(solid,axis=0)
    u=np.maximum.accumulate(solid[::-1],axis=0)[::-1]
    return (~solid)&l&r&d&u
