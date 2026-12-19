// General Tips: Minecraft-style tooltips for every .slot and the practice Skymart (a copy of Skymart.java, nothing is bought).
(function () {
  'use strict';
  var tip = document.createElement('div');
  tip.id = 'mctip';
  tip.setAttribute('role', 'tooltip');
  document.body.appendChild(tip);
  var tipFor = null, lastPointer = 'mouse', armed = null;

  function place(el) {
    var r = el.getBoundingClientRect(), vw = document.documentElement.clientWidth, vh = window.innerHeight;
    var w = tip.offsetWidth, h = tip.offsetHeight;
    var x = r.right + 10, y = r.top - 6;
    if (x + w > vw - 8) x = r.left - w - 10;              // no room on the right: left side
    if (x < 8) { x = Math.min(Math.max(8, r.left + r.width / 2 - w / 2), vw - w - 8); y = r.bottom + 8; }   // phones: below
    if (y + h > vh - 8) y = Math.max(8, r.top - h - 8);
    tip.style.left = Math.round(x) + 'px';
    tip.style.top = Math.round(Math.max(8, y)) + 'px';
  }
  function show(el) {
    var src = el.querySelector('.tt');
    var html = el._tt ? el._tt() : (src ? src.innerHTML : '');
    if (!html) return hide();
    if (tipFor && tipFor !== el) tipFor.classList.remove('on');
    tipFor = el;
    el.classList.add('on');
    tip.innerHTML = html;
    tip.classList.add('show');
    place(el);
  }
  function hide() {
    armed = null;
    if (tipFor) tipFor.classList.remove('on');
    tipFor = null;
    tip.classList.remove('show');
  }
  function slotOf(t) { return t && t.closest ? t.closest('.slot') : null; }

  document.addEventListener('pointerdown', function (e) { lastPointer = e.pointerType || 'mouse'; }, true);
  document.addEventListener('mouseover', function (e) {
    if (lastPointer !== 'mouse') return;
    var s = slotOf(e.target);
    if (s && s !== tipFor) show(s);
  });
  document.addEventListener('mouseout', function (e) {
    if (lastPointer !== 'mouse') return;
    var s = slotOf(e.target);
    if (s && s === tipFor && !s.contains(e.relatedTarget)) hide();
  });
  document.addEventListener('focusin', function (e) { var s = slotOf(e.target); if (s) show(s); });
  document.addEventListener('focusout', function (e) { var s = slotOf(e.target); if (s && s === tipFor) hide(); });
  document.addEventListener('click', function (e) {
    var s = slotOf(e.target);
    if (!s) { if (tipFor) hide(); return; }
    if (s._click) { var first = lastPointer !== 'mouse' && armed !== s; armed = s; s._click(first); return; }
    if (lastPointer !== 'mouse') { if (tipFor === s) hide(); else show(s); }
  });
  window.addEventListener('scroll', function () { if (tipFor) place(tipFor); }, { passive: true });
  window.addEventListener('resize', function () { if (tipFor) place(tipFor); });
  document.addEventListener('keydown', function (e) { if (e.key === 'Escape') hide(); });

  // ------------------------------------------------------------------ helpers
  function icon(name, cls) { return '<span class="mi i-' + name + (cls ? ' ' + cls : '') + '" aria-hidden="true"></span>'; }
  function esc(s) { return String(s).replace(/&/g, '&amp;').replace(/</g, '&lt;'); }
  var CUR = { gold: '<span class="mi cur i-icon-gold"></span>', dia: '<span class="mi cur i-icon-diamond"></span>' };

  // ------------------------------------------------------------------ inventory demo: the Item Shop button
  var shopBtn = document.getElementById('inv-shop');
  var sm = document.getElementById('skymart');
  if (shopBtn && sm) shopBtn.addEventListener('click', function () {
    sm.scrollIntoView({ behavior: matchMedia('(prefers-reduced-motion: reduce)').matches ? 'auto' : 'smooth', block: 'center' });
    var first = sm.querySelector('.slot');
    if (first) setTimeout(function () { first.focus({ preventScroll: true }); }, 350);
  });

  // ------------------------------------------------------------------ practice Skymart (game-plugins/SkyBattleMcc Skymart.java)
  if (!sm) return;
  var SLOT_NAME = ['Sword', 'Chestplate', 'Leggings', 'Boots', 'Pickaxe'];
  var PRICE = [[40, 80, 160, 300], [30, 60, 120, 240], [30, 60, 120, 240], [30, 60, 120], [50, 100]];
  var TIER = [
    ['Wooden Sword', 'Golden Sword', 'Stone Sword', 'Iron Sword', 'Diamond Sword'],
    ['No Chestplate', 'Leather Tunic', 'Chainmail Chestplate', 'Iron Chestplate', 'Diamond Chestplate'],
    ['No Leggings', 'Leather Pants', 'Chainmail Leggings', 'Iron Leggings', 'Diamond Leggings'],
    ['Leather Boots', 'Chainmail Boots', 'Iron Boots', 'Diamond Boots'],
    ['Iron Pickaxe', 'Diamond Pickaxe', 'Golden Pickaxe']];
  var TIER_ICON = [
    ['wooden-sword', 'golden-sword', 'stone-sword', 'iron-sword', 'diamond-sword'],
    ['leather-chestplate', 'leather-chestplate', 'chainmail-chestplate', 'iron-chestplate', 'diamond-chestplate'],
    ['leather-leggings', 'leather-leggings', 'chainmail-leggings', 'iron-leggings', 'diamond-leggings'],
    ['leather-boots', 'chainmail-boots', 'iron-boots', 'diamond-boots'],
    ['iron-pickaxe', 'diamond-pickaxe', 'golden-pickaxe']];
  var ROMAN = ['', 'I', 'II', 'III', 'IV', 'V', 'VI', 'VII', 'VIII', 'IX', 'X'];
  function ench(s, t) {
    if (s === 3 && t > 0) return 'Feather Falling ' + ROMAN[t];
    if (s === 4) return 'Efficiency ' + (t === 2 ? 'X' : 'III');
    return '';
  }
  var UPGRADE_SLOTS = [2, 11, 20, 29, 38], HAT_SLOTS = [14, 15, 16];
  var HATS = ['Archer\'s Hood', 'Foam Helmet', 'Sharp Helmet'];
  var HAT_DESC = ['+1 arrow every 6 s (max 5)', '+2 hearts while worn', 'Sharpness I on your sword'];
  var HAT_ICON = ['leather-helmet', 'golden-helmet', 'iron-helmet'];
  var ITEMS = [ // slot, name, icon, price, enchant line
    [31, 'Bow', 'bow', 30, ''], [32, 'Fishing Rod', 'fishing-rod', 40, ''], [33, 'Crossbow', 'crossbow', 60, 'Quick Charge I'],
    [34, '8 Arrows', 'arrow', 15, '']];
  var HAT_PRICE = 2;

  var st;
  function reset() { st = { t: [0, 0, 0, 0, 0], gold: 120, dia: 2, hat: -1, bag: [], sel: 0 }; }
  reset();

  var gui = sm.querySelector('.gui');
  var logEl = sm.querySelector('.sm-log');
  var walletEl = sm.querySelector('.sm-wallet');
  var pathEl = sm.querySelector('.sm-path');

  function pos(el, slot) {             // 9-wide chest menu, 5 rows: slot (col,row) at x 8 + 18c, y 18 + 18r of 176 x 204
    var c = slot % 9, r = Math.floor(slot / 9);
    el.style.left = ((7 + 18 * c) / 176 * 100) + '%';
    el.style.top = ((17 + 18 * r) / 204 * 100) + '%';
    el.style.width = (18 / 176 * 100) + '%';
    el.style.height = (18 / 204 * 100) + '%';
  }
  function posPlayer(el, c) {          // the player's hotbar under the menu: y 180
    el.style.left = ((7 + 18 * c) / 176 * 100) + '%';
    el.style.top = (179 / 204 * 100) + '%';
    el.style.width = (18 / 176 * 100) + '%';
    el.style.height = (18 / 204 * 100) + '%';
  }
  function mkSlot(label) {
    var at = document.createElement('div'); at.className = 'at';
    var b = document.createElement('button'); b.type = 'button'; b.className = 'slot'; b.setAttribute('aria-label', label);
    at.appendChild(b); gui.appendChild(at);
    return { at: at, b: b };
  }
  function cost(have, price, cur) {
    return '<span class="g">Cost: </span><span class="' + (have >= price ? 'gr' : 'r') + '">' + have + '</span><span class="w">/' + price + ' </span>' + CUR[cur];
  }
  var BUY = '<span class="sp"></span><span class="g">&gt; </span><span class="y">Left-Click to Buy</span>';

  function say(html, bad) { logEl.innerHTML = bad ? '<span class="bad">' + html + '</span>' : html; }

  // upgrade column
  var ups = UPGRADE_SLOTS.map(function (slot, s) {
    var o = mkSlot(SLOT_NAME[s] + ' upgrade');
    pos(o.at, slot);
    o.b._tt = function () {
      var cur = st.t[s], max = cur >= PRICE[s].length;
      if (max) return '<b class="nm">' + TIER[s][cur] + '</b>' + (ench(s, cur) ? '<span class="g">' + ench(s, cur) + '</span><br>' : '') + '<span class="gr">Fully upgraded!</span>';
      var next = TIER[s][cur + 1], h = '<b class="nm">' + next + '</b>';
      if (ench(s, cur + 1)) h += '<span class="g">' + ench(s, cur + 1) + '</span><br>';
      if (cur === 0 && (s === 1 || s === 2)) h += '<span class="y">Buy a </span><span class="w">' + next + '</span><span class="y"> for your whole team.</span>';
      else h += '<span class="y">Upgrades your </span><span class="w">' + TIER[s][cur] + '</span><span class="y"> into a </span><span class="w">' + next + '</span><span class="y">.</span>';
      return h + '<span class="sp"></span>' + cost(st.gold, PRICE[s][cur], 'gold') + BUY + '<span class="sp"></span><span class="dg">Team gold. The whole team gets it.</span>';
    };
    o.b._click = function (touch) {
      if (touch) { st.sel = s; render(); show(o.b); return; }
      st.sel = s;
      var cur = st.t[s];
      if (cur >= PRICE[s].length) say('[▶] Already maxed.', true);
      else if (st.gold < PRICE[s][cur]) say('[▶] Not enough team gold (' + PRICE[s][cur] + ' needed).', true);
      else {
        st.gold -= PRICE[s][cur]; st.t[s] = cur + 1;
        say('[▶] You purchased <b>' + TIER[s][cur + 1] + '</b> for ' + PRICE[s][cur] + ' Gold!<br>' +
          (cur === 0 && (s === 1 || s === 2) ? 'Bought a ' + TIER[s][1] + ' for your whole team.' : 'Upgraded your ' + TIER[s][cur] + ' into a ' + TIER[s][cur + 1] + '.'));
      }
      render(); show(o.b);
    };
    return o;
  });
  // hats
  var hats = HAT_SLOTS.map(function (slot, h) {
    var o = mkSlot(HATS[h]);
    pos(o.at, slot);
    o.b._tt = function () {
      var t = '<b class="nm">' + HATS[h] + '</b><span class="g">' + HAT_DESC[h] + '</span><span class="sp"></span>';
      if (st.hat >= 0) return t + (st.hat === h ? '<span class="gr">You are wearing this hat.</span>' : '<span class="r">One hat per round.</span>');
      return t + cost(st.dia, HAT_PRICE, 'dia') + BUY + '<span class="sp"></span><span class="dg">Your own diamonds. Just for you.</span>';
    };
    o.b._click = function (touch) {
      if (touch) { show(o.b); return; }
      if (st.hat >= 0) say('[▶] One hat per round.', true);
      else if (st.dia < HAT_PRICE) say('[▶] Not enough diamonds (' + HAT_PRICE + ' needed).', true);
      else { st.dia -= HAT_PRICE; st.hat = h; say('[▶] You purchased <b>' + HATS[h] + '</b> for ' + HAT_PRICE + ' Diamonds!'); }
      render(); show(o.b);
    };
    return o;
  });
  // items
  var items = ITEMS.map(function (it) {
    var o = mkSlot(it[1]);
    pos(o.at, it[0]);
    o.b._tt = function () {
      return '<b class="nm">' + it[1] + '</b>' + (it[4] ? '<span class="g">' + it[4] + '</span><br>' : '') + cost(st.gold, it[3], 'gold') + BUY +
        '<span class="sp"></span><span class="dg">Team gold. Goes to you only.</span>';
    };
    o.b._click = function (touch) {
      if (touch) { show(o.b); return; }
      if (st.gold < it[3]) say('[▶] Not enough team gold (' + it[3] + ' needed).', true);
      else { st.gold -= it[3]; st.bag.push(it); say('[▶] You purchased <b>' + it[1] + '</b> for ' + it[3] + ' Gold!'); }
      render(); show(o.b);
    };
    return o;
  });
  // the player's hotbar below the menu
  var bar = [];
  for (var c = 0; c < 9; c++) { var o = mkSlot('Hotbar slot ' + (c + 1)); posPlayer(o.at, c); bar.push(o); }

  function setIcon(b, name, cls, count) {
    b.innerHTML = name ? icon(name, cls) + (count > 1 ? '<span class="n">' + count + '</span>' : '') : '';
    b.classList.toggle('empty', !name);
  }

  function render() {
    ups.forEach(function (o, s) {
      var cur = st.t[s], max = cur >= PRICE[s].length;
      setIcon(o.b, TIER_ICON[s][max ? cur : cur + 1], (s === 4 || (s === 3 && (max ? cur : cur + 1) > 0)) ? 'glint' : '');
    });
    hats.forEach(function (o, h) { setIcon(o.b, HAT_ICON[h], ''); o.b.style.opacity = st.hat >= 0 && st.hat !== h ? '.45' : ''; });
    items.forEach(function (o, i) { setIcon(o.b, ITEMS[i][2], ITEMS[i][4] ? 'glint' : '', ITEMS[i][0] === 34 ? 8 : 1); });
    // hotbar: sword, pickaxe, team concrete, steak, then what was bought
    var hb = [[TIER_ICON[0][st.t[0]], st.hat === 2 ? 'glint' : '', 1, TIER[0][st.t[0]] + (st.hat === 2 ? '<br><span class="g">Sharpness I</span>' : '')],
      [TIER_ICON[4][st.t[4]], 'glint', 1, TIER[4][st.t[4]] + '<br><span class="g">' + ench(4, st.t[4]) + '</span>'],
      ['red-concrete', '', 64, 'Team concrete<br><span class="g">Never runs out.</span>'],
      ['cooked-beef', '', 16, 'Steak']];
    var arrows = 0;
    st.bag.forEach(function (it) { if (it[0] === 34) arrows += 8; else hb.push([it[2], it[4] ? 'glint' : '', 1, it[1] + (it[4] ? '<br><span class="g">' + it[4] + '</span>' : '')]); });
    if (arrows) hb.push(['arrow', '', arrows, 'Arrow']);
    bar.forEach(function (o, i) {
      var e = hb[i];
      setIcon(o.b, e ? e[0] : '', e ? e[1] : '', e ? e[2] : 0);
      o.b._tt = e ? (function (h) { return function () { return '<b class="nm">' + h.split('<br>')[0] + '</b>' + (h.indexOf('<br>') > 0 ? h.slice(h.indexOf('<br>') + 4) : ''); }; })(e[3]) : null;
    });
    walletEl.innerHTML = '<span>' + icon('icon-gold') + st.gold + ' team gold</span><span>' + icon('icon-diamond') + st.dia + ' diamonds</span>';
    // upgrade path of the selected item
    var s = st.sel, cur = st.t[s], h = '<h5>' + SLOT_NAME[s] + ' upgrade path</h5><ol>';
    for (var k = 0; k < TIER[s].length; k++) {
      var cls = k <= cur ? 'have' : (k === cur + 1 ? 'next' : '');
      var nm = TIER[s][k].replace(/ (Sword|Chestplate|Leggings|Boots|Pickaxe|Tunic|Pants)$/, '');
      if (TIER[s][k].indexOf('No ') === 0) nm = 'None';
      h += '<li class="' + cls + '">' + (TIER[s][k].indexOf('No ') === 0 ? '<span class="mi" style="opacity:0"></span>' : icon(TIER_ICON[s][k], ench(s, k) ? 'glint' : '')) +
        '<span>' + esc(nm) + (ench(s, k) ? '<br>' + esc(ench(s, k).replace('Feather Falling', 'FF').replace('Efficiency', 'Eff')) : '') + '</span>' +
        '<span class="pr">' + (k === 0 ? 'start' : PRICE[s][k - 1]) + '</span></li>';
    }
    pathEl.innerHTML = h + '</ol>';
    if (tipFor && tipFor._tt && sm.contains(tipFor)) { tip.innerHTML = tipFor._tt() || ''; place(tipFor); }
  }

  sm.querySelectorAll('[data-add]').forEach(function (b) {
    b.addEventListener('click', function () {
      var v = b.getAttribute('data-add').split(':'), n = +v[1];
      if (v[0] === 'gold') st.gold += n; else st.dia += n;
      say(v[0] === 'gold' ? '[+' + n + ' gold] for the whole team' : '[+' + n + ' diamond] for you');
      render();
    });
  });
  var rs = sm.querySelector('[data-reset]');
  if (rs) rs.addEventListener('click', function () { reset(); say('New round: gold, diamonds, upgrades and hats are back to the start.'); render(); });
  render();
})();
