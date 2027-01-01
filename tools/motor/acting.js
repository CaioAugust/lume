// The head and the eyes of the mascots that live in a page (Open Avatar). The scores come from
// Acting.kt, which moves the body from outside: nothing about an emotion or an action is written here.

const PARTS = ['YAW', 'PITCH', 'GX', 'GY', 'LIDS']
export const EYES = ['OPEN', 'HAPPY', 'HEART', 'STAR', 'SAD', 'ANGRY', 'SHUT', 'WIDE', 'SQUINT']
// As in Acting.kt.
const BLEND = 340, MORPH = 260

const clamp = (v, lo = 0, hi = 1) => Math.min(hi, Math.max(lo, v))
const ease = v => { const x = clamp(v); return x * x * (3 - 2 * x) }
const noise = n => { const x = Math.sin(n * 127.1 + 311.7) * 43758.5453; return x - Math.floor(x) }
const resting = () => ({ YAW: 0, PITCH: 0, GX: 0, GY: 0, LIDS: 1 })
const only = name => EYES.map(eye => eye === name ? 1 : 0)

function at(keys, u) {
  let i = 0
  while (i + 2 < keys.length && keys[i + 2] <= u) i += 2
  if (i + 2 >= keys.length || u <= keys[i]) return keys[i + 1]
  const k = (u - keys[i]) / (keys[i + 2] - keys[i])
  return keys[i + 1] + (keys[i + 3] - keys[i + 1]) * (.5 - .5 * Math.cos(k * Math.PI))
}
function lay(pose, score, t) {
  const u = score.loop ? t % score.ms / score.ms : clamp(t / score.ms)
  for (const part in score.tracks) {
    if (part === 'LIDS') pose.LIDS *= at(score.tracks[part], u)
    else pose[part] += at(score.tracks[part], u)
  }
}
function blink(now) {
  const slot = Math.floor(now / 4200)
  for (const s of [slot - 1, slot]) {
    const start = s * 4200 + 500 + noise(s * 2) * 2900
    for (const from of noise(s * 2 + 1) > .8 ? [start, start + 340] : [start]) {
      if (now > from && now < from + 190) return 1 - Math.sin(Math.PI * (now - from) / 190)
    }
  }
  return 1
}
const wander = (k, axis) => noise(1000 + k * 3) < .45 ? 0 : (noise(1001 + k * 3 + axis) * 2 - 1) * (axis ? .4 : .7)

export function createActor() {
  let scene = { id: '', left: 'OPEN', right: 'OPEN', scores: [], alive: false }
  let since = 0, still = false
  let from = resting(), fromLooks = [only('OPEN'), only('OPEN')]
  let moves = [], pull = [0, 0], held = false, pulled = -1e6
  const base = now => {
    const goal = resting()
    for (const score of scene.scores) lay(goal, score, now - since)
    const k = ease((now - since) / BLEND)
    for (const part of PARTS) goal[part] = from[part] + (goal[part] - from[part]) * k
    if (scene.alive) {
      const slot = Math.floor(now / 1900), e = ease((now - slot * 1900) / 170)
      for (const [axis, part] of [[0, 'GX'], [1, 'GY']]) goal[part] += (wander(slot - 1, axis) + (wander(slot, axis) - wander(slot - 1, axis)) * e) * k
    }
    return goal
  }
  const looks = now => {
    const k = ease((now - since) / MORPH)
    return [scene.left, scene.right].map((name, side) => only(name).map((w, i) => fromLooks[side][i] + (w - fromLooks[side][i]) * k))
  }
  return {
    get id() { return scene.id },
    play(next, reduced) {
      still = reduced
      if (next.id === scene.id) return false
      const now = performance.now()
      from = base(now)
      fromLooks = looks(now)
      if (!scene.id) { from = resting(); fromLooks = [only(next.left), only(next.right)] }
      scene = next
      since = now
      return true
    },
    gesture(score) { moves = [...moves.slice(-1), { score, at: performance.now() }] },
    /** Turned by a finger, from -1 to 1 each way, and back when it lets go. */
    turn(x, y, release) {
      if (!release) pull = [clamp(x, -1, 1), clamp(y, -1, 1)]
      held = !release
      pulled = performance.now()
    },
    /** Something moves faster than the scene itself. */
    lively() {
      const now = performance.now()
      return !still && (held || moves.length > 0 || now - since < BLEND || now - pulled < 420)
    },
    /** The head and the eyes now. `looks` has the weight of every eye shape, for the left and for the right. */
    sample() {
      const now = performance.now()
      if (still) return { ...resting(), looks: [only(scene.left), only(scene.right)] }
      const pose = base(now)
      moves = moves.filter(move => now - move.at < move.score.ms)
      for (const move of moves) lay(pose, move.score, now - move.at)
      pose.LIDS *= blink(now)
      const hold = held ? 1 : clamp(1 - (now - pulled) / 420) ** 3
      pose.YAW += pull[0] * hold
      pose.PITCH += pull[1] * hold
      return { ...pose, looks: looks(now) }
    }
  }
}

