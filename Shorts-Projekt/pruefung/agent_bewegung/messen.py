import numpy as np, subprocess, csv, sys
W,H=270,480
p=subprocess.run(["ffmpeg","-v","error","-i","/home/user/znerol77/Shorts-Projekt/pruefung/vorschau2.mp4","-vf",f"scale={W}:{H},format=gray","-f","rawvideo","-"],capture_output=True)
F=np.frombuffer(p.stdout,np.uint8).reshape(-1,H,W).astype(np.float32)
n=len(F); print(n)
diff=np.zeros(n); diff[1:]=np.abs(F[1:]-F[:-1]).mean(axis=(1,2))
Y0,Y1=145,285  # Band unter Infokarten/ueber Untertitel (obere Drittel enthaelt statische Overlays)
win=np.outer(np.hanning(Y1-Y0),np.hanning(W))
def pc(a,b):
    a=(a-a.mean())*win; b=(b-b.mean())*win
    A=np.fft.fft2(a); B=np.fft.fft2(b); R=A*np.conj(B); R/=np.abs(R)+1e-9
    r=np.real(np.fft.ifft2(R)); i=np.unravel_index(np.argmax(r),r.shape)
    dy,dx=[v if v<s//2 else v-s for v,s in zip(i,r.shape)]
    return dx,dy,r.max()
K=3
dx=np.full(n,np.nan); dy=np.full(n,np.nan); pk=np.full(n,np.nan)
for i in range(K,n):
    x,y,q=pc(F[i][Y0:Y1],F[i-K][Y0:Y1]); dx[i]=x/K; dy[i]=y/K; pk[i]=q
dxo=np.full(n,np.nan)
for i in range(K,n):
    x,y,q=pc(F[i][:H//3],F[i-K][:H//3]) if False else (0,0,0)
# also 1-frame shift for jitter
dx1=np.full(n,np.nan); dy1=np.full(n,np.nan)
for i in range(1,n):
    x,y,q=pc(F[i][Y0:Y1],F[i-1][Y0:Y1]); dx1[i]=x; dy1[i]=y
with open("/home/user/znerol77/Shorts-Projekt/pruefung/agent_bewegung/bewegung.csv","w",newline="") as f:
    w=csv.writer(f); w.writerow(["frame","t","diff","dx_per_f_k3","dy_per_f_k3","peak_k3","dx_1f","dy_1f"])
    for i in range(n): w.writerow([i,f"{i/30:.3f}",f"{diff[i]:.3f}",f"{dx[i]:.2f}",f"{dy[i]:.2f}",f"{pk[i]:.3f}",f"{dx1[i]:.0f}",f"{dy1[i]:.0f}"])
