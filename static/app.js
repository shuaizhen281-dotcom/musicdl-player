'use strict';

/* ==================================================================
   声轨 · Soundtrack — 前端
   后端契约保持不变：
     GET  /api/sources · GET /api/search?q=&sources=  (SSE)
     GET  /api/stream|cover|lyric/<token>
     POST /api/download · GET /api/download/<id>/progress (SSE)
     GET  /api/file/<id>
   ================================================================== */

const $ = (s, r = document) => r.querySelector(s);
const $$ = (s, r = document) => [...r.querySelectorAll(s)];
const esc = (s) => String(s ?? '').replace(/[&<>"]/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;' }[c]));

const audio = $('#audio');
const LS = {
  get: (k, d) => { try { return JSON.parse(localStorage.getItem(k)) ?? d; } catch { return d; } },
  set: (k, v) => { try { localStorage.setItem(k, JSON.stringify(v)); } catch { } },
};

const state = {
  tracks: new Map(),      // token -> payload
  queue: [],              // 播放顺序
  current: null,
  es: null,               // 搜索 SSE
  searching: false,
  resultCount: 0,
  kbIndex: -1,
  shuffle: false,
  repeat: 'off',          // off | all | one
  volume: LS.get('st_volume', 0.75),
  muted: false,
  history: LS.get('st_history', []),
};

/* 播放记录 / 队列抽屉的当前页签 */
let activeTab = 'queue';                 // queue | history
let playLog = LS.get('st_played', []) || [];

/* ------------------------------ 图标 ------------------------------ */
const ICON = {
  play: (n = 16) => `<svg viewBox="0 0 24 24" width="${n}" height="${n}"><path d="M8 5v14l11-7z" fill="currentColor"/></svg>`,
  dl: (n = 16) => `<svg viewBox="0 0 24 24" width="${n}" height="${n}"><path d="M12 3v10m0 0l-4-4m4 4l4-4M5 19h14" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"/></svg>`,
};

/* --------------------------- 音乐源 chips --------------------------- */
async function loadSources() {
  let list = [];
  try { list = await fetch('/api/sources').then(r => r.json()); } catch { }
  const wrap = $('#chips');
  wrap.innerHTML = '';
  list.forEach(src => {
    const b = document.createElement('button');
    b.type = 'button';
    b.className = 'chip' + (src.default ? ' on' : '');
    b.dataset.id = src.id;
    b.dataset.short = src.short || '';
    b.innerHTML = `<span class="dot"></span><span>${esc(src.label)}</span><span class="chip-n"></span>`;
    b.onclick = () => {
      b.classList.toggle('on');
      if (!$$('.chip.on').length) b.classList.add('on');
    };
    wrap.appendChild(b);
  });
}

const activeSources = () => $$('.chip.on').map(c => c.dataset.id);
const chipOf = (id) => $(`.chip[data-id="${id}"]`);
const chipOfShort = (s) => $(`.chip[data-short="${s}"]`);
/** 后端 result 事件里的 source 是短名（Migu/Kuwo…），source_done 是类名，两个都要能对上 */
const chipFor = (key) => chipOf(key) || chipOfShort(key);
function setChipState(id, mode, count) {
  const c = chipOf(id);
  if (!c) return;
  c.classList.remove('searching', 'miss');
  const n = $('.chip-n', c);
  n.textContent = '';
  if (mode === 'searching') { c.classList.add('searching'); n.textContent = '…'; }
  else if (mode === 'done') { n.textContent = count ?? 0; }
  else if (mode === 'miss') { c.classList.add('miss'); n.textContent = '×'; }
}
function resetChips() { $$('.chip').forEach(c => { c.classList.remove('searching', 'miss'); $('.chip-n', c).textContent = ''; }); }

/* ------------------------------ 搜索 ------------------------------ */
const input = $('#searchInput');

input.addEventListener('keydown', (e) => {
  if (e.key === 'Enter') { e.preventDefault(); runSearch(); }
  if (e.key === 'Escape') { input.blur(); }
});
input.addEventListener('input', () => { $('#clearBtn').hidden = !input.value; });
$('#clearBtn').onclick = () => { input.value = ''; $('#clearBtn').hidden = true; input.focus(); };

function runSearch() {
  const q = input.value.trim();
  if (!q) { input.focus(); return; }

  stopSearch();
  state.tracks.clear();
  state.queue = [];
  state.resultCount = 0;
  state.kbIndex = -1;
  $('#results').innerHTML = '';
  $('#listHead').hidden = true;
  $('#placeholder').hidden = true;
  showSkeleton(4);
  resetChips();

  const srcs = activeSources();
  srcs.forEach(id => setChipState(id, 'searching'));
  setStatus(true, '搜索中…');

  pushHistory(q);

  const es = new EventSource(`/api/search?q=${encodeURIComponent(q)}&sources=${srcs.join(',')}`);
  state.es = es;
  state.searching = true;

  es.addEventListener('result', (ev) => {
    const t = JSON.parse(ev.data);
    state.tracks.set(t.token, t);
    state.queue.push(t.token);
    if (state.resultCount === 0) { hideSkeleton(); $('#listHead').hidden = false; }
    addRow(t, state.resultCount);
    state.resultCount++;
    $('#listMeta').textContent = `${state.resultCount} 首结果`;
    if (isOpen(queueDrawer)) renderQueue(); else syncQueueBadge();
    setStatus(true, `已找到 ${state.resultCount} 首…`);
    if (t.source) {
      const c = chipFor(t.source);
      if (c) { const n = $('.chip-n', c); n.textContent = (parseInt(n.textContent || '0', 10) || 0) + 1; }
    }
  });
  es.addEventListener('source_done', (ev) => {
    const d = JSON.parse(ev.data);
    const c = chipFor(d.source);
    const got = c ? (parseInt($('.chip-n', c).textContent || '0', 10) || 0) : (d.count || 0);
    setChipState(d.source, got ? 'done' : 'miss', got);
  });
  es.addEventListener('source_error', (ev) => {
    const d = JSON.parse(ev.data);
    setChipState(d.source, 'miss');
  });
  es.addEventListener('done', () => {
    stopSearch();
    hideSkeleton();
    if (state.resultCount === 0) {
      $('#listHead').hidden = true;
      showPlaceholder('没有找到结果', '换个关键词，或在上方多开一个音乐源。');
      setStatus(false, '');
    } else {
      const lossless = $$('#results .sq').length;
      $('#listMeta').textContent = `${state.resultCount} 首结果`;
      setStatus(false, `共 ${state.resultCount} 首` + (lossless ? ` · ${lossless} 首无损` : ''));
    }
  });
  es.onerror = () => {
    if (!state.searching) return;
    stopSearch(); hideSkeleton();
    setStatus(false, state.resultCount ? `共 ${state.resultCount} 首` : '');
    if (!state.resultCount) { showPlaceholder('搜索中断了', '检查网络后重试，或换一个音乐源。'); toast('搜索连接中断，请重试'); }
  };
}

function stopSearch() {
  if (state.es) { state.es.close(); state.es = null; }
  state.searching = false;
}

function setStatus(busy, text) {
  $('#searchStatus').innerHTML = (busy ? '<span class="spin"></span>' : '') + esc(text || '');
}

function showPlaceholder(title, text) {
  $('#phTitle').textContent = title;
  $('#phText').textContent = text;
  $('#placeholder').hidden = false;
}

/* 骨架屏 */
function showSkeleton(n) {
  const wrap = $('#skeleton');
  wrap.innerHTML = Array.from({ length: n }).map(() => `
    <div class="sk-row">
      <div class="sk c"></div>
      <div><div class="sk t"></div><div class="sk a" style="margin-top:8px"></div></div>
      <div class="sk s" style="width:70%"></div>
      <div class="sk s"></div>
    </div>`).join('');
  wrap.hidden = false;
}
const hideSkeleton = () => { $('#skeleton').hidden = true; $('#skeleton').innerHTML = ''; };

/* 搜索历史 */
function pushHistory(q) {
  state.history = [q, ...state.history.filter(x => x !== q)].slice(0, 6);
  LS.set('st_history', state.history);
  renderHistory();
}
function renderHistory() {
  const wrap = $('#history');
  wrap.innerHTML = '';
  state.history.slice(0, 4).forEach(h => {
    const b = document.createElement('button');
    b.type = 'button'; b.className = 'h-chip'; b.textContent = h; b.title = h;
    b.onclick = () => { input.value = h; $('#clearBtn').hidden = false; runSearch(); };
    wrap.appendChild(b);
  });
}

/* ------------------------------ 结果行 ------------------------------ */
/* 清掉后端偶尔返回的 "NULL"/"None" 之类脏值 */
const clean = (v) => {
  const s = String(v ?? '').trim();
  return /^(null|none|undefined|nan|-)$/i.test(s) ? '' : s;
};

function addRow(t, index) {
  const li = document.createElement('li');
  li.className = 'row';
  li.dataset.token = t.token;
  li.style.setProperty('--i', Math.min(index, 12));

  const cover = t.cover_url
    ? `<img src="/api/cover/${t.token}" loading="lazy" alt=""
         onerror="this.remove();this.parentNode.querySelector('.ph').style.display='block'">
       <span class="ph" style="display:none">♪</span>`
    : `<span class="ph">♪</span>`;

  const album = clean(t.album);
  const dur = clean(t.duration);

  li.innerHTML = `
    <div class="r-cover">
      ${cover}
      <span class="overlay">${ICON.play(15)}</span>
      <span class="eq"><i></i><i></i><i></i></span>
    </div>
    <div class="r-title">
      <div class="name">${esc(t.song_name)}</div>
      <div class="artist">${esc(t.singers)}</div>
    </div>
    <div class="r-album">${album ? esc(album) : '—'}</div>
    <div class="r-dur">${dur || '—'}</div>
    <div class="r-size">${t.lossless ? '<span class="sq">SQ</span>' : (clean(t.file_size) || '—')}</div>
    <div class="r-src"><span class="tag">${esc(t.source_label || t.source)}</span></div>
    <div class="r-act">
      <button class="a-btn p" title="播放">${ICON.play(14)}</button>
      <button class="a-btn d" title="下载">${ICON.dl(14)}</button>
    </div>`;

  li.onclick = () => play(t.token);
  $('.p', li).onclick = (e) => { e.stopPropagation(); play(t.token); };
  $('.d', li).onclick = (e) => { e.stopPropagation(); startDownload(t.token, e.currentTarget); };

  $('#results').appendChild(li);
  li.scrollIntoView({ block: 'nearest', behavior: 'smooth' });
}

function focusRow(i) {
  const rows = $$('#results .row');
  if (!rows.length) return;
  state.kbIndex = Math.max(0, Math.min(rows.length - 1, i));
  rows.forEach(r => r.classList.remove('kb-focus'));
  const row = rows[state.kbIndex];
  row.classList.add('kb-focus');
  row.scrollIntoView({ block: 'nearest', behavior: 'smooth' });
}

$('#playAllBtn').onclick = () => {
  if (!state.queue.length) return;
  state.shuffle ? play(randomOther(null)) : play(state.queue[0]);
  toast('开始播放全部');
};

/* ------------------------------ 播放 ------------------------------ */
let audioCtx = null, analyser = null, srcNode = null, vizData = null;

function ensureAudioGraph() {
  if (audioCtx) return;
  const AC = window.AudioContext || window.webkitAudioContext;
  if (!AC) return;
  audioCtx = new AC();
  try {
    srcNode = audioCtx.createMediaElementSource(audio);
    analyser = audioCtx.createAnalyser();
    analyser.fftSize = 128;
    analyser.smoothingTimeConstant = 0.8;
    srcNode.connect(analyser);
    analyser.connect(audioCtx.destination);
    vizData = new Uint8Array(analyser.frequencyBinCount);
  } catch { }
  drawViz();
}

function play(token, opts = {}) {
  const t = state.tracks.get(token);
  if (!t) return;

  if (state.current && state.current !== token) markRow(state.current, false);
  state.current = token;
  if (!state.queue.includes(token)) state.queue.push(token);
  if (isOpen(queueDrawer)) renderQueue(); else syncQueueBadge();

  ensureAudioGraph();
  if (audioCtx && audioCtx.state === 'suspended') audioCtx.resume();

  audio.src = `/api/stream/${token}`;
  audio.play().catch(() => toast('这首歌暂时播不了，换一首试试'));

  markRow(token, true);
  paintNowPlaying(t);
  pushPlayLog(t);
  loadLyrics(token);
  if (!opts.silent) $('#player').dataset.empty = 'false';
  reportState(true);
}

function markRow(token, active) {
  $$('#results .row').forEach(r => {
    const on = r.dataset.token === token;
    r.classList.toggle('active', on && active);
    r.classList.toggle('playing', on && active);
  });
  const row = $(`#results .row[data-token="${token}"]`);
  if (row && active) row.scrollIntoView({ block: 'nearest', behavior: 'smooth' });
}

function paintNowPlaying(t) {
  $('#npTitle').textContent = t.song_name || '未知曲目';
  $('#npArtist').textContent = t.singers || '未知艺人';
  $('#npName').textContent = t.song_name || '未知曲目';
  $('#npSub').textContent = t.singers || '未知艺人';

  const tags = [];
  if (t.album) tags.push(esc(t.album));
  if (t.source_label) tags.push(esc(t.source_label));
  if (t.lossless) tags.push('<span class="hi">无损 ' + esc((t.ext || '').toUpperCase()) + '</span>');
  else if (t.ext) tags.push(esc(t.ext.toUpperCase()));
  if (t.file_size) tags.push(esc(t.file_size));
  if (t.duration) tags.push(esc(t.duration));
  $('#npTags').innerHTML = tags.map(x => /^<span/.test(x) ? x : `<span>${x}</span>`).join('');

  const hasCover = !!t.cover_url;
  const url = hasCover ? `/api/cover/${t.token}` : '';

  setImageInto($('#npCover'), url, '♪');
  setImageInto($('#npBig'), url, '♪');
  $('#ambientImg').style.backgroundImage = url ? `url("${url}")` : 'none';
  $('#sheetBg').style.backgroundImage = url ? `url("${url}")` : 'none';
  updateMediaMeta(t);
}

/* 系统媒体控制（Windows SMTC / 灵动岛 / 耳机线控） */
function updateMediaMeta(t) {
  if (!('mediaSession' in navigator) || typeof MediaMetadata === 'undefined') return;
  try {
    const artwork = t.cover_url
      ? [{ src: new URL(`/api/cover/${t.token}`, location.href).href, sizes: '512x512', type: 'image/png' }]
      : [];
    navigator.mediaSession.metadata = new MediaMetadata({
      title: t.song_name || '未知曲目',
      artist: t.singers || '未知艺人',
      album: t.album || '',
      artwork,
    });
  } catch { }
}

function setMediaPlaybackState(playing) {
  if (!('mediaSession' in navigator)) return;
  try { navigator.mediaSession.playbackState = playing ? 'playing' : 'paused'; } catch { }
}

function initMediaSession() {
  if (!('mediaSession' in navigator)) return;
  const ms = navigator.mediaSession;
  const safe = (action, handler) => { try { ms.setActionHandler(action, handler); } catch { } };
  safe('play', () => { if (audio.paused) togglePlay(); });
  safe('pause', () => { if (!audio.paused) audio.pause(); });
  safe('previoustrack', () => step(-1));
  safe('nexttrack', () => step(1));
  safe('seekto', (d) => {
    if (audio.duration && d && d.seekTime != null) audio.currentTime = Math.max(0, Math.min(audio.duration, d.seekTime));
  });
  safe('seekbackward', (d) => {
    audio.currentTime = Math.max(0, audio.currentTime - ((d && d.seekOffset) || 10));
  });
  safe('seekforward', (d) => {
    audio.currentTime = Math.min(audio.duration || 3600, audio.currentTime + ((d && d.seekOffset) || 10));
  });
}

function setImageInto(el, url, fallback) {
  el.innerHTML = `<span class="np-ph">${fallback}</span>`;
  if (el.id === 'npCover') {
    // 保留封面上的「展开」提示层
    el.insertAdjacentHTML('beforeend',
      `<span class="np-expand"><svg viewBox="0 0 24 24" width="16" height="16"><path d="M9 3H3v6M15 21h6v-6" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round"/></svg></span>`);
  }
  if (!url) return;
  const img = new Image();
  img.onload = () => {
    const ph = $('.np-ph', el);
    if (ph) ph.remove();
    el.insertBefore(img, el.firstChild);
  };
  img.onerror = () => { };
  img.src = url;
}

function randomOther(token) {
  const pool = state.queue.filter(t => t !== token);
  if (!pool.length) return token || state.queue[0];
  return pool[Math.floor(Math.random() * pool.length)];
}

function step(dir) {
  if (!state.queue.length) return;
  if (state.shuffle) { play(randomOther(state.current)); return; }
  const i = state.queue.indexOf(state.current);
  let next = i + dir;
  if (next < 0) next = state.repeat === 'all' ? state.queue.length - 1 : 0;
  if (next >= state.queue.length) {
    if (state.repeat === 'all') next = 0;
    else { audio.pause(); return; }
  }
  play(state.queue[next]);
}

function togglePlay() {
  if (!state.current) {
    if (state.queue.length) play(state.shuffle ? randomOther(null) : state.queue[0]);
    return;
  }
  if (audio.paused) { if (audioCtx?.state === 'suspended') audioCtx.resume(); audio.play().catch(() => { }); }
  else audio.pause();
}

[$('#playBtn'), $('#playBtn2')].forEach(b => b.onclick = togglePlay);
[$('#prevBtn'), $('#prevBtn2')].forEach(b => b.onclick = () => step(-1));
[$('#nextBtn'), $('#nextBtn2')].forEach(b => b.onclick = () => step(1));

const shuffleBtn = $('#shuffleBtn'), shuffleBtn2 = $('#shuffleBtn2');
function syncShuffle() {
  [shuffleBtn, shuffleBtn2].forEach(b => b.classList.toggle('on', state.shuffle));
}
[shuffleBtn, shuffleBtn2].forEach(b => b.onclick = () => {
  state.shuffle = !state.shuffle; syncShuffle(); toast(state.shuffle ? '随机播放：开' : '随机播放：关');
});

const repeatBtn = $('#repeatBtn');
const REPEAT_TEXT = { off: '循环：关', all: '循环：列表', one: '循环：单曲' };
repeatBtn.onclick = () => {
  state.repeat = state.repeat === 'off' ? 'all' : state.repeat === 'all' ? 'one' : 'off';
  repeatBtn.classList.toggle('on', state.repeat !== 'off');
  repeatBtn.classList.toggle('mode-one', state.repeat === 'one');
  repeatBtn.title = REPEAT_TEXT[state.repeat];
  toast(REPEAT_TEXT[state.repeat]);
};

audio.addEventListener('ended', () => {
  if (state.repeat === 'one') { audio.currentTime = 0; audio.play(); return; }
  step(1);
});

audio.addEventListener('play', () => { syncPlayIcon(true); reportState(true); });
audio.addEventListener('pause', () => { syncPlayIcon(false); reportState(true); });
audio.addEventListener('error', () => { if (state.current) toast('这首歌暂时播不了（链接可能过期），在搜索框重搜一次更稳'); });

function syncPlayIcon(playing) {
  // 注意：SVG 元素不支持 hidden 属性，用 display 控制
  $$('.ic-play').forEach(el => el.style.display = playing ? 'none' : 'block');
  $$('.ic-pause').forEach(el => el.style.display = playing ? 'block' : 'none');
  $$('#results .row').forEach(r => r.classList.toggle('playing', playing && r.dataset.token === state.current));
  setMediaPlaybackState(playing);
}

/* ------------------------------ 进度条 ------------------------------ */
function fmt(s) {
  if (!isFinite(s) || s < 0) return '0:00';
  s = Math.floor(s);
  return `${Math.floor(s / 60)}:${String(s % 60).padStart(2, '0')}`;
}

function makeSeek(trackEl, fillEl, knobEl, tipEl) {
  let dragging = false;
  const ratio = (e) => {
    const rect = trackEl.getBoundingClientRect();
    const x = (e.touches ? e.touches[0].clientX : e.clientX) - rect.left;
    return Math.min(1, Math.max(0, x / rect.width));
  };
  const paint = (r) => { fillEl.style.width = (r * 100) + '%'; knobEl.style.left = (r * 100) + '%'; };
  const seekTo = (e) => { if (audio.duration) audio.currentTime = ratio(e) * audio.duration; };

  trackEl.addEventListener('mousedown', (e) => { dragging = true; trackEl.classList.add('dragging'); paint(ratio(e)); seekTo(e); e.preventDefault(); });
  trackEl.addEventListener('touchstart', (e) => { dragging = true; trackEl.classList.add('dragging'); seekTo(e); }, { passive: true });
  window.addEventListener('mousemove', (e) => {
    if (dragging) { paint(ratio(e)); seekTo(e); }
    else if (tipEl && trackEl.matches(':hover')) {
      const r = ratio(e);
      tipEl.textContent = fmt(r * (audio.duration || 0));
      tipEl.style.left = (r * 100) + '%';
    }
  });
  window.addEventListener('mouseup', () => { dragging = false; trackEl.classList.remove('dragging'); });
  window.addEventListener('touchmove', (e) => { if (dragging) seekTo(e); }, { passive: true });
  window.addEventListener('touchend', () => { dragging = false; trackEl.classList.remove('dragging'); });
  trackEl.addEventListener('keydown', (e) => {
    if (!audio.duration) return;
    if (e.key === 'ArrowRight') { audio.currentTime = Math.min(audio.duration, audio.currentTime + 5); e.preventDefault(); }
    if (e.key === 'ArrowLeft') { audio.currentTime = Math.max(0, audio.currentTime - 5); e.preventDefault(); }
  });
  return { paint };
}

const seek = makeSeek($('#seekTrack'), $('#seekFill'), $('#seekKnob'), $('#seekTip'));
const seek2 = makeSeek($('#seekTrack2'), $('#seekFill2'), $('#seekKnob2'), null);

audio.addEventListener('loadedmetadata', () => {
  const d = fmt(audio.duration);
  $('#durTime').textContent = d;
  $('#durTime2').textContent = d;
});
audio.addEventListener('timeupdate', () => {
  const d = audio.duration || 0, c = audio.currentTime || 0;
  const p = d ? c / d : 0;
  $('#curTime').textContent = fmt(c);
  $('#curTime2').textContent = fmt(c);
  if (!document.querySelector('.seek.dragging')) { seek.paint(p); seek2.paint(p); }
  $('#miniProgress').firstElementChild.style.width = (p * 100) + '%';
  const buf = audio.buffered.length ? audio.buffered.end(audio.buffered.length - 1) / (d || 1) : 0;
  $('#seekBuffer').style.width = (buf * 100) + '%';
  syncLyric(c);
  reportState(false);
});

/* ------------------------------ 音量 ------------------------------ */
const volTrack = $('#volTrack'), volFill = $('#volFill'), volKnob = $('#volKnob');
function paintVolume() {
  const v = state.muted ? 0 : state.volume;
  volFill.style.width = (v * 100) + '%';
  volKnob.style.left = (v * 100) + '%';
  audio.volume = v;
  const btn = $('#muteBtn');
  const on = $('.v-on', btn), off = $('.v-off', btn);
  if (on && off) { on.style.display = v === 0 ? 'none' : 'block'; off.style.display = v === 0 ? 'block' : 'none'; }
}
audio.volume = state.volume;
paintVolume();

(function bindVolume() {
  let dragging = false;
  const set = (e) => {
    const rect = volTrack.getBoundingClientRect();
    const x = (e.touches ? e.touches[0].clientX : e.clientX) - rect.left;
    const v = Math.min(1, Math.max(0, x / rect.width));
    state.volume = v; state.muted = false; paintVolume(); LS.set('st_volume', v);
  };
  volTrack.addEventListener('mousedown', (e) => { dragging = true; set(e); e.preventDefault(); });
  window.addEventListener('mousemove', (e) => { if (dragging) set(e); });
  window.addEventListener('mouseup', () => { dragging = false; });
  volTrack.addEventListener('touchstart', (e) => { dragging = true; set(e); }, { passive: true });
  window.addEventListener('touchmove', (e) => { if (dragging) set(e); }, { passive: true });
  window.addEventListener('touchend', () => { dragging = false; });
})();

$('#muteBtn').onclick = () => { state.muted = !state.muted; paintVolume(); };

/* ------------------------------ 频谱 ------------------------------ */
let vizRAF = null;
function drawViz() {
  const canvas = $('#viz');
  if (!canvas) return;
  const ctx = canvas.getContext('2d');
  const dpr = window.devicePixelRatio || 1;
  const W = canvas.width = 180 * dpr, H = canvas.height = 36 * dpr;

  const render = () => {
    vizRAF = requestAnimationFrame(render);
    ctx.clearRect(0, 0, W, H);
    const bars = 32, gap = 2 * dpr;
    const bw = (W - gap * (bars - 1)) / bars;
    let data = null;
    if (analyser && !audio.paused) { analyser.getByteFrequencyData(vizData); data = vizData; }
    const grad = ctx.createLinearGradient(0, 0, W, 0);
    grad.addColorStop(0, '#f6d09a'); grad.addColorStop(.6, '#e9b872'); grad.addColorStop(1, '#d98d6a');
    ctx.fillStyle = grad;
    for (let i = 0; i < bars; i++) {
      let v = data ? data[Math.floor(i * data.length / bars)] / 255
                   : 0.05 + 0.03 * Math.abs(Math.sin(Date.now() / 700 + i * .6));
      const bh = Math.max(2 * dpr, v * H);
      const x = i * (bw + gap), y = (H - bh) / 2;
      roundRect(ctx, x, y, bw, bh, Math.min(bw / 2, 2 * dpr));
      ctx.fill();
    }
  };
  render();
}
function roundRect(ctx, x, y, w, h, r) {
  ctx.beginPath();
  ctx.moveTo(x + r, y);
  ctx.arcTo(x + w, y, x + w, y + h, r);
  ctx.arcTo(x + w, y + h, x, y + h, r);
  ctx.arcTo(x, y + h, x, y, r);
  ctx.arcTo(x, y, x + w, y, r);
  ctx.closePath();
}

/* ------------------------------ 歌词 ------------------------------ */
let lyricLines = [], lyricActive = -1;

async function loadLyrics(token) {
  lyricLines = []; lyricActive = -1;
  const scroll = $('#lyricsScroll');
  scroll.innerHTML = '<div class="empty">加载歌词…</div>';
  scroll.scrollTop = 0;
  try {
    const { lyric } = await fetch(`/api/lyric/${token}`).then(r => r.json());
    lyricLines = parseLRC(lyric);
    if (!lyricLines.length) { scroll.innerHTML = '<div class="empty">—— 暂无歌词 ——</div>'; return; }
    scroll.innerHTML = '';
    lyricLines.forEach((l, i) => {
      const d = document.createElement('div');
      d.className = 'lr'; d.dataset.i = i; d.textContent = l.text;
      d.onclick = () => { if (audio.duration) audio.currentTime = l.t; };
      scroll.appendChild(d);
    });
  } catch { scroll.innerHTML = '<div class="empty">—— 暂无歌词 ——</div>'; }
}

function parseLRC(text) {
  if (!text) return [];
  const out = [];
  for (const line of String(text).split('\n')) {
    const times = [...line.matchAll(/\[(\d{1,2}):(\d{2})(?:[.:](\d{1,3}))?\]/g)];
    const content = line.replace(/\[[^\]]*\]/g, '').trim();
    if (!content) continue;
    for (const m of times) {
      const t = (+m[1]) * 60 + (+m[2]) + (m[3] ? +('0.' + m[3]) : 0);
      out.push({ t, text: content });
    }
  }
  return out.sort((a, b) => a.t - b.t);
}

function syncLyric(c) {
  if (!lyricLines.length) return;
  let idx = -1;
  for (let i = 0; i < lyricLines.length; i++) { if (lyricLines[i].t <= c + 0.2) idx = i; else break; }
  if (idx === lyricActive) return;
  const prev = lyricActive;
  lyricActive = idx;
  const scroll = $('#lyricsScroll');
  scroll.querySelectorAll('.lr.active').forEach(e => e.classList.remove('active'));
  const el = scroll.querySelector(`.lr[data-i="${idx}"]`);
  if (!el) return;
  el.classList.add('active');
  if ($('#npSheet').classList.contains('open') && idx !== prev) {
    const top = el.offsetTop - scroll.clientHeight / 2 + el.clientHeight / 2;
    scroll.scrollTo({ top, behavior: 'smooth' });
  }
}

/* ------------------------------ 全屏播放页 ------------------------------ */
function openSheet() {
  if (document.body.classList.contains('mini')) { winAction('normal'); return; }
  if (!state.current) { toast('先选一首歌吧'); return; }
  $('#npSheet').classList.add('open');
  $('#npSheet').setAttribute('aria-hidden', 'false');
  $('#lyricsToggle').classList.add('on');
  closeDrawer();
}
function closeSheet() {
  $('#npSheet').classList.remove('open');
  $('#npSheet').setAttribute('aria-hidden', 'true');
  $('#lyricsToggle').classList.remove('on');
}
$('#npCover').onclick = () => openSheet();
$('#lyricsToggle').onclick = () => $('#npSheet').classList.contains('open') ? closeSheet() : openSheet();
$('#sheetClose').onclick = closeSheet;

$('#downloadBtn2').onclick = () => { if (state.current) startDownload(state.current, null); };

/* ------------------------------ 下载 ------------------------------ */
let dlTotal = 0, dlDone = 0;

const dlDrawer = $('#dlDrawer');
const queueDrawer = $('#queueDrawer');
const isOpen = (el) => el.classList.contains('open');

function syncScrim() {
  $('#scrim').hidden = !isOpen(dlDrawer) && !isOpen(queueDrawer);
}

function openDrawer() {
  closeQueue();
  dlDrawer.classList.add('open');
  dlDrawer.setAttribute('aria-hidden', 'false');
  syncScrim();
}
function closeDrawer() {
  dlDrawer.classList.remove('open');
  dlDrawer.setAttribute('aria-hidden', 'true');
  syncScrim();
}
function openQueue() {
  closeDrawer();
  setTab(activeTab);
  queueDrawer.classList.add('open');
  queueDrawer.setAttribute('aria-hidden', 'false');
  syncScrim();
  const cur = $(`.q-item.on[data-token="${state.current}"]`);
  if (cur) cur.scrollIntoView({ block: 'center' });
}
function closeQueue() {
  queueDrawer.classList.remove('open');
  queueDrawer.setAttribute('aria-hidden', 'true');
  syncScrim();
}

$('#dlToggle').onclick = () => {
  if (isOpen(dlDrawer)) closeDrawer();
  else { openDrawer(); closeSheet(); }
};
$('#queueBtn').onclick = () => {
  if (isOpen(queueDrawer)) closeQueue();
  else { openQueue(); closeSheet(); }
};
$('#dlClose').onclick = closeDrawer;
$('#queueClose').onclick = closeQueue;
$('#scrim').onclick = () => { closeDrawer(); closeQueue(); };

/* ------------------------------ 播放队列 ------------------------------ */
function syncQueueBadge() {
  const badge = $('#queueBadge');
  badge.textContent = state.queue.length;
  badge.hidden = state.queue.length === 0;
  if (activeTab === 'history') {
    $('#queueSummary').textContent = playLog.length
      ? `${playLog.length} 条播放记录 · 点一下重听`
      : '还没有播放记录';
    return;
  }
  $('#queueSummary').textContent = state.queue.length
    ? `${state.queue.length} 首` + (state.current ? ` · 正在播第 ${state.queue.indexOf(state.current) + 1} 首` : '')
    : '还没有歌曲';
}

function renderQueue() {
  const list = $('#qList');
  const empty = $('#qEmpty');
  list.innerHTML = '';
  if (!state.queue.length) {
    empty.hidden = false;
    syncQueueBadge();
    return;
  }
  empty.hidden = true;
  state.queue.forEach((token, i) => {
    const t = state.tracks.get(token) || {};
    const li = document.createElement('li');
    li.className = 'q-item' + (token === state.current ? ' on' : '');
    li.dataset.token = token;
    li.innerHTML = `
      <span class="q-idx">${token === state.current ? '♪' : i + 1}</span>
      <span class="q-cover">${t.cover_url ? `<img src="/api/cover/${token}" alt="" loading="lazy">` : '♪'}</span>
      <span class="q-txt">
        <div class="q-name">${esc(t.song_name || '未知曲目')}</div>
        <div class="q-sub">${esc(t.singers || '')}${t.lossless ? ' · 无损' : ''}</div>
      </span>
      <button class="q-del" title="从队列移除" aria-label="移除">
        <svg viewBox="0 0 24 24" width="15" height="15"><path d="M6 6l12 12M18 6L6 18" stroke="currentColor" stroke-width="2" stroke-linecap="round"/></svg>
      </button>`;
    li.onclick = () => play(token);
    $('.q-del', li).onclick = (e) => { e.stopPropagation(); removeFromQueue(token); };
    list.appendChild(li);
  });
  syncQueueBadge();
}

function removeFromQueue(token) {
  const i = state.queue.indexOf(token);
  if (i < 0) return;
  state.queue.splice(i, 1);
  renderQueue();
  const row = $(`#results .row[data-token="${token}"]`);
  if (row) row.classList.remove('active', 'playing');
  if (token === state.current && !state.queue.length) { /* 继续播当前这首 */ }
  toast('已从队列移除');
}

$('#queueClear').onclick = () => {
  if (activeTab === 'history') {
    if (!playLog.length) return;
    playLog = [];
    savePlayLog();
    renderPlayLog();
    toast('播放记录已清空');
    return;
  }
  if (!state.queue.length) return;
  state.queue = [];
  renderQueue();
  toast('队列已清空，当前这首会继续播完');
};

/* ------------------------------ 最近播放 ------------------------------ */
const PLAYED_KEY = 'st_played';
const PLAYED_MAX = 60;

function savePlayLog() {
  try { LS.set(PLAYED_KEY, playLog.slice(0, PLAYED_MAX)); } catch { }
}

/** 每次真正开始播放就记一条（同一首只留最近一次） */
function pushPlayLog(t) {
  if (!t || !t.token) return;
  const item = {
    token: t.token,
    song_name: t.song_name || '',
    singers: t.singers || '',
    album: t.album || '',
    source_label: t.source_label || '',
    source: t.source || '',
    ext: t.ext || '',
    lossless: !!t.lossless,
    file_size: t.file_size || '',
    duration: t.duration || '',
    cover_url: t.cover_url || '',
    at: Date.now(),
  };
  playLog = playLog.filter(x => x.token !== item.token);
  playLog.unshift(item);
  if (playLog.length > PLAYED_MAX) playLog.length = PLAYED_MAX;
  savePlayLog();
  if (activeTab === 'history') renderPlayLog();
  else syncQueueBadge();
}

function ago(ts) {
  if (!ts) return '';
  const s = Math.floor((Date.now() - ts) / 1000);
  if (s < 60) return '刚刚';
  if (s < 3600) return Math.floor(s / 60) + ' 分钟前';
  if (s < 86400) return Math.floor(s / 3600) + ' 小时前';
  if (s < 86400 * 7) return Math.floor(s / 86400) + ' 天前';
  const d = new Date(ts);
  return `${d.getMonth() + 1}月${d.getDate()}日`;
}

function renderPlayLog() {
  const list = $('#hList');
  const empty = $('#hEmpty');
  list.innerHTML = '';
  if (!playLog.length) {
    empty.hidden = false;
    syncQueueBadge();
    return;
  }
  empty.hidden = true;
  playLog.forEach((t, i) => {
    const on = t.token === state.current;
    const hasCover = t.cover_url && state.tracks.has(t.token);
    const li = document.createElement('li');
    li.className = 'q-item h-item' + (on ? ' on' : '');
    li.dataset.token = t.token;
    li.innerHTML = `
      <span class="q-idx">${on ? '♪' : i + 1}</span>
      <span class="q-cover">${hasCover ? `<img src="/api/cover/${t.token}" alt="" loading="lazy">` : '♪'}</span>
      <span class="q-txt">
        <div class="q-name">${esc(t.song_name || '未知曲目')}</div>
        <div class="q-sub">${esc(t.singers || '')}${t.lossless ? ' · 无损' : ''} · ${ago(t.at)}</div>
      </span>
      <button class="q-del" title="从记录中删除" aria-label="删除">
        <svg viewBox="0 0 24 24" width="15" height="15"><path d="M6 6l12 12M18 6L6 18" stroke="currentColor" stroke-width="2" stroke-linecap="round"/></svg>
      </button>`;
    li.onclick = () => replayFromLog(t);
    $('.q-del', li).onclick = (e) => { e.stopPropagation(); removeFromLog(t.token); };
    list.appendChild(li);
  });
  syncQueueBadge();
}

function replayFromLog(t) {
  if (!state.tracks.has(t.token)) state.tracks.set(t.token, { ...t });
  play(t.token);
}

function removeFromLog(token) {
  const i = playLog.findIndex(x => x.token === token);
  if (i < 0) return;
  playLog.splice(i, 1);
  savePlayLog();
  renderPlayLog();
}

function setTab(tab) {
  activeTab = tab === 'history' ? 'history' : 'queue';
  $$('.d-tab').forEach(b => b.classList.toggle('on', b.dataset.tab === activeTab));
  const isQ = activeTab === 'queue';
  $('#qList').hidden = !isQ;
  $('#qEmpty').hidden = true;
  $('#hList').hidden = isQ;
  $('#hEmpty').hidden = true;
  $('#queueClear').textContent = isQ ? '清空' : '清空记录';
  if (isQ) renderQueue(); else renderPlayLog();
}

$$('.d-tab').forEach(b => { b.onclick = () => setTab(b.dataset.tab); });

function syncDlBadge() {
  const badge = $('#dlBadge');
  badge.textContent = dlTotal;
  badge.hidden = dlTotal === 0;
  $('#dlSummary').textContent = dlTotal ? `${dlDone}/${dlTotal} 已完成` : '暂无任务';
}

async function startDownload(token, btn) {
  const t = state.tracks.get(token);
  if (!t) return;
  if (btn) btn.classList.add('busy');
  try {
    const res = await fetch('/api/download', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ token }),
    }).then(r => r.json());

    if (res.error) { toast(res.error); if (btn) btn.classList.remove('busy'); return; }
    const item = addDlItem(t);
    dlTotal++; syncDlBadge();
    toast('已加入下载：' + (t.song_name || ''));
    trackDownload(res.download_id, item, btn);
  } catch {
    toast('下载启动失败');
    if (btn) btn.classList.remove('busy');
  }
}

