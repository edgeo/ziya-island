import { useEffect, useId, useRef, useState } from 'react'
import HanziWriter from 'hanzi-writer'
import { Lightbulb, Play, RotateCcw } from 'lucide-react'
import { loadStrokeData } from '../lib/strokes.js'
import './stroke-practice.css'

const SVG_NS = 'http://www.w3.org/2000/svg'
const paddingFor = (size) => Math.round(size * 0.075)
const initialState = (char) => ({
  char,
  phase: 'loading',
  completedStrokes: 0,
  totalStrokes: 0,
  feedback: '正在准备笔顺，请稍等…',
})

// 默认 target 在 document 上留下匿名监听；使用可清理的局部 Pointer Events。
function createSvgTarget(element, width, height, signal, canDraw, onCancel) {
  const svg = document.createElementNS(SVG_NS, 'svg')
  const defs = document.createElementNS(SVG_NS, 'defs')
  svg.appendChild(defs)
  element.appendChild(svg)
  let pointerId = null

  const bind = (type, listener) => svg.addEventListener(type, listener, { signal })
  const eventFor = (event) => ({
    preventDefault: () => event.preventDefault(),
    getPoint: () => {
      const rect = svg.getBoundingClientRect()
      return {
        x: ((event.clientX - rect.left) * svg.width.baseVal.value) / rect.width,
        y: ((event.clientY - rect.top) * svg.height.baseVal.value) / rect.height,
      }
    },
  })
  const cancelPointer = (event) => {
    if (pointerId !== event.pointerId) return
    pointerId = null
    if (canDraw()) onCancel()
  }
  bind('pointercancel', cancelPointer)
  bind('lostpointercapture', cancelPointer)

  function targetFor(node) {
    return {
      node,
      svg: node,
      defs,
      getBoundingClientRect: () => node.getBoundingClientRect(),
      updateDimensions(nextWidth, nextHeight) {
        node.setAttribute('width', nextWidth)
        node.setAttribute('height', nextHeight)
      },
      createSubRenderTarget() {
        const group = document.createElementNS(SVG_NS, 'g')
        node.appendChild(group)
        return targetFor(group)
      },
      addPointerStartListener(callback) {
        bind('pointerdown', (event) => {
          if (!canDraw() || !event.isPrimary || event.button !== 0 || pointerId !== null) return
          pointerId = event.pointerId
          svg.setPointerCapture(pointerId)
          callback(eventFor(event))
        })
      },
      addPointerMoveListener(callback) {
        bind('pointermove', (event) => {
          if (canDraw() && pointerId === event.pointerId) callback(eventFor(event))
        })
      },
      addPointerEndListener(callback) {
        bind('pointerup', (event) => {
          if (pointerId !== event.pointerId) return
          pointerId = null
          if (canDraw()) callback()
        })
      },
    }
  }

  const target = targetFor(svg)
  target.updateDimensions(width, height)
  return target
}

