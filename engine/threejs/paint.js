import * as THREE from "three";

function seeded(seed) {
  let value = (seed >>> 0) || 1;
  return () => ((value = (value * 1664525 + 1013904223) >>> 0) / 4294967296);
}

function painted(kind, seed, repeatX, repeatY) {
  const canvas = document.createElement("canvas");
  canvas.width = 512;
  canvas.height = 512;
  const ctx = canvas.getContext("2d");
  const rand = seeded(seed);
  const pick = values => values[Math.floor(rand() * values.length)];
  const specks = (count, colors, min = 1, max = 5) => {
    for (let i = 0; i < count; i++) {
      ctx.fillStyle = pick(colors);
      ctx.beginPath();
      const r = min + rand() * max;
      ctx.ellipse(rand() * 512, rand() * 512, r, r * (.35 + rand() * .8), rand() * 6.28, 0, 6.28);
      ctx.fill();
    }
  };

  if (kind === "grass") {
    ctx.fillStyle = "#66834d"; ctx.fillRect(0, 0, 512, 512);
    specks(240, ["#78975a", "#536f43", "#8aa36a", "#526d42"], 5, 24);
    for (let i = 0; i < 1700; i++) {
      const x = rand() * 512, y = rand() * 512;
      ctx.strokeStyle = pick(["#344f32", "#a1ad68", "#789354"]);
      ctx.lineWidth = 1.2; ctx.beginPath(); ctx.moveTo(x, y); ctx.lineTo(x + rand() * 5 - 2, y - 3 - rand() * 8); ctx.stroke();
    }
  } else if (kind === "asphalt") {
    ctx.fillStyle = "#353b40"; ctx.fillRect(0, 0, 512, 512);
    specks(3200, ["#42494d", "#282f34", "#62686a", "#30373b"], 1, 3);
    for (let i = 0; i < 22; i++) {
      ctx.strokeStyle = "rgba(18,22,25,.35)"; ctx.lineWidth = 1 + rand() * 2;
      ctx.beginPath(); const x = rand() * 512, y = rand() * 512;
      ctx.moveTo(x, y); ctx.lineTo(x + rand() * 40 - 20, y + rand() * 50); ctx.stroke();
    }
  } else if (kind === "brick") {
    ctx.fillStyle = "#a66e51"; ctx.fillRect(0, 0, 512, 512);
    for (let row = 0; row < 16; row++) for (let col = -1; col < 9; col++) {
      const x = col * 64 + (row % 2) * 32, y = row * 32;
      ctx.fillStyle = pick(["#9b624b", "#aa7056", "#b77c60", "#895a49"]);
      ctx.fillRect(x + 2, y + 2, 60, 28);
      ctx.fillStyle = "rgba(255,220,190,.13)"; ctx.fillRect(x + 5, y + 4, 48, 3);
      ctx.fillStyle = "rgba(35,22,18,.18)"; ctx.fillRect(x + 4, y + 24, 55, 3);
    }
    specks(900, ["rgba(55,35,28,.2)", "rgba(255,220,190,.15)"], 1, 3);
  } else if (kind === "wood") {
    ctx.fillStyle = "#79563b"; ctx.fillRect(0, 0, 512, 512);
    for (let row = 0; row < 8; row++) {
      const y = row * 64;
      ctx.fillStyle = pick(["#765237", "#886342", "#694a34", "#96704b"]);
      ctx.fillRect(0, y + 2, 512, 60);
      for (let i = 0; i < 18; i++) {
        const x = rand() * 512;
        ctx.strokeStyle = "rgba(39,24,14,.24)"; ctx.lineWidth = 1 + rand() * 2;
        ctx.beginPath(); ctx.moveTo(x, y + 5); ctx.bezierCurveTo(x + 12, y + 20, x - 8, y + 42, x + 5, y + 60); ctx.stroke();
      }
      ctx.fillStyle = "rgba(24,17,12,.55)"; ctx.fillRect(0, y + 62, 512, 2);
    }
  } else if (kind === "metal") {
    ctx.fillStyle = "#65727a"; ctx.fillRect(0, 0, 512, 512);
    for (let x = 0; x < 512; x += 64) {
      ctx.fillStyle = x % 128 ? "#687780" : "#78858b"; ctx.fillRect(x + 2, 0, 60, 512);
      ctx.strokeStyle = "rgba(20,28,33,.35)"; ctx.lineWidth = 2; ctx.beginPath(); ctx.moveTo(x, 0); ctx.lineTo(x, 512); ctx.stroke();
      for (let y = 24; y < 512; y += 64) {
        ctx.fillStyle = "#c2c7c4"; ctx.beginPath(); ctx.arc(x + 8, y, 3, 0, 6.28); ctx.fill();
      }
    }
    specks(700, ["rgba(255,255,255,.08)", "rgba(10,18,22,.12)"], 1, 3);
  } else if (kind === "sand") {
    ctx.fillStyle = "#b99a6e"; ctx.fillRect(0, 0, 512, 512);
    specks(2600, ["#c9ad7e", "#a9885f", "#dfc394", "#8e7659"], 1, 5);
  } else if (kind === "tile") {
    ctx.fillStyle = "#b7b6ad"; ctx.fillRect(0, 0, 512, 512);
    for (let y = 0; y < 512; y += 64) for (let x = 0; x < 512; x += 64) {
      ctx.fillStyle = pick(["#c4c3ba", "#aaa99f", "#d0cec4"]); ctx.fillRect(x + 2, y + 2, 60, 60);
      ctx.strokeStyle = "rgba(48,52,52,.22)"; ctx.strokeRect(x + 2, y + 2, 60, 60);
    }
  } else {
    ctx.fillStyle = "#8e918e"; ctx.fillRect(0, 0, 512, 512);
    specks(2800, ["#777d7e", "#a5a7a0", "#666e70", "#c0bdb2"], 1, 5);
    for (let i = 0; i < 35; i++) {
      ctx.strokeStyle = "rgba(35,40,42,.12)"; ctx.lineWidth = 1;
      ctx.beginPath(); const x = rand() * 512, y = rand() * 512;
      ctx.moveTo(x, y); ctx.lineTo(x + rand() * 90, y + rand() * 20); ctx.stroke();
    }
  }

  const texture = new THREE.CanvasTexture(canvas);
  texture.colorSpace = THREE.SRGBColorSpace;
  texture.wrapS = texture.wrapT = THREE.RepeatWrapping;
  texture.repeat.set(repeatX, repeatY);
  texture.anisotropy = 4;
  return new THREE.MeshStandardMaterial({ map: texture, roughness: kind === "metal" ? .58 : .9, metalness: kind === "metal" ? .28 : 0 });
}

