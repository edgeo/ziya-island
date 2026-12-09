import assert from 'node:assert/strict';
import { randomUUID } from 'node:crypto';
import { mkdir, writeFile } from 'node:fs/promises';
import { performance } from 'node:perf_hooks';
import { setTimeout as inputDelay } from 'node:timers/promises';
import { chromium } from 'playwright-core';
import HanziWriter from 'hanzi-writer';

// node scripts/stroke-playtest.mjs [--only=journey,parent,manual,mobile,runtime,loopback] [--report=stroke-child-journey.json]
// Parent/manual checks run the fresh journey first. --only also accepts check-name prefixes within a group.
const origin = 'http://127.0.0.1:54744';
const resultsDir = new URL('../test-results/', import.meta.url);
const selectedChecks = (process.argv.find((argument) => argument.startsWith('--only='))?.slice(7) || '').split(',').filter(Boolean);
if (process.argv.includes('--core')) selectedChecks.push('journey', 'mobile', 'runtime', 'loopback');
const groups = ['journey', 'parent', 'manual', 'mobile', 'runtime', 'loopback'];
assert(selectedChecks.every(selected => groups.some(group => selected.startsWith(group) || group.startsWith(selected))), 'Unknown --only group; see the command at the top of this file');
const wants = (group) => !selectedChecks.length || selectedChecks.some(selected => selected.startsWith(group) || group.startsWith(selected));
const reportName = process.argv.find((argument) => argument.startsWith('--report='))?.slice(9) || 'stroke-playtest.json';
assert.match(reportName, /^stroke-[a-z0-9-]+\.json$/);
const started = performance.now();
const summary = {
  status: 'RUNNING',
  startedAt: new Date().toISOString(),
  preview: origin,
  input: 'Fresh saves and isolated playtest identities per context; native Playwright mouse / CDP touch; snapshots and localStorage are read only',
  selectedGroups: selectedChecks.length ? selectedChecks : groups,
  checks: [],
  recognitions: [],
  geometry: [],
  layouts: [],
  screenshots: [],
  network: { blockedExternal: [], failedRequests: [], expectedAborts: [], httpErrors: [] },
  consoleErrors: [],
  consoleWarnings: [],
  pageErrors: [],
  lifecycle: [],
  untested: ['Physical touch device', 'External model API', 'Legacy save migration'],
};

await mkdir(resultsDir, { recursive: true });
const saveSummary = () => writeFile(new URL(reportName, resultsDir), `${JSON.stringify(summary, null, 2)}\n`);
const snapshot = (page) => page.evaluate(() => window.__OHMYGAME_PLAYTEST__.snapshot());
const stored = (page) => page.evaluate(() => JSON.parse(localStorage.getItem('ziya-island:v1')));
const isLoopback = (url) => ['127.0.0.1', 'localhost', '[::1]'].includes(new URL(url).hostname);
const isHmr = (text) => /\[vite\]|@vite\/client|__vite_ping|vite.*websocket/i.test(text);
const filePath = (name) => new URL(name, resultsDir).pathname.replace(/^\/([A-Za-z]:)/, '$1');

async function frames(page) {
  await page.evaluate(() => new Promise((resolve) => requestAnimationFrame(() => requestAnimationFrame(resolve))));
}

async function waitState(page, char, phase, completedStrokes) {
  await page.waitForFunction(({ char, phase, completedStrokes }) => {
    const state = window.__OHMYGAME_PLAYTEST__?.snapshot();
    const stroke = state?.strokePractice;
    return state?.currentChar === char && stroke?.char === char && stroke.phase === phase && stroke.totalStrokes > 0
      && (completedStrokes === undefined || stroke.completedStrokes === completedStrokes);
  }, { char, phase, completedStrokes }, { timeout: 20_000 });
  return snapshot(page);
}

async function waitView(page, view, fields = {}) {
  await page.waitForFunction(({ view, fields }) => {
    const state = window.__OHMYGAME_PLAYTEST__?.snapshot();
    return state?.view === view && Object.entries(fields).every(([key, value]) => state[key] === value);
  }, { view, fields });
  return snapshot(page);
}

async function stableBoard(page) {
  await page.evaluate(() => new Promise((resolve, reject) => {
    const started = performance.now();
    let previous;
    let stableFrames = 0;
    function check() {
      const svg = document.querySelector('.stroke-writer-target > svg');
      if (!svg) return reject(new Error('Writing SVG is missing'));
      const rect = svg.getBoundingClientRect();
      const current = [rect.left, rect.top, rect.width, rect.height, window.scrollY];
      stableFrames = previous && current.every((value, index) => Math.abs(value - previous[index]) < 0.2)
        ? stableFrames + 1 : 0;
      previous = current;
      if (stableFrames >= 10 && performance.now() - started >= 250) return resolve();
      if (performance.now() - started > 5_000) return reject(new Error('Board keeps moving after click/scroll'));
      requestAnimationFrame(check);
    }
    check();
  }));
}

async function geometry(page, device) {
  await page.locator('.stroke-board').scrollIntoViewIfNeeded();
  await stableBoard(page);
  const box = await page.locator('.stroke-writer-target > svg').evaluate((svg) => {
    const rect = svg.getBoundingClientRect();
    return {
      left: rect.left, top: rect.top, width: rect.width, height: rect.height,
      svgWidth: Number(svg.getAttribute('width')), svgHeight: Number(svg.getAttribute('height')),
      viewportWidth: window.innerWidth, viewportHeight: window.innerHeight,
    };
  });
  assert(box.width > 0 && box.svgWidth > 0, 'SVG has no drawable area');
  assert(box.top >= -1 && box.top + box.height <= box.viewportHeight + 1, 'Board is outside viewport');
  const padding = Math.round(box.svgWidth * 0.075);
  const transform = HanziWriter.getScalingTransform(box.svgWidth, box.svgHeight, padding);
  if (!summary.geometry.some((entry) => entry.device === device && entry.svgWidth === box.svgWidth)) {
    summary.geometry.push({ device, ...box, padding, transform });
  }
  return {
    box,
    map: ([x, y]) => ({
      x: box.left + (transform.x + x * transform.scale) * box.width / box.svgWidth,
      y: box.top + (box.svgHeight - transform.y - y * transform.scale) * box.height / box.svgHeight,
    }),
  };
}

