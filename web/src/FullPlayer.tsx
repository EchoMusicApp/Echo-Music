import {useEffect,useRef,useState,type CSSProperties} from 'react'
import {Artwork,Icon} from './components'
import {GlassButton,LiquidRange} from './GlassControls'
import {PrismGlass} from './PrismGlass'
import {formatTime,type Track} from './library'
import {activeLyric,parseLyrics,sampleLyrics,type LyricLine} from './lyrics'
type Playlist={id:string;name:string;tracks:string[]}
type Props={track:Track;glass:boolean;playing:boolean;elapsed:number;duration:number;volume:number;shuffle:boolean;repeat:boolean;liked:boolean;lyrics:boolean;setLyrics:(v:boolean)=>void;onClose:()=>void;onPlay:()=>void;onNext:(direction:number)=>void;onSeek:(v:number)=>void;onVolume:(v:number)=>void;onLike:()=>void;onShuffle:()=>void;onRepeat:()=>void;onQueue:()=>void;playlists:Playlist[];onPlaylist:(id:string)=>void;onNotice:(message:string)=>void;localLines:LyricLine[];onLyricsImport:(lines:LyricLine[])=>void}
export function FullPlayer(p:Props){
 const {track,glass,lyrics}=p,preview=track.source==='preview'
 const file=useRef<HTMLInputElement>(null),activeRef=useRef<HTMLButtonElement>(null)
 const [demoTime,setDemoTime]=useState(11),[running,setRunning]=useState(false),[immersive,setImmersive]=useState(false)
 useEffect(()=>{setDemoTime(11);setRunning(false)},[track.id])
 useEffect(()=>{if(!running||!lyrics||!preview)return;const id=window.setInterval(()=>setDemoTime(t=>t>=44?0:t+.25),250);return()=>clearInterval(id)},[running,lyrics,preview])
 useEffect(()=>{const update=()=>setImmersive(!!document.fullscreenElement);document.addEventListener('fullscreenchange',update);return()=>document.removeEventListener('fullscreenchange',update)},[])
 const lines=preview?sampleLyrics:p.localLines
 const current=activeLyric(lines,preview?demoTime:p.elapsed)
 useEffect(()=>{if(lyrics&&current>=0)activeRef.current?.scrollIntoView({block:'center',behavior:matchMedia('(prefers-reduced-motion: reduce)').matches?'auto':'smooth'})},[current,lyrics])
 const close=()=>{if(document.fullscreenElement)void document.exitFullscreen().catch(()=>{});p.onClose()}
 useEffect(()=>{const key=(e:KeyboardEvent)=>{if(e.key==='Escape'&&!document.fullscreenElement)p.onClose()};window.addEventListener('keydown',key);return()=>window.removeEventListener('keydown',key)},[p.onClose])
 const full=async()=>{try{if(document.fullscreenElement)await document.exitFullscreen();else if(document.documentElement.requestFullscreen)await document.documentElement.requestFullscreen();else p.onNotice('Already using the full available viewport.')}catch{p.onNotice('Browser fullscreen is unavailable; the player still fills the viewport.')}}
 const loadLyrics=async(f?:File)=>{if(!f)return;if(f.size>1024*1024){p.onNotice('Choose a lyrics file below 1 MB.');return}try{const parsed=parseLyrics(await f.text());if(!parsed.length){p.onNotice('No readable lyric lines found.');return}p.onLyricsImport(parsed)}catch{p.onNotice('Unable to read the lyrics file.')}}
 return <div className={'full-player '+(lyrics?'full-lyrics':'full-song')}>
  <header className="full-player-top">
   <GlassButton className="icon" aria-label="Minimize player" onClick={close}><Icon name="down" size={24}/></GlassButton>
   <div className="full-player-label"><span>NOW PLAYING</span><strong>Echo Music</strong></div>
   <div className="full-player-actions"><GlassButton className="icon" aria-label={immersive?'Exit browser fullscreen':'Enter browser fullscreen'} onClick={full}><svg viewBox="0 0 24 24" width="22" height="22" fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round"><path d={immersive?'M4 9h5V4m11 5h-5V4M4 15h5v5m11-5h-5v5':'M9 4H4v5m11-5h5v5M4 15v5h5m11-5v5h-5'}/></svg></GlassButton><GlassButton className="icon" aria-label="Close player" onClick={close}><Icon name="close"/></GlassButton></div>
  </header>
  <div className="player-tabs prism-container liquid-segment full-tabs" style={{'--choice':lyrics?1:0} as CSSProperties}><PrismGlass enabled={glass} strength={10}/><span className="liquid-selection" aria-hidden="true"><PrismGlass enabled={glass} compact strength={9}/></span><GlassButton className={!lyrics?'chosen':''} aria-pressed={!lyrics} onClick={()=>p.setLyrics(false)}><Icon name="note" size={17}/> Song</GlassButton><GlassButton className={lyrics?'chosen':''} aria-pressed={lyrics} onClick={()=>p.setLyrics(true)}><Icon name="lyrics" size={17}/> Lyrics</GlassButton></div>
  <div className="full-player-layout">
   <div className="full-cover"><Artwork track={track} className="full-art"/><div className="full-cover-meta"><span>{track.album}</span><span>{preview?'DESIGN REVIEW · FICTIONAL ARTWORK':'ECHO MUSIC · NOW PLAYING'}</span></div></div>
   <section className="full-controls" aria-label="Playback controls">
    <div className="full-track-heading"><div><div className="full-eyebrow">{preview?'DESIGN REVIEW · NO AUDIO':track.source==='local'?'ON YOUR DEVICE':'CATALOGUE'}</div><h1>{track.title}</h1><p>{track.artist}</p></div><GlassButton className={'icon '+(p.liked?'liked':'')} aria-label="Like current song" aria-pressed={p.liked} onClick={p.onLike}><Icon name={p.liked?'heartFilled':'heart'} size={27}/></GlassButton></div>
    <LiquidRange min={0} max={p.duration||1} step=".1" value={Math.min(p.elapsed,p.duration||1)} disabled={!p.duration} aria-label="Seek" onChange={e=>p.onSeek(+e.target.value)}/>
    <div className="time-row"><span>{formatTime(p.elapsed)}</span><span>{formatTime(p.duration)}</span></div>
    <div className="transport"><GlassButton className={'icon '+(p.shuffle?'liked':'')} aria-label="Shuffle" aria-pressed={p.shuffle} onClick={p.onShuffle}><Icon name="shuffle"/></GlassButton><GlassButton className="skip-button" aria-label="Previous track" onClick={()=>p.onNext(-1)}><Icon name="prev" size={25}/></GlassButton><GlassButton className="big-play" onClick={p.onPlay} aria-label={p.playing?'Pause':'Play'}><Icon name={p.playing?'pause':'play'} size={33}/></GlassButton><GlassButton className="skip-button" aria-label="Next track" onClick={()=>p.onNext(1)}><Icon name="next" size={25}/></GlassButton><GlassButton className={'icon '+(p.repeat?'liked':'')} aria-label="Repeat" aria-pressed={p.repeat} onClick={p.onRepeat}><Icon name="repeat"/></GlassButton></div>
    <div className="player-foot"><Icon name="volume"/><LiquidRange min="0" max="1" step=".05" value={p.volume} aria-label="Volume" onChange={e=>p.onVolume(+e.target.value)}/><GlassButton className="icon" aria-label="Show queue" onClick={p.onQueue}><Icon name="queue"/></GlassButton></div>
    {p.playlists.length>0&&<div className="playlist-add"><label>Add to playlist <select onChange={e=>{if(e.target.value)p.onPlaylist(e.target.value);e.target.value=''}}><option value="">Choose…</option>{p.playlists.map(x=><option key={x.id} value={x.id}>{x.name}</option>)}</select></label></div>}
   </section>
   {lyrics&&<section className="full-lyric-panel" aria-label="Lyrics">
    <div className="lyric-heading"><div><span className="full-eyebrow">{preview?'ORIGINAL FICTIONAL SAMPLE · SILENT PREVIEW':track.source==='local'?'LOCAL LYRICS':'LYRICS'}</span><h2>{track.title}</h2></div>{preview?<GlassButton className="pill" onClick={()=>setRunning(v=>!v)}>{running?'Pause preview':'Animate lyrics'}</GlassButton>:track.source==='local'?<GlassButton className="pill" onClick={()=>file.current?.click()}>Import LRC / text</GlassButton>:null}</div>
    <input ref={file} type="file" accept=".lrc,.txt,text/plain" hidden onChange={e=>{void loadLyrics(e.target.files?.[0]);e.target.value=''}}/>
    {lines.length?<div className="lyric-scroll">{lines.map((line,i)=><button key={i} ref={i===current?activeRef:null} className={'lyric-line '+(i===current?'active':i<current?'past':'')} aria-current={i===current?'true':undefined} disabled={line.time===null||(!preview&&(!p.duration||track.source!=='local'))} onClick={()=>line.time!==null&&(preview?setDemoTime(line.time):p.onSeek(line.time))}>{line.text}</button>)}</div>:<div className="full-lyric-empty"><Icon name="lyrics" size={42}/><h3>Lyrics aren't available yet</h3><p>{track.source==='local'?'Import your own .lrc file for synced lyrics or .txt for plain lyrics. Your file stays in this browser.':'No authorized lyrics provider connected.'}</p></div>}
    <div className="lyric-footer">{preview?'Silent lyric timing demonstration · original text':lines.some(l=>l.time!==null)?'Synced to the current local audio · tap a timestamped line to seek':'Plain lyrics · scroll to read'}</div>
   </section>}
  </div>
 </div>
}
