import {test} from 'node:test'
import assert from 'node:assert/strict'
import {searchTracks,toggleId,adjacent,formatTime,demoTracks} from './library.ts'
test('search ignores case and whitespace',()=>assert.equal(searchTracks(demoTracks,'  AFTER ').length,1))
test('empty search returns all, unmatched returns none',()=>{assert.equal(searchTracks(demoTracks,'').length,8);assert.equal(searchTracks(demoTracks,'xxxxx').length,0)})
test('favourite toggle does not mutate',()=>{const a=['x'];assert.deepEqual(toggleId(a,'x'),[]);assert.deepEqual(a,['x']);assert.deepEqual(toggleId(a,'y'),['x','y'])})
test('queue wraps and handles empty queue',()=>{assert.equal(adjacent(['a','b'],'b',1),'a');assert.equal(adjacent(['a','b'],'a',-1),'b');assert.equal(adjacent([],'a',1),undefined)})
test('time formatting guards invalid values',()=>{assert.equal(formatTime(125),'2:05');assert.equal(formatTime(NaN),'0:00')})

import {collectionQueue,mergeTracks,recoveryTrack,type Track} from './library.ts'
const local=(id:string):Track=>({id,title:id,artist:'Original QA',album:'Test',tone:'rain',source:'local',url:'blob:'+id})
test('discovery retains search-only metadata after a different query and home refresh',()=>{
 const a={...demoTracks[0],id:'catalog-a',source:'catalog'} as Track
 const b={...a,id:'catalog-b'}
 const c={...a,id:'catalog-c'}
 const discovered=mergeTracks([a],[b])
 assert.equal(mergeTracks(discovered,[c]).find(t=>t.id==='catalog-b')?.id,'catalog-b')
 assert.equal(mergeTracks([a],[{...a,title:'Updated'}])[0].title,'Updated')
})
test('playlist selection plays only its selected playable collection',()=>{
 const a=local('a'),b=local('b'),c=local('c')
 const ids=collectionQueue([a,c],a)
 assert.deepEqual(ids,['a','c'])
 assert.equal(adjacent(ids,'a',1),'c')
 assert.equal(adjacent(ids,'c',1),'a')
 assert.equal(collectionQueue([a,b,c,demoTracks[0]],a).length,3)
})
test('recovery skips failed and unavailable files and stops after one pass',()=>{
 const a=local('a'),b=local('b'),c=local('c')
 assert.equal(recoveryTrack(['a','b','c'],'a',new Set(['a']),[a,b,c])?.id,'b')
 assert.equal(recoveryTrack(['a','b','c'],'b',new Set(['a','b']),[a,b,c])?.id,'c')
 assert.equal(recoveryTrack(['a','b','c'],'c',new Set(['a','b','c']),[a,b,c]),undefined)
 assert.equal(recoveryTrack(['a','b'],'a',new Set(['a']),[a]),undefined)
})