async function strokeData(page, char) {
  return page.evaluate(async (char) => {
    const response = await fetch(`/strokes/${encodeURIComponent(char)}.json`);
    if (!response.ok) throw new Error(`Local stroke data ${char}: HTTP ${response.status}`);
    return response.json();
  }, char);
}

function interpolate(points) {
  const sampled = [points[0]];
  for (let index = 1; index < points.length; index += 1) {
    const from = points[index - 1];
    const to = points[index];
    const steps = Math.max(1, Math.ceil(Math.hypot(to.x - from.x, to.y - from.y) / 5));
    for (let step = 1; step <= steps; step += 1) {
      sampled.push({ x: from.x + (to.x - from.x) * step / steps, y: from.y + (to.y - from.y) * step / steps });
    }
  }
  return sampled;
}

async function nativePath(page, points, { cdp, beforeLift } = {}) {
  const sampled = interpolate(points);
  const touch = (point) => [{ x: point.x, y: point.y, id: 1, radiusX: 4, radiusY: 4, force: 0.8 }];
  if (cdp) await cdp.send('Input.dispatchTouchEvent', { type: 'touchStart', touchPoints: touch(sampled[0]) });
  else {
    await page.mouse.move(sampled[0].x, sampled[0].y);
    await page.mouse.down();
  }
  try {
    for (const point of sampled.slice(1)) {
      await inputDelay(20);
      if (cdp) await cdp.send('Input.dispatchTouchEvent', { type: 'touchMove', touchPoints: touch(point) });
      else await page.mouse.move(point.x, point.y);
    }
    await inputDelay(20);
    await beforeLift?.();
  } finally {
    if (cdp) await cdp.send('Input.dispatchTouchEvent', { type: 'touchEnd', touchPoints: [] });
    else await page.mouse.up();
  }
  await frames(page);
  return sampled.length;
}

async function drawStroke(page, char, index, { device = 'desktop', cdp, attempt = 'primary' } = {}) {
  const before = await waitState(page, char, 'tracing', index);
  const data = await strokeData(page, char);
  const { map } = await geometry(page, device);
  const began = performance.now();
  const samples = await nativePath(page, data.medians[index].map(map), {
    cdp,
    beforeLift: async () => {
      const during = await snapshot(page);
      assert.equal(during.strokePractice.completedStrokes, index, `${char} counted before pen-up`);
      assert.deepEqual(during.traced, before.traced, `${char} completed before pen-up`);
    },
  });
  const phase = index + 1 === data.strokes.length ? 'complete' : 'tracing';
  const after = await waitState(page, char, phase, index + 1);
  assert.equal(await page.locator('.stroke-progress').getAttribute('value'), String(index + 1));
  if (phase !== 'complete') assert.deepEqual(after.traced, before.traced, `${char} completed too early`);
  else assert.equal(after.traced.filter((value) => value === char).length, 1, `${char} must be recorded once`);
  summary.recognitions.push({
    device, char, attempt, stroke: index + 1, beforeLift: index, afterLift: index + 1,
    samples, intervalMs: 20, input: cdp ? 'CDP touchStart/Move/End' : 'mouse.move/down/up',
    elapsedMs: Math.round(performance.now() - began), phase,
  });
  return after;
}

async function press(locator, mobile = false) {
  if (mobile) await locator.tap();
  else await locator.click();
}

async function demo(page, char, { mobile = false, waitForTracing = true } = {}) {
  const before = await snapshot(page);
  const label = before.strokePractice.phase === 'ready' ? '开始跟写' : '重看演示';
  await press(page.getByRole('button', { name: label, exact: true }), mobile);
  await waitState(page, char, 'demo', 0);
  await stableBoard(page);
  assert.deepEqual((await snapshot(page)).traced, before.traced, 'Demo recorded a traced character');
  if (waitForTracing) {
    await waitState(page, char, 'tracing', 0);
    assert.deepEqual((await snapshot(page)).traced, before.traced, 'Demo completion recorded tracing');
    await stableBoard(page);
  }
}

async function writingStep(page, char, mobile = false) {
  await waitView(page, 'learn', { currentChar: char, lessonStep: 'read' });
  assert.equal(await page.locator('.stroke-practice').count(), 0, 'Writing bypassed the reading step');
  await press(page.getByRole('button', { name: '认识啦，去找字', exact: true }), mobile);
  const recognize = await waitView(page, 'learn', { currentChar: char, lessonStep: 'recognize', solved: false });
  await press(page.getByTestId(`answer-${recognize.answer}`), mobile);
  await press(page.getByTestId('check-answer'), mobile);
  await waitView(page, 'learn', { currentChar: char, lessonStep: 'recognize', solved: true });
  await press(page.getByRole('button', { name: '送进词语', exact: true }), mobile);
  const word = await waitView(page, 'learn', { currentChar: char, lessonStep: 'word', solved: false });
  await press(page.getByTestId(`answer-${word.answer}`), mobile);
  await press(page.getByTestId('check-answer'), mobile);
  await waitView(page, 'learn', { currentChar: char, lessonStep: 'word', solved: true });
  await press(page.getByRole('button', { name: '去写一写', exact: true }), mobile);
  return waitState(page, char, 'ready', 0);
}

async function exitToHome(page) {
  const state = await snapshot(page);
  if (state.view === 'home') return waitView(page, 'home');
  if (state.view === 'reward') await page.getByRole('button', { name: '回到地图', exact: true }).click();
  else {
    await page.getByRole('button', { name: '返回首页', exact: true }).click();
    await page.getByRole('dialog').waitFor({ state: 'visible' });
    await page.getByRole('button', { name: '回到地图，休息一下', exact: true }).click();
  }
  return waitView(page, 'home');
}

