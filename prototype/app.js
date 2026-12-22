const $ = (id) => document.getElementById(id);
const library = makeLibrary();
const skipped = new Set(); // entry keys skipped this session
let history = [];          // past swipes, newest last
let queue = [];            // entries still to show; the first is on screen
let mode = "shuffle";
let filter = "all";
let card = null;
let video = null;          // { item, canvas, time, rate, note }
let busy = false;          // true while a card is flying away

// An entry is one screen of the feed: a single item, or a cluster of shots.

const sizeOf = (items) => items.reduce((sum, item) => sum + item.mb, 0);

function formatSize(mb) {
  if (mb >= 1000) return (mb / 1000).toFixed(2) + " GB";
  return (mb >= 10 || mb === 0 ? Math.round(mb) : mb.toFixed(1)) + " MB";
}

function buildQueue() {
  const entries = new Map();
  for (const item of library) {
    if (item.status !== "new" || (filter !== "all" && item.type !== filter)) continue;
    const key = item.cluster || "i" + item.id;
    if (skipped.has(key)) continue;
    if (!entries.has(key)) entries.set(key, { key, items: [] });
    entries.get(key).items.push(item);
  }
  queue = [...entries.values()];
  for (const entry of queue) {
    const size = sizeOf(entry.items);
    // Weighted shuffle: larger entries tend to come earlier, never predictably.
    entry.rank = mode === "biggest" ? size : Math.random() ** (1 / Math.sqrt(size));
  }
  queue.sort((a, b) => b.rank - a.rank);
}

// Feed

function show() {
  video = null;
  busy = false;
  $("speed").hidden = true;
  $("scrubber").hidden = true;
  $("undo").disabled = history.length === 0;
  const entry = queue[0];
  card = entry ? (entry.items.length > 1 ? clusterCard(entry) : itemCard(entry)) : doneCard();
  $("stage").replaceChildren(card);

  $("date").textContent = entry
    ? entry.items[0].date.toLocaleDateString("en-US", { year: "numeric", month: "short", day: "numeric" })
    : "";
  $("size").textContent = !entry ? ""
    : (entry.items.length > 1 ? entry.items.length + " similar, " : "") + formatSize(sizeOf(entry.items));
}

function itemCard(entry) {
  const item = entry.items[0];
  const el = document.createElement("div");
  el.className = "card";
  const canvas = makeCanvas(item);
  el.append(canvas);
  if (item.type === "video") {
    video = { item, canvas, time: 0, rate: 1, note: -1 };
    $("scrubber").hidden = item.seconds < 30;
    $("scrubber").max = item.seconds;
    $("scrubber").value = 0;
  }
  addGestures(el);
  return el;
}

function clusterCard(entry) {
  const el = document.createElement("div");
  el.className = "card cluster";
  const kept = new Set(entry.items.filter((item) => item.best));
  if (!kept.size) kept.add(entry.items[0]);
  let preview = makeCanvas([...kept][0]);
  const thumbs = document.createElement("div");
  thumbs.className = "thumbs";
  const confirm = document.createElement("button");
  confirm.className = "confirm";

  const refresh = () => {
    [...thumbs.children].forEach((button, i) =>
      button.setAttribute("aria-pressed", kept.has(entry.items[i])));
    const gone = entry.items.length - kept.size;
    confirm.textContent = !gone ? `Keep all ${kept.size}`
      : !kept.size ? `Remove all ${gone}` : `Keep ${kept.size}, remove ${gone}`;
  };

  entry.items.forEach((item, i) => {
    const button = document.createElement("button");
    button.setAttribute("aria-label", `Keep shot ${i + 1}`);
    button.append(makeCanvas(item, 120));
    button.onclick = () => {
      if (!kept.delete(item)) kept.add(item);
      const next = makeCanvas(item);
      preview.replaceWith(next);
      preview = next;
      refresh();
    };
    thumbs.append(button);
  });
  confirm.onclick = () => decide(kept.size ? "right" : "left", kept);

  refresh();
  el.append(preview, thumbs, confirm);
  addGestures(el);
  return el;
}

