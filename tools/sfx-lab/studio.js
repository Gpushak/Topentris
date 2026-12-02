const scenarios = {
  land: {
    title: 'Падение', result: 'Фигура зафиксирована', color: '#c6f08e',
    stack: { 10: 'JJ..SOO...', 11: 'JJJSSOO.LL' },
    piece: 'T', x: 3, y: 8, shape: [[0, 0], [1, 0], [2, 0], [1, 1]], rows: [],
    samples: [
      { id: 'cork', name: 'Тук пробковой подставки', author: 'loganzsound', sound: 875426 },
      { id: 'key', name: 'Нажатие клавиши', author: 'moogleoftheages', sound: 564507 },
      { id: 'pillow', name: 'Мягкий удар по подушке', author: 'KoimeMatsuchiya', sound: 872227 },
      { id: 'wood', name: 'Деревянный тап', author: 'AidanSounds', sound: 704935, pitchRange: 1.0, gain: 0.5 },
      { id: 'ceramic', name: 'Керамический щелчок', author: 'GammaGool', sound: 855306 },
      { id: 'pop', name: 'Мягкий пузырёк', author: 'tsa05', sound: 634359 },
    ],
  },
  line: {
    title: 'Линия', result: 'Один ряд очищен', color: '#96d9f3',
    stack: { 8: '.........L', 9: 'J........L', 10: 'JJ......LL', 11: 'JJS....ZLL' },
    piece: 'I', x: 3, y: 11, shape: [[0, 0], [1, 0], [2, 0], [3, 0]], rows: [11],
    samples: [
      { id: 'cloth', name: 'Шорох ткани', author: 'Huglex', sound: 853253 },
      { id: 'rainstick', name: 'Дождевая палочка', author: 'BeeProductive', sound: 395614 },
      { id: 'water', name: 'Тихий всплеск', author: 'qubodup', sound: 737233 },
      { id: 'paper', name: 'Шелест бумаги', author: 'Beussa', sound: 749880 },
      { id: 'brush', name: 'Мягкая кисточка', author: 'Vrymaa', sound: 753283 },
      { id: 'swoosh', name: 'Воздушный взмах', author: 'Qvantor', sound: 879792, pitchRange: 0.8, gain: 0.4 },
    ],
  },
  tetris: {
    title: 'Тетрис', result: 'Четыре ряда очищены', color: '#c7b6fa',
    stack: { 6: '........LL', 7: '...JJ....L', 8: 'JSSOOJ.LZZ', 9: 'JJOOSS.LLZ', 10: 'JJOSSO.ZLL', 11: 'JOOOSS.ZLL' },
    piece: 'I', x: 6, y: 8, shape: [[0, 0], [0, 1], [0, 2], [0, 3]], rows: [8, 9, 10, 11],
    samples: [
      { id: 'kalimba', name: 'Три ноты калимбы', author: 'hollandm', sound: 691805, pitchRange: 0.5, gain: 0.4 },
      { id: 'harp', name: 'Перелив арфы', author: 'PhonosUPF', sound: 490831 },
      { id: 'vibraphone', name: 'Аккорд вибрафона', author: 'jack_urbanski', sound: 495674 },
      { id: 'celesta', name: 'Челеста', author: 'Qvantor', sound: 879801 },
      { id: 'wind-chimes', name: 'Колокольчики ветра', author: '_natiKatz', sound: 530603 },
      { id: 'music-box', name: 'Музыкальная шкатулка', author: 'Qvantor', sound: 879799 },
    ],
  },
};

const gameAudio = 'app/src/main/assets/sfx/';
const storageKey = 'topentris.sfx-lab';
const eventKeys = Object.keys(scenarios);
for (const kind of eventKeys) {
  const scenario = scenarios[kind];
  scenario.current = scenario.samples.find(sample => sample.pitchRange);
  for (const sample of scenario.samples) {
    sample.path = `tools/sfx-lab/audio/${sample.id}.ogg`;
    sample.source = `https://freesound.org/people/${sample.author}/sounds/${sample.sound}/`;
    sample.audio = new Audio();
    sample.audio.preload = 'auto';
    sample.audio.src = sample.pitchRange ? `../../${gameAudio}${kind}.ogg` : `audio/${sample.id}.ogg`;
    sample.wave = waveforms[sample.id];
  }
  scenario.cells = Object.entries(scenario.stack).flatMap(([row, tiles]) =>
    Array.from(tiles, (tile, x) => ({ tile, x, y: Number(row) })).filter(cell => cell.tile !== '.'),
  );
}

