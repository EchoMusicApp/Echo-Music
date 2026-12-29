import {test} from 'node:test'
import assert from 'node:assert/strict'
import {prismOffset,displacementPixels} from './glassMath.ts'
test('capsule interior stays neutral; edges refract inward symmetrically',()=>{
 assert.deepEqual(prismOffset(100,30,200,60,30,16),[0,0])
 const left=prismOffset(2,30,200,60,30,16)
 const right=prismOffset(198,30,200,60,30,16)
 assert.ok(left[0]>.8);assert.ok(right[0]<-.8);assert.ok(Math.abs(left[0]+right[0])<.00001)
})
test('displacement pixel map is bounded and opaque',()=>{
 const map=displacementPixels(80,30,320,60,30,16)
 assert.equal(map.length,80*30*4)
 assert.ok(map.every((v,i)=>i%4!==3||v===255))
})
