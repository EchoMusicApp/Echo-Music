import {Fragment,useEffect,useId,useRef,useState} from 'react'
import {displacementPixels} from './glassMath'
import {createOpticalGlass} from './opticalGlass'

type RayMaps={red:string;green:string;blue:string;span:number}
type CompactMaps={maps:RayMaps;rim:string}
const compactCache=new Map<string,CompactMaps>()
let sharedCanvas:HTMLCanvasElement|undefined,sharedOptic:ReturnType<typeof createOpticalGlass>
function compactRayMaps(w:number,h:number,r:number,edge:number){
 const key=[w,h,r,edge].join(':');const cached=compactCache.get(key);if(cached)return cached
 if(!sharedCanvas){
   sharedCanvas=document.createElement('canvas');sharedOptic=createOpticalGlass(sharedCanvas)
   sharedCanvas.addEventListener('webglcontextlost',e=>{e.preventDefault();sharedOptic=null})
   sharedCanvas.addEventListener('webglcontextrestored',()=>{sharedOptic=createOpticalGlass(sharedCanvas!)})
 }
 if(!sharedOptic)return null
 const maps=sharedOptic.resize(w,h,r,edge)
 const result={maps,rim:sharedCanvas.toDataURL('image/png')}
 if(compactCache.size>=64)compactCache.delete(compactCache.keys().next().value!)
 compactCache.set(key,result);return result
}

