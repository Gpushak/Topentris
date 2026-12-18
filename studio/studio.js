import { renderer, index, value, ease } from './render.js'
const $ = (id) => document.getElementById(id)
const params = new URLSearchParams(location.search)
const pid = params.get('pack')
const tid = params.get('track')
const packUrl = pid ? '/packs/' + encodeURIComponent(pid) + '/' + encodeURIComponent(tid) : null
const back = '/library' + (pid ? '?pack=' + encodeURIComponent(pid) : '')
$('library').onclick = () => location.assign(back)
const audioUrl = id => packUrl ? packUrl + '/audio' : '/audio/' + id
const audio = $('audio'),
  tracks = $('tracks'),
  ruler = $('ruler')
const names = {
  kick: 'Бочка',
  snare: 'Рабочий',
  hat: 'Хай-хэт',
  bass: 'Бас',
  melody: 'Мелодия',
  energy: 'Энергия',
  scene: 'Сцена',
  drop: 'Дроп',
  camera: 'Камера',
  rotation: 'Поворот',
  zoom: 'Приближение',
  density: 'Плотность',
  light: 'Свет',
  rim: 'Обводка',
  blocks: 'Блоки',
}
const choices = {
  scene: ['Тоннель', 'Галактика', 'Волна', 'Спираль', 'Туманность', 'Спектр'],
  drop: ['Взрыв', 'Прыжок', 'Сжатие'],
}
const rows = Object.keys(names),
  colors = ['#aaf075', '#f8bc72', '#e48eae', '#58c6c2', '#9986ef']
let song = 0,
  score,
  draw,
  peaks = [],
  lane = 'scene',
  selected = -1,
  start = 0,
  span = 0,
  loop = false,
  a = 0,
  b = 0
let history = [],
  future = [],
  clip,
  drag,
  dirty = false,
  revision = 0,
  lastScene = -2,
  changed = true,
  loading = false
$('format').onclick = () => {
  $('format').textContent = $('sky').parentElement.classList.toggle('wide')
    ? 'Панорама'
    : '9 × 19,5'
  changed = true
}
const status = (s) => ($('status').textContent = s)
const keys = () => score.lanes[lane]
const now = () => Math.round(audio.currentTime * 1000)
const clamp = (x, min, max) => Math.max(min, Math.min(max, x))
const pad = (i, n = 2) => String(i).padStart(n, '0')
const clock = (t) =>
  pad(Math.floor(t / 60000)) +
  ':' +
  pad(Math.floor(t / 1000) % 60) +
  '.' +
  pad(Math.floor(t) % 1000, 3)
async function api(path, body) {
  if (packUrl) {
    path = path.replace(/^\/score\/\d+/, packUrl + '/score').replace(/^\/action\/\d+/, packUrl)
  }
  const r = await fetch(
    path,
    body
      ? {
          method: 'POST',
          headers: { 'content-type': 'application/json', 'x-void': 'studio' },
          body: JSON.stringify(body),
        }
      : {},
  )
  if (!r.ok) throw Error((await r.json()).detail || r.statusText)
  return r.json()
}
window.addEventListener('unhandledrejection', (e) => status(e.reason.message))
window.onbeforeunload = (e) => {
  if (dirty) {
    e.preventDefault()
    e.returnValue = ''
  }
}
function options(el, strings) {
  el.replaceChildren(...strings.map((s, i) => new Option(s, i)))
}
options($('lane'), Object.values(names))
function size(canvas, height) {
  const width = canvas.clientWidth,
    ratio = devicePixelRatio
  if (
    canvas.width !== Math.round(width * ratio) ||
    canvas.height !== Math.round(height * ratio)
  ) {
    canvas.width = Math.round(width * ratio)
    canvas.height = Math.round(height * ratio)
    canvas.style.height = height + 'px'
  }
  const ctx = canvas.getContext('2d')
  ctx.setTransform(ratio, 0, 0, ratio, 0, 0)
  ctx.font = '12px Segoe UI'
  return ctx
}
const left = 109,
  rowH = 27
