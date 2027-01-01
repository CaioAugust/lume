import { mountAvatar } from 'open-bot-avatar/dom'
import { DEFAULT_DEPTH } from 'open-bot-avatar'
import { createActor } from '../motor/acting.js'

const library = LUME_LIBRARY
const slot = document.querySelector('main')
let avatar, active
const actor = createActor()
// One state for everything Lume does: the scores of Acting.kt move the head and the eyes. The body is moved from
// outside. At rest the avatar stands at three quarters, seen from a little above, and turns away from there.
const acting = {
  id: 'lume',
  pose({base}) {
    const {YAW, PITCH, GX, GY, LIDS, looks} = actor.sample()
    const away = Math.min(1, Math.abs(YAW) / .3)
    return {
      yaw: base.yaw * (1 - .6 * away) + YAW * .75, pitch: base.pitch - PITCH * .36,
      gazeX: Math.max(-1, Math.min(1, GX)), gazeY: Math.max(-1, Math.min(1, GY)),
      eyes: {arc: 0, slit: 0, looks, lids: LIDS}
    }
  }
}
const pace = () => active?.reduced ? 5 : actor.lively() ? (active?.compact ? 30 : 60) : active?.quick || !active?.compact ? 30 : 20
window.showBot = (key, color, scene, reduced, compact, mount) => {
  actor.play(scene, reduced)
  const options = {
    definition: library[key], material: 'flat', depth: DEFAULT_DEPTH, renderer: 'canvas',
    color, state: acting, mood: 'neutral', reducedMotion: reduced, followPointer: false, maxFps: pace
  }
  const quick = scene.scores.some(score => score.ms < 1200)
  if (active?.key !== key || active?.mount !== mount) {
    window.stopBot()
    active = {key, compact, mount, reduced, quick}
    avatar = mountAvatar(slot, options)
  } else {
    Object.assign(active, {compact, reduced, quick})
    avatar.update(options)
  }
  return DEFAULT_DEPTH
}
window.stopBot = () => {
  avatar?.destroy()
  avatar = active = undefined
}
window.turnBot = (x, y, release) => actor.turn(x, y, release)
window.actBot = score => actor.gesture(score)
