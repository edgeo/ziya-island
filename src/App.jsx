import { useEffect, useRef, useState } from 'react';
import {
  ArrowLeft, ArrowRight, BookOpen, Check, CheckCircle2, CircleHelp, Flame, Flower2,
  Gift, Leaf, Map, PencilLine, Play, RotateCcw, Search, Settings2, Sparkles, Sprout,
  Star, Target, Trophy, Volume2, VolumeX, X,
} from 'lucide-react';
import { BUILTIN_CHARACTERS, approveCandidates } from './lib/dictionary.js';
import { createRound, shuffle } from './lib/game.js';
import { getJourney } from './lib/journey.js';
import { getCharacterStory } from './lib/stories.js';
import { loadLocalState, saveLocalState } from './lib/storage.js';
import { getDailyPractice, recordDailyPractice } from './lib/practice.js';
import ParentPanel from './components/ParentPanel.jsx';
import StrokePractice from './components/StrokePractice.jsx';
import CharacterStory from './components/CharacterStory.jsx';
import AdventureMap from './components/AdventureMap.jsx';
import ChoiceChallenge from './components/ChoiceChallenge.jsx';
import { CharacterCollection, GrowthGarden } from './components/Collections.jsx';

const BUNNY = './assets/reading-bunny.png';
const LESSON_STEPS = [
  { id: 'read', label: '看故事', icon: BookOpen },
  { id: 'recognize', label: '听音找字', icon: Search },
  { id: 'word', label: '送进词语', icon: Sparkles },
  { id: 'write', label: '写一写', icon: PencilLine },
];

const NAV_ITEMS = [
  { id: 'home', label: '去探险', icon: Map },
  { id: 'practice', label: '练一练', icon: Target },
  { id: 'library', label: '字卡册', icon: BookOpen },
  { id: 'garden', label: '小花园', icon: Flower2 },
];

function DailyGoal({ daily }) {
  const complete = daily.count >= daily.goal;
  return <div className={`daily-goal ${complete ? 'is-complete' : ''}`} aria-label={`今日已练习${daily.count}个字，目标${daily.goal}个`}>
    <span className="daily-goal-icon">{complete ? <CheckCircle2 size={23} /> : <Flower2 size={24} />}</span>
    <div><b>{complete ? '今天的小目标，完成啦！' : '今天，和 3 个汉字做朋友'}</b><p>{complete ? '小芽为你骄傲，随时可以休息。' : '新朋友、老朋友，都值得认真练一练。'}</p></div>
    <span className="daily-goal-dots" aria-hidden="true">{Array.from({ length: daily.goal }, (_, index) => <span className={index < daily.count ? 'done' : ''} key={index}>{index < daily.count ? <Check size={14} /> : <Sprout size={15} />}</span>)}</span>
    <strong>{Math.min(daily.count, daily.goal)}<small> / {daily.goal}</small></strong>
  </div>;
}

function Word({ text, char }) {
  return <>{Array.from(text).map((letter, index) => letter === char
    ? <strong key={index}>{letter}</strong> : <span key={index}>{letter}</span>)}</>;
}

function Burst() {
  return <span className="burst" aria-hidden="true">{Array.from({ length: 8 }, (_, index) =>
    <span key={index}><Star size={22} fill="currentColor" /></span>)}</span>;
}