function inspect() {
  const key = keys()[selected],
    type = choices[lane]
  $('info').textContent =
    score.bpm + ' BPM · Дропы · ' + score.lanes.drop.length
  $('lane').selectedIndex = rows.indexOf(lane)
  $('details').disabled = !key
  $('copy').disabled = $('remove').disabled = !key
  $('amount').hidden = !!type
  $('kind').hidden = !type
  $('curve').disabled = !!type || ['kick', 'snare', 'hat'].includes(lane)
  if (type) options($('kind'), type)
  $('time').value = key?.[0] ?? ''
  $('amount').value = key?.[1] ?? ''
  $('kind').selectedIndex = key?.[1] ?? 0
  $('curve').value = key?.[2] ?? 'linear'
  $('paste').disabled = clip?.lane !== lane
  const g = $('graph').getContext('2d')
  g.clearRect(0, 0, 420, 92)
  if (key && !$('curve').disabled) {
    const end = keys()[selected + 1]?.[1] ?? key[1]
    g.strokeStyle = '#bafa6b'
    g.lineWidth = 3
    g.beginPath()
    for (let i = 0; i <= 410; i++)
      g.lineTo(
        i + 5,
        84 - 76 * (key[1] + (end - key[1]) * ease(key[2], i / 410)),
      )
    g.stroke()
  }
  $('undo').disabled = !history.length
  $('redo').disabled = !future.length
  changed = true
}
function scenes() {
  lastScene = -2
  $('scenes').replaceChildren(
    ...score.lanes.scene.map(([ms, v], i) => {
      const btn = document.createElement('button')
      btn.innerHTML =
        '<time>' + clock(ms).slice(0, 5) + '</time>' + choices.scene[v]
      btn.onclick = () => pick('scene', i)
      return btn
    }),
  )
}
function seek(t) {
  if (t < start || t > start + span)
    start = clamp(t - span / 2, 0, Math.max(0, score.duration - span))
  audio.currentTime = clamp(t, 0, score.duration) / 1000
  changed = true
}
function pick(name, i) {
  lane = name
  selected = i
  if (keys()[i]) seek(keys()[i][0])
  inspect()
}
function snapshot() {
  return { lane, selected, keys: structuredClone(keys()) }
}
function begin() {
  history.push(snapshot())
  if (history.length > 60) history.shift()
  future = []
}
function finish() {
  dirty = true
  revision++
  status('Есть несохранённые изменения')
  if (lane === 'scene') scenes()
  inspect()
}
function undo(from, to) {
  const old = from.pop()
  if (!old) return
  lane = old.lane
  to.push(snapshot())
  score.lanes[lane] = old.keys
  selected = old.selected
  finish()
}
function put(t, v, curve, replace = false) {
  if (!Number.isFinite(v) || !Number.isFinite(t)) return
  t = clamp(Math.round(t), 0, score.duration)
  const max = choices[lane] ? choices[lane].length - 1 : 1
  const dest = keys().findIndex((k) => k[0] === t)
  if (dest !== -1 && (!replace || dest !== selected)) {
    status('В этой точке уже есть ключ')
    inspect()
    return
  }
  begin()
  if (replace) keys().splice(selected, 1)
  const k = [t, clamp(v, 0, max), curve]
  keys().push(k)
  keys().sort((a, b) => a[0] - b[0])
  selected = keys().indexOf(k)
  seek(t)
  finish()
}
$('add').onclick = () =>
  put(now(), choices[lane] ? 0 : 0.85, $('curve').disabled ? 'hold' : 'smooth')
$('copy').onclick = () => {
  clip = { lane, key: keys()[selected].slice() }
  inspect()
}
$('paste').onclick = () => {
  if (clip?.lane === lane) put(now(), clip.key[1], clip.key[2])
}
$('remove').onclick = () => {
  if (!keys()[selected]) return
  begin()
  keys().splice(selected, 1)
  selected = Math.min(selected, keys().length - 1)
  finish()
}
for (const id of ['time', 'amount', 'kind', 'curve'])
  $(id).onchange = () =>
    put(
      +$('time').value,
      choices[lane] ? $('kind').selectedIndex : +$('amount').value,
      $('curve').value,
      true,
    )
