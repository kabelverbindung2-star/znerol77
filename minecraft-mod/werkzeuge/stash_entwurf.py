# Aufruf: python3 stash_entwurf.py dunkel ../src/client/resources/assets/survivalhelfer/bau/stash.txt
# Entwurf der grossen Stash -> plan.txt  (x h z zustand), symmetrisch in x (und meist in z)
import sys, collections
O='/tmp/'
L=19
P=[5,12,19]           # Saeulen
W='quartz_block'; WB='quartz_bricks'; WS='smooth_quartz'; PI='quartz_pillar'; C='calcite'
A='amethyst_block'; PU='purpur_block'; PP='purpur_pillar'; D='polished_deepslate'; DT='deepslate_tiles'
F='pearlescent_froglight'; S='sea_lantern'; G='purple_stained_glass'; M='magenta_stained_glass'
MODE=sys.argv[1] if len(sys.argv)>1 else 'dunkel'
if MODE=='dunkel': WAND='deepslate_tiles'; V1='deepslate_tiles'; V2='polished_deepslate'; VS='deepslate_tile'
else: WAND='white_concrete'; V1='white_concrete'; V2='calcite'; VS='smooth_quartz'
g={}
OPP={'east':'west','west':'east','north':'south','south':'north'}
def st(b,**k): return b+('['+','.join(f'{a}={v}' for a,v in k.items())+']' if k else '')
def spx(s):
    for a,b in (('facing=east','facing=west'),('facing=west','facing=east')):
        if a in s: s=s.replace(a,b); break
    if 'type=left' in s: s=s.replace('type=left','type=right')
    elif 'type=right' in s: s=s.replace('type=right','type=left')
    return s
def spz(s):
    for a,b in (('facing=north','facing=south'),('facing=south','facing=north')):
        if a in s: s=s.replace(a,b); break
    if 'type=left' in s: s=s.replace('type=left','type=right')
    elif 'type=right' in s: s=s.replace('type=right','type=left')
    return s
def p(x,h,z,s): g[(x,h,z)]=s
def px(x,h,z,s): p(x,h,z,s); (x and p(-x,h,z,spx(s)))
def pq(x,h,z,s): px(x,h,z,s); (z and px(x,h,-z,spz(s)))
def stair(m,f,o=False): return st(m+'_stairs',facing=f,half='top' if o else 'bottom')
def slab(m,t): return st(m+'_slab',type=t)
QS='smooth_quartz'
TOP=[13,13,13,13,12,12,11,11,10,9]
def top(x,z):
    t=TOP[abs(x)]
    r=max(abs(x),abs(z)) if abs(x)+abs(z)<=6 else 9
    if abs(z)<=4 and abs(x)<=4 and abs(x)+abs(z)<=6: t={4:14,3:15,2:16,1:17,0:17}[max(abs(x),abs(z))]
    return t
def innen(x,h,z): return abs(x)<=9 and abs(z)<=L and 1<=h<=top(x,z)
# --- Luft und Huelle
for x in range(-10,11):
    for z in range(-L-1,L+2):
        for h in range(0,20):
            if innen(x,h,z): p(x,h,z,'air')
for (x,h,z) in list(g):
    for d in ((1,0,0),(-1,0,0),(0,1,0),(0,-1,0),(0,0,1),(0,0,-1)):
        n=(x+d[0],h+d[1],z+d[2])
        if n not in g and not innen(*n):
            g[n]= WAND
def saeule(z): return abs(z) in P
def glut(x,z): pq(x,0,z,F)                 # Leuchtlinie im Boden
# --- Boden: heller Laeufer zwischen zwei Leuchtlinien, dunkle Seiten, in der Mitte ein Stern im Lichtring
for x in range(0,10):
    for z in range(0,L+1):
        jm=8.5 if z<12 else 15.5; d=x+abs(z-jm)          # Abstand zur Mitte des Jochs
        if x<=1: s=PU if d<=1.5 else DT
        elif x==2: glut(x,z); continue
        elif x==3: s=D
        elif x==4: s=D
        elif x<=6: s=D
        else: s=DT
        if saeule(z) and x<=1: s=WS if x else A
        if x in(7,8) and (saeule(z) or x==7 and 0): s=D
        pq(x,0,z,s)
