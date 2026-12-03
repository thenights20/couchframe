const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const vm = require('node:vm');
const source = fs.readFileSync('app/src/main/assets/tv.js','utf8');
const block = source.slice(source.indexOf('  // ---------------------------------------------------------------- floating ads (catalog and player)'),source.indexOf('  // ---------------------------------------------------------------- styles'));
function element({text='',tag='DIV',rect=[0,0,400,170],position='static',image=[],controls=[],protectedContent=false,parent=null,attrs={}}={}) {
  const [left,top,width,height]=rect;
  return {parentElement:parent,tagName:tag,innerText:text,textContent:text,position,
    getBoundingClientRect(){return {left,top,width,height,right:left+width,bottom:top+height}},
    getAttribute(k){return attrs[k]||null},closest(){return null},matches(){return false},
    querySelector(s){return protectedContent && s.includes('video')?{}:null},
    querySelectorAll(s){return s.startsWith('img')?image:controls}};
}
function setup(top=true){
  const body=element(),document={body,documentElement:element(),readyState:'loading',addEventListener(){},hidden:false};
  const context=vm.createContext({TOP:top,cfg:{},document,innerWidth:1280,innerHeight:720,getComputedStyle(e){return {position:e.position,zIndex:'10'}}});
  vm.runInContext(block,context);
  return {context,body};
}
function sample(top,label,withImage,protectedContent=false,position='fixed'){
  const {context,body}=setup(top);
  const close=element({tag:'BUTTON',text:'×',rect:[350,4,24,24]});
  const image=element({tag:'IMG',rect:[285,20,60,60]});
  const card=element({text:label+'\nSPF 70\nOpen →',position,parent:body,controls:[close],image:withImage?[image]:[],protectedContent});
  const action=element({tag:'BUTTON',text:'Open →',rect:[0,110,400,60],parent:card});
  return {context,card,action};
}
test('catalog ad with label',()=>{const x=sample(true,'Ad',false);assert.equal(x.context.adCardFor(x.action),x.card)});
test('player product card without Ad label',()=>{const x=sample(true,'',true);assert.equal(x.context.adCardFor(x.action),x.card)});
test('same product card inside player iframe',()=>{const x=sample(false,'',true);assert.equal(x.context.adCardFor(x.action),x.card)});
test('ordinary popup without ad label or image is preserved',()=>{const x=sample(true,'',false);assert.equal(x.context.adCardFor(x.action),null)});
test('video container is never hidden',()=>{const x=sample(true,'Ad',true,true);assert.equal(x.context.adCardFor(x.action),null)});
test('ordinary inline image card is preserved',()=>{const x=sample(true,'',true,false,'static');assert.equal(x.context.adCardFor(x.action),null)});
test('filter is installed in all documents and does not exempt watch pages',()=>{assert.ok(!block.includes("location.pathname.indexOf('/watch')"));assert.ok(block.includes('else startAds()'));});