function doneCard() {
  const el = document.createElement("div");
  el.className = "card done";
  const text = document.createElement("p");
  el.append(text);
  if (skipped.size) {
    text.textContent = "That's everything except what you skipped.";
    const again = document.createElement("button");
    again.className = "confirm";
    again.textContent = "Start a new session";
    again.onclick = () => {
      skipped.clear();
      history = history.filter((step) => step.direction !== "up");
      buildQueue();
      show();
    };
    el.append(again);
  } else {
    text.textContent = "Nothing left to review here.";
  }
  return el;
}

// Swipes

function decide(direction, kept) {
  if (busy || !queue.length) return;
  busy = true;
  const entry = queue.shift();
  history.push({ entry, direction });
  if (direction === "up") {
    skipped.add(entry.key);
  } else {
    for (const item of entry.items) {
      const keep = kept ? kept.has(item) : direction === "right";
      item.status = keep ? "kept" : "removed";
    }
  }
  if ($("vibrate").checked && navigator.vibrate) navigator.vibrate(12);
  $("hint").hidden = true;

  const x = { left: -130, right: 130, up: 0 }[direction];
  const y = direction === "up" ? -110 : 0;
  tint(card, direction, 0.45);
  card.classList.add("settling");
  card.style.transform = `translate(${x}%, ${y}%) rotate(${x / 9}deg)`;
  setTimeout(show, 220);
}

function undo() {
  if (busy || !history.length) return;
  const { entry } = history.pop();
  for (const item of entry.items) item.status = "new";
  skipped.delete(entry.key);
  queue = [entry, ...queue.filter((other) => other.key !== entry.key)];
  show();
}

function tint(el, direction, strength) {
  const color = { left: "var(--remove)", right: "var(--keep)" }[direction] || "transparent";
  el.style.setProperty("--tint", color);
  el.style.setProperty("--tint-strength", strength);
}

function addGestures(el) {
  let start = null;
  let holdTimer;
  let held = false;

  const endHold = () => {
    clearTimeout(holdTimer);
    if (video) video.rate = 1;
    $("speed").hidden = true;
  };

  el.addEventListener("pointerdown", (e) => {
    if (busy || e.target.closest("button")) return;
    start = { x: e.clientX, y: e.clientY, at: e.timeStamp };
    held = false;
    el.setPointerCapture(e.pointerId);
    el.classList.remove("settling");
    if (video) {
      holdTimer = setTimeout(() => {
        held = true;
        video.rate = 2;
        $("speed").hidden = false;
      }, 350);
    }
  });

  el.addEventListener("pointermove", (e) => {
    if (!start || held) return;
    const dx = e.clientX - start.x;
    const dy = Math.min(0, e.clientY - start.y);
    if (Math.hypot(dx, dy) > 8) clearTimeout(holdTimer);
    el.style.transform = `translate(${dx}px, ${dy}px) rotate(${dx / 22}deg)`;
    const sideways = Math.abs(dx) > Math.abs(dy);
    tint(el, sideways ? (dx < 0 ? "left" : "right") : "up", Math.min(0.45, Math.abs(dx) / 300));
  });

  const release = (e) => {
    if (!start) return;
    const dx = e.clientX - start.x;
    const dy = e.clientY - start.y;
    const elapsed = Math.max(1, e.timeStamp - start.at);
    start = null;
    endHold();
    const far = (distance) => distance > 100 || (distance > 40 && distance / elapsed > 0.5);
    const sideways = Math.abs(dx) > Math.abs(dy);
    if (e.type === "pointerup" && !held) {
      if (sideways && far(Math.abs(dx))) return decide(dx < 0 ? "left" : "right");
      if (!sideways && far(-dy)) return decide("up");
      if (Math.hypot(dx, dy) < 8) $("phone").classList.toggle("bare");
    }
    el.classList.add("settling");
    el.style.transform = "";
    tint(el, "up", 0);
  };
  el.addEventListener("pointerup", release);
  el.addEventListener("pointercancel", release);
}

// Video playback, with a simple tune standing in for the sound

let audio = null;
document.addEventListener("pointerdown", startAudio, true);
document.addEventListener("keydown", startAudio, true);
function startAudio() {
  audio = audio || new AudioContext();
  audio.resume();
}