const studio = document.querySelector('#studio');
const canvas = document.querySelector('#board');
const board = canvas.getContext('2d');
const eventTitle = document.querySelector('#stage-event');
const stageSample = document.querySelector('#stage-sample');
const volumeInput = document.querySelector('#volume');
const volumeValue = document.querySelector('#volume-value');
const sampleList = document.querySelector('#samples');
const selectionList = document.querySelector('#selection-list');
const selectionCount = document.querySelector('#selection-count');
const playSet = document.querySelector('#play-set');
const saveSet = document.querySelector('#save-set');
const status = document.querySelector('#status');
const reduceMotion = matchMedia('(prefers-reduced-motion: reduce)');
const timeFormat = new Intl.NumberFormat('ru', { maximumFractionDigits: 2, minimumFractionDigits: 2 });

let saved;
try {
  saved = JSON.parse(localStorage.getItem(storageKey));
} catch {
  // Listening and export are available if browser storage is unavailable.
}
const chosen = {};
const audition = {};
for (const kind of eventKeys) {
  const { samples, current } = scenarios[kind];
  const selectedId = saved?.chosen?.[kind];
  chosen[kind] = selectedId === undefined || selectedId === `${kind}-current`
    ? current
    : samples.find(sample => sample.id === selectedId) ?? null;
  audition[kind] = chosen[kind] ?? current;
}

let kind = 'land';
let volume = Number.isInteger(saved?.volume) && saved.volume >= 0 && saved.volume <= 100 ? saved.volume : 55;
let playback = 0;
let activeSample = null;
let playingSet = false;

const colors = { J: '#8199d4', S: '#9bc892', O: '#d4b981', Z: '#ca8f9e', L: '#bbabdc', T: '#c6f08e', I: '#96d9f3' };
const cellSize = 30;

function drawCell(x, y, color, alpha = 1, outline = false) {
  const left = x * cellSize;
  const top = y * cellSize;
  board.globalAlpha = alpha;
  board.beginPath();
  board.roundRect(left + 2, top + 2, cellSize - 4, cellSize - 4, 5);
  if (outline) {
    board.strokeStyle = color;
    board.stroke();
  } else {
    const gradient = board.createLinearGradient(left, top, left, top + cellSize);
    gradient.addColorStop(0, color);
    gradient.addColorStop(1, `${color}a6`);
    board.fillStyle = gradient;
    board.fill();
    board.fillStyle = '#ffffff42';
    board.fillRect(left + 7, top + 4, cellSize - 14, 1);
  }
  board.globalAlpha = 1;
}

function drawBoard(scenario, drop = 0, impact = -1) {
  board.fillStyle = '#11151d';
  board.fillRect(0, 0, canvas.width, canvas.height);
  board.strokeStyle = '#252d3a';
  board.lineWidth = 1;
  board.beginPath();
  for (let x = cellSize; x < canvas.width; x += cellSize) {
    board.moveTo(x + .5, 0);
    board.lineTo(x + .5, canvas.height);
  }
  for (let y = cellSize; y < canvas.height; y += cellSize) {
    board.moveTo(0, y + .5);
    board.lineTo(canvas.width, y + .5);
  }
  board.stroke();

  const clearing = impact >= 0 && scenario.rows.length > 0;
  const erase = clearing ? Math.min(1, impact * 2.7) : 0;
  const settle = clearing ? Math.max(0, (impact - .38) / .62) : 0;
  for (const cell of scenario.cells) {
    const gone = clearing && scenario.rows.includes(cell.y);
    const offset = scenario.rows.filter(row => row > cell.y).length * settle;
    drawCell(cell.x, cell.y + offset, colors[cell.tile], gone ? 1 - erase : .79);
  }

  const pieceColor = scenario.color;
  const pieceY = 1 + (scenario.y - 1) * drop;
  for (const [dx, dy] of scenario.shape) {
    if (impact < 0) drawCell(scenario.x + dx, scenario.y + dy, pieceColor, .47, true);
    drawCell(scenario.x + dx, pieceY + dy, pieceColor, 1 - erase);
  }

  if (impact < 0 || impact >= 1) return;
  if (clearing) {
    board.fillStyle = scenario.color;
    for (const row of scenario.rows) {
      board.globalAlpha = .65 * Math.max(0, 1 - impact * 2.5);
      board.fillRect(0, row * cellSize, canvas.width, cellSize);
    }
  } else {
    board.globalAlpha = (1 - impact) * .65;
    board.strokeStyle = scenario.color;
    board.beginPath();
    board.ellipse((scenario.x + 1.5) * cellSize, (scenario.y + 2) * cellSize, 18 + impact * 56, 3 + impact * 7, 0, 0, Math.PI * 2);
    board.stroke();
  }
  board.globalAlpha = 1;
}

