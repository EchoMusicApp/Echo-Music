export type Track = { id: string; title: string; artist: string; album: string; tone: string; mood?: string; source: 'preview'|'local'|'catalog'; url?: string; artworkUrl?: string }
export const demoTracks: Track[] = [
 {id:'demo-1',title:'After the rain',artist:'Luna Vale · demo',album:'After the rain',tone:'rain',mood:'Relax',source:'preview'},
 {id:'demo-2',title:'Night drive',artist:'Neon Atlas · demo',album:'Midnight roads',tone:'night',mood:'Energize',source:'preview'},
 {id:'demo-3',title:'Golden hour',artist:'Cedar Bloom · demo',album:'Golden hour',tone:'gold',mood:'Feel good',source:'preview'},
 {id:'demo-4',title:'Blue horizon',artist:'Arden Coast · demo',album:'Watercolour',tone:'sea',mood:'Relax',source:'preview'},
 {id:'demo-5',title:'Out of orbit',artist:'Orbit Club · demo',album:'Out of orbit',tone:'orbit',mood:'Workout',source:'preview'},
 {id:'demo-6',title:'Soft focus',artist:'Juniper · demo',album:'Soft focus',tone:'rose',mood:'Feel good',source:'preview'},
 {id:'demo-7',title:'Mountain air',artist:'Briar Fields · demo',album:'Northbound',tone:'forest',mood:'Focus',source:'preview'},
 {id:'demo-8',title:'Motion lines',artist:'Aerial · demo',album:'Motion lines',tone:'motion',mood:'Workout',source:'preview'}
]
export function searchTracks(tracks: Track[], query: string): Track[] {
 const q = query.trim().toLowerCase()
 return tracks.filter(t => [t.title,t.artist,t.album,t.mood||''].some(v => v.toLowerCase().includes(q)))
}
export function toggleId(ids: string[], id: string): string[] { return ids.includes(id) ? ids.filter(x=>x!==id) : [...ids,id] }
export function adjacent(queue: string[], id: string, direction: number): string | undefined {
 if (!queue.length) return undefined
 const index=queue.indexOf(id)
 return queue[(index < 0 ? 0 : (index+direction+queue.length)%queue.length)]
}
export function formatTime(seconds: number): string {
 if (!Number.isFinite(seconds) || seconds<0) return '0:00'
 return Math.floor(seconds/60)+':'+String(Math.floor(seconds%60)).padStart(2,'0')
}

// Do not discard a discovered track merely because a new search replaces its
// results. Newer metadata wins, and local object URLs remain session-only.
export function mergeTracks(...collections: Track[][]): Track[] {
 const result=new Map<string,Track>()
 for(const tracks of collections)for(const track of tracks)result.set(track.id,track)
 return [...result.values()]
}
export function collectionQueue(tracks: Track[], selected: Track): string[] {
 return [...new Set(tracks.filter(t=>t.source===selected.source&&(t.source!=='local'||!!t.url)).map(t=>t.id).concat(selected.id))]
}
// All failed IDs are excluded; at most one pass through the active queue.
// Unlike normal Next, automatic recovery cannot revisit a failed track.
export function recoveryTrack(queue: string[], failedId: string, failed: ReadonlySet<string>, tracks: Track[]): Track|undefined {
 const start=queue.indexOf(failedId)
 for(let step=1;step<=queue.length;step++){
  const id=queue[(start+step+queue.length)%queue.length]
  if(id===failedId||failed.has(id))continue
  const t=tracks.find(t=>t.id===id&&t.source==='local'&&!!t.url)
  if(t)return t
 }
}