async function screenshot(page, name, element = false) {
  if (element) await page.locator('.stroke-practice').screenshot({ path: filePath(name), animations: 'disabled' });
  else await page.screenshot({ path: filePath(name), animations: 'disabled' });
  summary.screenshots.push(`test-results/${name}`);
}

async function check(name, reproduction, page, action) {
  const began = performance.now();
  try {
    const detail = await action();
    summary.checks.push({ name, status: 'PASS', elapsedMs: Math.round(performance.now() - began), ...detail });
    await saveSummary();
    return true;
  } catch (error) {
    const failure = { name, status: 'FAIL', rootCause: error.message, reproduction, stack: error.stack };
    if (page && !page.isClosed()) {
      failure.snapshot = await snapshot(page).catch(() => null);
      failure.feedback = await page.locator('.stroke-feedback').allTextContents().catch(() => []);
      await screenshot(page, `stroke-failure-${summary.checks.length + 1}.png`).catch(() => {});
    }
    summary.checks.push(failure);
    await saveSummary();
    return false;
  }
}

async function makeContext(browser, device, viewport = device === 'mobile' ? { width: 390, height: 844 } : { width: 1440, height: 1000 }) {
  const mobile = device === 'mobile';
  const context = await browser.newContext({
    viewport, isMobile: mobile, hasTouch: mobile, deviceScaleFactor: 1,
    locale: 'zh-CN', serviceWorkers: 'block',
  });
  context.setDefaultTimeout(20_000);
  await context.route('**/*', async (route) => {
    const url = route.request().url();
    if (isLoopback(url)) return route.continue();
    summary.network.blockedExternal.push({ device, url });
    return route.abort('blockedbyclient');
  });
  await context.routeWebSocket('**/*', (route) => {
    if (isLoopback(route.url())) route.connectToServer();
    else {
      summary.network.blockedExternal.push({ device, url: route.url() });
      route.close({ code: 1008, reason: 'Offline playtest: loopback only' });
    }
  });
  context.on('requestfailed', (request) => {
    const entry = { device, url: request.url(), error: request.failure()?.errorText };
    if (isHmr(entry.url)) return;
    if (/ERR_ABORTED/.test(entry.error) && /\/strokes\/.*\.json|\/__ohmygame_preview_bridge__\.js/.test(entry.url)) summary.network.expectedAborts.push(entry);
    else summary.network.failedRequests.push(entry);
  });
  context.on('response', (response) => {
    if (response.status() >= 400 && !isHmr(response.url())) summary.network.httpErrors.push({ device, url: response.url(), status: response.status() });
  });
  const page = await context.newPage();
  page.on('framenavigated', (frame) => {
    if (frame === page.mainFrame()) summary.lifecycle.push({ device, event: 'navigation', url: frame.url(), elapsedMs: Math.round(performance.now() - started) });
  });
  page.on('pageerror', (error) => summary.pageErrors.push({ device, message: error.message }));
  page.on('console', (message) => {
    if (isHmr(message.text())) {
      summary.lifecycle.push({ device, event: 'hmr', message: message.text(), elapsedMs: Math.round(performance.now() - started) });
      return;
    }
    if (message.type() === 'error') summary.consoleErrors.push({ device, message: message.text(), location: message.location() });
    if (message.type() === 'warning') summary.consoleWarnings.push({ device, message: message.text() });
  });
  // Keep each event stream independent of the shared editor client.
  const playtestUrl = new URL(origin);
  playtestUrl.searchParams.set('__ohmygame_client', randomUUID());
  playtestUrl.searchParams.set('__ohmygame_view', 'playtest');
  playtestUrl.searchParams.set('ohmygamePlaytest', '1');
  await page.goto(playtestUrl.href, { waitUntil: 'domcontentloaded' });
  await waitView(page, 'home');
  await page.waitForFunction(() => localStorage.getItem('ziya-island:v1') !== null);
  return { context, page };
}

async function layout(page, stage, device, actions) {
  await page.evaluate(() => window.scrollTo({ top: 0, behavior: 'instant' }));
  await frames(page);
  const size = await page.evaluate(() => ({ width: innerWidth, height: innerHeight, documentWidth: Math.max(document.documentElement.scrollWidth, document.body.scrollWidth) }));
  assert(size.documentWidth <= size.width + 1, `${stage}/${device}: horizontal overflow (${size.documentWidth} > ${size.width})`);
  const buttons = [];
  for (const action of actions) {
    assert(await action.isVisible(), `${stage}/${device}: main action is hidden`);
    const rect = await action.boundingBox();
    const text = (await action.textContent()).trim();
    assert(rect && rect.x >= -1 && rect.y >= -1 && rect.x + rect.width <= size.width + 1 && rect.y + rect.height <= size.height + 1,
      `${stage}/${device}: ${text} is outside the initial viewport: ${JSON.stringify(rect)}`);
    buttons.push(text);
  }
  summary.layouts.push({ stage, device, ...size, buttons, horizontalOverflow: false, mainActionsVisible: true });
  await screenshot(page, `stroke-${device}-${stage}.png`);
}

async function captureLayouts(page, stage, actions) {
  const original = page.viewportSize();
  try {
    for (const [device, viewport] of [
      ['desktop', { width: 1440, height: 1000 }],
      ['phone390', { width: 390, height: 844 }],
      ['phone360', { width: 360, height: 740 }],
    ]) {
      await page.setViewportSize(viewport);
      if (stage === 'write') {
        await waitState(page, '日', 'ready', 0);
        await stableBoard(page);
      }
      await layout(page, stage, device, actions);
    }
  } finally {
    await page.setViewportSize(original);
    await page.evaluate(() => window.scrollTo({ top: 0, behavior: 'instant' }));
    await frames(page);
  }
}