function savePreferences() {
  const ids = Object.fromEntries(eventKeys.map(event => [event, chosen[event]?.id ?? null]));
  try {
    localStorage.setItem(storageKey, JSON.stringify({ chosen: ids, volume }));
  } catch {
    // The current selection can still be auditioned and downloaded.
  }
}

function updateVolume() {
  volumeInput.value = volume;
  volumeValue.value = `${volume}%`;
  if (activeSample) activeSample.audio.volume = volume / 100 * (activeSample.gain ?? 1);
}

function drawWave(wave, sample, highlighted) {
  const context = wave.getContext('2d');
  context.clearRect(0, 0, wave.width, wave.height);
  context.fillStyle = highlighted ? scenarios[kind].color : '#7e8da3';
  const center = wave.height / 2;
  const step = wave.width / sample.wave.bars.length;
  sample.wave.bars.forEach((power, index) => {
    const height = Math.max(3, power * (wave.height - 7));
    context.fillRect(index * step, center - height / 2, step * .56, height);
  });
}

function playIcon() {
  const icon = document.createElement('span');
  icon.className = 'play-icon';
  icon.setAttribute('aria-hidden', 'true');
  return icon;
}

function renderSamples() {
  const rows = scenarios[kind].samples.map(sample => {
    const row = document.createElement('div');
    row.className = 'sample';

    const preview = document.createElement('button');
    preview.type = 'button';
    preview.className = 'sample-preview';
    preview.setAttribute('aria-label', `Прослушать «${sample.name}»`);
    preview.append(playIcon());
    preview.addEventListener('click', () => previewSample(sample));

    const details = document.createElement('div');
    const name = document.createElement('span');
    name.className = 'sample-name';
    name.textContent = sample.name;
    const credit = document.createElement('a');
    credit.className = 'sample-source';
    credit.href = sample.source;
    credit.target = '_blank';
    credit.rel = 'noopener noreferrer';
    credit.textContent = `${sample.author} · CC0`;
    details.append(name, credit);
    if (sample.pitchRange) {
      const inGame = document.createElement('span');
      inGame.className = 'sample-in-game';
      inGame.textContent = 'В игре';
      details.append(inGame);
    }

    const wave = document.createElement('canvas');
    wave.className = 'wave';
    wave.width = 200;
    wave.height = 48;
    wave.setAttribute('aria-hidden', 'true');

    const time = document.createElement('span');
    time.className = 'time';
    time.textContent = `${timeFormat.format(sample.wave.duration)} с`;

    const pick = document.createElement('button');
    pick.type = 'button';
    pick.className = 'sample-pick';
    pick.setAttribute('aria-label', `Добавить в набор «${sample.name}»`);
    pick.addEventListener('click', () => {
      chosen[kind] = chosen[kind] === sample ? null : sample;
      status.textContent = '';
      savePreferences();
      refreshSamples();
      renderSelection();
    });

    row.append(preview, details, wave, time, pick);
    return row;
  });
  sampleList.replaceChildren(...rows);
  refreshSamples();
}

function refreshSamples() {
  scenarios[kind].samples.forEach((sample, index) => {
    const row = sampleList.children[index];
    const [preview, , wave, , pick] = row.children;
    const highlighted = sample === audition[kind];
    const picked = sample === chosen[kind];
    row.classList.toggle('is-current', highlighted);
    preview.title = `Прослушать «${sample.name}»`;
    pick.setAttribute('aria-pressed', picked);
    pick.title = picked ? 'Убрать из набора' : 'Добавить в набор';
    pick.textContent = picked ? '★' : '☆';
    drawWave(wave, sample, highlighted);
  });
  stageSample.textContent = audition[kind].name;
}

function renderSelection() {
  const count = eventKeys.filter(event => chosen[event]).length;
  selectionCount.textContent = `${count} из ${eventKeys.length}`;
  playSet.disabled = count < eventKeys.length && !playingSet;
  saveSet.disabled = count < eventKeys.length;
  playSet.querySelector('span:last-child').textContent = playingSet ? 'Остановить набор' : 'Проиграть набор';
  selectionList.replaceChildren(...eventKeys.map(event => {
    const item = document.createElement('li');
    item.dataset.kind = event;
    const label = document.createElement('strong');
    label.textContent = scenarios[event].title;
    const value = document.createElement('span');
    value.dataset.selected = Boolean(chosen[event]);
    value.textContent = chosen[event]?.name ?? 'Не выбрано';
    item.append(label, value);
    return item;
  }));
}