export function createPaintMaterials() {
  return {
    grass: painted("grass", 6, 10, 10),
    asphalt: painted("asphalt", 17, 8, 8),
    brick: painted("brick", 23, 2, 2),
    wood: painted("wood", 31, 2, 2),
    metal: painted("metal", 41, 2, 2),
    sand: painted("sand", 53, 8, 8),
    tile: painted("tile", 67, 5, 5),
    concrete: painted("concrete", 79, 5, 5),
    plaster: new THREE.MeshStandardMaterial({ color: 0xc8c0ad, roughness: .94 }),
    glass: new THREE.MeshPhysicalMaterial({ color: 0x91b9c7, roughness: .16, metalness: .08, transparent: true, opacity: .48, side: THREE.DoubleSide }),
    darkGlass: new THREE.MeshStandardMaterial({ color: 0x263c4d, emissive: 0x142b3c, emissiveIntensity: .38, roughness: .24, metalness: .25 }),
    trim: new THREE.MeshStandardMaterial({ color: 0x30363c, roughness: .7 }),
    warmLight: new THREE.MeshStandardMaterial({ color: 0xffdca2, emissive: 0xffa84c, emissiveIntensity: 1.1 }),
    coolLight: new THREE.MeshStandardMaterial({ color: 0x9bd8ff, emissive: 0x4ba6ff, emissiveIntensity: .9 })
  };
}
