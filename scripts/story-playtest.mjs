import assert from 'node:assert/strict';
import { randomUUID } from 'node:crypto';
import { mkdir, writeFile } from 'node:fs/promises';
import { performance } from 'node:perf_hooks';
import { fileURLToPath } from 'node:url';
import { chromium } from 'playwright-core';

// node scripts/story-playtest.mjs — uses the existing preview; never starts a server.
const origin = 'http://127.0.0.1:54744';
const storageKey = 'ziya-island:v1';
const resultsDir = new URL('../test-results/', import.meta.url);
const started = performance.now();
const contexts = [];
const report = {
  status: 'RUNNING', startedAt: new Date().toISOString(), preview: origin,
  input: 'Real button clicks, DOM/snapshot reads, real browser timers; fresh Chromium and UUID per context.',
  checks: [], contexts: [], fixtures: [], layouts: [], screenshots: [],
  consoleErrors: [], consoleWarnings: [], pageErrors: [],
  network: { blockedExternal: [], failedRequests: [], httpErrors: [], expectedAborts: [] },
  untested: ['Physical devices', 'Speech/audio quality', 'Learning and handwriting bypassed by the explicitly listed replay fixtures'],
};
const snapshot = page => page.evaluate(() => window.__OHMYGAME_PLAYTEST__.snapshot());
const stored = page => page.evaluate(key => JSON.parse(localStorage.getItem(key)), storageKey);
const progress = ({ known, traced, stars }) => ({ known, traced, stars });
const local = url => ['127.0.0.1', 'localhost', '[::1]'].includes(new URL(url).hostname);
const hmr = text => /\[vite\]|@vite\/client|__vite_ping|vite.*websocket/i.test(text);
const saveReport = () => writeFile(new URL('story-playtest.json', resultsDir), `${JSON.stringify(report, null, 2)}\n`);

async function photo(page, name) {
  const filename = `story-${name}.png`;
  await page.screenshot({ path: fileURLToPath(new URL(filename, resultsDir)), animations: 'disabled' });
  report.screenshots.push(`test-results/${filename}`);
}

async function check(name, page, action) {
  const began = performance.now();
  try {
    const detail = await action();
    report.checks.push({ name, status: 'PASS', elapsedMs: Math.round(performance.now() - began), detail });
  } catch (error) {
    report.checks.push({ name, status: 'FAIL', rootCause: error.message, stack: error.stack,
      snapshot: page && !page.isClosed() ? await snapshot(page).catch(() => null) : null });
    if (page && !page.isClosed()) await photo(page, `failure-${name}`).catch(() => {});
  }
  await saveReport();
}

async function waitView(page, view, char) {
  await page.waitForFunction(({ view, char }) => {
    const state = window.__OHMYGAME_PLAYTEST__?.snapshot();
    return state?.view === view && (!char || state.currentChar === char && state.lessonStep === 'read');
  }, { view, char });
}

async function waitStory(page, expected) {
  await page.waitForFunction(expected => {
    const story = document.querySelector('.character-story');
    return story && Object.entries(expected).every(([key, value]) => story.dataset[key] === String(value));
  }, expected);
}

// Sample throughout each quiet period so a temporary advance cannot hide in the final state.
async function holdStory(page, milliseconds, expected) {
  await page.evaluate(({ milliseconds, expected }) => new Promise((resolve, reject) => {
    const story = document.querySelector('.character-story');
    const began = performance.now();
    const before = window.__OHMYGAME_PLAYTEST__.snapshot();
    const baseline = JSON.stringify([before.known, before.traced, before.stars]);
    const timer = setInterval(() => {
      const state = window.__OHMYGAME_PLAYTEST__.snapshot();
      const wrong = !story.isConnected || Object.entries(expected).some(([key, value]) => story.dataset[key] !== String(value))
        || JSON.stringify([state.known, state.traced, state.stars]) !== baseline;
      if (wrong || performance.now() - began >= milliseconds) {
        clearInterval(timer);
        if (wrong) reject(new Error(`Story/progress changed during quiet period: ${JSON.stringify(story.dataset)}`));
        else resolve();
      }
    }, 25);
  }), { milliseconds, expected });
}