$('undo').onclick = () => undo(history, future)
$('redo').onclick = () => undo(future, history)
$('lane').onchange = () => {
  lane = rows[$('lane').selectedIndex]
  selected = Math.max(0, index(keys(), now()))
  inspect()
  $('scroll').scrollTop = rows.indexOf(lane) * rowH
}
$('prev').onclick = () => pick(lane, Math.max(0, selected - 1))
$('next').onclick = () => pick(lane, Math.min(keys().length - 1, selected + 1))
$('play').onclick = () => (audio.paused ? audio.play() : audio.pause())
audio.onplay = () => {
  $('play').textContent = 'Ⅱ'
  changed = true
}
audio.onpause = () => {
  $('play').textContent = '▶'
  changed = true
}
$('home').onclick = () => seek(0)
$('left').onclick = () => {
  if (now() < b) a = now()
  changed = true
}
$('right').onclick = () => {
  if (now() > a) b = now()
  changed = true
}
$('loop').onclick = () => {
  loop = !loop
  $('loop').classList.toggle('active', loop)
  if (loop) seek(a)
  changed = true
}
$('overlay').onclick = () => {
  $('field').hidden = !$('field').hidden
  $('overlay').textContent = $('field').hidden ? 'Стакан' : 'Стакан ✓'
  changed = true
}
$('zoom').oninput = () => {
  span = score.duration / +$('zoom').value
  start = clamp(now() - span * 0.32, 0, score.duration - span)
  changed = true
}
window.onresize = () => (changed = true)
window.onkeydown = (e) => {
  if (/INPUT|SELECT|BUTTON/.test(e.target.tagName)) return
  const id =
    e.code === 'Space'
      ? 'play'
      : e.ctrlKey
        ? {
            KeyZ: 'undo',
            KeyY: 'redo',
            KeyS: 'save',
            KeyC: 'copy',
            KeyV: 'paste',
          }[e.code]
        : null
  if (id) {
    e.preventDefault()
    $(id).click()
  }
}
function paint() {
  const w = tracks.clientWidth,
    px = (w - left) / span,
    X = (t) => left + (t - start) * px
  const c = size(tracks, rowH * rows.length),
    r = size(ruler, 65)
  r.fillStyle = '#111318'
  r.fillRect(0, 0, ruler.clientWidth, 65)
  const step =
    [50, 100, 250, 500, 1000, 2000, 5000, 10000, 15000, 30000, 60000].find(
      (x) => x * px > 67,
    ) || 60000
  r.fillStyle = '#9ba2b1'
  r.fillText('Форма волны', 12, 39)
  for (let t = Math.ceil(start / step) * step; t < start + span; t += step)
    r.fillText(clock(t).slice(0, step < 1000 ? 9 : 5), X(t) + 2, 13)
  r.fillStyle = '#819d79'
  for (let x = left; x < w; x++) {
    const v =
      peaks[
        Math.floor(((start + (x - left) / px) / score.duration) * peaks.length)
      ] || 0
    r.fillRect(x, 40 - 22 * v, 1, 1 + 44 * v)
  }
  if (loop) {
    r.fillStyle = '#bafa6b29'
    r.fillRect(X(a), 17, X(b) - X(a), 48)
  }
  rows.forEach((name, i) => {
    const y = i * rowH,
      list = score.lanes[name],
      col = colors[Math.floor(i / 3)]
    c.fillStyle = name === lane ? '#26322a' : i % 2 ? '#15171d' : '#101217'
    c.fillRect(0, y, w, rowH - 1)
    c.fillStyle = col
    c.fillText(names[name], 12, y + 18)
    c.save()
    c.beginPath()
    c.rect(left, y, w - left, rowH)
    c.clip()
    c.fillStyle = col
    c.strokeStyle = col
    if (!choices[name] && i > 2) {
      c.globalAlpha = 0.52
      c.beginPath()
      for (let x = left; x < w; x += 3)
        c.lineTo(x, y + 23 - 18 * value(list, start + (x - left) / px))
      c.stroke()
      c.globalAlpha = 1
    }
    for (let k = Math.max(0, index(list, start)); k < list.length; k++) {
      const [t, v] = list[k],
        x = X(t)
      if (x > w) break
      const isSelected = lane === name && selected === k
      c.fillStyle = isSelected ? 'white' : col
      if (choices[name]) {
        const width =
          name === 'scene' ? X(list[k + 1]?.[0] ?? score.duration) - x : 95
        c.globalAlpha = 0.18
        c.fillRect(x, y + 2, width - 1, 22)
        c.globalAlpha = 1
        c.fillRect(x, y + 2, 3, 22)
        if (width > 36) c.fillText(choices[name][v], x + 7, y + 17, width - 10)
      } else if (i < 3)
        c.fillRect(x, y + 24 - 21 * v, isSelected ? 5 : 2, 21 * v)
      else {
        const side = isSelected ? 8 : 4
        c.fillRect(x - side / 2, y + 23 - 18 * v - side / 2, side, side)
      }
    }
    c.restore()
  })
  const pos = X(now())
  if (pos >= left && pos < w)
    for (const ctx of [c, r]) {
      ctx.fillStyle = '#e8ffbe'
      ctx.fillRect(pos, 0, 1.5, ctx.canvas.height)
    }
  $('clock').textContent = clock(now())
  $('range').textContent = clock(a) + ' – ' + clock(b)
  const scene = index(score.lanes.scene, now())
  if (scene !== lastScene) {
    lastScene = scene
    ;[...$('scenes').children].forEach((btn, i) =>
      btn.classList.toggle('selected', i === scene),
    )
    $('stageName').textContent =
      choices.scene[score.lanes.scene[scene]?.[1] ?? 0]
  }
}
function at(e) {
  return Math.round(
    start + ((e.offsetX - left) * span) / (tracks.clientWidth - left),
  )
}
for (const canvas of [tracks, ruler]) {
  canvas.onwheel = (e) => {
    if (!e.shiftKey && !e.deltaX) return
    e.preventDefault()
    start = clamp(
      start + ((e.deltaX || e.deltaY) * span) / 1100,
      0,
      score.duration - span,
    )
    changed = true
  }
  canvas.onpointerdown = (e) => {
    if (!score) return
    canvas.setPointerCapture(e.pointerId)
    const t = at(e)
    audio.pause()
    if (canvas === tracks) {
      lane = rows[Math.floor(e.offsetY / rowH)]
      const list = keys(),
        i = index(list, t),
        radius = (9 * span) / (tracks.clientWidth - left)
      const best = [i, i + 1]
        .filter((k) => list[k])
        .sort((a, b) => Math.abs(t - list[a][0]) - Math.abs(t - list[b][0]))[0]
      if (
        e.offsetX >= left &&
        list[best] &&
        Math.abs(t - list[best][0]) < radius
      ) {
        pick(lane, best)
        drag = 'key'
        return
      }
      selected = Math.max(0, i)
      inspect()
    }
    if (e.offsetX >= left) {
      drag = 'seek'
      seek(t)
    }
  }
  canvas.onpointermove = (e) => {
    if (!drag || !canvas.hasPointerCapture(e.pointerId)) return
    let t = at(e)
    if (drag !== 'seek') {
      if (drag === 'key') {
        begin()
        drag = 'moving'
      }
      const list = keys()
      t = clamp(
        t,
        (list[selected - 1]?.[0] ?? -1) + 1,
        (list[selected + 1]?.[0] ?? score.duration + 1) - 1,
      )
      list[selected][0] = t
      $('time').value = t
    }
    seek(t)
  }
  canvas.onlostpointercapture = () => {
    if (drag === 'moving') finish()
    drag = null
  }
}
async function action(name) {
  if (loading || !score) return
  const id = song,
    rev = revision
  status('Выполняется…')
  const result = await api('/action/' + id + '/' + name, {
    score,
    serial: $('device').value || '',
    package: $('package').value,
  })
  if (song !== id) return
  if (name === 'analyze') {
    status('Анализ обновлён. Для применения нажмите «Применить 2.2».')
    return
  }
  if ((name === 'save' || name === 'export') && rev === revision) dirty = false
  status(
    {
      save: 'Проект сохранён',
      export: 'Сценарий записан в проект Android',
      usb: 'Передача подтверждена. Включите этот трек в Digital Void.',
      reset: 'Встроенный сценарий восстановлен',
    }[name],
  )
}
for (const id of ['save', 'export', 'usb', 'reset', 'analyze'])
  $(id).onclick = () => action(id)
