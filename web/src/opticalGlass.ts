// Rounded-slab ray field, built from original signed-distance geometry.
// The separate material study shares the bevel lighting, but uses a simpler refraction model.
export const bevelGLSL = `
float sdRound(vec2 p, vec2 halfSize, float r) {
 vec2 q=abs(p)-halfSize+r;
 return length(max(q,0.0))+min(max(q.x,q.y),0.0)-r;
}
vec2 edgeNormal(vec2 p,vec2 h,float r){
 vec2 q=abs(p)-h+r;
 vec2 n=max(q,0.0);
 if(length(n)<0.001) n=q.x>q.y?vec2(1,0):vec2(0,1);
 return normalize(n)*sign(p+vec2(0.00001));
}
// Curved bevel: near-neutral flat face, increasing slope towards the outer rim.
float lensProfile(float d,float bevel){
 float t=clamp(1.0+d/bevel,0.0,1.0);
 return pow(t,1.45)*(0.72+0.28*t);
}
`
const vertex=`attribute vec2 position;void main(){gl_Position=vec4(position,0.,1.);}`
const fragment=`precision highp float;
uniform vec2 size;
uniform vec2 pixels;
uniform vec2 pointer;
uniform float radius;
uniform float bevel;
uniform float mode;
uniform float span;
${bevelGLSL}
// Rounded 3D extrusion: the front and back meet a genuine curved bevel.
// Ray trace the two interfaces, with Snell refraction and one internal bounce.
// This ray field is evaluated once on resize; the live DOM is sampled by SVG.
float slab(vec3 p,vec2 h,float r,float b,float halfDepth){
 vec2 q=vec2(sdRound(p.xy,h,r)+b,abs(p.z)-halfDepth+b);
 return length(max(q,0.))+min(max(q.x,q.y),0.)-b;
}
vec3 slabNormal(vec3 p,vec2 h,float r,float b,float halfDepth){
 const float e=.16;
 return normalize(vec3(
  slab(p+vec3(e,0,0),h,r,b,halfDepth)-slab(p-vec3(e,0,0),h,r,b,halfDepth),
  slab(p+vec3(0,e,0),h,r,b,halfDepth)-slab(p-vec3(0,e,0),h,r,b,halfDepth),
  slab(p+vec3(0,0,e),h,r,b,halfDepth)-slab(p-vec3(0,0,e),h,r,b,halfDepth)));
}
vec3 exitPoint(vec3 p,vec3 ray,vec2 h,float r,float b,float halfDepth){
 for(int i=0;i<44;i++){
  float depth=-slab(p,h,r,b,halfDepth);
  if(depth<.065)break;
  p+=ray*max(.07,depth*.88);
 }
 return p;
}
vec2 traceGlass(vec2 p,vec2 h,float r,float b,float ior){
 float d=sdRound(p,h,r);
 if(d>0.||d<=-b)return vec2(0.);
 float halfDepth=b*1.04;
 float q=clamp(d+b,0.,b);
 float z=halfDepth-b+sqrt(max(.002,b*b-q*q));
 vec3 entry=vec3(p,z);
 vec3 normal=slabNormal(entry,h,r,b,halfDepth);
 vec3 ray=refract(vec3(0.,0.,-1.),normal,1./ior);
 vec3 hit=exitPoint(entry+ray*.18,ray,h,r,b,halfDepth);
 vec3 backNormal=slabNormal(hit,h,r,b,halfDepth);
 vec3 outRay=refract(ray,-backNormal,ior);
 if(length(outRay)<.0001){
  // Total internal reflection inside the thick bevel.
  ray=reflect(ray,backNormal);
  hit=exitPoint(hit+ray*.18,ray,h,r,b,halfDepth);
  backNormal=slabNormal(hit,h,r,b,halfDepth);
  outRay=refract(ray,-backNormal,ior);
 }
 vec2 result=hit.xy-p;
 // Virtual backdrop plane behind the glass. If the ray exits toward the
 // observer, retain the internal path as a bounded reflected-environment proxy.
 if(outRay.z<-.03){
  float t=max(0.,(hit.z+halfDepth+b*.96)/max(.08,-outRay.z));
  result+=outRay.xy*t;
 }
 // Bound the sampling footprint to what is available in the HTML compositor.
 float maxOffset=min(b*3.4,min(h.x,h.y)*1.55);
 float magnitude=length(result);
 if(magnitude>maxOffset)result*=maxOffset/magnitude;
 return result;
}
void main(){
 vec2 p=vec2(gl_FragCoord.x/pixels.x,1.0-gl_FragCoord.y/pixels.y)*size-size*.5;
 vec2 h=size*.5-vec2(.55);
 float d=sdRound(p,h,radius);
 vec2 n=edgeNormal(p,h,radius);
 float profile=lensProfile(d,bevel);
 if(mode<2.5){
  // Ray-trace three wavelengths through the rounded slab. Render three
  // displacement maps so the native compositor can sample real DOM RGB separately.
  float ior=1.515+(1.-mode)*.025;
  vec2 displacement=traceGlass(p,h,radius,bevel,ior);
  if(d>0.) displacement=vec2(0.);
  gl_FragColor=vec4(.5+displacement/span,.5,1.);
  return;
 }
 float mask=1.-smoothstep(-.7,.5,d);
 float rim=exp(-pow((d+max(1.,bevel*.04))/max(.85,bevel*.035),2.));
 float inner=exp(-pow((d+bevel*.82)/max(1.2,bevel*.13),2.));
 vec2 light=normalize(vec2(-.65,-.90)+pointer*.85);
 float facing=pow(max(0.,dot(n,light)),3.);
 float opposed=pow(max(0.,dot(n,-light)),4.);
 float fresnel=pow(profile,2.);
 float gleam=exp(-pow((p.x-pointer.x*h.x*.7)/max(14.,h.x*.20),2.))*pow(profile,4.);
 // Exact composition of the study's warm Fresnel reflection, dark facing-away
 // bevel, near-white specular rim, internal caustic, and moving gleam.
 float first=fresnel*(.06+.23*facing);
 float dark=fresnel*.15*opposed;
 float second=clamp(rim*(.20+.70*facing)+inner*.23*opposed,0.,1.);
 float third=gleam*.14;
 float trans=(1.-first)*(1.-dark)*(1.-second)*(1.-third);
 vec3 color=vec3(.99,.99,.96)*first*(1.-dark)*(1.-second)*(1.-third)
  +vec3(1.,.99,.96)*(second*(1.-third)+third);
 float alpha=1.-trans;
 gl_FragColor=vec4(color/max(.001,alpha),alpha*mask);
}`
export function createOpticalGlass(canvas:HTMLCanvasElement){
 const gl=canvas.getContext('webgl',{alpha:true,premultipliedAlpha:false,antialias:false,preserveDrawingBuffer:true})
 if(!gl)return null
 function shader(type:number,source:string){
  const s=gl!.createShader(type)!;gl!.shaderSource(s,source);gl!.compileShader(s)
  if(!gl!.getShaderParameter(s,gl!.COMPILE_STATUS)){const error=gl!.getShaderInfoLog(s);gl!.deleteShader(s);throw Error(error||'Glass shader failed')}
  return s
 }
 let vs:WebGLShader|undefined,fs:WebGLShader|undefined
 const program=gl.createProgram()!,buffer=gl.createBuffer()!
 try{
  vs=shader(gl.VERTEX_SHADER,vertex);fs=shader(gl.FRAGMENT_SHADER,fragment);gl.attachShader(program,vs);gl.attachShader(program,fs);gl.linkProgram(program)
  if(!gl.getProgramParameter(program,gl.LINK_STATUS))throw Error(gl.getProgramInfoLog(program)||'Glass link failed')
 }catch{gl.deleteProgram(program);gl.deleteBuffer(buffer);if(vs)gl.deleteShader(vs);if(fs)gl.deleteShader(fs);return null}
 gl.deleteShader(vs);gl.deleteShader(fs)
 gl.useProgram(program);gl.bindBuffer(gl.ARRAY_BUFFER,buffer);gl.bufferData(gl.ARRAY_BUFFER,new Float32Array([-1,-1,1,-1,-1,1,-1,1,1,-1,1,1]),gl.STATIC_DRAW)
 const attr=gl.getAttribLocation(program,'position');gl.enableVertexAttribArray(attr);gl.vertexAttribPointer(attr,2,gl.FLOAT,false,0,0)
 const loc={size:gl.getUniformLocation(program,'size'),pixels:gl.getUniformLocation(program,'pixels'),pointer:gl.getUniformLocation(program,'pointer'),radius:gl.getUniformLocation(program,'radius'),bevel:gl.getUniformLocation(program,'bevel'),mode:gl.getUniformLocation(program,'mode'),span:gl.getUniformLocation(program,'span')}
 let w=1,h=1,r=1,b=1,span=1
 function draw(mode:number,x=0,y=0){
  if(gl!.isContextLost())return
  gl!.viewport(0,0,canvas.width,canvas.height);gl!.uniform2f(loc.size,w,h);gl!.uniform2f(loc.pixels,canvas.width,canvas.height);gl!.uniform2f(loc.pointer,x,y);gl!.uniform1f(loc.radius,r);gl!.uniform1f(loc.bevel,b);gl!.uniform1f(loc.mode,mode);gl!.uniform1f(loc.span,span);gl!.drawArrays(gl!.TRIANGLES,0,6)
 }
 return {
  resize(width:number,height:number,radius:number,bevel:number){
   w=width;h=height;r=radius;b=bevel;span=2.0*(3.4*b+1);
   const scale=Math.min(window.devicePixelRatio||1,1.5,1000/w);canvas.width=Math.max(1,Math.round(w*scale));canvas.height=Math.max(1,Math.round(h*scale));
   draw(2);const red=canvas.toDataURL('image/png');draw(1);const green=canvas.toDataURL('image/png');draw(0);const blue=canvas.toDataURL('image/png');draw(3);
   return {red,green,blue,span}
  },
  shine(x:number,y:number){draw(3,x,y)},
  dispose(){gl.deleteBuffer(buffer);gl.deleteProgram(program);queueMicrotask(()=>{if(!canvas.isConnected)gl.getExtension('WEBGL_lose_context')?.loseContext()})}
 }
}
