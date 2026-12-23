/*
 * Mesin karakter 3D Hikari (Three.js).
 *
 * Model hikari.glb memakai rig MMD; animasi bawaannya hampir tidak menggerakkan lengan/kaki
 * (lengan tetap pose T). Jadi pose tubuh disusun sendiri dari rotasi tulang, sedangkan
 * ekspresi wajah (kelopak mata, rahang) diambil dari klip Face_* bawaan.
 *
 * API untuk OverlayService (dipanggil lewat evaluateJavascript):
 *   setAction(name), setMood(mood), onTouch(type, x, y), setTalking('1'|'0'),
 *   setOutfit(cssFilter), setAccessory(emoji), getDiagnostics()
 */
(function () {
  'use strict';
  const BUILD_TAG = '2026-12-21-threejs-poses';
  const T = window.THREE;
  const DEG = Math.PI / 180;

  // ---- Tulang (akhiran angka nama node; nama Jepang di file rusak jadi tidak dipakai) ----
  const B = {
    center: '014', spine: '075', spine1: '076', chest: '077', neck: '078', head: '079',
    armL: '0481', elbowL: '0483', wristL: '0485', armR: '0545', elbowR: '0547', wristR: '0549',
    legL: '067', kneeL: '068', ankleL: '069', legR: '063', kneeR: '064', ankleR: '065',
    lidL: '0159', lidR: '0160', jaw: '0187', eyeL: '081', eyeR: '086'
  };
  const PAIRS = {
    arm: ['armL', 'armR'], elbow: ['elbowL', 'elbowR'], wrist: ['wristL', 'wristR'],
    leg: ['legL', 'legR'], knee: ['kneeL', 'kneeR'], ankle: ['ankleL', 'ankleR']
  };
  const POSE_BONES = ['spine', 'spine1', 'chest', 'neck', 'head', 'armL', 'elbowL', 'wristL',
    'armR', 'elbowR', 'wristR', 'legL', 'kneeL', 'ankleL', 'legR', 'kneeR', 'ankleR'];

  // Simetris: [bagian, sumbu, derajat] -> entri kiri & kanan (sumbu y/z dicerminkan).
  function S(part, axis, deg) {
    const [l, r] = PAIRS[part];
    return [[l, axis, deg], [r, axis, axis === 'x' ? deg : -deg]];
  }
  function sym(...items) { return items.flatMap(i => (i.length === 3 && PAIRS[i[0]]) ? S(...i) : [i]); }

  // ---- Pose (rotasi sumbu dunia dari pose ikat, urut induk -> anak) ----
  const ARMS_DOWN = sym(['arm', 'z', -50], ['arm', 'x', -16], ['elbow', 'x', -10]);
  const POSES = {
    stand: ARMS_DOWN,
    sit: sym(['leg', 'x', -86], ['knee', 'x', 84], ['ankle', 'x', -4],
      ['arm', 'z', -52], ['arm', 'x', -30], ['elbow', 'x', -38]),
    eat: [...sym(['leg', 'x', -86], ['knee', 'x', 84]),
      ['spine', 'x', 6],
      ['armL', 'z', -50], ['armL', 'x', -48], ['elbowL', 'x', -62],
      ['armR', 'z', 48], ['armR', 'x', -50], ['elbowR', 'x', -95]],
    read: [...sym(['leg', 'x', -86], ['knee', 'x', 84]),
      ['spine', 'x', 8], ['head', 'x', 14],
      ...sym(['arm', 'z', -46], ['arm', 'x', -42], ['elbow', 'x', -78])],
    drink: [...ARMS_DOWN.filter(e => e[0][e[0].length - 1] === 'L'),
      ['armR', 'z', 46], ['armR', 'x', -40], ['elbowR', 'x', -118], ['head', 'x', -6]],
    pickup: [['spine', 'x', 34], ['head', 'x', 10],
      ...sym(['leg', 'x', -78], ['knee', 'x', 118], ['ankle', 'x', -30],
        ['arm', 'z', -44], ['arm', 'x', -62], ['elbow', 'x', -10])],
    holdPillow: [['head', 'x', 6], ...sym(['arm', 'z', -55], ['arm', 'x', -35], ['elbow', 'x', -70])],
    // Berbaring miring di sisi kanan (rig diputar 90 deg), lutut sedikit ditekuk.
    lie: [['spine', 'x', 10], ['head', 'z', -8], ['head', 'x', 6],
      ...sym(['leg', 'x', -42], ['knee', 'x', 70]),
      ['armR', 'z', 40], ['armR', 'x', -70], ['elbowR', 'x', -80], ['elbowR', 'y', 40],
      ['armL', 'z', -62], ['armL', 'x', -36], ['elbowL', 'x', -46]],
    // Duduk di kursi gaming menghadap monitor (nonton), tangan ke arah keyboard.
    perch: [['spine', 'x', 2],
      ...sym(['leg', 'x', -82], ['knee', 'x', 70], ['ankle', 'x', 10],
        ['arm', 'z', -40], ['arm', 'x', -14], ['elbow', 'x', -20])],
    watchSit: [['spine', 'x', 4], ['head', 'x', -4],
      ...sym(['leg', 'x', -84], ['knee', 'x', 80], ['ankle', 'x', -6],
        ['arm', 'z', -54], ['arm', 'x', -24], ['elbow', 'x', -48])],
    // Jongkok sambil memeluk lutut (dipakai saat nonton, rig diputar membelakangi kamera).
    crouch: [['spine', 'x', 24], ['head', 'x', -6],
      ...sym(['leg', 'x', -118], ['knee', 'x', 138], ['ankle', 'x', -22],
        ['arm', 'z', -34], ['arm', 'x', -62], ['elbow', 'x', -64])],
    think: [...ARMS_DOWN.filter(e => e[0][e[0].length - 1] === 'L'),
      ['armR', 'z', 50], ['armR', 'x', -55], ['elbowR', 'x', -112], ['elbowR', 'y', -25], ['head', 'z', 8]],
    waveUp: [...ARMS_DOWN.filter(e => e[0][e[0].length - 1] === 'L'),
      ['armR', 'z', -40], ['armR', 'x', -10], ['elbowR', 'z', -40]],
    armsUp: sym(['arm', 'z', 105], ['arm', 'x', -14], ['elbow', 'z', -20]),
    hug: sym(['arm', 'z', -30], ['arm', 'x', -72], ['elbow', 'y', 30]),
    surprised: sym(['arm', 'z', -32], ['arm', 'x', -28], ['elbow', 'x', -70]),
    sad: [['spine', 'x', 8], ['head', 'x', 22], ...sym(['arm', 'z', -56], ['arm', 'x', -12])],
    stretch: sym(['arm', 'z', 75], ['arm', 'x', -8], ['elbow', 'z', -5]),
    push: [['spine', 'x', 14], ...sym(['arm', 'z', -24], ['arm', 'x', -70], ['elbow', 'x', -28])],
    guard: [['spine', 'x', 8], ...sym(['leg', 'x', -12], ['knee', 'x', 18],
      ['arm', 'z', -36], ['arm', 'x', -50], ['elbow', 'x', -110])],
    daydream: [['head', 'x', -14], ['head', 'z', 10], ...sym(['arm', 'z', -48], ['arm', 'x', 14], ['elbow', 'x', -40])]
  };

  // ---- Aksi: pose dasar, wajah, properti, gerak tambahan, posisi rig, kamera ----
  const ACTIONS = {
    idle: { pose: 'stand' },
    wait: { pose: 'stand' },
    talk: { pose: 'stand', face: 'happy', dyn: 'talkGesture' },
    walk: { pose: 'stand', dyn: 'walk' },
    eat: { pose: 'eat', props: ['table', 'chair', 'bowl', 'spoon'], rig: 'sit', dyn: 'eat', face: 'happy' },
    drink: { pose: 'drink', props: ['cup'], dyn: 'drink' },
    sleep: { seq: 'sleep' },
    sleepy: { pose: 'stand', dyn: 'sleepy', lids: 0.55 },
    peek: { pose: 'stand', dyn: 'peek', face: 'happy' },
    play: { pose: 'armsUp', dyn: 'cheer', face: 'happy' },
    cheer: { pose: 'armsUp', dyn: 'cheer', face: 'happy' },
    dance: { pose: 'stand', dyn: 'dance', face: 'happy' },
    sing: { pose: 'stand', dyn: 'sing', face: 'happy' },
    read: { pose: 'read', props: ['chair', 'book'], rig: 'sit', dyn: 'read' },
    sit: { pose: 'sit', props: ['chair'], rig: 'sit' },
    wave: { pose: 'waveUp', dyn: 'wave', face: 'happy' },
    greet: { pose: 'waveUp', dyn: 'wave', face: 'happy' },
    clean: { pose: 'push', dyn: 'clean' },
    exercise: { pose: 'guard', dyn: 'punch' },
    think: { pose: 'think', face: 'think', dyn: 'think' },
    jump: { pose: 'armsUp', dyn: 'jump', face: 'happy' },
    happy: { pose: 'stand', dyn: 'bounce', face: 'happy' },
    hug: { pose: 'hug', face: 'shy', dyn: 'sway' },
    surprised: { pose: 'surprised', face: 'surprised', dyn: 'hop' },
    hungry: { pose: 'sad', face: 'sad' },
    sad: { pose: 'sad', face: 'sad' },
    wakeup: { pose: 'stretch', face: 'surprised', dyn: 'stretch' },
    lookaround: { pose: 'stand', dyn: 'lookaround' },
    daydream: { pose: 'daydream', lids: 0.35, dyn: 'sway' },
    blink: { pose: 'stand', blinkNow: true },
    watch: { seq: 'watch' },
    // Duduk di tepi atas jendela, kaki menggantung & bergoyang.
    perch: { pose: 'perch', rig: 'perch', dyn: 'perch', face: 'happy' }
  };
  const ALIASES = { wake_up: 'wakeup', look_around: 'lookaround', thinking: 'think', talking: 'talk' };

  // ---------------------------------------------------------------------------------------
  const statusEl = document.getElementById('status');
  function showStatus(msg) { if (statusEl) { statusEl.style.display = 'block'; statusEl.textContent = msg; } }
  function hideStatus() { if (statusEl) statusEl.style.display = 'none'; }
  let lastRenderer = 'unknown';
  function reportError(msg) {
    const full = String(msg) + ' [' + lastRenderer + '] [' + BUILD_TAG + ']';
    showStatus('3D error: ' + full);
    if (window.Android && Android.on3DError) { try { Android.on3DError(full); } catch (_) {} }
  }

  let renderer;
  try {
    renderer = new T.WebGLRenderer({ antialias: true, alpha: true, powerPreference: 'low-power',
      preserveDrawingBuffer: !!(window.HIKARI_LAB || window.HIKARI_PICK) });
  } catch (e) {
    reportError('WebGL tidak tersedia di WebView (' + (e && e.message) + ')');
    return;
  }
  try {
    const gl = renderer.getContext();
    const dbg = gl.getExtension('WEBGL_debug_renderer_info');
    lastRenderer = String(dbg ? gl.getParameter(dbg.UNMASKED_RENDERER_WEBGL) : 'webgl').slice(0, 48);
  } catch (_) {}
  renderer.outputColorSpace = T.SRGBColorSpace;
  renderer.setPixelRatio(Math.min(window.devicePixelRatio || 1, 2));
  renderer.setClearColor(0x000000, 0);
  const host = document.getElementById('stage') || document.body;
  host.appendChild(renderer.domElement);

  const scene = new T.Scene();
  const camera = new T.PerspectiveCamera(30, 1, 0.05, 50);
  scene.add(new T.HemisphereLight(0xffffff, 0x9aa3b5, 2.1));
  const sun = new T.DirectionalLight(0xffffff, 1.5);
  sun.position.set(1.2, 2.5, 3);
  scene.add(sun);
  const rim = new T.DirectionalLight(0xffe6f2, 0.6);
  rim.position.set(-2, 1.5, -2);
  scene.add(rim);

  const rig = new T.Group();
  scene.add(rig);
  const props = {};
  const propRoot = new T.Group();
  scene.add(propRoot);

  let model = null;
  let bones = {};
  let bind = new Map();
  let poseCache = {};
  let ready = false;

  function resize() {
    const w = Math.max(1, host.clientWidth || window.innerWidth);
    const h = Math.max(1, host.clientHeight || window.innerHeight);
    renderer.setSize(w, h, false);
    renderer.domElement.style.width = w + 'px';
    renderer.domElement.style.height = h + 'px';
    camera.aspect = w / h;
    camera.updateProjectionMatrix();
  }
  window.addEventListener('resize', resize);
  resize();

  // ---- Matematika tulang ----
  const AX = { x: new T.Vector3(1, 0, 0), y: new T.Vector3(0, 1, 0), z: new T.Vector3(0, 0, 1) };
  const tmpQ = new T.Quaternion();
  const tmpQ2 = new T.Quaternion();
  const tmpV = new T.Vector3();
  function rotWorld(bone, axis, rad) {
    if (!bone || !rad) return;
    bone.parent.getWorldQuaternion(tmpQ);
    tmpV.copy(AX[axis]).applyQuaternion(tmpQ.invert());
    tmpQ2.setFromAxisAngle(tmpV, rad);
    bone.quaternion.premultiply(tmpQ2);
  }
  function computePose(list) {
    const saveQ = rig.quaternion.clone();
    const saveP = rig.position.clone();
    rig.quaternion.identity();
    rig.position.set(0, 0, 0);
    for (const k of POSE_BONES) bones[k].quaternion.copy(bind.get(k));
    rig.updateMatrixWorld(true);
    for (const [k, axis, deg] of list) rotWorld(bones[k], axis, deg * DEG);
    const out = {};
    for (const k of POSE_BONES) out[k] = bones[k].quaternion.clone();
    rig.quaternion.copy(saveQ);
    rig.position.copy(saveP);
    return out;
  }
  function poseOf(name) {
    if (!poseCache[name]) poseCache[name] = computePose(POSES[name] || POSES.stand);
    return poseCache[name];
  }

  // Wajah: kelopak atas digeser turun (kedip/tidur), bibir bawah & dagu turun (bicara).
  // Klip Face_* bawaan hampir tidak menutup mata, jadi tidak dipakai.
  const FACES = {
    neutral: { eyes: 0, mouth: 0 }, happy: { eyes: 0.22, mouth: 0.12 }, sad: { eyes: 0.38, mouth: 0 },
    surprised: { eyes: -0.25, mouth: 0.55 }, shy: { eyes: 0.32, mouth: 0 }, think: { eyes: 0.15, mouth: 0 },
    angry: { eyes: 0.3, mouth: 0 }
  };
  let lidBones = [], mouthBones = [];
  function setupFace(byId) {
    const head = byId['0115'];
    if (!head) return;
    rig.updateMatrixWorld(true);
    for (const [from, to, pupil] of [[143, 158, '085'], [167, 182, '090']]) {
      if (!byId[pupil]) continue;
      const c = head.worldToLocal(byId[pupil].getWorldPosition(new T.Vector3()));
      for (let i = from; i <= to; i++) {
        const b = byId['0' + i];
        if (!b || b.parent !== head) continue;
        const rel = b.position.y - c.y;
        if (rel > 0.003) lidBones.push({ bone: b, y0: b.position.y, dy: -(rel + 0.009) });
      }
    }
    for (const i of [196, 197, 198, 199, 200, 201, 202, 203, 210, 212, 213, 214, 215, 216, 217, 218, 219]) {
      const b = byId['0' + i]; if (b) mouthBones.push({ bone: b, y0: b.position.y, drop: 0.007 });
    }
    for (const i of [188, 189]) { const b = byId['0' + i]; if (b) mouthBones.push({ bone: b, y0: b.position.y, drop: 0.0045 }); }
  }
  let gltfAnimations = [];

  // ---- Properti (furnitur & benda) ----
  function mat(color, rough = 0.7) { return new T.MeshStandardMaterial({ color, roughness: rough, metalness: 0.02 }); }
  function box(w, h, d, m) { return new T.Mesh(new T.BoxGeometry(w, h, d), m); }
  function cyl(rt, rb, h, m, seg = 20) { return new T.Mesh(new T.CylinderGeometry(rt, rb, h, seg), m); }
  function buildProps() {
    const wood = mat(0xc98d5c, 0.6), woodDark = mat(0x9c6a43, 0.6);
    // Meja makan kecil di depan Hikari.
    const table = new T.Group();
    const top = box(0.92, 0.045, 0.46, wood); top.position.y = 0.66; table.add(top);
    for (const [x, z] of [[-0.41, -0.19], [0.41, -0.19], [-0.41, 0.19], [0.41, 0.19]]) {
      const leg = box(0.045, 0.64, 0.045, woodDark); leg.position.set(x, 0.32, z); table.add(leg);
    }
    table.position.set(0, 0, 0.5);
    props.table = table;
    // Kursi di belakang/bawah Hikari.
    const chair = new T.Group();
    const seat = box(0.48, 0.05, 0.44, wood); seat.position.y = 0.44; chair.add(seat);
    const back = box(0.48, 0.5, 0.04, wood); back.position.set(0, 0.72, -0.21); chair.add(back);
    for (const [x, z] of [[-0.21, -0.19], [0.21, -0.19], [-0.21, 0.19], [0.21, 0.19]]) {
      const leg = box(0.04, 0.44, 0.04, woodDark); leg.position.set(x, 0.22, z); chair.add(leg);
    }
    chair.position.set(0, 0, -0.02);
    props.chair = chair;
    // Mangkuk nasi di meja.
    const bowl = new T.Group();
    const cup = new T.Mesh(new T.SphereGeometry(0.1, 24, 12, 0, Math.PI * 2, Math.PI / 2, Math.PI / 2), mat(0xfaf6ef, 0.35));
    cup.material.side = T.DoubleSide; bowl.add(cup);
    const rice = new T.Mesh(new T.SphereGeometry(0.088, 20, 10, 0, Math.PI * 2, 0, Math.PI / 2.4), mat(0xffffff, 0.9));
    rice.scale.y = 0.5; rice.position.y = -0.012; bowl.add(rice);
    const band = cyl(0.1, 0.1, 0.012, mat(0xe46a7c, 0.4), 24); band.position.y = -0.035; bowl.add(band);
    bowl.position.set(0.06, 0.775, 0.4);
    props.bowl = bowl;
    // Benda di tangan (mengikuti pergelangan kanan).
    const spoon = new T.Group();
    const stick = cyl(0.007, 0.007, 0.16, mat(0xd9dde3, 0.25)); stick.rotation.z = Math.PI / 2; spoon.add(stick);
    const head = new T.Mesh(new T.SphereGeometry(0.022, 12, 8), mat(0xd9dde3, 0.25)); head.scale.set(1.3, 0.45, 1); head.position.x = 0.09; spoon.add(head);
    props.spoon = spoon; spoon.userData.follow = { bone: 'wristR', offset: [-0.02, -0.03, 0.04] };
    const cupMesh = new T.Group();
    const mug = cyl(0.038, 0.034, 0.09, mat(0x8fc9ff, 0.4)); cupMesh.add(mug);
    const tea = cyl(0.034, 0.034, 0.004, mat(0xb5793d, 0.5)); tea.position.y = 0.04; cupMesh.add(tea);
    props.cup = cupMesh; cupMesh.userData.follow = { bone: 'wristR', offset: [0, -0.02, 0.05] };
    const book = new T.Group();
    const cover = box(0.2, 0.025, 0.15, mat(0x6c8cff, 0.6)); book.add(cover);
    const pages = box(0.19, 0.02, 0.14, mat(0xfffaf0, 0.9)); pages.position.y = 0.006; book.add(pages);
    props.book = book; book.userData.follow = { mid: ['wristL', 'wristR'], offset: [0, 0.02, 0.06], tilt: -0.9 };
    // Bantal & kasur lipat untuk tidur.
    const pillow = new T.Mesh(new T.SphereGeometry(0.5, 28, 16), mat(0xf6f0ff, 0.85));
    pillow.scale.set(0.34, 0.1, 0.22);
    const pillowG = new T.Group(); pillowG.add(pillow);
    props.pillow = pillowG;
    const futon = new T.Group();
    const mattress = box(1.75, 0.07, 0.72, mat(0xa9b8ee, 0.9)); mattress.position.y = 0.035; futon.add(mattress);
    const trim = box(1.77, 0.02, 0.74, mat(0xf2a3b8, 0.9)); trim.position.y = 0.01; futon.add(trim);
    props.futon = futon;
    // Kursi gaming putih (pose nonton). Disusun menghadap +z lalu diputar.
    const white = mat(0xf2f2f0, 0.45), grey = mat(0x3a3d44, 0.6), black = mat(0x1b1c20, 0.5);
    const station = new T.Group();
    const gchair = new T.Group();
    const seatG = box(0.52, 0.08, 0.5, white); seatG.position.y = 0.44; gchair.add(seatG);
    const cushion = box(0.42, 0.03, 0.4, grey); cushion.position.y = 0.49; gchair.add(cushion);
    const backG = box(0.5, 0.78, 0.07, white); backG.position.set(0, 0.88, -0.26); backG.rotation.x = -0.12; gchair.add(backG);
    const mesh = box(0.36, 0.6, 0.02, grey); mesh.position.set(0, 0.86, -0.22); mesh.rotation.x = -0.12; gchair.add(mesh);
    const headG = box(0.34, 0.14, 0.09, white); headG.position.set(0, 1.36, -0.32); headG.rotation.x = -0.12; gchair.add(headG);
    for (const x of [-0.3, 0.3]) {
      const post = box(0.04, 0.18, 0.04, black); post.position.set(x, 0.55, -0.02); gchair.add(post);
      const arm = box(0.08, 0.035, 0.3, white); arm.position.set(x, 0.65, 0.0); gchair.add(arm);
    }
    const lift = cyl(0.03, 0.03, 0.3, black); lift.position.y = 0.25; gchair.add(lift);
    for (let i = 0; i < 5; i++) {
      const a = i * Math.PI * 2 / 5;
      const spoke = box(0.04, 0.03, 0.32, white); spoke.position.set(Math.sin(a) * 0.15, 0.07, Math.cos(a) * 0.15); spoke.rotation.y = a; gchair.add(spoke);
      const wheel = new T.Mesh(new T.SphereGeometry(0.03, 10, 8), black); wheel.position.set(Math.sin(a) * 0.3, 0.03, Math.cos(a) * 0.3); gchair.add(wheel);
    }
    station.add(gchair);
    const desk = new T.Group();
    const dtop = box(1.25, 0.04, 0.55, white); dtop.position.y = 0.74; desk.add(dtop);
    for (const x of [-0.58, 0.58]) { const dl = box(0.04, 0.72, 0.5, white); dl.position.set(x, 0.36, 0); desk.add(dl); }
    const shelf = box(1.2, 0.03, 0.5, white); shelf.position.y = 0.5; desk.add(shelf);
    const kb = box(0.46, 0.022, 0.15, grey); kb.position.set(-0.05, 0.775, -0.12); desk.add(kb);
    const rgb = box(0.46, 0.006, 0.01, new T.MeshBasicMaterial({ color: 0x7dffb0 })); rgb.position.set(-0.05, 0.77, -0.04); desk.add(rgb);
    const stand = box(0.05, 0.22, 0.05, black); stand.position.set(-0.05, 0.87, 0.14); desk.add(stand);
    const foot = box(0.2, 0.015, 0.14, black); foot.position.set(-0.05, 0.765, 0.14); desk.add(foot);
    const panel = box(0.7, 0.42, 0.03, black); panel.position.set(-0.05, 1.18, 0.15); desk.add(panel);
    const screenMat = new T.MeshBasicMaterial({ color: 0x9fdcff });
    const screenM = box(0.66, 0.38, 0.005, screenMat); screenM.position.set(-0.05, 1.18, 0.133); desk.add(screenM);
    const pc = box(0.2, 0.42, 0.42, black); pc.position.set(0.42, 0.98, 0.05); desk.add(pc);
    const fan = new T.Mesh(new T.TorusGeometry(0.06, 0.008, 8, 24), new T.MeshBasicMaterial({ color: 0xc58cff }));
    fan.position.set(0.31, 1.02, 0.05); fan.rotation.y = Math.PI / 2; desk.add(fan);
    desk.position.set(0, 0, 0.62);   // meja & monitor tidak dipasang (user: pose nonton tanpa meja/monitor)
    station.rotation.y = WATCH_YAW * Math.PI / 180;
    props.station = station;
    props.station.userData.screen = screenMat;
    for (const k in props) { props[k].visible = false; props[k].userData.show = 0; propRoot.add(props[k]); }
  }
  function setProps(list) {
    const want = new Set(list || []);
    for (const k in props) props[k].userData.want = want.has(k);
  }

  // ---- Status animasi ----
  let action = 'idle';
  let actionDef = ACTIONS.idle;
  let actionStart = 0;
  let base = {};          // quaternion pose saat ini (sebelum gerak tambahan)
  let target = null;      // pose tujuan
  let blendRate = 6;
  const rigNow = { px: 0, py: 0, pz: 0, rx: 0, ry: 0, rz: 0 };
  let rigTarget = { px: 0, py: 0, pz: 0, rx: 0, ry: 0, rz: 0 };
  let faceName = 'neutral';
  let faceW = 0;
  let lidsHalf = 0;
  let talking = false;
  let jaw = 0, jawTarget = 0, jawNextAt = 0;
  let blink = 0, nextBlinkAt = 0, blinkPhase = -1;
  let look = { x: 0, y: 0 }, lookTarget = { x: 0, y: 0 }, lookUntil = 0, nextGlanceAt = 0;
  let oneShot = null;     // {name, until, back}
  let facingNow = 0, facingTarget = 0;
  let beatPulse = 0, beatBpm = 0, beatPhase = 0;
  let peekLean = 0, peekShift = 0;   // ketukan musik dari analisis suara sistem  // putar badan (derajat), mis. saat jalan ke samping
  let seq = null;         // langkah urutan (tidur / nonton)
  let shot = { cy: 0.88, dist: 3.6 }, shotNow = { cy: 0.88, dist: 3.6 };

  const WATCH_YAW = 134;   // nonton: serong ke samping (sebagian wajah terlihat), seperti foto referensi
  const RIG = {
    stand: { px: 0, py: 0, pz: 0, rx: 0, ry: 0, rz: 0 },
    sit: { px: 0, py: -0.36, pz: 0.02, rx: 0, ry: 0, rz: 0 },
    lie: { px: 0.86, py: 0.29, pz: 0.05, rx: 0, ry: 0, rz: 90 },
    squat: { px: 0, py: -0.3, pz: 0, rx: 0, ry: 0, rz: 0 },
    crouchBack: { px: 0, py: -0.42, pz: 0, rx: 0, ry: 180, rz: 0 },
    perch: { px: 0, py: -0.36, pz: 0.02, rx: 0, ry: 0, rz: 0 },
    sitBack: { px: 0, py: -0.33, pz: 0, rx: 0, ry: WATCH_YAW, rz: 0 }
  };
  const SHOTS = { stand: { cy: 0.88, dist: 3.6 }, sit: { cy: 0.72, dist: 3.3 }, lie: { cy: 0.36, dist: 4.5 }, crouch: { cy: 0.62, dist: 3.4 }, watch: { cy: 0.78, dist: 3.6 } };

  function goPose(name, rate) {
    target = poseOf(name);
    blendRate = rate || 6;
  }
  function goRig(name) { rigTarget = RIG[name] || RIG.stand; }

  function startAction(name, opts) {
    name = ALIASES[name] || name;
    const def = ACTIONS[name] || ACTIONS.idle;
    action = ACTIONS[name] ? name : 'idle';
    actionDef = def;
    actionStart = clock;
    seq = null;
    faceName = def.face || 'neutral';
    lidsHalf = def.lids || 0;
    if (def.blinkNow) nextBlinkAt = clock;
    if (def.seq === 'sleep') return startSleep();
    if (def.seq === 'watch') return startWatch();
    goPose(def.pose || 'stand', opts && opts.rate);
    goRig(def.rig || 'stand');
    setProps(def.props);
    shot = SHOTS[def.rig === 'sit' ? 'sit' : 'stand'];
  }

  // Tidur: ambil bantal -> peluk bantal -> rebahan di bantal.
  function startSleep() {
    faceName = 'neutral';
    seq = { kind: 'sleep', step: 0 };
    goPose('pickup', 5); goRig('squat'); shot = SHOTS.sit;
    setProps(['pillow']);
    props.pillow.userData.place = 'floorFront';
  }
  // Nonton: balik badan, jongkok menghadap layar, sesekali menoleh untuk berkomentar.
  function startWatch() {
    faceName = 'happy';
    seq = { kind: 'watch', step: 0 };
    goPose('watchSit', 3.5); goRig('sitBack'); setProps(['station']);
    shot = SHOTS.watch;
  }
  function updateSeq() {
    if (!seq) return;
    const t = clock - actionStart;
    if (seq.kind === 'sleep') {
      if (seq.step === 0 && t > 1.1) { seq.step = 1; goPose('holdPillow', 4); goRig('stand'); props.pillow.userData.place = 'hands'; }
      else if (seq.step === 1 && t > 2.3) {
        seq.step = 2; goPose('lie', 2.6); goRig('lie'); shot = SHOTS.lie;
        props.pillow.userData.place = 'bed'; setProps(['pillow', 'futon']);
      } else if (seq.step === 2 && t > 3.6) { seq.step = 3; }
    } else if (seq.kind === 'watch') {
      if (seq.step === 0 && t > 1.2) { seq.step = 2; nextGlanceAt = clock + 5; }
    }
  }

  // ---- Gerak tambahan per frame (sumbu dunia, dalam derajat) ----
  function addRot(list, k, axis, deg) { list.push([k, axis, deg]); }
  // ---- Joget: beberapa gaya, ganti tiap 8 ketukan dengan transisi halus ----
  // Konvensi tambahan rotasi: armL z + = naik, armR z - = naik; arm x - = ke depan; elbow x - = menekuk;
  // knee x + = menekuk; leg x - = paha ke depan; spine/chest x + = condong ke depan.
  const DANCE_STYLES = ['sway', 'clap', 'disco', 'sidestep', 'concert', 'hiphop', 'spin', 'kawaii'];
  let danceStyle = 0, dancePrev = 0, danceBlend = 1, danceBeatLast = -1, danceBeats = 0, danceDefT = 0;
  function pickDance(i) {
    dancePrev = danceStyle;
    if (i === undefined) { do { i = Math.floor(Math.random() * DANCE_STYLES.length); } while (i === danceStyle); }
    danceStyle = ((i % DANCE_STYLES.length) + DANCE_STYLES.length) % DANCE_STYLES.length;
    danceBlend = 0; danceBeats = 0;
  }
  function danceMoves(style, P, w, beatInBar, extra, r) {
    const s = Math.sin, c = Math.cos;
    const B = P * 2;                                   // satu siklus = satu ketukan
    const bob = (1 - c(B)) / 2 * 0.8 + beatPulse * 0.5; // turun-naik di tiap ketukan
    const add = (k, ax, d) => addRot(extra, k, ax, d * w);
    const knees = d => { add('kneeL', 'x', d); add('kneeR', 'x', d); add('legL', 'x', -d * 0.55); add('legR', 'x', -d * 0.55); };
    switch (DANCE_STYLES[style]) {
      case 'sway':
        r.rz += s(P) * 6 * w; r.ry += s(P * 0.5) * 18 * w; r.py += Math.abs(s(P)) * 0.03 * w;
        add('armL', 'z', 14 + s(P) * 14); add('armR', 'z', -14 + s(P) * 14);
        add('elbowL', 'x', -30); add('elbowR', 'x', -30); add('head', 'z', s(P) * 8); break;
      case 'clap': {
        const open = (1 + c(B)) / 2;                    // tangan bertemu tepat di ketukan
        knees(18 * bob); r.py -= 0.022 * bob * w;
        add('armL', 'x', -42); add('armR', 'x', -42); add('elbowL', 'x', -32); add('elbowR', 'x', -32);
        add('armL', 'z', 12 + open * 20); add('armR', 'z', -12 - open * 20);
        add('head', 'x', 6 * bob); add('head', 'z', s(P) * 6); break;
      }
      case 'disco': {
        const u = (1 + s(P)) / 2;                       // tunjuk ke atas <-> silang ke bawah
        add('armR', 'z', -(25 + 125 * u)); add('armR', 'x', -25 * (1 - u)); add('elbowR', 'x', -8);
        add('armL', 'z', 18); add('elbowL', 'x', -75); add('armL', 'x', -10);   // tangan kiri di pinggang
        r.ry += s(P) * 16 * w; r.rz += s(P) * 4 * w; r.py += bob * 0.02 * w;
        add('head', 'z', -9 * u); add('head', 'y', -12 * u); knees(8 * bob); break;
      }
      case 'sidestep': {
        r.px += s(P) * 0.07 * w; r.rz -= s(P) * 4 * w; r.py -= bob * 0.015 * w;
        add('legL', 'z', 9 * Math.max(0, s(P))); add('legR', 'z', -9 * Math.max(0, -s(P)));
        knees(10 * bob);
        add('armL', 'x', -22 * s(P)); add('armR', 'x', 22 * s(P)); add('elbowL', 'x', -40); add('elbowR', 'x', -40);
        add('head', 'z', s(P) * 7); break;
      }
      case 'concert':                                    // dua tangan di atas, goyang kiri-kanan
        add('armL', 'z', 128 + s(P) * 16); add('armR', 'z', -128 + s(P) * 16);
        add('elbowL', 'z', -15); add('elbowR', 'z', 15);
        r.rz += s(P) * 8 * w; r.py += bob * 0.025 * w; add('head', 'z', s(P) * 9); add('head', 'x', -6); break;
      case 'hiphop':
        add('chest', 'x', 10 * bob); add('head', 'x', 14 * bob); knees(24 * bob); r.py -= 0.03 * bob * w;
        add('elbowL', 'x', -95); add('elbowR', 'x', -95);
        add('armL', 'x', -25 * s(P)); add('armR', 'x', 25 * s(P)); add('armL', 'z', 12); add('armR', 'z', -12);
        r.ry += s(P) * 12 * w; break;
      case 'spin': {
        // 2 ketukan pertama tiap 8 ketukan: berputar satu putaran penuh; sisanya lompat kecil tangan terbuka.
        const k = Math.min(1, Math.max(0, beatInBar / 2));
        const e = k < 1 ? k * k * (3 - 2 * k) : 1;
        r.ry += (beatInBar < 2 ? e * 360 : 0) * w;
        add('armL', 'z', 45 + (beatInBar < 2 ? 25 : 0)); add('armR', 'z', -45 - (beatInBar < 2 ? 25 : 0));
        r.py += (beatInBar < 2 ? 0.03 : Math.max(0, s(B / 2)) * 0.06) * w; add('head', 'z', s(P) * 6); break;
      }
      case 'kawaii':                                     // tangan di pipi, kepala miring kiri-kanan
        add('armL', 'x', -62); add('armR', 'x', -62); add('armL', 'z', 22); add('armR', 'z', -22);
        add('elbowL', 'x', -125); add('elbowR', 'x', -125);
        add('head', 'z', s(P) * 13); r.rz += s(P) * 5 * w; r.py += bob * 0.025 * w; r.ry += s(P * 0.5) * 10 * w; break;
    }
  }
  function danceDyn(t, dt, extra, r) {
    let P;
    if (beatBpm) P = beatPhase; else { danceDefT += dt; P = danceDefT * 2 * Math.PI * 1.1; }
    const beatNo = Math.floor(P / Math.PI);
    if (beatNo !== danceBeatLast) {
      if (danceBeatLast >= 0) danceBeats++;
      danceBeatLast = beatNo;
      if (danceBeats >= 16 && danceBlend >= 1) pickDance();   // ganti gaya tiap 16 ketukan
    }
    const beatInBar = (danceBeats % 8) + (P / Math.PI - beatNo);
    danceBlend = Math.min(1, danceBlend + dt / 0.45);
    const w = danceBlend * danceBlend * (3 - 2 * danceBlend);
    if (w < 1) danceMoves(dancePrev, P, 1 - w, beatInBar, extra, r);
    danceMoves(danceStyle, P, w, beatInBar, extra, r);
  }
  window.danceStyle = function (i) { pickDance(typeof i === 'string' ? DANCE_STYLES.indexOf(i) : i); return DANCE_STYLES[danceStyle]; };
  window.DANCE_STYLES = DANCE_STYLES;

  function dynamics(t, dt, extra, rigAdd) {
    const at = clock - actionStart;
    const breath = Math.sin(t * 2 * Math.PI / (action === 'sleep' ? 4.6 : 3.4));
    addRot(extra, 'chest', 'x', breath * (action === 'sleep' ? 1.8 : 1.1));
    addRot(extra, 'armL', 'z', -breath * 0.8);
    addRot(extra, 'armR', 'z', breath * 0.8);
    const kind = (oneShot && oneShot.dyn) || actionDef.dyn;
    const s = Math.sin, c = Math.cos;
    switch (kind) {
      case 'walk': {
        const p = t * 2 * Math.PI * 1.6;
        addRot(extra, 'legL', 'x', s(p) * 22); addRot(extra, 'legR', 'x', -s(p) * 22);
        addRot(extra, 'kneeL', 'x', Math.max(0, -c(p)) * 30); addRot(extra, 'kneeR', 'x', Math.max(0, c(p)) * 30);
        addRot(extra, 'armL', 'x', -s(p) * 16); addRot(extra, 'armR', 'x', s(p) * 16);
        rigAdd.py += Math.abs(s(p)) * 0.025; break;
      }
      case 'eat': {
        const p = (at % 2.6) / 2.6; // sendok: turun ke mangkuk, naik ke mulut
        const up = p < 0.45 ? p / 0.45 : p < 0.6 ? 1 : 1 - (p - 0.6) / 0.4;
        addRot(extra, 'elbowR', 'x', -up * 28);
        addRot(extra, 'armR', 'x', up * 10);
        addRot(extra, 'head', 'x', (1 - up) * 10);
        if (p > 0.45 && p < 0.62) jawTarget = 0.7;
        break;
      }
      case 'drink': { const up = 0.5 + 0.5 * s(at * 1.6); addRot(extra, 'elbowR', 'x', -up * 10); addRot(extra, 'head', 'x', -up * 8); break; }
      case 'read': addRot(extra, 'head', 'y', s(at * 0.7) * 8); break;
      case 'cheer': rigAdd.py += Math.abs(s(t * 7)) * 0.06; addRot(extra, 'elbowL', 'z', s(t * 7) * 10); addRot(extra, 'elbowR', 'z', -s(t * 7) * 10); break;
      case 'dance': danceDyn(t, dt, extra, rigAdd); break;
      case 'sing': rigAdd.rz += s(t * 2.2) * 3; addRot(extra, 'head', 'z', s(t * 2.2) * 7); jawTarget = 0.35 + 0.3 * Math.abs(s(t * 5)); break;
      case 'wave': addRot(extra, 'elbowR', 'z', s(t * 9) * 22); addRot(extra, 'head', 'z', 6); break;
      case 'clean': rigAdd.ry += s(t * 3) * 14; addRot(extra, 'armL', 'y', s(t * 6) * 14); addRot(extra, 'armR', 'y', s(t * 6) * 14); break;
      case 'punch': {
        const pl = Math.max(0, s(t * 6)), pr = Math.max(0, -s(t * 6));
        addRot(extra, 'elbowL', 'x', pl * 90); addRot(extra, 'armL', 'x', -pl * 25);
        addRot(extra, 'elbowR', 'x', pr * 90); addRot(extra, 'armR', 'x', -pr * 25);
        rigAdd.ry += (pl - pr) * 10; break;
      }
      case 'think': addRot(extra, 'head', 'z', 4 + s(t * 0.8) * 4); addRot(extra, 'head', 'y', s(t * 0.5) * 8); break;
      case 'jump': { const p = (at % 1.1) / 1.1; rigAdd.py += Math.max(0, s(p * Math.PI)) * 0.22; break; }
      case 'bounce': rigAdd.py += Math.abs(s(t * 5)) * 0.03; addRot(extra, 'head', 'z', s(t * 2.5) * 6); break;
      case 'hop': if (at < 0.4) rigAdd.py += s(at / 0.4 * Math.PI) * 0.08; break;
      case 'perch': {
        const k = s(t * 2.4);
        addRot(extra, 'kneeL', 'x', k * 16); addRot(extra, 'kneeR', 'x', -k * 16);
        addRot(extra, 'head', 'z', s(t * 0.9) * 4); break;
      }
      case 'peek': {   // mengintip dari balik tepi: badan miring ke arah layar, kepala goyang pelan
        rigAdd.rz += peekLean + s(t * 2.2) * 2; rigAdd.px += peekShift;
        addRot(extra, 'head', 'z', peekLean * 0.7 + s(t * 2.2) * 4);
        addRot(extra, 'armL', 'z', 20); addRot(extra, 'armR', 'z', -20); addRot(extra, 'elbowL', 'x', -60); addRot(extra, 'elbowR', 'x', -60);
        break;
      }
      case 'sway': rigAdd.rz += s(t * 1.3) * 3; addRot(extra, 'head', 'z', s(t * 1.3) * 6); break;
      case 'stretch': addRot(extra, 'chest', 'x', -6 - s(at * 2) * 4); if (at < 1.6) jawTarget = 0.8; break;
      case 'sleepy': addRot(extra, 'head', 'x', 12 + s(t * 0.9) * 8); addRot(extra, 'head', 'z', s(t * 0.45) * 6); if ((t % 7) < 1.2) jawTarget = 0.9; break;
      case 'lookaround': addRot(extra, 'head', 'y', s(t * 1.1) * 32); break;
      case 'talkGesture': addRot(extra, 'elbowR', 'x', -14 - s(t * 2.1) * 10); addRot(extra, 'armR', 'x', -8); addRot(extra, 'head', 'z', s(t * 1.7) * 5); break;
      default: rigAdd.rz += s(t * 0.9) * 1.2; // diam: badan sedikit bergoyang
    }
    // Nonton: sesekali menoleh ke User (juga saat Hikari bicara).
    if (seq && seq.kind === 'watch' && seq.step >= 2) {
      if (talking || clock < seq.glanceUntil) {
        addRot(extra, 'spine', 'y', -18); addRot(extra, 'head', 'y', -60);  // menoleh ke arah kamera (pengguna)
      } else if (clock > nextGlanceAt) {
        seq.glanceUntil = clock + 2.2; nextGlanceAt = clock + 9 + Math.random() * 8;
      } else {
        addRot(extra, 'head', 'x', 8 + s(t * 0.6) * 3); rigAdd.ry += s(t * 0.8) * 2;
      }
    }
    if (seq && seq.kind === 'sleep' && seq.step >= 2) { faceName = 'neutral'; }
    // Kepala menoleh ke arah sentuhan / melirik.
    if (clock > lookUntil && clock > nextGlanceAt && !seq) {
      lookTarget = { x: (Math.random() - 0.5) * 0.6, y: (Math.random() - 0.5) * 0.3 };
      lookUntil = clock + 1.4; nextGlanceAt = clock + 5 + Math.random() * 5;
    } else if (clock > lookUntil) { lookTarget = { x: 0, y: 0 }; }
    const k = 1 - Math.exp(-dt * 5);
    look.x += (lookTarget.x - look.x) * k; look.y += (lookTarget.y - look.y) * k;
    if (!(seq && seq.kind !== 'idle')) {
      addRot(extra, 'head', 'y', look.x * 30); addRot(extra, 'head', 'x', -look.y * 20);
    }
    // Bicara: kepala sedikit mengangguk.
    if (talking) addRot(extra, 'head', 'x', s(t * 4.3) * 2.5);
  }

  // ---- Wajah: kedip, ekspresi, mulut ----
  function updateFace(dt) {
    const sleeping = seq && seq.kind === 'sleep' && seq.step >= 2;
    // Kedip acak 2.5–5.5 dtk, kadang dobel.
    if (blinkPhase < 0 && clock >= nextBlinkAt) { blinkPhase = 0; }
    if (blinkPhase >= 0) {
      blinkPhase += dt;
      const d = 0.16;
      blink = blinkPhase < d / 2 ? blinkPhase / (d / 2) : Math.max(0, 1 - (blinkPhase - d / 2) / (d / 2));
      if (blinkPhase >= d) {
        blinkPhase = -1; blink = 0;
        nextBlinkAt = clock + (Math.random() < 0.18 ? 0.25 : 2.5 + Math.random() * 3);
      }
    }
    // Mulut: saat bicara rahang membuka-menutup acak seperti suku kata.
    if (talking) {
      if (clock >= jawNextAt) {
        jawTarget = Math.random() < 0.18 ? 0.05 : 0.3 + Math.random() * 0.7;
        jawNextAt = clock + 0.07 + Math.random() * 0.1;
      }
    } else if (clock >= jawNextAt) { jawTarget = 0; }
    jaw += (jawTarget - jaw) * (1 - Math.exp(-dt * 22));
    if (!talking && action !== 'sing') jawTarget *= 0.9;

    const f = FACES[faceName] || FACES.neutral;
    faceW += (1 - faceW) * (1 - Math.exp(-dt * 6));
    const eyes = sleeping ? 1.15 : Math.max(blink * 1.1, lidsHalf, f.eyes * faceW);
    for (const l of lidBones) l.bone.position.y = l.y0 + l.dy * eyes;
    const open = Math.max(jaw, f.mouth * faceW);
    for (const m of mouthBones) m.bone.position.y = m.y0 - m.drop * open;
  }

  // ---- Properti: muncul/hilang halus + ikut tangan ----
  const wv = new T.Vector3(), wv2 = new T.Vector3(), wq = new T.Quaternion();
  function updateProps(dt) {
    for (const k in props) {
      const p = props[k];
      const want = p.userData.want ? 1 : 0;
      p.userData.show += (want - p.userData.show) * (1 - Math.exp(-dt * 8));
      const sc = p.userData.show;
      p.visible = sc > 0.02;
      if (!p.visible) continue;
      p.scale.setScalar(Math.max(0.001, sc));
      const fl = p.userData.follow;
      if (fl) {
        if (fl.mid) {
          bones[fl.mid[0]].getWorldPosition(wv); bones[fl.mid[1]].getWorldPosition(wv2);
          wv.add(wv2).multiplyScalar(0.5);
          p.position.set(wv.x + fl.offset[0], wv.y + fl.offset[1], wv.z + fl.offset[2]);
          rig.getWorldQuaternion(wq); p.quaternion.copy(wq);
          p.rotateX(fl.tilt || 0);
        } else {
          bones[fl.bone].getWorldPosition(wv);
          rig.getWorldQuaternion(wq);
          tmpV.set(fl.offset[0], fl.offset[1], fl.offset[2]).applyQuaternion(wq);
          p.position.copy(wv).add(tmpV);
          p.quaternion.copy(wq);
        }
      }
    }
    // Bantal: di lantai -> di tangan -> di kasur.
    const pl = props.pillow;
    if (pl.visible) {
      const place = pl.userData.place;
      let tx, ty, tz, rx = 0;
      if (place === 'hands') {
        bones.wristL.getWorldPosition(wv); bones.wristR.getWorldPosition(wv2);
        wv.add(wv2).multiplyScalar(0.5); tx = wv.x; ty = wv.y + 0.05; tz = wv.z + 0.02; rx = Math.PI / 2;
      } else if (place === 'bed') { tx = -0.7; ty = 0.13; tz = 0.08; }
      else { tx = 0.05; ty = 0.05; tz = 0.4; }
      const k = 1 - Math.exp(-dt * 7);
      pl.position.x += (tx - pl.position.x) * k; pl.position.y += (ty - pl.position.y) * k; pl.position.z += (tz - pl.position.z) * k;
      pl.rotation.x += (rx - pl.rotation.x) * k;
    }
  }

  // ---- Zzz & aksesori (DOM di atas kanvas) ----
  const zzz = document.getElementById('zzz');
  const acc = document.getElementById('acc');
  let accessory = '';
  function project(v) {
    const p = v.clone().project(camera);
    return { x: (p.x * 0.5 + 0.5) * host.clientWidth, y: (-p.y * 0.5 + 0.5) * host.clientHeight };
  }
  function updateOverlays() {
    bones.head.getWorldPosition(wv);
    const sleeping = seq && seq.kind === 'sleep' && seq.step >= 3;
    if (zzz) {
      zzz.style.display = sleeping ? 'block' : 'none';
      if (sleeping) { const p = project(wv); zzz.style.left = (p.x + 6) + 'px'; zzz.style.top = (p.y - 34) + 'px'; }
    }
    if (acc) {
      const low = (seq && (seq.kind === 'sleep')) || actionDef.rig === 'sit';
      acc.textContent = accessory;
      acc.style.display = accessory && !low ? 'block' : 'none';
      if (accessory && !low) { const p = project(wv.clone().add(new T.Vector3(0, 0.22, 0))); acc.style.left = (p.x - 11) + 'px'; acc.style.top = (p.y - 22) + 'px'; }
    }
  }

  // ---- Lingkaran animasi ----
  let roomNow = 1, roomTarget = 1;
  let clock = 0, lastTs = 0, running = true, frameCount = 0;
  function step(dt) {
    clock += dt;
    if (oneShot && clock > oneShot.until) {
      const back = oneShot.back; oneShot = null;
      if (back) startAction(back.name, { rate: 4 });
    }
    updateSeq();
    if (target) {
      const k = 1 - Math.exp(-dt * blendRate);
      for (const key of POSE_BONES) {
        if (!base[key]) base[key] = bind.get(key).clone();
        base[key].slerp(target[key], k);
      }
    }
    for (const key of POSE_BONES) bones[key].quaternion.copy(base[key] || bind.get(key));
    // Rig (seluruh badan)
    const kr = 1 - Math.exp(-dt * 4);
    for (const key in rigNow) rigNow[key] += ((rigTarget[key] || 0) - rigNow[key]) * kr;
    const rigAdd = { px: 0, py: 0, pz: 0, rx: 0, ry: 0, rz: 0 };
    const extra = [];
    dynamics(clock, dt, extra, rigAdd);
    facingNow += (facingTarget - facingNow) * (1 - Math.exp(-dt * 6));
    beatPulse *= Math.exp(-dt * 7);
    if (beatBpm) beatPhase += dt * 2 * Math.PI * (beatBpm / 60) / 2;   // satu ayunan badan = dua ketukan
    rigAdd.ry += facingNow;
    rig.position.set(rigNow.px + rigAdd.px, rigNow.py + rigAdd.py, rigNow.pz + rigAdd.pz);
    rig.rotation.set((rigNow.rx + rigAdd.rx) * DEG, (rigNow.ry + rigAdd.ry) * DEG, (rigNow.rz + rigAdd.rz) * DEG, 'YXZ');
    rig.updateMatrixWorld(true);
    // Gerak tambahan dihitung di ruang model (rig tanpa rotasi), lalu rig diputar.
    if (extra.length) {
      const q = rig.quaternion.clone(), p = rig.position.clone();
      rig.quaternion.identity(); rig.position.set(0, 0, 0); rig.updateMatrixWorld(true);
      for (const [key, axis, deg] of extra) rotWorld(bones[key], axis, deg * DEG);
      rig.quaternion.copy(q); rig.position.copy(p);
    }
    updateFace(dt);
    rig.updateMatrixWorld(true);
    updateProps(dt);
    // Kamera tetap; hanya menyesuaikan pelan untuk pose rendah (duduk/tidur).
    const kc = 1 - Math.exp(-dt * 2.5);
    shotNow.cy += (shot.cy - shotNow.cy) * kc; shotNow.dist += (shot.dist - shotNow.dist) * kc;
    const fitW = Math.max(1, 0.82 / camera.aspect);
    const dist = shotNow.dist * (camera.aspect < 0.7 ? fitW * 0.85 : 1);
    // Ruang kosong di atas kepala (payung, topi): mundur sedikit, kaki tetap di tempat.
    roomNow += (roomTarget - roomNow) * kc;
    const camY = shotNow.cy / roomNow;
    camera.position.set(0, camY + 0.08, dist / roomNow);
    camera.lookAt(0, camY, 0);
    updateOverlays();
  }
  function loop(ts) {
    requestAnimationFrame(loop);
    if (!ready || !running || window.HIKARI_LAB) { lastTs = ts; return; }
    const dt = Math.min(0.05, Math.max(0.001, (ts - lastTs) / 1000 || 0.016));
    // ~30 fps cukup untuk karakter kecil dan hemat baterai.
    if (ts - lastTs < 30) return;
    lastTs = ts;
    step(dt);
    renderer.render(scene, camera);
    frameCount++;
  }
  document.addEventListener('visibilitychange', () => { running = !document.hidden; });

  // ---- Lemari: baju (filter warna tekstur "Outfit") & aksesori ----
  let wantedOutfit = 'none';
  const originalMaps = new Map();
  function applyOutfit() {
    if (!model) return;
    model.traverse(o => {
      if (!o.isMesh) return;
      const mats = Array.isArray(o.material) ? o.material : [o.material];
      for (const m of mats) {
        if (!/^outfit/i.test(m.name || '') || !m.map) continue;
        if (!originalMaps.has(m)) originalMaps.set(m, m.map);
        const orig = originalMaps.get(m);
        if (!wantedOutfit || wantedOutfit === 'none') { m.map = orig; m.needsUpdate = true; continue; }
        try {
          const img = orig.image;
          const cv = document.createElement('canvas');
          cv.width = Math.min(1024, img.width); cv.height = Math.min(1024, img.height);
          const ctx = cv.getContext('2d');
          ctx.filter = wantedOutfit;
          ctx.drawImage(img, 0, 0, cv.width, cv.height);
          const tex = new T.CanvasTexture(cv);
          tex.flipY = orig.flipY; tex.colorSpace = orig.colorSpace;
          tex.wrapS = orig.wrapS; tex.wrapT = orig.wrapT;
          m.map = tex; m.needsUpdate = true;
        } catch (e) { console.warn('outfit gagal', e); }
      }
    });
  }

  // ---- API ----
  window.setAction = function (name) {
    const n = String(name || 'idle').toLowerCase();
    if (!ready) { pendingAction = n; return; }
    oneShot = null;
    startAction(n);
  };
  let pendingAction = 'idle';
  window.setMood = function (mood) {
    const map = { HUNGRY: 'hungry', BORED: 'idle', SLEEPY: 'sleepy', PLAYFUL: 'happy', HAPPY: 'happy', THINKING: 'think', TALKING: 'talk' };
    window.setAction(map[mood] || 'idle');
  };
  window.setTalking = function (on) {
    talking = on === true || on === 1 || on === '1' || on === 'true';
    if (!talking) jawTarget = 0;
  };
  window.onTouch = function (type, x, y) {
    if (!ready) return;
    const tt = String(type || 'tap');
    lookTarget = { x: (Number(x) - 0.5) * 1.6, y: (0.5 - Number(y)) * 1.2 };
    lookUntil = clock + 2.2;
    if (seq) return; // sedang tidur / nonton: cukup menoleh
    const map = { tap: 'happy', double: 'cheer', long: 'hug', swipe: 'surprised', tickle: 'cheer', pet: 'happy', grab: 'surprised', dizzy: 'sad' };
    const name = map[tt] || 'happy';
    const back = { name: action };
    const def = ACTIONS[name];
    const dur = { long: 2.6, pet: 2.4, tickle: 2.2, dizzy: 3.2, grab: 0.8 }[tt] || 1.6;
    oneShot = { dyn: def.dyn, until: clock + dur, back };
    faceName = tt === 'pet' ? 'shy' : (tt === 'grab' ? 'surprised' : (def.face || 'happy'));
    goPose(def.pose, 8);
  };
  // Menoleh ke titik tertentu (x,y: -1..1 relatif kepala) selama `hold` detik. Dipakai mengikuti kursor.
  window.lookAt = function (x, y, hold) {
    if (!ready) return;
    lookTarget = { x: Math.max(-1.3, Math.min(1.3, Number(x) || 0)), y: Math.max(-1, Math.min(1, Number(y) || 0)) };
    lookUntil = clock + (Number(hold) || 0.4);
    nextGlanceAt = clock + 3;
  };
  // Titik tulang di layar (piksel CSS relatif kanvas) untuk efek 2D: 'head' (atas kepala), 'face', 'chest', 'feet'.
  const _v = new T.Vector3();
  window.getAnchor = function (name) {
    if (!ready) return null;
    const el = renderer.domElement;
    const w = el.clientWidth, h = el.clientHeight;
    const pick = { head: 'head', face: 'head', chest: 'chest', feet: 'ankleL', hips: 'center' }[name] || 'head';
    const b = bones[pick];
    if (!b) return null;
    b.getWorldPosition(_v);
    if (name === 'head') _v.y += 0.16;
    if (name === 'feet') { const r = new T.Vector3(); bones.ankleR.getWorldPosition(r); _v.add(r).multiplyScalar(0.5); _v.y -= 0.05; }
    _v.project(camera);
    return { x: (_v.x + 1) / 2 * w, y: (1 - _v.y) / 2 * h, scale: h / 320 };
  };
  window.setPeek = function (leanDeg, shift) { peekLean = Number(leanDeg) || 0; peekShift = Number(shift) || 0; };
  window.beat = function (strength, bpm) {
    beatPulse = Math.max(beatPulse, Math.min(1, Number(strength) || 0));
    if (bpm !== undefined) beatBpm = Math.max(0, Math.min(200, Number(bpm) || 0));
  };
  window.setHeadroom = function (scale) { roomTarget = Math.max(0.6, Math.min(1, Number(scale) || 1)); };
  window.setFacing = function (deg) { facingTarget = Math.max(-120, Math.min(120, Number(deg) || 0)); };
  window.isBusyPose = function () { return !!seq || !!oneShot; };
  window.setOutfit = function (filter) { wantedOutfit = filter || 'none'; applyOutfit(); };
  window.setAccessory = function (symbol) { accessory = symbol || ''; };
  window.getDiagnostics = function () {
    return [BUILD_TAG, action, seq ? seq.kind + seq.step : '-', ready ? 'loaded' : 'loading',
      talking ? 'talk' : '-', frameCount, lastRenderer].join('|');
  };
  // Untuk uji di PC: majukan waktu tanpa requestAnimationFrame.
  window.__hikari = { step: (sec, fps = 30) => { for (let i = 0; i < sec * fps; i++) step(1 / fps); renderer.render(scene, camera); },
    get ready() { return ready; }, scene, camera, renderer, rig, props, poses: POSES, poseCache, resize };

  // ---- Muat model ----
  showStatus('Loading 3D...');
  const timeout = setTimeout(() => { if (!ready) reportError('timeout memuat model'); }, 45000);
  new window.GLTFLoader().load(window.HIKARI_MODEL_URL || 'hikari.glb', gltf => {
    try {
      model = gltf.scene;
      gltfAnimations = gltf.animations || [];
      const byId = {};
      model.traverse(o => {
        if (o.isMesh) { o.frustumCulled = false; }
        if (o.isBone) { const mm = (o.name || '').match(/_(\d+)$/); if (mm && !byId[mm[1]]) byId[mm[1]] = o; }
        if (o.isBone || o.type === 'Object3D') {
          const m = (o.name || '').match(/_(\d+)$/);
          if (m) {
            for (const key in B) if (B[key] === m[1] && !bones[key]) bones[key] = o;
          }
        }
      });
      const missing = Object.keys(B).filter(k => !bones[k]);
      if (missing.length) console.warn('tulang tidak ketemu', missing);
      for (const key in B) if (!bones[key]) bones[key] = new T.Object3D(); // cadangan agar tidak error
      for (const key in bones) bind.set(key, bones[key].quaternion.clone());
      rig.add(model);
      setupFace(byId);
      buildProps();
      for (const name in POSES) poseOf(name);
      for (const key of POSE_BONES) base[key] = poseCache.stand[key].clone();
      ready = true;
      clearTimeout(timeout);
      hideStatus();
      startAction(pendingAction || 'idle');
      applyOutfit();
      requestAnimationFrame(loop);
    } catch (e) {
      reportError('setup gagal: ' + (e && e.message));
    }
  }, undefined, err => reportError('model gagal dimuat: ' + (err && (err.message || err.type) || 'error')));
})();