$('refresh').onclick = async () => {
  $('device').replaceChildren(
    ...(await api('/devices')).map(
      (s) => new Option('Android · ' + s.slice(-4), s),
    ),
  )
  $('usb').disabled = $('reset').disabled = !$('device').options.length
}
$('original').onclick = async () => {
  if (
    !confirm(
      'Заменить текущие правки последним анализом? Сохранённый проект останется до следующего сохранения.',
    )
  )
    return
  const id = song,
    data = await api('/score/' + song + '?source=true')
  if (id === song) {
    score = data
    history = []
    future = []
    selected = 0
    finish()
    scenes()
  }
}
const ctx = new AudioContext()
let generation = 0
async function load() {
  if (dirty && !confirm('Переключить трек без сохранения правок?')) {
    $('song').selectedIndex = song
    return
  }
  const request = ++generation,
    id = (song = $('song').selectedIndex)
  audio.pause()
  audio.src = audioUrl(id)
  peaks = []
  dirty = false
  loading = true
  try {
    const next = await api('/score/' + id)
    if (request !== generation) return
    score = next
    lane = 'scene'
    selected = 0
    history = []
    future = []
    clip = null
    start = 0
    span = score.duration / +$('zoom').value
    a = 0
    b = score.duration
    loop = false
    $('loop').classList.remove('active')
    changed = true
    $('length').textContent = '/ ' + clock(score.duration)
    scenes()
    inspect()
    status('Проект открыт')
  } finally {
    if (request === generation) loading = false
  }
  const buffer = await ctx.decodeAudioData(
    await (await fetch(audioUrl(id))).arrayBuffer(),
  )
  if (request !== generation) return
  const samples = buffer.getChannelData(0),
    stride = Math.ceil(samples.length / 36000)
  for (let i = 0; i < samples.length; i += stride) {
    let peak = 0
    for (let j = i; j < Math.min(samples.length, i + stride); j++)
      peak = Math.max(peak, Math.abs(samples[j]))
    peaks.push(Math.min(1, peak))
  }
  changed = true
}
function tick() {
  if (score && !loading && (changed || !audio.paused)) {
    if (loop && !audio.paused && now() >= b - 10) seek(a)
    if (!audio.paused && (now() < start || now() > start + span))
      start = clamp(now() - span * 0.08, 0, score.duration - span)
    paint()
    draw?.(score, now())
    changed = false
  }
  requestAnimationFrame(tick)
}
audio.onseeked = () => (changed = true)
audio.onended = () => {
  if (loop) {
    seek(a)
    audio.play()
  }
}
if (packUrl) {
  const data = await api('/packs/' + encodeURIComponent(pid))
  const item = data.tracks.find(t => t.id === tid)
  if (!item?.ready) location.replace(back)
  options($('song'), [item.name])
  $('song').disabled = true
  $('android').hidden = true
  document.querySelector('header a').hidden = true
  $('export').textContent = 'Сохранить и вернуться'
  $('export').onclick = async () => {
    if (loading || !score) return
    await action('save')
    if (!dirty) location.assign(back)
  }
} else {
  options($('song'), await api('/tracks'))
  $('song').onchange = load
  $('refresh').click()
}
tick()
load()
draw = await renderer($('sky'), $('field'))
changed = true
