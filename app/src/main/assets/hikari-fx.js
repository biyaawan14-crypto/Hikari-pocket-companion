// Efek anime 2D di atas karakter 3D (cuaca, aksesori hari spesial, not musik, tanda "!", confetti). Sama dengan versi PC, tanpa SFX.
// Digambar di ruang virtual setinggi 320 px supaya ukurannya pas di jendela HP yang lebih kecil.
(function () {
  const cv = document.getElementById('fx');
  const g = cv.getContext('2d');
  const stage = document.getElementById('stage');
  let W = 0, H = 0, dpr = 1;
  let S = 1;
  function size() {
    dpr = window.devicePixelRatio || 1;
    S = Math.max(0.2, innerHeight / 320);
    W = innerWidth / S; H = 320;
    cv.width = Math.round(innerWidth * dpr); cv.height = Math.round(innerHeight * dpr);
    g.setTransform(dpr * S, 0, 0, dpr * S, 0, 0);
  }
  addEventListener('resize', size); size();

  // Titik tulang (koordinat jendela) — kanvas 3D dimulai di stage.offsetTop.
  function anchor(name) {
    const a = window.getAnchor && window.getAnchor(name);
    if (!a) return { x: W / 2, y: name === 'feet' ? H - 8 : stage.offsetTop + 60 };
    return { x: a.x / S, y: a.y / S };
  }

  const items = [];
  const loops = {};       // efek terus-menerus: zzz, dots, popcorn
  const now = () => performance.now() / 1000;
  const add = it => { it.t0 = now(); items.push(it); return it; };

  function star(x, y, r, rot, fill, stroke) {
    g.save(); g.translate(x, y); g.rotate(rot); g.beginPath();
    for (let i = 0; i < 10; i++) { const rr = i % 2 ? r * 0.45 : r; const a = i * Math.PI / 5 - Math.PI / 2; g.lineTo(Math.cos(a) * rr, Math.sin(a) * rr); }
    g.closePath(); g.fillStyle = fill; g.fill();
    if (stroke) { g.lineWidth = 1.5; g.strokeStyle = stroke; g.stroke(); }
    g.restore();
  }
  function heart(x, y, s, fill) {
    g.save(); g.translate(x, y); g.scale(s, s); g.beginPath();
    g.moveTo(0, 4); g.bezierCurveTo(-10, -4, -6, -12, 0, -6); g.bezierCurveTo(6, -12, 10, -4, 0, 4);
    g.fillStyle = fill; g.fill(); g.lineWidth = 1 / s; g.strokeStyle = '#fff'; g.stroke(); g.restore();
  }
  function outlinedText(txt, x, y, px, fill, stroke = '#1e1f22', font = '900') {
    g.font = `${font} ${px}px "Segoe UI", "Segoe UI Emoji", sans-serif`;
    g.textAlign = 'center'; g.textBaseline = 'middle';
    g.lineJoin = 'round'; g.lineWidth = Math.max(3, px / 6); g.strokeStyle = stroke; g.strokeText(txt, x, y);
    g.fillStyle = fill; g.fillText(txt, x, y);
  }
  const easeOutBack = k => 1 + 2.7 * Math.pow(k - 1, 3) + 1.7 * Math.pow(k - 1, 2);

  const FX = {
    // Bintang & burung kecil berputar di atas kepala.
    dizzy(sec = 3.5) {
      add({ dur: sec, draw(k, t) {
        const h = anchor('head');
        const n = 5;
        for (let i = 0; i < n; i++) {
          const a = t * 4 + i * Math.PI * 2 / n;
          const x = h.x + Math.cos(a) * 34, y = h.y - 14 + Math.sin(a) * 9;
          const front = Math.sin(a) > 0;
          g.globalAlpha = (front ? 1 : 0.55) * Math.min(1, (1 - k) * 5);
          if (i % 2) outlinedText('🐤', x, y, front ? 15 : 12, '#ffd84a', 'rgba(0,0,0,0)', '400');
          else star(x, y, front ? 8 : 6, t * 5, '#ffe14d', '#b88a00');
        }
        g.globalAlpha = 1;
      } });
    },
    // Debu "puff" di kaki saat mendarat.
    puff(strength = 1) {
      const f = anchor('feet');
      for (let i = 0; i < 7; i++) {
        const dir = (i - 3) / 3;
        add({ dur: 0.7, x: f.x + dir * 14, y: f.y, vx: dir * 60 * strength, r: 6 + Math.random() * 5, draw(k) {
          const x = this.x + this.vx * k, y = this.y - 10 * k;
          g.globalAlpha = 0.7 * (1 - k); g.fillStyle = '#e8e2d6';
          g.beginPath(); g.arc(x, y, this.r * (1 + k * 1.2), 0, Math.PI * 2); g.fill(); g.globalAlpha = 1;
        } });
      }
    },
    // Keringat panik.
    sweat(sec = 1.6) {
      add({ dur: sec, draw(k, t) {
        const h = anchor('head');
        for (let i = 0; i < 2; i++) {
          const ph = ((t * 1.6 + i * 0.5) % 1);
          const x = h.x + (i ? 30 : -28), y = h.y + 14 + ph * 26;
          g.globalAlpha = 1 - ph;
          g.fillStyle = '#7fd0ff'; g.strokeStyle = '#fff'; g.lineWidth = 1.5;
          g.beginPath(); g.moveTo(x, y - 9); g.quadraticCurveTo(x + 6, y, x, y + 4); g.quadraticCurveTo(x - 6, y, x, y - 9); g.fill(); g.stroke();
        }
        g.globalAlpha = 1;
      } });
    },
    // Garis gerak saat dilempar kencang.
    speed(dir = 1) {
      const lines = Array.from({ length: 9 }, () => ({ y: 80 + Math.random() * (H - 120), l: 30 + Math.random() * 50, o: Math.random() }));
      add({ dur: 0.55, draw(k) {
        g.strokeStyle = 'rgba(255,255,255,.85)'; g.lineWidth = 2; g.lineCap = 'round';
        for (const ln of lines) {
          const x = W / 2 - dir * (40 + ln.o * 50 + k * 60);
          g.globalAlpha = (1 - k) * 0.9;
          g.beginPath(); g.moveTo(x, ln.y); g.lineTo(x - dir * ln.l, ln.y); g.stroke();
        }
        g.globalAlpha = 1;
      } });
    },
    // Hati melayang + pipi merona.
    hearts(n = 4) {
      for (let i = 0; i < n; i++) {
        add({ dur: 1.6, delay: i * 0.18, dx: (Math.random() - 0.5) * 50, draw(k, t) {
          if (t < this.delay) return;
          const kk = Math.min(1, (t - this.delay) / (this.dur - this.delay));
          const h = anchor('head');
          g.globalAlpha = 1 - kk;
          heart(h.x + this.dx + Math.sin(t * 6 + i) * 6, h.y - 10 - kk * 50, 1.1 + kk * 0.4, '#ff6b9a');
          g.globalAlpha = 1;
        } });
      }
      FX.blush(2);
    },
    blush(sec = 2) {
      add({ dur: sec, draw(k) {
        const f = anchor('face');
        g.globalAlpha = 0.55 * Math.min(1, (1 - k) * 4);
        g.fillStyle = '#ff7fa8';
        for (const s of [-1, 1]) { g.beginPath(); g.ellipse(f.x + s * 10, f.y - 13, 5, 3, 0, 0, Math.PI * 2); g.fill(); }
        g.strokeStyle = '#ff4f88'; g.lineWidth = 1;
        for (const s of [-1, 1]) for (let j = -1; j <= 1; j++) { g.beginPath(); g.moveTo(f.x + s * 10 + j * 3 - 1, f.y - 15); g.lineTo(f.x + s * 10 + j * 3 + 1, f.y - 11); g.stroke(); }
        g.globalAlpha = 1;
      } });
    },
    // Tanda di atas kepala: "!", "!!", "?", "💢", "…"
    mark(sym = '!', sec = 1.4) {
      add({ dur: sec, draw(k) {
        const h = anchor('head');
        const pop = easeOutBack(Math.min(1, k * 5));
        const x = h.x + 30, y = h.y - 16;
        g.globalAlpha = Math.min(1, (1 - k) * 4);
        if (sym === '💢') {
          g.save(); g.translate(x, y); g.scale(pop, pop);
          g.strokeStyle = '#ff3b3b'; g.lineWidth = 3.2; g.lineCap = 'round';
          for (let i = 0; i < 4; i++) { g.rotate(Math.PI / 2); g.beginPath(); g.moveTo(3, 3); g.quadraticCurveTo(9, 3, 10, 10); g.stroke(); }
          g.restore();
        } else {
          const col = sym === '?' ? '#7fb2ff' : '#ffdd33';
          g.save(); g.translate(x, y); g.scale(pop, pop); outlinedText(sym, 0, 0, sym.length > 1 ? 24 : 28, col); g.restore();
        }
        g.globalAlpha = 1;
      } });
    },
    sparkle(n = 8, sec = 1.2) {
      for (let i = 0; i < n; i++) {
        add({ dur: sec, delay: Math.random() * 0.4, x: W / 2 + (Math.random() - 0.5) * 120, y: stage.offsetTop + 30 + Math.random() * 200, draw(k, t) {
          if (t < this.delay) return;
          const kk = (t - this.delay) / (this.dur - this.delay);
          const s = Math.sin(Math.min(1, kk) * Math.PI);
          g.globalAlpha = s; g.fillStyle = '#fffbe0';
          g.save(); g.translate(this.x, this.y); g.rotate(kk * 2);
          g.beginPath(); for (let j = 0; j < 8; j++) { const r = j % 2 ? 1.5 : 7 * s + 1; const a = j * Math.PI / 4; g.lineTo(Math.cos(a) * r, Math.sin(a) * r); } g.closePath(); g.fill();
          g.restore(); g.globalAlpha = 1;
        } });
      }
    },
    confetti(n = 40) {
      const cols = ['#ff6b9a', '#ffd84a', '#6bdcff', '#9cff8a', '#c28bff'];
      for (let i = 0; i < n; i++) {
        add({ dur: 2.2, x: W / 2, y: stage.offsetTop + 40, vx: (Math.random() - 0.5) * 260, vy: -150 - Math.random() * 220,
          c: cols[i % cols.length], r: Math.random() * 6, draw(k, t) {
            const x = this.x + this.vx * t, y = this.y + this.vy * t + 300 * t * t;
            g.globalAlpha = 1 - k; g.fillStyle = this.c;
            g.save(); g.translate(x, y); g.rotate(t * 8 + this.r); g.fillRect(-3, -1.5, 6, 3); g.restore(); g.globalAlpha = 1;
          } });
      }
    },
    // Awan mendung kecil + hujan + garis suram.
    gloom(sec = 3) {
      add({ dur: sec, draw(k, t) {
        const h = anchor('head');
        const a = Math.min(1, (1 - k) * 4, k * 8);
        g.globalAlpha = a;
        const x = h.x, y = h.y - 32;
        g.fillStyle = '#8a8f99';
        for (const [dx, dy, r] of [[-14, 2, 10], [0, -4, 13], [14, 2, 10], [0, 6, 10]]) { g.beginPath(); g.arc(x + dx, y + dy, r, 0, Math.PI * 2); g.fill(); }
        g.strokeStyle = '#6fa8ff'; g.lineWidth = 1.5;
        for (let i = 0; i < 4; i++) { const ph = (t * 2 + i * 0.27) % 1; const rx = x - 12 + i * 8; g.beginPath(); g.moveTo(rx, y + 14 + ph * 18); g.lineTo(rx - 2, y + 20 + ph * 18); g.stroke(); }
        g.strokeStyle = 'rgba(90,80,140,.6)'; g.lineWidth = 1.2;
        for (let i = 0; i < 4; i++) { const lx = h.x - 30 + i * 4; g.beginPath(); g.moveTo(lx, h.y + 6); g.lineTo(lx, h.y + 34); g.stroke(); }
        g.globalAlpha = 1;
      } });
    },
    // Remah-remah + tulisan "nyam".
    crumbs(sec = 2) {
      add({ dur: sec, draw(k, t) {
        const f = anchor('face');
        g.fillStyle = '#d9a35b';
        for (let i = 0; i < 5; i++) { const ph = (t * 1.5 + i * 0.21) % 1; g.globalAlpha = 1 - ph; g.beginPath(); g.arc(f.x - 6 + i * 3, f.y - 4 + ph * 40, 1.8, 0, Math.PI * 2); g.fill(); }
        g.globalAlpha = Math.min(1, (1 - k) * 3);
        const bob = Math.sin(t * 10) * 2;
        outlinedText('nyam♪', f.x + 36, f.y - 30 + bob, 13, '#fff', '#e46a7c', '800');
        g.globalAlpha = 1;
      } });
    },
    plus(txt = '+1') {
      add({ dur: 0.8, draw(k) { const h = anchor('head'); g.globalAlpha = 1 - k; outlinedText(txt, h.x - 30, h.y - 10 - k * 30, 16, '#ffe14d'); g.globalAlpha = 1; } });
    },

    // ---- Efek terus-menerus ----
    loop(name, on) {
      if (!on) { delete loops[name]; return; }
      if (loops[name]) return;
      loops[name] = { t0: now() };
    }
  };

  // ---- Cuaca & aksesori (digambar tiap frame selama aktif) ----
  let weatherKind = '', accKind = '', flashAt = -9;
  // Jendela HP pas badan, jadi efek di atas kepala butuh Hikari mundur sedikit.
  const ROOM = { rain: 0.72, storm: 0.72, party: 0.82, crescent: 0.86, nightcap: 0.95 };
  const headroom = () => window.setHeadroom && window.setHeadroom(Math.min(ROOM[weatherKind] || 1, ROOM[accKind] || 1));
  FX.weather = k => { weatherKind = k || ''; headroom(); };
  FX.weatherShown = () => weatherKind;
  FX.accessory = k => { accKind = k || ''; headroom(); };
  FX.flash = () => { flashAt = now(); };
  function drawWeather(t) {
    const h = anchor('head');
    if (weatherKind === 'rain' || weatherKind === 'storm') {
      // Awan kecil di atas, tetes hujan memercik di payung.
      const cx = h.x, cy = Math.max(10, h.y - 74);
      const dark = weatherKind === 'storm';
      g.fillStyle = dark ? '#6b6f7a' : '#a9b0bd';
      for (const [dx, dy, r] of [[-20, 3, 12], [-4, -5, 16], [14, 1, 13], [26, 6, 9], [2, 7, 12]]) { g.beginPath(); g.arc(cx + dx, cy + dy, r, 0, Math.PI * 2); g.fill(); }
      const ux = h.x + 22, uy = h.y - 30;                      // payung, gagang turun ke bahu
      g.save(); g.translate(ux, uy); g.rotate(-0.22 + Math.sin(t * 1.4) * 0.04);
      g.strokeStyle = '#3b2f2f'; g.lineWidth = 2.2;
      g.beginPath(); g.moveTo(0, 0); g.lineTo(0, 86); g.arc(-5, 86, 5, 0, Math.PI, false); g.stroke();
      const cols = ['#ff7aa8', '#ffffff'];
      for (let i = 0; i < 6; i++) {
        const a0 = Math.PI + i * Math.PI / 6, a1 = a0 + Math.PI / 6;
        g.beginPath(); g.moveTo(0, 0); g.arc(0, 0, 40, a0, a1); g.closePath(); g.fillStyle = cols[i % 2]; g.fill();
      }
      g.strokeStyle = '#c94f7c'; g.lineWidth = 1.5; g.beginPath(); g.arc(0, 0, 40, Math.PI, 0); g.stroke();
      g.restore();
      g.strokeStyle = 'rgba(120,170,255,.9)'; g.lineWidth = 1.6;
      for (let i = 0; i < 9; i++) {
        const ph = (t * 1.6 + i * 0.137) % 1;
        const rx = cx - 30 + (i * 7.3) % 60;
        const top = cy + 14, hit = uy - 36 + Math.abs(rx - ux) * 0.55;
        const y = top + ph * (hit - top + 6);
        if (y < hit) { g.beginPath(); g.moveTo(rx, y); g.lineTo(rx - 1.5, y + 7); g.stroke(); }
        else { g.globalAlpha = 0.8; g.beginPath(); g.arc(rx, hit, 2.5, Math.PI, 0); g.stroke(); g.globalAlpha = 1; }
      }
      if (dark && Math.floor(t * 0.6) % 4 === 0 && (t * 0.6) % 1 < 0.15) {   // kilat kecil di awan
        g.strokeStyle = '#ffe14d'; g.lineWidth = 2.5; g.beginPath();
        g.moveTo(cx + 4, cy + 10); g.lineTo(cx - 4, cy + 22); g.lineTo(cx + 3, cy + 22); g.lineTo(cx - 6, cy + 36); g.stroke();
      }
    } else if (weatherKind === 'hot') {
      // Kipas tangan di depan wajah + keringat + gelombang panas.
      const f = anchor('face');
      g.save(); g.translate(f.x + 26, f.y + 18); g.rotate(-0.6 + Math.sin(t * 9) * 0.35);
      g.fillStyle = '#ffd3e2'; g.strokeStyle = '#d06a8f'; g.lineWidth = 1.3;
      g.beginPath(); g.moveTo(0, 0); g.arc(0, 0, 22, -Math.PI * 0.85, -Math.PI * 0.15); g.closePath(); g.fill(); g.stroke();
      for (let i = 1; i < 5; i++) { const a = -Math.PI * 0.85 + i * Math.PI * 0.14; g.beginPath(); g.moveTo(0, 0); g.lineTo(Math.cos(a) * 22, Math.sin(a) * 22); g.stroke(); }
      g.restore();
      const ph = (t * 0.7) % 1;
      g.globalAlpha = 1 - ph; g.fillStyle = '#8fd0ff';
      g.beginPath(); const sx = h.x - 20, sy = h.y - 4 + ph * 18; g.moveTo(sx, sy - 6); g.quadraticCurveTo(sx + 5, sy + 2, sx, sy + 4); g.quadraticCurveTo(sx - 5, sy + 2, sx, sy - 6); g.fill();
      g.globalAlpha = 0.5; g.strokeStyle = '#ff9b54'; g.lineWidth = 1.5;
      for (let i = 0; i < 3; i++) { const x = h.x - 22 + i * 22; g.beginPath(); for (let k = 0; k <= 10; k++) { const yy = h.y - 40 - k * 2.5; g.lineTo(x + Math.sin(t * 6 + k * 0.8 + i) * 3, yy); } g.stroke(); }
      g.globalAlpha = 1;
    }
    if (t - flashAt < 0.35) { g.fillStyle = `rgba(255,255,240,${0.55 * (1 - (t - flashAt) / 0.35)})`; g.fillRect(0, 0, W, H); }
  }
  function drawAccessory(t) {
    if (!accKind) return;
    const h = anchor('head');
    const x = h.x, y = h.y - 30;
    if (accKind === 'party') {                    // topi pesta kerucut
      g.save(); g.translate(x + 4, y + 8); g.rotate(0.18); g.scale(1.25, 1.25);
      g.beginPath(); g.moveTo(-14, 6); g.lineTo(0, -30); g.lineTo(14, 6); g.closePath();
      g.fillStyle = '#5b8cff'; g.fill();
      g.save(); g.clip(); g.strokeStyle = '#ffe14d'; g.lineWidth = 4;
      for (let i = -3; i < 4; i++) { g.beginPath(); g.moveTo(-20, i * 10); g.lineTo(20, i * 10 - 12); g.stroke(); }
      g.restore();
      g.fillStyle = '#ff5c8a'; g.beginPath(); g.arc(0, -31, 4.5, 0, Math.PI * 2); g.fill();
      g.restore();
    } else if (accKind === 'nightcap') {          // topi tidur
      g.save(); g.translate(x, y + 6);
      g.fillStyle = '#7f8cff'; g.beginPath(); g.moveTo(-18, 6); g.quadraticCurveTo(0, -24, 26, -6 + Math.sin(t * 2) * 3); g.quadraticCurveTo(8, -4, 18, 6); g.closePath(); g.fill();
      g.fillStyle = '#fff'; g.fillRect(-19, 3, 38, 6);
      g.beginPath(); g.arc(27, -6 + Math.sin(t * 2) * 3, 4.5, 0, Math.PI * 2); g.fill();
      g.restore();
    } else if (accKind === 'flag') {              // bendera merah putih kecil
      const fx0 = h.x + 34, fy0 = h.y - 22;
      g.strokeStyle = '#6b4b2a'; g.lineWidth = 2; g.beginPath(); g.moveTo(fx0, fy0); g.lineTo(fx0, fy0 + 52); g.stroke();
      for (let k = 0; k < 2; k++) {
        g.fillStyle = k ? '#ffffff' : '#e8242c'; g.beginPath();
        for (let i = 0; i <= 8; i++) { const xx = fx0 + i * 3, w = Math.sin(t * 5 + i * 0.7) * 1.6; g.lineTo(xx, fy0 + k * 8 + w); }
        for (let i = 8; i >= 0; i--) { const xx = fx0 + i * 3, w = Math.sin(t * 5 + i * 0.7) * 1.6; g.lineTo(xx, fy0 + k * 8 + 8 + w); }
        g.closePath(); g.fill();
      }
      g.strokeStyle = 'rgba(0,0,0,.25)'; g.lineWidth = 0.8; g.strokeRect(fx0, fy0, 24, 16);
    } else if (accKind === 'ketupat') {           // ketupat menggantung di samping kepala
      const kx = h.x - 36, ky = h.y - 4 + Math.sin(t * 2) * 2;
      g.strokeStyle = '#7a5a2a'; g.lineWidth = 1; g.beginPath(); g.moveTo(kx, ky - 24); g.lineTo(kx, ky - 13); g.stroke();
      g.save(); g.translate(kx, ky); g.rotate(Math.PI / 4);
      g.fillStyle = '#8fc93a'; g.fillRect(-9, -9, 18, 18);
      g.strokeStyle = '#4f8a1d'; g.lineWidth = 1.4;
      for (let i = -1; i <= 1; i++) { g.beginPath(); g.moveTo(i * 6, -9); g.lineTo(i * 6, 9); g.stroke(); g.beginPath(); g.moveTo(-9, i * 6); g.lineTo(9, i * 6); g.stroke(); }
      g.restore();
    } else if (accKind === 'crescent') {          // bulan sabit + bintang (Ramadan)
      const mx = h.x + 30, my = h.y - 34;
      g.fillStyle = '#ffd54a'; g.beginPath(); g.arc(mx, my, 9, 0, Math.PI * 2); g.fill();
      g.globalCompositeOperation = 'destination-out'; g.beginPath(); g.arc(mx + 4, my - 2, 8, 0, Math.PI * 2); g.fill();
      g.globalCompositeOperation = 'source-over';
      star(mx + 9, my - 9, 4 + Math.sin(t * 3) * 0.8, 0, '#fff3a0');
    }
  }

  function drawLoops(t) {
    drawWeather(t);
    drawAccessory(t);
    if (loops.notes) {
      const h = anchor('head');
      const tt = t - loops.notes.t0;
      for (let i = 0; i < 3; i++) {
        const ph = (tt * 0.5 + i / 3) % 1;
        const side = i % 2 ? 1 : -1;
        g.globalAlpha = Math.sin(ph * Math.PI);
        outlinedText(i % 2 ? '♫' : '♪', h.x + side * (26 + ph * 14) + Math.sin(tt * 3 + i) * 5, h.y + 10 - ph * 50, 16 + ph * 6, ['#ff8fc1', '#8fd3ff', '#ffe066'][i], '#2b2b3a', '900');
      }
      g.globalAlpha = 1;
    }
    if (loops.dots) {
      const h = anchor('head');
      const tt = t - loops.dots.t0;
      g.fillStyle = 'rgba(30,31,34,.85)';
      g.beginPath(); g.ellipse(h.x + 34, h.y - 14, 22, 12, 0, 0, Math.PI * 2); g.fill();
      g.beginPath(); g.arc(h.x + 16, h.y - 2, 3, 0, Math.PI * 2); g.fill();
      for (let i = 0; i < 3; i++) {
        const up = Math.max(0, Math.sin(tt * 6 - i * 0.9)) * 3;
        g.fillStyle = '#fff'; g.beginPath(); g.arc(h.x + 24 + i * 10, h.y - 14 - up, 3, 0, Math.PI * 2); g.fill();
      }
    }
  }

  let lastDraw = 0, dirty = false;
  function frame(ts) {
    requestAnimationFrame(frame);
    if (document.hidden || ts - lastDraw < 30) return;
    const busy = items.length || weatherKind || accKind || Object.keys(loops).length || now() - flashAt < 0.5;
    if (!busy && !dirty) return;
    lastDraw = ts; dirty = !!busy;
    const t = now();
    g.clearRect(0, 0, W, H);
    for (let i = items.length - 1; i >= 0; i--) {
      const it = items[i];
      const el = t - it.t0;
      if (el > it.dur) { items.splice(i, 1); continue; }
      try { it.draw(el / it.dur, el); } catch (_) {}
    }
    drawLoops(t);
  }
  requestAnimationFrame(frame);

  window.FX = FX;

  // ---- API untuk aplikasi (dipanggil OverlayService lewat evaluateJavascript) ----
  // Efek cuaca hanya ±1 menit saat cuaca berubah, lalu hilang supaya tidak mengganggu.
  let weatherTimer = null;
  window.hkWeather = function (kind) {
    clearTimeout(weatherTimer);
    const k = ['rain', 'storm', 'hot'].includes(kind) ? kind : '';
    FX.weather(k);
    if (k === 'storm') { FX.flash(); FX.mark('!!', 1.2); FX.sweat(1.6); }
    if (k) weatherTimer = setTimeout(() => FX.weather(''), 60000);
  };
  window.hkAccessory = k => FX.accessory(k);
  window.hkFx = function (name) {
    if (name === 'confetti') { FX.confetti(36); FX.sparkle(8); }
    else if (name === 'sparkle') FX.sparkle(8);
    else if (name === 'mark') FX.mark('!!', 1.4);
  };
  // Not musik saat joget, titik-titik saat mikir.
  const baseSetAction = window.setAction;
  window.setAction = function (name) {
    const n = String(name || '').toLowerCase();
    FX.loop('notes', n === 'dance' || n === 'sing');
    FX.loop('dots', n === 'think');
    if (n === 'dance' && window.danceStyle) window.danceStyle();   // tiap disuruh joget: gaya lain
    return baseSetAction(name);
  };
})();
