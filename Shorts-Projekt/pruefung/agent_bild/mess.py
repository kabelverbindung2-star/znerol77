import subprocess, numpy as np, sys
W,H=540,960; fps=4
p=subprocess.run(['ffmpeg','-v','error','-i','pruefung/vorschau2.mp4','-vf',f'fps={fps},scale={W}:{H}','-f','rawvideo','-pix_fmt','rgb24','-'],capture_output=True).stdout
fr=np.frombuffer(p,np.uint8).reshape(-1,H,W,3).astype(np.int16)
print("t  luma  sat  text%  bbox(y0-y1,x0-x1)  blau%imTextBox haut%imTextBox")
for i,f in enumerate(fr):
    r,g,b=f[...,0],f[...,1],f[...,2]
    mx=f.max(-1); mn=f.min(-1)
    luma=(0.299*r+0.587*g+0.114*b).mean()
    sat=((mx-mn)/np.maximum(mx,1)).mean()
    # Untertitelband 
    band=slice(int(H*0.55),int(H*0.75))
    white=(r>245)&(g>245)&(b>245); yel=(r>235)&(g>190)&(b<80)&(g<235)
    txt=(white|yel); txt[:band.start]=False; txt[band.stop:]=False
    ys,xs=np.nonzero(txt)
    if len(ys)<50: print(f"{i/fps:5.2f} {luma:5.1f} {sat:.2f}  -"); continue
    y0,y1,x0,x1=ys.min(),ys.max(),xs.min(),xs.max()
    pad=12; sub=f[max(0,y0-pad):y1+pad, max(0,x0-pad):x1+pad]
    sr,sg,sb=sub[...,0],sub[...,1],sub[...,2]
    blue=(sb>150)&(sb-sr>70)&(sb-sg>30)
    skin=(sr>170)&(sg>110)&(sg<190)&(sb>100)&(sb<170)&(sr-sb>30)&(sr-sb<90)
    print(f"{i/fps:5.2f} {luma:5.1f} {sat:.2f} {100*txt.mean():5.2f}  {y0*2}-{y1*2},{x0*2}-{x1*2}  {100*blue.mean():5.1f} {100*skin.mean():5.1f}")