async function unchangedProgress(page, before) {
  assert.deepEqual(progress(await snapshot(page)), before, 'Story changed known/traced/stars in memory');
  assert.deepEqual(progress((await stored(page)).progress), before, 'Story changed saved known/traced/stars');
}

async function openContext(browser, name, { viewport = { width: 1440, height: 1000 }, reducedMotion = 'no-preference', fixture } = {}) {
  const mobile = viewport.width < 500;
  const context = await browser.newContext({ viewport, isMobile: mobile, hasTouch: mobile, deviceScaleFactor: 1,
    locale: 'zh-CN', serviceWorkers: 'block', reducedMotion });
  contexts.push(context);
  context.setDefaultTimeout(15_000);
  if (fixture) {
    report.fixtures.push({ context: name, known: fixture.progress.known, traced: fixture.progress.traced,
      stars: fixture.progress.stars, customEntries: fixture.customEntries.map(entry => entry.char),
      skippedLearning: 'Sparse replay fixture skips route unlocks, reading, handwriting and reward collection; parent approval of 春 uses the real form.' });
    await context.addInitScript(({ origin, storageKey, fixture }) => {
      if (location.origin === origin && localStorage.getItem(storageKey) === null) localStorage.setItem(storageKey, JSON.stringify(fixture));
    }, { origin, storageKey, fixture });
  }
  await context.route('**/*', route => {
    if (local(route.request().url())) return route.continue();
    report.network.blockedExternal.push({ context: name, url: route.request().url() });
    return route.abort('blockedbyclient');
  });
  await context.routeWebSocket('**/*', route => {
    if (local(route.url())) route.connectToServer();
    else {
      report.network.blockedExternal.push({ context: name, url: route.url() });
      route.close({ code: 1008, reason: 'Loopback playtest only' });
    }
  });
  context.on('requestfailed', request => {
    const entry = { context: name, url: request.url(), error: request.failure()?.errorText };
    if (hmr(entry.url)) return;
    const expected = /ERR_ABORTED/.test(entry.error) && /\/strokes\/.*\.json|\/__ohmygame_preview_bridge__\.js/.test(entry.url);
    report.network[expected ? 'expectedAborts' : 'failedRequests'].push(entry);
  });
  context.on('response', response => {
    if (response.status() >= 400 && !hmr(response.url())) report.network.httpErrors.push({ context: name, url: response.url(), status: response.status() });
  });
  const page = await context.newPage();
  page.on('pageerror', error => report.pageErrors.push({ context: name, message: error.message }));
  page.on('crash', () => report.pageErrors.push({ context: name, message: 'Page crashed' }));
  page.on('console', message => {
    if (hmr(message.text())) return;
    const entry = { context: name, message: message.text(), location: message.location() };
    if (message.type() === 'error') report.consoleErrors.push(entry);
    if (message.type() === 'warning') report.consoleWarnings.push(entry);
  });
  const url = new URL(origin);
  url.searchParams.set('__ohmygame_client', randomUUID());
  url.searchParams.set('__ohmygame_view', 'playtest');
  url.searchParams.set('ohmygamePlaytest', '1');
  report.contexts.push({ name, url: url.href, viewport, reducedMotion, fixture: Boolean(fixture) });
  await page.goto(url.href, { waitUntil: 'domcontentloaded' });
  await waitView(page, 'home');
  await page.waitForFunction(key => localStorage.getItem(key) !== null, storageKey);
  assert.equal(await page.locator('.save-warning').count(), 0, `${name}: fixture/save was rejected`);
  assert.deepEqual(progress(await snapshot(page)), fixture ? progress(fixture.progress) : { known: [], traced: [], stars: 0 });
  return page;
}