async function clickDisabled(page, button) {
  assert(await button.isDisabled());
  await button.scrollIntoViewIfNeeded();
  const rect = await button.boundingBox();
  await page.mouse.click(rect.x + rect.width / 2, rect.y + rect.height / 2);
  await frames(page);
}

async function runJourney(page) {
  if (!await check('journey-home-locks-and-library', 'Fresh home: 日月山 route; try locked review and future 水 in 我的字卡 / 全部.', page, async () => {
    const state = await snapshot(page);
    assert.deepEqual(state.known, []);
    assert.deepEqual(state.traced, []);
    assert.deepEqual(state.batch, ['日', '月', '山']);
    assert.equal(state.nextChar, '日');
    assert.equal(state.stars, 0);
    assert.equal(state.reviewedThrough, 0);
    assert.equal(state.readyForReview, false);
    assert.equal(await page.locator('.stroke-practice').count(), 0);
    assert(await page.getByRole('button', { name: '学习日', exact: true }).isEnabled());
    for (const char of ['月', '山']) assert(await page.getByRole('button', { name: `尚未解锁${char}`, exact: true }).isDisabled());
    await clickDisabled(page, page.getByRole('button', { name: '找字挑战，开宝箱', exact: true }));
    assert.equal((await snapshot(page)).view, 'home', 'Locked review was bypassed');
    await captureLayouts(page, 'home', [page.getByTestId('journey-continue')]);
    await page.getByRole('button', { name: '字卡册', exact: true }).click();
    await waitView(page, 'library');
    assert.equal(await page.locator('.collection-card').count(), 0);
    await page.getByRole('button', { name: '全部汉字', exact: true }).click();
    assert.equal(await page.locator('.collection-card:not([disabled])').count(), 1);
    await page.getByRole('textbox', { name: '搜索字库', exact: true }).fill('水');
    await clickDisabled(page, page.getByRole('button', { name: '尚未解锁水', exact: true }));
    assert.equal((await snapshot(page)).view, 'library', 'Locked future character was opened');
    assert.deepEqual((await snapshot(page)).known, []);
    await page.getByRole('button', { name: '字芽岛首页', exact: true }).click();
    await waitView(page, 'home');
    return { freshSave: true, lockedFuture: '水', reviewBypass: false };
  })) return false;

  if (!await check('journey-read-write-demo-gate', '开始探险 → read 日 → 听音找字 → 送进词语 → 开始跟写; demo input must not count.', page, async () => {
    await page.getByTestId('journey-continue').click();
    await waitView(page, 'learn', { currentChar: '日', lessonStep: 'read' });
    assert.equal(await page.locator('.stroke-practice').count(), 0);
    assert.equal(await page.locator('.know-button').count(), 0);
    await captureLayouts(page, 'read', [page.getByRole('button', { name: '认识啦，去找字', exact: true })]);
    const ready = await writingStep(page, '日');
    assert.equal(ready.strokePractice.totalStrokes, 4);
    assert(await page.locator('.know-button').isDisabled());
    await captureLayouts(page, 'write', [page.getByRole('button', { name: '开始跟写', exact: true }), page.locator('.know-button')]);
    await waitState(page, '日', 'ready', 0);
    await demo(page, '日', { waitForTracing: false });
    const data = await strokeData(page, '日');
    const { map } = await geometry(page, 'desktop');
    await nativePath(page, data.medians[0].map(map));
    await waitState(page, '日', 'tracing', 0);
    const after = await snapshot(page);
    assert.deepEqual(after.traced, []);
    assert.deepEqual(after.known, []);
    assert.equal(after.stars, 0);
    assert(await page.locator('.know-button').isDisabled());
  })) return false;

  if (!await check('journey-tap-scribble-backwards-rejected', 'During 日 tracing, tap, scribble, request a hint, then draw the first median backwards.', page, async () => {
    const data = await strokeData(page, '日');
    let board = await geometry(page, 'desktop');
    await nativePath(page, [board.map(data.medians[0][0])]);
    assert.equal((await snapshot(page)).strokePractice.completedStrokes, 0, 'Tap was accepted');
    const { left, top, width, height } = board.box;
    await nativePath(page, [[0.12, 0.12], [0.85, 0.16], [0.15, 0.37], [0.82, 0.86]]
      .map(([x, y]) => ({ x: left + x * width, y: top + y * height })));
    await page.waitForFunction(() => document.querySelector('.stroke-feedback')?.textContent === '从小圆点开始，顺着箭头慢慢写');
    assert.equal((await snapshot(page)).strokePractice.completedStrokes, 0, 'Scribble was accepted');
    await page.getByRole('button', { name: '提示当前笔', exact: true }).click();
    board = await geometry(page, 'desktop');
    await nativePath(page, [...data.medians[0]].reverse().map(board.map));
    await page.waitForFunction(() => document.querySelector('.stroke-feedback')?.textContent === '从小圆点开始，顺着箭头慢慢写');
    const after = await waitState(page, '日', 'tracing', 0);
    assert.deepEqual(after.traced, []);
    assert.equal(after.stars, 0);
    assert(await page.locator('.know-button').isDisabled());
  })) return false;

  if (!await check('journey-day-four-strokes-reward-once', 'Write four real 日 strokes, submit 我写好啦, then rewarm 日 and submit again.', page, async () => {
    for (let index = 0; index < 4; index += 1) await drawStroke(page, '日', index);
    const written = await snapshot(page);
    assert.deepEqual(written.traced, ['日']);
    assert.deepEqual(written.known, []);
    assert.equal(written.stars, 0);
    assert.equal((await page.locator('.know-button').textContent()).trim(), '我写好啦');
    await page.locator('.know-button').click();
    await page.waitForFunction(() => window.__OHMYGAME_PLAYTEST__.snapshot().learnedCount === 1);
    const reward = await snapshot(page);
    assert.equal(reward.stars, 1, 'Completion awarded extra stars');
    assert.deepEqual(reward.known, ['日']);
    assert(reward.view === 'reward' || reward.view === 'learn' && reward.currentChar === '月' && reward.lessonStep === 'read');
    await page.getByRole('button', { name: '回到地图', exact: true }).click();
    await waitView(page, 'home');
    await page.getByRole('button', { name: '重温日', exact: true }).click();
    await writingStep(page, '日');
    assert(await page.locator('.know-button').isDisabled(), 'Old tracing record skipped this round of handwriting');
    await demo(page, '日');
    for (let index = 0; index < 4; index += 1) await drawStroke(page, '日', index);
    assert(await page.locator('.know-button').isEnabled());
    await page.locator('.know-button').click();
    const replay = await waitView(page, 'reward', { currentChar: '日' });
    assert.equal(replay.stars, 1, 'Repeated completion awarded extra stars');
    assert.deepEqual(replay.known, ['日']);
    await screenshot(page, 'stroke-desktop-reward.png');
    return { strokes: 4, stars: 1, duplicateCompletionCredit: 0 };
  })) return false;

  if (!await check('journey-save-reload-resume', 'Reload after learning only 日; home must resume at 月 and keep 山/review locked.', page, async () => {
    await page.waitForFunction(() => JSON.parse(localStorage.getItem('ziya-island:v1')).progress.known.length === 1);
    const before = (await stored(page)).progress;
    await page.reload({ waitUntil: 'domcontentloaded' });
    const after = await waitView(page, 'home');
    assert.deepEqual(after.known, ['日']);
    assert.deepEqual(after.traced, ['日']);
    assert.equal(after.stars, 1);
    assert.equal(after.reviewedThrough, 0);
    assert.equal(after.nextChar, '月');
    assert.deepEqual((await stored(page)).progress, before);
    assert(await page.getByRole('button', { name: '学习月', exact: true }).isEnabled());
    assert(await page.getByRole('button', { name: '尚未解锁山', exact: true }).isDisabled());
    assert(await page.getByRole('button', { name: '找字挑战，开宝箱', exact: true }).isDisabled());
    return { savedKnown: after.known, savedTraced: after.traced, resumeAt: after.nextChar };
  })) return false;

  for (const [char, strokes, stars, label] of [['月', 4, 2, '学习月'], ['山', 3, 3, '认识下一个字']]) {
    if (!await check(`journey-${char}-real-strokes`, `Use ${label}, read ${char}, then demo and trace all ${strokes} strokes.`, page, async () => {
      await page.getByRole('button', { name: label, exact: true }).click();
      const ready = await writingStep(page, char);
      assert.equal(ready.strokePractice.totalStrokes, strokes);
      assert(await page.locator('.know-button').isDisabled());
      await demo(page, char);
      for (let index = 0; index < strokes; index += 1) await drawStroke(page, char, index);
      assert.equal((await snapshot(page)).stars, stars - 1, 'Tracing awarded stars before confirmation');
      await page.locator('.know-button').click();
      const reward = await waitView(page, 'reward', { currentChar: char });
      assert.equal(reward.stars, stars);
      assert.equal(reward.learnedCount, stars);
      assert.equal(reward.reviewedThrough, 0);
      assert.equal(reward.readyForReview, char === '山');
      return { char, strokes, stars };
    })) return false;
  }

  if (!await check('journey-review-learned-only-help-retry', 'Three questions target 日月山 only; wrong answers/help cost no stars and correct answers award once.', page, async () => {
    await page.getByRole('button', { name: '找一找，开宝箱', exact: true }).click();
    await waitView(page, 'review', { questionIndex: 0, solved: false });
    await captureLayouts(page, 'review', [page.getByTestId('check-answer'), page.getByRole('button', { name: '帮帮我', exact: true })]);
    const answers = [];
    const questions = [];
    for (let index = 0; index < 3; index += 1) {
      const question = await waitView(page, 'review', { questionIndex: index, solved: false });
      assert.deepEqual(question.known, ['日', '月', '山']);
      assert(question.known.includes(question.answer));
      assert.equal(question.options.length, 3);
      assert.equal(new Set(question.options).size, 3);
      assert.deepEqual([...question.options].sort(), [...question.known].sort());
      assert(question.options.every(char => question.traced.includes(char)));
      assert.equal(await page.locator('.choice-option').count(), 3);
      assert.equal(await page.locator('.question-progress > span').count(), 3);
      assert.equal(question.stars, 3 + index);
      assert.equal(question.reviewedThrough, 0);
      assert(await page.getByTestId('check-answer').isDisabled());
      answers.push(question.answer);
      questions.push({ answer: question.answer, options: question.options, kind: question.kind });
      if (index === 0) {
        const wrong = question.options.find(char => char !== question.answer);
        await page.getByTestId(`answer-${wrong}`).click();
        await page.getByTestId('check-answer').click();
        await page.waitForFunction(wrong => window.__OHMYGAME_PLAYTEST__.snapshot().wrongChoices.includes(wrong), wrong);
        await clickDisabled(page, page.getByTestId(`answer-${wrong}`));
        assert.equal((await snapshot(page)).stars, 3);
        assert.equal((await snapshot(page)).solved, false);
        assert(await page.getByTestId('check-answer').isDisabled());
        await page.getByRole('button', { name: '帮帮我', exact: true }).click();
        await page.waitForFunction(() => window.__OHMYGAME_PLAYTEST__.snapshot().showHint);
        assert(await page.locator('.choice-hint-panel').isVisible());
        assert.equal((await snapshot(page)).stars, 3, 'Hint deducted stars');
      }
      await page.getByTestId(`answer-${question.answer}`).click();
      await page.getByTestId('check-answer').click();
      const solved = await waitView(page, 'review', { questionIndex: index, solved: true });
      assert.equal(solved.stars, 4 + index, 'Correct answer must award exactly one star');
      assert.equal(await page.locator('.choice-option:not([disabled])').count(), 0);
      if (index < 2) await page.getByRole('button', { name: '下一题', exact: true }).click();
      else await page.getByRole('button', { name: '去开宝箱', exact: true }).click();
    }
    assert.deepEqual(answers.sort(), ['日', '月', '山'].sort());
    return { questions, stars: 6, wrongAnswerPenalty: 0, hintPenalty: 0 };
  })) return false;

  return check('journey-treasure-and-continue-water', 'Finish review once, open the treasure, receive one flower, then continue to read 水.', page, async () => {
    const treasure = await waitView(page, 'treasure', { treasureOpen: false });
    assert.equal(treasure.reviewedThrough, 0, 'Station advanced before the treasure was opened');
    assert.equal(treasure.stars, 6);
    assert(await page.getByRole('button', { name: '继续探险', exact: true }).isDisabled());
    await captureLayouts(page, 'treasure', [page.getByRole('button', { name: '打开宝箱', exact: true }), page.getByRole('button', { name: '继续探险', exact: true })]);
    await page.getByRole('button', { name: '打开宝箱', exact: true }).click();
    const opened = await waitView(page, 'treasure', { treasureOpen: true });
    assert.equal(opened.stars, 6);
    assert.equal(opened.reviewedThrough, 3);
    assert.equal(await page.locator('.flower-prize').count(), 1);
    assert(await page.getByRole('button', { name: '已经获得小花', exact: true }).isDisabled());
    await screenshot(page, 'stroke-desktop-flower.png');
    await page.getByRole('button', { name: '继续探险', exact: true }).click();
    const next = await waitView(page, 'learn', { currentChar: '水', lessonStep: 'read' });
    assert.equal(next.stars, 6);
    assert.equal(next.reviewedThrough, 3);
    assert.deepEqual(next.known, ['日', '月', '山']);
    assert.equal((await stored(page)).progress.reviewedThrough, 3);
    return { reviewedThrough: 3, stars: 6, flowerCount: 1, nextChar: '水' };
  });
}

