import {test} from 'node:test'
import assert from 'node:assert/strict'
import {previewProvider} from './provider.ts'
test('preview only returns labeled, non-playable fixtures',async()=>{
 const a=await previewProvider.home()
 assert.equal(a.length,8)
 assert.ok(a.every(x=>x.source==='preview'&&!('url' in x)))
 assert.ok(previewProvider.isPreview)
})
test('catalog adapter finds matching preview metadata',async()=>{
 assert.equal((await previewProvider.search('night drive')).length,1)
 assert.equal((await previewProvider.search('unknown')).length,0)
})
import {createCatalogProvider,normalizeCatalog} from './provider.ts'
test('normal mode uses an empty real local catalogue, not fixtures',async()=>{
 const p=createCatalogProvider()
 assert.equal(p.isPreview,false)
 assert.deepEqual(await p.home(),[])
 assert.deepEqual(await p.search('track'),[])
})
test('metadata adapter rejects bad response and does not accept raw audio URLs',()=>{
 assert.throws(()=>normalizeCatalog({items:[]}))
 const tracks=normalizeCatalog({tracks:[{id:'x',title:'Track',artist:'Artist',url:'https://bad.invalid/audio',artworkUrl:'javascript:alert(1)'}]})
 assert.equal(tracks.length,1)
 assert.equal(tracks[0].source,'catalog')
 assert.equal('url' in tracks[0],false)
 assert.equal(tracks[0].artworkUrl,undefined)
})
