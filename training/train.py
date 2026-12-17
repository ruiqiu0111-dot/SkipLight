"""Train the local close-icon classifier with synthetic data only. Python 3, Pillow, NumPy."""
import os
os.environ["OPENBLAS_NUM_THREADS"] = "2"
os.environ["OMP_NUM_THREADS"] = "2"
from pathlib import Path
import numpy as np
from PIL import Image, ImageDraw

def sample(rng, positive):
    # Supersample strokes, randomize ring, color, thickness, translation and clutter.
    c = 40
    img = Image.new("L", (80, 80), int(rng.integers(20, 120)))
    draw = ImageDraw.Draw(img)
    fg = int(rng.integers(165, 256))
    x, y = rng.integers(35, 46, size=2)
    r = int(rng.integers(26, 41))
    if rng.random() < .78:
        draw.ellipse((x-r, y-r, x+r, y+r), fill=int(rng.integers(5, 100)),
                     outline=fg if rng.random() < .55 else None, width=int(rng.integers(1, 5)))
    w = int(rng.integers(3, 9))
    a = int(rng.integers(10, 21))
    b = int(a * rng.uniform(.88, 1.12))
    label = 0 if positive else rng.integers(1, 12)
    def stroke(*coords):
        draw.line([(x+dx,y+dy) for dx,dy in coords],fill=fg,width=w)
    if label in [0, 1]: stroke((-a,-b),(a,b))
    if label in [0, 2]: stroke((a,-b),(-a,b))
    if label==3: stroke((-a,0),(a,0)); stroke((0,-a),(0,a))
    if label==4: stroke((-a,0),(-a//3,b),(a,-b))
    if label==5: stroke((-a,-b),(a,0),(-a,b))
    if label==6: stroke((-a,0),(a,0))
    if label==7: draw.ellipse((x-a,y-a,x+a,y+a),outline=fg,width=w)
    if label==8: stroke((0,-a),(0,a))
    if label==9:
        for _ in range(4): stroke(*rng.integers(-30,31,size=(2,2)))
    if label==10:
        stroke((-a,-b),(0,0),(-a,b)); stroke((a,-b),(0,0))
    arr = np.asarray(img.resize((16,16),Image.Resampling.BILINEAR), dtype=np.float32)
    arr = arr + rng.normal(0,rng.uniform(0,12),arr.shape)
    if rng.random()<.5: arr=255-arr
    return ((arr-arr.mean()) / max(10,arr.std())).ravel()

def dataset(seed, n):
    rng = np.random.default_rng(seed)
    labels = rng.integers(0,2,n)
    return np.array([sample(rng,b) for b in labels],np.float32),labels[:,None].astype('f')

def predict(x):
    h = np.maximum(0, x @ w1 + b1)
    return h, 1 / (1 + np.exp(-np.clip(h @ w2 + b2,-40,40)))

if __name__ == '__main__':
    rng = np.random.default_rng(1357)
    X,Y = dataset(92041,18000)
    w1 = rng.normal(0,.075,(256,32)).astype('f')
    w2 = rng.normal(0,.19,(32,1)).astype('f')
    b1 = np.zeros((1,32),'f')
    b2 = np.zeros((1,1),'f')
    for epoch in range(48):
        for sl in np.array_split(rng.permutation(len(X)), 100):
            x,y = X[sl],Y[sl]
            h,p = predict(x)
            dy = (p-y)/len(x)
            dh = (dy @ w2.T)*(h>0)
            rate = .12/(1+epoch*.03)
            w2 -= rate*h.T@dy
            b2 -= rate*dy.sum(0)
            w1 -= rate*x.T@dh
            b1 -= rate*dh.sum(0)
    x,y = dataset(5135,4000)
    _,p = predict(x)
    for cut in [.5,.95,.99]:
        print('threshold',cut,'TP FN TN FP',*[int(np.sum(((p>=cut)==guess)&(y==true)))
                   for guess,true in [(1,1),(0,1),(0,0),(1,0)]])
    dest = Path(__file__).resolve().parents[1]/'app/src/main/assets/close.bin'
    with dest.open('wb') as f:
        for param in [w1.T,b1,w2,b2]:
            f.write(param.astype('>f').tobytes())
