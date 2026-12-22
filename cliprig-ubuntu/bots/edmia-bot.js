// BLUE PHONE EDIT: plays EDMIA through its own on screen buttons. It looks at the next piece too,
// and starts a new game if it loses, so long recordings stay busy.
(async () => {
  const nap = ms => new Promise(r => setTimeout(r, ms));
  const press = async id => {
    const e = document.getElementById(id), b = e.getBoundingClientRect();
    const at = { bubbles: true, cancelable: true, pointerId: 7, clientX: b.x + b.width / 2, clientY: b.y + b.height / 2 };
    e.dispatchEvent(new PointerEvent('pointerdown', at)); await nap(45); e.dispatchEvent(new PointerEvent('pointerup', at)); await nap(40 + Math.random() * 40);
  };
  const turn = c => [[c[1][0], c[0][0]], [c[1][1], c[0][1]]];
  const stacks = () => Array.from({ length: COLS }, (_, c) => { const s = []; for (let r = ROWS - 1; r >= 0; r--) if (grid[r][c]) s.push(grid[r][c].c); return s; });
  const put = (s, cells, x) => s.map((k, c) => c === x || c === x + 1 ? [...k, cells[1][c - x], cells[0][c - x]] : k);
  const rate = s => {
    const hit = s.map(k => k.map(() => 0)); let v = 0;
    for (let c = 0; c < COLS - 1; c++) for (let r = 0; r < s[c].length - 1; r++) {
      const a = s[c][r], n = [s[c][r + 1], s[c + 1][r], s[c + 1][r + 1]];
      if (n.every(q => q === a)) { hit[c][r] = hit[c][r + 1] = hit[c + 1][r] = hit[c + 1][r + 1] = 1; v += 3; }
      else if (n.filter(q => q === a).length === 2 && n.some(q => q === undefined)) v += 1.6;
    }
    // What is left once the sweep has passed is what can lose the game.
    const left = s.map((k, c) => k.filter((_, r) => !hit[c][r]).length);
    for (let c = 0; c < COLS; c++) { v += hit[c].reduce((a, b) => a + b, 0) * 1.5 - left[c] * left[c] * 0.3 - Math.max(0, s[c].length - 8) * 12; }
    for (const c of [3, 4, 5, 6]) v -= Math.max(0, s[c].length - 7) * 14;
    return v;
  };
  const spots = cells => { const l = []; let c = cells; for (let t = 0; t < 4; t++) { for (let x = 0; x < COLS - 1; x++) l.push({ c, t, x }); c = turn(c); } return l; };
  for (;;) {
    if (state === 'over') { await nap(700); const s = document.getElementById('skipBtn'); if (s && s.offsetParent) s.click(); await nap(500); startGame(); await nap(1200); continue; }
    if (state !== 'play' || !piece) { await nap(30); continue; }
    const now = stacks(); let best = null;
    for (const p of spots(piece.cells)) {
      const one = put(now, p.c, p.x); let v = -1e9;
      for (const q of spots(nextCells)) v = Math.max(v, rate(put(one, q.c, q.x)));
      v += rate(one) * 0.4; if (!best || v > best.v) best = { v, ...p };
    }
    const mine = piece;
    for (let i = 0; i < best.t && piece === mine; i++) await press('btnRotate');
    for (let n = 0; n < 12 && piece === mine && piece.x !== best.x; n++) await press(piece.x < best.x ? 'btnRight' : 'btnLeft');
    if (piece === mine) await press('btnDrop');
    await nap(60);
  }
})();