async function openCharacter(page, char, library = false) {
  if ((await snapshot(page)).view !== 'home') {
    const state = await snapshot(page);
    if (state.view === 'reward') await page.getByRole('button', { name: '回到地图', exact: true }).click();
    else {
      await page.getByRole('button', { name: '返回首页', exact: true }).click();
      await page.getByRole('dialog').waitFor({ state: 'visible' });
      await page.getByRole('button', { name: '回到地图，休息一下', exact: true }).click();
    }
    await waitView(page, 'home');
  }
  if (library) {
    await page.getByRole('button', { name: '字卡册', exact: true }).click();
    await waitView(page, 'library');
    await page.getByRole('button', { name: `查看${char}`, exact: true }).click();
    const detail = page.getByRole('dialog');
    await detail.waitFor({ state: 'visible' });
    await detail.getByRole('button', { name: '再玩一次', exact: true }).click();
  } else {
    await page.getByRole('button', { name: `学习${char}`, exact: true }).click();
  }
  await waitView(page, 'learn', char);
  await waitStory(page, { char, frame: 0 });
}

async function answerLessonChoice(page) {
  const state = await snapshot(page);
  await page.getByTestId(`answer-${state.answer}`).click();
  await page.getByTestId('check-answer').click();
  await page.waitForFunction(() => window.__OHMYGAME_PLAYTEST__.snapshot().solved);
}

async function frameInterval(page) {
  return page.evaluate(async () => {
    const { CHARACTER_STORIES, STORY_DURATION_MS } = await import('/src/lib/stories.js');
    return (CHARACTER_STORIES[document.querySelector('.character-story').dataset.char]?.durationMs ?? STORY_DURATION_MS) / 3;
  });
}

async function visibleLayer(page, selector) {
  await page.waitForFunction(selector => {
    const layer = document.querySelector(selector);
    if (!layer) return false;
    const rect = layer.getBoundingClientRect();
    const style = getComputedStyle(layer);
    return rect.width > 0 && rect.height > 0 && style.display !== 'none' && style.visibility === 'visible' && Number(style.opacity) > 0.9;
  }, selector);
}

async function layout(page, name) {
  await page.evaluate(async () => { await document.fonts.ready; window.scrollTo({ top: 0, behavior: 'instant' }); });
  const size = await page.evaluate(() => ({ width: innerWidth, height: innerHeight,
    documentWidth: Math.max(document.documentElement.scrollWidth, document.body.scrollWidth) }));
  assert(size.documentWidth <= size.width + 1, `${name}: horizontal overflow ${JSON.stringify(size)}`);
  const controls = [];
  for (const button of [page.getByRole('button', { name: '认识啦，去找字', exact: true }), page.locator('.story-toggle'), page.locator('.story-replay')]) {
    assert(await button.isVisible() && await button.isEnabled(), `${name}: action hidden/disabled`);
    const rect = await button.boundingBox();
    const label = await button.getAttribute('aria-label') || (await button.innerText()).trim();
    assert(rect && rect.x >= -1 && rect.y >= -1 && rect.x + rect.width <= size.width + 1 && rect.y + rect.height <= size.height + 1,
      `${name}: ${label} outside initial viewport: ${JSON.stringify(rect)}`);
    assert(rect.width >= 48 && rect.height >= 48, `${name}: ${label} target smaller than 48px: ${JSON.stringify(rect)}`);
    controls.push({ label, ...rect });
  }
  report.layouts.push({ name, ...size, controls });
  await photo(page, name);
}