function addDlItem(t) {
  const list = $('#dlList');
  const empty = $('.dl-empty', list);
  if (empty) empty.remove();
  const li = document.createElement('li');
  li.className = 'dl-item';
  li.innerHTML = `
    <div class="dl-name">${esc(t.song_name)} · ${esc(t.singers)}</div>
    <div class="dl-bar"><i></i></div>
    <div class="dl-stat"><span class="prog">排队中…</span><span class="s"></span></div>`;
  list.prepend(li);
  return li;
}

function trackDownload(id, item, btn) {
  const es = new EventSource(`/api/download/${id}/progress`);
  const bar = $('.dl-bar i', item), prog = $('.prog', item), sp = $('.s', item);

  const finish = () => { es.close(); if (btn) btn.classList.remove('busy'); };

  es.addEventListener('progress', (ev) => {
    const d = JSON.parse(ev.data);
    if (d.status === 'error') {
      item.classList.add('error');
      prog.textContent = '失败'; sp.textContent = (d.message || '').slice(0, 22);
      dlDone++; syncDlBadge(); finish(); return;
    }
    const total = d.total || 0, done = d.downloaded || 0;
    const pct = total ? Math.min(100, done / total * 100) : 8;
    bar.style.width = pct + '%';
    prog.textContent = mb(done) + (total ? ' / ' + mb(total) : '');
    if (d.status === 'downloading' && d.speed) sp.textContent = mb(d.speed) + '/s';
    if (d.status === 'done') {
      item.classList.add('done');
      bar.style.width = '100%';
      prog.textContent = mb(d.total || done);
      sp.textContent = '完成';
      const a = document.createElement('a');
      a.className = 'dl-save';
      a.href = `/api/file/${id}`;
      a.textContent = '↓ 另存到本地';
      a.setAttribute('download', '');
      item.appendChild(a);
      dlDone++; syncDlBadge(); finish();
      toast('下载完成：' + (d.name || ''));
    }
  });
  es.onerror = finish;
}

