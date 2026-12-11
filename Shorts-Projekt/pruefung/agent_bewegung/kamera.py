# Repliziert cameraKeys/sample/Orbit aus src/three/Scene.tsx (nur gelesen) -> Winkelgeschw. der Blickrichtung
import json, numpy as np, csv
tj=json.load(open("../../skript/timing.json")); L={l["id"]:l for l in tj["lines"]}
T=dict(vogel=L["s2"]["start"],feld=L["s3"]["start"],bauern=L["s4"]["start"],truck=L["s5"]["start"],jagd=L["s6"]["start"],jam=L["s7"]["start"],
 panzer=L["s8"]["start"],bilanz=L["s9"]["start"],twist=L["s10"]["start"],unddann=L["s10"]["start"]+1,praemie=L["s11"]["start"],ende=L["s12"]["start"],end=tj["total"])
cl=lambda x:min(1,max(0,x)); lerp=lambda a,b,u:a+(b-a)*u
def truckX(t):
    if t<T["twist"]-0.1: return lerp(-40,-5,1-(1-cl((t-(T["truck"]-0.4))/3.4))**3)
    return lerp(-5,55,cl((t-T["twist"]+0.1)/2.4)**2)
TZ=5
K=[(0,[1.5,2.25,1.3],[0.55,1.85,-3.1],40),(T["vogel"]-0.15,[1.0,2.15,-0.2],[0.55,1.95,-3.1],40),(T["vogel"]+0.5,[0.75,2.12,-0.9],[0.55,2.0,-3.1],40),
(T["feld"],[0.7,2.3,-0.6],[0.5,1.9,-3.4],42),(T["feld"]+1.3,[-1.5,8.5,7.5],[0,0.3,-8],46),(T["bauern"]-0.3,[1.5,6.8,5.8],[2.5,0.6,-7],46),
(T["bauern"]+0.7,[5.7,1.85,-4.7],[6.95,1.45,-1.15],42),(T["truck"]-0.1,[5.55,1.8,-4.4],[6.95,1.5,-1.15],42),
(T["truck"]+0.9,[-17,2.8,14.5],[truckX(T["truck"]+0.9),1.4,TZ],44),(T["truck"]+2.2,[-5.5,2.2,12.5],[truckX(T["truck"]+2.2)-0.5,1.6,TZ],44),
(T["jagd"]-0.7,[-2.2,1.35,8.8],[-5.7,2.25,TZ],44),(T["jagd"],[-2.0,1.45,8.4],[-5.7,2.35,TZ],44),
(T["jagd"]+1.0,[-9.5,6.2,12],[0.5,0.4,-6],46),(T["jam"]-0.15,[-8.8,5.6,11],[1.0,0.4,-6.5],46),
(T["jam"]+0.5,[-7.7,3.0,2.6],[-5.95,2.45,5],44),(T["panzer"]-0.55,[-7.55,2.95,2.75],[-5.95,2.45,5],44),
(T["panzer"]+0.65,[9.35,0.4,4.6],[9.0,1.65,0.2],46),(T["bilanz"]-0.3,[9.25,0.45,4.5],[9.0,1.9,1.6],46),
(T["bilanz"]+0.7,[0.2,1.95,11.4],[-2.6,1.6,7.4],42),(T["twist"]-0.3,[-5.2,1.85,11.6],[-2.7,1.6,7.4],42),
(T["twist"]+0.7,[-6,3.0,13.5],[truckX(T["twist"]+0.7),1.8,TZ],46),(T["unddann"]+0.3,[3.2,4.6,11.0],[6.6,1.3,0.2],46),
(T["praemie"]-0.1,[3.0,4.4,10.8],[6.6,1.3,0.2],46),(T["praemie"]+0.7,[-1.8,1.9,8.2],[-5.6,1.35,2.0],44),
(T["praemie"]+2.6,[1.6,2.0,8.2],[-0.6,1.35,2.0],44),(T["ende"]-0.4,[5.4,2.0,7.0],[6.6,1.55,0.4],44),
(T["ende"]+0.5,[3.5,1.9,7.0],[3.45,1.65,1.5],42),(T["ende"]+1.9,[3.5,1.95,6.6],[3.45,1.7,1.5],42),(T["end"],[2,9,19],[8,6,-40],46)]
ts=[k[0] for k in K]
def mono(ys,t):
    n=len(ts)
    if t<=ts[0]: return ys[0]
    if t>=ts[-1]: return ys[-1]
    i=0
    while t>ts[i+1]: i+=1
    d=lambda k:(ys[k+1]-ys[k])/(ts[k+1]-ts[k])
    def m(k):
        if k==0 or k==n-1: return 0
        a,b=d(k-1),d(k)
        if a*b<=0: return 0
        h0,h1=ts[k]-ts[k-1],ts[k+1]-ts[k]
        return 3*(h0+h1)/((2*h1+h0)/a+(h1+2*h0)/b)
    h=ts[i+1]-ts[i]; u=(t-ts[i])/h; u2=u*u; u3=u2*u
    return (2*u3-3*u2+1)*ys[i]+(u3-2*u2+u)*h*m(i)+(-2*u3+3*u2)*ys[i+1]+(u3-u2)*h*m(i+1)
def cam(t):
    p=np.array([mono([k[1][j] for k in K],t) for j in range(3)]); l=np.array([mono([k[2][j] for k in K],t) for j in range(3)])
    f=mono([k[3] for k in K],t)
    orb=0.075*np.sin(t*0.75)+0.03*np.sin(t*1.9+1); ox,oz=p[0]-l[0],p[2]-l[2]; push=1-0.035*np.sin(t*0.55)
    p[0]=l[0]+(ox*np.cos(orb)-oz*np.sin(orb))*push; p[2]=l[2]+(ox*np.sin(orb)+oz*np.cos(orb))*push
    fir=T["jagd"]<t<T["jam"]; sa=0.035 if fir else (0.06 if T["jam"]<t<T["jam"]+0.3 else 0)
    p[0]+=np.sin(t*61)*sa; p[1]+=np.sin(t*53+1)*sa
    return p,l,f
n=1136; R=[]
for i in range(n):
    p,l,f=cam(i/30); dvec=(l-p)/np.linalg.norm(l-p); R.append((p,dvec,f))
w=open("kamera_soll.csv","w"); cw=csv.writer(w); cw.writerow(["frame","t","ang_deg_per_f","pos_per_f","ang_acc"])
ang=np.zeros(n); pos=np.zeros(n)
for i in range(1,n):
    ang[i]=np.degrees(np.arccos(np.clip(R[i][1]@R[i-1][1],-1,1))); pos[i]=np.linalg.norm(R[i][0]-R[i-1][0])
acc=np.zeros(n); acc[2:]=np.abs(np.diff(ang)[1:])
for i in range(n): cw.writerow([i,f"{i/30:.3f}",f"{ang[i]:.3f}",f"{pos[i]:.4f}",f"{acc[i]:.3f}"])
print("keys:",[f"{x:.2f}" for x in ts])
for s in np.arange(0,38,0.5):
    m=slice(int(s*30),int(s*30)+15); print(f"{s:5.1f} ang={ang[m].mean():5.2f} max={ang[m].max():5.2f} pos={pos[m].mean():.3f} accmax={acc[m].max():.2f}")
