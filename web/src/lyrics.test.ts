import {test} from 'node:test'
import assert from 'node:assert/strict'
import {parseLyrics,activeLyric} from './lyrics.ts'
test('LRC timestamps, repeated lines, fraction, metadata and offset are handled',()=>{
 const lines=parseLyrics('[ar:Artist]\n[offset:250]\n[00:05.50][00:12.050]Line one\n[00:02.00]Line two')
 assert.deepEqual(lines,[{time:2.25,text:'Line two'},{time:5.75,text:'Line one'},{time:12.3,text:'Line one'}])
 assert.equal(activeLyric(lines,5.8),1);assert.equal(activeLyric(lines,0),-1)
})
test('plain lyrics remain readable without invented timing',()=>{
 assert.deepEqual(parseLyrics('first\n\nsecond'),[{time:null,text:'first'},{time:null,text:'second'}])
 assert.equal(activeLyric(parseLyrics('first'),45),-1)
})
test('empty timestamped cues clear highlights during instrumental breaks',()=>{
 const lines=parseLyrics('[00:01]Original example\n[00:05]\n[00:10]Another line')
 assert.deepEqual(lines,[{time:1,text:'Original example'},{time:5,text:''},{time:10,text:'Another line'}])
 assert.equal(activeLyric(lines,4),0)
 assert.equal(activeLyric(lines,5),-1)
 assert.equal(activeLyric(lines,9),-1)
 assert.equal(activeLyric(lines,10),2)
})
