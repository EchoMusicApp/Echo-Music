// Signed-distance field of a capsule / rounded rectangle. The map bends the
// backdrop near the curved boundary, while its interior stays near-neutral.
export function prismOffset(x:number,y:number,width:number,height:number,radius:number,edge:number):[number,number]{
 const r=Math.min(radius,width/2,height/2)
 const px=x-width/2,py=y-height/2
 const dx=Math.abs(px)-(width/2-r),dy=Math.abs(py)-(height/2-r)
 const ox=Math.max(dx,0),oy=Math.max(dy,0)
 const outside=Math.hypot(ox,oy)
 const signed=outside+Math.min(Math.max(dx,dy),0)-r
 const inward=Math.max(0,-signed)
 if (signed>0||inward>=edge||edge<=0)return [0,0]
 let nx=0,ny=0
 if(outside>0.0001){nx=(ox/outside)*Math.sign(px);ny=(oy/outside)*Math.sign(py)}
 else if(dx>dy){nx=Math.sign(px)}else{ny=Math.sign(py)}
 const normalized=1-inward/edge
 const curve=normalized*normalized*(3-2*normalized)
 return [-nx*curve,-ny*curve]
}
export function displacementPixels(width:number,height:number,displayWidth:number,displayHeight:number,radius:number,edge:number):Uint8ClampedArray{
 const pixels=new Uint8ClampedArray(width*height*4)
 for(let y=0;y<height;y++)for(let x=0;x<width;x++){
   const [nx,ny]=prismOffset((x+.5)*displayWidth/width,(y+.5)*displayHeight/height,displayWidth,displayHeight,radius,edge)
   const i=4*(y*width+x)
   pixels[i]=Math.round(127.5+nx*127.5);pixels[i+1]=Math.round(127.5+ny*127.5);pixels[i+2]=128;pixels[i+3]=255
 }
 return pixels
}