async function openParent(page, writing = true) {
  await page.getByRole('button', { name: '家长入口', exact: true }).click();
  await page.getByRole('dialog', { name: '家长字库审核' }).waitFor({ state: 'visible' });
  await page.waitForFunction(() => window.__OHMYGAME_PLAYTEST__.snapshot().parentOpen);
  if (writing) {
    await page.waitForFunction(() => document.querySelector('.stroke-board')?.getAttribute('aria-disabled') === 'true'
      && document.querySelector('.stroke-progress')?.value === 0);
    assert.equal(await page.locator('.stroke-controls button:not([disabled])').count(), 0);
  }
}

async function closeParent(page, writing = true) {
  await page.getByRole('button', { name: '关闭家长字库审核', exact: true }).click();
  await page.waitForFunction(() => !window.__OHMYGAME_PLAYTEST__.snapshot().parentOpen);
  if (writing) await waitState(page, '水', 'ready', 0);
}

async function assertPausedFor(page, milliseconds, traced) {
  await page.evaluate(({ milliseconds, traced }) => new Promise((resolve, reject) => {
    const began = performance.now();
    function check() {
      const state = window.__OHMYGAME_PLAYTEST__?.snapshot();
      if (!state?.parentOpen || JSON.stringify(state.traced) !== JSON.stringify(traced)
        || document.querySelector('.stroke-progress')?.value !== 0
        || document.querySelector('.stroke-board')?.getAttribute('aria-disabled') !== 'true'
        || document.querySelector('.stroke-controls button:not([disabled])')) {
        return reject(new Error('Parent dialog allowed progress or an old callback to finish'));
      }
      if (performance.now() - began >= milliseconds) return resolve();
      requestAnimationFrame(check);
    }
    check();
  }), { milliseconds, traced });
}

