// Editor sources at DominikScholz/open-bot-avatar@e10afe49d46da8ffcc6545f5d6e8ba1de4ea8c5d (MIT).
import { examples, renderAvatarSvg, DEFAULT_DEPTH } from 'open-bot-avatar'
import { Resvg } from '@resvg/resvg-js'
import { build } from 'esbuild'
import { readFileSync, writeFileSync, readdirSync, mkdirSync } from 'node:fs'
import assert from 'node:assert/strict'
import extras from './definitions.json' with {type:'json'}

const gallery = readdirSync('gallery').filter(f=>f.endsWith('.json') && f !== 'colors.json')
  .map(f=>JSON.parse(readFileSync('gallery/'+f)))
const definitions = [...examples,...gallery,...extras]
const byId = Object.fromEntries(definitions.map(d=>[d.id,d]))
assert.equal(definitions.length,27)
assert.equal(DEFAULT_DEPTH,6)
const out = '../../common/src/main/assets/'
mkdirSync(out+'bots',{recursive:true})
// Stills stay white: Lume tints them with the theme color (BotStill), so upstream colors.json is unused.
// Same view and look target as apps/site/src/studio/outline.ts.
for (const def of definitions) {
  const svg=renderAvatarSvg(def,{ size:320, color: '#ffffff', time:0, reducedMotion:true,
    view:{ yaw:0.5,pitch:0.12 }, gaze:{x:0.7,y:-1} })
  writeFileSync(out+'bots/'+def.id+'.png',new Resvg(svg).render().asPng())
}

// The eyes of Lume's own engine (tools/motor/acting.js), one shape for each eye, and its frame rate.
const actingEyes = {
  name: 'acting-eyes',
  setup(builder) {
    const patch = (file, replacements) => builder.onLoad({filter: new RegExp(`open-bot-avatar/dist/${file}$`)}, ({path}) => {
      let source = readFileSync(path, 'utf8')
      for (const [original, replacement] of replacements) {
        assert.ok(source.includes(original), `Review ${file} after updating Open Bot Avatar: ${original}`)
        source = source.replace(original, replacement)
      }
      return {contents: source, resolveDir: path.slice(0, path.lastIndexOf('/'))}
    })
    patch('motion\\.js', [["slit: number(given.eyes?.slit, base.eyes.slit) };", "slit: number(given.eyes?.slit, base.eyes.slit), looks: given.eyes?.looks, lids: given.eyes?.lids };"]])
    patch('render\\.js', [["look: pose.eyes, plain };", "look: pose.eyes.looks ? { looks: pose.eyes.looks[i], lids: pose.eyes.lids, side: i ? 1 : -1 } : pose.eyes, plain: pose.eyes.looks ? null : plain };"]])
    patch('eyes\\.js', [
      ["import { HAPPY_ARC } from './validate.js';", `import { HAPPY_ARC } from './validate.js';\nimport { eyeOutline as actingOutline } from ${JSON.stringify(process.cwd() + '/../motor/acting.js')};`],
      ["export function eyeOutline(look, e) {", "export function eyeOutline(look, e) {\n    if (look.looks) return actingOutline(look.looks, look.side, e.w / 2, e.h / 2, look.lids).map(([x, y]) => [e.x + x, e.y + y]);"]
    ])
    patch('dom/mount\\.js', [['            return isHighRefresh() ? 1 / MAX_FPS : true;', '            if (opts.maxFps) return 1 / opts.maxFps();\n            return isHighRefresh() ? 1 / MAX_FPS : true;']])
  }
}
const {outputFiles} = await build({entryPoints:['engine.js'],bundle:true,
  define:{LUME_LIBRARY:JSON.stringify(byId)}, plugins:[actingEyes], target:'chrome75',format:'iife',minify:true,write:false})
const html = `<!doctype html><meta charset="utf-8">
<meta http-equiv="Content-Security-Policy" content="default-src 'none'; script-src 'unsafe-inline'; style-src 'unsafe-inline'">
<meta name="viewport" content="width=device-width, initial-scale=1">
<style>*{margin:0}html,body{width:100%;height:100%;overflow:hidden;background:transparent}
body{display:flex;align-items:center;justify-content:center}main{flex:none;position:relative;width:100vmin;height:100vmin;overflow:visible}</style>
<main></main><script>${outputFiles[0].text}</script>`
writeFileSync(out+'avatar.html',html)
console.log('Open Bot Avatar ·',definitions.length,'definitions · depth',DEFAULT_DEPTH,'·',html.length,'bytes')
