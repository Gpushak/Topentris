// WebGL and GLES share the frame data and the three camera rotations.
export function index(keys, ms) {
  let lo = 0,
    hi = keys.length
  while (lo < hi) {
    const m = (lo + hi) >> 1
    if (keys[m][0] <= ms) lo = m + 1
    else hi = m
  }
  return lo - 1
}
export function ease(c, t) {
  return c === 'hold'
    ? 0
    : c === 'in'
      ? t * t
      : c === 'out'
        ? t * (2 - t)
        : c === 'smooth'
          ? t * t * (3 - 2 * t)
          : t
}
export function value(keys, ms) {
  const i = index(keys, ms),
    a = keys[i],
    b = keys[i + 1]
  if (!a) return 0
  return b
    ? a[1] + (b[1] - a[1]) * ease(a[2], (ms - a[0]) / (b[0] - a[0]))
    : a[1]
}
export function frame(score, ms, aspect, scale) {
  const l = score.lanes
  const pulse = (k, d) => {
    let p = l[k][index(l[k], ms)]
    return p ? p[1] * Math.exp((p[0] - ms) / d) : 0
  }
  const at = (k) => value(l[k], ms)
  const i = index(l.scene, ms),
    s = l.scene[i],
    j = index(l.drop, ms),
    drop = l.drop[j],
    next = l.drop[j + 1]
  const age = ms - (drop?.[0] ?? -10000),
    peak = Math.max(0, 1 - age / 1450)
  const rise = next?.[1] === 2 ? Math.max(0, 1 - (next[0] - ms) / 1600) : 0
  const t = Math.min(1, (ms - (s?.[0] ?? 0)) / 1400)
  return [
    ms / 1000,
    aspect,
    scale,
    score.seed,
    l.scene[i - 1]?.[1] ?? s?.[1] ?? 0,
    s?.[1] ?? 0,
    ease('smooth', t),
    at('density'),
    pulse('kick', 125),
    at('bass'),
    pulse('snare', 90),
    pulse('hat', 55),
    at('camera'),
    at('rotation'),
    at('zoom') + rise * 0.21,
    at('light') * (0.4 + 0.8 * at('energy')),
    drop?.[1] === 0
      ? peak
      : drop?.[1] === 2
        ? peak * Math.min(1, age / 210)
        : 0,
    drop?.[1] === 1 ? peak : 0,
    Math.max(rise, drop?.[1] === 2 ? Math.max(0, 1 - age / 210) : 0),
    at('melody'),
  ]
}
export async function renderer(sky, field) {
  const gl = sky.getContext('webgl', { alpha: false, antialias: false })
  if (!gl) throw Error('Для предпросмотра включите WebGL')
  const program = gl.createProgram()
  for (const [type, file] of [
    [gl.VERTEX_SHADER, 'space.vert'],
    [gl.FRAGMENT_SHADER, 'space.frag'],
  ]) {
    const shader = gl.createShader(type)
    // Studio keeps a single program supporting both round points and warp streaks.
    const source = await (await fetch('/files/' + file)).text()
    gl.shaderSource(shader, '#define WARP\n' + source)
    gl.compileShader(shader)
    if (!gl.getShaderParameter(shader, gl.COMPILE_STATUS))
      throw Error(gl.getShaderInfoLog(shader))
    gl.attachShader(program, shader)
  }
  gl.linkProgram(program)
  if (!gl.getProgramParameter(program, gl.LINK_STATUS))
    throw Error(gl.getProgramInfoLog(program))
  gl.useProgram(program)
  const loc = ['clockData', 'shape', 'sound', 'lens', 'eventData'].map((n) =>
    gl.getUniformLocation(program, n),
  )
  const rotations = gl.getUniformLocation(program, 'rotations')
  const rotationGain = gl.getUniformLocation(program, 'rotationGain')
  const data = new Float32Array(65536 * 4)
  let seed = 31
  for (let i = 0; i < data.length; i++) {
    seed = (seed * 16807) % 2147483647
    data[i] = seed / 2147483647
  }
  gl.bindBuffer(gl.ARRAY_BUFFER, gl.createBuffer())
  gl.bufferData(gl.ARRAY_BUFFER, data, gl.STATIC_DRAW)
  const pos = gl.getAttribLocation(program, 'seed')
  gl.enableVertexAttribArray(pos)
  gl.vertexAttribPointer(pos, 4, gl.FLOAT, false, 0, 0)
  gl.enable(gl.BLEND)
  gl.blendFunc(gl.ONE, gl.ONE)
  const c = field.getContext('2d')
  return function draw(score, ms) {
    const w = Math.round(sky.clientWidth * devicePixelRatio),
      h = Math.round(sky.clientHeight * devicePixelRatio)
    if (w !== sky.width || h !== sky.height) {
      sky.width = field.width = w
      sky.height = field.height = h
      gl.viewport(0, 0, w, h)
    }
    const d = frame(score, ms, w / h, h / 930)
    gl.clear(gl.COLOR_BUFFER_BIT)
    loc.forEach((l, i) => gl.uniform4fv(l, d.slice(i * 4, i * 4 + 4)))
    const xy = 0.16 * d[0] + d[13] * 3
    const yz = 0.34 * Math.sin(0.25 * d[0]) + 0.83 * (d[12] - 0.5)
    const xz = 0.25 * Math.cos(d[0] * 0.21)
    gl.uniform4f(rotations, Math.cos(xy), Math.sin(xy), Math.cos(yz), Math.sin(yz))
    gl.uniform3f(rotationGain, Math.cos(xz), Math.sin(xz), 1)
    gl.drawArrays(gl.POINTS, 0, 65536)
    if (field.hidden) return
    c.clearRect(0, 0, w, h)
    const unit = Math.min(h / 22, w / 12),
      x = (w - unit * 10) / 2,
      y = (h - unit * 20) / 2
    c.save()
    c.translate(x, y)
    c.scale(unit, unit)
    c.fillStyle = 'rgba(0,0,0,.70)'
    c.fillRect(0, 0, 10, 20)
    c.strokeStyle = '#ffffff26'
    c.lineWidth = 0.026
    c.beginPath()
    for (let i = 1; i < 20; i++) {
      c.moveTo(0, i)
      c.lineTo(10, i)
      if (i < 10) {
        c.moveTo(i, 0)
        c.lineTo(i, 20)
      }
    }
    c.stroke()
    const l = score.lanes,
      hit = index(l.kick, ms)
    c.fillStyle = 'white'
    c.shadowColor = '#fff9'
    c.shadowBlur = unit * 0.15
    for (const side of [-1, 1]) {
      const edge = side < 0 ? 0 : 10
      c.beginPath()
      c.moveTo(edge, 20)
      for (let i = 0; i <= 80; i++) {
        let width = 0.04
        for (let j = hit; j >= 0 && j > hit - 5; j--) {
          const [time, strength] = l.kick[j],
            p = (ms - time) / 720
          if (p > 1) break
          width +=
            0.33 *
            Math.exp(-((i / 80 - p) ** 2) * 121) *
            strength *
            value(l.rim, ms) *
            Math.sin((i * Math.PI) / 80)
        }
        c.lineTo(edge + width * side, 20 - i / 4)
      }
      c.lineTo(edge, 0)
      c.fill()
    }
    c.fillRect(0, 0, 10, 0.04)
    c.fillRect(0, 20, 10, 0.04)
    c.shadowBlur = 0
    const palette = [
      '#ff8736',
      '#ffca35',
      '#448fff',
      '#36e1ad',
      '#b47aff',
      '#ff4c66',
      '#38dfef',
    ]
    function block(i, j, id) {
      c.beginPath()
      c.roundRect(i + 0.035, j + 0.035, 0.93, 0.93, 0.11)
      const fill = c.createRadialGradient(
        i + 0.45,
        j + 0.4,
        0.04,
        i + 0.5,
        j + 0.5,
        0.72,
      )
      fill.addColorStop(0, palette[id])
      fill.addColorStop(1, palette[id] + 'b0')
      c.fillStyle = fill
      c.fill()
      c.fillStyle =
        'rgba(255,255,255,' + d[8] * value(l.blocks, ms) * 0.29 + ')'
      c.fill()
    }
    ;[
      '...444....',
      '..0.4..33.',
      '000.11332.',
      '55..11..2.',
      '.556666.22',
    ].forEach((row, j) =>
      [...row].forEach((v, i) => {
        if (v !== '.') block(i, 15 + j, +v)
      }),
    )
    for (const [i, j] of [
      [3, 1],
      [4, 1],
      [5, 1],
      [4, 0],
    ])
      block(i, 4 + j, 4)
    c.restore()
  }
}
