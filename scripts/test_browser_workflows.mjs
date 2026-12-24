#!/usr/bin/env node
// Cross-screen checks of the production build in a real headless browser. No dependencies beyond Node 22+.
//
//   ./gradlew :web:jsBrowserProductionWebpack
//   CHROME_BIN=/usr/bin/chromium node scripts/test_browser_workflows.mjs
//
// Uses its own server port and a throwaway browser profile, so no real saves are touched.
// BACKEND_URL (default http://127.0.0.1:8181) is proxied for the hint checks, which are skipped if it is down.
// PREVIOUS_BUILD, if set to a folder with the served files of an older release, adds an upgrade and rollback test with it.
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
let serving = roots; // Another build while an upgrade is tested
const answers = new Map(); // Successful API replies by request: the backend allows 60 requests a minute
const server = createServer(async (req, res) => {
  const path = decodeURIComponent(new URL(req.url, 'http://x').pathname);
  if (offline) return req.socket.destroy();
  if (path.startsWith('/api/') || path === '/health') {
    const chunks = []; for await (const chunk of req) chunks.push(chunk);
    const asked = req.url + Buffer.concat(chunks);
    if (answers.has(asked)) { res.writeHead(200, { 'content-type': 'application/json' }); return res.end(answers.get(asked)); }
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
      if (reply.ok && path !== '/health') answers.set(asked, answer);
      return res.end(answer);
    } catch { res.writeHead(502); return res.end(); }
  }
  const file = serving.map(dir => join(dir, normalize(path))).find(f => existsSync(f) && statSync(f).isFile());
  if (!file && extname(path)) { res.writeHead(404); return res.end(); }
  const served = file || join(serving.at(-1), 'index.html');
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
async function openPage(path = '/', { width = 1366, height = 768, context, raw = false } = {}) {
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
      const keyCode = key.length === 1 ? key.toUpperCase().charCodeAt(0) : { Escape: 27, Enter: 13, Tab: 9, Delete: 46, ArrowLeft: 37, ArrowUp: 38, ArrowRight: 39, ArrowDown: 40 }[key];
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
  if (!raw) {
    await dismiss(page);
    await page.until('localStorage.getItem("nice_sudoku_current_game")', 'a game to start');
  }
  return page;
}

/** Close the dialogs a visit may start with: Escape skips the first-run choice and closes "What's New". */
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
  await page.eval(`localStorage.setItem('nice_sudoku_saved_games', ${JSON.stringify(JSON.stringify(Object.fromEntries(games.map(g => [g.puzzleId, g]))))}); localStorage.removeItem('nice_sudoku_history_state');
    ${current ? `localStorage.setItem('nice_sudoku_current_game', '${current}')` : "localStorage.removeItem('nice_sudoku_current_game')"}`);
  await page.goto('/');
  await page.until('document.querySelector("#app .cell, #app .puzzle-list")', 'the app');
  await dismiss(page);
  return page;
}
/** Like [withSaves], but the browser's clock starts at the local time [moment] and runs on from there, also after a reload. */
async function at(moment, games, current, options) {
  const page = await openPage('/', options);
  await page.call('Page.addScriptToEvaluateOnNewDocument', { source: `(() => { const Real = Date; let shift = 0;
    try { shift = +(localStorage.getItem('test_clock_shift') || 0); } catch {}
    window.Date = class extends Real { constructor(...a) { if (a.length) super(...a); else super(Real.now() + shift); } static now() { return Real.now() + shift; } };
    window.__setClock = ms => { shift = ms - Real.now(); localStorage.setItem('test_clock_shift', shift); }; })()` });
  await page.goto('/manifest.json');
  await page.eval(`localStorage.setItem('nice_sudoku_saved_games', ${JSON.stringify(JSON.stringify(Object.fromEntries(games.map(g => [g.puzzleId, g]))))}); localStorage.removeItem('nice_sudoku_history_state'); localStorage.setItem('nice_sudoku_current_game', '${current}')`);
  await setClock(page, moment); await page.goto('/'); await page.until('document.querySelectorAll(".cell").length === 81'); await dismiss(page);
  return page;
}
const setClock = (page, moment) => page.eval(`__setClock(new Date('${moment}').getTime())`);
/** The parsed values of all keys that start with nice_sudoku_[name]. */
const stored = (page, name) => page.eval(`Object.keys(localStorage).filter(k => k.startsWith('nice_sudoku_${name}')).sort().map(k => JSON.parse(localStorage.getItem(k)))`);
const daily = async (page, date) => (await stored(page, `daily_game_${date}`))[0];
/** Open a screen with its shortcut. Those work on the board only, while the game is not paused. */
async function visit(page, key) {
  if (!await page.count('.game')) await page.key('Escape');
  if (await page.count('.pause-overlay')) await page.key('p');
  await page.key(key);
}
/** Fill in what is missing from the open puzzle, with real clicks. */
async function solve(page) {
  const id = await page.eval('localStorage.getItem("nice_sudoku_current_game")');
  const game = id.startsWith('daily_') ? await daily(page, id.slice(6)) : (await page.saves())[id];
  await page.key('Escape');
  for (const i of empties(game.currentState.slice(0, 81))) { await page.cell(i); await page.key(game.solution[i]); }
}
const oneLeft = { currentState: '0' + SOLVED.slice(1) + '0'.repeat(729), puzzleString: '0' + SOLVED.slice(1) };
const empties = values => [...values].flatMap((v, i) => v === '0' ? [i] : []);

const PREFERENCES = ['candidate_mode', 'mistake_detection', 'show_timer', 'marks_display', 'highlight_mode', 'keep_number_selected', 'guided_hints', 'track_play_time'];
const DEFAULTS = Object.fromEntries(PREFERENCES.map(name => [name, null]));
/** The stored play preferences; null means never changed. */
const prefs = page => page.eval(`Object.fromEntries(${JSON.stringify(PREFERENCES)}.map(name => [name, localStorage.getItem('nice_sudoku_' + name)]))`);
const bounds = page => page.eval(`(() => { const all = s => [...document.querySelectorAll(s)].map(e => { const r = e.getBoundingClientRect(); return { x: r.x, y: r.y, width: r.width, height: r.height }; });
  return { board: all('.sudoku-grid')[0], cells: all('.cell'), controls: all('.tool, .icon-btn:not(.side.square-pad .bookmark-btn)'), keys: all('.num-btn'), overflow: document.documentElement.scrollWidth - innerWidth }; })()`);