async function parentCheck(page) {
  return check('parent-pause-tracing-and-demo', 'Interrupt partial 水 and a fresh demo with 家长入口; wait past old callbacks, close, and start from ready/0.', page, async () => {
    await writingStep(page, '水');
    await demo(page, '水');
    await drawStroke(page, '水', 0, { attempt: 'before-parent' });
    const traced = (await snapshot(page)).traced;
    await geometry(page, 'desktop');
    // Never scroll/measure the board behind the modal: its controls must remain inactive.
    await openParent(page);
    await assertPausedFor(page, 400, traced);
    await closeParent(page);
    await demo(page, '水', { waitForTracing: false });
    await openParent(page);
    await assertPausedFor(page, 12_000, traced);
    await closeParent(page);
    await demo(page, '水');
    await drawStroke(page, '水', 0, { attempt: 'after-parent' });
    const after = await snapshot(page);
    assert.deepEqual(after.traced, traced);
    assert(!after.known.includes('水'));
    assert.equal(after.stars, 6);
    return { partialProgressReset: true, pausedInvariantDurationMs: 12_000, writableAfterExit: true };
  });
}

async function manualCheck(page) {
  return check('manual-spring-approved-locked-at-end', 'Manually approve 春 without model credentials; it must append to the route and remain locked in 全部字卡.', page, async () => {
    const count = (await snapshot(page)).dictionaryCount;
    const writing = await page.locator('.stroke-practice').count() > 0;
    await openParent(page, writing);
    const dialog = page.getByRole('dialog', { name: '家长字库审核' });
    await dialog.getByRole('tab', { name: '手工添加', exact: true }).click();
    const form = dialog.getByRole('tabpanel', { name: '手工添加', exact: true });
    await form.getByLabel('汉字', { exact: true }).fill('春');
    await form.getByLabel('带调拼音', { exact: true }).fill('chūn');
    await form.getByLabel(/常用词/).fill('春天，春风');
    await form.getByLabel('适龄释义', { exact: true }).fill('一年中天气渐渐变暖、花草开始生长的季节。');
    await form.getByRole('button', { name: '加入待审区', exact: true }).click();
    await page.waitForFunction(() => window.__OHMYGAME_PLAYTEST__.snapshot().pendingCount === 1);
    assert.equal((await snapshot(page)).dictionaryCount, count);
    await dialog.getByRole('checkbox', { name: '选择“春”加入字库', exact: true }).check();
    await dialog.getByRole('button', { name: /确认内容适龄，加入字库/ }).click();
    await page.waitForFunction(count => window.__OHMYGAME_PLAYTEST__.snapshot().dictionaryCount === count + 1, count);
    await closeParent(page, writing);
    await exitToHome(page);
    await waitView(page, 'home');
    await page.getByRole('button', { name: '字卡册', exact: true }).click();
    await waitView(page, 'library');
    await page.getByRole('button', { name: '全部汉字', exact: true }).click();
    assert.equal(await page.locator('.collection-card').last().getAttribute('aria-label'), '尚未解锁春');
    await page.getByRole('textbox', { name: '搜索字库', exact: true }).fill('春');
    await clickDisabled(page, page.getByRole('button', { name: '尚未解锁春', exact: true }));
    const after = await snapshot(page);
    assert.equal(after.view, 'library');
    assert.equal(after.dictionaryCount, count + 1);
    assert.deepEqual(after.known, ['日', '月', '山']);
    assert.equal(after.nextChar, '水');
    const data = await strokeData(page, '春');
    assert.equal(data.strokes.length, 9);
    assert.equal(data.medians.length, 9);
    return { appendedChar: '春', locked: true, localStrokes: 9, modelCredentialsUsed: false };
  });
}

