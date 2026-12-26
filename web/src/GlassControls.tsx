import {createContext,useContext,useState,type ButtonHTMLAttributes,type InputHTMLAttributes,type CSSProperties} from 'react'
import {PrismGlass} from './PrismGlass'
export const GlassContext=createContext(true)

// Keep native controls and the existing event handlers. Decorative glass never
// intercepts taps; all compact surfaces share one cached optical ray renderer.
export function GlassButton({className='',children,onPointerMove,...props}:ButtonHTMLAttributes<HTMLButtonElement>){
 const enabled=useContext(GlassContext)
 const artwork=/\b(feature-card|album|row-main|mini-track|now-art|browse-card)\b/.test(className)
 const nav=className.includes('nav-item')
 const compact=!artwork&&!nav
 return <button {...props} className={className+(compact?' liquid-button':'')} onPointerMove={e=>{
  if(compact&&enabled){const r=e.currentTarget.getBoundingClientRect();e.currentTarget.style.setProperty('--glint-x',((e.clientX-r.left)/r.width*100)+'%');e.currentTarget.style.setProperty('--glint-y',((e.clientY-r.top)/r.height*100)+'%')}
  onPointerMove?.(e)
 }}>{compact&&enabled&&<PrismGlass compact shape={className.includes('library-card')?'panel':'capsule'} strength={className.includes('big-play')?13:10}/>} {children}</button>
}

export function LiquidRange({value,min=0,max=100,disabled,...props}:InputHTMLAttributes<HTMLInputElement>){
 const enabled=useContext(GlassContext),[dragging,setDragging]=useState(false)
 const fraction=Math.max(0,Math.min(1,(Number(value)-Number(min))/Math.max(.001,Number(max)-Number(min))))
 return <div className={'liquid-range'+(dragging?' dragging':'')+(disabled?' range-disabled':'')} style={{'--progress':fraction} as CSSProperties}>
  <div className="liquid-track" aria-hidden="true"><div className="liquid-fill"/><span className="liquid-thumb">{enabled&&<PrismGlass compact strength={8}/>}</span></div>
  <input {...props} type="range" value={value} min={min} max={max} disabled={disabled} onPointerDown={()=>setDragging(true)} onPointerUp={()=>setDragging(false)} onPointerCancel={()=>setDragging(false)} onLostPointerCapture={()=>setDragging(false)} onBlur={()=>setDragging(false)}/>
 </div>
}