const mb = (b) => (b / 1048576).toFixed(1) + ' MB';

/* ------------------------------ toast ------------------------------ */
function toast(msg) {
  const host = $('#toasts');
  const el = document.createElement('div');
  el.className = 'toast';
  el.textContent = msg;
  host.appendChild(el);
  setTimeout(() => {
    el.classList.add('out');
    setTimeout(() => el.remove(), 260);
  }, 2200);
}

/* ------------------------------ 快捷键 ------------------------------ */
document.addEventListener('keydown', (e) => {
  const inInput = e.target.tagName === 'INPUT' || e.target.tagName === 'TEXTAREA';

  if (!inInput && e.key === '/') { e.preventDefault(); input.focus(); input.select(); return; }
  if (e.key === 'F11' || e.code === 'F11') { e.preventDefault(); toggleFullscreen(); return; }
  if (e.key === 'Escape') {
    if ($('#dlDrawer').classList.contains('open')) return closeDrawer();
    if ($('#npSheet').classList.contains('open')) return closeSheet();
    if (document.body.classList.contains('is-fullscreen')) { toggleFullscreen(); return; }
  }
  if (inInput) return;

  if (e.code === 'Space') { e.preventDefault(); togglePlay(); }
  if (e.altKey && e.code === 'ArrowRight') { e.preventDefault(); step(1); }
  if (e.altKey && e.code === 'ArrowLeft') { e.preventDefault(); step(-1); }
  if (e.code === 'ArrowDown') { e.preventDefault(); focusRow(state.kbIndex + 1); }
  if (e.code === 'ArrowUp') { e.preventDefault(); focusRow(state.kbIndex - 1); }
  if (e.code === 'Enter' && state.kbIndex >= 0) {
    const row = $$('#results .row')[state.kbIndex];
    if (row) play(row.dataset.token);
  }
});