// ---------- The outlines of the eyes, as in EyeShapes.kt (hearts and stars are smaller: these eyes are close) ----------

const STEPS = 44
function resample(pts) {
  const n = pts.length, along = [0]
  for (let i = 0; i < n; i++) {
    const a = pts[i], b = pts[(i + 1) % n]
    along.push(along[i] + Math.hypot(b[0] - a[0], b[1] - a[1]))
  }
  const out = []
  for (let k = 0, i = 0; k < STEPS; k++) {
    const s = k / STEPS * along[n]
    while (i < n - 1 && along[i + 1] < s) i++
    const a = pts[i], b = pts[(i + 1) % n], u = along[i + 1] > along[i] ? (s - along[i]) / (along[i + 1] - along[i]) : 0
    out.push([a[0] + (b[0] - a[0]) * u, a[1] + (b[1] - a[1]) * u])
  }
  return out
}
function sweep(cx, cy, r, from, to, steps) {
  return Array.from({ length: steps + 1 }, (_, i) => {
    const a = from + (to - from) * i / steps
    return [cx + Math.cos(a) * r, cy + Math.sin(a) * r]
  })
}
function pill(w, h) {
  const r = Math.min(w, h), fx = w - r, fy = h - r, q = Math.PI / 2
  return [[0, -h], ...sweep(fx, -fy, r, -q, 0, 6), ...sweep(fx, fy, r, 0, q, 6), ...sweep(-fx, fy, r, q, 2 * q, 6), ...sweep(-fx, -fy, r, 2 * q, 3 * q, 6)]
}
/** A stroke along a curve from (-hw, y) to (hw, y) that bends towards `bend`. */
function ribbon(hw, y, bend, r) {
  const point = s => {
    const m = 1 - s, tx = 2 * hw, ty = 2 * (2 * s - 1) * (y - bend), len = Math.hypot(tx, ty)
    return { p: [hw * (2 * s - 1), (m * m + s * s) * y + 2 * m * s * bend], n: [ty / len, -tx / len] }
  }
  const edge = (a, b, side) => Array.from({ length: 9 }, (_, i) => { const { p, n } = point(a + (b - a) * i / 8); return [p[0] + n[0] * r * side, p[1] + n[1] * r * side] })
  const end = s => { const { p, n } = point(s), up = Math.atan2(n[1], n[0]) + (s ? 0 : Math.PI); return sweep(p[0], p[1], r, up, up + Math.PI, 8) }
  return [...edge(.5, 1, 1), ...end(1), ...edge(1, 0, -1), ...end(0), ...edge(0, .5, 1)]
}
const lidded = (pts, line) => pts.map(([x, y]) => [x, Math.max(y, line(x))])
/** One shape about (0, 0): `w` and `h` are half the open eye's sizes, `side` is -1 for the left eye. */
function shape(name, side, w, h, lids) {
  const l = Math.max(.09, lids)
  switch (name) {
    case 'HAPPY': return ribbon(1.14 * w, .25 * h, -.98 * h, .3 * w)
    case 'SHUT': return ribbon(1.05 * w, -.02 * h, .52 * h, .19 * w)
    case 'HEART': return Array.from({ length: 48 }, (_, i) => {
      const a = i / 48 * 2 * Math.PI, k = h * .84 / 16
      return [16 * Math.sin(a) ** 3 * k, -(13 * Math.cos(a) - 5 * Math.cos(2 * a) - 2 * Math.cos(3 * a) - Math.cos(4 * a) + 2.5) * k]
    })
    case 'STAR': return Array.from({ length: 10 }, (_, i) => { const a = i * Math.PI / 5, r = h * (i % 2 ? .5 : .95); return [Math.sin(a) * r, -Math.cos(a) * r] })
    case 'SAD': return lidded(pill(1.12 * w, .8 * h * l), x => l * (-.3 * h + .5 * side * x)).map(([x, y]) => [x, y + .08 * h])
    case 'ANGRY': return lidded(pill(1.12 * w, .8 * h * l), x => l * (-.22 * h - .55 * side * x))
    case 'WIDE': return pill(1.16 * w, 1.14 * h * l)
    case 'SQUINT': return pill(1.22 * w, Math.max(.2 * w, .42 * h * l))
    default: return pill(w, Math.max(.3 * w, h * l))
  }
}
/** The outline of an eye: its shapes mixed by their weights, point by point, clockwise from the top. */
export function eyeOutline(weights, side, w, h, lids) {
  const out = Array.from({ length: STEPS }, () => [0, 0])
  weights.forEach((weight, i) => {
    if (weight > .001) resample(shape(EYES[i], side, w, h, lids)).forEach(([x, y], k) => { out[k][0] += x * weight; out[k][1] += y * weight })
  })
  return out
}