async function freshChecks(page) {
  await check('day-auto-three-frames-and-writing-gate', page, async () => {
    await openCharacter(page, '日');
    const before = progress(await snapshot(page));
    await waitStory(page, { kind: 'pictograph', playing: true });
    const captions = [];
    for (let frame = 0; frame < 3; frame += 1) {
      await waitStory(page, { frame, playing: true });
      await visibleLayer(page, ['.story-source.is-visible', '.story-sketch.is-visible', '.story-glyph.is-visible'][frame]);
      if (frame === 1) assert(await page.locator('.story-sketch path').count() > 0, 'Pictograph sketch is empty');
      if (frame === 2) assert.equal((await page.locator('.story-glyph text').textContent()).trim(), '日');
      captions.push((await page.locator('.story-caption').innerText()).trim());
      await photo(page, `day-auto-${frame}`);
    }
    assert(captions.every(Boolean) && new Set(captions).size === 3, 'Auto frames did not show three distinct captions');
    await waitStory(page, { frame: 2, playing: false });
    assert.equal((await snapshot(page)).lessonStep, 'read', 'Story bypassed writing');
    assert.equal(await page.locator('.know-button, .stroke-practice').count(), 0);
    await unchangedProgress(page, before);
    await page.getByRole('button', { name: '认识啦，去找字', exact: true }).click();
    await page.waitForFunction(() => {
      const state = window.__OHMYGAME_PLAYTEST__.snapshot();
      return state.lessonStep === 'recognize' && state.solved === false;
    });
    await answerLessonChoice(page);
    await page.getByRole('button', { name: '送进词语', exact: true }).click();
    await page.waitForFunction(() => {
      const state = window.__OHMYGAME_PLAYTEST__.snapshot();
      return state.lessonStep === 'word' && state.solved === false;
    });
    await answerLessonChoice(page);
    await page.getByRole('button', { name: '去写一写', exact: true }).click();
    await page.waitForFunction(() => {
      const state = window.__OHMYGAME_PLAYTEST__.snapshot();
      return state.lessonStep === 'write' && state.strokePractice?.phase === 'ready';
    });
    assert.equal(await page.locator('.character-story').count(), 0);
    assert(await page.locator('.know-button').isDisabled(), 'Reading unlocked completion without handwriting');
    await unchangedProgress(page, before);
    return { frames: [0, 1, 2], captions, completionRequiresHandwriting: true, before };
  });

  await check('play-pause-replay', page, async () => {
    await openCharacter(page, '日');
    const interval = await frameInterval(page);
    const before = progress(await snapshot(page));
    await waitStory(page, { frame: 1, playing: true });
    await page.locator('.story-toggle').click();
    await waitStory(page, { frame: 1, playing: false });
    const pausedPath = page.locator('.story-sketch.is-visible .stroke').first();
    assert(await pausedPath.isVisible(), 'Paused sketch has no visible stroke');
    assert.equal(await pausedPath.evaluate(path => getComputedStyle(path).animationPlayState), 'paused', 'Visible SVG stroke animation kept running while paused');
    await holdStory(page, interval * 1.2, { frame: 1, playing: false });
    await layout(page, 'desktop-paused');
    await page.locator('.story-toggle').click();
    assert.equal(await page.locator('.character-story').getAttribute('data-frame'), '1', 'Play reset the paused frame');
    await waitStory(page, { frame: 2, playing: true });
    await page.locator('.story-toggle').click();
    await waitStory(page, { frame: 2, playing: false });
    const pausedGlyph = page.locator('.story-glyph.is-visible > svg');
    assert(await pausedGlyph.isVisible(), 'Paused final frame has no visible glyph');
    assert.equal(await pausedGlyph.evaluate(glyph => getComputedStyle(glyph).animationPlayState), 'paused', 'Visible glyph animation kept running while paused');
    await holdStory(page, interval * 1.2, { frame: 2, playing: false });
    await page.locator('.story-toggle').click();
    assert.deepEqual(await page.locator('.character-story').evaluate(story => ({ frame: story.dataset.frame, playing: story.dataset.playing })),
      { frame: '2', playing: 'true' }, 'Play must resume the paused final frame');
    await waitStory(page, { frame: 2, playing: false });
    await page.locator('.story-toggle').click();
    await waitStory(page, { frame: 0, playing: true });
    await page.locator('.story-toggle').click();
    await holdStory(page, interval * 1.2, { frame: 0, playing: false });
    await page.locator('.story-toggle').click();
    await waitStory(page, { frame: 2, playing: true });
    await page.locator('.story-replay').click();
    await waitStory(page, { frame: 0, playing: true });
    await unchangedProgress(page, before);
    return { intervalMs: interval, pauseHeldMs: interval * 1.2, pausedAnimations: ['stroke', 'glyph'],
      finalFrameResumes: true, replayResetsFrame: true, playAfterEndRestarts: true };
  });

  await check('parent-dialog-pauses-and-resumes', page, async () => {
    await openCharacter(page, '日');
    const interval = await frameInterval(page);
    const before = progress(await snapshot(page));
    await waitStory(page, { frame: 1, playing: true });
    await page.getByRole('button', { name: '家长入口', exact: true }).click();
    await page.getByRole('dialog', { name: '家长字库审核' }).waitFor({ state: 'visible' });
    await waitStory(page, { active: false, playing: false, frame: 1 });
    assert(await page.locator('.story-toggle').isDisabled());
    assert(await page.locator('.story-replay').isDisabled());
    await holdStory(page, interval * 1.2, { active: false, playing: false, frame: 1 });
    await photo(page, 'parent-paused');
    await page.getByRole('button', { name: '关闭家长字库审核', exact: true }).click();
    await waitStory(page, { active: true, playing: true });
    await holdStory(page, interval * 0.7, { active: true, playing: true, frame: 1 });
    await waitStory(page, { frame: 2, playing: true });
    await unchangedProgress(page, before);
    return { pausedFrame: 1, heldMs: interval * 1.2, resumedAtSameFrame: true };
  });

  await check('rapid-return-reentry-cancels-old-timer', page, async () => {
    await openCharacter(page, '日');
    const interval = await frameInterval(page);
    const before = progress(await snapshot(page));
    await page.waitForTimeout(interval * 0.6);
    await waitStory(page, { frame: 0, playing: true });
    const leftAt = performance.now();
    await openCharacter(page, '日');
    const reentryMs = performance.now() - leftAt;
    assert(reentryMs < interval * 0.4, `Reentry took ${Math.round(reentryMs)}ms; old deadline was not exercised`);
    await holdStory(page, interval * 0.7, { frame: 0, playing: true });
    await waitStory(page, { frame: 1, playing: true });
    await holdStory(page, interval * 0.7, { frame: 1, playing: true });
    await unchangedProgress(page, before);
    await photo(page, 'reentry-frame-1');
    return { reentryMs: Math.round(reentryMs), oldDeadlineCrossed: true, noEarlyOrDoubleAdvance: true };
  });
}