/* --------------------- 迷你条 / 桌面组件 / 状态广播 --------------------- */
let lastReport = 0;

function reportState(force) {
  if (!state.current) return;
  const now = Date.now();
  if (!force && now - lastReport < 1000) return;
  lastReport = now;
  const t = state.tracks.get(state.current) || {};
  const payload = {
    token: state.current,
    title: t.song_name || '',
    artist: t.singers || '',
    source: t.source_label || t.source || '',
    ext: t.ext || '',
    lossless: !!t.lossless,
    has_cover: !!t.cover_url,
    playing: !audio.paused,
    position: audio.currentTime || 0,
    duration: audio.duration || 0,
  };
  fetch('/api/player/state', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(payload),
  }).catch(() => { });
  if ('mediaSession' in navigator && typeof navigator.mediaSession.setPositionState === 'function' && isFinite(audio.duration) && audio.duration > 0) {
    try {
      navigator.mediaSession.setPositionState({
        duration: audio.duration,
        playbackRate: audio.playbackRate || 1,
        position: Math.min(audio.currentTime || 0, audio.duration),
      });
    } catch { }
  }
}

async function winAction(action) {
  try {
    const res = await fetch(`/api/window/${action}`, { method: 'POST' });
    const data = await res.json().catch(() => ({}));
    if (!res.ok) toast(data.message || '这个功能只在桌面版可用');
    return data;
  } catch {
    toast('这个功能只在桌面版可用');
    return {};
  }
}

