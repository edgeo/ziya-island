import { useEffect, useRef, useState } from 'react';
import { ArrowRight, BookOpen, CheckCircle2, Flower2, Leaf, LockKeyhole, Map, Search, Sparkles, Sprout, Star, Trophy, Volume2, X } from 'lucide-react';
import { getCharacterStory } from '../lib/stories.js';
import { StoryScene } from './StoryScene.jsx';
import './collections.css';

const normalize = text => text.normalize('NFD').replace(/\p{M}/gu, '').toLowerCase();

export function CharacterCollection({ dictionary, customEntries = [], progress, nextChar, onLearn, onContinue, onSpeak }) {
  const [filter, setFilter] = useState('known');
  const [query, setQuery] = useState('');
  const [detail, setDetail] = useState(null);
  const dialogRef = useRef(null);
  const triggerRef = useRef(null);
  const known = new Set(progress.known);
  const traced = new Set(progress.traced);
  const isLearned = entry => known.has(entry.char) && traced.has(entry.char);
  const learnedCount = dictionary.filter(isLearned).length;
  const entries = dictionary.filter(entry => (filter === 'all' || filter === 'known' && isLearned(entry)
    || filter === 'custom' && customEntries.some(custom => custom.char === entry.char))
    && normalize([entry.char, entry.pinyin, ...entry.words].join(' ')).includes(normalize(query.trim())));

  useEffect(() => {
    if (detail && !dialogRef.current.open) dialogRef.current.showModal();
  }, [detail]);

  function closeDetail() {
    window.speechSynthesis?.cancel();
    dialogRef.current.close();
    setDetail(null);
    triggerRef.current?.focus();
  }

  return <section className="character-collection" aria-labelledby="collection-title">
    <header className="page-heading"><span className="eyebrow"><BookOpen size={17} />认识的每一个字，都值得珍藏</span><h1 id="collection-title">我的汉字朋友<span>{learnedCount} / {dictionary.length}</span></h1><p>点开一张字卡，听一听，再和老朋友玩一遍。</p></header>
    <div className="collection-track" role="progressbar" aria-label="已收集的汉字" aria-valuemin={0} aria-valuemax={dictionary.length} aria-valuenow={learnedCount}><span style={{ width: `${learnedCount / dictionary.length * 100}%` }} /></div>
    <div className="collection-toolbar"><div className="collection-tabs" aria-label="字卡分类">{[{ id: 'known', label: '已收集' }, { id: 'all', label: '全部汉字' }, { id: 'custom', label: '新朋友' }].map(item => <button key={item.id} aria-pressed={filter === item.id} onClick={() => setFilter(item.id)}>{item.label}</button>)}</div><label className="collection-search"><Search size={19} /><input value={query} onChange={event => setQuery(event.target.value)} aria-label="搜索字库" placeholder="汉字、拼音、词语" />{query && <button onClick={() => setQuery('')} aria-label="清除搜索"><X size={18} /></button>}</label></div>
    <p className="collection-caption">{entries.length} 张字卡{filter === 'all' ? ' · 沿着地图，慢慢点亮它们' : ' · 点一点，听听它的故事'}</p>
    <div className="collection-grid">{entries.map(entry => {
      const learned = isLearned(entry);
      const unlocked = learned || entry.char === nextChar || known.has(entry.char);
      return <button key={entry.char} className={`collection-card ${learned ? 'learned' : unlocked ? 'next' : 'locked'}`} disabled={!unlocked} aria-label={`${learned ? '查看' : unlocked ? '认识' : '尚未解锁'}${entry.char}`} onClick={event => { triggerRef.current = event.currentTarget; setDetail(entry); }}>
        <span className="collection-card-stamp">{learned ? <CheckCircle2 size={17} /> : unlocked ? <Sparkles size={17} /> : <LockKeyhole size={15} />}</span><small>{entry.pinyin}</small><b>{entry.char}</b><span>{entry.words[0]}</span><em>{learned ? '好朋友' : unlocked ? '下一位朋友' : '等待相遇'}</em>
      </button>;
    })}</div>
    {!entries.length && <div className="collection-empty"><BookOpen size={45} /><Sprout size={25} /><h2>{query ? '换个词找找看' : filter === 'custom' ? customEntries.length ? '没找到符合条件的汉字' : '新的朋友，还在路上' : '第一张字卡，等你来收集'}</h2><p>{query ? '试试汉字、没有声调的拼音，或常用词。' : filter === 'custom' ? customEntries.length ? '试试搜索汉字或常用词。' : '家长带来的新汉字，会接在探险路线后面。' : '和小芽完成一次小探险，就能带它回家。'}</p><button className="primary-button" onClick={onContinue}>去探险<ArrowRight size={19} /></button></div>}
    <dialog className="character-detail" ref={dialogRef} aria-labelledby="detail-title" onCancel={event => { event.preventDefault(); closeDetail(); }} onClick={event => { if (event.target === dialogRef.current) { const rect = dialogRef.current.getBoundingClientRect(); if (event.clientX < rect.left || event.clientX > rect.right || event.clientY < rect.top || event.clientY > rect.bottom) closeDetail(); } }}>
      {detail && <><button className="detail-close icon-button" onClick={closeDetail} aria-label="关闭字卡"><X size={21} /></button><span className="eyebrow"><Leaf size={16} />汉字朋友的小档案</span><div className="detail-hero"><StoryScene scene={getCharacterStory(detail).scene} /><div><span>{detail.pinyin}</span><h2 id="detail-title">{detail.char}</h2></div></div><p className="detail-meaning">{detail.meaning}</p><div className="detail-words">{detail.words.map(word => <button key={word} onClick={() => onSpeak(word)} aria-label={`听词语${word}`}><Volume2 size={18} />{word}</button>)}</div><button className="primary-button" onClick={() => { const entry = detail; closeDetail(); onLearn(entry); }}>{isLearned(detail) ? '再玩一次' : '认识这个字'}<ArrowRight size={19} /></button><p className="detail-note">看故事、听音找字、送进词语、亲手写一写</p></>}
    </dialog>
  </section>;
}