/** Tough #1 with its singles filled in: the first hints left are X-Wings and kites, which draw a diagram. */
const CHAIN_BOARD = '100206009005000800090040020700503008003400500950607002010030060007000200500104003';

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
      assert.match(await page.text('.game-header'), /Nice Sudoku/, 'texts are there offline'); assert(!/\[/.test(await page.text('#app')));
      await page.goto('/ru/'); await page.until('document.querySelectorAll(".cell").length === 81 && document.documentElement.lang === "ru"', 'another language, offline'); await dismiss(page);
      assert(/[а-я]/.test(await page.text('.controls, .play-panel')) && !/\[/.test(await page.text('#app')));
      await page.cell(2); await page.number(4);
      assert.equal((await page.current()).elapsedTimeMs >= 61000, true); assert.equal((await page.values())[2], '4');
    } finally { offline = false; }
    await page.close();
  },

  async 'first run: nothing starts behind the choice, and Skip keeps the defaults'() {
    const page = await openPage('/', { raw: true });
    assert.equal(await page.count('.preset-modal .preset-btn'), 3);
    assert(await page.eval('!!document.activeElement.closest(".preset-modal")'), 'focus is in the dialog');
    await sleep(1300);
    assert.equal(await page.eval('localStorage.getItem("nice_sudoku_current_game")'), null, 'no game yet');
    await page.eval('document.querySelector(".modal-overlay").click()'); // a stray tap beside the dialog
    assert.equal(await page.count('.preset-modal'), 1);
    await page.click('.preset-modal .close-btn');
    await page.until('localStorage.getItem("nice_sudoku_current_game")', 'a game');
    const game = await page.current(); assert.equal(game.category, 'EASY'); assert(game.elapsedTimeMs < 1000, `the clock ran: ${game.elapsedTimeMs}`);
    assert.deepEqual(await prefs(page), DEFAULTS);
    assert.equal(await page.count('.game-info .timer'), 1);
    assert.equal(await page.count('.modal-overlay'), 0);
    await page.reload(); await sleep(300); assert.equal(await page.count('.preset-modal'), 0, 'asked only once');
    await page.close();
  },

  async 'first run: Relaxed previews, starts a Beginner game and lasts'() {
    const page = await openPage('/', { raw: true });
    await page.click('.preset-btn', 0);
    assert(/Clock/.test(await page.text('.preset-details')) && /time is still recorded/.test(await page.text('.preset-details')));
    assert.deepEqual(await prefs(page), DEFAULTS, 'looking changes nothing');
    assert.equal(await page.eval('localStorage.getItem("nice_sudoku_current_game")'), null);
    await page.click('.preset-modal .next-btn'); await page.until('localStorage.getItem("nice_sudoku_current_game")', 'a game');
    for (let i = 0; i < 2; i++) {
      assert.equal((await page.current()).category, 'BEGINNER');
      assert.equal(await page.count('.game-info .timer'), 0); assert.equal(await page.count('.candidate:not(.hidden)'), 0);
      assert.equal(await page.count('.hint-btn'), 1);
      await page.reload();
    }
    const cell = empties(await page.values())[0];
    await page.cell(cell); await sleep(1200); await page.number(+(await page.current()).solution[cell]);
    assert((await page.current()).elapsedTimeMs > 1000, 'time is recorded while the clock is hidden');
    await page.click('.toggle-btn'); assert(await page.count('.candidate:not(.hidden)') > 0, 'notes appear when needed');
    await page.close();
  },

  async 'presets from Settings: cancel keeps all, applying keeps digits and records'() {
    const page = await withSaves([save('easy_1'), save('easy_2', { ...oneLeft, isCompleted: true, mistakeCount: 3 })], 'easy_1');
    await page.cell(2); await page.number(4); // R1C3
    await page.click('.toggle-btn'); await page.cell(3); await page.number(6); await page.key('n');
    const before = await page.saves();
    const openClassic = async () => { await page.click('.menu-btn'); await page.click('[data-key="ui.presets.title"]'); await page.click('.preset-btn', 1); };
    await openClassic(); await page.click('.preset-modal .close-btn');
    assert.deepEqual([await prefs(page), await page.count('.modal-overlay')], [DEFAULTS, 0]);
    await page.key('Escape'); await openClassic(); await page.click('.preset-modal .next-btn');
    await page.until('document.querySelector(".confirm-modal")', 'the question about pencil marks');
    assert.equal(await page.eval('document.activeElement.className'), 'close-btn', 'Cancel is focused');
    await page.key('Escape'); assert.equal(await page.count('.confirm-modal'), 0);
    await page.key('Escape'); await page.key('Escape');
    const plain = saves => JSON.stringify(Object.values(saves).map(g => [g.puzzleId, g.currentState, g.isCompleted, g.mistakeCount, g.actionStack]));
    assert.equal(plain(await page.saves()), plain(before)); assert.deepEqual(await prefs(page), DEFAULTS);
    await openClassic(); await page.click('.preset-modal .next-btn'); await page.click('.confirm-modal .next-btn');
    assert.equal((await prefs(page)).candidate_mode, 'MANUAL');
    const after = await page.saves();
    assert.equal(after.easy_1.currentState.slice(0, 81), before.easy_1.currentState.slice(0, 81));
    assert.equal(after.easy_1.mistakeCount, before.easy_1.mistakeCount); assert.deepEqual(after.easy_2, before.easy_2);
    await page.key('Escape'); await page.key('p'); // the menu had paused the game
    await page.click('.hint-btn'); await page.until('document.querySelector(".confirm-modal")', 'why hints are off');
    await page.close();
  },

  async 'no onboarding for shared links, custom starts and returning players'() {
    const linked = await openPage(`/#/import/${PUZZLE}`, { raw: true });
    await linked.until('(localStorage.getItem("nice_sudoku_current_game") || "").startsWith("custom_")', 'the shared puzzle');
    assert.equal(await linked.count('.preset-modal'), 0);
    await linked.reload(); await sleep(300); assert.equal(await linked.count('.preset-modal'), 0); await linked.close();
    const page = await withSaves([save('easy_1')], 'easy_1');
    await page.eval(`localStorage.setItem('nice_sudoku_highlight_mode', 'RCB_ALL'); localStorage.setItem('nice_sudoku_keep_number_selected', 'true')`);
    await page.reload(); await sleep(300);
    assert.equal(await page.count('.preset-modal'), 0);
    assert.deepEqual(await prefs(page), { ...DEFAULTS, highlight_mode: 'RCB_ALL', keep_number_selected: 'true' });
    await page.close();
  },

  async 'keyboard: one Tab stop, arrows, stable focus, focus back after dialogs'() {
    const page = await withSaves([save('easy_1')], 'easy_1');
    const focus = () => page.eval('(() => { const a = document.activeElement; const c = [...document.querySelectorAll(".cell")].indexOf(a); return c >= 0 ? c : a.dataset.key || a.className; })()');
    // Stop at the last digit: one more Tab leaves the page, which pauses the game
    const stops = []; while (stops.length < 30 && stops.at(-1) !== 'digit-9') { await page.key('Tab'); stops.push(await focus()); }
    assert.equal(stops.filter(s => typeof s === 'number').length, 1, `the grid is one Tab stop: ${stops}`);
    assert.equal(await page.count('.cell[tabindex="0"]'), 1);
    assert(stops.includes('digit-9') && stops.includes('ui.controls.hint'), `${stops}`);
    await page.eval('document.querySelector(".cell[tabindex=\'0\']").focus()');
    const start = await focus();
    await page.key('ArrowRight'); await page.key('ArrowDown');
    assert.equal(await focus(), start + 10);
    assert(await page.eval('getComputedStyle(document.activeElement).outlineStyle !== "none" && parseFloat(getComputedStyle(document.activeElement).outlineWidth) >= 2'), 'a visible focus ring');
    while (await focus() % 9) await page.key('ArrowLeft'); // to column 1
    await page.eval('document.querySelectorAll(".cell")[2].focus()'); await page.key('Enter'); await page.key('4');
    assert.equal(await focus(), 2, 'focus survives the move'); assert.equal((await page.values())[2], '4');
    await page.eval('document.querySelector(".help-btn").focus()'); await page.key('Enter');
    await page.until('document.querySelector(".modal-overlay")'); assert(await page.eval('!!document.activeElement.closest(".modal-overlay")'));
    for (let i = 0; i < 4; i++) { await page.key('Tab'); assert(await page.eval('!!document.activeElement.closest(".modal-overlay")'), 'Tab stays in the dialog'); }
    await page.key('Escape'); assert.equal(await page.eval('document.activeElement.classList.contains("help-btn")'), true, 'focus returns');
    await page.close();
  },

  async 'names and announcements: cells, pause, clock'() {
    const page = await withSaves([save('easy_1')], 'easy_1');
    const name = i => page.eval(`document.querySelectorAll('.cell')[${i}].getAttribute('aria-label')`);
    assert.equal(await page.count('.sudoku-grid[role=grid] > [role=row]'), 9); assert.equal(await page.count('[role=row] > [role=gridcell]'), 81);
    assert.equal(await name(0), 'Row 1, column 1, 5, given');
    assert.equal(await name(2), 'Row 1, column 3, empty, notes 1, 2, 4');
    await page.cell(2); await page.number(4); assert.equal(await name(2), 'Row 1, column 3, 4, entered by you');
    await page.until('/Row 1, column 3, 4/.test(document.querySelector("#announcer").textContent)', 'the move to be announced');
    await page.cell(3); await page.number(9); assert(/wrong number/.test(await name(3)), await name(3));
    await sleep(200); const live = () => page.eval('[...document.querySelectorAll("[aria-live],[role=status],[role=alert]")].map(e => e.id + e.textContent).join("|")');
    await page.until('!document.querySelector(".toast")'); const said = await live(); await page.eval('window.__cell = document.querySelector(".cell")');
    const clock = await page.text('.timer'); await sleep(2200);
    assert.notEqual(await page.text('.timer'), clock); assert.equal(await live(), said, 'the clock is not announced');
    assert(await page.eval('window.__cell.isConnected'), 'the clock does not rebuild the board');
    await page.click('.pause-btn');
    const tree = JSON.stringify((await page.call('Accessibility.getFullAXTree')).nodes.filter(n => !n.ignored).map(n => n.name?.value));
    assert(!/column \d/.test(tree), 'paused cells are out of the accessibility tree'); assert(/Resume/.test(tree));
    assert.equal(await page.eval('document.querySelector(".sudoku-grid").textContent.trim()'), '');
    assert.equal(await page.eval('document.activeElement.dataset.key'), 'resume');
    await page.key('Enter'); assert.equal(await page.count('.pause-overlay'), 0);
    const unnamed = await page.eval('[...document.querySelectorAll("button, a, input, textarea, [role=dialog]")].filter(e => !(e.getAttribute("aria-label") || e.getAttribute("aria-labelledby") || e.textContent.trim() || e.title)).map(e => e.className)');
    assert.deepEqual(unnamed, []);
    await page.goto('/de/'); await page.until('document.querySelectorAll(".cell").length === 81');
    assert.equal(await name(0), 'Zeile 1, Spalte 1, 5, vorgegeben'); assert.equal(await page.eval('document.documentElement.lang'), 'de');
    await page.close();
  },

  async 'modes: labels, lock, release, and what multi-select removes'() {
    const page = await withSaves([save('easy_1')], 'easy_1', { width: 390, height: 844 });
    const pressed = () => page.eval('[...document.querySelectorAll(".controls [aria-pressed=true]")].map(e => e.textContent.trim())');
    assert.deepEqual(await pressed(), ['Place']);
    await page.number(4); assert(/4 is locked/.test(await page.text('.action-text')));
    assert.equal(await page.count('.num-btn.primary .icon'), 1, 'the lock is shown');
    await page.click('.clear-btn'); assert.equal(await page.count('.num-btn.primary, .clear-btn'), 0);
    await page.click('.notes-btn'); assert.deepEqual(await pressed(), ['Notes']);
    await page.click('.multi-notes-btn'); assert.deepEqual(await pressed(), ['Multi']);
    await page.number(1); await page.number(2);
    assert(/remove its notes 1, 2/.test(await page.text('.action-text')));
    await page.click('.clr-oth-btn'); assert(/except 1, 2/.test(await page.text('.action-text')));
    await page.cell(2); assert.deepEqual((await page.eval(`[...document.querySelectorAll('.cell')[2].querySelectorAll('.candidate:not(.hidden)')].map(e => e.textContent).join('')`)), '12');
    await page.click('.undo-btn');
    await page.click('.clr-sel-btn'); await page.cell(2);
    assert.equal(await page.eval(`[...document.querySelectorAll('.cell')[2].querySelectorAll('.candidate:not(.hidden)')].map(e => e.textContent).join('')`), '4');
    await page.click('.place-btn'); assert.deepEqual(await pressed(), ['Place']);
    await page.close();
  },

  async 'touch: a swipe over the board, pad or Erase changes nothing'() {
    const page = await withSaves([save('easy_1')], 'easy_1', { width: 390, height: 844 });
    await page.call('Emulation.setTouchEmulationEnabled', { enabled: true });
    const touch = (type, points) => page.call('Input.dispatchTouchEvent', { type, touchPoints: points });
    const spot = (selector, i) => page.eval(`(() => { const r = document.querySelectorAll('${selector}')[${i}].getBoundingClientRect(); return { x: r.x + r.width / 2, y: r.y + r.height / 2 }; })()`);
    const tap = async (selector, i) => { const at = await spot(selector, i); await touch('touchStart', [at]); await touch('touchEnd', []); await sleep(60); };
    await tap('.cell', 2); await tap('.num-btn', 3); assert.equal((await page.values())[2], '4', 'taps work');
    const before = (await page.current()).currentState;
    await tap('.cell', 2);
    for (const [selector, i] of [['.erase-btn', 0], ['.num-btn', 0], ['.cell', 3], ['.undo-btn', 0]]) for (const [dx, dy] of [[0, -40], [40, 0]]) {
      const at = await spot(selector, i); await touch('touchStart', [at]);
      for (const part of [.25, .6, 1]) await touch('touchMove', [{ x: at.x + dx * part, y: at.y + dy * part }]);
      await touch('touchEnd', []); await sleep(60);
      assert.equal((await page.current()).currentState, before, `swipe from ${selector}`);
      assert.equal(await page.count('.num-btn.primary'), 0, `swipe from ${selector} locked a digit`);
    }
    const at = await spot('.num-btn', 0); await touch('touchStart', [at]); await touch('touchCancel', []); await sleep(60);
    assert.equal((await page.current()).currentState, before, 'a cancelled touch');
    await page.close();
  },

  async 'layout: board size, controls in view, touch targets, rotation'() {
    const page = await withSaves([save('easy_1')], 'easy_1', { width: 390, height: 844 });
    for (const [w, h, least] of [[390, 844, 360], [360, 640, 335], [320, 568, 295], [844, 390, 365], [568, 320, 290], [768, 1024, 709], [1366, 768, 478], [1920, 1080, 759], [390, 844, 360]]) {
      await page.size(w, h); await sleep(250); // no reload: this is also the resize and rotation check
      const where = `${w}x${h}`; const box = await bounds(page);
      assert(box.board.width >= least, `${where}: board ${box.board.width}`);
      assert(Math.abs(box.board.width - box.board.height) < 1 && box.cells.every(c => Math.abs(c.width - c.height) < 0.6), `${where}: not square`);
      for (const part of [box.board, ...box.controls, ...box.keys]) assert(part.x >= 0 && part.y >= 0 && part.x + part.width <= w + .5 && part.y + part.height <= h + .5, `${where}: out of view ${JSON.stringify(part)}`);
      assert(box.overflow <= 0, `${where}: overflow`);
      assert.equal(await page.eval('(() => { const e = document.querySelector(".game-wrapper"); return e.scrollHeight - e.clientHeight; })()'), 0, `${where}: scrolls`);
      assert([...box.controls, ...box.keys].every(k => k.height >= 44), `${where}: controls are at least 44px high`);
      if (w <= 390) { assert.equal(new Set(box.keys.map(k => k.y)).size, 1, 'one row of digits'); assert(box.keys[0].width >= (w - 20) / 9 - 4, `${where}: key ${box.keys[0].width}`); }
    }
    // 200% zoom of a 1366x768 window, and of a 1280x600 one: everything can be reached by scrolling down
    for (const [w, h] of [[683, 384], [640, 300], [320, 256]]) {
      await page.size(w, h); await sleep(250); const box = await bounds(page);
      assert(box.overflow <= 0, `${w}x${h}: overflow`); assert(box.board.width >= 220);
      await page.click('.num-btn', 8); await page.click('.clear-btn'); await page.click('.cell', 2); await page.key('Escape');
      await page.click('.menu-btn'); await page.key('Escape'); await page.click('.pause-resume');
    }
    await page.close();
  },

  async 'hints: placement, narrow fallback, and diagrams that stay on the pencil marks'() {
    const page = await withSaves([save('easy_1', { puzzleString: CHAIN_BOARD, currentState: CHAIN_BOARD + '0'.repeat(729), solution: null })], 'easy_1');
    const aligned = where => page.eval(`(() => { // every dot of the diagram against the pencil mark below it
      const marks = [...document.querySelectorAll('.candidate:not(.hidden)')].map(e => e.getBoundingClientRect()).map(r => [r.x + r.width / 2, r.y + r.height / 2]);
      const dots = [...document.querySelectorAll('.chain-lines-overlay circle')].map(e => e.getBoundingClientRect()).map(r => [r.x + r.width / 2, r.y + r.height / 2]);
      return { dots: dots.length, hints: document.querySelector('.hint-sidebar, .hint-card').innerText, off: Math.max(...dots.map(d => Math.min(...marks.map(m => Math.hypot(d[0] - m[0], d[1] - m[1]))))) }; })()`)
      .then(r => { assert(r.dots >= 4, `${where}: ${r.dots} dots in ${r.hints}`); assert(r.off < 1.2, `${where}: diagram is ${r.off}px off`); });
    const showChain = async () => {
      for (let i = 0; i < 12 && await page.count('.chain-lines-overlay circle') < 4; i++)
        await page.eval(`(document.querySelectorAll('.hint-item-header')[${i}] || document.querySelector('.hint-card-header .hint-nav-btn:last-of-type') || document.querySelectorAll('.hint-card .hint-nav-btn')[1]).click()`);
    };
    for (const [placement, w, h, sidebar] of [['AUTO', 1366, 768, true], ['AUTO', 390, 844, false], ['AUTO', 768, 1024, false], ['SIDEBAR', 768, 1024, true],
      ['SIDEBAR', 390, 844, false], ['BELOW', 1366, 768, false], ['AUTO', 844, 390, false], ['AUTO', 320, 568, false]]) {
      const where = `${placement} ${w}x${h}`;
      await page.size(w, h); await page.eval(`localStorage.setItem('nice_sudoku_hint_placement', '${placement}')`); await page.reload();
      await page.until('!document.querySelector(".hint-btn").classList.contains("disabled")'); await page.click('.hint-btn');
      await page.until('document.querySelector(".hint-item, .hint-nav-btn")', `hints ${where}`);
      assert.deepEqual([await page.count('.hint-sidebar'), await page.count('.hint-card')], sidebar ? [1, 0] : [0, 1], where);
      await showChain(); await aligned(where);
      const box = await bounds(page); assert(box.overflow <= 0, `${where}: overflow`); assert(box.board.width >= 240, `${where}: board ${box.board.width}`);
      const panel = await page.eval('(() => { const r = document.querySelector(".hint-sidebar, .hint-card").getBoundingClientRect(); return [r.x, r.right, r.height]; })()');
      assert(panel[0] >= 0 && panel[1] <= w && panel[2] >= 120, `${where}: panel ${panel}`);
      await page.eval('document.documentElement.style.fontSize = "24px"'); await sleep(250); await aligned(`${where}, 150% text`);
      await page.eval('document.documentElement.style.fontSize = ""');
      await page.size(h, w); await sleep(250); await aligned(`${where}, rotated`); assert((await bounds(page)).overflow <= 0, `${where} rotated: overflow`);
    }
    await page.close();
  },

  async 'every language: controls fit, nothing is missing, coordinates stay left to right'() {
    const page = await withSaves([save('easy_1')], 'easy_1', { width: 320, height: 568 });
    for (const language of ['de', 'zh', 'hi', 'fr', 'ar', 'bn', 'ru', 'pt', 'ur', 'es', 'en']) {
      await page.goto(`/${language}/`); await page.until(`document.querySelectorAll('.cell').length === 81 && document.documentElement.lang === '${language}'`); await page.key('Escape');
      const rtl = ['ar', 'ur'].includes(language);
      assert.equal(await page.eval('document.documentElement.dir'), rtl ? 'rtl' : 'ltr');
      assert(await page.eval('(() => { const c = document.querySelectorAll(".cell"), k = document.querySelectorAll(".num-btn"); return c[0].getBoundingClientRect().x < c[8].getBoundingClientRect().x && k[0].getBoundingClientRect().x < k[8].getBoundingClientRect().x; })()'), `${language}: column 1 and digit 1 are on the left`);
      await page.click('.multi-notes-btn'); await page.number(1); await page.number(2);
      const cut = await page.eval('[...document.querySelectorAll(".tool-label, .action-btn, .action-text")].filter(e => e.scrollWidth > e.clientWidth + 1 && getComputedStyle(e).display !== "inline").map(e => e.textContent)');
      assert.deepEqual(cut, [], `${language}: text does not fit`);
      const tools = await page.eval('[...document.querySelectorAll(".tool")].map(e => { const t = e.getBoundingClientRect(), l = e.querySelector(".tool-label").getBoundingClientRect(); return l.left >= t.left - 1 && l.right <= t.right + 1 && l.bottom <= t.bottom + 1; })');
      assert(tools.every(Boolean), `${language}: a label leaves its button`);
      await page.click('.multi-notes-btn'); await page.click('.menu-btn');
      const text = await page.eval('document.querySelector("#app").innerText'); assert(!/\[ui\.|\{\{/.test(text), `${language}: ${text.match(/.*(\[ui\.|\{\{).*/)?.[0]}`);
      for (const key of ['t', 's', 'b']) {
        await visit(page, key); await page.until(`document.querySelector('${{ t: '.calendar', s: '.progress-screen', b: '.category-progress' }[key]}')`); if (key === 's') await page.click('[data-key="source-library"]');
        const words = await page.eval('document.querySelector("#app").innerText + [...document.querySelectorAll("[aria-label]")].map(e => e.getAttribute("aria-label")).join("\\n")');
        assert(!/\[ui\.|\{\{|undefined/.test(words), `${language} ${key}: ${words.match(/.*(\[ui\.|\{\{|undefined).*/)?.[0]}`);
        assert((await bounds(page)).overflow <= 0, `${language} ${key}: overflow`);
        const wide = await page.eval('[...document.querySelectorAll("button, dt, dd, th, .toggle-label")].filter(e => e.scrollWidth > e.clientWidth + 1 && e.clientWidth).map(e => e.className + ": " + e.textContent)'); assert.deepEqual(wide, [], `${language} ${key}: text does not fit`);
        if (shots) { await sleep(300); mkdirSync(shots, { recursive: true }); writeFileSync(join(shots, `screen-${key}-${language}.png`), Buffer.from((await page.call('Page.captureScreenshot', { captureBeyondViewport: true, clip: { x: 0, y: 0, width: 320, height: 1300, scale: 1 } })).data, 'base64')); }
      }
      await visit(page, 'm'); await page.click('[data-key="ui.presets.title"]'); await page.click('.preset-btn', 0);
      const box = await bounds(page); assert(box.overflow <= 0, `${language}: overflow in play styles`); assert(!/\[ui\.|\{\{/.test(await page.text('.preset-modal')));
      if (shots) { await sleep(300); mkdirSync(shots, { recursive: true }); writeFileSync(join(shots, `styles-${language}.png`), Buffer.from((await page.call('Page.captureScreenshot')).data, 'base64')); }
    }
    await page.close();
  },

  async 'daily: the board of the day, apart from the library game with the same board'() {
    const page = await at('2026-12-24T12:00', [save('easy_1')], 'easy_1');
    await page.click('.menu-btn'); assert(/December 24, 2026/.test(await page.text('.daily-card')) && /Tough/.test(await page.text('.daily-card')));
    await page.click('[data-key="daily-play"]'); await page.until('document.querySelectorAll(".cell").length === 81');
    const day = await daily(page, '2026-12-24'); assert.equal(day.boardId, 'tough_67');
    const board = JSON.parse(readFileSync(join(roots[1], 'puzzles/tough.json'))).puzzles.find(p => p.puzzleId === 67);
    assert.equal(day.puzzleString, board.givens.replaceAll('.', '0')); assert(/Daily · Dec 24, 2026/.test(await page.text('.game-header')));
    const [first, second] = empties(day.puzzleString);
    await page.cell(first); await page.key('n'); await page.number(1); await page.key('n');
    const noted = await daily(page, '2026-12-24'); assert.notEqual(noted.currentState, day.currentState);
    assert.deepEqual(Object.keys(await page.saves()), ['easy_1'], 'not among the library games');
    // The same puzzle from the library
    await visit(page, 'b'); await page.click('.tab-btn', 3); await page.until('document.querySelectorAll(".puzzle-item").length === 100');
    await page.click('.puzzle-list .play-btn', 66); await page.until('localStorage.getItem("nice_sudoku_current_game") === "tough_67"');
    const fresh = await page.current(); assert.equal(fresh.puzzleString, day.puzzleString); assert.equal(fresh.currentState, day.currentState, 'no notes from the daily game');
    await page.cell(second); await page.number(+fresh.solution[second]);
    const library = (await page.current()).currentState;
    // Back to the daily one and to its end
    await visit(page, 't'); assert.equal(await page.text('[data-key="daily-play"]'), 'Continue'); await page.click('[data-key="daily-play"]');
    assert.equal((await daily(page, '2026-12-24')).currentState, noted.currentState);
    await solve(page); await page.until('document.querySelector(".completion-modal")', 'the completion dialog');
    assert(/puzzle of Dec 24, 2026/.test(await page.text('.completion-modal'))); assert.equal(await page.count('.completion-modal .streak'), 0, 'no streak unless asked for');
    assert.equal((await page.saves()).tough_67.currentState, library); assert.equal((await page.saves()).tough_67.isCompleted, false);
    assert.deepEqual((await stored(page, 'result_')).map(r => [r.id, r.boardId, r.dailyDate, r.completedOn]), [['daily_2026-12-24#0', 'tough_67', '2026-12-24', '2026-12-24']]);
    await page.click('.completion-modal .next-btn'); await page.until('localStorage.getItem("nice_sudoku_current_game") !== "daily_2026-12-24"');
    assert.equal((await page.current()).puzzleId, 'tough_1', 'on to the library, not to tomorrow');
    await visit(page, 't'); assert.equal(await page.text('[data-key="daily-play"]'), 'Review'); assert.equal(await page.count('[data-key="day-2026-12-24"].completed'), 1);
    await page.key('Escape'); await visit(page, 'b'); await page.click('.tab-btn', 3);
    assert(/0 of 100 solved/.test(await page.text('.category-progress')), 'a daily does not complete the library puzzle');
    await page.close();
  },

  async 'daily: midnight changes the card but never the open puzzle'() {
    const page = await at('2026-12-31T23:59:52', [save('easy_1')], 'easy_1');
    await visit(page, 't'); await page.click('[data-key="show-streak"]'); await page.click('[data-key="daily-play"]');
    await page.until('document.querySelectorAll(".cell").length === 81'); await page.eval('document.querySelector(".cell").__same = true');
    await page.until('new Date().getFullYear() === 2027', 'midnight'); await sleep(400);
    assert(await page.eval('document.querySelector(".cell").__same'), 'the board was redrawn');
    await solve(page); await page.until('document.querySelector(".completion-modal")');
    assert.deepEqual((await stored(page, 'result_')).map(r => [r.dailyDate, r.completedOn]), [['2026-12-31', '2027-01-01']]);
    assert.equal(await page.count('.completion-modal .streak'), 0, 'late, so no streak'); await page.click('.completion-modal .close-btn');
    await visit(page, 't'); assert(/January 1, 2027/.test(await page.text('.daily-card'))); assert.match(await page.text('.streak'), /0 days/);
    assert.equal(await page.eval('document.querySelector("#calendar-month").textContent'), 'January 2027');
    // A menu left open over midnight, and a device that slept through it
    await setClock(page, '2027-01-01T23:59:58'); await page.reload(); await dismiss(page); await visit(page, 'm');
    assert(/January 1/.test(await page.text('.daily-card'))); await page.until('/January 2/.test(document.querySelector(".daily-card").textContent)', 'the card to change at midnight');
    await page.eval('__setClock(new Date(2027, 0, 5, 9).getTime()); document.dispatchEvent(new Event("visibilitychange"))');
    assert(/January 5/.test(await page.text('.daily-card')), await page.text('.daily-card'));
    // Local dates in time zones that change their clocks at midnight or in the night
    for (const [zone, moment, day] of [['America/New_York', '2027-03-14T00:30', 'March 14'], ['America/New_York', '2027-11-07T23:30', 'November 7'], ['Africa/Cairo', '2027-04-30T01:30', 'April 30'],
      ['Pacific/Kiritimati', '2028-02-29T00:01', 'February 29'], ['Pacific/Pago_Pago', '2027-12-31T23:58', 'December 31']]) {
      await page.call('Emulation.setTimezoneOverride', { timezoneId: zone }); await setClock(page, moment); await page.reload(); await dismiss(page); await visit(page, 'm');
      assert((await page.text('.daily-card')).includes(day), `${zone} ${moment}: ${await page.text('.daily-card')}`);
    }
    await page.close();
  },

  async 'daily: calendar practice with the keyboard, closed future, optional streak'() {
    const page = await at('2026-12-24T12:00', [save('easy_1')], 'easy_1');
    await visit(page, 't'); await page.until('document.querySelector(".calendar")');
    const focus = () => page.eval('document.activeElement.dataset.key');
    await page.eval('document.querySelector("[data-key=\'day-2026-12-24\']").focus()');
    assert.equal(await page.count('.day[tabindex="0"]'), 1);
    await page.key('ArrowRight'); assert.equal(await focus(), 'day-2026-12-24', 'tomorrow is closed');
    await page.key('ArrowUp'); await page.key('ArrowLeft'); assert.equal(await focus(), 'day-2026-12-16');
    assert(/December 16/.test(await page.text('.daily-card')) && /practice/.test(await page.text('.daily-card')));
    assert(await page.eval('document.querySelector("[data-key=\'day-2026-12-25\']").disabled'));
    const names = await page.eval('[..."day-2026-12-16,day-2026-12-24,day-2026-12-25".split(",")].length && ["2026-12-16", "2026-12-24", "2026-12-25"].map(d => document.querySelector(`[data-key="day-${d}"]`).getAttribute("aria-label"))');
    assert(/Wednesday.*Medium.*Not played/.test(names[0]) && /Today/.test(names[1]) && /Not available yet/.test(names[2]), names);
    await page.click('[data-key="daily-play"]'); await page.until('document.querySelectorAll(".cell").length === 81'); await solve(page);
    await page.until('document.querySelector(".completion-modal .calendar-btn")'); await page.click('.calendar-btn');
    assert.equal(await page.count('[data-key="day-2026-12-16"].completed .day-mark svg'), 1, 'an icon, not only a colour');
    assert.equal(await page.count('.streak'), 0); await page.click('[data-key="show-streak"]'); assert.match(await page.text('.streak'), /0 days/);
    await page.click('[data-key="ui.daily.previousMonth"]'); assert.equal(await page.text('#calendar-month'), 'November 2026');
    assert.equal(await page.count('.day:not([disabled])'), 1, 'only the first date'); await page.click('[data-key="ui.daily.previousMonth"]'); assert.equal(await page.text('#calendar-month'), 'November 2026');
    await page.close();
  },

  async 'daily: the fullest completion dialog fits a small phone in every language'() {
    const page = await at('2026-12-24T12:00', [save('easy_1')], 'easy_1', { width: 320, height: 568 });
    await visit(page, 't'); await page.click('[data-key="daily-play"]'); await page.until('document.querySelectorAll(".cell").length === 81');
    const game = await daily(page, '2026-12-24'); const last = empties(game.puzzleString)[0]; const digit = game.solution[last];
    const slower = { id: 'daily_2026-12-17#0', source: 'DAILY', boardId: 'tough_1', category: 'TOUGH', timeMs: 5025000, comparable: true, completedAt: 1, completedOn: '2026-12-17', dailyDate: '2026-12-17' };
    for (const language of ['de', 'zh', 'hi', 'fr', 'ar', 'bn', 'ru', 'pt', 'ur', 'es', 'en']) {
      await page.goto('/manifest.json');
      await page.eval(`Object.keys(localStorage).filter(k => k.startsWith('nice_sudoku_result_')).forEach(k => localStorage.removeItem(k)); localStorage.setItem('nice_sudoku_show_streak', 'true');
        localStorage.setItem('nice_sudoku_result_${slower.id}', ${JSON.stringify(JSON.stringify(slower))}); localStorage.setItem('nice_sudoku_current_game', 'daily_2026-12-24');
        localStorage.setItem('nice_sudoku_daily_game_2026-12-24', ${JSON.stringify(JSON.stringify({ ...game, elapsedTimeMs: 1000, currentState: game.solution.slice(0, last) + '0' + game.solution.slice(last + 1) + '0'.repeat(729) }))})`);
      await page.goto(`/${language}/`); await page.until(`document.querySelectorAll('.cell').length === 81 && document.documentElement.lang === '${language}'`); await dismiss(page);
      const title = await page.eval('(() => { const e = document.querySelectorAll(".header-brand > *"); return [...e].filter(e => e.scrollWidth > e.clientWidth + 1).map(e => e.textContent); })()'); assert.deepEqual(title, [], `${language}: title is cut off`);
      if (shots) { mkdirSync(shots, { recursive: true }); writeFileSync(join(shots, `daily-game-${language}.png`), Buffer.from((await page.call('Page.captureScreenshot')).data, 'base64')); }
      await page.number(+digit); await page.cell(last); await page.until('document.querySelector(".completion-modal")');
      assert.equal(await page.count('.personal-best'), 1); assert.equal(await page.count('.streak'), 1);
      assert(!/\[ui\.|\{\{|undefined/.test(await page.text('.completion-modal')), await page.text('.completion-modal')); await sleep(400);
      if (shots) writeFileSync(join(shots, `daily-completed-${language}.png`), Buffer.from((await page.call('Page.captureScreenshot')).data, 'base64'));
      const box = await page.eval(`(() => { const m = document.querySelector('.completion-modal'); return { fits: m.scrollHeight <= m.clientHeight + 1 && m.scrollWidth <= m.clientWidth + 1, out: [...m.querySelectorAll('button')].map(b => b.getBoundingClientRect()).filter(r => r.left < 0 || r.right > 320 || r.bottom > 568).length }; })()`);
      assert.deepEqual(box, { fits: true, out: 0 }, language);
    }
    await page.close();
  },

  async 'daily and progress: well filled, all themes, readable, at 200% zoom, by keyboard alone'() {
    const page = await at('2026-12-24T12:00', [save('easy_1'), save('custom_7', { category: 'CUSTOM', title: 'A puzzle of my own with a rather long name', isCompleted: true })], 'easy_1');
    const result = (id, more) => ({ id, comparable: true, hintRequests: 2, mistakes: 1, mistakesChecked: true, completedAt: Date.parse(more.completedOn), ...more });
    const results = [...Array(20)].map((_, i) => { const date = `2026-12-${String(i + 4).padStart(2, '0')}`; return result(`daily_${date}#0`, { source: 'DAILY', boardId: `tough_${i + 1}`, category: ['EASY', 'MEDIUM', 'TOUGH', 'EXPERT'][i % 4], timeMs: 400000 + i * 61000, completedOn: i === 3 ? '2026-12-24' : date, dailyDate: date }); });
    results.push(result('easy_9#0', { source: 'LIBRARY', boardId: 'easy_9', category: 'EASY', timeMs: 7325000, completedOn: '2026-12-20' }));
    await page.eval(`for (const r of ${JSON.stringify(results)}) localStorage.setItem('nice_sudoku_result_' + r.id, JSON.stringify(r)); localStorage.setItem('nice_sudoku_show_streak', 'true')`);
    // The lowest contrast of any text, with translucent colours laid over the page's own
    const faint = () => page.eval(`(() => { const parse = c => { const n = c.match(/[\\d.]+/g).map(Number); return [n[0], n[1], n[2], n[3] ?? 1]; };
      const over = (a, b) => [0, 1, 2].map(i => a[i] * a[3] + b[i] * (1 - a[3])).concat(1); const lum = c => { const f = c.slice(0, 3).map(v => { v /= 255; return v <= .03928 ? v / 12.92 : ((v + .055) / 1.055) ** 2.4; }); return .2126 * f[0] + .7152 * f[1] + .0722 * f[2]; };
      const root = getComputedStyle(document.documentElement); const base = parse(root.getPropertyValue('--colour-bg-primary')); const found = [];
      for (const e of document.querySelectorAll('.daily *, .progress-screen *')) { if (e.closest('[disabled], [aria-disabled=true], [aria-hidden=true]') || ![...e.childNodes].some(n => n.nodeType === 3 && n.data.trim()) || !e.getClientRects().length) continue;
        const chain = []; for (let p = e; p && p !== document.body; p = p.parentElement) chain.unshift(parse(getComputedStyle(p).backgroundColor)); const bg = chain.reduce((b, c) => over(c, b), base); const fg = over(parse(getComputedStyle(e).color), bg);
        const [x, y] = [lum(fg), lum(bg)]; const ratio = (Math.max(x, y) + .05) / (Math.min(x, y) + .05); if (ratio < 4.5) found.push(e.className + ' ' + e.textContent.slice(0, 20) + ' ' + ratio.toFixed(2)); }
      return found; })()`);
    const full = async name => { if (!shots) return; mkdirSync(shots, { recursive: true }); await sleep(300); writeFileSync(join(shots, `${name}.png`), Buffer.from((await page.call('Page.captureScreenshot')).data, 'base64')); };
    for (const theme of ['DARK', 'BLUE', 'LIGHT', 'EPAPER']) {
      await page.size(390, 1500); await page.eval(`localStorage.setItem('nice_sudoku_theme', '${theme}')`); await page.reload(); await dismiss(page);
      await visit(page, 't'); assert.equal(await page.count('.day.completed'), 20); assert.match(await page.text('.streak'), /Current streak: 16 days/);
      await page.eval('document.querySelector("[data-key=\'day-2026-12-07\']").focus()'); await page.key('ArrowLeft'); await sleep(300);
      assert.deepEqual(await faint(), [], `${theme} daily`); await full(`filled-daily-${theme}`);
      await visit(page, 's'); await page.click('[data-key="source-daily"]'); await sleep(300); assert.deepEqual(await faint(), [], `${theme} progress`); await full(`filled-progress-${theme}`);
      assert.equal(await page.count('.recent li'), 10); assert.equal(await page.count('.difficulty-group'), 4);
    }
    // Windows of 200% zoom: nothing sticks out, and everything can be scrolled to and clicked
    for (const [w, h] of [[683, 384], [640, 300], [320, 256]]) {
      await page.size(w, h); await visit(page, 't'); await page.click('[data-key="day-2026-12-04"]'); await page.click('[data-key="ui.daily.previousMonth"]'); await page.click('[data-key="show-streak"]'); assert((await bounds(page)).overflow <= 0, `${w}x${h} daily`);
      await visit(page, 's'); await page.click('[data-key="source-custom"]'); await page.click('[data-key="clear-stats"]'); assert.equal(await page.count('.confirm-modal'), 1); await page.key('Escape'); assert((await bounds(page)).overflow <= 0, `${w}x${h} progress`);
      assert.equal(await page.eval('document.activeElement.dataset.key'), 'clear-stats', 'focus comes back');
    }
    // Tab and Enter only, from the board to a past puzzle
    await page.size(1366, 768); await page.key('Escape'); if (await page.count('.pause-overlay')) await page.key('p');
    const tabTo = async key => { for (let i = 0; i < 60; i++) { if (await page.eval('document.activeElement.dataset.key') === key) return; await page.key('Tab'); } throw new Error(`Tab does not reach ${key}`); };
    await tabTo('menu'); await page.key('Enter'); await tabTo('daily-calendar');
    assert(await page.eval('(() => { const s = getComputedStyle(document.activeElement); return s.outlineStyle !== "none" && parseFloat(s.outlineWidth) >= 2; })()'), 'visible focus');
    await page.key('Enter'); await tabTo('day-2026-12-24'); await page.key('ArrowUp'); await page.key('ArrowUp'); await page.key('ArrowUp'); await page.key('ArrowLeft'); await page.key('Tab');
    for (let i = 0; i < 8 && await page.eval('document.activeElement.dataset.key') !== 'daily-play'; i++) await page.key('Tab', 8);
    assert.equal(await page.text('.daily-card .daily-date'), 'Wednesday, December 2, 2026'); await page.key('Enter'); await page.until('localStorage.getItem("nice_sudoku_current_game") === "daily_2026-12-02"');
    await page.close();
  },

  async 'bookmarks: board, list, filter, deleted import'() {
    const page = await withSaves([save('easy_1'), save('custom_7', { category: 'CUSTOM', title: 'Mine' })], 'easy_1');
    await page.click('.game-header .bookmark-btn'); assert.equal(await page.eval('document.querySelector(".game-header .bookmark-btn").getAttribute("aria-pressed")'), 'true');
    assert.equal(await page.eval('document.activeElement.dataset.key'), 'bookmark-easy_1', 'focus stays on the switch');
    await page.eval('localStorage.setItem("nice_sudoku_custom_puzzles", JSON.stringify([{ id: "custom_7", puzzleString: "' + PUZZLE + '", difficulty: 0, category: "CUSTOM", title: "Mine" }])); localStorage.setItem("nice_sudoku_bookmark_easy_999", "1")');
    await visit(page, 'b'); await page.click('.tab-btn', 4); await page.until('document.querySelectorAll(".puzzle-item").length === 64'); await page.click('.puzzle-item .bookmark-btn', 8);
    await page.click('.tab-btn', 7); await page.click('.puzzle-item .bookmark-btn');
    await page.click('[data-key="bookmark-filter"]'); await page.until('document.querySelectorAll(".puzzle-list .bookmark-btn").length === 4', 'four bookmarks');
    assert(/no longer available/.test(await page.text('.puzzle-list')) && /Mine/.test(await page.text('.puzzle-list')));
    await page.key('Escape'); await page.reload(); await dismiss(page); assert.equal(await page.count('.bookmark-btn.on'), 1, 'kept');
    await page.click('.bookmark-btn'); assert.equal((await page.saves()).easy_1.puzzleId, 'easy_1', 'the game stays');
    assert.equal(await page.eval('localStorage.getItem("nice_sudoku_bookmark_easy_1")'), null);
    await page.close();
  },

  async 'progress: results, personal best, undo, restart, clear'() {
    const page = await withSaves([save('easy_1', { ...oneLeft, elapsedTimeMs: 90000 }), save('easy_2', { ...oneLeft, elapsedTimeMs: 60000 }), save('easy_3', { ...oneLeft, elapsedTimeMs: 90000 })], 'easy_1');
    const finish = async () => { await page.number(5); await page.cell(0); await page.until('document.querySelector(".completion-modal")'); };
    const resume = async id => { await visit(page, 'b'); await page.eval(`document.querySelector('[data-key="bookmark-easy_${id}"]').closest('.puzzle-item').querySelector('.play-btn').click()`); await page.until(`localStorage.getItem('nice_sudoku_current_game') === 'easy_${id}'`); };
    await visit(page, 's'); assert(/Nothing here yet/.test(await page.text('.progress-screen'))); await page.key('Escape');
    await visit(page, 'p'); if (await page.count('.pause-overlay')) await page.key('p');
    await finish(); assert.equal(await page.count('.personal-best'), 0, 'the first time is no record'); await page.key('Escape');
    await page.key('z', 2); await finish(); await page.key('Escape'); assert.equal((await stored(page, 'result_')).length, 1, 'undo and solve again');
    await resume(2); await finish(); assert.match(await page.text('.personal-best'), /Personal best for Easy: (29|30|31)s faster!/); await page.key('Escape');
    await resume(3); await finish(); assert.equal(await page.count('.personal-best'), 0); await page.key('Escape');
    await page.reload(); await dismiss(page); assert.equal(await page.count('.personal-best'), 0); assert.equal((await stored(page, 'result_')).length, 3, 'a reload adds nothing');
    await visit(page, 's'); await page.click('[data-key="source-library"]');
    const text = await page.text('.progress-screen'); assert(/3 of 200 solved/.test(text) && /from 3 times/.test(text), text); assert.equal(await page.count('.recent li'), 3);
    const games = await page.eval('localStorage.getItem("nice_sudoku_saved_games")');
    await page.click('[data-key="clear-stats"]'); await page.key('Escape'); assert.equal((await stored(page, 'result_')).length, 3, 'cancel');
    await page.click('[data-key="clear-stats"]'); await page.click('.confirm-modal .next-btn'); assert.equal((await stored(page, 'result_')).length, 0);
    assert.equal(await page.eval('localStorage.getItem("nice_sudoku_saved_games")'), games, 'games stay');
    await page.reload(); await dismiss(page); assert.equal((await stored(page, 'result_')).length, 0, 'and nothing is taken over again');
    await page.close();
  },

  async 'update: a daily game resumes offline'() {
    const page = await at('2026-12-24T12:00', [save('easy_1')], 'easy_1');
    await page.until('navigator.serviceWorker?.controller', 'the service worker'); await page.until('caches.keys().then(k => k.length === 1)');
    await visit(page, 't'); await page.click('[data-key="daily-play"]'); await page.until('document.querySelectorAll(".cell").length === 81');
    const cell = empties((await daily(page, '2026-12-24')).puzzleString)[0]; const digit = (await daily(page, '2026-12-24')).solution[cell]; await page.cell(cell); await page.number(+digit);
    offline = true;
    try {
      await page.reload(); await dismiss(page); assert.equal((await daily(page, '2026-12-24')).currentState[cell], digit);
      assert(/Daily · Dec 24/.test(await page.text('.game-header')), await page.text('.game-header')); await solve(page); await page.until('document.querySelector(".completion-modal")');
      assert.equal((await stored(page, 'result_')).length, 1);
      await page.click('.calendar-btn'); await page.click('[data-key="day-2026-12-22"]'); await page.click('[data-key="daily-play"]'); await page.until('localStorage.getItem("nice_sudoku_current_game") === "daily_2026-12-22"', 'another day, offline');
    } finally { offline = false; }
    await page.close();
  },

  async 'update: storage written by version 1.5.0 is taken over and left as it was'() {
    const before = JSON.parse(readFileSync(join(root, 'scripts/fixtures/storage-1.5.0.json')));
    const page = await openPage('/'); await page.goto('/manifest.json');
    await page.eval(`localStorage.clear(); for (const [k, v] of Object.entries(${JSON.stringify(before)})) localStorage.setItem(k, v)`);
    await page.goto('/'); await page.until('document.querySelectorAll(".cell").length === 81'); await dismiss(page);
    await checkUpgrade(page, before);
    await page.close();
  },
};

/** After an upgrade: games and preferences as before, finished games counted once and without a date. */
async function checkUpgrade(page, before) {
  const games = JSON.parse(before.nice_sudoku_saved_games); const after = await page.saves();
  assert.deepEqual(Object.keys(after).sort(), Object.keys(games).sort());
  for (const [id, game] of Object.entries(games)) for (const field of ['puzzleString', 'currentState', 'solution', 'isCompleted', 'mistakeCount', 'hintCount', 'actionStack', 'title', 'timeUntracked'])
    assert.deepEqual(after[id][field] ?? null, game[field] ?? null, `${id}.${field}`);
  for (const [key, value] of Object.entries(before)) if (!/saved_games|last_seen_version|current_game/.test(key)) assert.equal(await page.eval(`localStorage.getItem(${JSON.stringify(key)})`), value, key);
  const finished = Object.values(games).filter(g => g.isCompleted).map(g => `${g.puzzleId}#0`).sort(); assert(finished.length > 0);
  for (let i = 0; i < 2; i++) {
    const results = await stored(page, 'result_'); assert.deepEqual(results.map(r => r.id).sort(), finished);
    assert(results.every(r => r.completedAt === null && r.completedOn === null && !r.mistakesChecked));
    await page.reload(); await dismiss(page);
  }
}

if (process.env.PREVIOUS_BUILD) scenarios['update: the real previous version, forward, back and forward again'] = async () => {
  const everything = page => page.eval('Object.fromEntries(Object.keys(localStorage).filter(k => k.startsWith("nice_sudoku_")).map(k => [k, localStorage.getItem(k)]))');
  const version = async page => { await page.key('Escape'); return page.eval('localStorage.getItem("nice_sudoku_last_seen_version")'); };
  const load = async (page, dir) => { serving = dir ? [dir] : roots; await page.eval('navigator.serviceWorker.getRegistrations().then(all => Promise.all(all.map(r => r.unregister()))).then(() => caches.keys()).then(k => Promise.all(k.map(c => caches.delete(c))))');
    await page.goto('/'); await page.until('document.querySelector("#app .cell, #app .puzzle-list")'); await dismiss(page); };
  serving = [process.env.PREVIOUS_BUILD];
  try {
    const page = await openPage('/'); assert.equal(await page.count('.bookmark-btn'), 0, 'this is the older version');
    await solve(page); await page.until('document.querySelector(".completion-modal .next-btn")'); await page.click('.completion-modal .next-btn'); await sleep(200);
    const free = empties(await page.values()); await page.cell(free[0]); await page.key('n'); await page.number(3); await page.key('n');
    await page.cell(free[1]); await page.number(+(await page.current()).solution[free[1]]); await page.eval('localStorage.setItem("nice_sudoku_theme", "BLUE")');
    await load(page, process.env.PREVIOUS_BUILD); const old = await everything(page); const oldVersion = await version(page);
    if (process.env.STORAGE_OUT) writeFileSync(process.env.STORAGE_OUT, JSON.stringify(old, null, 1) + '\n');
    await load(page); assert.notEqual(await version(page), oldVersion); await checkUpgrade(page, old);
    await visit(page, 't'); await page.click('[data-key="daily-play"]'); await page.until('localStorage.getItem("nice_sudoku_current_game").startsWith("daily_")'); await solve(page); await page.until('document.querySelector(".completion-modal .close-btn")'); await page.click('.completion-modal .close-btn');
    await page.click('.bookmark-btn'); const newer = await everything(page); assert.equal((await stored(page, 'result_')).length, 2);
    // Back to the older version: it opens, plays, and leaves alone what it does not know
    await load(page, process.env.PREVIOUS_BUILD); assert.equal(await page.count('.bookmark-btn'), 0); const known = JSON.parse(newer.nice_sudoku_saved_games); const kept = await page.saves();
    for (const id of Object.keys(known)) assert.equal(kept[id].currentState, known[id].currentState, id);
    assert(!Object.keys(kept).some(id => id.startsWith('daily_'))); assert.equal(await page.count('.cell'), 81);
    const at = empties(await page.values())[0]; await page.cell(at); await page.number(+(await page.current()).solution[at]);
    await load(page); const last = await everything(page);
    for (const key of Object.keys(newer).filter(k => /_(result|bookmark|daily_game|history)_/.test(k))) assert.equal(last[key], newer[key], key);
    assert.equal((await stored(page, 'result_')).length, 2, 'no result is counted twice');
    await page.close();
  } finally { serving = roots; }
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
  scenarios[`layout: ${theme}, six viewports, dialogs fit`] = async () => {
    if (shots) mkdirSync(shots, { recursive: true });
    const page = await at('2026-12-24T12:00', [save('easy_1', oneLeft), save('easy_2'), ...[3, 4, 5].map(i => save(`easy_${i}`, { ...oneLeft, isCompleted: true, elapsedTimeMs: i * 100000 })), save('hard_1', { ...oneLeft, category: 'HARD', isCompleted: true })], 'easy_1');
    const fits = async where => {
      const over = await page.eval('document.documentElement.scrollWidth - innerWidth');
      assert(over <= 0, `${where}: ${over}px of horizontal overflow`);
    };
    const shot = async name => { if (!shots) return; await sleep(400); /* animations */ writeFileSync(join(shots, `${name}.png`),
      Buffer.from((await page.call('Page.captureScreenshot')).data, 'base64')); };
    await page.eval(`localStorage.setItem('nice_sudoku_theme', '${theme}')`);
    for (const [w, h] of [[320, 568], [390, 844], [844, 390], [768, 1024], [1366, 768], [1920, 1080]]) {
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
      await visit(page, 'm'); await page.until('document.querySelector(".settings")', 'settings'); await fits(`${where} settings`); await shot(`settings-${theme}-${w}`); await page.key('Escape');
      await page.key('p'); await visit(page, 'b'); await page.until('document.querySelector(".puzzle-item")', 'the puzzle browser'); await fits(`${where} browser`); await shot(`browser-${theme}-${w}`);
      await visit(page, 't'); await page.until('document.querySelector(".calendar")'); await fits(`${where} daily`); await shot(`daily-${theme}-${w}`);
      assert(await page.eval('[...document.querySelectorAll(".day, .daily button")].every(b => b.getBoundingClientRect().height >= 44)'), `${where}: calendar targets are at least 44px high`);
      await visit(page, 's'); await page.click('[data-key="source-library"]'); await page.until('/of 30 solved/.test(document.querySelector(".library-progress").textContent)', 'all categories');
      await fits(`${where} progress`); await shot(`progress-${theme}-${w}`); await page.key('Escape'); await page.key('p');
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