async function mobileCore(browser, contexts) {
  const mobile = await makeContext(browser, 'mobile');
  contexts.push(mobile.context);
  await check('mobile-fresh-day-four-real-touch-strokes', 'Fresh 390×844 mobile context; home → read 日 → write → demo → four CDP touch strokes → reward.', mobile.page, async () => {
    const page = mobile.page;
    const initial = await snapshot(page);
    assert.deepEqual(initial.known, []);
    assert.deepEqual(initial.traced, []);
    assert.equal(initial.stars, 0);
    assert.deepEqual((await stored(page)).progress.known, []);
    assert(await page.evaluate(() => navigator.maxTouchPoints > 0));
    await layout(page, 'home', 'mobile390', [page.getByTestId('journey-continue')]);
    await press(page.getByTestId('journey-continue'), true);
    await waitView(page, 'learn', { currentChar: '日', lessonStep: 'read' });
    await layout(page, 'read', 'mobile390', [page.getByRole('button', { name: '认识啦，去找字', exact: true })]);
    await writingStep(page, '日', true);
    await layout(page, 'write', 'mobile390', [page.getByRole('button', { name: '开始跟写', exact: true }), page.locator('.know-button')]);
    await demo(page, '日', { mobile: true });
    const cdp = await mobile.context.newCDPSession(page);
    try {
      for (let index = 0; index < 4; index += 1) await drawStroke(page, '日', index, { device: 'mobile', cdp });
    } finally {
      await cdp.detach();
    }
    assert.deepEqual((await snapshot(page)).traced, ['日']);
    assert.deepEqual((await snapshot(page)).known, []);
    assert(await page.locator('.know-button').isEnabled());
    await layout(page, 'complete', 'mobile390', [page.locator('.know-button')]);
    await press(page.locator('.know-button'), true);
    const reward = await waitView(page, 'reward', { currentChar: '日' });
    assert.deepEqual(reward.known, ['日']);
    assert.equal(reward.stars, 1);
    return { viewport: '390x844', freshSave: true, seeded: false, hasTouch: true, progressAfterEachLift: [1, 2, 3, 4] };
  });
  const narrow = await makeContext(browser, 'mobile', { width: 360, height: 740 });
  contexts.push(narrow.context);
  await check('mobile-360-home-read-write-layout', 'Fresh 360×740 mobile context; verify home, read, and write CTAs without horizontal scrolling.', narrow.page, async () => {
    const page = narrow.page;
    await layout(page, 'home', 'mobile360', [page.getByTestId('journey-continue')]);
    await press(page.getByTestId('journey-continue'), true);
    await waitView(page, 'learn', { currentChar: '日', lessonStep: 'read' });
    await layout(page, 'read', 'mobile360', [page.getByRole('button', { name: '认识啦，去找字', exact: true })]);
    await writingStep(page, '日', true);
    await layout(page, 'write', 'mobile360', [page.getByRole('button', { name: '开始跟写', exact: true }), page.locator('.know-button')]);
    return { viewport: '360x740', mainActionsVisible: true, horizontalOverflow: false };
  });
}

