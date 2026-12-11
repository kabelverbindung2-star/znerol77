import numpy as np, csv
from scipy.ndimage import median_filter
d=np.genfromtxt("bewegung.csv",delimiter=",",names=True)
t=d["t"]; df=d["diff"]; n=len(t)
med=median_filter(df,size=15,mode="nearest")
print("Spikes >3x lokaler Median (diff>1.0):")
for i in range(1,n):
    if df[i]>3*med[i] and df[i]>1.0: print(f"  f{i} t={t[i]:.2f} diff={df[i]:.2f} med={med[i]:.2f}")
sp=np.hypot(d["dx_per_f_k3"],d["dy_per_f_k3"])
print("Per 0.5s: t, mean diff, mean speed px/f, max speed")
for s in np.arange(0,38,0.5):
    m=(t>=s)&(t<s+0.5)
    print(f"  {s:5.1f} diff={df[m].mean():5.2f} spd={np.nanmean(sp[m]):5.2f} max={np.nanmax(sp[m]):5.1f} pk={np.nanmean(d['peak_k3'][m]):.2f}")