// WebGL produces the bevel's optical displacement field and pointer-reactive
// lighting. SVG backdrop sampling is the browser compositor bridge: WebGL
// cannot directly read the live HTML behind a fixed control.
export function PrismGlass({enabled=true,shape='capsule',strength=16,compact=false}:{enabled?:boolean;shape?:'capsule'|'panel';strength?:number;compact?:boolean}){
 const rawId=useId(),id='echo-prism-'+rawId.replace(/[^a-zA-Z0-9_-]/g,'')
 const surface=useRef<HTMLDivElement>(null),canvas=useRef<HTMLCanvasElement>(null)
 const [map,setMap]=useState(''),[rgbMaps,setRgbMaps]=useState<{red:string;green:string;blue:string;span:number}|null>(null),[canWarp,setCanWarp]=useState(false),[gpu,setGpu]=useState(false)
 const [rim,setRim]=useState('')
 const [size,setSize]=useState({w:1,h:1})
 useEffect(()=>{
   if(!enabled||!surface.current||!canvas.current)return
   const element=surface.current,layer=canvas.current
   const supported=typeof CSS!=='undefined'&&CSS.supports('backdrop-filter','url(#echo-filter)')
   setCanWarp(supported)
   let optic=compact?null:createOpticalGlass(layer)
   setGpu(!!optic)
   let last='',raf=0,x=0,y=0,px=0,py=0
   const generate=()=>{
     const w=Math.round(element.clientWidth),h=Math.round(element.clientHeight)
     if(w<4||h<4)return
     const key=w+'x'+h
     if(key===last)return
     last=key;setSize({w,h})
     const radius=Math.max(2,Math.min(w,h)/2-.55),r=shape==='capsule'?radius:Math.min(24,radius),edge=Math.min(23,Math.max(8,h*.35),strength*.91)
     if(compact&&supported){const result=compactRayMaps(w,h,r,edge);if(result){setRgbMaps(result.maps);setMap(result.maps.green);setRim(result.rim);return}}
     if(optic){const maps=optic.resize(w,h,r,edge);setRgbMaps(maps);setMap(maps.green);return}
     setRgbMaps(null)
     if(!supported)return
     const fallback=document.createElement('canvas');fallback.width=Math.min(w,840);fallback.height=Math.min(h,150)
     const ctx=fallback.getContext('2d');if(!ctx)return
     const pixels=displacementPixels(fallback.width,fallback.height,w,h,r,edge)
     const image=ctx.createImageData(fallback.width,fallback.height);image.data.set(pixels);ctx.putImageData(image,0,0)
     setMap(fallback.toDataURL('image/png'))
   }
   const move=(e:PointerEvent)=>{
     if(!optic||matchMedia('(prefers-reduced-motion: reduce)').matches||!element.clientWidth)return
     const rect=element.getBoundingClientRect()
     x=Math.max(-1,Math.min(1,(e.clientX-rect.left)/rect.width*2-1))
     y=Math.max(-1,Math.min(1,(e.clientY-rect.top)/rect.height*2-1))
     const animate=()=>{px+=(x-px)*.23;py+=(y-py)*.23;optic?.shine(px,py);if(Math.abs(x-px)+Math.abs(y-py)>.008)raf=requestAnimationFrame(animate);else raf=0};if(!raf)raf=requestAnimationFrame(animate)
   }
   const lost=(e:Event)=>{e.preventDefault();cancelAnimationFrame(raf);raf=0;optic=null;setGpu(false);last='';generate()}
   const restored=()=>{if(compact)return;optic=createOpticalGlass(layer);setGpu(!!optic);last='';generate()}
   layer.addEventListener('webglcontextlost',lost);layer.addEventListener('webglcontextrestored',restored)
   generate()
   const observer=new ResizeObserver(generate);observer.observe(element)
   if(!compact)window.addEventListener('pointermove',move,{passive:true})
   return()=>{observer.disconnect();window.removeEventListener('pointermove',move);layer.removeEventListener('webglcontextlost',lost);layer.removeEventListener('webglcontextrestored',restored);cancelAnimationFrame(raf);optic?.dispose()}
 },[enabled,shape,strength,compact])
 if(!enabled)return <div aria-hidden="true" className="prism-layer prism-disabled"/>
 const warp=canWarp&&!!map
 const scale=Math.min(strength*1.45,size.h*.52)
 return <div ref={surface} aria-hidden="true" className={'prism-layer '+(warp?'prism-warp':'prism-fallback')+(gpu?' prism-gpu':'')+(compact?' prism-compact':'')} style={warp?{backdropFilter:'url(#'+id+')'}:undefined}>
   <canvas ref={canvas} className="optical-rim" aria-hidden="true"/>{compact&&rim&&warp&&<img className="compact-rim" alt="" src={rim}/>}
   {warp&&<svg className="prism-defs" width="0" height="0" aria-hidden="true"><defs><filter id={id} x="0%" y="0%" width="100%" height="100%" colorInterpolationFilters="sRGB" filterUnits="objectBoundingBox" primitiveUnits="userSpaceOnUse">
     {rgbMaps?<>{(['red','green','blue'] as const).map((channel,i)=><Fragment key={channel}>
       <feImage href={rgbMaps[channel]} x="0" y="0" width={size.w} height={size.h} preserveAspectRatio="none" result={channel+'Map'}/>
       <feDisplacementMap in="SourceGraphic" in2={channel+'Map'} scale={rgbMaps.span} xChannelSelector="R" yChannelSelector="G" result={channel+'Ray'}/>
       <feColorMatrix in={channel+'Ray'} type="matrix" values={[
         i===0?'1 0 0 0 0':'0 0 0 0 0',
         i===1?'0 1 0 0 0':'0 0 0 0 0',
         i===2?'0 0 1 0 0':'0 0 0 0 0',
         '0 0 0 1 0'
       ].join(' ')} result={channel+'Only'}/>
     </Fragment>)}
       <feBlend in="redOnly" in2="greenOnly" mode="screen" result="redGreen"/>
       <feBlend in="redGreen" in2="blueOnly" mode="screen"/>
     </>:<><feImage href={map} x="0" y="0" width={size.w} height={size.h} preserveAspectRatio="none" result="lensmap"/><feDisplacementMap in="SourceGraphic" in2="lensmap" scale={scale} xChannelSelector="R" yChannelSelector="G"/></>}
   </filter></defs></svg>}
 </div>
}