export default function StrokePractice({
  char,
  alreadyTraced = false,
  onComplete,
  onStateChange,
  active = true,
}) {
  const boardRef = useRef(null)
  const hostRef = useRef(null)
  const sessionRef = useRef(null)
  const generationRef = useRef(0)
  const callbacksRef = useRef({})
  callbacksRef.current = { char, active, onComplete, onStateChange }
  const [view, setView] = useState(() => initialState(char))
  const [strokeData, setStrokeData] = useState(null)
  const [size, setSize] = useState(320)
  const [retryKey, setRetryKey] = useState(0)
  const id = useId().replace(/:/g, '')

  useEffect(() => {
    const generation = ++generationRef.current
    const loadController = new AbortController()
    const eventController = new AbortController()
    const host = hostRef.current
    const mount = document.createElement('div')
    mount.className = 'stroke-writer-target'
    host.replaceChildren(mount)
    let disposed = false
    let writer
    let phase = 'loading'
    let completed = 0
    let total = 0
    let attempt = 0
    let measuredSize = boardRef.current.clientWidth || 320

    const isCurrent = () => !disposed && generationRef.current === generation
      && callbacksRef.current.char === char
    const canInteract = () => isCurrent() && callbacksRef.current.active
    const isCurrentAttempt = (token) => canInteract() && token === attempt
    const publish = (nextPhase, count, feedback) => {
      if (!isCurrent()) return
      phase = nextPhase
      completed = count
      setView({ char, phase, completedStrokes: count, totalStrokes: total, feedback })
    }
    const fail = () => {
      if (!isCurrent()) return
      attempt += 1
      writer?.cancelQuiz()
      publish('error', completed, '笔顺还没准备好，点“重新加载”再试一次。')
    }
    const interrupt = () => {
      attempt += 1
      writer?.cancelQuiz()
      writer?.pauseAnimation()
      if (phase === 'demo' || phase === 'tracing') {
        writer.hideCharacter({ duration: 0 })
        publish('ready', 0, '点“开始跟写”，从第一笔再来。')
      }
    }

    const beginQuiz = async (token) => {
      if (!isCurrentAttempt(token)) return
      let reported = false
      publish('tracing', 0, '从小圆点开始，跟着箭头写。')
      await writer.quiz({
        acceptBackwardsStrokes: false,
        showHintAfterMisses: 1,
        leniency: 1.4,
        onCorrectStroke({ strokeNum, strokesRemaining }) {
          if (!isCurrentAttempt(token) || phase !== 'tracing') return
          publish('tracing', strokeNum + 1, strokesRemaining > 0
            ? '真棒！找下一个小圆点。'
            : '最后一笔也写好了！')
        },
        onMistake() {
          if (!isCurrentAttempt(token) || phase !== 'tracing') return
          publish('tracing', completed, '从小圆点开始，顺着箭头慢慢写')
        },
        onComplete({ character }) {
          if (!isCurrentAttempt(token) || phase !== 'tracing' || reported || character !== char) return
          reported = true
          publish('complete', total, '一笔一画，写完啦！')
          callbacksRef.current.onComplete?.(char)
        },
      })
    }

    const demo = async () => {
      if (!canInteract() || !writer || phase === 'loading' || phase === 'error') return
      boardRef.current.scrollIntoView({ block: 'center', behavior: 'smooth' })
      const token = ++attempt
      writer.cancelQuiz()
      publish('demo', 0, '先看一看，马上轮到你。')
      try {
        const result = await writer.animateCharacter()
        if (!isCurrentAttempt(token) || result?.canceled) return
        await beginQuiz(token)
      } catch {
        if (isCurrentAttempt(token)) fail()
      }
    }
    const rewrite = async () => {
      if (!canInteract() || !writer || phase === 'loading' || phase === 'error') return
      boardRef.current.scrollIntoView({ block: 'center', behavior: 'smooth' })
      const token = ++attempt
      writer.cancelQuiz()
      try {
        await beginQuiz(token)
      } catch {
        if (isCurrentAttempt(token)) fail()
      }
    }
    const hint = async () => {
      if (!canInteract() || phase !== 'tracing' || completed >= total) return
      const token = attempt
      publish('tracing', completed, '看一看这一笔的方向，再从小圆点开始写。')
      try {
        await writer.highlightStroke(completed)
      } catch {
        if (isCurrentAttempt(token)) fail()
      }
    }

    sessionRef.current = { demo, rewrite, hint, interrupt }
    setView(initialState(char))
    setStrokeData(null)
    setSize(measuredSize)

    const resizeObserver = new ResizeObserver(([entry]) => {
      if (!isCurrent()) return
      const nextSize = Math.round(entry.contentRect.width)
      if (nextSize <= 0 || nextSize === measuredSize) return
      measuredSize = nextSize
      setSize(nextSize)
      writer?.updateDimensions({ width: nextSize, height: nextSize, padding: paddingFor(nextSize) })
    })
    resizeObserver.observe(boardRef.current)

    async function load() {
      try {
        const data = await loadStrokeData(char, { signal: loadController.signal })
        if (!isCurrent()) return
        total = data.strokes.length
        writer = HanziWriter.create(mount, char, {
          width: measuredSize,
          height: measuredSize,
          padding: paddingFor(measuredSize),
          renderer: 'svg',
          rendererOverride: {
            createRenderTarget: (element, width, height) => createSvgTarget(
              element, width, height, eventController.signal,
              () => canInteract() && phase === 'tracing', interrupt,
            ),
          },
          charDataLoader: () => data,
          showCharacter: false,
          showOutline: true,
          strokeAnimationSpeed: 0.7,
          delayBetweenStrokes: 380,
          strokeColor: '#286348',
          outlineColor: '#dce5d8',
          drawingColor: '#438a64',
          drawingWidth: 6,
          highlightColor: '#e9a05c',
          highlightCompleteColor: '#438a64',
          acceptBackwardsStrokes: false,
          showHintAfterMisses: 1,
          leniency: 1.4,
        })
        await writer.getCharacterData()
        if (!isCurrent()) return
        setStrokeData({ char, medians: data.medians })
        publish('ready', 0, '点“开始跟写”，先看一看。')
        if (!callbacksRef.current.active) interrupt()
      } catch {
        if (isCurrent() && !loadController.signal.aborted) fail()
      }
    }
    load()

    return () => {
      disposed = true
      attempt += 1
      loadController.abort()
      eventController.abort()
      resizeObserver.disconnect()
      writer?.cancelQuiz()
      writer?.pauseAnimation()
      if (host.contains(mount)) host.replaceChildren()
      sessionRef.current = null
    }
  }, [char, retryKey])

  useEffect(() => {
    if (!active) sessionRef.current?.interrupt()
  }, [active, char])

  useEffect(() => {
    if (!callbacksRef.current.active || callbacksRef.current.char !== view.char) return
    const { phase, completedStrokes, totalStrokes } = view
    callbacksRef.current.onStateChange?.({ char: view.char, phase, completedStrokes, totalStrokes })
  }, [active, view.char, view.phase, view.completedStrokes, view.totalStrokes])

  const current = view.char === char ? view : initialState(char)
  const { phase, completedStrokes, totalStrokes, feedback } = current
  const busy = phase === 'loading' || phase === 'demo'
  const disabled = !active || busy || phase === 'error'
  const median = strokeData?.char === char && (phase === 'ready' || phase === 'tracing')
    ? strokeData.medians[completedStrokes] : null
  const guidePath = median?.map(([x, y], index) => `${index ? 'L' : 'M'} ${x} ${y}`).join(' ')
  const transform = HanziWriter.getScalingTransform(size, size, paddingFor(size)).transform
  const primaryLabel = phase === 'complete' ? '再写一遍' : phase === 'tracing' ? '重写' : '开始跟写'

  return (
    <section className="stroke-practice" aria-labelledby={`${id}-title`}>
      <header className="stroke-header">
        <div>
          <p className="stroke-eyebrow">小小书写家</p>
          <h2 id={`${id}-title`}>一笔一画，跟着写</h2>
        </div>
        {alreadyTraced && <span className="stroke-record">已跟写过 · 可以再练习</span>}
      </header>

      <div className="stroke-layout">
        <div className="stroke-workspace">
          <div
            ref={boardRef}
            className={`stroke-board${active && phase === 'tracing' ? ' stroke-board-tracing' : ''}`}
            role="group"
            aria-label={`“${char}”逐笔跟写田字格`}
            aria-describedby={`${id}-instructions ${id}-status`}
            aria-disabled={!active || phase !== 'tracing'}
            aria-busy={phase === 'loading'}
          >
            <div ref={hostRef} className="stroke-writer" aria-hidden="true" />
            <svg className="stroke-guide" viewBox={`0 0 ${size} ${size}`} aria-hidden="true">
              <defs>
                <marker id={`${id}-arrow`} viewBox="0 0 10 10" refX="8" refY="5"
                  markerWidth="42" markerHeight="42" markerUnits="userSpaceOnUse" orient="auto">
                  <path d="M 1 1 L 9 5 L 1 9" className="stroke-arrowhead" />
                </marker>
              </defs>
              {guidePath && (
                <g transform={transform}>
                  <path d={guidePath} className="stroke-direction" markerEnd={`url(#${id}-arrow)`} />
                  <circle cx={median[0][0]} cy={median[0][1]} r="35" className="stroke-start-halo" />
                  <circle cx={median[0][0]} cy={median[0][1]} r="21" className="stroke-start-dot" />
                </g>
              )}
            </svg>
            {phase === 'loading' && <span className="stroke-board-message">笔顺准备中…</span>}
            {phase === 'error' && <span className="stroke-board-message">再试一次，我们一起写</span>}
            {!active && <span className="stroke-paused">练习已暂停</span>}
          </div>

          <div className="stroke-progress-row">
            <span>{phase === 'complete' ? '全部写好啦' : '笔顺进度'}</span>
            <span className="stroke-progress-count">{completedStrokes}/{totalStrokes} 笔</span>
          </div>
          <progress className="stroke-progress" value={completedStrokes} max={totalStrokes || 1}
            aria-label={`已跟写 ${completedStrokes} 笔，共 ${totalStrokes} 笔`} />
        </div>

        <div className="stroke-learning">
          <p className="stroke-lesson-label">今天一起写「{char}」</p>
          <div id={`${id}-status`} className={`stroke-feedback${phase === 'complete' ? ' stroke-feedback-complete' : ''}`}
            role="status" aria-live="polite" aria-atomic="true">
            {active ? feedback : '先休息一下，回来后可以重新开始跟写。'}
          </div>
          <p id={`${id}-instructions`} className="stroke-instructions">
            从橙色圆点出发。写完一笔，抬起手。
          </p>
          <p className="stroke-reassurance">写歪了也没关系，慢慢再试一次。小提示会陪着你。</p>

          <div className="stroke-controls">
            {phase === 'error' ? (
              <button type="button" className="stroke-button stroke-button-primary" disabled={!active}
                onClick={() => setRetryKey((value) => value + 1)}>重新加载</button>
            ) : (
              <>
                <button type="button" className="stroke-button stroke-button-primary" disabled={disabled}
                  onClick={() => phase === 'ready' ? sessionRef.current?.demo() : sessionRef.current?.rewrite()}>
                  {phase === 'ready' || phase === 'demo' ? <Play size={19} /> : <RotateCcw size={19} />}
                  {phase === 'demo' ? '正在演示…' : phase === 'loading' ? '准备中…' : primaryLabel}
                </button>
                <button type="button" className="stroke-button" disabled={disabled}
                  onClick={() => sessionRef.current?.demo()}>
                  <Play size={18} />
                  {phase === 'ready' ? '看笔顺' : '重看演示'}
                </button>
                <button type="button" className="stroke-button stroke-button-hint"
                  disabled={!active || phase !== 'tracing' || completedStrokes >= totalStrokes}
                  onClick={() => sessionRef.current?.hint()}><Lightbulb size={18} />提示当前笔</button>
              </>
            )}
          </div>
          <p className="stroke-demo-note">看完演示就轮到你啦，亲手写完每一笔才算完成。</p>
        </div>
      </div>
    </section>
  )
}
