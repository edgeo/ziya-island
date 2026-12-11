// Usage:
//   node generate.cjs <dependencies directory> <repository root> <temporary output root> --pinyin-only
//   node generate.cjs <dependencies directory> <repository root> <temporary output root> <historical Vite source directory>
// Pinyin-only mode uses the current checkout; full PNG/stroke/JSX rebuilds require the historical source directory.
// Outputs are staged only; review before copying designated assets into the repository.
const fs = require('node:fs');
const path = require('node:path');
const {createRequire} = require('node:module');
const {pathToFileURL} = require('node:url');
const dep = path.resolve(process.argv[2]);
const root = path.resolve(process.argv[3]);
const extraArgs = process.argv.slice(5);
const pinyinOnly = extraArgs.includes('--pinyin-only');
const historicalSources = extraArgs.filter(arg => arg !== '--pinyin-only');
if (historicalSources.length > 1) throw Error('Expected at most one historical Vite source directory');
const source = historicalSources[0] && path.resolve(historicalSources[0]);
if (!pinyinOnly && !source) throw Error('Full asset rebuild requires an explicit historical Vite source directory after the temporary output root');
const req = createRequire(path.join(dep, 'package.json'));
const {zipSync, unzipSync} = req('fflate');
const {Resvg} = req('@resvg/resvg-js');
const {pinyin} = req('pinyin-pro');
const output = path.resolve(process.argv[4]);
if (output === root || output.startsWith(root + path.sep)) throw Error('Output must be outside repository');
if (req('pinyin-pro/package.json').version !== '3.29.5') throw Error('Expected pinyin-pro 3.29.5');
const assets = path.join(output, 'app/src/main/assets');
const tools = path.join(output, 'tools/assets');
fs.mkdirSync(assets,{recursive:true});
fs.mkdirSync(tools,{recursive:true});
const json = p => JSON.parse(fs.readFileSync(p, 'utf8'));
const save = (p, v) => fs.writeFileSync(path.join(assets,p),JSON.stringify(v));
const unified = /^\p{Unified_Ideograph}$/u;
function orderedReadings(c,valid) {
 const options={type:'array',toneType:'symbol',toneSandhi:false};
 // multiple:true orders 了 differently from the normal single-character API.
 return [...new Set([...pinyin(c,options),...pinyin(c,{...options,multiple:true})])].filter(valid);
}
async function loadDictionaries() {
 const base=path.join(dep,'node_modules/pinyin-pro/dist/esm/data');
 const result={};
 for(const name of ['dict2','dict3','dict4','dict5','surname']) result[name]=(await import(pathToFileURL(path.join(base,name+'.mjs')).href)).default;
 const special=await import(pathToFileURL(path.join(base,'special.mjs')).href);
 result.NumberDict=Object.fromEntries(special.PatternNumberDict.map(row=>[row.zh,row.pinyin]));
 result.toneSandhiMap=special.toneSandhiMap;
 if(Object.values(result).some(d=>!d)) throw Error('Missing upstream dictionary export');
 return result;
}
if (pinyinOnly) {
 const valid = s => /^[a-züêāáǎàēéěèīíǐìōóǒòūúǔùǖǘǚǜńňǹḿếềê]+$/u.test(s);
 const chars = json(path.join(root,'app/src/main/assets/stroke-characters.json'));
 const readings = {}, missing=[];
 for (const c of chars) {
  readings[c]=orderedReadings(c,valid);
  if(!readings[c].length) missing.push(c);
 }
 loadDictionaries().then(dictionaries => {
  const keys=new Set(Object.values(dictionaries).flatMap(d=>Object.keys(d)));
  const builtIn=json(path.join(root,'app/src/main/assets/characters.json'));
  for(const row of builtIn) for(const w of row.words) keys.add(w);
  const phrases={};
  for(const word of [...keys].sort()) {
   const cs=Array.from(word);
   if(cs.length<2||cs.length>6||!cs.every(c=>unified.test(c))) continue;
   const syllables=pinyin(word,{type:'array',toneType:'symbol',toneSandhi:false});
   if(syllables.length===cs.length&&syllables.every(valid)) phrases[word]=syllables;
  }
  fs.writeFileSync(path.join(assets,'pinyin-readings.json'),JSON.stringify(readings));
  fs.writeFileSync(path.join(assets,'pinyin-phrases.json'),JSON.stringify(phrases));
  const report={pinyinVersion:require(path.join(dep,'node_modules/pinyin-pro/package.json')).version,pinyinCharacters:Object.keys(readings).length,pinyinPhrases:Object.keys(phrases).length,missingPinyin:missing,samples:{行:readings['行'],孩子:phrases['孩子'],银行:phrases['银行'],重庆:phrases['重庆']}};
  fs.writeFileSync(path.join(tools,'report.json'),JSON.stringify(report,null,2));
  console.log(JSON.stringify(report,null,2));
 }).catch(e=>{console.error(e);process.exit(1)});
} else (async () => {
 fs.mkdirSync(path.join(assets,'story-icons'),{recursive:true});
 // Development metadata belongs outside APK assets.
 for (const name of ['characters.json','character-stories.json','story-scenes.json']) fs.copyFileSync(path.join(source,'src/data',name),path.join(assets,name));
 const drawable = path.join(output,'app/src/main/res/drawable-nodpi');
 fs.mkdirSync(drawable,{recursive:true});
 fs.copyFileSync(path.join(source,'public/assets/reading-bunny.png'),path.join(drawable,'reading_bunny.png'));
 const data = path.join(dep,'node_modules/hanzi-writer-data');
 const chars = fs.readdirSync(data).filter(n=>n.endsWith('.json') && unified.test(n.slice(0,-5))).map(n=>n.slice(0,-5)).sort((a,b)=>a.codePointAt(0)-b.codePointAt(0));
 const entries = {};
 const zipOpts = {level:9,mtime:new Date(2000,0,1)};
 for(const c of chars) entries[c+'.json']=[fs.readFileSync(path.join(data,c+'.json')),zipOpts];
 entries['ARPHICPL.TXT']=[fs.readFileSync(path.join(data,'ARPHICPL.TXT')),zipOpts];
 fs.writeFileSync(path.join(assets,'strokes.zip'),zipSync(entries));
 save('stroke-characters.json',chars);
 const readings = {}, missing=[];
 const valid = s => /^[a-züêāáǎàēéěèīíǐìōóǒòūúǔùǖǘǚǜńňǹḿếềê]+$/u.test(s);
 for(const c of chars) {
  readings[c]=orderedReadings(c,valid);
  if(!readings[c].length) missing.push(c);
 }
 save('pinyin-readings.json',readings);
 // Read candidate keys from the official package's unmodified ESM data modules.
 const dictionaries=await loadDictionaries();
 const phrases={};
 const keys=new Set(Object.values(dictionaries).flatMap(d=>Object.keys(d)));
 const builtIn=json(path.join(assets,'characters.json'));
 for(const row of builtIn) for(const w of row.words) keys.add(w);
 for(const word of [...keys].sort()) {
  const cs=Array.from(word);
  if(cs.length<2 || cs.length>6 || !cs.every(c=>unified.test(c))) continue;
  const syllables=pinyin(word,{type:'array',toneType:'symbol',toneSandhi:false});
  if(syllables.length===cs.length && syllables.every(valid)) phrases[word]=syllables;
 }
 save('pinyin-phrases.json',phrases);
 // Render the original JSX without changing geometry, viewBox, colors or icon definitions.
 const jsx=fs.readFileSync(path.join(source,'src/components/StoryScene.jsx'),'utf8');
 const jsxPath=path.join(dep,'StoryScene.jsx');
 fs.writeFileSync(jsxPath,jsx.replace("'../data/story-scenes.json'",JSON.stringify(path.join(source,'src/data/story-scenes.json').replaceAll('\\','/'))));
 req('esbuild').buildSync({entryPoints:[jsxPath],outfile:path.join(dep,'scene.cjs'),bundle:true,platform:'node',format:'cjs',jsx:'automatic',external:['react','react-dom','lucide-react'],logLevel:'warning'});
 const {StoryScene}=req(path.join(dep,'scene.cjs'));
 const React=req('react');
 const {renderToStaticMarkup}=req('react-dom/server');
 const scenes=json(path.join(assets,'story-scenes.json'));
 for(const scene of scenes) {
  const svg=renderToStaticMarkup(React.createElement(StoryScene,{scene,xmlns:'http://www.w3.org/2000/svg',width:720,height:600}));
  if(!svg.includes('viewBox="0 0 240 200"')) throw Error('viewBox changed');
  fs.writeFileSync(path.join(assets,'story-icons',scene+'.png'),new Resvg(svg,{font:{loadSystemFonts:false}}).render().asPng());
 }
 const stories=json(path.join(assets,'character-stories.json'));
 for(const row of builtIn) {
  if(!chars.includes(row.char)) throw Error('Missing stroke '+row.char);
  if(!stories[row.char] || stories[row.char].frames.length!==3) throw Error('Missing 3-frame story '+row.char);
 }
 for(const [c,s] of Object.entries(stories)) if(!scenes.includes(s.scene)) throw Error('Missing scene '+c);
 const unzipped=unzipSync(fs.readFileSync(path.join(assets,'strokes.zip')));
 for(const c of chars) if(!Buffer.from(unzipped[c+'.json']).equals(fs.readFileSync(path.join(data,c+'.json')))) throw Error('ZIP mismatch '+c);
 for(const c of ['日','月']) {
  const s=JSON.parse(Buffer.from(unzipped[c+'.json']).toString());
  if(s.strokes.length!==4||s.medians.length!==4) throw Error('Wrong strokes '+c);
 }
 for(const name of ['package.json','package-lock.json','generate.cjs']) fs.copyFileSync(path.join(__dirname,name),path.join(tools,name));
 const report={strokeCharacters:chars.length,zipEntries:Object.keys(unzipped).length,builtInCharacters:builtIn.length,stories:Object.keys(stories).length,storyFrames:Object.values(stories).reduce((n,s)=>n+s.frames.length,0),scenePngs:scenes.length,pngDimensions:[720,600],pinyinCharacters:Object.keys(readings).length,pinyinPhrases:Object.keys(phrases).length,missingPinyin:missing,samples:{日:readings['日'],月:readings['月'],重庆:phrases['重庆'],银行:phrases['银行']}};
 fs.writeFileSync(path.join(tools,'report.json'),JSON.stringify(report,null,2));
 console.log(JSON.stringify(report,null,2));
})().catch(e=>{console.error(e);process.exit(1)});
