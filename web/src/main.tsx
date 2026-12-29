import {useEffect,useLayoutEffect,useRef,useState} from 'react'
import {createRoot} from 'react-dom/client'
import {adjacent,collectionQueue,formatTime,mergeTracks,recoveryTrack,searchTracks,toggleId,type Track} from './library'
import {createCatalogProvider} from './provider'
import {Artwork,Brand,Icon,NavItem,TrackRow,type IconName} from './components'
import {PrismGlass} from './PrismGlass'
import {GlassButton,GlassContext,LiquidRange} from './GlassControls'
import {FullPlayer} from './FullPlayer'
import type {LyricLine} from './lyrics'
const previewMode=new URLSearchParams(location.search).get('preview')==='1'
const provider=createCatalogProvider(import.meta.env.VITE_CATALOG_BASE_URL,previewMode)
const metadataKey='echo-saved-metadata-v1:'+String(import.meta.env.VITE_CATALOG_BASE_URL||'local')
function savedMetadata():Track[]{
 const data=read<unknown>(metadataKey,[]);if(!Array.isArray(data))return []
 return data.filter((v):v is Track=>v&&v.source==='catalog'&&typeof v.id==='string'&&v.id.startsWith('catalog-')&&typeof v.title==='string'&&typeof v.artist==='string'&&typeof v.album==='string'&&typeof v.tone==='string').map(v=>{let artworkUrl:string|undefined;try{const u=new URL(v.artworkUrl||'');if(u.protocol==='https:'&&!u.username&&!u.password)artworkUrl=u.href}catch{}return {id:v.id,title:v.title,artist:v.artist,album:v.album,tone:v.tone,mood:v.mood,source:'catalog',artworkUrl}})
}
import './style.css'

