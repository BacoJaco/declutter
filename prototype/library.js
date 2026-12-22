// Made-up gallery for the prototype. Every picture is drawn in code.

function seeded(seed) {
  return () => {
    seed = (seed + 0x6d2b79f5) | 0;
    let t = Math.imul(seed ^ (seed >>> 15), 1 | seed);
    t = (t + Math.imul(t ^ (t >>> 7), 61 | t)) ^ t;
    return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
  };
}

function makeLibrary() {
  const rand = seeded(2023);
  const between = (a, b) => a + rand() * (b - a);
  const pick = (list) => list[Math.floor(rand() * list.length)];
  const someDate = () => new Date(2019, 0, 1 + Math.floor(rand() * 2900));
  const items = [];
  const add = (item) => items.push({ id: items.length, status: "new", ...item });

  for (let i = 0; i < 28; i++) {
    add({ type: "photo", scene: pick(["hills", "city", "sea"]), seed: i + 1,
      ratio: pick([3 / 4, 3 / 4, 4 / 3]), mb: between(1.8, 9), date: someDate() });
  }
  for (let i = 0; i < 14; i++) {
    add({ type: "screenshot", scene: "chat", seed: i + 100, ratio: 9 / 19.5,
      mb: between(0.3, 1.6), date: someDate() });
  }
  for (let i = 0; i < 12; i++) {
    const seconds = Math.round(pick([between(6, 25), between(40, 180)]));
    add({ type: "video", scene: pick(["hills", "city", "sea"]), seed: i + 200,
      ratio: 9 / 16, seconds, mb: seconds * between(1.6, 2.6), date: someDate() });
  }
  for (let c = 0; c < 5; c++) {
    const count = 3 + Math.floor(rand() * 4);
    const best = Math.floor(rand() * count);
    const date = someDate();
    const scene = pick(["hills", "city", "sea"]);
    for (let i = 0; i < count; i++) {
      add({ type: "photo", cluster: "c" + c, scene, seed: c + 300, ratio: 3 / 4,
        shift: (i - count / 2) * 14, blur: i === best ? 0 : between(2, 6),
        best: i === best, mb: between(3, 7), date });
    }
  }
  return items;
}

function makeCanvas(item, width = 720) {
  const canvas = document.createElement("canvas");
  canvas.width = width;
  canvas.height = Math.round(width / item.ratio);
  drawItem(canvas, item, 0);
  return canvas;
}

function drawItem(canvas, item, time) {
  const g = canvas.getContext("2d");
  const scale = canvas.width / 720;
  const w = 720;
  const h = canvas.height / scale;
  g.setTransform(scale, 0, 0, scale, 0, 0);
  g.filter = item.blur ? `blur(${item.blur * scale}px)` : "none";
  scenes[item.scene](g, w, h, seeded(item.seed), time, item.shift || 0);
  g.filter = "none";
}

function fillSky(g, w, h, top, bottom) {
  const sky = g.createLinearGradient(0, 0, 0, h);
  sky.addColorStop(0, top);
  sky.addColorStop(1, bottom);
  g.fillStyle = sky;
  g.fillRect(-40, -40, w + 80, h + 80);
}

function disc(g, x, y, r, color) {
  g.fillStyle = color;
  g.beginPath();
  g.arc(x, y, r, 0, Math.PI * 2);
  g.fill();
}

