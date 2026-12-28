/* Der Energiekern: ein Schwarm aus Lichtpunkten plus Plasma in der Mitte (WebGL, ohne Bibliothek).
   Jeder Zustand hat eine eigene Form. Die Formen werden über gefederte Gewichte gemischt, deshalb darf
   der Zustand jederzeit wechseln, auch mitten in einer Verwandlung. Ohne WebGL zeichnet ein 2D-Ersatz. */
(function () {
  "use strict";
  const NAMES = ["bereit", "hoert", "denkt", "arbeitet", "frage", "spricht", "aus"];
  // heiß, Grundfarbe, Funken | Drehtempo, Flusstempo, Plasmagröße
  const LOOK = {
    bereit:   [[.80, .95, 1.0], [.10, .42, 1.0], [1.0, .62, .22], .16, .55, .40],
    hoert:    [[.90, 1.0, .72], [.10, .78, .40], [.55, 1.0, .95], .30, 1.0, .30],
    denkt:    [[1.0, .93, .66], [.92, .54, .06], [.45, .75, 1.0], .42, 1.2, .20],
    arbeitet: [[1.0, .84, .70], [1.0, .27, .06], [1.0, .80, .30], 1.0, 1.7, .33],
    frage:    [[1.0, .86, .88], [1.0, .13, .29], [1.0, .70, .40], .25, 1.0, .0],
    spricht:  [[1.0, 1.0, 1.0], [.36, .55, 1.0], [.45, 1.0, .95], .22, 1.1, .24],
    aus:      [[.62, .67, .73], [.22, .26, .31], [.35, .38, .42], .03, .08, .0],
  };
  const COUNT = 15000, TAU = Math.PI * 2;

  const COMMON = `precision highp float;
    float flow(vec3 p, float t){            // weiches, billiges Rauschen aus verschachtelten Wellen
      vec3 q = p + .7*sin(p.yzx*1.7 + vec3(t, t*1.3+2., t*.8+4.));
      q += .45*sin(q.zxy*2.3 + vec3(-t*.9, t*.6, t*1.1));
      return (sin(q.x*1.3)+sin(q.y*1.5+1.)+sin(q.z*1.7+2.))/3.;
    }`;
  const VS = COMMON + `
    attribute vec3 aP; attribute vec4 aR; attribute vec3 aG;
    uniform float uT, uSpin, uL, uV, uE, uBoot, uKick, uPx, uMk, uW1[7], uW2[7];
    uniform vec2 uC, uS, uM;
    varying float vB, vK;
    const float TAU = 6.2831853;
    vec3 rx(vec3 p,float a){float s=sin(a),c=cos(a);return vec3(p.x,c*p.y-s*p.z,s*p.y+c*p.z);}
    vec3 ry(vec3 p,float a){float s=sin(a),c=cos(a);return vec3(c*p.x+s*p.z,p.y,c*p.z-s*p.x);}
    vec3 rz(vec3 p,float a){float s=sin(a),c=cos(a);return vec3(c*p.x-s*p.y,s*p.x+c*p.y,p.z);}
    void main(){
      float w[7]; float sum = 0.;
      for(int i=0;i<7;i++){ w[i]=max(0.,mix(uW1[i],uW2[i],aR.w)); sum+=w[i]; }
      vec3 P=vec3(0.); float B=0.;
      if(w[0]>.002){                                  // bereit: atmende Kugel mit wandernden Lichtadern
        float n=flow(aP*1.7,uT*.5), v=1.-abs(flow(aP*2.6+3.,uT*.42));
        float deep=step(.86,aR.y);
        vec3 p=aP*(1.+.13*n+.10*uL)*mix(1.,.45+.5*aR.x,deep);
        P+=w[0]*rx(ry(p,uSpin),.32); B+=w[0]*(.10+1.5*pow(v,9.)+.25*deep);
      }
      if(w[1]>.002){                                  // hört: Schallscheiben, die mit der Stimme ausschlagen
        float K=9., k=floor(aP.y*K+.5)/K, a=atan(aP.z,aP.x);
        float n=flow(vec3(cos(a)*1.9,sin(a)*1.9,k*5.),uT*1.6);
        float sp=pow(abs(n),1.4), r=sqrt(max(0.,1.-k*k*.92));
        r*=1.+uL*(.06+.62*sp)*(.55+.45*r)+.05*n;
        vec3 p=vec3(cos(a)*r,k*.98+(aR.z-.5)*.02+uL*.05*n,sin(a)*r)*.94;
        P+=w[1]*rx(ry(p,uSpin),.42); B+=w[1]*(.24+sp*(.5+1.6*uL));
      }
      if(w[2]>.002){                                  // denkt: endloser Knoten, durch den Licht läuft
        float u=aR.x*TAU+uT*.05, r=.66+.30*cos(3.*u);
        vec3 p=vec3(r*cos(2.*u),r*sin(2.*u),.36*sin(3.*u))*1.16;
        p+=aP*(.022+.16*aR.z*aR.z*aR.z);
        float f=pow(.5+.5*sin(u*3.-uT*2.6),5.);
        P+=w[2]*rx(ry(rz(p,uSpin*.6),.55*sin(uT*.33)),-.35+.25*sin(uT*.21)); B+=w[2]*(.16+1.25*f);
      }
      if(w[3]>.002){                                  // arbeitet: drei Kreiselringe um einen dichten Kern
        float g=floor(aR.y*4.2), a=aR.x*TAU; vec3 p; float b;
        if(g<2.5){
          float R=1.16-.21*g, dir=1.-2.*mod(g,2.);
          p=vec3(cos(a)*R,(aR.z-.5)*(.13-.02*g),sin(a)*R);
          float tr=fract(dir*a/TAU*(g<.5?3.:g<1.5?4.:2.)); b=.13+.95*tr*tr*tr*smoothstep(1.,.97,tr);
          p=ry(p,uSpin*(1.2+.5*g)*dir);
          p=rx(p,.35+g*1.05+uSpin*.45*dir); p=rz(p,g*.9+uSpin*.3);
        } else { p=ry(aP*(.40+.05*flow(aP*3.,uT*2.)),uSpin*2.); b=.45; }
        P+=w[3]*p; B+=w[3]*b;
      }
      if(w[4]>.002){                                  // frage: der Schwarm wird zum Fragezeichen
        vec3 p; float b;
        if(aR.y<.8){ p=vec3(aG.xy,(aR.z-.5)*.20)*(1.+.04*sin(uT*2.6)); p=ry(p,.42*sin(uT*.9)); b=.42+.6*pow(.5+.5*sin(aG.y*3.+uT*3.),3.); }
        else { float a=aR.x*TAU+uSpin; float R=1.34+.05*sin(a*3.+uT)+.05*aR.z; p=rx(vec3(cos(a)*R,0.,sin(a)*R),.30); b=.5; }
        P+=w[4]*p; B+=w[4]*b;
      }
      if(w[5]>.002){                                  // spricht: Wellen, die nach außen laufen
        float k=floor(sqrt(aR.x)*20.)/20.+.04, a=aR.w*TAU+k*2.;
        float s=sin(k*13.-uT*4.2), y=s*(.05+.24*uV)*(1.15-k*.6);
        vec3 p=vec3(cos(a)*k*1.30,y+(aR.z-.5)*.012,sin(a)*k*1.30);
        P+=w[5]*rx(ry(p,uSpin),.72); B+=w[5]*(.10+.95*pow(.5+.5*s,3.));
      }
      if(w[6]>.002){                                  // aus: zusammengesunkener, matter Ring
        float a=aR.x*TAU, R=.86+.05*(aR.z-.5)+.03*sin(a*2.+uT);
        P+=w[6]*rx(vec3(cos(a)*R,(aR.y-.5)*.05,sin(a)*R),.24); B+=w[6]*.34;
      }
      P/=max(sum,.001); B/=max(sum,.001);
      vec3 d=vec3(flow(aP*2.+7.,uT),flow(aP.yzx*2.+1.,uT),flow(aP.zxy*2.+4.,uT));
      P+=d*uE*(.25+.8*aR.z);                          // Verwirbelung während einer Verwandlung
      P*=1.+uKick*(.10+.55*aR.z*aR.z);
      float e=clamp(uBoot*1.7-aR.x*.7,0.,1.); e=1.-pow(1.-e,4.);
      vec3 far=ry(aP*(2.6+5.*aR.z),(1.-e)*3.);
      P=mix(far,P,e);
      float z=clamp(3.4/(3.4-P.z),.4,3.);
      vec2 q=P.xy*z, m=q-uM; float md=dot(m,m);
      q+=normalize(m+1e-4)*uMk*.26*exp(-md*7.);
      gl_Position=vec4(uC+q*uS,0.,1.);
      float front=smoothstep(-1.1,1.,P.z);
      vB=B*(.35+.95*front)*(.55+.9*aR.z)*mix(.0,1.,min(1.,uBoot*3.));
      vK=step(.955,aR.y)*step(.3,aR.z);
      gl_PointSize=max(1.,uPx*(.55+1.5*pow(aR.z,6.)+.5*min(B,1.5)+vK*.5)*z);
    }`;
  const FS = `precision mediump float; varying float vB,vK; uniform vec3 uA,uB,uD; uniform float uGain;
    void main(){ float d=length(gl_PointCoord-.5)*2.; float a=smoothstep(1.,.15,d);
      vec3 c=mix(uB,uA,clamp(vB*.75,0.,1.)); c=mix(c,uD,vK);
      c*=a*(vB+vK*.45)*uGain; gl_FragColor=vec4(c,0.); }`;
  const QVS = `attribute vec2 aQ; uniform vec2 uC,uS; varying vec2 p; void main(){ p=aQ*3.; gl_Position=vec4(uC+p*uS,0.,1.); }`;
  const QFS = COMMON + `varying vec2 p; uniform vec3 uA,uB; uniform float uT,uL,uN,uBoot,uGlow,uProg,uDial,uPxu,uKick;
    void main(){
      float r=length(p), a=atan(p.x,p.y); vec3 c=vec3(0.);
      float fade=smoothstep(3.,1.2,r);
      c+=uB*uGlow*(.30*exp(-r*1.9)+.10*exp(-r*.9))*fade;              // Schein in den Raum
      if(uN>.01){
        float s=uN*(1.+.45*uL+.5*uKick); vec3 q=vec3(p/s,0.);
        if(r<s*1.9){
          float z=sqrt(max(0.,1.-dot(q.xy,q.xy)*.8));
          float f=flow(vec3(q.xy*1.5,z*1.2),uT*1.3), g=flow(vec3(q.yx*2.6+f*1.4,z+uT*.2),-uT*.9);
          float edge=r/s+.13*f, body=smoothstep(1.02,.55,edge);
          float vein=pow(1.-abs(g),7.);
          c+=body*(uB*(.30+.35*f)+uA*vein*.85+uA*.55*exp(-edge*edge*5.));
          c+=uB*.8*exp(-pow((edge-.93)*7.,2.));                       // heller Rand
        }
      }
      if(uDial>.01){                                                   // feiner Skalenring, zugleich Fortschritt
        float n=120., k=(a/6.2831853+.5), id=floor(k*n), x=abs(fract(k*n)-.5)/n*6.2831853*r;
        float open=smoothstep(.110,.135,min(k,1.-k));                  // unten offen, dort steht der Text
        float big=step(mod(id,10.),.5), k2=(k-.125)/.75, on=uProg<0.?0.:step(k2,uProg);
        float len=.022+.03*big+.05*on, px=1./uPxu;
        float t=smoothstep(px*1.4,px*.5,x)*smoothstep(px,0.,abs(r-1.55)-len)*open;
        c+=t*mix(uB*(.35+.4*big),uA*1.1,on)*uDial;
      }
      float dn=fract(sin(dot(gl_FragCoord.xy,vec2(12.9898,78.233)))*43758.5453);
      c+=(dn-.5)/170.*step(.012,c.r+c.g+c.b);
      gl_FragColor=vec4(max(c,0.)*uBoot,0.);
    }`;

  function particles() {
    const p = new Float32Array(COUNT * 3), r = new Float32Array(COUNT * 4);
    const order = Uint32Array.from({ length: COUNT }, (_, i) => i);       // gemischt, damit auch ein Teil der Punkte die ganze Form zeigt
    for (let i = COUNT - 1; i > 0; i--) { const j = Math.random() * (i + 1) | 0, x = order[i]; order[i] = order[j]; order[j] = x; }
    for (let i = 0; i < COUNT; i++) {
      const n = order[i], y = 1 - 2 * (n + .5) / COUNT, s = Math.sqrt(1 - y * y), a = n * 2.399963;
      p[i * 3] = Math.cos(a) * s; p[i * 3 + 1] = y; p[i * 3 + 2] = Math.sin(a) * s;
      for (let k = 0; k < 4; k++) r[i * 4 + k] = Math.random();
    }
    return { p, r };
  }

  /* Punkte auf einem Fragezeichen, aus der eigenen Schrift abgetastet */
  function glyph() {
    const c = document.createElement("canvas"), n = 180; c.width = c.height = n;
    const x = c.getContext("2d", { willReadFrequently: true });
    x.font = "700 170px Anybody, 'Segoe UI', sans-serif"; x.textAlign = "center"; x.textBaseline = "alphabetic";
    const m = x.measureText("?"); x.fillText("?", n / 2, n / 2 + (m.actualBoundingBoxAscent - m.actualBoundingBoxDescent) / 2);
    const d = x.getImageData(0, 0, n, n).data, hit = [];
    for (let i = 0; i < n * n; i++) if (d[i * 4 + 3] > 128) hit.push(i);
    const g = new Float32Array(COUNT * 3);
    for (let i = 0; i < COUNT && hit.length; i++) {
      const h = hit[Math.random() * hit.length | 0];
      g[i * 3] = ((h % n) + Math.random() - n / 2) / n * 2.5; g[i * 3 + 1] = -((h / n | 0) + Math.random() - n / 2) / n * 2.5;
    }
    return g;
  }

  const spring = (v, target, k, c) => ({ step(dt) { this.vel += (k * (this.to - this.x) - c * this.vel) * dt; this.x += this.vel * dt; }, x: v, vel: 0, to: target });

  function create(canvas, opts) {
    const still = matchMedia("(prefers-reduced-motion: reduce)");
    let gl = null, prog = null, quad = null, buf = {}, two = null, dead = false;
    let state = "bereit", w1 = NAMES.map((_, i) => +!i), w2 = w1.slice(), colors = LOOK.bereit.slice(0, 3).map(c => c.slice());
    let t = 0, spin = 0, mic = 0, level = 0, voice = 0, kick = 0, tempo = LOOK.bereit[3], pace = LOOK.bereit[4], nuc = LOOK.bereit[5];
    let boot = opts.boot ? 0 : 1, booting = false, progress = -1, dial = 0, glow = 1;
    let W = 1, H = 1, dpr = 1, visible = true, focused = document.hasFocus(), last = 0, raf = 0, timer = 0, dirty = true;
    const box = { x: spring(0, 0, 90, 17), y: spring(0, 0, 90, 17), r: spring(100, 100, 90, 15) }; let placed = false;
    const mouse = { x: 0, y: 0, k: 0, to: 0 };
    const stats = { frames: 0, mode: "webgl", fps: 60, quality: 1 }; let slowFrames = 0, soft = false;

    function shader(type, src) {
      const s = gl.createShader(type); gl.shaderSource(s, src); gl.compileShader(s);
      if (!gl.getShaderParameter(s, gl.COMPILE_STATUS) && !gl.isContextLost()) throw new Error(gl.getShaderInfoLog(s));
      return s;
    }
    function link(vs, fs) {
      const p = gl.createProgram(); gl.attachShader(p, shader(gl.VERTEX_SHADER, vs)); gl.attachShader(p, shader(gl.FRAGMENT_SHADER, fs)); gl.linkProgram(p);
      if (!gl.getProgramParameter(p, gl.LINK_STATUS) && !gl.isContextLost()) throw new Error(gl.getProgramInfoLog(p));
      const u = {}, a = {};
      for (let i = 0, n = gl.getProgramParameter(p, gl.ACTIVE_UNIFORMS); i < n; i++) { const name = gl.getActiveUniform(p, i).name; u[name.replace("[0]", "")] = gl.getUniformLocation(p, name); }
      for (let i = 0, n = gl.getProgramParameter(p, gl.ACTIVE_ATTRIBUTES); i < n; i++) { const name = gl.getActiveAttrib(p, i).name; a[name] = gl.getAttribLocation(p, name); }
      return { p, u, a };
    }
    const data = particles(); let glyphData = null;
    function upload(name, arr) { buf[name] = buf[name] || gl.createBuffer(); gl.bindBuffer(gl.ARRAY_BUFFER, buf[name]); gl.bufferData(gl.ARRAY_BUFFER, arr, gl.STATIC_DRAW); }
    function init() {
      buf = {}; prog = link(VS, FS); quad = link(QVS, QFS);
      upload("aP", data.p); upload("aR", data.r); upload("aG", glyphData || glyph());
      upload("aQ", new Float32Array([-1, -1, 1, -1, -1, 1, 1, 1]));
      gl.enable(gl.BLEND); gl.blendFunc(gl.ONE, gl.ONE); gl.clearColor(0, 0, 0, 0); gl.disable(gl.DEPTH_TEST);
    }
    function fallback() {
      if (two) return;
      gl = null; stats.mode = "2d";
      if (canvas.getContext && !canvas.dataset.fresh) { const c = canvas.cloneNode(); c.dataset.fresh = "1"; canvas.replaceWith(c); canvas = c; }
      two = canvas.getContext("2d"); size();
    }
    try {
      if (opts.no3d) throw new Error("2D gewünscht");
      gl = canvas.getContext("webgl", { alpha: true, antialias: false, depth: false, stencil: false, premultipliedAlpha: true, powerPreference: "low-power" });
      if (!gl) throw new Error("kein WebGL"); init();
      const info = gl.getExtension("WEBGL_debug_renderer_info"), name = info ? String(gl.getParameter(info.UNMASKED_RENDERER_WEBGL)) : "";
      if (!opts.full && /swiftshader|llvmpipe|basic render|software/i.test(name)) { soft = true; stats.quality = .5; }   // keine Grafikkarte: sparsam
      canvas.addEventListener("webglcontextlost", e => { e.preventDefault(); dead = true; timerLost = setTimeout(() => { if (dead) { dead = false; fallback(); wake(); } }, 4000); });
      canvas.addEventListener("webglcontextrestored", () => { clearTimeout(timerLost); if (two) return; try { init(); dead = false; wake(); } catch (e) { dead = false; fallback(); } });
    } catch (e) { console.info("Energiekern im 2D-Modus:", e.message); fallback(); }
    let timerLost = 0;
    if (document.fonts) document.fonts.load("700 170px Anybody", "?").then(() => { glyphData = glyph(); if (gl && !dead) upload("aG", glyphData); dirty = true; wake(); }).catch(() => {});

    function size() {
      const w = innerWidth, h = innerHeight; W = w; H = h;
      dpr = Math.min(devicePixelRatio || 1, stats.quality < 1 ? 1 : 1.5); dpr *= Math.min(1, Math.sqrt(3.2e6 / (w * h * dpr * dpr)));
      const cw = Math.max(1, Math.round(w * dpr)), ch = Math.max(1, Math.round(h * dpr));
      if (canvas.width !== cw || canvas.height !== ch) { canvas.width = cw; canvas.height = ch; }
      dirty = true;
    }

    function update(dt) {
      const L = LOOK[state], i = NAMES.indexOf(state), quick = 1 - Math.exp(-dt * 8.5), slow = 1 - Math.exp(-dt * 3.6), calm = still.matches;
      let gap = 0;
      for (let k = 0; k < 7; k++) {
        const to = +(k === i);
        if (calm) { w1[k] = w2[k] = to; continue; }
        w1[k] += (to - w1[k]) * quick; w2[k] += (to - w2[k]) * slow; gap = Math.max(gap, Math.abs(to - (w1[k] + w2[k]) / 2));
      }
      for (let c = 0; c < 3; c++) for (let k = 0; k < 3; k++) colors[c][k] += (L[c][k] - colors[c][k]) * (calm ? 1 : 1 - Math.exp(-dt * 5));
      const ease = (a, b, s) => a + (b - a) * (1 - Math.exp(-dt * s));
      tempo = ease(tempo, L[3], 3); pace = ease(pace, L[4], 3); nuc = calm ? L[5] : ease(nuc, L[5], 5);
      const target = state === "hoert" ? mic : state === "bereit" ? mic * .55 : 0;
      level = ease(level, target, target > level ? 22 : 7);                       // schnell rauf, weich runter
      if (state === "spricht") { const v = .45 + .35 * Math.sin(t * 5.1) * Math.sin(t * 2.3 + 1) + .2 * Math.sin(t * 11.3); voice = ease(voice, Math.max(.08, v), 14); } else voice = ease(voice, 0, 6);
      kick = calm ? 0 : ease(kick, 0, 5.5);
      dial = ease(dial, progress >= 0 ? 1 : state === "aus" ? .18 : .55, 4);
      glow = ease(glow, state === "aus" ? .25 : 1, 4);
      mouse.k = ease(mouse.k, mouse.to, 7);
      if (!calm) { t += dt * pace; spin += dt * tempo; } else t = Math.max(t, 3);
      if (booting) { boot = Math.min(1, boot + dt / 1.5); if (boot === 1) booting = false; }
      for (const s of [box.x, box.y, box.r]) if (calm) { s.x = s.to; s.vel = 0; } else { const n = Math.ceil(dt / .012); for (let k = 0; k < n; k++) s.step(dt / n); }
      return Math.sin(Math.min(1, gap) * Math.PI) * .42;                           // am stärksten mitten im Wechsel
    }

    function draw(energy) {
      const cx = box.x.x / W * 2 - 1, cy = 1 - box.y.x / H * 2, r = Math.max(1, box.r.x), sx = r / W * 2, sy = r / H * 2;
      gl.viewport(0, 0, canvas.width, canvas.height); gl.clear(gl.COLOR_BUFFER_BIT);
      let u = quad.u; gl.useProgram(quad.p);
      gl.bindBuffer(gl.ARRAY_BUFFER, buf.aQ); gl.enableVertexAttribArray(quad.a.aQ); gl.vertexAttribPointer(quad.a.aQ, 2, gl.FLOAT, false, 0, 0);
      gl.uniform2f(u.uC, cx, cy); gl.uniform2f(u.uS, sx, sy); gl.uniform3fv(u.uA, colors[0]); gl.uniform3fv(u.uB, colors[1]);
      gl.uniform1f(u.uT, t); gl.uniform1f(u.uL, Math.max(level, voice * .5)); gl.uniform1f(u.uN, nuc); gl.uniform1f(u.uBoot, Math.max(0, boot * 1.6 - .6)); gl.uniform1f(u.uGlow, glow);
      gl.uniform1f(u.uProg, progress < 0 ? -1 : progress); gl.uniform1f(u.uDial, dial); gl.uniform1f(u.uPxu, r * dpr); gl.uniform1f(u.uKick, kick);
      gl.drawArrays(gl.TRIANGLE_STRIP, 0, 4);
      if (quad.a.aQ !== prog.a.aP) gl.disableVertexAttribArray(quad.a.aQ);
      u = prog.u; gl.useProgram(prog.p);
      for (const [n, s] of [["aP", 3], ["aR", 4], ["aG", 3]]) { gl.bindBuffer(gl.ARRAY_BUFFER, buf[n]); gl.enableVertexAttribArray(prog.a[n]); gl.vertexAttribPointer(prog.a[n], s, gl.FLOAT, false, 0, 0); }
      gl.uniform2f(u.uC, cx, cy); gl.uniform2f(u.uS, sx, sy); gl.uniform1fv(u.uW1, w1); gl.uniform1fv(u.uW2, w2);
      gl.uniform1f(u.uT, t); gl.uniform1f(u.uSpin, spin); gl.uniform1f(u.uL, level); gl.uniform1f(u.uV, voice); gl.uniform1f(u.uE, energy); gl.uniform1f(u.uBoot, boot); gl.uniform1f(u.uKick, kick);
      gl.uniform2f(u.uM, (mouse.x - box.x.x) / r, (box.y.x - mouse.y) / r); gl.uniform1f(u.uMk, mouse.k);
      const px = Math.min(2.0, Math.max(1.1, .7 + r / 170)) * dpr; gl.uniform1f(u.uPx, px);
      gl.uniform1f(u.uGain, Math.min(1.35, Math.max(.42, r / 150)));
      gl.uniform3fv(u.uA, colors[0]); gl.uniform3fv(u.uB, colors[1]); gl.uniform3fv(u.uD, colors[2]);
      gl.drawArrays(gl.POINTS, 0, COUNT * stats.quality | 0);
      for (const n of ["aP", "aR", "aG"]) gl.disableVertexAttribArray(prog.a[n]);
    }

    /* Ersatz ohne WebGL: gleiche Idee, weniger Punkte */
    function draw2d() {
      const c = two, r = box.r.x, X = box.x.x, Y = box.y.x, col = (a, o) => `rgba(${a.map(v => v * 255 | 0)},${o})`;
      c.setTransform(dpr, 0, 0, dpr, 0, 0); c.clearRect(0, 0, W, H); c.globalCompositeOperation = "lighter";
      const g = c.createRadialGradient(X, Y, 0, X, Y, r * 1.9); g.addColorStop(0, col(colors[1], .34 * glow)); g.addColorStop(.5, col(colors[1], .08 * glow)); g.addColorStop(1, col(colors[1], 0));
      c.fillStyle = g; c.fillRect(X - r * 2, Y - r * 2, r * 4, r * 4);
      if (nuc > .02) { const s = r * nuc * (1 + level * .5 + kick * .5), k = c.createRadialGradient(X, Y, 0, X, Y, s); k.addColorStop(0, col(colors[0], .95)); k.addColorStop(.45, col(colors[1], .7)); k.addColorStop(1, col(colors[1], 0)); c.fillStyle = k; c.beginPath(); c.arc(X, Y, s, 0, TAU); c.fill(); }
      const G = glyphData || (glyphData = glyph()), step = COUNT / 1100 | 0, ca = Math.cos(spin), sa = Math.sin(spin);
      for (let j = 0; j < COUNT; j += step) {
        const px = data.p[j * 3], py = data.p[j * 3 + 1], pz = data.p[j * 3 + 2], q0 = data.r[j * 4], q1 = data.r[j * 4 + 1], q2 = data.r[j * 4 + 2], mix = data.r[j * 4 + 3];
        let x = 0, y = 0, z = 0; const a = q0 * TAU;
        for (let k = 0; k < 7; k++) {
          const w = w1[k] + (w2[k] - w1[k]) * mix; if (w < .01) continue;
          let ax, ay, az;
          if (k === 0 || k === 1) { const n = Math.sin(px * 3 + t) * Math.sin(py * 4 - t * .7), yy = k ? Math.round(py * 7) / 7 : py, f = 1 + .08 * n + level * (k ? Math.abs(n) : .1), rr = k ? Math.sqrt(Math.max(0, 1 - yy * yy)) / Math.max(.05, Math.sqrt(1 - py * py)) : 1; ax = px * f * rr; ay = yy; az = pz * f * rr; }
          else if (k === 2) { const R = .74 + .33 * Math.cos(3 * a); ax = R * Math.cos(2 * a) + px * .05; ay = R * Math.sin(2 * a) + py * .05; az = .4 * Math.sin(3 * a); }
          else if (k === 3) { const b = q1 * 3 | 0, R = 1.15 - b * .2, m = spin * (b + 1) * .5 + b; ax = Math.cos(a) * R; ay = Math.sin(a) * R * Math.cos(m); az = Math.sin(a) * R * Math.sin(m); }
          else if (k === 4) { x += w * G[j * 3]; y += w * G[j * 3 + 1]; continue; }
          else if (k === 5) { const R = Math.round(Math.sqrt(q0) * 12) / 12 * 1.25, b = q1 * TAU; ax = Math.cos(b) * R; ay = Math.sin(b) * R * .6 + Math.sin(R * 11 - t * 5) * .14 * (voice + .2); az = 0; x += w * ax; y += w * ay; continue; }
          else { x += w * Math.cos(a) * .86; y += w * Math.sin(a) * .2; continue; }
          x += w * (ax * ca + az * sa); y += w * ay; z += w * (az * ca - ax * sa);
        }
        const e = 1 + kick * .5 * q2 + (1 - boot) * (2 + q2 * 5), s = .8 + q2 * 1.3;
        c.fillStyle = col(q1 > .95 ? colors[2] : q2 > .6 ? colors[0] : colors[1], (.25 + .4 * (z + 1)) * boot);
        c.fillRect(X + x * r * e, Y - y * r * e, s, s);
      }
    }

    const moving = () => booting || kick > .02 || Math.abs(box.r.vel) + Math.abs(box.x.vel) + Math.abs(box.y.vel) > 4 || w2[NAMES.indexOf(state)] < .97;
    const rate = () => Math.min(soft ? 30 : 60, wish()), wish = () => state === "aus" && !moving() ? 12 : moving() ? 60 : !focused ? 24 : state === "bereit" ? (level > .04 || mouse.k > .05 ? 60 : 30) : 60;
    function frame(now) {
      raf = 0; if (!visible || document.hidden) return;
      let dt = Math.min(.08, (now - (last || now - 16)) / 1000); last = now;
      if (stats.fps >= 60 && !opts.full) { slowFrames = dt > .034 ? slowFrames + 1 : Math.max(0, slowFrames - .5); if (slowFrames > 45 && stats.quality > .3) { slowFrames = 0; stats.quality *= .6; size(); } }   // PC ausgelastet: weniger Punkte
      stats.frames++; const energy = update(dt);
      if (!dead && placed) two ? draw2d() : draw(energy);
      if (opts.onframe) opts.onframe(level, voice, state);
      dirty = false; plan();
    }
    function plan() {
      if (raf || timer || !visible || document.hidden) return;
      const calm = still.matches;
      if (calm && !dirty && level < .01 && !booting) return;                       // ohne Bewegung nur bei Bedarf zeichnen
      const fps = stats.fps = calm ? 15 : rate();
      if (fps >= 60) raf = requestAnimationFrame(gate);
      else timer = setTimeout(() => { timer = 0; raf = requestAnimationFrame(frame); }, Math.max(1, 1000 / fps - 4));
    }
    function gate(now) { if (last && now - last < 14.5) { raf = requestAnimationFrame(gate); return; } frame(now); }  // 120/144-Hz-Monitore auf 60 bremsen
    function wake() { dirty = true; if (timer && (rate() >= 60 || still.matches)) { clearTimeout(timer); timer = 0; } plan(); }
    function sleep() { cancelAnimationFrame(raf); clearTimeout(timer); raf = timer = 0; last = 0; }
    addEventListener("resize", () => { size(); wake(); });
    addEventListener("focus", () => { focused = true; wake(); }); addEventListener("blur", () => { focused = false; mouse.to = 0; });
    document.addEventListener("visibilitychange", () => document.hidden ? sleep() : wake());
    addEventListener("pointermove", e => { mouse.x = e.clientX; mouse.y = e.clientY; const d = Math.hypot(mouse.x - box.x.x, mouse.y - box.y.x); mouse.to = d < box.r.x * 1.6 ? 1 : 0; if (mouse.to) wake(); }, { passive: true });
    document.addEventListener("pointerleave", () => { mouse.to = 0; });
    size(); plan();

    return {
      stats,
      state(s) { if (LOOK[s] && s !== state) { state = s; wake(); } },
      mic(v) { mic = Math.max(0, Math.min(1, +v || 0)); if (mic > .03) wake(); },
      kick(v) { kick = Math.min(1, kick + v); wake(); },
      progress(v) { progress = v == null ? -1 : v; wake(); },
      boot() { boot = 0; booting = true; wake(); },
      skip() { boot = 1; booting = false; wake(); },
      place(x, y, r) { box.x.to = x; box.y.to = y; box.r.to = r; if (!placed) { placed = true; box.x.x = x; box.y.x = y; box.r.x = r; } wake(); },
      visible(v) { if (v === visible) return; visible = v; v ? wake() : sleep(); },
      color: s => (LOOK[s] || LOOK.bereit),
    };
  }
  window.JarvisCore = { create };
})();
