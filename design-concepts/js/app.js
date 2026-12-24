/* ============================================================
   声轨 Soundtrack · UI 方向评审
   仅用于展示四款设计稿：切换、缩放、试听选曲、并排总览
   ============================================================ */
(function () {
  'use strict';

  const CONCEPTS = {
    a: { name: '夜航电台', en: 'AFTER HOURS', swatch: '#ff6b4a', desc: '把播放页，变成一间深夜主播台。' },
    b: { name: '留声', en: 'LINER NOTES', swatch: '#2447ff', desc: '像一本会发声的唱片内页。' },
    c: { name: '磁带社', en: 'CASSETTE CLUB', swatch: '#ffe04d', desc: '把找歌、下载、播放，装进一盒彩色磁带。' },
    d: { name: '声谱台', en: 'SIGNAL DESK', swatch: '#2b59ff', desc: '像调音台一样，把 4 个音源和每一兆大小都摊开。' }
  };
  const ORDER = ['a', 'b', 'c', 'd'];

  const LYRICS = {
    qingtian: ['刮风这天 我试过握着你手', '但偏偏 雨渐渐 大到我看你不见'],
    qilixiang: ['雨下整夜 我的爱溢出就像雨水', '院子落叶 跟我的思念厚厚一叠'],
    yequ: ['为你弹奏萧邦的夜曲', '纪念我死去的爱情'],
    daoxiang: ['还记得你说家是唯一的城堡', '随着稻香河流继续奔跑'],
    secret: ['最美的不是下雨天', '是曾与你躲过雨的屋檐'],
    qinghuaci: ['天青色等烟雨 而我在等你', '炊烟袅袅升起 隔江千万里'],
    jiandanai: ['说不上为什么 我变得很主动', '若爱上一个人 什么都会值得去做'],
    gaobai: ['亲爱的 爱上你 从那天起', '甜蜜的很轻易'],
    yiluxiangbei: ['我一路向北 离开有你的季节', '方向盘周围 回转着我的后悔']
  };

  const $ = (sel, root) => (root || document).querySelector(sel);
  const $$ = (sel, root) => Array.from((root || document).querySelectorAll(sel));

  const barEl = $('.review-bar');
  const stageEl = $('#reviewStage');
  const overviewEl = $('#overview');
  const overviewBtn = $('#overviewBtn');
  const ovGrid = $('#ovGrid');
  const toastEl = $('#demoToast');

  let current = 'a';
  let picked = null;
  let toastTimer = null;

  /* ---------- 小提示 ---------- */
  function toast(msg) {
    if (!toastEl) return;
    toastEl.textContent = msg;
    toastEl.classList.add('is-show');
    clearTimeout(toastTimer);
    toastTimer = setTimeout(() => toastEl.classList.remove('is-show'), 2600);
  }

  /* ---------- 画面缩放 ---------- */
  function fitCurrent() {
    if (document.body.dataset.mode === 'overview') { fitOverview(); return; }
    const view = $('.concept-view.is-active');
    if (!view) return;
    const frame = $('.screen-frame', view);
    const app = $('.app', view);
    if (!frame || !app) return;
    const captionH = 62;
    const availW = Math.min(window.innerWidth - 48, 1560);
    const availH = Math.max(300, window.innerHeight - 64 - captionH - 20 - 16);
    const width = Math.max(320, Math.min(availW, availH * (1440 / 900)));
    const height = width * (900 / 1440);
    frame.style.width = width + 'px';
    frame.style.height = height + 'px';
    app.style.transform = 'scale(' + (width / 1440) + ')';
  }

  function fitOverview() {
    if (!ovGrid) return;
    const head = $('.ov-head', overviewEl);
    const headH = head ? head.offsetHeight : 60;
    const gap = 22;
    const availH = window.innerHeight - 64 - 22 - headH - 18 - 38 - gap;
    const rowH = availH / 2;
    const metaH = 54;
    const cardW = Math.max(500, Math.floor((rowH - metaH) * (1440 / 900)));
    const gridW = Math.min(1560, Math.max(1040, cardW * 2 + gap));
    ovGrid.style.maxWidth = gridW + 'px';
    $$('.ov-shot', ovGrid).forEach(function (shot) {
      const app = $('.app', shot);
      if (!app) return;
      const w = shot.clientWidth;
      if (w > 0) app.style.transform = 'scale(' + (w / 1440) + ')';
    });
  }

  /* ---------- 切换方案 ---------- */
  function goConcept(key, opts) {
    if (!CONCEPTS[key]) return;
    current = key;
    closeOverview(true);
    document.body.dataset.concept = key;
    $$('.rv-tab').forEach(function (tab) {
      const on = tab.dataset.go === key;
      tab.classList.toggle('is-active', on);
      tab.setAttribute('aria-selected', on ? 'true' : 'false');
    });
    $$('.concept-view').forEach(function (view) {
      view.classList.toggle('is-active', view.dataset.view === key);
    });
    if (!opts || !opts.silent) {
      try { history.replaceState(null, '', '#' + key); } catch (e) { /* file:// */ }
    }
    requestAnimationFrame(function () { fitCurrent(); });
  }

  $$('.rv-tab').forEach(function (tab) {
    tab.addEventListener('click', function () { goConcept(tab.dataset.go); });
  });

  /* ---------- 并排总览 ---------- */
  function buildOverview() {
    if (!ovGrid) return;
    ovGrid.innerHTML = '';
    $$('.concept-view').forEach(function (view) {
      const key = view.dataset.view;
      const meta = CONCEPTS[key];
      const card = document.createElement('button');
      card.type = 'button';
      card.className = 'ov-card';
      card.dataset.go = key;
      card.setAttribute('aria-label', '查看方案 ' + key.toUpperCase() + ' · ' + meta.name);

      const shot = document.createElement('div');
      shot.className = 'ov-shot';
      const clone = $('.app', view).cloneNode(true);
      clone.removeAttribute('id');
      clone.style.transform = '';
      $$('[id]', clone).forEach(function (n) { n.removeAttribute('id'); });
      $$('input', clone).forEach(function (n) { n.setAttribute('tabindex', '-1'); });
      $$('button', clone).forEach(function (n) { n.setAttribute('tabindex', '-1'); });
      shot.appendChild(clone);

      const foot = document.createElement('div');
      foot.className = 'ov-meta';
      foot.innerHTML = '<span class="n">' + key.toUpperCase() + '</span>' +
        '<span class="sw" style="background:' + meta.swatch + '"></span>' +
        '<b>' + meta.name + '</b><span>' + meta.en + ' · ' + meta.desc + '</span>';
      card.appendChild(shot);
      card.appendChild(foot);
      card.addEventListener('click', function () {
        goConcept(key);
        toast('已切到方案 ' + key.toUpperCase() + ' · ' + meta.name + '，点画面里的歌可以切换试听。');
      });
      ovGrid.appendChild(card);
    });
  }

  function openOverview() {
    if (!overviewEl) return;
    overviewEl.classList.add('is-active');
    document.body.dataset.mode = 'overview';
    if (overviewBtn) overviewBtn.querySelector('span').textContent = '回到单款细看';
    requestAnimationFrame(function () { fitOverview(); });
  }

  function closeOverview(silent) {
    if (!overviewEl || !overviewEl.classList.contains('is-active')) return;
    overviewEl.classList.remove('is-active');
    document.body.dataset.mode = 'single';
    if (overviewBtn) overviewBtn.querySelector('span').textContent = '四款并排看';
    if (!silent) requestAnimationFrame(function () { fitCurrent(); });
  }

  if (overviewBtn) {
    overviewBtn.addEventListener('click', function () {
      if (document.body.dataset.mode === 'overview') { closeOverview(); }
      else { openOverview(); }
    });
  }
  const overviewClose = $('#overviewClose');
  if (overviewClose) overviewClose.addEventListener('click', function () { closeOverview(); });

  /* ---------- 选这个方向 ---------- */
  function setPicked(key) {
    picked = key;
    $$('.rv-pick').forEach(function (b) {
      const on = b.dataset.pick === key;
      b.classList.toggle('is-picked', on);
      const label = $('.rv-pick-label', b);
      if (label) label.textContent = on ? '已记下这个方向' : '选这个方向';
    });
    $$('.rv-tab').forEach(function (t) { t.classList.toggle('is-picked', t.dataset.go === key); });
    const m = CONCEPTS[key];
    toast('已记下：方案 ' + key.toUpperCase() + ' · ' + m.name + '。直接回复「选 ' + key.toUpperCase() + '」我就按这个方向改。');
  }
  $$('.rv-pick').forEach(function (btn) {
    btn.addEventListener('click', function () { setPicked(btn.dataset.pick); });
  });
  // 给选按钮文字套一层，便于切换文案
  $$('.rv-pick').forEach(function (btn) {
    Array.from(btn.childNodes).forEach(function (n) {
      if (n.nodeType === 3 && n.textContent.trim()) {
        const span = document.createElement('span');
        span.className = 'rv-pick-label';
        span.textContent = n.textContent.trim();
        btn.replaceChild(span, n);
      }
    });
  });

  /* ---------- 时间与进度 ---------- */
  function toSeconds(t) {
    const m = /^(\d+):(\d+)$/.exec((t || '').trim());
    return m ? parseInt(m[1], 10) * 60 + parseInt(m[2], 10) : 0;
  }
  function pctOf(elapsed, duration) {
    const c = toSeconds(elapsed), d = toSeconds(duration);
    if (!d) return 0;
    return Math.max(0, Math.min(100, (c / d) * 100));
  }
  function safeText(root, sel, text) {
    $$(sel, root).forEach(function (n) { n.textContent = text; });
  }
  function setPct(root, pct) {
    $$('.js-progress', root).forEach(function (n) { n.style.width = pct + '%'; });
    $$('.js-knob', root).forEach(function (n) { n.style.left = pct + '%'; });
    $$('.dd-wave', root).forEach(function (n) { n.style.setProperty('--p', pct + '%'); });
  }

  /* ---------- 选中一首歌 ---------- */
  function selectTrack(row) {
    const app = row.closest('.app');
    if (!app) return;
    const d = row.dataset;
    const title = d.title || '';
    const artist = d.artist || '';
    const album = d.album || '';
    const source = d.source || '';
    const duration = d.duration || '00:00';
    const elapsed = d.elapsed || '00:00';
    const cover = d.cover || '';
    const quality = d.quality || '';
    const badge = (d.badge || 'SQ').toUpperCase();
    const pct = pctOf(elapsed, duration);
    const lyricKey = (d.track || '').split('-')[0];
    const lines = LYRICS[lyricKey] || LYRICS.qingtian;
    const rows = $$('[data-track]', app);
    const idx = rows.indexOf(row) + 1;

    rows.forEach(function (r) { r.classList.toggle('is-playing', r === row); });
    app.classList.remove('is-paused');

    // 通用字段
    $$('.js-cover', app).forEach(function (img) { if (cover) img.src = cover; });
    safeText(app, '.js-title', title);
    safeText(app, '.js-artist', artist);
    safeText(app, '.js-album', album);
    safeText(app, '.js-source', source);
    safeText(app, '.js-dur', duration);
    safeText(app, '.js-cur', elapsed);
    setPct(app, pct);

    // 各方案自己的字段
    if (app.classList.contains('app-a')) {
      safeText(app, '.js-quality', quality);
      const sq = $('.aa-sq', app);
      if (sq) {
        sq.textContent = badge === 'HQ' ? 'HQ 标准' : 'SQ 无损';
        sq.classList.toggle('is-hq', badge === 'HQ');
      }
      safeText(app, '.aa-now-track', 'TRACK ' + String(idx).padStart(2, '0') + ' / ' + String(rows.length).padStart(2, '0'));
      const lyric = $$('.aa-lyric p', app);
      if (lyric[0]) lyric[0].textContent = lines[0];
      if (lyric[1]) lyric[1].textContent = lines[1];
    }

    if (app.classList.contains('app-b')) {
      safeText(app, '.js-quality', quality);
      safeText(app, '.js-badge', badge);
      safeText(app, '.js-album-tag', album + (d.year ? ' · ' + d.year : ''));
      safeText(app, '.bb-card-no', 'TRACK ' + String(idx).padStart(2, '0') + ' / ' + String(rows.length).padStart(2, '0'));
      const quote = $('.bb-quote', app);
      if (quote) quote.textContent = '“' + lines[0] + '。”';
    }

    if (app.classList.contains('app-c')) {
      safeText(app, '.js-quality-tag', quality);
      safeText(app, '.js-quality', d.size || quality.replace(/^[^·]*·\s*/, ''));
      const side = $('.cc-side-label', app);
      if (side) side.innerHTML = 'SIDE A <i>·</i> ' + String(idx).padStart(2, '0');
      const tapeMeta = $('.cc-tape-meta small', app);
      if (tapeMeta) tapeMeta.textContent = album;
      const lyric = $('.cc-lyric p', app);
      if (lyric) lyric.textContent = lines[0];
    }

    if (app.classList.contains('app-d')) {
      const parts = quality.split('·');
      const format = (parts[0] || 'FLAC').trim();
      const size = (parts[1] || '').trim() || '—';
      safeText(app, '.js-quality', size);
      safeText(app, '.js-badge', format);
      const deckTag = $('.dd-deck-t span', app);
      if (deckTag) deckTag.textContent = format;
      const monSq = $('.dd-mon-cover span', app);
      if (monSq) monSq.textContent = badge;
      $$('.js-progress', app).forEach(function (n) { n.style.width = pct + '%'; });
      $$('.js-knob', app).forEach(function (n) { n.style.left = pct + '%'; });
    }
  }

  $$('.app').forEach(function (app) {
    $$('[data-track]', app).forEach(function (row) {
      row.addEventListener('click', function () { selectTrack(row); });
    });

    // 播放 / 暂停
    $$('.js-play', app).forEach(function (btn) {
      btn.addEventListener('click', function () {
        app.classList.toggle('is-paused');
        const paused = app.classList.contains('is-paused');
        $$('.js-play', app).forEach(function (b) { b.setAttribute('aria-label', paused ? '播放' : '暂停'); });
      });
    });

    // 播放全部 = 选中第一首
    $$('.js-playall', app).forEach(function (btn) {
      btn.addEventListener('click', function () {
        const first = $('[data-track]', app);
        if (first) { selectTrack(first); toast('从第一首开始播放：' + (first.dataset.title || '')); }
      });
    });
  });

  /* ---------- 播放开关、音源芯片等轻交互 ---------- */
  $$('.aa-chip').forEach(function (btn) {
    btn.addEventListener('click', function () { btn.classList.toggle('is-off'); });
  });
  $$('.bb-chip').forEach(function (btn) {
    btn.addEventListener('click', function () {
      if (btn.classList.contains('is-on') && btn.textContent.indexOf('全部') !== -1) return;
      $$('.bb-chip', btn.closest('.bb-sources')).forEach(function (b) { b.classList.remove('is-on'); });
      btn.classList.add('is-on');
    });
    if (btn.textContent.indexOf('全部') !== -1) btn.classList.add('is-on');
  });
  $$('.dd-toggle, .aa-switch, .cc-pref .cc-switch').forEach(function (btn) {
    btn.addEventListener('click', function () {
      btn.classList.toggle('is-on');
      const ch = btn.closest('.dd-ch');
      if (ch) ch.classList.toggle('is-muted', !btn.classList.contains('is-on'));
    });
  });

  /* ---------- 搜索框与清空 ---------- */
  $$('.aa-clear, .bb-search-clear, .cc-search-clear, .dd-search-clear').forEach(function (btn) {
    btn.classList.add('js-clear');
    btn.addEventListener('click', function () {
      const form = btn.closest('form');
      const input = form ? $('input', form) : null;
      if (!input) return;
      input.value = '';
      input.focus();
    });
  });

  let initialQuery = {};
  $$('.app').forEach(function (app, i) {
    const input = $('.js-query-input', app);
    initialQuery[i] = input ? input.value.trim() : '';
    if (!input) return;
    input.addEventListener('keydown', function (e) {
      if (e.key !== 'Enter') return;
      e.preventDefault();
      const q = input.value.trim();
      if (!q) return;
      if (q === initialQuery[i]) return;
      safeText(app, '.js-query', q);
      const tbCenter = $('.bb-tb-center', app);
      if (tbCenter) tbCenter.textContent = q + ' — 搜索';
      const goLabel = $('.bb-search-go span', app);
      if (goLabel) goLabel.textContent = q;
      toast('已把搜索词换成「' + q + '」— 这是设计稿，结果列表先保持示例数据。');
    });
  });

  /* ---------- D 方案的波形 ---------- */
  function buildWave(el, opts) {
    const count = opts.count || 76;
    const seed = opts.seed || 1.7;
    const layers = opts.layers || [el];
    const heights = [];
    for (let i = 0; i < count; i++) {
      const a = Math.abs(Math.sin(i * 0.47 + seed) * Math.cos(i * 0.21 + seed * 1.7));
      const b = Math.abs(Math.sin(i * 1.23 + seed * 0.6));
      let h = 16 + a * 56 + b * 24;
      if (i < 3 || i > count - 4) h *= 0.55;
      heights.push(Math.round(Math.max(14, Math.min(96, h))));
    }
    layers.forEach(function (layer, li) {
      if (!layer) return;
      const frag = document.createDocumentFragment();
      heights.forEach(function (h, i) {
        const bar = document.createElement('i');
        bar.style.height = h + '%';
        if (opts.orangePeaks && i % 9 === 4) bar.className = 'pk';
        frag.appendChild(bar);
      });
      layer.appendChild(frag);
    });
  }
  $$('.dd-wave').forEach(function (el, i) {
    buildWave(el, { layers: [$('.dd-wave-base', el), $('.dd-wave-fill', el)], count: 82, seed: 1.3 + i });
  });
  $$('.dd-scope-bars').forEach(function (el, i) {
    buildWave(el, { layers: [el], count: 46, seed: 2.1 + i, orangePeaks: true });
  });

  /* ---------- 其余按钮：预览提示 ---------- */
  function initDemoFallbacks() {
    const livePattern = '[data-track], .js-play, .js-playall, .js-clear, .aa-chip, .bb-chip, .dd-toggle, .aa-switch, .cc-pref .cc-switch, .rv-pick, .rv-tab, .rv-link, .ov-card';
    $$('.app button').forEach(function (btn) {
      if (btn.matches(livePattern) || btn.closest('.rv-pick')) return;
      btn.addEventListener('click', function (e) {
        if (e.target.closest('[data-track], .js-play, .js-playall, .js-clear')) return;
        toast('这是设计预览：「' + (btn.getAttribute('aria-label') || btn.textContent.trim().replace(/\s+/g, ' ').slice(0, 10) || '这个按钮') + '」会在选定方向后接入真实功能。');
      });
    });
  }

  /* ---------- 键盘 ---------- */
  document.addEventListener('keydown', function (e) {
    const tag = (e.target && e.target.tagName) || '';
    if (tag === 'INPUT' || tag === 'TEXTAREA') return;
    if (e.key === 'Escape') { closeOverview(); return; }
    if (e.key === '0' || e.key.toLowerCase() === 'o') {
      if (document.body.dataset.mode === 'overview') { closeOverview(); } else { openOverview(); }
      return;
    }
    const idx = ['1', '2', '3', '4'].indexOf(e.key);
    if (idx !== -1) { goConcept(ORDER[idx]); }
  });

  /* ---------- 启动 ---------- */
  buildOverview();
  initDemoFallbacks();

  const hash = (location.hash || '').replace('#', '').toLowerCase();
  if (CONCEPTS[hash]) current = hash;
  goConcept(current, { silent: true });

  window.addEventListener('resize', function () {
    if (document.body.dataset.mode === 'overview') fitOverview(); else fitCurrent();
  });
  window.addEventListener('hashchange', function () {
    const h = (location.hash || '').replace('#', '').toLowerCase();
    if (CONCEPTS[h] && h !== current) goConcept(h, { silent: true });
  });

  if (document.fonts && document.fonts.ready) {
    document.fonts.ready.then(function () { fitCurrent(); });
  }
  // 字体与图片加载完成后兜底重排
  window.addEventListener('load', function () {
    fitCurrent();
    setTimeout(function () { fitCurrent(); }, 350);
  });
  setTimeout(function () { fitCurrent(); }, 80);
})();