function read<T>(key:string,fallback:T):T{try{return JSON.parse(localStorage.getItem(key)||'null')??fallback}catch{return fallback}}
function save(key:string,value:unknown){try{localStorage.setItem(key,JSON.stringify(value))}catch{/* storage optional */}}
type Playlist={id:string;name:string;tracks:string[]}
const moods=['All','Workout','Relax','Energize','Feel good','Focus']
const browse=[['Relax','sea'],['Workout','motion'],['Feel good','gold'],['Energize','night'],['Focus','forest'],['Discover','orbit']]
function App(){
 const [catalog,setCatalog]=useState<Track[]>([]),[catalogError,setCatalogError]=useState(''),[tab,setTab]=useState('Home'),[mood,setMood]=useState('All'),[q,setQ]=useState(''),[searchMode,setSearchMode]=useState('All'),[matched,setMatched]=useState<Track[]>([]),[local,setLocal]=useState<Track[]>([])
 const [favs,setFavs]=useState<string[]>(()=>read('echo-favourites-v3',[])),[playlists,setPlaylists]=useState<Playlist[]>(()=>read('echo-playlists-v3',[]))
 const [history,setHistory]=useState<string[]>(()=>read('echo-history-v3',[])),[queue,setQueue]=useState<string[]>([]),[current,setCurrent]=useState<Track>(),[playing,setPlaying]=useState(false),[duration,setDuration]=useState(0),[elapsed,setElapsed]=useState(0),[volume,setVolume]=useState(.8)
 const [sheet,setSheet]=useState<'player'|'settings'|'history'|'queue'|'playlist'|null>(null),[libraryTab,setLibraryTab]=useState('Playlists'),[libraryFilter,setLibraryFilter]=useState('All')
 const [theme,setTheme]=useState<string>(()=>read('echo-theme','light')),[glass,setGlass]=useState<boolean>(()=>read('echo-glass',true)),[shuffle,setShuffle]=useState(false),[repeat,setRepeat]=useState(false),[notice,setNotice]=useState(''),[playlistName,setPlaylistName]=useState(''),[selectedPlaylist,setSelectedPlaylist]=useState<string|null>(null),[lyrics,setLyrics]=useState(false)
 const [discovered,setDiscovered]=useState<Track[]>(()=>previewMode||!import.meta.env.VITE_CATALOG_BASE_URL?[]:savedMetadata())
 const [localLyrics,setLocalLyrics]=useState<Record<string,LyricLine[]>>({})
 const input=useRef<HTMLInputElement>(null),audio=useRef<HTMLAudioElement>(null),urls=useRef<string[]>([]),carousel=useRef<HTMLDivElement>(null)
 const dialog=useRef<HTMLElement>(null),opener=useRef<HTMLElement|null>(null),app=useRef<HTMLDivElement>(null)
 const failed=useRef(new Set<string>()),active=useRef<Track|undefined>(undefined),attempt=useRef(0),queueRef=useRef<string[]>([])
 const all=mergeTracks(discovered,catalog,local), get=(id:string)=>all.find(t=>t.id===id)
 const sheetOpen=!!sheet
 useLayoutEffect(()=>{if(!sheetOpen)return;opener.current=document.activeElement instanceof HTMLElement?document.activeElement:null;const siblings=Array.from(app.current?.children||[]).filter((node):node is HTMLElement=>node instanceof HTMLElement&&node.matches('.desktop-nav,.main,.right-panel,.bottom'));siblings.forEach(node=>node.inert=true);return()=>{siblings.forEach(node=>node.inert=false);if(opener.current?.isConnected)opener.current.focus({preventScroll:true})}},[sheetOpen])
 useLayoutEffect(()=>{if(!sheet)return;const panel=dialog.current;if(!panel)return;const focusable=()=>Array.from(panel.querySelectorAll<HTMLElement>('button:not([disabled]),a[href],input:not([type=hidden]):not([hidden]):not([disabled]),select:not([disabled]),textarea:not([disabled]),[tabindex]:not([tabindex="-1"])')).filter(el=>el.getClientRects().length>0);(panel.querySelector<HTMLElement>('input[aria-label="Playlist name"]')||focusable()[0]||panel).focus({preventScroll:true});const key=(e:KeyboardEvent)=>{if(e.key==='Escape'&&!document.fullscreenElement){e.preventDefault();setSheet(null)}if(e.key!=='Tab')return;const items=focusable();const first=items[0],last=items.at(-1);if(!first){e.preventDefault();panel.focus();return}if(e.shiftKey&&(document.activeElement===first||document.activeElement===panel||!panel.contains(document.activeElement))){e.preventDefault();last?.focus()}else if(!e.shiftKey&&(document.activeElement===last||document.activeElement===panel||!panel.contains(document.activeElement))){e.preventDefault();first.focus()}};document.addEventListener('keydown',key);return()=>document.removeEventListener('keydown',key)},[sheet])
 useEffect(()=>{provider.home().then(items=>{setCatalog(items);setDiscovered(old=>mergeTracks(old,items))}).catch(()=>setCatalogError('Unable to load the music catalogue. Your local library is still available.'))},[])
 useEffect(()=>{let active=true;provider.search(q).then(items=>{if(active){setMatched(items);setDiscovered(old=>mergeTracks(old,items));setCatalogError('')}}).catch(()=>{if(active){setMatched([]);setCatalogError('Catalogue search unavailable. Try local music.')}});return()=>{active=false}},[q])
 useEffect(()=>{save('echo-favourites-v3',favs)},[favs])
 useEffect(()=>{save('echo-playlists-v3',playlists)},[playlists])
 useEffect(()=>{save('echo-history-v3',history)},[history])
 useEffect(()=>{if(!previewMode&&import.meta.env.VITE_CATALOG_BASE_URL){const ids=new Set([...favs,...history,...playlists.flatMap(p=>p.tracks)]);save(metadataKey,mergeTracks(discovered,catalog).filter(t=>t.source==='catalog'&&ids.has(t.id)))}},[catalog,discovered,favs,history,playlists])
 useEffect(()=>{save('echo-theme',theme)},[theme])
 useEffect(()=>{save('echo-glass',glass)},[glass])
 useEffect(()=>{if(audio.current)audio.current.volume=volume},[volume])
 useEffect(()=>()=>urls.current.forEach(URL.revokeObjectURL),[])
 const navigate=(name:string)=>{setTab(name);setQ('');setSearchMode('All');setSelectedPlaylist(null);setLibraryFilter('All');window.scrollTo({top:0,behavior:'auto'})}
 const recover=(track:Track,token:number)=>{
   if(token!==attempt.current||active.current?.id!==track.id||failed.current.has(track.id))return
   failed.current.add(track.id);setPlaying(false)
   const candidate=recoveryTrack(queueRef.current,track.id,failed.current,all)
   if(candidate){setNotice('Could not play '+track.title+'. Skipping to the next available file.');select(candidate,false,undefined,true)}
   else setNotice('Could not play '+track.title+'. No other playable file remains in this queue.')
 }
 const select=(track:Track,open=false,collection?:Track[],recovering=false)=>{
   const token=++attempt.current;active.current=track;if(!recovering)failed.current.clear()
   if(collection){const ids=collectionQueue(collection,track);queueRef.current=ids;setQueue(ids)}
   audio.current?.pause();setCurrent(track);setElapsed(0);setDuration(0);setLyrics(false);setPlaying(false)
   setHistory(h=>[track.id,...h.filter(id=>id!==track.id)].slice(0,50))
   if(track.source==='local'&&track.url&&audio.current){audio.current.src=track.url;audio.current.play().catch(error=>{if(error?.name==='AbortError'||token!==attempt.current)return;if(error?.name==='NotAllowedError'){setNotice('Tap Play to resume audio.');setPlaying(false);return}recover(track,token)})}
   else if(audio.current){audio.current.removeAttribute('src');audio.current.load()}
   if(open)setSheet('player')
 }
 const play=()=>{if(!current){input.current?.click();return}if(current.source!=='local'){setNotice(current.source==='preview'?'Design preview only. Add your own audio file to listen.':'Playback provider is not connected. Local files are playable.');return}if(playing)audio.current?.pause();else{failed.current.clear();const token=attempt.current;audio.current?.play().catch(error=>{if(token!==attempt.current||error?.name==='AbortError')return;if(error?.name==='NotAllowedError')setNotice('Playback could not start. Tap Play again.');else recover(current,token)})}}
 const next=(direction:number,automatic=false)=>{const list=automatic?queue.filter(id=>!failed.current.has(id)):queue;const id=shuffle&&list.length>1?list.filter(x=>x!==current?.id)[Math.floor(Math.random()*(list.length-1))]:adjacent(list,current?.id||'',direction);const t=id&&get(id);if(t&&(!automatic||t.id!==current?.id))select(t,false,undefined,automatic);else if(automatic)setPlaying(false)}
 const importFiles=(files:FileList|null)=>{
   if(!files)return
   const items=Array.from(files).filter(f=>f.type.startsWith('audio/')||/\.(mp3|wav|ogg|m4a|flac|aac)$/i.test(f.name)).map((f,i)=>{
     const url=URL.createObjectURL(f);urls.current.push(url)
     return {id:'local-'+f.name+'-'+f.size+'-'+f.lastModified,title:f.name.replace(/\.[^.]+$/,''),artist:'On your device',album:'Local music',tone:['rain','night','gold','sea','forest','rose'][i%6],source:'local' as const,url}
   })
   if(!items.length){setNotice('No supported audio files selected.');return}
   const addition=items.filter(t=>!local.some(x=>x.id===t.id));setLocal(x=>[...addition,...x]);if(!active.current){const ids=[...queueRef.current,...addition.map(t=>t.id)];queueRef.current=ids;setQueue(ids)};navigate('Library');setLibraryTab('Songs');setLibraryFilter('Local');setNotice('Added '+addition.length+' local tracks. Nothing uploaded.')
 }
 const addPlaylist=()=>{const name=playlistName.trim();if(!name)return;setPlaylists(p=>[...p,{id:crypto.randomUUID(),name,tracks:[]}]);setPlaylistName('');setSheet(null);navigate('Library');setLibraryTab('Playlists')}
 const addCurrentToPlaylist=(id:string)=>{if(!current)return;setPlaylists(p=>p.map(x=>x.id===id?{...x,tracks:[...new Set([...x.tracks,current.id])]}:x));setNotice('Added to playlist.')}
 const pick=(track:Track,collection:Track[])=>select(track,true,collection)
 const favorite=(id:string)=>setFavs(x=>toggleId(x,id))
 const row=(t:Track,collection:Track[])=><TrackRow key={t.id} track={t} liked={favs.includes(t.id)} onOpen={()=>pick(t,collection)} onLike={()=>favorite(t.id)}/>
 const nav=(name:string,icon:IconName)=><NavItem key={name} name={name} icon={icon} active={tab===name} onSelect={()=>navigate(name)}/>
 const filtered=[...searchTracks(local,q),...matched]
 const homeCollection=catalog.length?catalog:local
 const homeTracks=mood==='All'?homeCollection:homeCollection.filter(t=>t.mood===mood)
 const libraryTracks=selectedPlaylist?playlists.find(p=>p.id===selectedPlaylist)?.tracks.map(get).filter((x):x is Track=>!!x)||[]:libraryFilter==='Liked'?all.filter(x=>favs.includes(x.id)):libraryFilter==='Local'?local:all
 const listSection=(tracks:Track[])=>tracks.length?<div className="song-list">{tracks.map(t=>row(t,tracks))}</div>:<div className="empty"><Icon name="note" size={32}/><strong>No tracks here yet</strong><p>Import audio to start building your library.</p><GlassButton className="pill active-pill" onClick={()=>input.current?.click()}>Add local music</GlassButton></div>
 return <GlassContext.Provider value={glass}><div ref={app} className={'app theme-'+theme+(glass?' glass-enabled':' glass-disabled')}>
  <aside className="desktop-nav"><div className="wordmark"><Brand/></div><div className="nav-caption">BROWSE</div><nav>{nav('Home','home')}{nav('Search','search')}{nav('Library','library')}</nav><div className="side-bottom"><div className="status"><i/> {provider.name}</div><p>{provider.isPreview?"Design review catalogue.":"Your browser library and music catalogue."}</p><a href="https://github.com/EchoMusicApp/Echo-Music">Source code · GPL-3.0</a></div></aside>
  <main className="main">
   <header className="header"><h1>{tab==='Home'?<Brand compact/>:tab}</h1><div className="header-actions"><GlassButton className="icon" aria-label="Recently opened" onClick={()=>setSheet('history')}><Icon name="history"/></GlassButton><GlassButton className="icon" aria-label="Add local audio" onClick={()=>input.current?.click()}><Icon name="plus"/></GlassButton><GlassButton className="icon settings" aria-label="Settings" onClick={()=>setSheet('settings')}><Icon name="gear"/></GlassButton></div></header>
   <div className="content">
    {tab==='Home'&&<>
      <div className="chips">{moods.map(m=><GlassButton key={m} className={'pill '+(mood===m?'active-pill':'')} onClick={()=>setMood(m)}>{m}</GlassButton>)}</div>
      {provider.isPreview&&<div className="preview-line"><span><i/> DESIGN REVIEW</span><span>Fictional artwork and tracks</span></div>}
      {catalogError&&<div className="notice-line" role="status">{catalogError}</div>}
      {homeTracks.length?<div className="featured" ref={carousel}>{homeTracks.map(t=><GlassButton key={t.id} className="feature-card" onClick={()=>pick(t,homeTracks)}><Artwork track={t}/><span><b>{t.title}</b><small>{t.artist}</small></span></GlassButton>)}</div>:<section className="welcome"><div><div className="eyebrow">YOUR MUSIC</div><h2>{homeCollection.length?"Nothing in this mood":"Make this space yours"}</h2><p>{homeCollection.length?"Try another filter.":"Add music from your device to start listening."}</p><GlassButton className="pill active-pill" onClick={()=>input.current?.click()}><Icon name="plus"/> Add local music</GlassButton></div><img src="/brand/echo.png" alt=""/></section>}
      <div className="section-head"><div><div className="eyebrow">For you</div><h2>Quick picks</h2></div><GlassButton className="icon" aria-label="See all tracks" onClick={()=>navigate('Search')}><Icon name="arrow"/></GlassButton></div>
      {homeTracks.length?<div className="quick-grid">{homeTracks.slice(0,6).map(t=>row(t,homeTracks))}</div>:<p className="muted">Your tracks will appear here.</p>}
      {homeCollection.length>0&&<><div className="section-head"><h2>Made for you</h2></div><div className="album-grid">{homeCollection.slice(0,5).map(t=><GlassButton key={t.id} className="album" onClick={()=>pick(t,homeCollection)}><Artwork track={t}/><strong>{t.album}</strong><small>{t.artist}</small></GlassButton>)}</div></>}
      <div className="local-banner"><div><b>Your own music</b><p>Import audio from your device for actual playback.</p></div><GlassButton className="pill active-pill" onClick={()=>input.current?.click()}><Icon name="plus" size={16}/> Add files</GlassButton></div>
    </>}
    {tab==='Search'&&<>
      <label className="searchbox"><Icon name="search"/><input autoFocus value={q} onChange={e=>setQ(e.target.value)} placeholder="Artists, Songs, Albums & More" aria-label="Search tracks"/>{q&&<GlassButton className="icon" onClick={()=>setQ('')} aria-label="Clear search"><Icon name="close"/></GlassButton>}</label>
      {provider.isPreview&&<div className="preview-line"><span><i/> DESIGN REVIEW</span><span>Fictional catalogue</span></div>}{catalogError&&<div className="notice-line" role="status">{catalogError}</div>}
      {q?<><div className="chips">{['All','Songs','Albums','Artists'].map(t=><GlassButton key={t} className={'pill '+(searchMode===t?'active-pill':'')} onClick={()=>setSearchMode(t)}>{t}</GlassButton>)}</div><h2 className="subhead">Results · {filtered.length}</h2>{searchMode==='Albums'||searchMode==='Artists'?<div className="album-grid">{filtered.map(t=><GlassButton key={t.id} className="album" onClick={()=>pick(t,filtered)}><Artwork track={t}/><strong>{searchMode==='Artists'?t.artist:t.album}</strong><small>{t.title}</small></GlassButton>)}</div>:listSection(filtered)}</>:<><h2 className="subhead">Browse</h2><div className="browse-grid">{browse.map(([name,tone])=><GlassButton key={name} className={'browse-card art-'+tone} onClick={()=>setQ(name==='Discover'?'demo':name)}><i/><span>{name}</span></GlassButton>)}</div></>}
    </>}
    {tab==='Library'&&<>
      <div className="chips">{['Playlists','Songs','Albums','Artists'].map(t=><GlassButton key={t} className={'pill '+(libraryTab===t?'active-pill':'')} onClick={()=>{setLibraryTab(t);setSelectedPlaylist(null);setLibraryFilter('All')}}>{t}</GlassButton>)}</div>
      <div className="segmented"><GlassButton className="selected"><Icon name="library" size={17}/> In App Library</GlassButton><GlassButton onClick={()=>{input.current?.click()}}><Icon name="folder" size={17}/> Local files</GlassButton></div>
      <div className="library-cards">{([['Liked','heart'],['Local','folder'],['Recently opened','history'],['Queue','queue']] as const).map(([name,icon])=><GlassButton key={name} className={'library-card '+(libraryFilter===name?'chosen':'')} onClick={()=>{if(name==='Recently opened'){setSheet('history');return}if(name==='Queue'){setSheet('queue');return}setLibraryFilter(name);setLibraryTab('Songs');setSelectedPlaylist(null)}}><Icon name={icon}/><b>{name}</b><Icon name="arrow" size={16}/></GlassButton>)}</div>
      {libraryTab==='Playlists'&&!selectedPlaylist?<><div className="section-head"><h2>Playlists</h2><GlassButton className="fab" aria-label="Create playlist" onClick={()=>{setPlaylistName('');setSheet('playlist')}}><Icon name="plus"/></GlassButton></div>{playlists.length?<div className="song-list">{playlists.map(p=><GlassButton className="playlist-row" key={p.id} onClick={()=>{setSelectedPlaylist(p.id);setLibraryTab('Songs')}}><span className="playlist-art"><Icon name="note"/></span><span><b>{p.name}</b><small>{p.tracks.length} tracks</small></span><Icon name="arrow"/></GlassButton>)}</div>:<div className="empty"><Icon name="library" size={32}/><strong>Your playlists will show up here</strong><p>Create your first playlist to organize tracks.</p></div>}</>:<><div className="section-head"><h2>{selectedPlaylist?playlists.find(p=>p.id===selectedPlaylist)?.name:libraryFilter!=='All'?libraryFilter:libraryTab}</h2>{selectedPlaylist&&<GlassButton className="pill" onClick={()=>{setSelectedPlaylist(null);setLibraryTab('Playlists')}}><Icon name="back" size={16}/> Back</GlassButton>}</div>{libraryTab==='Albums'||libraryTab==='Artists'?<div className="album-grid">{libraryTracks.map(t=><GlassButton className="album" key={t.id} onClick={()=>pick(t,libraryTracks)}><Artwork track={t}/><strong>{libraryTab==='Artists'?t.artist:t.album}</strong><small>{t.title}</small></GlassButton>)}</div>:listSection(libraryTracks)}</>}
    </>}
   </div>
  </main>
  <aside className="right-panel"><div className="section-head"><h2>Now playing</h2><GlassButton className="icon" aria-label="Open queue" onClick={()=>setSheet('queue')}><Icon name="queue"/></GlassButton></div><GlassButton className="now-art" onClick={()=>current&&setSheet('player')} aria-label="Open now playing"><Artwork track={current}/></GlassButton><h3>{current?.title||'Ready to listen'}</h3><p>{current?.artist||'Select a track to start listening'}</p>{current?.source==='preview'&&<div className="demo-tag">DESIGN REVIEW · NO AUDIO</div>}{current?.source==='catalog'&&<div className="demo-tag">PLAYBACK PROVIDER NOT CONNECTED</div>}<div className="section-head queue-head"><h2>Up next</h2><span>{queue.length} tracks</span></div>{queue.length?queue.map(id=>{const t=get(id);return t?row(t,queue.map(get).filter((x):x is Track=>!!x)):null}):<p className="muted">Add local files to create a playable queue.</p>}</aside>
  <div className="bottom">
   <div className={"mini prism-container "+(glass?"":"solid-glass")}><PrismGlass enabled={glass} strength={20}/><GlassButton className="mini-track" aria-label="Open player" onClick={()=>current?setSheet('player'):input.current?.click()}><Artwork track={current}/><span><b>{current?.title||'Ready to listen'}</b><small>{current?.artist||'Choose a track'}</small></span></GlassButton><div className="mini-controls"><GlassButton className="icon previous" aria-label="Previous" disabled={!current} onClick={()=>next(-1)}><Icon name="prev"/></GlassButton><GlassButton className="play-circle" aria-label={playing?'Pause':'Play'} onClick={play}><Icon name={playing?'pause':'play'}/></GlassButton><GlassButton className="icon" aria-label="Next" disabled={!current} onClick={()=>next(1)}><Icon name="next"/></GlassButton></div><div className="desktop-seek"><span>{formatTime(elapsed)}</span><LiquidRange min={0} max={duration||1} step=".1" value={Math.min(elapsed,duration||1)} disabled={!duration} aria-label="Mini seek" onChange={e=>{if(audio.current)audio.current.currentTime=+e.target.value;setElapsed(+e.target.value)}}/><span>{formatTime(duration)}</span></div><GlassButton className="icon desktop-queue" aria-label="Queue" onClick={()=>setSheet('queue')}><Icon name="queue"/></GlassButton></div>
   <nav className="mobile-nav prism-container" style={{"--tab-index":tab==="Home"?0:tab==="Search"?1:2} as React.CSSProperties}><PrismGlass enabled={glass} strength={22}/><div className="glass-selection" aria-hidden="true"><PrismGlass enabled={glass} strength={14}/></div>{nav('Home','home')}{nav('Search','search')}{nav('Library','library')}</nav>
  </div>
  {sheet&&<div className={"modal "+(sheet==='player'?"full-player-modal":"")} onClick={()=>setSheet(null)}><section ref={dialog} tabIndex={-1} role="dialog" aria-modal="true" aria-label={sheet==='player'?'Now playing':sheet} className={'sheet '+(sheet==='player'?'player-sheet full-player-sheet player-tone-'+(current?.tone||'blank'):'')} onClick={e=>e.stopPropagation()}>
   {sheet!=='player'&&<div className="sheet-header"><GlassButton className="icon" aria-label="Close panel" onClick={()=>setSheet(null)}><Icon name="down"/></GlassButton><b>{sheet==='playlist'?'New playlist':sheet==='history'?'Recently opened':sheet==='settings'?'Settings':'Queue'}</b><GlassButton className="icon" aria-label="Close" onClick={()=>setSheet(null)}><Icon name="close"/></GlassButton></div>}
   {sheet==='player'&&current&&<FullPlayer track={current} glass={glass} lyrics={lyrics} setLyrics={setLyrics} playing={playing} elapsed={elapsed} duration={duration} volume={volume} shuffle={shuffle} repeat={repeat} liked={favs.includes(current.id)} onClose={()=>setSheet(null)} onPlay={play} onNext={next} onSeek={v=>{if(audio.current&&duration){const t=Math.min(duration,Math.max(0,v));audio.current.currentTime=t;setElapsed(t)}}} onVolume={setVolume} onLike={()=>favorite(current.id)} onShuffle={()=>setShuffle(v=>!v)} onRepeat={()=>setRepeat(v=>!v)} onQueue={()=>setSheet('queue')} playlists={playlists} onPlaylist={addCurrentToPlaylist} onNotice={setNotice} localLines={localLyrics[current.id]||[]} onLyricsImport={lines=>setLocalLyrics(v=>({...v,[current.id]:lines}))}/>}

   {sheet==='queue'&&<div className="sheet-content">{queue.length?queue.map(id=>{const t=get(id);return t?row(t,queue.map(get).filter((x):x is Track=>!!x)):null}):<div className="empty"><b>Queue is empty</b><p>Add local music to start.</p><GlassButton className="pill active-pill" onClick={()=>input.current?.click()}>Add local files</GlassButton></div>}</div>}
   {sheet==='history'&&<div className="sheet-content">{history.length?listSection(history.map(get).filter((x):x is Track=>!!x)):<div className="empty"><b>No recent tracks</b><p>Tracks you open will appear here.</p></div>}</div>}
   {sheet==='settings'&&<div className="sheet-content"><h2>Appearance</h2><div className="segmented liquid-segment" style={{"--choice":theme==="light"?0:1} as React.CSSProperties}><span className="liquid-selection" aria-hidden="true"><PrismGlass enabled={glass} compact strength={10}/></span><GlassButton className={theme==='light'?'selected':''} onClick={()=>setTheme('light')}><Icon name="sun" size={18}/> Light</GlassButton><GlassButton className={theme==='dark'?'selected':''} onClick={()=>setTheme('dark')}><Icon name="moon" size={18}/> Dark</GlassButton></div><h2>Liquid glass</h2><GlassButton className="library-card glass-toggle" onClick={()=>setGlass(g=>!g)} role="switch" aria-checked={glass}><b>Prism glass effects</b><span className={"switch-knob "+(glass?"on":"")} aria-hidden="true"/></GlassButton><p className="muted glass-help">Turn off refraction and transparency for lower-power devices.</p><h2>Source</h2><p className="muted">Your local audio stays on this device. A remote catalogue or playback provider can be connected separately when approved.</p><GlassButton className="library-card" onClick={()=>input.current?.click()}><Icon name="folder"/> Import local music</GlassButton><a className="source-link" href="https://github.com/EchoMusicApp/Echo-Music"><Icon name="download" size={16}/> View source · GPL-3.0</a></div>}
   {sheet==='playlist'&&<form className="sheet-content" onSubmit={e=>{e.preventDefault();addPlaylist()}}><label className="searchbox"><Icon name="note"/><input placeholder="Playlist name" maxLength={60} value={playlistName} onChange={e=>setPlaylistName(e.target.value)} aria-label="Playlist name"/></label><GlassButton type="submit" className="pill active-pill" disabled={!playlistName.trim()}>Create playlist</GlassButton></form>}
  </section></div>}
  {notice&&<div className="toast" role="status">{notice}<GlassButton className="icon" aria-label="Dismiss" onClick={()=>setNotice('')}><Icon name="close"/></GlassButton></div>}
  <input ref={input} type="file" accept="audio/*,.wav,.mp3,.m4a,.ogg,.flac,.aac" multiple hidden onChange={e=>{importFiles(e.target.files);e.target.value=''}}/>
  <audio ref={audio} preload="metadata" onPlay={()=>setPlaying(true)} onPause={()=>setPlaying(false)} onTimeUpdate={()=>setElapsed(audio.current?.currentTime||0)} onLoadedMetadata={()=>setDuration(audio.current?.duration||0)} onEnded={()=>{if(repeat&&audio.current){const token=attempt.current;audio.current.currentTime=0;audio.current.play().catch(error=>{if(error?.name!=='AbortError'&&current)recover(current,token)})}else if(queue.length>1)next(1,true);else setPlaying(false)}} onError={()=>{const t=active.current;if(t?.source==='local'&&audio.current?.error&&audio.current.src===t.url)recover(t,attempt.current)}}/>
 </div></GlassContext.Provider>
}
createRoot(document.getElementById('root')!).render(<App/>)