function playNote(seed, index) {
  if (!audio || audio.state !== "running") return;
  const steps = [0, 4, 7, 12, 7, 4];
  const tone = audio.createOscillator();
  const volume = audio.createGain();
  tone.type = "triangle";
  tone.frequency.value = 220 * 2 ** ((steps[index % steps.length] + (seed % 7)) / 12);
  volume.gain.setValueAtTime(0.07, audio.currentTime);
  volume.gain.exponentialRampToValueAtTime(0.001, audio.currentTime + 0.35);
  tone.connect(volume).connect(audio.destination);
  tone.start();
  tone.stop(audio.currentTime + 0.35);
}

let lastFrame = 0;
function tick(now) {
  const elapsed = Math.min(0.1, (now - lastFrame) / 1000);
  lastFrame = now;
  if (video && !busy && $("menu").hidden) {
    video.time = (video.time + elapsed * video.rate) % video.item.seconds;
    drawItem(video.canvas, video.item, video.time);
    $("scrubber").value = video.time;
    const note = Math.floor(video.time / 0.4);
    if (note !== video.note) playNote(video.item.seed, note);
    video.note = note;
  }
  requestAnimationFrame(tick);
}
$("scrubber").oninput = (e) => { if (video) video.time = Number(e.target.value); };

// Menu

function renderMenu() {
  const withStatus = (status, type) =>
    library.filter((item) => item.status === status && (!type || item.type === type));
  const removed = withStatus("removed");
  const kept = withStatus("kept");
  const saved = sizeOf(removed);

  $("saved").textContent = formatSize(saved);
  $("saved-detail").textContent = removed.length
    ? `saved by removing ${removed.length} ${removed.length === 1 ? "item" : "items"}. ` +
      `That's room for about ${Math.round(saved / 4)} more photos.`
    : "saved so far. Remove something to get started.";

  const reviewed = removed.length + kept.length;
  const percent = Math.round((reviewed / library.length) * 100);
  $("progress").textContent = `${percent}%, ${library.length - reviewed} to go`;
  $("bar").firstElementChild.style.width = percent + "%";
  for (const type of ["photo", "video", "screenshot"]) {
    const k = withStatus("kept", type).length;
    const total = k + withStatus("removed", type).length;
    $("rate-" + type).textContent = total ? Math.round((k / total) * 100) + "%" : "None yet";
  }

  $("reset").disabled = !kept.length;
  $("reset").textContent = kept.length ? `Show ${kept.length} kept again` : "No kept items to reset";
  for (const [id, value] of [["mode", mode], ["filter", filter]]) {
    for (const button of $(id).children) {
      button.setAttribute("aria-pressed", button.dataset.value === value);
    }
  }
}

function applyChange() {
  buildQueue();
  show();
  renderMenu();
}

$("mode").onclick = (e) => {
  if (!e.target.dataset.value) return;
  mode = e.target.dataset.value;
  applyChange();
};
$("filter").onclick = (e) => {
  if (!e.target.dataset.value) return;
  filter = e.target.dataset.value;
  applyChange();
};
$("reset").onclick = () => {
  for (const item of library) if (item.status === "kept") item.status = "new";
  // Undo can still bring back removals, but no longer reaches plain keeps.
  history = history.filter((step) =>
    step.direction === "up" || step.entry.items.some((item) => item.status === "removed"));
  applyChange();
};
$("open-menu").onclick = () => {
  if (busy) return;
  renderMenu();
  $("menu").hidden = false;
  $("close-menu").focus();
};
$("close-menu").onclick = () => {
  $("menu").hidden = true;
  $("open-menu").focus();
};
$("undo").onclick = undo;

document.addEventListener("keydown", (e) => {
  if (!$("menu").hidden) {
    if (e.key === "Escape") $("close-menu").click();
    return;
  }
  if (e.target.id === "scrubber") return;
  if (e.key === "ArrowLeft") decide("left");
  if (e.key === "ArrowRight") decide("right");
  if (e.key === "ArrowUp") decide("up");
  if (e.key === "z") undo();
});

buildQueue();
show();
requestAnimationFrame(tick);