# Stern: vier lange und vier kurze Spitzen, aussen herum der Ring, zu den beiden Nischen je zwei Leuchtlinien
for x in range(7):
    for z in range(7):
        r=(x*x+z*z)**.5; a,b=max(x,z),min(x,z)
        if r>=5.5: 
            if x>=5 and z==2 or 0: glut(x,z)
            elif x>=5 and z<2: pq(x,0,z,DT)
            elif x<=5 and z<=5: pq(x,0,z,D)
            continue
        if r>=4.45: glut(x,z); continue
        if r==0: s=F
        elif a==1: s=A
        elif a+2*b<=4: s=WS
        else: s=PU
        pq(x,0,z,s)
for x in (7,8):
    glut(x,2)
    for z in (0,1): pq(x,0,z,DT)
# --- Decke: dunkles Gewoelbe, heller Rundbogen ueber jedem Saeulenpaar, dazwischen ein Lichtband im First
for x in range(0,10):
    for z in range(0,L+1):
        t=top(x,z); kup=abs(z)<=4 and x<=4 and x+z<=6
        if kup: continue
        q=min(abs(z-i) for i in P)
        pq(x,t+1,z,W if x==2 and z>5 and q>1 else V1)
        if x in(8,7,5,3): pq(x,t,z,stair(VS,'east',True))
        if x<=1 and z>5 and q>=2: pq(x,t+1,z,G if x else F); x and pq(x,t+2,z,F)
        if saeule(z):
            pq(x,t+1,z,W)
for z in P:
    pq(5,11,z,W); pq(5,12,z,W); pq(4,12,z,W); pq(4,11,z,stair(QS,'east',True))
    pq(3,13,z,W); pq(3,12,z,stair(QS,'east',True)); pq(2,13,z,W); pq(1,13,z,slab(QS,'top')); pq(0,13,z,A)
    pq(0,12,z,st('amethyst_cluster',facing='down') if z<19 else 'air')
    pq(7,11,z,W); pq(7,10,z,stair(QS,'west',True)); pq(8,10,z,W)
# --- Kuppel
for x in range(0,6):
    for z in range(0,6):
        if not(abs(z)<=4 and x<=4 and x+z<=6): continue
        r=max(x,z); t=top(x,z)
        pq(x,t+1,z,{4:W,3:V2 if (x and z) else F,2:V1,1:G,0:G}[r])
        if r<=1: pq(x,t+2,z,F)
        # Kanten der Stufen: Licht in den Ecken
# Seitenflaechen der Kuppel
for (x,h,z),s in list(g.items()):
    if abs(x)<=5 and abs(z)<=5 and h>=14 and s==WAND: g[(x,h,z)]={14:W,15:V2,16:W,17:V1}.get(h,W)
for a in range(-3,4):
    if abs(a) in (1,3): 
        px(4,14,a,stair(QS,'east',True)); p(a,14,4,stair(QS,'south',True)); p(a,14,-4,stair(QS,'north',True))
# --- Wand hinter den Kisten und Saeulen
for z in range(0,L+1):
    for h in range(1,12):
        if h<=top(9,z): pq(10,h,z,WAND)
# Galerie
for z in range(0,L+1):
    pq(6,5,z,W)
    pq(5,5,z,stair('purpur','east',True))
    pq(7,5,z,WS); pq(8,5,z,F if min(abs(z-i) for i in P) in(2,3) or z<5 and z%2==0 else WS)
    pq(9,5,z,S if z>5 else WS)
    pq(6,6,z,'purple_stained_glass_pane')
    pq(6,11,z,W)                                       # Balken unter dem Gewoelbe
