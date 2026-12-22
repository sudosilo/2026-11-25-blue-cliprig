// BLUE PHONE EDIT: plays EDMIA through its own on screen buttons, one press at a time.
(async () => {
  const nap = ms => new Promise(r => setTimeout(r, ms));
  const press = async id => {
    const e = document.getElementById(id), b = e.getBoundingClientRect();
    const at = { bubbles: true, cancelable: true, pointerId: 7, clientX: b.x + b.width / 2, clientY: b.y + b.height / 2 };
    e.dispatchEvent(new PointerEvent('pointerdown', at)); await nap(55); e.dispatchEvent(new PointerEvent('pointerup', at)); await nap(60 + Math.random() * 60);
  };
  const turn = c => [[c[1][0], c[0][0]], [c[1][1], c[0][1]]];
  const rate = (cells, x) => {
    const cols = Array.from({ length: COLS }, (_, c) => { const s = []; for (let r = ROWS - 1; r >= 0; r--) if (grid[r][c]) s.push(grid[r][c].c); return s; });
    for (const c of [0, 1]) cols[x + c].push(cells[1][c], cells[0][c]);
    let s = 0;
    for (let c = 0; c < COLS; c++) for (let r = 0; r < cols[c].length; r++) {
      const v = cols[c][r], up = cols[c][r + 1], side = cols[c + 1] && cols[c + 1][r], corner = cols[c + 1] && cols[c + 1][r + 1];
      if (up === v) s += 1; if (side === v) s += 1;
      if (up === v && side === v && corner === v) s += 9;
    }
    for (const c of cols) s -= c.length * c.length * 0.22;
    return s;
  };
  while (state === 'play') {
    if (!piece) { await nap(30); continue; }
    let best = null, c = piece.cells;
    for (let t = 0; t < 4; t++) { for (let x = 0; x < COLS - 1; x++) { const v = rate(c, x); if (!best || v > best.v) best = { v, t, x }; } c = turn(c); }
    const mine = piece;
    for (let i = 0; i < best.t && piece === mine; i++) await press('btnRotate');
    for (let n = 0; n < 12 && piece === mine && piece.x !== best.x; n++) await press(piece.x < best.x ? 'btnRight' : 'btnLeft');
    if (piece === mine) await press('btnDrop');
    await nap(130);
  }
})();