async function practiceCore(browser, contexts) {
  const practice = await makeContext(browser, 'desktop');
  contexts.push(practice.context);
  await check('practice-daily-library-garden', 'Seed 日月山 as learned; check the daily goal, finish a practice round, open a card detail, and replay a garden station.', practice.page, async () => {
    const page = practice.page;
    await page.evaluate(() => {
      const state = JSON.parse(localStorage.getItem('ziya-island:v1'));
      const now = new Date();
      const date = `${String(now.getFullYear()).padStart(4, '0')}-${String(now.getMonth() + 1).padStart(2, '0')}-${String(now.getDate()).padStart(2, '0')}`;
      state.progress.known = ['日', '月', '山'];
      state.progress.traced = ['日', '月', '山'];
      state.progress.stars = 6;
      state.progress.reviewedThrough = 3;
      state.progress.activity = { date, characters: ['日', '月', '山'], streak: 1 };
      state.progress.lastChar = '水';
      localStorage.setItem('ziya-island:v1', JSON.stringify(state));
    });
    await page.reload({ waitUntil: 'domcontentloaded' });
    const home = await waitView(page, 'home');
    assert.equal(home.dailyPractice.count, 3);
    assert.equal(home.dailyPractice.streak, 1);
    assert.equal(await page.getByRole('button', { name: '学习水', exact: true }).isEnabled(), true);

    await page.getByRole('button', { name: '练一练', exact: true }).click();
    await waitView(page, 'practice');
    const practiceStart = await snapshot(page);
    assert.equal(practiceStart.learnedCount, 3);
    await page.getByRole('button', { name: /听音找朋友/ }).click();
    await waitView(page, 'review', { reviewType: 'practice' });
    for (let index = 0; index < 3; index += 1) {
      const question = await waitView(page, 'review', { questionIndex: index, solved: false });
      await page.getByTestId(`answer-${question.answer}`).click();
      await page.getByTestId('check-answer').click();
      await waitView(page, 'review', { questionIndex: index, solved: true });
      if (index < 2) await page.getByRole('button', { name: '下一题', exact: true }).click();
      else await page.getByRole('button', { name: '看看收获', exact: true }).click();
    }
    const practiceTreasure = await waitView(page, 'treasure', { reviewType: 'practice', treasureOpen: true });
    assert.equal(practiceTreasure.missedChars.length, 0);
    await page.getByRole('button', { name: '回到练习小屋', exact: true }).click();
    await waitView(page, 'practice');

    await page.getByRole('button', { name: '字卡册', exact: true }).click();
    await waitView(page, 'library');
    assert.equal(await page.locator('.collection-card').count(), 3);
    await page.getByRole('textbox', { name: '搜索字库', exact: true }).fill('日');
    await page.getByRole('button', { name: '查看日', exact: true }).click();
    const detail = page.getByRole('dialog');
    await detail.waitFor({ state: 'visible' });
    assert.match(await detail.textContent(), /天上发光发热的太阳/);
    await detail.getByRole('button', { name: '再玩一次', exact: true }).click();
    await waitView(page, 'learn', { currentChar: '日', lessonStep: 'read' });
    await exitToHome(page);

    await page.getByRole('button', { name: '小花园', exact: true }).click();
    await waitView(page, 'garden');
    assert.equal(await page.locator('.growth-plot.bloomed').count(), 1);
    await page.locator('.growth-plot.bloomed').click();
    await waitView(page, 'review', { reviewType: 'station' });
    await exitToHome(page);
    return { dailyGoal: 3, practiceQuestions: 3, cards: 3, gardenFlowers: 1 };
  });
}

let browser;
const contexts = [];
try {
  browser = await chromium.launch({
    executablePath: 'C:\\Program Files\\Google\\Chrome\\Application\\chrome.exe',
    headless: true,
    args: ['--disable-background-networking', '--disable-component-update', '--no-first-run'],
  });
  if (wants('journey') || wants('parent') || wants('manual')) {
    const desktop = await makeContext(browser, 'desktop');
    contexts.push(desktop.context);
    const journeyPassed = await runJourney(desktop.page);
    const parentPassed = journeyPassed && (!wants('parent') || await parentCheck(desktop.page));
    if (parentPassed && wants('manual')) await manualCheck(desktop.page);
    if (wants('journey')) await practiceCore(browser, contexts);
  } else if (!wants('mobile')) {
    const desktop = await makeContext(browser, 'desktop');
    contexts.push(desktop.context);
  }
  if (wants('mobile')) await mobileCore(browser, contexts);
} catch (error) {
  summary.checks.push({ name: 'browser-setup-or-runner', status: 'FAIL', rootCause: error.message, stack: error.stack });
} finally {
  for (const context of contexts) await context.close().catch((error) => {
    summary.checks.push({ name: 'context-cleanup', status: 'FAIL', rootCause: error.message });
  });
  await browser?.close().catch((error) => {
    summary.checks.push({ name: 'browser-cleanup', status: 'FAIL', rootCause: error.message });
  });
  if (wants('runtime')) await check('runtime-console-and-page-errors', 'Inspect browser console errors and uncaught exceptions separately from request failures.', null, async () => {
    assert.equal(summary.consoleErrors.length, 0, summary.consoleErrors.map(({ message, location }) => `${message} (${location.url})`).join('; '));
    assert.deepEqual(summary.pageErrors, [], 'Uncaught browser exception');
    return { consoleErrors: 0, pageErrors: 0 };
  });
  if (wants('loopback')) await check('loopback-local-requests', 'Use only the existing preview and local resources; expected canceled stroke loads are reported separately.', null, async () => {
    assert.deepEqual(summary.network.blockedExternal, [], 'Application attempted external resources');
    assert.deepEqual(summary.network.failedRequests, [], 'Unexpected failed request');
    assert.equal(summary.network.httpErrors.length, 0, summary.network.httpErrors.map(({ status, url }) => `HTTP ${status}: ${url}`).join('; '));
    return { externalRequests: 0, failedRequests: 0, expectedAborts: summary.network.expectedAborts.length };
  });
  summary.status = summary.checks.some(check => check.status === 'FAIL') ? 'FAIL' : 'PASS';
  summary.durationMs = Math.round(performance.now() - started);
  summary.totals = {
    passed: summary.checks.filter(check => check.status === 'PASS').length,
    failed: summary.checks.filter(check => check.status === 'FAIL').length,
    correctStrokes: summary.recognitions.length,
    completedCharacters: summary.recognitions.filter(stroke => stroke.phase === 'complete').map(({ device, char }) => ({ device, char })),
  };
  await saveSummary();
}

if (summary.status === 'PASS') console.log(`PASS ${summary.totals.passed} checks; ${summary.totals.correctStrokes} real strokes; completed ${summary.totals.completedCharacters.map(({ device, char }) => `${device} ${char}`).join(', ') || 'targeted checks only'}.`);
else {
  for (const failure of summary.checks.filter(check => check.status === 'FAIL')) console.error(`FAIL ${failure.name}: ${failure.rootCause}`);
  process.exitCode = 1;
}