function App() {
  const [initial] = useState(() => loadLocalState());
  const [progress, setProgress] = useState(initial.progress);
  const [customEntries, setCustomEntries] = useState(initial.customEntries);
  const [pending, setPending] = useState(initial.pending);
  const [settings, setSettings] = useState(initial.settings);
  const [saveWarning, setSaveWarning] = useState(initial.warning);
  const [view, setView] = useState('home');
  const [lessonStep, setLessonStep] = useState('read');
  const [parentOpen, setParentOpen] = useState(false);
  const [exitOpen, setExitOpen] = useState(false);
  const [currentChar, setCurrentChar] = useState(initial.progress.lastChar || BUILTIN_CHARACTERS[0].char);
  const [newFriend, setNewFriend] = useState(false);
  const [toast, setToast] = useState('');
  const toastTimer = useRef();
  const audioRef = useRef(null);
  const exitDialog = useRef(null);
  const mainRef = useRef(null);
  const [lessonQuestion, setLessonQuestion] = useState(null);
  const [wordQuestion, setWordQuestion] = useState(null);
  const [round, setRound] = useState(null);
  const [reviewType, setReviewType] = useState('station');
  const [reviewEnd, setReviewEnd] = useState(0);
  const [questionIndex, setQuestionIndex] = useState(0);
  const [selected, setSelected] = useState(null);
  const [answerStatus, setAnswerStatus] = useState('idle');
  const [wrongChoices, setWrongChoices] = useState([]);
  const [showHint, setShowHint] = useState(false);
  const [combo, setCombo] = useState(0);
  const [missedChars, setMissedChars] = useState([]);
  const [treasureOpen, setTreasureOpen] = useState(false);
  const [newFlower, setNewFlower] = useState(false);
  const [strokeState, setStrokeState] = useState(null);
  const rewarded = useRef(false);
  const treasureClaimed = useRef(false);

  const dictionary = [...BUILTIN_CHARACTERS, ...customEntries];
  const known = new Set(progress.known);
  const traced = new Set(progress.traced);
  const learned = dictionary.filter(entry => known.has(entry.char) && traced.has(entry.char));
  const learnedCount = learned.length;
  const dailyPractice = getDailyPractice(progress);
  const journey = getJourney(dictionary, progress);
  const current = dictionary.find(entry => entry.char === currentChar) || dictionary[0];
  const question = view === 'review' ? round?.[questionIndex] : lessonStep === 'word' ? wordQuestion : lessonQuestion;
  const solved = answerStatus === 'correct';
  const exploring = NAV_ITEMS.some(item => item.id === view);
  const paused = parentOpen || exitOpen;
  const writingComplete = strokeState?.char === current.char && strokeState.phase === 'complete';

  useEffect(() => {
    const warning = saveLocalState({ progress, customEntries, pending, settings });
    setSaveWarning(warning || initial.warning || null);
  }, [progress, customEntries, pending, settings, initial.warning]);

  useEffect(() => {
    window.scrollTo({ top: 0, behavior: 'instant' });
    mainRef.current?.focus({ preventScroll: true });
  }, [view, lessonStep, currentChar, questionIndex]);

  useEffect(() => {
    const dialog = exitDialog.current;
    if (exitOpen && dialog && !dialog.open) dialog.showModal();
    else if (!exitOpen && dialog?.open) dialog.close();
  }, [exitOpen]);

  useEffect(() => () => {
    clearTimeout(toastTimer.current);
    window.speechSynthesis?.cancel();
    audioRef.current?.close();
  }, []);

  useEffect(() => {
    window.__OHMYGAME_PLAYTEST__ = {
      snapshot: () => ({
        view, lessonStep, currentChar: current.char, learnedCount, dictionaryCount: dictionary.length,
        stars: progress.stars, known: progress.known, traced: progress.traced,
        reviewedThrough: progress.reviewedThrough, chapter: journey.chapter,
        batch: journey.batch.map(entry => entry.char), nextChar: journey.next?.char || null,
        readyForReview: journey.readyForReview, journeyComplete: journey.complete,
        pendingCount: pending.length, questionIndex, answer: question?.answer.char || null,
        options: question?.options.map(entry => entry.char) || [], kind: question?.kind || null,
        selected, answerStatus, solved, wrongChoices, showHint, combo,
        treasureOpen, parentOpen, exitOpen, strokePractice: strokeState,
        reviewType, missedChars, dailyPractice,
      }),
    };
    return () => { delete window.__OHMYGAME_PLAYTEST__; };
  }, [view, lessonStep, current.char, learnedCount, dictionary.length, progress, journey.chapter,
    journey.start, journey.readyForReview, journey.complete, journey.next?.char, pending.length,
    questionIndex, question, selected, answerStatus, solved, wrongChoices, showHint, combo,
    treasureOpen, parentOpen, exitOpen, strokeState, reviewType, missedChars, dailyPractice]);

  function notify(message) {
    clearTimeout(toastTimer.current);
    setToast(message);
    toastTimer.current = setTimeout(() => setToast(''), 4200);
  }

  function chime() {
    if (!progress.sound) return;
    const AudioContext = window.AudioContext || window.webkitAudioContext;
    if (!AudioContext) return;
    const context = audioRef.current || (audioRef.current = new AudioContext());
    context.resume().catch(() => {});
    [660, 880, 1046].forEach((frequency, index) => {
      const oscillator = context.createOscillator();
      const gain = context.createGain();
      const start = context.currentTime + index * 0.1;
      oscillator.type = 'sine';
      oscillator.frequency.value = frequency;
      gain.gain.setValueAtTime(0, start);
      gain.gain.linearRampToValueAtTime(0.065, start + 0.015);
      gain.gain.exponentialRampToValueAtTime(0.001, start + 0.22);
      oscillator.connect(gain).connect(context.destination);
      oscillator.start(start);
      oscillator.stop(start + 0.24);
    });
  }

  function speak(text, automatic = false) {
    if (!progress.sound) {
      if (!automatic) notify('点亮右上角的小喇叭，就能听声音啦。');
      return;
    }
    const speech = window.speechSynthesis;
    const voice = speech?.getVoices().find(item => /^zh[-_]/i.test(item.lang));
    if (!voice || !window.SpeechSynthesisUtterance) {
      if (!automatic) notify('这台设备还没有中文语音，可以请家长一起读。');
      return;
    }
    speech.cancel();
    speech.resume();
    const utterance = new SpeechSynthesisUtterance(text);
    utterance.lang = 'zh-CN';
    utterance.voice = voice;
    utterance.rate = 0.78;
    utterance.onerror = event => {
      if (!automatic && !['canceled', 'interrupted'].includes(event.error)) notify('再点一次小喇叭，听一听。');
    };
    speech.speak(utterance);
  }

  function navigate(nextView) {
    window.speechSynthesis?.cancel();
    setExitOpen(false);
    setView(nextView);
    setRound(null);
    setStrokeState(null);
  }

  function goHome() { navigate('home'); }

  function requestExit() {
    if (['learn', 'review'].includes(view) || view === 'treasure' && !treasureOpen) {
      window.speechSynthesis?.cancel();
      setExitOpen(true);
    } else goHome();
  }

  function resetQuestion() {
    setSelected(null);
    setAnswerStatus('idle');
    setWrongChoices([]);
    setShowHint(false);
    rewarded.current = false;
  }

  function beginLesson(entry) {
    if (!entry || !known.has(entry.char) && entry.char !== journey.next?.char) return;
    setCurrentChar(entry.char);
    setLessonStep('read');
    setLessonQuestion(createRound(dictionary, { targets: [entry], mode: 'pinyin', optionCount: 3 })[0]);
    setWordQuestion(createRound(dictionary, { targets: [entry], mode: 'word', optionCount: 3 })[0]);
    resetQuestion();
    setStrokeState(null);
    setView('learn');
    setProgress(previous => ({ ...previous, lastChar: entry.char }));
    const story = getCharacterStory(entry);
    speak(`${story.frames.join('')}。${entry.words.join('，')}。`, true);
  }

  function advanceLesson(nextStep) {
    if (paused || nextStep !== 'recognize' && !solved) return;
    window.speechSynthesis?.cancel();
    resetQuestion();
    setLessonStep(nextStep);
    if (nextStep === 'recognize') speak(`找一找，${current.char}。`, true);
    if (nextStep === 'word') speak(`把${current.char}送进词语，${wordQuestion.word}。`, true);
    if (nextStep === 'write') speak('看一看，再跟着小圆点写一写。', true);
  }

  function completeTracing(char) {
    setProgress(previous => previous.traced.includes(char)
      ? previous : { ...previous, traced: [...previous.traced, char] });
    chime();
  }

  function finishCharacter() {
    if (!writingComplete || paused) return;
    setNewFriend(!known.has(current.char));
    setProgress(previous => recordDailyPractice(previous.known.includes(current.char) ? previous : {
      ...previous, known: [...previous.known, current.char], stars: previous.stars + 1,
    }, current.char));
    setView('reward');
    chime();
    speak('学会啦，你真棒！', true);
  }

  function startReview(batch = journey.complete ? dictionary.slice(-3) : journey.batch, practice = false, mode = 'mixed') {
    if (!batch.length || !batch.every(entry => known.has(entry.char) && traced.has(entry.char))) return;
    const questions = createRound(learned, { targets: batch, optionCount: 3, mode });
    const end = dictionary.findIndex(entry => entry.char === batch.at(-1).char) + 1;
    setRound(questions);
    setReviewType(practice ? 'practice' : 'station');
    setReviewEnd(end);
    setNewFlower(!practice && end > progress.reviewedThrough);
    setQuestionIndex(0);
    resetQuestion();
    setCombo(0);
    setMissedChars([]);
    setTreasureOpen(false);
    treasureClaimed.current = false;
    setView('review');
    speak(`找一找，${questions[0].kind === 'word' ? questions[0].word : questions[0].answer.char}。`, true);
  }

  function continueJourney() {
    if (journey.readyForReview || journey.complete) startReview();
    else beginLesson(journey.next);
  }

  function selectAnswer(entry) {
    if (rewarded.current || wrongChoices.includes(entry.char) || paused) return;
    setSelected(entry.char);
    setAnswerStatus('idle');
  }

  function checkAnswer() {
    if (!selected || rewarded.current || wrongChoices.includes(selected) || paused) return;
    if (selected !== question.answer.char) {
      setWrongChoices(previous => [...previous, selected]);
      setAnswerStatus('wrong');
      setCombo(0);
      if (view === 'review') setMissedChars(previous => previous.includes(question.answer.char) ? previous : [...previous, question.answer.char]);
      speak('没关系，再找找看。', true);
      return;
    }
    rewarded.current = true;
    setAnswerStatus('correct');
    if (view === 'review') {
      setProgress(previous => recordDailyPractice({ ...previous, stars: previous.stars + 1 }, question.answer.char));
      setCombo(previous => wrongChoices.length ? 0 : previous + 1);
    }
    chime();
    speak(question.kind === 'word' ? `找对啦，${question.word}。` : '找对啦！', true);
  }

  function nextQuestion() {
    if (!solved || paused) return;
    if (questionIndex === round.length - 1) {
      setTreasureOpen(reviewType === 'practice');
      setView('treasure');
    }
    else {
      const next = round[questionIndex + 1];
      setQuestionIndex(previous => previous + 1);
      speak(`找一找，${next.kind === 'word' ? next.word : next.answer.char}。`, true);
    }
    resetQuestion();
  }

  function claimTreasure() {
    if (treasureClaimed.current || reviewType !== 'station') return;
    treasureClaimed.current = true;
    setTreasureOpen(true);
    setProgress(previous => ({ ...previous, reviewedThrough: Math.max(previous.reviewedThrough, reviewEnd) }));
    chime();
    speak(newFlower ? '送你一朵小花！' : '挑战完成，你真棒！', true);
  }

  function toggleHint() {
    if (paused) return;
    setShowHint(!showHint);
    if (!showHint) speak(`${question.answer.meaning}。${question.answer.words.join('，')}`, true);
  }

  function approve(ids) {
    const result = approveCandidates(pending, ids, dictionary);
    setCustomEntries(previous => [...previous, ...result.added]);
    setPending(result.candidates);
    if (result.added.length) notify(`已加入 ${result.added.length} 个汉字，会接在闯关路线后面。`);
    return result.added.length;
  }

  const lessonIndex = LESSON_STEPS.findIndex(step => step.id === lessonStep);
  const sessionTotal = view === 'learn' ? LESSON_STEPS.length : round?.length || 1;
  const sessionDone = view === 'learn' ? lessonIndex : view === 'review' ? questionIndex + Number(solved) : sessionTotal;
  const challengeProps = {
    question, selected, status: answerStatus, wrongChoices, showHint, active: !paused,
    onSelect: selectAnswer, onCheck: checkAnswer, onHint: toggleHint, onSpeak: speak,
  };

  return <div className={`app-shell journey-app ${exploring ? 'is-exploring' : 'is-playing'}`}>
    <header className="child-topbar">
      {exploring
        ? <button className="brand" onClick={goHome} aria-label="字芽岛首页"><span className="brand-mark"><Sprout size={28} /></span><span className="brand-copy"><b>字芽岛</b><small>让每个汉字，发芽开花</small></span></button>
        : <button className="home-button" onClick={requestExit} aria-label="返回首页"><X size={22} /><span>休息一下</span></button>}
      {!exploring && <div className="session-progress"><div className="session-track" role="progressbar" aria-label={view === 'learn' ? '本字学习进度' : '本次挑战进度'} aria-valuemin={0} aria-valuemax={sessionTotal} aria-valuenow={sessionDone}><span style={{ width: `${sessionDone / sessionTotal * 100}%` }} /></div><small>{view === 'learn' ? `第 ${lessonIndex + 1} 步 / 4` : view === 'review' ? `${questionIndex + 1} / ${round.length}` : '你又进步啦'}</small></div>}
      <div className="topbar-actions">
        {exploring && <span className="streak-pill" aria-label={`连续学习${dailyPractice.streak}天`}><Flame size={20} /><b>{dailyPractice.streak}</b><span>天</span></span>}
        <span className="stars-pill" aria-label={`${progress.stars}颗星星`}><Star size={21} fill="currentColor" /><b data-testid="star-count">{progress.stars}</b></span>
        <button className="icon-button sound-button" aria-label={progress.sound ? '关闭声音' : '开启声音'} aria-pressed={progress.sound}
          onClick={() => { window.speechSynthesis?.cancel(); setProgress(previous => ({ ...previous, sound: !previous.sound })); }}>
          {progress.sound ? <Volume2 size={22} /> : <VolumeX size={22} />}
        </button>
        <button className="parent-entry" onClick={() => { window.speechSynthesis?.cancel(); setParentOpen(true); }} aria-label="家长入口"><Settings2 size={18} /><span>家长</span></button>
      </div>
    </header>

    <div className={exploring ? 'explore-layout' : 'play-layout'}>
      {exploring && <nav className="island-nav" aria-label="小岛导航">
        <span className="nav-caption">我的小岛</span>
        {NAV_ITEMS.map(({ id, label, icon: Icon }) =>
          <button key={id} className={view === id ? 'active' : ''} aria-current={view === id ? 'page' : undefined}
            onClick={() => navigate(id)}><Icon size={23} /><span>{label}</span>{view === id && <span className="nav-active-dot" />}</button>)}
        <div className="nav-footnote"><img src={BUNNY} alt="" /><p>一小步，一朵花。<br />小芽陪你慢慢长大。</p></div>
      </nav>}

      <main className="child-main lesson-stage" id="game-main" ref={mainRef} tabIndex={-1}>
        {saveWarning && <div className="save-warning" role="status"><CircleHelp size={20} />{saveWarning}</div>}

        {view === 'home' && <><DailyGoal daily={dailyPractice} /><AdventureMap dictionary={dictionary} progress={progress} journey={journey} onLearn={beginLesson} onReview={() => startReview()} onContinue={continueJourney} /></>}

        {view === 'learn' && <section className={`lesson-screen${lessonStep === 'write' ? ' has-writing-actions' : ''}`} aria-label={`学习${current.char}`}>
          <ol className="lesson-steps" aria-label="看故事、听音找字、送进词语、写一写">{LESSON_STEPS.map(({ id, label, icon: Icon }, index) =>
            <li key={id} className={index < lessonIndex ? 'done' : index === lessonIndex ? 'active' : ''} aria-current={index === lessonIndex ? 'step' : undefined}><span>{index < lessonIndex ? <Check size={16} /> : <Icon size={18} />}</span><b>{label}</b></li>)}</ol>
          {lessonStep === 'read' && <>
            <div className="lesson-heading"><span className="eyebrow"><BookOpen size={16} />第一步 · 发现汉字</span><h1>你好呀，“{current.char}”！</h1><p>先听一个小故事，看看它藏着什么秘密。</p></div>
            <article className="read-card story-read-card">
              <div className="reading-story-column"><div className="story-reading-top"><span className="story-eyebrow">每个汉字，都有一个小故事</span><button className="pronounce-button" onClick={() => speak(`${getCharacterStory(current).frames.join('')}。${current.words.join('，')}。${current.meaning}`)} aria-label={`听${current.char}的读音`}><Volume2 size={22} /><span>听一听</span></button></div><CharacterStory key={current.char} entry={current} active={!paused} onNarrate={speak} /></div>
              <div className="reading-detail story-reading-detail"><span className="reading-kicker">你好呀，汉字朋友</span><span className="pinyin">{current.pinyin}</span><span className="story-letter" aria-label={`汉字${current.char}`}>{current.char}</span><p className="meaning">{current.meaning}</p><div className="word-chips">{current.words.map(word => <button key={word} onClick={() => speak(word)} aria-label={`听词语${word}`}><Word text={word} char={current.char} /><Volume2 size={16} /></button>)}</div></div>
            </article>
            <div className="lesson-actions"><span className="action-tip"><Leaf size={18} />下一步，找找它在哪里</span><button className="primary-button jumbo-button" onClick={() => advanceLesson('recognize')}>认识啦，去找字<ArrowRight size={22} /></button></div>
          </>}
          {lessonStep === 'recognize' && <ChoiceChallenge {...challengeProps} title="听一听，哪个是刚认识的字？" subtitle="点小喇叭听读音，再帮小芽找出来。" continueLabel="送进词语" rewardLabel="认字成功" onContinue={() => advanceLesson('word')} />}
          {lessonStep === 'word' && <ChoiceChallenge {...challengeProps} title="把汉字送回词语里" subtitle="词语里空了一格，谁能来帮忙？" continueLabel="去写一写" rewardLabel="词语连上啦" onContinue={() => advanceLesson('write')} />}
          {['recognize', 'word'].includes(lessonStep) && <button className="lesson-back text-button" onClick={() => { resetQuestion(); setLessonStep('read'); window.speechSynthesis?.cancel(); }}><ArrowLeft size={16} />再看一遍故事</button>}
          {lessonStep === 'write' && <>
            <div className="lesson-heading"><span className="eyebrow"><PencilLine size={16} />最后一步 · 亲手写下来</span><h1>用小手，记住“{current.char}”</h1><p>从橙色圆点出发，一笔一笔慢慢来。</p></div>
            <div className="writing-lesson"><StrokePractice char={current.char} alreadyTraced={traced.has(current.char)} onComplete={completeTracing} onStateChange={setStrokeState} active={!paused} /></div>
            <div className="lesson-actions writing-actions"><span className="action-tip">{writingComplete ? <><CheckCircle2 size={19} />每一笔，都是进步！</> : <><PencilLine size={18} />亲手写完，就能收集字卡</>}</span><button className="primary-button jumbo-button know-button" disabled={!writingComplete} onClick={finishCharacter}>{writingComplete ? <Check size={23} /> : <PencilLine size={22} />}{writingComplete ? '我写好啦' : '跟着圆点写一写'}{writingComplete && <ArrowRight size={22} />}</button></div>
          </>}
        </section>}

        {view === 'reward' && <section className="character-reward" aria-labelledby="reward-title">
          <Burst /><span className="celebration-kicker"><Sparkles size={18} />又前进了一小步</span>
          <div className="reward-hero"><img className="reward-bunny" src={BUNNY} alt="小芽兔为你加油" /><div className="reward-bloom"><span>{current.pinyin}</span><b className="reward-character">{current.char}</b><CheckCircle2 size={31} /></div></div>
          <h1 id="reward-title">“{current.char}”学会啦！</h1><p className="reward-description">{newFriend ? '你的汉字图鉴，又多了一位好朋友。' : '再练一次，记得更牢啦。'}</p>
          <div className="reward-checklist">{LESSON_STEPS.map(({ label, id }) => <span key={id}><CheckCircle2 size={17} />{label}</span>)}</div>
          <div className="reward-summary"><span><Star size={23} fill="currentColor" /><b>{newFriend ? '+1' : '重温成功'}</b><small>{newFriend ? '星星奖励' : '老朋友更熟啦'}</small></span><span><Target size={23} /><b>{Math.min(dailyPractice.count, dailyPractice.goal)} / {dailyPractice.goal}</b><small>今天的汉字朋友</small></span></div>
          <div className="reward-words">{current.words.join(' · ')}</div>
          <button className="primary-button jumbo-button" onClick={continueJourney}>{journey.readyForReview || journey.complete ? <Gift size={22} /> : <ArrowRight size={22} />}{journey.readyForReview || journey.complete ? '找一找，开宝箱' : '认识下一个字'}</button><button className="text-button" onClick={goHome}><Map size={17} />回到地图</button>
        </section>}

        {view === 'review' && question && <section className="review-screen" aria-label="找字小挑战">
          <div className="review-header"><span>{reviewType === 'practice' ? <RotateCcw size={21} /> : <Gift size={21} />}{reviewType === 'practice' ? '轻松练一练' : `第 ${Math.ceil(reviewEnd / 3)} 站 · 找字小挑战`}</span><b>{questionIndex + 1} / {round.length}</b></div>
          <div className="question-progress" aria-label={`已找到${questionIndex + Number(solved)}个，共${round.length}个`}>{round.map((item, index) => <span key={item.id} className={index < questionIndex || index === questionIndex && solved ? 'done' : index === questionIndex ? 'now' : ''}><Star size={16} fill={index < questionIndex || index === questionIndex && solved ? 'currentColor' : 'none'} /></span>)}</div>
          {combo >= 2 && <div className="combo-message" role="status"><Sparkles size={18} />连续找对 {combo} 个，太棒啦！</div>}
          <ChoiceChallenge {...challengeProps} title={question.kind === 'pinyin' ? '听一听，汉字藏在哪里？' : '给词语找一位好朋友'} subtitle="都是你学过的字，慢慢找，不着急。" continueLabel={questionIndex === round.length - 1 ? reviewType === 'practice' ? '看看收获' : '去开宝箱' : '下一题'} onContinue={nextQuestion} />
        </section>}

        {view === 'treasure' && <section className="treasure-screen" aria-labelledby="treasure-title">
          {treasureOpen && <Burst />}<span className="celebration-kicker"><Trophy size={18} />{reviewType === 'practice' ? '今日重温 · 完成啦' : `第 ${Math.ceil(reviewEnd / 3)} 站 · 挑战完成`}</span>
          <h1 id="treasure-title">{reviewType === 'practice' ? '老朋友，都记得呢！' : treasureOpen ? newFlower ? '你的小花，开啦！' : '汉字朋友，都记住啦！' : '真棒！宝箱在等你'}</h1><p>{reviewType === 'practice' ? '每一次重温，都让记忆更牢一点。' : treasureOpen ? '每一次认真，都会悄悄开出花。' : '点点宝箱，收下这次探险的小惊喜。'}</p>
          {reviewType === 'practice' ? <img className="practice-result-bunny" src={BUNNY} alt="小芽为你庆祝" /> : <button className={`treasure-box ${treasureOpen ? 'opened' : ''}`} disabled={treasureOpen} aria-label={treasureOpen ? '已经获得小花' : '打开宝箱'} onClick={claimTreasure}>{treasureOpen ? <Flower2 className="flower-prize" size={110} /> : <><Gift size={96} /><span>点我打开</span><Sparkles className="chest-sparkle" size={22} /></>}</button>}
          <div className="result-characters">{round.map(item => <button key={item.id} onClick={() => speak(`${item.answer.char}，${item.answer.words[0]}`)} aria-label={`听${item.answer.char}的读音`}><small>{item.answer.pinyin}</small><b>{item.answer.char}</b><Volume2 size={15} /></button>)}</div>
          <div className="treasure-stats"><span><Star size={20} fill="currentColor" />+{round.length} 星星</span>{reviewType === 'station' && <span><Flower2 size={20} />{treasureOpen ? newFlower ? '+1 朵小花' : '重温成功' : '一份小惊喜'}</span>}</div>
          {treasureOpen && missedChars.length > 0 && <button className="gentle-retry" onClick={() => startReview(dictionary.filter(entry => missedChars.includes(entry.char)), true)}><RotateCcw size={17} />再熟悉一下 {missedChars.join('、')}<ArrowRight size={17} /></button>}
          <button className="primary-button jumbo-button" disabled={!treasureOpen} onClick={() => reviewType === 'practice' ? navigate('practice') : journey.complete ? goHome() : continueJourney()}>{reviewType === 'practice' ? '回到练习小屋' : journey.complete ? '回到小岛' : '继续探险'}<ArrowRight size={22} /></button><button className="text-button" onClick={requestExit}>{treasureOpen ? '回到地图，休息一下' : '先休息一下'}</button>
        </section>}

        {view === 'practice' && <section className="practice-screen" aria-labelledby="practice-title">
          <div className="page-heading"><span className="eyebrow"><RotateCcw size={17} />老朋友，也要常见面</span><h1 id="practice-title">小芽的练习小屋</h1><p>轻松玩一轮，把认识的字记得更牢。</p></div>
          <DailyGoal daily={dailyPractice} />
          {learnedCount ? <><div className="practice-welcome"><img src={BUNNY} alt="小芽在练习小屋等你" /><div><span className="eyebrow">今天想怎么玩？</span><h2>{learnedCount} 位汉字朋友，等你来</h2><p>每轮最多 5 个字，随时可以休息。</p></div></div><div className="practice-modes">{[{ mode: 'pinyin', icon: Volume2, label: '听音找朋友', copy: '听听读音，找到熟悉的汉字。', tone: 'mint' }, { mode: 'word', icon: Sparkles, label: '词语拼拼乐', copy: '给词语补上缺少的汉字。', tone: 'peach' }].map(({ mode, icon: Icon, label, copy, tone }) => <button key={mode} className={`practice-mode ${tone}`} onClick={() => startReview(shuffle(learned).slice(0, 5), true, mode)}><span className="practice-mode-icon"><Icon size={30} /></span><h2>{label}</h2><p>{copy}</p><span className="practice-mode-action">开始练习<ArrowRight size={20} /></span></button>)}</div><div className="practice-friends"><span>最近认识的朋友</span><div>{learned.slice(-8).map(entry => <button key={entry.char} onClick={() => beginLesson(entry)} aria-label={`重新学习${entry.char}`}><small>{entry.pinyin}</small><b>{entry.char}</b></button>)}</div></div></> : <div className="practice-empty"><img src={BUNNY} alt="抱着书的小芽" /><h2>先认识一位汉字朋友吧</h2><p>学会的字会来到这里，随时陪你练一练。</p><button className="primary-button" onClick={continueJourney}><Play size={20} fill="currentColor" />去认识第一个字</button></div>}
        </section>}
        {view === 'library' && <CharacterCollection dictionary={dictionary} customEntries={customEntries} progress={progress} nextChar={journey.next?.char} onLearn={beginLesson} onContinue={continueJourney} onSpeak={speak} />}
        {view === 'garden' && <GrowthGarden dictionary={dictionary} progress={progress} onLearn={beginLesson} onReview={batch => startReview(batch)} onHome={goHome} />}
      </main>
    </div>

    <dialog className="exit-dialog" ref={exitDialog} aria-labelledby="exit-title" onCancel={event => { event.preventDefault(); setExitOpen(false); }}>
      <span className="exit-icon"><Leaf size={32} /></span><h2 id="exit-title">{view === 'treasure' ? '宝箱还没打开呢' : '想休息一下吗？'}</h2><p>{view === 'review' || view === 'treasure' ? '学会的字和星星会保留，未领宝箱的挑战下次重新开始。' : '学会的字和完整跟写记录会保留。没写完的字，下次从故事开始。'}</p><button className="primary-button" autoFocus onClick={() => setExitOpen(false)}>{view === 'treasure' ? '回去开宝箱' : '继续小探险'}<ArrowRight size={20} /></button><button className="text-button" onClick={goHome}>回到地图，休息一下</button>
    </dialog>
    {toast && <div className="toast-message" role="status"><CircleHelp size={21} />{toast}</div>}
    {parentOpen && <ParentPanel dictionary={dictionary} pending={pending} onPendingChange={setPending} onApprove={approve} settings={settings} onSettingsChange={setSettings} onClose={() => setParentOpen(false)} />}
  </div>;
}

export default App;
