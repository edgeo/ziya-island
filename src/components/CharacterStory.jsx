import { useEffect, useRef, useState } from 'react';
import { ArrowRight, Pause, Play, RotateCcw } from 'lucide-react';
import { getCharacterStory, STORY_DURATION_MS, STORY_LABELS } from '../lib/stories.js';
import { StoryScene } from './StoryScene.jsx';
import './character-story.css';

function Seeds({ count, numbered }) {
  return <svg viewBox="0 0 240 200" aria-hidden="true">
    {Array.from({ length: count }, (_, index) => {
      const columns = Math.min(count, 5);
      const x = 120 + (index % columns - (columns - 1) / 2) * 40;
      const y = count > 5 ? 62 + Math.floor(index / 5) * 70 : 92;
      return <g className="story-seed" key={index} style={{ '--seed-index': index }}>
        <ellipse cx={x} cy={y} rx="13" ry="17" fill={index % 2 ? '#e3ad55' : '#7b9e62'} />
        <path d={`M ${x - 5} ${y + 7} L ${x + 5} ${y - 7}`} stroke="#fff8e6" strokeWidth="2" strokeLinecap="round" />
        {numbered && <text x={x} y={y + 33} textAnchor="middle" className="story-seed-number">{index + 1}</text>}
      </g>;
    })}
  </svg>;
}

function Parts({ story }) {
  return <svg viewBox="0 0 240 200" aria-hidden="true">
    {story.parts.map((part, index) => {
      const offset = index - (story.parts.length - 1) / 2;
      const vertical = story.layout === 'vertical';
      return <text key={index} x="120" y="107" textAnchor="middle" dominantBaseline="middle"
        className="story-part" fill={index % 2 ? '#b57b35' : '#397452'} style={{
          '--part-x0': `${vertical ? 0 : offset * 120}px`, '--part-y0': `${vertical ? offset * 100 : 0}px`,
          '--part-x1': `${vertical ? 0 : offset * 70}px`, '--part-y1': `${vertical ? offset * 62 : 0}px`,
        }}>{part}</text>;
    })}
  </svg>;
}

export default function CharacterStory({ entry, active = true, onNarrate }) {
  const story = getCharacterStory(entry);
  const [reducedMotion, setReducedMotion] = useState(() => window.matchMedia('(prefers-reduced-motion: reduce)').matches);
  const [visible, setVisible] = useState(() => document.visibilityState !== 'hidden');
  const [frame, setFrame] = useState(0);
  const [playing, setPlaying] = useState(!reducedMotion);
  const [finished, setFinished] = useState(false);
  const [replay, setReplay] = useState(0);
  const runRef = useRef(0);
  const playback = useRef({});
  const isPlaying = playing && active && visible && !reducedMotion;
  playback.current = { active, isPlaying };

  useEffect(() => {
    const motion = window.matchMedia('(prefers-reduced-motion: reduce)');
    const onMotion = () => { setReducedMotion(motion.matches); if (motion.matches) setPlaying(false); };
    const onVisibility = () => setVisible(document.visibilityState !== 'hidden');
    motion.addEventListener('change', onMotion);
    document.addEventListener('visibilitychange', onVisibility);
    return () => {
      motion.removeEventListener('change', onMotion);
      document.removeEventListener('visibilitychange', onVisibility);
    };
  }, []);

  useEffect(() => {
    const speech = window.speechSynthesis;
    if (!active || !visible || !playing && !finished && !reducedMotion) speech?.pause();
    else speech?.resume();
  }, [active, visible, playing, finished, reducedMotion]);

  useEffect(() => {
    if (!isPlaying) return;
    const run = runRef.current;
    const timer = setTimeout(() => {
      if (run !== runRef.current || !playback.current.isPlaying) return;
      if (frame < 2) setFrame(previous => previous + 1);
      else { setFinished(true); setPlaying(false); }
    }, (story.durationMs ?? STORY_DURATION_MS) / 3);
    return () => clearTimeout(timer);
  }, [isPlaying, frame, replay, story.durationMs]);

  function restart() {
    runRef.current += 1;
    setFrame(0);
    setFinished(false);
    setPlaying(!reducedMotion);
    setReplay(previous => previous + 1);
    onNarrate?.(story.frames.join(''));
  }

  function toggle() {
    if (reducedMotion) {
      setFrame(previous => (previous + 1) % 3);
    } else if (finished) {
      restart();
    } else setPlaying(previous => !previous);
  }

  return <section className="character-story" aria-label={`${entry.char}的汉字小故事`}
    data-char={entry.char} data-kind={story.kind} data-scene={story.scene} data-frame={frame}
    data-playing={isPlaying} data-active={active} data-reduced-motion={reducedMotion}>
    <div className="story-heading"><span className="story-kind">{STORY_LABELS[story.kind]}</span>
      <div className="story-progress" aria-label={`第${frame + 1}幅，共3幅`}>{story.frames.map((_, index) =>
        <span key={index} className={index === frame ? 'current' : index < frame ? 'done' : ''} />)}</div>
      <button className="story-toggle" disabled={!active} onClick={toggle}
        aria-label={reducedMotion ? '查看下一幅故事' : isPlaying ? '暂停故事' : '继续故事'}>
        {reducedMotion ? <><ArrowRight size={18} /><span>下一幅</span></> : isPlaying ? <Pause size={20} /> : <Play size={20} />}
      </button>
    </div>

    <div className="story-stage" key={replay} aria-hidden="true">
      {story.kind === 'count' ? <div className={`story-layer story-count ${frame < 2 ? 'is-visible' : ''}`}>
        <Seeds count={story.count} numbered={frame === 1} />
      </div> : <div className={`story-layer story-source ${frame === 0 || story.kind === 'meaning' && frame === 1 ? 'is-visible' : ''}`}>
        <StoryScene scene={story.scene} />
      </div>}
      {story.sketch && <div className={`story-layer story-sketch ${frame === 1 ? 'is-visible' : ''}`}><svg viewBox="0 0 240 200">
        {story.sketch.map((path, index) => <path className="stroke" key={index} d={path} pathLength="1" style={{ '--stroke-index': index }} />)}
      </svg></div>}
      {story.kind === 'components' && <div className={`story-layer story-parts ${frame === 1 ? 'is-visible' : ''}`}><Parts story={story} /></div>}
      {story.kind === 'meaning' && <div className={`story-layer story-association ${frame === 1 ? 'is-visible' : ''}`}><svg viewBox="0 0 240 200">
        <rect x="20" y="148" width="200" height="42" rx="14" fill="#fff8e9" stroke="#e6dfc8" />
        <text x="120" y="176" textAnchor="middle" className="story-word">{Array.from(entry.words[0]).map((letter, index) =>
          <tspan key={index} fill={letter === entry.char ? '#b67d35' : '#286347'}>{letter}</tspan>)}</text>
      </svg></div>}
      <div className={`story-layer story-glyph ${frame === 2 ? 'is-visible' : ''}`}><svg viewBox="0 0 240 200">
        <text x="120" y="150" textAnchor="middle">{entry.char}</text>
      </svg></div>
    </div>

    <div className="story-caption-row"><p className="story-caption" role="status" aria-live="polite">{story.frames[frame]}</p>
      <button className="story-replay" onClick={restart} disabled={!active} aria-label={`重播${entry.char}的小故事`}><RotateCcw size={20} /><span>再看</span></button>
    </div>
  </section>;
}