/* --------------------- 窗口模式 / 过渡动画 --------------------- */
let modeAnimTimer = 0;
let fullscreenBusy = false;

function playModeEnter() {
  clearTimeout(modeAnimTimer);
  document.body.classList.remove('mode-leave', 'mode-enter');
  void document.body.offsetWidth;
  document.body.classList.add('mode-enter');
  modeAnimTimer = setTimeout(() => document.body.classList.remove('mode-enter'), 760);
}

// 后端在隐藏主窗口 / 重新展示主窗口时直接调用，保证过渡和窗口切换同拍
window.__desktopMode = (phase) => {
  if (phase === 'leave-mini') {
    clearTimeout(modeAnimTimer);
    document.body.classList.remove('mode-enter');
    document.body.classList.add('mode-leave');
  } else if (phase === 'enter-normal') {
    playModeEnter();
  }
};

function setFullscreenUI(on) {
  document.body.classList.toggle('is-fullscreen', !!on);
  const btn = $('#fullBtn');
  if (!btn) return;
  btn.setAttribute('aria-pressed', on ? 'true' : 'false');
  btn.title = on ? '退出全屏 (F11)' : '全屏 (F11)';
}

async function toggleFullscreen() {
  if (fullscreenBusy) return;
  fullscreenBusy = true;
  const reduce = window.matchMedia && window.matchMedia('(prefers-reduced-motion: reduce)').matches;
  if (!reduce) {
    // 内容先轻微淡出，窗口尺寸切换后再淡入，避免硬跳
    clearTimeout(modeAnimTimer);
    document.body.classList.remove('mode-enter');
    document.body.classList.add('mode-leave');
    await new Promise(r => setTimeout(r, 125));
  }
  const r = await winAction('fullscreen');
  if (r && typeof r.fullscreen === 'boolean') setFullscreenUI(r.fullscreen);
  playModeEnter();
  fullscreenBusy = false;
}