export function GrowthGarden({ dictionary, progress, onReview, onHome }) {
  const learned = dictionary.filter(entry => progress.known.includes(entry.char) && progress.traced.includes(entry.char)).length;
  const batches = Array.from({ length: Math.ceil(dictionary.length / 3) }, (_, index) => dictionary.slice(index * 3, index * 3 + 3));
  const flowers = batches.filter((batch, index) => index * 3 + batch.length <= progress.reviewedThrough).length;
  const milestones = [
    { icon: Sprout, name: '初次相遇', copy: '认识第一个汉字', done: learned > 0 },
    { icon: Flower2, name: '第一朵花', copy: '完成第一站挑战', done: flowers > 0 },
    { icon: BookOpen, name: '汉字好朋友', copy: '认识 10 个汉字', done: learned >= 10 },
    { icon: Trophy, name: '小小园艺家', copy: '让 5 朵小花盛开', done: flowers >= 5 },
  ];
  return <section className="growth-garden" aria-labelledby="growth-title">
    <header className="page-heading"><span className="eyebrow"><Sprout size={17} />你的认真，在这里开花</span><h1 id="growth-title">小芽的成长花园</h1><p>每完成一站挑战，就为花园种下一朵小花。</p></header>
    <div className="growth-stats">{[{ icon: BookOpen, count: learned, unit: '个', label: '认识的汉字' }, { icon: Star, count: progress.stars, unit: '颗', label: '闪亮星星' }, { icon: Flower2, count: flowers, unit: '朵', label: '收集的小花' }].map(({ icon: Icon, count, unit, label }) => <div key={label}><Icon size={24} /><b>{count}<small>{unit}</small></b><span>{label}</span></div>)}</div>
    <div className="growth-note"><img src="./assets/reading-bunny.png" alt="和你一起种花的小芽" /><div><h2>{flowers ? '你看，小花都在为你鼓掌！' : '第一朵小花，就在下一站'}</h2><p>{flowers ? '点一朵开好的花，再见见这一站的汉字朋友。' : '认识 3 个字，完成挑战后记得打开宝箱。'}</p></div><button className="secondary-button" onClick={onHome}><Map size={19} /><span>去探险</span></button></div>
    <div className="growth-section-heading"><h2>我的小花田</h2><span>{flowers} / {batches.length} 朵已盛开</span></div>
    <div className="growth-plots">{batches.map((batch, index) => {
      const bloomed = index * 3 + batch.length <= progress.reviewedThrough;
      return <button key={index} className={`growth-plot ${bloomed ? 'bloomed' : ''}`} disabled={!bloomed} onClick={() => onReview(batch)} aria-label={bloomed ? `重温第${index + 1}站，${batch.map(entry => entry.char).join('、')}` : `第${index + 1}站小花尚未开放`}><span className="growth-plot-flower">{bloomed ? <Flower2 size={43} /> : <Sprout size={30} />}</span><b>第 {index + 1} 站</b><span>{batch.map(entry => entry.char).join(' · ')}</span><small>{bloomed ? '点我重温' : '等待开花'}</small></button>;
    })}</div>
    <div className="growth-section-heading"><h2>成长纪念章</h2><span>每一小步，都被记住</span></div>
    <div className="growth-badges">{milestones.map(({ icon: Icon, name, copy, done }) => <div className={done ? 'earned' : ''} key={name}><span><Icon size={26} /></span><b>{name}</b><p>{copy}</p><small>{done ? '已点亮' : '慢慢来，不着急'}</small></div>)}</div>
  </section>;
}