const scenes = {
  hills(g, w, h, rand, time, shift) {
    const hue = rand() * 360;
    fillSky(g, w, h, `hsl(${hue} 55% 38%)`, `hsl(${hue + 45} 75% 76%)`);
    disc(g, w * (0.2 + rand() * 0.6) + shift, h * 0.3 + Math.sin(time / 3) * 30,
      50 + rand() * 40, "#fff3d6");
    for (let layer = 0; layer < 4; layer++) {
      const base = h * (0.48 + layer * 0.13);
      const phase = rand() * 9;
      const height = 40 + rand() * 60;
      g.fillStyle = `hsl(${hue + 90} ${22 + layer * 4}% ${42 - layer * 9}%)`;
      g.beginPath();
      g.moveTo(-40, h + 40);
      for (let x = -40; x <= w + 40; x += 20) {
        const at = x / 110 + phase + shift / 60 + time * 0.12 * (layer + 1);
        g.lineTo(x, base + Math.sin(at) * height + Math.sin(at * 2.3) * 14);
      }
      g.lineTo(w + 40, h + 40);
      g.fill();
    }
  },

  city(g, w, h, rand, time, shift) {
    const hue = 210 + rand() * 90;
    fillSky(g, w, h, `hsl(${hue} 50% 9%)`, `hsl(${hue + 60} 60% 42%)`);
    disc(g, w * (0.2 + rand() * 0.6) + shift, h * 0.18, 38, "#f1ecdc");
    for (let x = -40; x < w + 40; ) {
      const width = 70 + rand() * 80;
      const top = h * (0.35 + rand() * 0.35);
      g.fillStyle = `hsl(${hue} 30% ${8 + rand() * 7}%)`;
      g.fillRect(x + shift, top, width - 5, h);
      for (let y = top + 20; y < h; y += 34) {
        for (let wx = x + 12; wx < x + width - 24; wx += 26) {
          const phase = rand() * 9;
          if (Math.sin(phase + time * 0.8) > 0.25) {
            g.fillStyle = "hsl(42 85% 68%)";
            g.fillRect(wx + shift, y, 12, 17);
          }
        }
      }
      x += width;
    }
  },

  sea(g, w, h, rand, time, shift) {
    const hue = 15 + rand() * 180;
    fillSky(g, w, h * 0.55, `hsl(${hue} 60% 56%)`, `hsl(${hue + 25} 85% 82%)`);
    disc(g, w * (0.25 + rand() * 0.5) + shift, h * 0.38, 62, "#fff8e4");
    const phase = rand() * 9;
    for (let i = 0; i < 9; i++) {
      const y = h * (0.5 + i * 0.05);
      g.fillStyle = `hsl(${195 + rand() * 12} 55% ${50 - i * 3}%)`;
      g.beginPath();
      g.moveTo(-40, h + 40);
      for (let x = -40; x <= w + 40; x += 16) {
        g.lineTo(x, y + Math.sin(x / 60 + phase * i + shift / 40 + time * (1 + i * 0.15)) * (5 + i * 1.6));
      }
      g.lineTo(w + 40, h + 40);
      g.fill();
    }
    g.fillStyle = "#e6cfa1";
    g.fillRect(-40, h * 0.95, w + 80, h * 0.1);
  },

  chat(g, w, h, rand) {
    const hue = rand() * 360;
    g.fillStyle = "#f4f4f6";
    g.fillRect(0, 0, w, h);
    g.fillStyle = `hsl(${hue} 45% 42%)`;
    g.fillRect(0, 0, w, 210);
    disc(g, 90, 140, 38, "#ffffff55");
    g.fillStyle = "#ffffffcc";
    g.fillRect(150, 126, 210, 26);
    for (let y = 270; y < h - 190; ) {
      const mine = rand() > 0.5;
      const lines = 1 + Math.floor(rand() * 3);
      const width = 230 + rand() * 260;
      const height = 44 + lines * 38;
      const x = mine ? w - width - 36 : 36;
      g.fillStyle = mine ? `hsl(${hue} 60% 80%)` : "#ffffff";
      g.beginPath();
      g.roundRect(x, y, width, height, 28);
      g.fill();
      g.fillStyle = "#00000044";
      for (let i = 0; i < lines; i++) {
        const full = i < lines - 1 || lines === 1;
        g.fillRect(x + 30, y + 32 + i * 38, (width - 60) * (full ? 1 : 0.6), 14);
      }
      y += height + 26;
    }
    g.fillStyle = "#ffffff";
    g.fillRect(0, h - 120, w, 120);
  },
};
