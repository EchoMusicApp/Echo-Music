import {GlassButton} from './GlassControls'
import type {Track} from './library'
import {iconPaths,type IconName} from './iconPaths'
export type {IconName} from './iconPaths'

export function Icon({name,size=20}:{name:IconName;size?:number}){
 return <svg data-icon={name} viewBox="0 0 256 256" width={size} height={size} fill="currentColor" focusable="false" aria-hidden="true">{iconPaths[name].map((d,i)=><path key={i} d={d}/>)}</svg>
}
export function Artwork({track,className=''}:{track?:Track;className?:string}){
 if(track?.artworkUrl)return <img src={track.artworkUrl} alt='' className={'artwork actual-art '+className}/>
 return <div className={'artwork art-'+(track?.tone||'blank')+' '+className} aria-hidden="true"><i/><b/><em/><span>{track?.source==='local'?<Icon name="note" size={32}/>:track?.source==='preview'?track.album.toUpperCase():<Icon name="note" size={30}/>}</span></div>
}

export function NavItem({name,icon,active,onSelect}:{name:string;icon:IconName;active:boolean;onSelect:()=>void}){return <GlassButton className={'nav-item '+(active?'active':'')} aria-current={active?'page':undefined} onClick={onSelect}><Icon name={active&&icon==='home'?'homeFilled':active&&icon==='search'?'searchFilled':active&&icon==='library'?'libraryFilled':icon} size={23}/><span>{name}</span></GlassButton>}
export function TrackRow({track,liked,onOpen,onLike}:{track:Track;liked:boolean;onOpen:()=>void;onLike:()=>void}){return <article className="song-row"><GlassButton className="row-main" onClick={onOpen}><Artwork track={track}/><span><strong>{track.title}</strong><small>{track.artist}</small></span></GlassButton><GlassButton className={'icon '+(liked?'liked':'')} aria-label={(liked?'Unlike ':'Like ')+track.title} aria-pressed={liked} onClick={onLike}><Icon name={liked?'heartFilled':'heart'}/></GlassButton><GlassButton className="icon" aria-label={'Open '+track.title} onClick={onOpen}><Icon name="more"/></GlassButton></article>}
export function Brand({compact=false}:{compact?:boolean}){return <span className={'brand-label '+(compact?'compact':'')}><img src="/brand/echo.png" alt="" width={30} height={30}/> Echo Music</span>}
