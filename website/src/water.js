// The page's one background: blue ink slowly spreading through pale water.
// A single full-screen shader, drawn small and stretched, because it is all soft shapes.
const VERT = "attribute vec2 p;void main(){gl_Position=vec4(p,0.,1.);}";
const FRAG = `precision highp float;
uniform vec2 size,hand;uniform float t,y;
float hash(vec2 p){vec3 q=fract(vec3(p.xyx)*.1031);q+=dot(q,q.yzx+33.33);return fract((q.x+q.y)*q.z);}
float noise(vec2 p){vec2 i=floor(p),f=fract(p);f=f*f*f*(f*(f*6.-15.)+10.);
  return mix(mix(hash(i),hash(i+vec2(1,0)),f.x),mix(hash(i+vec2(0,1)),hash(i+vec2(1,1)),f.x),f.y);}
float fbm(vec2 p){float s=0.,a=.5;for(int i=0;i<4;i++){s+=a*noise(p);p=mat2(.8,.6,-.6,.8)*p*2.03+7.1;a*=.5;}return s;}
void main(){
  vec2 p=gl_FragCoord.xy/min(size.x,size.y);
  vec2 d=p-hand;p+=d*.16*exp(-dot(d,d)*7.);
  p=p*.72+vec2(3.,-y);
  vec2 a=vec2(fbm(p+t*.05),fbm(p+vec2(5.2,1.3)-t*.04));
  vec2 b=vec2(fbm(p+2.6*a+vec2(1.7,9.2)+t*.03),fbm(p+2.6*a+vec2(8.3,2.8)-t*.025));
  float ink=smoothstep(.34,.86,fbm(p+2.4*b));
  float vein=smoothstep(.5,.85,length(b));
  vec3 c=mix(vec3(.965,.975,1.),vec3(.825,.873,1.),ink);
  c=mix(c,vec3(.74,.805,1.),vein*ink*.5);
  c+=(hash(gl_FragCoord.xy)-.5)/200.;
  gl_FragColor=vec4(c,1.);
}`;

export function startWater(canvas, reduced) {
  const gl = canvas.getContext("webgl", { alpha: false, antialias: false, powerPreference: "low-power" });
  if (!gl) { canvas.remove(); return null; }
  const prog = gl.createProgram();
  for (const [type, src] of [[gl.VERTEX_SHADER, VERT], [gl.FRAGMENT_SHADER, FRAG]]) {
    const s = gl.createShader(type);
    gl.shaderSource(s, src); gl.compileShader(s); gl.attachShader(prog, s);
  }
  gl.linkProgram(prog);
  if (!gl.getProgramParameter(prog, gl.LINK_STATUS)) { canvas.remove(); return null; }
  gl.useProgram(prog);
  gl.bindBuffer(gl.ARRAY_BUFFER, gl.createBuffer());
  gl.bufferData(gl.ARRAY_BUFFER, new Float32Array([-1, -1, 3, -1, -1, 3]), gl.STATIC_DRAW);
  gl.enableVertexAttribArray(0); gl.bindAttribLocation(prog, 0, "p");
  gl.vertexAttribPointer(gl.getAttribLocation(prog, "p"), 2, gl.FLOAT, false, 0, 0);
  const at = (n) => gl.getUniformLocation(prog, n), uSize = at("size"), uHand = at("hand"), uT = at("t"), uY = at("y");
  const hand = { x: -2, y: -2, tx: -2, ty: -2 };
  let last = -1e9, w = 0, h = 0;

  function size() {
    const r = canvas.getBoundingClientRect(), k = Math.min(0.34, 480 / Math.max(r.width, r.height));
    w = canvas.width = Math.max(2, Math.round(r.width * k)); h = canvas.height = Math.max(2, Math.round(r.height * k));
    gl.viewport(0, 0, w, h); last = -1e9;
    if (reduced) frame(0, 0);
  }
  function frame(ms, scroll) {
    if (ms - last < 32) return; // 30 pictures a second is plenty for something this slow
    last = ms;
    hand.x += (hand.tx - hand.x) * 0.06; hand.y += (hand.ty - hand.y) * 0.06;
    gl.uniform2f(uSize, w, h); gl.uniform2f(uHand, hand.x, hand.y);
    gl.uniform1f(uT, 20 + ms / 1000); gl.uniform1f(uY, scroll * 0.00022);
    gl.drawArrays(gl.TRIANGLES, 0, 3);
  }
  if (!reduced) addEventListener("pointermove", (e) => {
    const m = Math.min(innerWidth, innerHeight);
    hand.tx = e.clientX / m; hand.ty = (innerHeight - e.clientY) / m;
    if (hand.x < -1) { hand.x = hand.tx; hand.y = hand.ty; }
  }, { passive: true });
  addEventListener("resize", size);
  size();
  return { frame };
}
