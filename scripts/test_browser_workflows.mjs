#!/usr/bin/env node
// Cross-screen checks of the production build in a real headless browser. No dependencies beyond Node 22+.
//
//   ./gradlew :web:jsBrowserProductionWebpack
//   CHROME_BIN=/usr/bin/chromium node scripts/test_browser_workflows.mjs
//
// Uses its own server port and a throwaway browser profile, so no real saves are touched.
// BACKEND_URL (default http://127.0.0.1:8181) is proxied for the hint checks, which are skipped if it is down.
// SCREENSHOT_DIR, if set, receives one screenshot per viewport and theme.
import { spawn } from 'node:child_process';
import { createServer } from 'node:http';
import { existsSync, mkdirSync, mkdtempSync, readFileSync, rmSync, statSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { dirname, extname, join, normalize } from 'node:path';
import { fileURLToPath } from 'node:url';
import assert from 'node:assert/strict';

const root = join(dirname(fileURLToPath(import.meta.url)), '..');
const roots = ['web/build/kotlin-webpack/js/productionExecutable', 'web/build/processedResources/js/main'].map(p => join(root, p));
const backend = process.env.BACKEND_URL || 'http://127.0.0.1:8181';
const shots = process.env.SCREENSHOT_DIR;
const sleep = ms => new Promise(done => setTimeout(done, ms));
const types = { '.html': 'text/html', '.js': 'text/javascript', '.json': 'application/json', '.svg': 'image/svg+xml',
  '.png': 'image/png', '.ico': 'image/x-icon', '.md': 'text/plain' };

const WING_BOARD = '2.36.5.819..214..6...78...2..645729..27.6.1...94821..7.591........57...97.2..6815'.replaceAll('.', '0');
let offline = false;
const server = createServer(async (req, res) => {
  const path = decodeURIComponent(new URL(req.url, 'http://x').pathname);
  if (offline) return req.socket.destroy();
  if (path.startsWith('/api/') || path === '/health') {
    const chunks = []; for await (const chunk of req) chunks.push(chunk);
    try {
      const reply = await fetch(backend + req.url, { method: req.method, body: chunks.length ? Buffer.concat(chunks) : undefined,
        headers: { 'content-type': req.headers['content-type'] || 'application/json' } });
      res.writeHead(reply.status, { 'content-type': reply.headers.get('content-type') || 'text/plain' });
      let answer = Buffer.from(await reply.arrayBuffer());
      // The app lists the ten easiest hints; on this board that would leave no room for the wings under test
      const cells = path === '/api/techniques/find' ? JSON.parse(Buffer.concat(chunks)).grid.cells : [];
      if (reply.ok && cells.map(cell => cell.value || 0).join('') === WING_BOARD) {
        const all = JSON.parse(answer);
        all.techniques = Object.fromEntries(Object.entries(all.techniques).filter(([name]) => /XYZ-Wing/.test(name)));
        answer = JSON.stringify(all);
      }
      return res.end(answer);
    } catch { res.writeHead(502); return res.end(); }
  }
  const file = roots.map(dir => join(dir, normalize(path))).find(f => existsSync(f) && statSync(f).isFile());
  if (!file && extname(path)) { res.writeHead(404); return res.end(); }
  const served = file || join(roots[1], 'index.html');
  res.writeHead(200, { 'content-type': types[extname(served)] || 'application/octet-stream' });
  res.end(readFileSync(served));
});
await new Promise(done => server.listen(0, '127.0.0.1', done));
const origin = `http://127.0.0.1:${server.address().port}`;
const hasBackend = await fetch(backend + '/health').then(r => r.ok, () => false);

const profile = mkdtempSync(join(tmpdir(), 'nice-sudoku-browser-'));
const chrome = spawn(process.env.CHROME_BIN || 'chromium', ['--headless=new', '--remote-debugging-port=0',
  `--user-data-dir=${profile}`, '--no-first-run', '--no-default-browser-check', '--disable-background-networking',
  '--disable-component-update', 'about:blank'], { stdio: ['ignore', 'ignore', 'pipe'] });
const endpoint = await new Promise((done, fail) => {
  let log = '';
  chrome.stderr.on('data', data => { log += data; const m = log.match(/ws:\/\/\S+/); if (m) done(m[0]); });
  chrome.on('error', fail);
  chrome.on('exit', code => fail(new Error(`browser exited (${code}): ${log}`)));
  setTimeout(() => fail(new Error(`browser did not start: ${log}`)), 20_000).unref();
});
const socket = new WebSocket(endpoint);
await new Promise((done, fail) => { socket.onopen = done; socket.onerror = fail; });
let nextId = 0; const pending = new Map(); const problems = [];
socket.onmessage = ({ data }) => {
  const message = JSON.parse(data);
  if (message.id) {
    const { done, fail } = pending.get(message.id); pending.delete(message.id);
    return message.error ? fail(new Error(message.error.message)) : done(message.result);
  }
  if (message.method === 'Runtime.exceptionThrown') problems.push(message.params.exceptionDetails.exception?.description || message.params.exceptionDetails.text);
};
const send = (method, params = {}, sessionId) => new Promise((done, fail) => {
  pending.set(++nextId, { done, fail });
  socket.send(JSON.stringify({ id: nextId, method, params, sessionId }));
});

/** A tab in its own storage partition, so every scenario starts with an empty browser. */
async function openPage(path = '/', { width = 1366, height = 768, context } = {}) {
  context ??= (await send('Target.createBrowserContext')).browserContextId;
  const { targetId } = await send('Target.createTarget', { url: 'about:blank', browserContextId: context });
  const { sessionId } = await send('Target.attachToTarget', { targetId, flatten: true });
  const call = (method, params) => send(method, params, sessionId);
  await call('Page.enable'); await call('Runtime.enable');
  // Scenarios run side by side; each tab must still behave as the focused one
  await call('Emulation.setFocusEmulationEnabled', { enabled: true });
  const page = {
    context, call,
    async eval(expression) {
      const { result, exceptionDetails } = await call('Runtime.evaluate', { expression, awaitPromise: true, returnByValue: true });
      if (exceptionDetails) throw new Error(`${expression}: ${exceptionDetails.exception?.description}`);
      return result.value;
    },
    async until(expression, what = expression) {
      for (let i = 0; i < 200; i++) { if (await page.eval(`!!(${expression})`).catch(() => false)) return; await sleep(50); }
      throw new Error(`timed out waiting for: ${what}`);
    },
    size: (w, h) => call('Emulation.setDeviceMetricsOverride', { width: w, height: h, deviceScaleFactor: 1, mobile: w < 768 }),
    async goto(p) { await call('Page.navigate', { url: origin + p }); await sleep(100); },
    async reload() { await page.eval('window.__old = true'); await call('Page.reload'); await page.until('!window.__old && document.querySelector("#app > *")', 'reload'); },
    /** A real mouse click in the middle of the element, which fails if something covers it. */
    async click(selector, index = 0) {
      const spot = await page.eval(`(() => { const e = document.querySelectorAll(${JSON.stringify(selector)})[${index}];
        if (!e) return null; e.scrollIntoView({ block: 'nearest' }); const r = e.getBoundingClientRect();
        const x = r.x + r.width / 2, y = r.y + r.height / 2; const hit = document.elementFromPoint(x, y);
        return { x, y, ok: e === hit || e.contains(hit), hit: hit && hit.className }; })()`);
      assert(spot, `no element ${selector}[${index}]`);
      assert(spot.ok, `${selector}[${index}] is covered by "${spot.hit}"`);
      for (const type of ['mousePressed', 'mouseReleased'])
        await call('Input.dispatchMouseEvent', { type, x: spot.x, y: spot.y, button: 'left', clickCount: 1 });
      await sleep(30);
    },
    async key(key, modifiers = 0) {
      const code = /^\d$/.test(key) ? `Digit${key}` : /^[a-z]$/.test(key) ? `Key${key.toUpperCase()}` : key;
      const keyCode = key.length === 1 ? key.toUpperCase().charCodeAt(0) : { Escape: 27, Enter: 13, Tab: 9, Delete: 46 }[key];
      const text = key.length === 1 && !modifiers ? key : key === 'Enter' ? '\r' : undefined;
      await call('Input.dispatchKeyEvent', { type: 'keyDown', key, code, windowsVirtualKeyCode: keyCode, modifiers, text });
      await call('Input.dispatchKeyEvent', { type: 'keyUp', key, code, windowsVirtualKeyCode: keyCode, modifiers });
      await sleep(30);
    },
    cell: index => page.click('.cell', index),
    number: digit => page.click('.num-btn', digit - 1),
    saves: () => page.eval('JSON.parse(localStorage.getItem("nice_sudoku_saved_games") || "{}")'),
    current: async () => { const id = await page.eval('localStorage.getItem("nice_sudoku_current_game")'); return (await page.saves())[id]; },
    values: async () => (await page.current()).currentState.slice(0, 81),
    count: selector => page.eval(`document.querySelectorAll(${JSON.stringify(selector)}).length`),
    text: selector => page.eval(`document.querySelector(${JSON.stringify(selector)})?.textContent ?? null`),
    close: () => send('Target.closeTarget', { targetId })
  };
  await page.size(width, height);
  await page.goto(path);
  await page.until('document.querySelectorAll(".cell").length === 81', 'the board');
  await dismiss(page);
  return page;
}

/** Close the "What's New" dialog a first visit may show. */
async function dismiss(page) {
  await sleep(150);
  for (let i = 0; i < 3 && await page.count('.modal-overlay'); i++) await page.key('Escape');
  assert.equal(await page.count('.modal-overlay'), 0, 'startup dialogs close with Escape');
}

const PUZZLE = '530070000600195000098000060800060003400803001700020006060000280000419005000080079';
const SOLVED = '534678912672195348198342567859761423426853791713924856961537284287419635345286179';
const save = (id, extra = {}) => ({ puzzleId: id, puzzleString: PUZZLE, currentState: PUZZLE + '0'.repeat(729), solution: SOLVED,
  category: 'EASY', difficulty: 12, elapsedTimeMs: 61000, mistakeCount: 0, isCompleted: false, lastPlayedTimestamp: 5, ...extra });
/** A page whose storage already holds [games], as an existing player's browser would. */
async function withSaves(games, current, options) {
  const page = await openPage('/', options);
  await page.goto('/manifest.json');
  await page.eval(`localStorage.setItem('nice_sudoku_saved_games', ${JSON.stringify(JSON.stringify(Object.fromEntries(games.map(g => [g.puzzleId, g]))))});
    ${current ? `localStorage.setItem('nice_sudoku_current_game', '${current}')` : "localStorage.removeItem('nice_sudoku_current_game')"}`);
  await page.goto('/');
  await page.until('document.querySelector("#app .cell, #app .puzzle-list")', 'the app');
  await dismiss(page);
  return page;
}
const oneLeft = { currentState: '0' + SOLVED.slice(1) + '0'.repeat(729), puzzleString: '0' + SOLVED.slice(1) };
const empties = values => [...values].flatMap((v, i) => v === '0' ? [i] : []);

const results = [];
async function scenario(name, run) {
  const started = Date.now();
  try {
    await run();
    results.push([name, true]); console.log(`ok    ${name} (${Date.now() - started} ms)`);
  } catch (error) { results.push([name, false]); console.log(`FAIL  ${name}\n      ${error.stack.split('\n').slice(0, 6).join('\n      ')}`); }
}

const scenarios = {
  async 'fresh game: cell-first, number-first, notes, undo, erase, pause'() {
    const page = await openPage();
    const game = await page.current(); const free = empties(game.currentState.slice(0, 81)); const answer = i => +game.solution[i];
    assert.equal(game.category, 'EASY');
    await page.cell(free[0]); await page.number(answer(free[0]));
    await page.cell(free[1]);
    let values = await page.values();
    assert.equal(values[free[0]], game.solution[free[0]]); assert.equal(values[free[1]], '0');
    assert.equal(await page.count('.num-btn.primary'), 0);
    await page.key(`${answer(free[1])}`);
    assert.equal((await page.values())[free[1]], game.solution[free[1]]);
    await page.key('Escape');
    const digit = answer(free[2]); const same = free.slice(2).filter(i => answer(i) === digit).slice(0, 2);
    await page.number(digit);
    assert.equal(await page.count('.num-btn.primary[aria-pressed="true"]'), 1);
    for (const i of same) await page.cell(i);
    values = await page.values(); for (const i of same) assert.equal(values[i], `${digit}`);
    await page.key('Escape');
    assert.equal(await page.count('.num-btn.primary'), 0);
    const state = (await page.current()).currentState;
    const target = empties(state.slice(0, 81))[0]; await page.cell(target);
    await page.key('n');
    const wrong = [1, 2, 3, 4, 5, 6, 7, 8, 9].find(d => d !== answer(target));
    await page.number(wrong); assert.notEqual((await page.current()).currentState, state);
    await page.number(wrong); assert.equal((await page.current()).currentState, state, 'adding the mark back restores it');
    await page.key('z', 2); await page.key('z', 2);
    assert.equal((await page.current()).currentState, state);
    await page.key('n'); await page.key('Escape');
    await page.cell(same[0]); await page.click('.erase-btn');
    assert.equal((await page.values())[same[0]], '0');
    await page.click('.undo-btn'); assert.equal((await page.values())[same[0]], `${digit}`);
    await page.click('.multi-notes-btn'); await page.number(1); await page.number(2);
    assert.equal(await page.count('.num-btn.primary'), 2);
    await page.cell(target);
    await page.key('Escape'); await page.click('.multi-notes-btn');
    assert.equal((await page.current()).mistakeCount, [1, 2].includes(answer(target)) ? 1 : 0);
    await page.click('.pause-btn'); await page.until('document.querySelector(".pause-overlay, .paused, .pause-modal")', 'the pause screen');
    const paused = (await page.current()).elapsedTimeMs; await sleep(1200); await page.reload();
    const after = (await page.current()).elapsedTimeMs;
    assert(after - paused < 1000, `paused time leaked: ${paused} -> ${after}`);
    await page.close();
  },

  async 'refresh and switching games keep progress'() {
    const page = await withSaves([save('easy_1'), save('easy_2', { lastPlayedTimestamp: 9 })], 'easy_1');
    await page.cell(2); await page.number(4);
    await page.reload(); await dismiss(page);
    assert.equal((await page.values())[2], '4');
    await page.key('b');
    await page.click('.game-item .resume-btn'); // most recently played first
    assert.equal(await page.eval('localStorage.getItem("nice_sudoku_current_game")'), 'easy_1');
    await page.key('b'); const others = await page.count('.game-item .resume-btn'); assert.equal(others, 2);
    for (let i = 0; i < others; i++) {
      await page.click('.game-item .resume-btn', i);
      const now = await page.current();
      assert.equal(now.currentState[2], now.puzzleId === 'easy_1' ? '4' : '0');
      assert.equal(await page.count('.num-btn.primary, .cell.selected'), 0);
      await page.key('b');
    }
    const saves = await page.saves(); assert(saves.easy_1.elapsedTimeMs >= 61000 && saves.easy_2.elapsedTimeMs >= 61000);
    await page.close();
  },

  async 'completion: time is final through waiting, screens, tabs and refresh'() {
    const page = await withSaves([save('easy_1', oneLeft)], 'easy_1');
    await page.number(5); await page.cell(0);
    await page.until('document.querySelector(".completion-modal")', 'the completion dialog');
    const final = await page.current(); assert(final.isCompleted); assert(final.elapsedTimeMs >= 61000);
    const shown = await page.text('.completion-stats .stat-value');
    await sleep(2100);
    assert.equal(await page.text('.completion-stats .stat-value'), shown);
    await page.click('.completion-modal .close-btn');
    await page.key('m'); await page.key('Escape'); await page.key('b'); await page.key('Escape');
    const other = await send('Target.createTarget', { url: 'about:blank', browserContextId: page.context });
    await page.eval('window.dispatchEvent(new Event("blur"))'); await sleep(300);
    await send('Target.closeTarget', { targetId: other.targetId });
    await page.eval('window.dispatchEvent(new Event("focus"))');
    assert.deepEqual(await page.current(), final);
    await page.reload(); await dismiss(page);
    assert.deepEqual((await page.saves()).easy_1, final, 'a refresh leaves the finished game alone');
    assert.notEqual(await page.eval('localStorage.getItem("nice_sudoku_current_game")'), 'easy_1', 'startup moves on');
    await page.close();
  },

  async 'next game: new puzzle, nothing carried over'() {
    const page = await withSaves([save('easy_1', oneLeft)], 'easy_1');
    await page.number(5); await page.cell(0);
    await page.until('document.querySelector(".completion-modal .next-btn")'); await page.click('.completion-modal .next-btn');
    await page.until('localStorage.getItem("nice_sudoku_current_game") !== "easy_1"');
    const next = await page.current(); const free = empties(next.currentState.slice(0, 81))[0];
    await page.cell(free);
    assert.deepEqual(empties(await page.values()), empties(next.currentState.slice(0, 81)));
    assert.equal(await page.count('.num-btn.primary'), 0); assert.equal((await page.current()).mistakeCount, 0);
    await page.close();
  },

  async 'every easy puzzle started: startup and Next Game overwrite nothing'() {
    const ids = JSON.parse(readFileSync(join(roots[1], 'puzzles/easy.json'))).puzzles.map(p => `easy_${p.puzzleId}`);
    const games = ids.map((id, i) => save(id, i ? { lastPlayedTimestamp: i } : oneLeft));
    let page = await withSaves(games, null);
    assert.equal(await page.count('.cell'), 0, 'the browser is offered instead of a random board');
    assert(await page.count('.game-item .resume-btn') > 0);
    assert.equal(Object.keys(await page.saves()).length, ids.length);
    await page.close();
    page = await withSaves(games, ids[0]);
    await page.number(5); await page.cell(0); await page.until('document.querySelector(".completion-modal .next-btn")');
    await page.click('.completion-modal .next-btn'); await page.until('document.querySelector(".next-game-modal")', 'a choice');
    assert(!(await page.text('.next-game-modal')).includes('{{'));
    const saves = await page.saves();
    for (const game of games.slice(1)) assert.equal(saves[game.puzzleId].elapsedTimeMs, game.elapsedTimeMs);
    await page.key('Escape'); assert.equal(await page.count('.modal-overlay'), 0);
    await page.close();
  },

  async 'reset: cancel keeps everything, confirm restarts'() {
    const page = await withSaves([save('easy_1', { mistakeCount: 2 })], 'easy_1');
    await page.cell(2); await page.number(4); await page.key('b');
    await page.until('document.querySelector(".puzzle-num-select")', 'the puzzle list');
    await page.click('.puzzle-num-select'); await page.until('document.querySelector(".reset-puzzle-btn")', 'the reset button');
    const before = await page.saves();
    await page.click('.reset-puzzle-btn'); await page.until('document.querySelector(".confirm-modal[role=dialog]")');
    assert.equal(await page.eval('document.activeElement.className'), 'close-btn', 'Cancel is focused');
    await page.key('Tab'); assert(await page.eval('!!document.activeElement.closest(".confirm-modal")'), 'focus stays inside');
    await page.key('Escape');
    assert.equal(await page.count('.confirm-modal'), 0); assert.deepEqual(await page.saves(), before);
    await page.click('.reset-puzzle-btn'); await page.click('.confirm-modal .next-btn');
    const reset = (await page.saves()).easy_1;
    assert.deepEqual([reset.currentState[2], reset.elapsedTimeMs, reset.mistakeCount, reset.actionStack.length], ['0', 0, 0, 0]);
    await page.close();
  },

  async 'import: typed text survives, custom puzzle plays, no false mistakes'() {
    const page = await withSaves([save('easy_1')], 'easy_1');
    for (const [text, unique] of [[PUZZLE, true], ['1' + '0'.repeat(80), false]]) {
      await page.key('Escape'); await page.key('i');
      await page.click('#import-input'); await page.call('Input.insertText', { text });
      await page.until('!document.querySelector(".toast")', 'the previous message to go');
      await page.click('.load-btn');
      await page.until('(localStorage.getItem("nice_sudoku_current_game") || "").startsWith("custom_") && document.querySelector(".cell")', 'the import');
      await sleep(500);
      const game = await page.current(); assert.equal(game.puzzleString.replaceAll('.', '0'), text);
      assert.equal(!!game.solution, unique);
      const free = empties(game.currentState.slice(0, 81))[0];
      await page.cell(free); await page.number(unique ? 9 : 2);
      assert.equal((await page.current()).mistakeCount, unique ? 1 : 0);
    }
    assert.equal(Object.keys(await page.saves()).length, 3);
    await page.close();
  },

  async 'hints: request, follow, close, and leave behind on a new puzzle'() {
    const page = await withSaves([save('easy_1'), save('easy_2')], 'easy_1');
    await page.until('!document.querySelector(".hint-btn").classList.contains("disabled")');
    await page.key('h'); await page.until('document.querySelector(".hint-item, .hint-card")', 'hints');
    assert.equal((await page.current()).hintCount, 1);
    assert(!(await page.eval('document.querySelector("#app").innerText')).match(/\{\{|\bundefined\b|\[ui\.|\[hints\./), 'no unresolved text');
    await page.cell(2); await page.number(4);
    assert.equal((await page.values())[2], '4'); assert.equal((await page.current()).mistakeCount, 0);
    await page.key('b'); await page.click('.game-item .resume-btn', 1);
    assert.equal(await page.count('.hint-item, .hint-card, .hint-sidebar'), 0);
    await page.close();
  },

  async 'touch: a tap acts, a swipe that starts on a button does not'() {
    const page = await withSaves([save('easy_1'), save('easy_2')], 'easy_1', { width: 390, height: 844 });
    await page.call('Emulation.setTouchEmulationEnabled', { enabled: true });
    await page.key('b');
    const spot = selector => page.eval(`(() => { const r = document.querySelector('${selector}').getBoundingClientRect(); return { x: r.x + r.width / 2, y: r.y + r.height / 2 }; })()`);
    const touch = (type, points) => page.call('Input.dispatchTouchEvent', { type, touchPoints: points });
    const remove = await spot('.game-item .delete-btn');
    await touch('touchStart', [remove]);
    for (const dy of [8, 20, 40]) await touch('touchMove', [{ x: remove.x, y: remove.y - dy }]);
    await touch('touchEnd', []); await sleep(100);
    assert.equal(Object.keys(await page.saves()).length, 2);
    assert.equal(await page.count('.confirm-modal'), 0);
    const resume = await spot('.game-item .resume-btn');
    await touch('touchStart', [resume]); await touch('touchEnd', []);
    await page.until('document.querySelectorAll(".cell").length === 81', 'the tapped game');
    // Two thumbs: the second lands before the first lifts
    const at = async (sel, i, id) => ({ id, ...await page.eval(`(() => { const r = document.querySelectorAll('${sel}')[${i}].getBoundingClientRect(); return { x: r.x + r.width / 2, y: r.y + r.height / 2 }; })()`) });
    const [cell, other] = [await at('.cell', 2, 1), await at('.erase-btn', 0, 2)];
    await touch('touchStart', [cell]); await touch('touchStart', [cell, other]); await touch('touchEnd', [other]); await touch('touchEnd', []);
    await page.until('document.querySelectorAll(".cell")[2].classList.contains("selected")', 'the first thumb to select its cell');
    await page.close();
  },

  async 'update: returning players keep saves and can play offline'() {
    const page = await withSaves([save('easy_1')], 'easy_1');
    await page.until('navigator.serviceWorker?.controller', 'the service worker');
    const version = readFileSync(join(root, 'web/src/jsMain/kotlin/AppUtils.kt'), 'utf8').match(/APP_VERSION = "v([\d.]+)"/)[1];
    await page.until(`caches.keys().then(k => k.includes('nice-sudoku-v${version}'))`);
    assert.equal(await page.eval('caches.keys().then(k => k.length)'), 1);
    offline = true;
    try {
      await page.reload(); await dismiss(page);
      await page.cell(2); await page.number(4);
      assert.equal((await page.current()).elapsedTimeMs >= 61000, true); assert.equal((await page.values())[2], '4');
    } finally { offline = false; }
    await page.close();
  },

};

for (const languages of [['en', 'de', 'zh', 'ar'], ['bn', 'es', 'fr', 'hi'], ['pt', 'ru', 'ur']]) {
  scenarios[`hints: wing explanations are complete in ${languages.join(', ')}`] = async () => {
    const page = await withSaves([save('custom_wings', { puzzleString: WING_BOARD, currentState: WING_BOARD + '0'.repeat(729), solution: null, category: 'CUSTOM' })], 'custom_wings');
    let seen = 0;
    for (const language of languages) {
      await page.goto(`/${language}/`); await page.until('document.querySelectorAll(".cell").length === 81'); await dismiss(page);
      await page.key('h'); await page.until('document.querySelector(".hint-item")', `hints in ${language}`);
      const names = await page.eval('[...document.querySelectorAll(".hint-technique")].map(e => e.textContent)');
      for (const wing of ['XYZ', 'WXYZ']) {
        const index = names.findIndex(name => new RegExp(`(^|[^A-Z])${wing}([^A-Z]|$)`).test(name));
        if (index < 0) continue;
        await page.click('.hint-item .hint-item-header', index); await page.click('.hint-explain-btn');
        for (let step = 1; ; step++) {
          const text = await page.text('.explanation-view');
          assert(!/\{\{|undefined|null|\[hints|pattern-cell details/.test(text), `${language} ${wing} step ${step}: ${text}`);
          assert(/[Rr]\d[Cc]\d/.test(text), `${language} ${wing} step ${step} names no cell: ${text}`);
          if (shots && step === 1) { mkdirSync(shots, { recursive: true }); await sleep(400);
            writeFileSync(join(shots, `wing-${wing}-${language}.png`), Buffer.from((await page.call('Page.captureScreenshot')).data, 'base64')); }
          seen++;
          const next = '.explanation-nav-btn:last-child';
          if (await page.eval(`document.querySelector('${next}').classList.contains('disabled')`)) break;
          await page.click(next);
        }
        await page.click('.explanation-back-btn');
      }
      await page.key('Escape');
    }
    assert(seen >= languages.length * 2 * 3, `only ${seen} explanation steps were found`);
    await page.close();
  };
}

for (const theme of ['DARK', 'BLUE', 'LIGHT', 'EPAPER']) {
  scenarios[`layout: ${theme}, five viewports, dialogs fit`] = async () => {
    if (shots) mkdirSync(shots, { recursive: true });
    const page = await withSaves([save('easy_1', oneLeft), save('easy_2')], 'easy_1');
    const fits = async where => {
      const over = await page.eval('document.documentElement.scrollWidth - innerWidth');
      assert(over <= 0, `${where}: ${over}px of horizontal overflow`);
    };
    const shot = async name => { if (!shots) return; await sleep(400); /* animations */ writeFileSync(join(shots, `${name}.png`),
      Buffer.from((await page.call('Page.captureScreenshot')).data, 'base64')); };
    await page.eval(`localStorage.setItem('nice_sudoku_theme', '${theme}')`);
    for (const [w, h] of [[320, 568], [390, 844], [768, 1024], [1366, 768], [1920, 1080]]) {
      const where = `${theme} ${w}x${h}`;
      await page.size(w, h); await page.reload(); await dismiss(page);
      await page.number(5); await fits(where);
      const board = await page.eval('(() => { const r = document.querySelector(".sudoku-grid, .board, .grid").getBoundingClientRect(); return [r.left, r.top, r.right, r.bottom]; })()');
      assert(board[0] >= 0 && board[1] >= 0 && board[2] <= w && board[3] <= h, `${where}: board ${board}`);
      await shot(`game-${theme}-${w}`);
      await page.cell(0); await page.until('document.querySelector(".completion-modal")'); await fits(where);
      assert(await page.eval(`[...document.querySelectorAll('.completion-modal button')].every(b => { const r = b.getBoundingClientRect(); return r.left >= 0 && r.right <= ${w} && r.bottom <= ${h}; })`), `${where}: dialog buttons visible`);
      await shot(`completed-${theme}-${w}`);
      await page.key('Escape'); await page.key('z', 2);
      assert.equal((await page.current()).isCompleted, false);
      await page.key('m'); await page.until('document.querySelector(".settings")', 'settings'); await fits(`${where} settings`); await shot(`settings-${theme}-${w}`); await page.key('Escape');
      await page.key('p'); await page.key('b'); await page.until('document.querySelector(".puzzle-item")', 'the puzzle browser'); await fits(`${where} browser`); await shot(`browser-${theme}-${w}`); await page.key('Escape'); await page.key('p');
      assert.equal(await page.count('.pause-overlay'), 0);
    }
    await page.close();
  };
}

const only = process.argv[2];
try {
  // Every scenario has its own storage and tab. The offline one stops the shared server, so it goes last.
  const chosen = Object.entries(scenarios).filter(([name]) => !only || name.includes(only));
  const skipped = hasBackend ? [] : chosen.filter(([name]) => name.startsWith('hints'));
  const alone = ([name]) => name.startsWith('update');
  const queue = chosen.filter(s => !alone(s) && !skipped.includes(s)).reverse();
  await Promise.all(Array.from({ length: 4 }, async () => { while (queue.length) await scenario(...queue.shift()); }));
  for (const s of chosen.filter(alone)) await scenario(...s);
  if (skipped.length) console.log(`SKIP  hint scenarios: no backend at ${backend}`);
  await scenario('no uncaught page errors', () => assert.deepEqual(problems, []));
} finally {
  chrome.removeAllListeners('exit'); chrome.kill(); server.close(); server.closeAllConnections();
  await new Promise(done => chrome.exitCode === null ? chrome.on('exit', done) : done());
  rmSync(profile, { recursive: true, force: true, maxRetries: 5 });
}
const failed = results.filter(([, ok]) => !ok).length;
console.log(`${results.length - failed}/${results.length} browser scenarios passed${hasBackend ? '' : ', hints not checked'}`);
process.exit(failed || !results.length ? 1 : 0);