function setDeskUI(on) {
  const btn = $('#deskBtn');
  if (!btn) return;
  btn.classList.toggle('on', !!on);
  btn.setAttribute('aria-pressed', on ? 'true' : 'false');
}

function setWidgetUI(on) {
  const btn = $('#widgetBtn');
  if (!btn) return;
  btn.classList.toggle('on', !!on);
  btn.setAttribute('aria-pressed', on ? 'true' : 'false');
}

$('#minBtn').onclick = () => winAction('minimize');
$('#miniBtn').onclick = () => winAction('mini');
$('#miniRestore').onclick = () => winAction('normal');
$('#widgetBtn').onclick = () => winAction('widget_toggle');
$('#fullBtn').onclick = toggleFullscreen;

$('#deskBtn').onclick = async () => {
  const r = await winAction('desk_toggle');
  if (r && typeof r.desk === 'boolean') setDeskUI(r.desk);
};

// 迷你条：拖拽移动窗口 / 双击还原（无边框后需要自己处理）
const playerEl = $('#player');
playerEl.addEventListener('mousedown', (e) => {
  if (!document.body.classList.contains('mini')) return;
  if (e.target.closest('button')) return;
  if (e.button !== 0) return;
  winAction('drag');
});
playerEl.addEventListener('dblclick', (e) => {
  if (!document.body.classList.contains('mini')) return;
  if (e.target.closest('button')) return;
  winAction('normal');
});