for z in (8,9,15,16): pq(6,4,z,st('end_rod',facing='down'))
# Saeulen: zwei tief, vom Boden bis zum Bogen, mit Fuss und Kapitell; dazwischen Rundboegen
for z in P:
    for h in range(1,12):
        if h<=10: pq(6,h,z,W if h in(5,) else PI)
        if h<=10: pq(5,h,z,PI if h not in(1,5) else (W if h==1 else A))
        if h<=9: pq(9,h,z,PI)
    pq(4,1,z,stair(QS,'east')); pq(4,5,z,stair(QS,'east',True)); pq(4,10,z,stair(QS,'east',True)); pq(4,11,z,W)
    for d,f in ((1,'north'),(-1,'south')):
        if abs(z+d)<=L:
            pq(6,1,z+d,stair(QS,f)); pq(5,1,z+d,stair(QS,f))
            pq(6,4,z+d,stair(QS,f,True)); pq(6,4,z+2*d,slab(QS,'top'))
            pq(6,10,z+d,stair(QS,f,True))
            pq(9,9,z+d,stair(QS,f,True))
# --- Kisten
DO=0
def kiste(x,h,z,f,t): p(x,h,z,st('chest',facing=f,type=t))
for s in (1,-1):
    f='west' if s>0 else 'east'
    for b in (-18,-11,6,13):
        for i in range(6):
            z=b+i; links=(i%2==1) if s>0 else (i%2==0)
            for h in (1,2,3,4,6,7,8):
                kiste(9*s,h,z,f,'left' if links else 'right'); DO+=1
            p(9*s,9,z,g.get((9*s,9,z)) if 'stairs' in g.get((9*s,9,z),'') else 'air')
# Lichtband ueber den oberen Kisten
for z in range(6,L):
    if not saeule(z): pq(10,9,z,F); 
# --- Vierung: Nischen unten, Fenster oben
for z in range(0,5):
    for h in (1,2,3,4): pq(10,h,z,D if h in(1,4) else PU)
    for h in (6,7,8,9): pq(10,h,z,W if z==4 or z==3 and h==9 else (M if z==0 else G))
    for h in (6,7,8,9):
        if g[(10,h,z)] in(G,M): pq(11,h,z,F)
for z in range(0,5): pq(9,5,z,WS)
# Gamble (Westen): zwei Dropper, der Knopf in der Mitte loest beide aus
for z in (-1,1): p(-10,2,z,st('dropper',facing='east'))
p(-10,2,0,A); p(-9,2,0,st('polished_blackstone_button',face='wall',facing='east')); p(-10,1,0,D); p(-10,3,0,F)
for z in range(-4,5):
    a=abs(z)
    if a==4:
        for h in (1,2,3): p(-9,h,z,PI)
        p(-9,4,z,W)
        continue
    p(-9,4,z,stair(QS,'west',True))
    p(-10,3,z,F if a in (0,2) else A); p(-10,1,z,PU if a<=1 else D)
    if a==2: p(-9,1,z,stair(QS,'west')); p(-9,2,z,st('end_rod',facing='up')); p(-9,3,z,stair(QS,'west',True)); p(-10,2,z,W)
    if a==3: p(-10,2,z,G); p(-10,3,z,G); p(-11,2,z,F); p(-11,3,z,F)
# Pearl (Osten)
for z in range(-3,4):
    [p(9,-k,z,'water') for k in range(6)]; [(p(8,-k,z,D),p(10,-k,z,D)) for k in range(1,7)]; p(9,-6,z,'soul_sand'); p(9,-7,z,D); p(9,1,z,st('birch_trapdoor',facing='west',half='bottom',open='true'))
    p(10,2,z,G); p(10,3,z,G); p(11,2,z,F); p(11,3,z,F); p(10,0,z,D)
for z in (-4,4):
    for k in range(1,7): p(9,-k,z,D)
    for h in (1,2,3): p(9,h,z,PI)
    p(9,4,z,W)
