export type LyricLine={time:number|null;text:string}
// Local, user-supplied LRC supports fractional seconds, repeated timestamps,
// offset metadata and plain text. No external lyric or playback scraping.
export function parseLyrics(text:string):LyricLine[]{
 const result:LyricLine[]=[]
 const offset=Number(text.match(/^\[offset:([+-]?\d+)\]/mi)?.[1]||0)/1000
 for(const raw of text.replace(/^\uFEFF/,'').split(/\r?\n/)){
  const line=raw.trim();if(!line)continue
  const stamps=[...line.matchAll(/\[(\d+):(\d{1,2})(?:[.:](\d{1,3}))?\]/g)]
  if(stamps.length){
   const words=line.replace(/\[(\d+):(\d{1,2})(?:[.:](\d{1,3}))?\]/g,'').trim()
   for(const m of stamps)if(Number(m[2])<60)result.push({time:Math.max(0,Number(m[1])*60+Number(m[2])+Number('0.'+(m[3]||'0'))+offset),text:words})
  }else if(!/^\[[a-z]+:/i.test(line))result.push({time:null,text:line})
 }
 return result.sort((a,b)=>(a.time??Infinity)-(b.time??Infinity))
}
export function activeLyric(lines:LyricLine[],seconds:number):number{
 let active=-1
 for(let i=0;i<lines.length;i++){const t=lines[i].time;if(t!==null&&t<=seconds)active=i;else if(t!==null&&t>seconds)break}
 return active>=0&&lines[active].text?active:-1
}
// Entirely original fictional text for the opt-in visual review; not lyrics
// from a recording. The preview advances a silent UI clock only.
export const sampleLyrics:LyricLine[]=[
 {time:0,text:'The rain has left a silver trace'},
 {time:5,text:'A little light across the glass'},
 {time:10,text:'We let the quiet fill the space'},
 {time:15,text:'And watch the evening slowly pass'},
 {time:20,text:'The streets unfold beneath our feet'},
 {time:25,text:'The sky is finding shades of blue'},
 {time:30,text:'No need to hurry through the night'},
 {time:35,text:'Let every moment lead us through'},
 {time:40,text:'A softer world begins again'}
]