let appliedMode = null;
function applyMode(mode) {
  const mini = mode === 'mini';
  appliedMode = mode;
  document.body.classList.toggle('mini', mini);
  $('#miniRestore').hidden = !mini;
  if (mini) { closeDrawer(); closeQueue(); closeSheet(); }
  else { document.body.classList.remove('mode-leave'); }
}

function handleHubCommand(cmd) {
  switch (cmd) {
    case 'toggle': togglePlay(); break;
    case 'next': step(1); break;
    case 'prev': step(-1); break;
    case 'play': if (audio.paused) togglePlay(); break;
    case 'pause': if (!audio.paused) togglePlay(); break;
    case 'mute': state.muted = !state.muted; paintVolume(); break;
    default: break;
  }
}
// 桌面端（迷你条 / 桌面歌词 / 组件）的指令由后端直接调进来，绕过隐藏页面的 SSE 节流
window.__hubCommand = handleHubCommand;

function connectHub() {
  // 首次加载时对齐当前窗口形态（例如刷新后仍是迷你条）
  fetch('/api/player/state').then(r => r.json()).then(s => {
    if (!s) return;
    if (s.mode) applyMode(s.mode);
    if (typeof s.fullscreen === 'boolean') setFullscreenUI(s.fullscreen);
    if (typeof s.desk === 'boolean') setDeskUI(s.desk);
    if (typeof s.widget === 'boolean') setWidgetUI(s.widget);
  }).catch(() => { });
  if (location.search.indexOf('nosse') >= 0) return; // 调试截图用：不建立长连接
  const es = new EventSource('/api/player/events');
  es.onmessage = (ev) => {
    let d;
    try { d = JSON.parse(ev.data); } catch { return; }
    if (d.mode) applyMode(d.mode);
    if (d.cmd) handleHubCommand(d.cmd);
    if (typeof d.fullscreen === 'boolean') setFullscreenUI(d.fullscreen);
    if (typeof d.desk === 'boolean') setDeskUI(d.desk);
    if (typeof d.widget === 'boolean') setWidgetUI(d.widget);
  };
  es.onerror = () => { /* 浏览器会自动重连 */ };
  reportState(true);
}

/* ------------------------------ 启动 ------------------------------ */
initMediaSession();
loadSources();
renderHistory();
renderQueue();
setStatus(false, '');
connectHub();

// 支持 ?q=关键词 直接带搜索打开
const preset = new URLSearchParams(location.search).get('q');
if (preset && preset.trim()) {
  input.value = preset.trim();
  $('#clearBtn').hidden = false;
  setTimeout(runSearch, 60);
}
