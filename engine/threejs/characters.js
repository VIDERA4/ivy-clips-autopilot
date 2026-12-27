export function createStickman(THREE, parent, id, x = 0, scale = 1) {
  const canvas = document.createElement("canvas");
  canvas.width = 384; canvas.height = 576;
  const ctx = canvas.getContext("2d");
  const seed = [...String(id || "ivy")].reduce((n, ch) => (n * 31 + ch.charCodeAt(0)) >>> 0, 7);
  const accents = ["#e4a43b", "#4d9bb5", "#c66a55", "#8b78c7", "#6f9b69"];
  const accent = accents[seed % accents.length];
  const texture = new THREE.CanvasTexture(canvas);
  texture.colorSpace = THREE.SRGBColorSpace;
  texture.minFilter = THREE.LinearFilter;
  texture.magFilter = THREE.LinearFilter;
  const material = new THREE.SpriteMaterial({ map: texture, transparent: true, depthWrite: false, alphaTest: .015 });
  const root = new THREE.Group();
  root.position.set(x, 0, 2.4);
  parent.add(root);
  const sprite = new THREE.Sprite(material);
  sprite.scale.set(2.55 * scale, 3.82 * scale, 1);
  sprite.position.y = 1.88;
  sprite.renderOrder = 10;
  root.add(sprite);
  const shadow = new THREE.Mesh(
    new THREE.CircleGeometry(.58 * scale, 28),
    new THREE.MeshBasicMaterial({ color: 0x11151a, transparent: true, opacity: .24, depthWrite: false })
  );
  shadow.rotation.x = -Math.PI / 2;
  shadow.position.set(0, .018, 0);
  shadow.scale.set(1.25, .58, 1);
  root.add(shadow);

  function line(x1, y1, x2, y2, width = 12) {
    ctx.lineWidth = width; ctx.beginPath(); ctx.moveTo(x1, y1); ctx.lineTo(x2, y2); ctx.stroke();
  }
  function joint(xp, yp, radius = 8) { ctx.beginPath(); ctx.arc(xp, yp, radius, 0, Math.PI * 2); ctx.fill(); }
  function draw(frame, action, expression, progress) {
    const t = frame / 30 + (seed % 19) * .13;
    const walkMode = action === "walk" || action === "run";
    const speed = action === "run" ? 1.85 : 1;
    const stride = walkMode ? Math.sin(t * 6.2 * speed) : 0;
    const bob = walkMode ? Math.abs(stride) * 9 : Math.sin(t * 2.1) * 3;
    const lean = action === "run" ? -9 : action === "walk" ? -3 : 0;
    const shoulderY = 238 + bob;
    const hipY = 392 + bob;
    let leftArm = .25, rightArm = -.25;
    if (action === "point") rightArm = -1.38;
    if (action === "wave") rightArm = -2.15 + Math.sin(frame * .24) * .22;
    if (action === "think") rightArm = -1.55;
    if (action === "celebrate") { leftArm = 2.2; rightArm = -2.2; }
    if (action === "react") { leftArm = 1.85; rightArm = -1.85; }
    if (action === "talk" || action === "explain") rightArm = -.85 + Math.sin(frame * .12) * .22;
    if (walkMode) { leftArm = .25 + stride * .75; rightArm = -.25 - stride * .75; }
    const leftLeg = walkMode ? -stride * .62 : Math.sin(t * 1.8) * .025;
    const rightLeg = walkMode ? stride * .62 : -Math.sin(t * 1.8) * .025;

    ctx.clearRect(0, 0, canvas.width, canvas.height);
    ctx.lineCap = "round"; ctx.lineJoin = "round";
    ctx.strokeStyle = "#17191e"; ctx.fillStyle = "#17191e";
    ctx.save(); ctx.translate(192, 0); ctx.rotate(lean * Math.PI / 180); ctx.translate(-192, 0);

    // Head and neck
    ctx.fillStyle = "#fffdf6"; ctx.strokeStyle = "#17191e"; ctx.lineWidth = 13;
    ctx.beginPath(); ctx.arc(192, 111 + bob * .35, 52, 0, Math.PI * 2); ctx.fill(); ctx.stroke();
    line(192, 162 + bob * .35, 192, 190 + bob, 13);

    // Face: expression changes are visible even at phone size.
    const surprised = expression === "surprised" || action === "react";
    const happy = expression === "happy" || action === "celebrate";
    const worried = expression === "worried" || expression === "thinking" || action === "think";
    ctx.fillStyle = "#17191e"; ctx.strokeStyle = "#17191e";
    joint(174, 107 + bob * .35, surprised ? 5 : 4);
    joint(210, 107 + bob * .35, surprised ? 5 : 4);
    ctx.lineWidth = 6;
    if (worried) {
      line(165, 88 + bob * .35, 181, 93 + bob * .35, 5);
      line(202, 93 + bob * .35, 219, 88 + bob * .35, 5);
    } else if (happy) {
      line(164, 91 + bob * .35, 181, 86 + bob * .35, 5);
      line(202, 86 + bob * .35, 220, 91 + bob * .35, 5);
    }
    ctx.beginPath();
    if (surprised) ctx.ellipse(192, 133 + bob * .35, 8, 12, 0, 0, Math.PI * 2);
    else if (happy) ctx.arc(192, 119 + bob * .35, 15, .15, Math.PI - .15);
    else ctx.moveTo(182, 132 + bob * .35), ctx.lineTo(202, 132 + bob * .35);
    ctx.stroke();

    // Body and signature accent tie/scarf.
    ctx.strokeStyle = "#17191e"; ctx.lineWidth = 16;
    line(192, 190 + bob, 192, hipY, 16);
    ctx.fillStyle = accent;
    ctx.beginPath(); ctx.moveTo(184, 194 + bob); ctx.lineTo(200, 194 + bob); ctx.lineTo(197, 244 + bob); ctx.lineTo(192, 253 + bob); ctx.lineTo(187, 244 + bob); ctx.fill();

    // Arms with shoulder and elbow articulation.
    const arm = (side, angle) => {
      const sx = 192 + side * 4, sy = shoulderY;
      const reach = 75, elbowX = sx + Math.sin(angle) * reach;
      const elbowY = sy + Math.cos(angle) * reach;
      const handX = elbowX + Math.sin(angle) * 64;
      const handY = elbowY + Math.cos(angle) * 64;
      line(sx, sy, elbowX, elbowY, 13);
      line(elbowX, elbowY, handX, handY, 12);
      joint(elbowX, elbowY, 7); joint(handX, handY, 8);
    };
    arm(-1, leftArm); arm(1, rightArm);

    // Legs: clear alternating gait with planted-foot spacing.
    const leg = (side, angle) => {
      const sx = 192 + side * 4, sy = hipY;
      const kneeX = sx + Math.sin(angle) * 83;
      const kneeY = sy + Math.cos(angle) * 83;
      const footX = kneeX + Math.sin(angle * .62) * 78;
      const footY = kneeY + Math.cos(angle * .62) * 78;
      line(sx, sy, kneeX, kneeY, 15);
      line(kneeX, kneeY, footX, footY, 14);
      joint(kneeX, kneeY, 7);
      line(footX - 2, footY, footX + 26, footY + 2, 10);
    };
    leg(-1, leftLeg); leg(1, rightLeg);
    ctx.restore();
    texture.needsUpdate = true;
  }

  return {
    root,
    update(frame, action = "talk", expression = "neutral", progress = 0) {
      draw(frame, action, expression, progress);
      const t = frame / 30 + (seed % 13);
      root.position.y = (action === "walk" || action === "run") ? Math.abs(Math.sin(t * 6)) * .055 : Math.sin(t * 2) * .018;
      root.position.x = x + ((action === "walk" || action === "run") ? Math.sin(progress * Math.PI * 2) * .12 : 0);
    },
    dispose() {
      texture.dispose(); material.dispose(); shadow.geometry.dispose(); shadow.material.dispose();
    }
  };
}