async function manualFrames(page, char, kind, name) {
  await openCharacter(page, char, true);
  await waitStory(page, { kind, frame: 0, reducedMotion: true, playing: false });
  const before = progress(await snapshot(page));
  const word = (await page.locator('.word-chips button').first().textContent()).trim();
  const meaning = (await page.locator('.reading-detail .meaning').innerText()).trim();
  const captions = [];
  for (let frame = 0; frame < 3; frame += 1) {
    await waitStory(page, { frame, playing: false });
    captions.push((await page.locator('.story-caption').innerText()).trim());
    const layer = frame === 2 ? '.story-glyph' : frame === 0 ? kind === 'count' ? '.story-count' : '.story-source'
      : { pictograph: '.story-sketch', components: '.story-parts', count: '.story-count', meaning: '.story-association' }[kind];
    await visibleLayer(page, `${layer}.is-visible`);
    if (frame === 1 && kind === 'components') assert.deepEqual(await page.locator('.story-part').allTextContents(), ['木', '不']);
    if (frame < 2 && kind === 'count') assert.equal(await page.locator('.story-seed').count(), 10);
    if (frame === 1 && kind === 'count') assert.deepEqual(await page.locator('.story-seed-number').allTextContents(), Array.from({ length: 10 }, (_, index) => String(index + 1)));
    if (frame === 1 && kind === 'meaning') assert.equal((await page.locator('.story-word').textContent()).trim(), word);
    if (frame === 2) assert.equal((await page.locator('.story-glyph text').textContent()).trim(), char);
    await photo(page, `${name}-${frame}`);
    if (frame < 2) await page.locator('.story-toggle').click();
  }
  assert(captions.every(Boolean) && new Set(captions).size === 3, `${char}: frames must contain distinct content`);
  if (char === '春') {
    assert.equal(await page.evaluate(async () => Object.hasOwn((await import('/src/lib/stories.js')).CHARACTER_STORIES, '春')), false,
      '春 must exercise the custom-entry fallback, without a configured story');
    assert.equal(await page.locator('.character-story').getAttribute('data-scene'), 'book');
    assert.equal(captions[0], word, 'Custom fallback must start with the approved word');
    assert.equal(captions[1], meaning, 'Custom fallback must show the approved meaning');
  }
  await page.locator('.story-replay').click();
  await waitStory(page, { frame: 0, playing: false });
  await unchangedProgress(page, before);
  return { char, kind, captions, replayStayedManual: true };
}