function showEvent(event) {
  const changed = event !== kind;
  kind = event;
  studio.dataset.event = event;
  document.querySelector(`input[name="event"][value="${event}"]`).checked = true;
  eventTitle.textContent = scenarios[event].title;
  canvas.setAttribute('aria-label', `Игровое поле · ${scenarios[event].title}`);
  if (changed || !sampleList.children.length) renderSamples();
  else refreshSamples();
  drawBoard(scenarios[event]);
}

function stopPlayback() {
  playback += 1;
  activeSample?.audio.pause();
  activeSample = null;
  playingSet = false;
  renderSelection();
}

function playSound(sample, run) {
  const { audio } = sample;
  activeSample = sample;
  updateVolume();
  audio.currentTime = 0;
  if (sample.pitchRange) {
    const step = sample.lastPitchStep === undefined
      ? Math.floor(Math.random() * 5)
      : (sample.lastPitchStep + 1 + Math.floor(Math.random() * 4)) % 5;
    const semitones = (step - 2) * sample.pitchRange / 2;
    audio.preservesPitch = false;
    audio.playbackRate = 2 ** (semitones / 12);
    sample.lastPitchStep = step;
  }
  return new Promise(resolve => {
    const finish = () => {
      clearTimeout(timeout);
      audio.removeEventListener('ended', finish);
      audio.removeEventListener('pause', finish);
      resolve();
    };
    const timeout = setTimeout(finish, sample.wave.duration * 1000 / audio.playbackRate + 900);
    audio.addEventListener('ended', finish);
    audio.addEventListener('pause', finish);
    audio.play().catch(error => {
      if (run === playback && error.name !== 'AbortError') {
        status.textContent = `Не удалось воспроизвести «${sample.name}». Попробуйте нажать ▶ ещё раз.`;
      }
      finish();
    });
  });
}

function runScenario(event, sample, run) {
  audition[event] = sample;
  showEvent(event);
  const scenario = scenarios[event];
  const reduced = reduceMotion.matches;
  const dropTime = reduced ? 80 : 310;
  const impactTime = reduced ? 0 : 430;

  return new Promise(resolve => {
    let start;
    let sound;
    function frame(now) {
      if (run !== playback) {
        resolve();
        return;
      }
      start ??= now;
      const elapsed = now - start;
      if (elapsed < dropTime) {
        const progress = elapsed / dropTime;
        if (!reduced) drawBoard(scenario, progress * progress);
      } else {
        if (!sound) {
          eventTitle.textContent = scenario.result;
          sound = playSound(sample, run);
        }
        const impact = reduced ? 1 : Math.min(1, (elapsed - dropTime) / impactTime);
        drawBoard(scenario, 1, impact);
        if (impact === 1) {
          sound.then(resolve);
          return;
        }
      }
      requestAnimationFrame(frame);
    }
    requestAnimationFrame(frame);
  });
}

async function previewSample(sample) {
  stopPlayback();
  status.textContent = '';
  const run = playback;
  await runScenario(kind, sample, run);
  if (run === playback) activeSample = null;
}

document.querySelector('#events').addEventListener('change', event => {
  stopPlayback();
  status.textContent = '';
  showEvent(event.target.value);
});
document.querySelector('#replay').addEventListener('click', () => previewSample(audition[kind]));

volumeInput.addEventListener('input', () => {
  volume = Number(volumeInput.value);
  updateVolume();
  savePreferences();
});

playSet.addEventListener('click', async () => {
  if (playingSet) {
    stopPlayback();
    showEvent(kind);
    return;
  }
  stopPlayback();
  status.textContent = '';
  playingSet = true;
  renderSelection();
  const run = playback;
  const selected = eventKeys.map(event => [event, chosen[event]]);
  for (const [event, sample] of selected) {
    await runScenario(event, sample, run);
    if (run !== playback) return;
  }
  activeSample = null;
  playingSet = false;
  renderSelection();
});

saveSet.addEventListener('click', () => {
  const selection = Object.fromEntries(eventKeys.map(event => {
    const sample = chosen[event];
    const entry = {
      id: sample.id, name: sample.name, file: sample.path, target: `${gameAudio}${event}.ogg`,
      source: sample.source, author: sample.author, license: 'CC0-1.0',
    };
    return [event, entry];
  }));
  const blob = new Blob([JSON.stringify({ selection }, null, 2) + '\n'], { type: 'application/json' });
  const url = URL.createObjectURL(blob);
  const link = document.createElement('a');
  link.href = url;
  link.download = 'topentris-sfx-selection.json';
  link.click();
  setTimeout(() => URL.revokeObjectURL(url), 1000);
  status.textContent = 'Выбор сохранён в topentris-sfx-selection.json.';
});

updateVolume();
showEvent(kind);
renderSelection();
