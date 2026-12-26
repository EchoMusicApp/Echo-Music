import {test} from 'node:test'
import assert from 'node:assert/strict'
import {searchTracks,toggleId,adjacent,formatTime,demoTracks} from './library.ts'
test('search ignores case and whitespace',()=>assert.equal(searchTracks(demoTracks,'  AFTER ').length,1))
test('empty search returns all, unmatched returns none',()=>{assert.equal(searchTracks(demoTracks,'').length,8);assert.equal(searchTracks(demoTracks,'xxxxx').length,0)})
test('favourite toggle does not mutate',()=>{const a=['x'];assert.deepEqual(toggleId(a,'x'),[]);assert.deepEqual(a,['x']);assert.deepEqual(toggleId(a,'y'),['x','y'])})
test('queue wraps and handles empty queue',()=>{assert.equal(adjacent(['a','b'],'b',1),'a');assert.equal(adjacent(['a','b'],'a',-1),'b');assert.equal(adjacent([],'a',1),undefined)})
test('time formatting guards invalid values',()=>{assert.equal(formatTime(125),'2:05');assert.equal(formatTime(NaN),'0:00')})
