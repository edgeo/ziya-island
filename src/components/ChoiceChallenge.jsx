import { useEffect, useId, useRef } from 'react'
import './choice-challenge.css'

function ChoiceIcon({ name }) {
  return (
    <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
      {name === 'sound' && <><path d="m11 5-6 4H2v6h3l6 4V5Z" /><path d="M15 8a6 6 0 0 1 0 8m3-11a10 10 0 0 1 0 14" /></>}
      {name === 'check' && <path d="m5 12 4 4L19 6" />}
      {name === 'close' && <path d="m6 6 12 12M6 18 18 6" />}
      {name === 'hint' && <><path d="M9 18h6m-5 3h4M8 14a6 6 0 1 1 8 0c-1 .8-1 1.3-1 2H9c0-.7 0-1.2-1-2Z" /><path d="M12 6v2" /></>}
      {name === 'arrow' && <path d="M5 12h14m-5-5 5 5-5 5" />}
      {name === 'star' && <path d="m12 3 2.8 5.7 6.2.9-4.5 4.4 1.1 6.2-5.6-3-5.6 3 1.1-6.2L3 9.6l6.2-.9L12 3Z" />}
    </svg>
  )
}

export default function ChoiceChallenge({
  question,
  selected,
  status,
  wrongChoices = [],
  showHint,
  onSelect,
  onCheck,
  onContinue,
  onHint,
  onSpeak,
  title,
  subtitle,
  active = true,
  continueLabel = '继续',
  rewardLabel = '+1 星星',
}) {
  const continueRef = useRef(null)
  const hintId = useId()
  const options = question?.options ?? []
  const prompt = question?.prompt || question?.word || ''
  const columns = Math.max(1, Math.min(3, options.length))
  const answer = question?.answer ?? {}
  const displayWord = status === 'correct' ? question?.word : question?.prompt

  useEffect(() => {
    if (active && status === 'correct') continueRef.current?.focus()
  }, [active, status])

  useEffect(() => {
    function handleKeyDown(event) {
      if (!active) return
      if (event.isComposing || event.altKey || event.ctrlKey || event.metaKey || event.shiftKey) return
      if (document.querySelector('[role="dialog"], dialog[open]')) return

      const target = event.target
      if (!(target instanceof Element)) return
      if (target !== document.body && target !== document.documentElement && !target.closest('.choice-challenge, .lesson-stage, .review-screen')) return
      if (target instanceof Element && target.closest('button, input, textarea, select, a[href], [contenteditable]:not([contenteditable="false"]), [role="button"], [role="textbox"]')) return

      if (/^[1-9]$/.test(event.key)) {
        const option = options[Number(event.key) - 1]
        if (!option || status === 'correct' || wrongChoices.includes(option.char)) return
        event.preventDefault()
        onSelect(option)
      } else if (event.key === 'Enter') {
        if (status === 'correct') {
          event.preventDefault()
          onContinue()
        } else if (status !== 'wrong' && selected) {
          event.preventDefault()
          onCheck()
        }
      }
    }

    document.addEventListener('keydown', handleKeyDown)
    return () => document.removeEventListener('keydown', handleKeyDown)
  }, [active, onCheck, onContinue, onSelect, options, selected, status, wrongChoices])

  const feedback = status === 'correct'
    ? '找对啦！'
    : status === 'wrong'
      ? '没关系，再听一遍，换个字试试。'
      : selected
        ? '选好啦，点下面确认。'
        : '点一个汉字，再确认答案。'
  const words = Array.isArray(answer.words)
    ? answer.words.map((word) => typeof word === 'string' ? word : word?.word || word?.text).filter(Boolean).join(' · ')
    : answer.words
  const firstAnswerWord = Array.isArray(answer.words)
    ? typeof answer.words[0] === 'string' ? answer.words[0] : answer.words[0]?.word || answer.words[0]?.text
    : answer.char
  const reinforcementWord = question?.kind === 'word' ? displayWord : firstAnswerWord

  return (
    <section className="choice-challenge" aria-label="汉字选择题" aria-disabled={!active}>
      <header className="choice-heading">
        <h2 className="choice-title">{title || (question?.kind === 'word' ? '听读音，选汉字' : '听一听，选汉字')}</h2>
        {subtitle && <p className="choice-subtitle">{subtitle}</p>}
      </header>

      <div className="choice-prompt-row">
        <img className="choice-bunny" src="./assets/reading-bunny.png" alt="小兔陪你认字" />
        <div className="choice-audio-tile">
          <div className="choice-audio-copy">
            <span className="choice-eyebrow">小兔出题</span>
            <p className="choice-prompt">{question?.kind === 'word' ? displayWord : '听一听，找一找'}</p>
            {question?.kind === 'word' && answer.pinyin && <p className="choice-pinyin"><span>读音</span>{answer.pinyin}</p>}
            {question?.kind === 'pinyin' && showHint && <p className="choice-pinyin"><span>读音提示</span>{answer.pinyin}</p>}
          </div>
          <button className="choice-audio-button" type="button" aria-label="听题目读音" disabled={!active} onClick={() => onSpeak(question?.kind === 'word' ? question.word : answer.char)}>
            <ChoiceIcon name="sound" />
          </button>
        </div>
      </div>

      <div className="choice-options" style={{ '--choice-columns': columns }} role="group" aria-label="选择一个汉字">
        {options.map((option, index) => {
          const isWrong = wrongChoices.includes(option.char)
          const isSelected = selected === option.char
          const isCorrect = status === 'correct' && isSelected
          return (
            <button
              className={`choice-option${isSelected ? ' is-selected' : ''}${isWrong ? ' is-wrong' : ''}${isCorrect ? ' is-correct' : ''}`}
              type="button"
              key={option.char}
              data-testid={`answer-${option.char}`}
              aria-label={`选择字 ${option.char}`}
              aria-pressed={isSelected}
              disabled={!active || isWrong || status === 'correct'}
              onClick={() => onSelect(option)}
            >
              <span className="choice-option-number">{String(index + 1).padStart(2, '0')}</span>
              <span className="choice-option-char">{option.char}</span>
              {isWrong && <span className="choice-option-mark" aria-label="已尝试"><ChoiceIcon name="close" /></span>}
              {isCorrect && <span className="choice-option-mark" aria-label="答对了"><ChoiceIcon name="check" /></span>}
              {isSelected && !isWrong && !isCorrect && <span className="choice-option-mark" aria-hidden="true"><ChoiceIcon name="check" /></span>}
            </button>
          )
        })}
      </div>

      <div className={`choice-feedback is-${status || 'idle'}`} role="status" aria-live="polite" aria-atomic="true">
        {status === 'correct' && <span className="choice-feedback-icon"><ChoiceIcon name="check" /></span>}
        <span>{feedback}</span>
        {status === 'correct' && <span className="choice-feedback-answer">{answer.pinyin}{answer.pinyin && reinforcementWord ? ' · ' : ''}{reinforcementWord}</span>}
        {status === 'correct' && <span className="choice-reward"><ChoiceIcon name="star" />{rewardLabel}</span>}
      </div>

      <button className="choice-hint-toggle" type="button" aria-expanded={Boolean(showHint)} aria-controls={hintId} disabled={!active} onClick={onHint}>
        <ChoiceIcon name="hint" />帮帮我
      </button>
      {showHint && (
        <div className="choice-hint-panel" id={hintId}>
          <p className="choice-hint-title">给你一点小提示</p>
          {answer.meaning && <p><span>意思</span>{answer.meaning}</p>}
          {answer.pinyin && <p><span>读音</span>{answer.pinyin}</p>}
          {words && <p><span>组词</span>{Array.isArray(words) ? words.join(' · ') : words}</p>}
        </div>
      )}

      <footer className="choice-footer">
        <button
          className={`choice-primary${status === 'correct' ? ' is-continue' : ''}`}
          type="button"
          data-testid="check-answer"
          disabled={!active || (status !== 'correct' && (!selected || status === 'wrong'))}
          onClick={status === 'correct' ? onContinue : onCheck}
          ref={continueRef}
        >
          {status === 'correct' ? <>{continueLabel}<ChoiceIcon name="arrow" /></> : selected ? '选好啦，确认' : '确认答案'}
        </button>
      </footer>
    </section>
  )
}