let browser;
await mkdir(resultsDir, { recursive: true });
try {
  browser = await chromium.launch({ executablePath: 'C:\\Program Files\\Google\\Chrome\\Application\\chrome.exe', headless: true,
    args: ['--disable-background-networking', '--disable-component-update', '--no-first-run'] });
  await freshChecks(await openContext(browser, 'fresh-desktop'));

  const fixture = { progress: { version: 1, known: ['杯', '十', '马'], traced: ['杯', '十', '马'], stars: 3,
    completedLevels: [], reviewedThrough: 0, sound: false, lastChar: null }, customEntries: [], pending: [], settings: { endpoint: '', model: '' } };
  const replay = await openContext(browser, 'replay-fixture', { reducedMotion: 'reduce', fixture });
  for (const [char, kind, name] of [['杯', 'components', 'cup-components'], ['十', 'count', 'ten-count'], ['马', 'meaning', 'horse-meaning']]) {
    await check(name, replay, () => manualFrames(replay, char, kind, name));
  }
  let springFixture;
  await check('parent-approve-spring', replay, async () => {
    const before = progress(await snapshot(replay));
    const count = (await snapshot(replay)).dictionaryCount;
    await replay.getByRole('button', { name: '家长入口', exact: true }).click();
    const dialog = replay.getByRole('dialog', { name: '家长字库审核' });
    await dialog.getByRole('tab', { name: '手工添加', exact: true }).click();
    const form = dialog.getByRole('tabpanel', { name: '手工添加', exact: true });
    await form.getByLabel('汉字', { exact: true }).fill('春');
    await form.getByLabel('带调拼音', { exact: true }).fill('chūn');
    await form.getByLabel(/常用词/).fill('春天，春风');
    await form.getByLabel('适龄释义', { exact: true }).fill('天气渐渐变暖，花草开始生长的季节。');
    await form.getByRole('button', { name: '加入待审区', exact: true }).click();
    await dialog.getByRole('checkbox', { name: '选择“春”加入字库', exact: true }).check();
    await dialog.getByRole('button', { name: /确认内容适龄，加入字库/ }).click();
    await replay.waitForFunction(({ key, count }) => window.__OHMYGAME_PLAYTEST__.snapshot().dictionaryCount === count + 1
      && JSON.parse(localStorage.getItem(key)).customEntries.some(entry => entry.char === '春'), { key: storageKey, count });
    await replay.getByRole('button', { name: '关闭家长字库审核', exact: true }).click();
    await unchangedProgress(replay, before);
    springFixture = await stored(replay);
    springFixture.progress = { ...springFixture.progress, known: [...before.known, '春'], traced: [...before.traced, '春'], stars: before.stars + 1, lastChar: null };
    return { approvedChar: '春', dictionaryCount: count + 1, modelCredentialsUsed: false, progressUnchanged: true };
  });
  if (springFixture) {
    const spring = await openContext(browser, 'approved-spring-replay-fixture', { reducedMotion: 'reduce', fixture: springFixture });
    await check('spring-fallback', spring, () => manualFrames(spring, '春', 'meaning', 'spring-fallback'));
  } else report.checks.push({ name: 'spring-fallback', status: 'SKIP', reason: 'Parent approval failed; no approved-entry fixture available' });

  for (const viewport of [{ width: 390, height: 844 }, { width: 360, height: 740 }]) {
    const name = `reduce-${viewport.width}x${viewport.height}`;
    const page = await openContext(browser, name, { viewport, reducedMotion: 'reduce' });
    await check(name, page, async () => {
      await openCharacter(page, '日');
      const before = progress(await snapshot(page));
      const interval = await frameInterval(page);
      for (let frame = 0; frame < 3; frame += 1) {
        await waitStory(page, { frame, reducedMotion: true, playing: false });
        if (frame === 1) {
          const path = page.locator('.story-sketch.is-visible .stroke').first();
          assert(await path.isVisible(), 'Reduced-motion sketch has no visible stroke');
          assert.equal(await path.evaluate(path => getComputedStyle(path).animationName), 'none', 'Visible SVG stroke animates with reduced motion');
        }
        await holdStory(page, interval * 1.2, { frame, playing: false });
        await layout(page, `${name}-frame-${frame}`);
        if (frame < 2) await page.locator('.story-toggle').click();
      }
      await page.locator('.story-toggle').click();
      await waitStory(page, { frame: 0, playing: false });
      await page.locator('.story-toggle').click();
      await waitStory(page, { frame: 1, playing: false });
      await page.locator('.story-replay').click();
      await holdStory(page, interval * 1.2, { frame: 0, playing: false });
      await unchangedProgress(page, before);
      return { manualFrames: [0, 1, 2], heldPerFrameMs: interval * 1.2, wrapAndReplayManual: true, minimumTargetPx: 48 };
    });
  }
} catch (error) {
  report.checks.push({ name: 'runner-or-setup', status: 'FAIL', rootCause: error.message, stack: error.stack });
} finally {
  for (const context of contexts) await context.close().catch(error => report.checks.push({ name: 'context-cleanup', status: 'FAIL', rootCause: error.message }));
  await browser?.close().catch(error => report.checks.push({ name: 'browser-cleanup', status: 'FAIL', rootCause: error.message }));
  await check('runtime-errors-and-loopback-network', null, async () => {
    assert.deepEqual(report.consoleErrors, [], 'Browser console errors; inspect consoleErrors');
    assert.deepEqual(report.pageErrors, [], 'Uncaught browser exceptions; inspect pageErrors');
    assert.deepEqual(report.network.blockedExternal, [], 'Unexpected external requests');
    assert.deepEqual(report.network.failedRequests, [], 'Unexpected failed requests');
    assert.deepEqual(report.network.httpErrors, [], 'HTTP errors');
    return { consoleErrors: 0, pageErrors: 0, failedRequests: 0, expectedAborts: report.network.expectedAborts.length };
  });
  report.status = report.checks.some(entry => entry.status === 'FAIL') ? 'FAIL' : 'PASS';
  report.durationMs = Math.round(performance.now() - started);
  report.totals = { passed: report.checks.filter(entry => entry.status === 'PASS').length,
    failed: report.checks.filter(entry => entry.status === 'FAIL').length, screenshots: report.screenshots.length };
  await saveReport();
}

console.log(`${report.status}: ${report.totals.passed} passed, ${report.totals.failed} failed; test-results/story-playtest.json`);
for (const failure of report.checks.filter(entry => entry.status === 'FAIL')) console.error(`FAIL ${failure.name}: ${failure.rootCause}`);
if (report.status !== 'PASS') process.exitCode = 1;
