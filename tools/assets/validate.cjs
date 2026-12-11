// Usage: node validate.cjs <dependencies directory> <repository root> <temporary output root>
const fs=require('node:fs');
const path=require('node:path');
const assert=require('node:assert/strict');
const {createRequire}=require('node:module');
const [dep,root,out]=process.argv.slice(2).map(p=>path.resolve(p));
const {pinyin}=createRequire(path.join(dep,'package.json'))('pinyin-pro');
const read=p=>JSON.parse(fs.readFileSync(p,'utf8'));
const assets=path.join(out,'app/src/main/assets');
const readings=read(path.join(assets,'pinyin-readings.json'));
const phrases=read(path.join(assets,'pinyin-phrases.json'));
const reportPath=path.join(out,'tools/assets/report.json');
const report=read(reportPath);
const opts={type:'array',toneType:'symbol',toneSandhi:false};
const valid=s=>/^[a-züêāáǎàēéěèīíǐìōóǒòūúǔùǖǘǚǜńňǹḿếềê]+$/u.test(s);
let primaryReorders=[];
for(const [c,rs] of Object.entries(readings)) {
 const multiple=[...new Set(pinyin(c,{...opts,multiple:true}))].filter(valid);
 assert.deepEqual([...rs].sort(),[...multiple].sort(),c);
 if(rs.length) {
  assert.equal(rs[0],pinyin(c,opts)[0],c);
  if(rs[0]!==multiple[0]) primaryReorders.push(c);
 }
}
for(const [w,rs] of Object.entries(phrases)) {
 assert.equal(Array.from(w).length,rs.length,w);
 assert.deepEqual(rs,pinyin(w,opts),w);
}
const lookup=w=>phrases[w]??Array.from(w,c=>readings[c]?.[0]??c);
const cases=[
 ['行走',['xíng','zǒu']],['银行',['yín','háng']],['孩子',['hái','zi']],
 ['重庆',['chóng','qìng']],['长大',['zhǎng','dà']],['音乐',['yīn','yuè']],
 ['一天',['yī','tiān']],['不是',['bù','shì']],['一只',['yī','zhī']],
 ['春天',['chūn','tiān']],['春风',['chūn','fēng']],
];
for(const [w,expected] of cases) {
 assert.deepEqual(lookup(w),expected,w);
 assert.deepEqual(pinyin(w,opts),expected,w+' engine');
}
assert.ok(readings['行'].includes('xíng')&&readings['行'].includes('háng'));
assert.equal(lookup('银行')[1]==='xíng',false);
assert.equal(lookup('孩子')[1]==='zǐ',false);
assert.equal(readings['𰻞']?.length??0,0);
const builtIn=read(path.join(root,'app/src/main/assets/characters.json'));
let wordCount=0,lookupDifferences=[];
for(const row of builtIn) {
 assert.ok(readings[row.char].includes(row.pinyin),row.char);
 for(const w of row.words) {
  wordCount++;
  assert.deepEqual(lookup(w),pinyin(w,opts),w);
  Array.from(w).forEach((c,i)=>{if(c===row.char)assert.equal(lookup(w)[i],row.pinyin,w);});
 }
}
// Fixed lookup does not segment arbitrary inputs; record real contextual differences.
for(const w of ['银行行长','重庆银行','音乐老师','长大以后','孩子们']) {
 const fixed=lookup(w),engine=pinyin(w,opts);
 if(JSON.stringify(fixed)!==JSON.stringify(engine))lookupDifferences.push({word:w,fixed,engine});
}
const original=read(path.join(root,'app/src/main/assets/pinyin-readings.json'));
const originalPhrases=read(path.join(root,'app/src/main/assets/pinyin-phrases.json'));
report.validation={
 readingsCompared:Object.keys(readings).length,phrasesCompared:Object.keys(phrases).length,
 primaryReorders,representativeCases:cases.map(([word,expected])=>({word,expected,fixedPhrase:!!phrases[word]})),
 dictionaryTestSemantics:['行 supports xíng/háng','行走 accepts xíng; 银行 rejects xíng','孩子 rejects zǐ (neutral zi)','𰻞 has no usable reading'],
 builtInCharacters:builtIn.length,builtInWordOccurrences:wordCount,
 changedReadingArrays:Object.keys(readings).filter(c=>JSON.stringify(readings[c])!==JSON.stringify(original[c])).length,
 changedPhraseArrays:Object.keys(phrases).filter(w=>JSON.stringify(phrases[w])!==JSON.stringify(originalPhrases[w])).length,
 remainingDifferences:lookupDifferences,
 scope:'Representative pronunciation semantics from dictionary.test.js plus no-sandhi probes; not the complete Vite test suite or Kotlin/Gradle tests. Fixed lookup + first-reading fallback cannot reproduce contextual segmentation for arbitrary 2–6-character inputs.'
};
fs.writeFileSync(reportPath,JSON.stringify(report,null,2));
console.log(JSON.stringify(report.validation,null,2));
