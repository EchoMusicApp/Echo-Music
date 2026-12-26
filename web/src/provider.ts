import {demoTracks, searchTracks, type Track} from './library.ts'
export type CatalogTrack = Omit<Track,'url'>

// Proposed metadata-only contract. Not an existing Echo server endpoint.
// A maintainer-approved service can implement the documented shape.
export interface CatalogProvider {
 readonly name: string
 readonly isPreview: boolean
 home(): Promise<CatalogTrack[]>
 search(query: string): Promise<CatalogTrack[]>
}
export const previewProvider: CatalogProvider = {
 name:'Design review',isPreview:true,
 async home(){return demoTracks.map(t=>({...t}))},
 async search(query){return searchTracks(demoTracks,query).map(t=>({...t}))}
}
const localProvider: CatalogProvider = {
 name:'Local library',isPreview:false,async home(){return []},async search(){return []}
}
const tones=['rain','night','gold','sea','forest','rose','orbit','motion']
export function normalizeCatalog(input:unknown):CatalogTrack[]{
 if(typeof input!=='object'||input===null||!('tracks' in input)||!Array.isArray(input.tracks)) throw new Error('Invalid catalogue response')
 return input.tracks.slice(0,100).flatMap((t:unknown,i:number)=>{
   if(typeof t!=='object'||t===null||!('id' in t)||!('title' in t)||typeof t.id!=='string'||typeof t.title!=='string')return []
   const record=t as Record<string,unknown>
   let artworkUrl:string|undefined
   if(typeof record.artworkUrl==='string'){try{const u=new URL(record.artworkUrl);if(u.protocol==='https:'&&!u.username&&!u.password)artworkUrl=u.href}catch{/* fall back to local generated cover */}}
   return [{id:'catalog-'+t.id.slice(0,200),title:t.title.slice(0,200),artist:typeof record.artist==='string'?record.artist.slice(0,200):'',album:typeof record.album==='string'?record.album.slice(0,200):'',tone:tones[i%tones.length],mood:typeof record.mood==='string'?record.mood.slice(0,40):undefined,source:'catalog' as const,artworkUrl}]
 })
}
export function createCatalogProvider(base?:string,preview=false):CatalogProvider{
 if(preview)return previewProvider
 if(!base)return localProvider
 const root=new URL(base)
 if(root.protocol!=='https:'||root.username||root.password||root.search||root.hash)throw new Error('Catalogue base must be an HTTPS URL without credentials')
 const request=async(path:string,params?:Record<string,string>)=>{
   const url=new URL(root.toString().replace(/\/$/,'')+'/'+path)
   if(params)for(const [key,value] of Object.entries(params))url.searchParams.set(key,value)
   const r=await fetch(url,{credentials:'omit',signal:AbortSignal.timeout(8000),headers:{Accept:'application/json'}})
   if(!r.ok)throw new Error('Catalogue unavailable')
   return normalizeCatalog(await r.json())
 }
 return {name:'Music library',isPreview:false,home:()=>request('home'),search:q=>q.trim()?request('search',{q:q.trim().slice(0,100)}):request('home')}
}