for z in range(-3,4): p(9,4,z,slab(QS,'top') if z%3 else st('amethyst_cluster',facing='down'))
# --- Leuchter
for h in (17,16,15): p(0,h,0,st('iron_chain',axis='y'))
def cl(x,h,z,f):
    if g.get((x,h,z))=='air': p(x,h,z,st('amethyst_cluster',facing=f))
R4=(('east',1,0),('west',-1,0),('south',0,1),('north',0,-1))
for h in (14,13,12): p(0,h,0,st('iron_chain',axis='y'))
for h,s in ((11,A),(10,F),(9,A)): p(0,h,0,s)
cl(0,8,0,'down')
for f,dx,dz in R4:
    for i in (1,2): p(dx*i,11,dz*i,st('end_rod',facing=f))
    p(3*dx,11,3*dz,A); cl(3*dx,10,3*dz,'down'); cl(3*dx,12,3*dz,'up'); cl(dx,9,dz,f)
    for s in (1,-1): p(3*dx+s*dz,11,3*dz+s*dx,slab(QS,'top')); p(2*dx+s*dz,11,2*dz+s*dx,slab(QS,'top'))
for x in (2,-2):
    for z in (2,-2): p(x,11,z,F); p(x,10,z,st('end_rod',facing='down')); cl(x,12,z,'up')
# --- Grosse Treppe und Balkon im Sueden
for z in (17,18,19):
    for x in range(0,6): px(x,5,z,WS if (x+z)%2 else C)
for x in range(0,3): px(x,6,17,'purple_stained_glass_pane')
for x in range(0,6): px(x,5,17,W)
for x in range(0,3): px(x,5,16,stair(QS,'south',True))
for x in (3,4,5):
    for i in range(5):
        z=12+i; h=1+i
        px(x,h,z,stair(QS if x!=4 else 'purpur','south'))
        for k in range(1,h): px(x,k,z,DT if k<h-1 else W)
        for k in range(h+1,h+4): px(x,k,z,'air')
for i in range(5): 
    px(2,1+i,12+i,'air')
px(5,6,17,'air'); px(4,6,17,'air'); px(3,6,17,'air')
for z in (17,18,19): px(6,6,z,'air')
px(6,6,19,'air')
for h in range(6,10): px(6,h,19,PI)
for x,z in ((5,11),(4,12),(5,18),(6,18),(4,19)):      # Saeulenfuss weg, wo Treppe und Kabine Platz brauchen
    if g[(x,1,z)].startswith('smooth_quartz_stairs') and z!=12: px(x,1,z,'air')
# unter dem Balkon: Auto-Regear. Notenblock -> Beobachter -> Redstone ueber den Werfern -> Ruestung
for x in range(0,3):
    for h in range(1,5): px(x,h,20,A if x==2 or h==4 else W)
    px(x,4,19,WS); px(x,4,18,WS)
for h in (1,2):
    p(-1,h,19,st('dispenser',facing='east')); p(1,h,19,st('dispenser',facing='west')); p(0,h,20,st('dispenser',facing='north'))
    px(1,h,18,PI)
p(0,3,19,F)
for x in (-1,0,1): p(x,3,20,'redstone_wire'); p(x,3,21,W); p(x,4,20,W)
p(-1,3,19,'redstone_wire'); p(1,3,19,'redstone_wire')
p(1,3,18,st('observer',facing='north')); p(1,3,17,'note_block'); p(-1,3,18,F); p(-1,3,17,A)
px(2,3,19,A); px(2,3,18,stair(QS,'south',True)); px(2,1,19,st('ender_chest',facing='north'))
p(0,0,19,A); px(1,0,19,M); p(0,4,17,st('end_rod',facing='down'))
# --- Rosette im Sueden und Norden
def rosette(z,mh,R=3):
    d=1 if z>0 else -1
    for x in range(-R-1,R+2):
        for h in range(mh-R-1,mh+R+2):
            r=((x*x)+(h-mh)**2)**.5; a,b=max(abs(x),abs(h-mh)),min(abs(x),abs(h-mh))
            if r<=R+.3:
                s=A if a==0 else (M if a+b<=R-1 else G)
                p(x,h,z,s); p(x,h,z+d,F)
            elif r<=R+1.2: p(x,h,z,W)
    p(0,mh,z-d,st('amethyst_cluster',facing='north' if d>0 else 'south'))
