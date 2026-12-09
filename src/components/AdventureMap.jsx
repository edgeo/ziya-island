import {
  ArrowRight, Check, Cloud, Flower2, Gift, Leaf, LockKeyhole,
  Sparkles, Sprout, Star, Sun,
} from 'lucide-react';
import './adventure-map.css';

const UNIT_TITLES = {
  nature: ['日月山川', '水火与森林', '天空小旅行', '风雨的故事'],
  life: ['生活寻宝记', '家里的小秘密', '我的奇妙一天'],
  people: ['你好，小伙伴', '身体的魔法', '我们在一起'],
  numbers: ['数字躲猫猫', '数一数小星星'],
  animals: ['森林里的朋友', '动物来做客'],
  actions: ['一起动起来', '小小行动家'],
  custom: ['认识新朋友', '奇妙汉字花园'],
};

export default function AdventureMap({ dictionary, progress, journey, onLearn, onReview, onContinue }) {
  const known = new Set(progress.known);
  const traced = new Set(progress.traced);
  const isLearned = entry => known.has(entry.char) && traced.has(entry.char);
  const batch = journey.complete ? dictionary.slice(-3) : journey.batch;
  const current = batch.find(entry => !isLearned(entry));
  const done = batch.filter(isLearned).length;
  const learned = dictionary.filter(isLearned).length;
  const chapter = journey.complete ? Math.max(1, Math.ceil(dictionary.length / 3)) : journey.chapter;
  const titles = UNIT_TITLES[batch[0]?.category] || UNIT_TITLES.custom;
  const title = titles[(chapter - 1) % titles.length];
  const canReview = batch.length > 0 && done === batch.length
    && (journey.readyForReview || journey.complete);
  const hasStarted = progress.known.length > 0 || progress.traced.length > 0;
  const actionLabel = canReview ? (journey.complete ? '再玩一次' : '开启小挑战')
    : hasStarted ? '继续探险' : '开始探险';
  const nextTitle = canReview ? (journey.complete ? '把快乐再玩一遍' : '宝箱就在前面啦')
    : current ? `和「${current.char}」交个朋友` : '新的冒险，等你来';
  const learnedPercent = dictionary.length ? learned / dictionary.length * 100 : 0;
  const flowers = Math.ceil(progress.reviewedThrough / 3);

  return (
    <div className="adventure-home">
      <header className="adventure-hero">
        <p className="adventure-eyebrow"><Sprout size={16} aria-hidden="true" />跟着小芽 · 每天进步一点点</p>
        <h1>汉字小岛，出发啦！</h1>
        <p className="adventure-description">认识新朋友，一起把小岛变成花园。</p>
        <Sun className="adventure-hero-sun" size={42} strokeWidth={1.6} aria-hidden="true" />
      </header>

      <div className="adventure-layout">
        <section className="adventure-continue-card" aria-labelledby="adventure-next-title">
          <div className="adventure-next-scene">
            <div className="adventure-next-copy">
              <span className="adventure-card-eyebrow"><span className="adventure-status-dot" />{canReview ? '挑战时间到' : '你的小小下一步'}</span>
              <h2 id="adventure-next-title">{nextTitle}</h2>
              <p>{canReview ? '找一找汉字，把小花带回家。' : '听故事，认一认，再写一写。'}</p>
            </div>
            <div className="adventure-buddy-picture">
              <span className="adventure-buddy-halo" />
              <img src="./assets/reading-bunny.png" alt="抱着故事书的小芽兔" width="172" height="158" />
              <span className="adventure-buddy-bubble">我陪你呀！</span>
            </div>
          </div>
          <button type="button" className="adventure-continue-button" data-testid="journey-continue"
            aria-label={actionLabel} disabled={!current && !canReview} onClick={onContinue}>
            <span className="adventure-button-picture" aria-hidden="true">
              {current && !canReview ? current.char : <Gift size={30} />}
            </span>
            <span className="adventure-button-copy">
              <strong>{actionLabel}</strong>
              <span>{current && !canReview ? current.words[0] : '找一找，开宝箱'}</span>
            </span>
            <ArrowRight size={22} aria-hidden="true" />
          </button>
          <span className="adventure-action-note"><Flower2 size={14} aria-hidden="true" />{canReview ? '完成挑战，收集一朵小花' : '每一小步，都在慢慢长大'}</span>
        </section>

        <section className="adventure-map-panel" aria-labelledby="adventure-unit-title">
          <header className="adventure-unit-banner">
            <div className="adventure-unit-heading">
              <span className="adventure-unit-icon"><Leaf size={23} aria-hidden="true" /></span>
              <div>
                <p className="adventure-unit-eyebrow">汉字森林 · 成长小径</p>
                <h2 id="adventure-unit-title">第 {chapter} 站 · {title}</h2>
              </div>
            </div>
            <div className="adventure-unit-bottom">
              <div className="adventure-batch" aria-label={`本次学习：${batch.map(entry => entry.char).join('、')}`}>
                {batch.map(entry => (
                  <span className={isLearned(entry) ? 'adventure-batch-char adventure-batch-char-done' : 'adventure-batch-char'} key={entry.char}>
                    {entry.char}
                  </span>
                ))}
              </div>
              <p className="adventure-unit-progress">已学会 <strong>{done}<span> / {batch.length || 3}</span></strong></p>
            </div>
          </header>

          <div className="map-trail">
            <svg className="map-path" viewBox="0 0 440 300" preserveAspectRatio="none" aria-hidden="true">
              <path className="map-path-base" d="M88 74 C130 74 146 124 198 124 S280 74 334 74 C407 74 402 252 334 252" />
              <path className="map-path-dashes" d="M88 74 C130 74 146 124 198 124 S280 74 334 74 C407 74 402 252 334 252" />
            </svg>
            <Cloud className="map-decoration map-cloud" size={38} strokeWidth={1.5} aria-hidden="true" />
            <Leaf className="map-decoration map-leaf-one" size={25} aria-hidden="true" />
            <Sprout className="map-decoration map-sprout" size={30} strokeWidth={1.7} aria-hidden="true" />
            <Flower2 className="map-decoration map-flower" size={23} aria-hidden="true" />

            <ol className="map-stops" aria-label="本次汉字探险路线">
              {batch.map((entry, index) => {
                const completed = isLearned(entry);
                const active = !completed && entry.char === current?.char;
                const steps = Number(known.has(entry.char)) + Number(traced.has(entry.char));
                const state = completed ? 'done' : active ? 'active' : 'locked';
                return (
                  <li className={`map-stop map-stop-${index} map-stop-${state}`} key={entry.char}>
                    {active && (
                      <span className="map-start-tooltip" id="map-active-hint">
                        <Sparkles size={13} aria-hidden="true" />{hasStarted ? '下一步，点这里' : '点一点，出发啦！'}
                      </span>
                    )}
                    {completed && <span className="map-complete-label"><Check size={12} aria-hidden="true" />学会啦</span>}
                    <div className="map-node-wrap">
                      {active && (
                        <svg className="map-progress-ring" viewBox="0 0 112 112" role="progressbar"
                          aria-label={`${entry.char}的学习进度`} aria-valuemin={0} aria-valuemax={2} aria-valuenow={steps}
                          aria-valuetext={`${steps} / 2 步：认识和描写`}>
                          <circle className="map-ring-track" cx="56" cy="56" r="51" />
                          <circle className="map-ring-fill" cx="56" cy="56" r="51" pathLength="100" strokeDasharray={`${steps * 50} 100`} />
                        </svg>
                      )}
                      <button type="button" className={`map-node map-node-${state}`} disabled={!completed && !active}
                        aria-label={`${completed ? '重温' : active ? '学习' : '尚未解锁'}${entry.char}`}
                        aria-describedby={active ? 'map-active-hint' : undefined}
                        aria-current={active ? 'step' : undefined} onClick={() => onLearn(entry)}>
                        <span className="map-node-char">{entry.char}</span>
                        <span className="map-node-badge" aria-hidden="true">
                          {completed ? <Check size={14} strokeWidth={3} /> : active ? <Star size={13} fill="currentColor" /> : <LockKeyhole size={13} />}
                        </span>
                      </button>
                    </div>
                    <div className="map-stop-caption">
                      <span className="map-stop-pinyin" lang="zh-Latn">{entry.pinyin}</span>
                      <span className="map-stop-word">{entry.words[0]}</span>
                    </div>
                  </li>
                );
              })}
              <li className={`map-stop map-stop-gift ${canReview ? 'map-stop-gift-ready' : ''}`}>
                <button type="button" className={`map-node map-node-gift ${canReview ? 'map-node-gift-ready' : 'map-node-locked'}`}
                  aria-label="找字挑战，开宝箱" disabled={!canReview} onClick={onReview}>
                  <Gift size={36} strokeWidth={1.9} aria-hidden="true" />
                  {!canReview && <span className="map-node-badge" aria-hidden="true"><LockKeyhole size={13} /></span>}
                </button>
                <div className="map-gift-caption">
                  <strong>找字挑战，开宝箱</strong>
                  <span>{canReview ? '准备好啦，点宝箱！' : `学会这 ${batch.length || 3} 个字，就能开启`}</span>
                  <span className="map-gift-reward"><Flower2 size={13} aria-hidden="true" />挑战完成，收集小花</span>
                </div>
              </li>
            </ol>
          </div>
          <div className="adventure-map-footer">
            <span><Leaf size={14} aria-hidden="true" />不着急，每一小步都很了不起。</span>
            {(current || canReview) && (
              <button type="button" className="adventure-map-quick-action"
                aria-label={current ? `现在学习${current.char}` : '开始找字挑战'}
                onClick={() => current ? onLearn(current) : onReview()}>
                {current ? `学习「${current.char}」` : '打开宝箱'}<ArrowRight size={15} aria-hidden="true" />
              </button>
            )}
          </div>
        </section>

        <aside className="adventure-growth" aria-label="我的探险伙伴与成长">
          <section className="adventure-growth-card" aria-labelledby="adventure-growth-title">
            <div className="adventure-growth-heading">
              <h2 id="adventure-growth-title"><Sprout size={19} aria-hidden="true" />我的汉字花园</h2>
              <strong className="adventure-total-progress">{learned}<span> / {dictionary.length} 字</span></strong>
            </div>
            <div className="adventure-progress-track" role="progressbar" aria-label="汉字学习总进度"
              aria-valuemin={0} aria-valuemax={dictionary.length || 1} aria-valuenow={learned}>
              <span style={{ width: `${learnedPercent}%` }} />
            </div>
            <div className="adventure-collections">
              <span><Flower2 size={22} aria-hidden="true" /><span>收集小花<strong>{flowers}<small> 朵</small></strong></span></span>
              <span><Star size={21} aria-hidden="true" /><span>闪亮星星<strong>{progress.stars}<small> 颗</small></strong></span></span>
            </div>
          </section>
        </aside>
      </div>
    </div>
  );
}