rosette(20,10,3); 
rosette(-20,11,2)
# --- Aquarium im Norden
for x in range(-5,6):
    for h in range(1,8):
        for z in (-19,-18):
            if abs(x)<=4 and h<=6: p(x,h,z,'water')
            else: p(x,h,z,W if h<7 else A)
        if abs(x)<=4 and h<=6: p(x,h,-17,'glass'); p(x,h,-20,'light_blue_stained_glass'); p(x,h,-21,F); 
        else: p(x,h,-17,PI if h<7 else A)
for x in range(-4,5):
    p(x,0,-19,F if x%2 else C); p(x,0,-18,C if x%2 else F); p(x,7,-18,F if x%2==0 else A); p(x,7,-19,F if x%2==0 else A)
    if x%2: p(x,1,-19,'seagrass')
for x in range(-5,6): p(x,8,-17,stair(QS,'north')); p(x,8,-18,WS); p(x,8,-19,WS)
for x in (-4,0,4): p(x,9,-18,st('amethyst_cluster',facing='up'))
for x in (-5,5): p(x,1,-16,stair(QS,'north')); p(x,6,-16,stair(QS,'north',True)); p(x,7,-16,A)
# Haengendes
for z in (8,9,15,16): pq(7,11,z,'air') if 0 else None
for z in (6,11,13,18): pq(8,4,z,st('end_rod',facing='down')) if 0 else None
EX=[('axolotl',-2,3,-19,0),('axolotl',2,4,-19,0),('axolotl',0,2,-19,0)]
for x,z,y in ((8,-5,-90),(8,5,-90),(-8,-5,90),(-8,5,90),(5,-14,-90),(-5,-14,90)): EX.append(('ruestung',x,1,z,-y if 0 else (90 if x>0 else -90)))
open(O+'extras.txt','w').write('\n'.join(' '.join(map(str,t)) for t in EX)+'\n')
with open(O+'plan.txt','w') as f:
    voll=lambda s: any(k in s for k in('air','stairs','slab','cluster','rod','redstone','pane','button','trapdoor','chest','water','chain','grass'))
    for (x,h,z),s in sorted(g.items(),key=lambda e:(voll(e[1]) and e[1]!='air','water' in e[1])): f.write(f'{x} {h} {z} {s}\n')
c=collections.Counter(s.split('[')[0] for s in g.values())
print('Zellen',len(g),'Luft',c['air'],'gebaut',len(g)-c['air'],'Doppelkisten',DO/2); print(dict(c.most_common()))

# plan.txt -> kompakte Ressource (Palette + Schichten)
c={}
for l in open(O+'plan.txt'):
    x,h,z,s=l.rstrip('\n').split(' ',3); c[(int(x),int(h),int(z))]=s
pal=sorted(set(c.values()),key=lambda s:(s!='air',s))
assert len(pal)<900
ch={s:chr(0x21+i) if 0x21+i<0x7f else chr(0xa1+i-94+(1 if 0xa1+i-94>=0xad else 0)) for i,s in enumerate(pal)}
xs=[k[0] for k in c]; hs=[k[1] for k in c]; zs=[k[2] for k in c]
out=[f'{min(xs)} {max(xs)} {min(hs)} {max(hs)} {min(zs)} {max(zs)} {len(pal)}']+[ch[s]+' '+s for s in pal]
for h in range(min(hs),max(hs)+1):
    for z in range(min(zs),max(zs)+1): out.append(''.join(ch[c[(x,h,z)]] if (x,h,z) in c else ' ' for x in range(min(xs),max(xs)+1)).rstrip())
out+=[l.strip() for l in open(O+'extras.txt')]
open(sys.argv[2],'w').write('\n'.join(out)+'\n'); print(len(pal),'Zustaende')
