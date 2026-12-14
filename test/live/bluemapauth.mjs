// BlueMapAuth's bot test on a throwaway Paper 26.1.2 server with the real BlueMap, LuckPerms, Posse and WelcomeWagon,
// driven from the console, over HTTP and with mineflayer bots. Built in a temp folder on 127.0.0.1, never a copy of a
// real server, and deleted at the end, pass or fail.
//
// The people, all made up. The map shows a player only to someone who shares a circle with them, in game or away
// (K907), and a world's map only to someone with the world's permission whose home worlds include it.
//   Kid    in the "family" circle, whose home worlds are the overworld and its Nether. Has the overworld's and the
//          End's permission, so the End is the adult world home worlds keep the kid out of. Away unless the test says.
//   Mum    in the "family" circle; overworld only. In game.
//   Adult  in the "grownups" circle (unlimited); may enter the overworld and the End. In game, in the same world.
//   Guest  no circle (no-circle home worlds: the overworld); overworld only. In game, in the same world as everyone.
//
//   MK_TEST_JARS        folder with paper-26.1.2.jar, LuckPerms-Bukkit-*.jar, bluemap-*-paper.jar
//   MK_TEST_EULA        an eula.txt the owner already accepted. It's copied, never written.
//   MK_TEST_RUN         where the server is built. Must be under a temp folder.
//   MK_TEST_POSSE       a Posse jar with mayBeIn (Posse 0.13.0 or newer)
//   MK_TEST_OLD_POSSE   run with this older Posse jar (0.12.0, no mayBeIn) instead, to check it gives no maps and
//                       /bluemapauth status says Posse is too old
//   MK_TEST_VERSION     26.1.2 (default), 26.2 or 26.3: which paper-<version>.jar in MK_TEST_JARS to run
//   (26.2 and 26.3 also need ViaVersion-*.jar and ViaBackwards-*.jar in MK_TEST_JARS; the bots join as 1.21.11)
//   MK_TEST_PORT        the game port (default 25618)
//   MK_TEST_OLD_MAYOR   with MK_TEST_MISSING=1, also install this old Mayor jar, to prove it is ignored and the viewer
//                       still sees only themselves
//   MK_TEST_WELCOMEWAGON    a WelcomeWagon jar with the map hand-off (0.4 or newer)
//   MK_TEST_JAVA        a Java 25 to run Paper with
//   MK_TEST_MISSING=1   run without Posse and LuckPerms instead, to check every missing piece fails closed
//   MK_TEST_NO_POSSE=1  run without Posse but with LuckPerms, to check the without-posse settings: a fresh install
//                       shows nothing, an enabled map with without-posse unset lists no maps, and each choice the admin
//                       can make does what config.yml says, with and without Multiverse-Core (its plugins folder)
// Posse's jar is named so it sorts after BlueMapAuth's in the normal run and before it in the old-Posse run, to check
// paper-plugin.yml loads it first either way.
//   MK_TEST_PROXY=1     put a throwaway Caddy on 127.0.0.1 in front of the map, running the staged map site block
//                       (MK_TEST_CADDY_DRAFT, default ~/Minecraft/_tools/caddy/map-site.caddy.draft) over plain http
//   MK_TEST_CHROME      a Chrome or Chromium to also open BlueMap's own web app in, headless, as a signed-in viewer, to
//                       check the real app loads a map with query strings refused. Its profile lives in MK_TEST_RUN
//                       and is deleted; screenshots are left there (bluemapauth-chrome.png, -near.png, and -direct.png
//                       from BlueMap's own server for comparison), like the server log.
import { spawn } from 'node:child_process'
import { createHash, randomBytes } from 'node:crypto'
import { copyFileSync, existsSync, mkdirSync, readFileSync, readdirSync, rmSync, writeFileSync, appendFileSync } from 'node:fs'
import os from 'node:os'
import http from 'node:http'
import path from 'node:path'
import mineflayer from 'mineflayer'

const must = n => { const v = process.env[n]; if (!v) throw new Error('Set ' + n + ' (see the top of test/live/bluemapauth.mjs)'); return v }
const JAVA = process.env.MK_TEST_JAVA ?? 'java'
const MISSING = process.env.MK_TEST_MISSING === '1'
const NO_POSSE = process.env.MK_TEST_NO_POSSE === '1'
const WITH_POSSE = !MISSING && !NO_POSSE
const PROXY = process.env.MK_TEST_PROXY === '1'
const DRAFT = process.env.MK_TEST_CADDY_DRAFT ?? path.join(os.homedir(), 'Minecraft/_tools/caddy/map-site.caddy.draft')
const CHROME = process.env.MK_TEST_CHROME
const JARS = must('MK_TEST_JARS'), EULA = must('MK_TEST_EULA'), POSSE = must('MK_TEST_POSSE'), WELCOMEWAGON = must('MK_TEST_WELCOMEWAGON')
const RUN = path.resolve(must('MK_TEST_RUN'))
if (![os.tmpdir(), '/tmp', '/private/tmp', '/var/folders'].map(p => path.resolve(p)).some(t => RUN.startsWith(t + path.sep)))
  throw new Error('MK_TEST_RUN must be inside a temp folder, not ' + RUN)
if (!/^eula=true$/m.test(readFileSync(EULA, 'utf8'))) throw new Error('That eula.txt isn\'t accepted. Accepting it is the owner\'s call.')
const ROOT = new URL('../../', import.meta.url).pathname
const LIBS = path.join(ROOT, 'build/libs')
const MK = readdirSync(LIBS).filter(f => /^BlueMapAuth-[\d.]+\.jar$/.test(f))
if (MK.length !== 1) throw new Error('Run ./gradlew clean build first: expected one BlueMapAuth jar in build/libs')

const VERSION = process.env.MK_TEST_VERSION ?? '26.1.2'
const OLD_MAYOR = process.env.MK_TEST_OLD_MAYOR
const OLD_POSSE = process.env.MK_TEST_OLD_POSSE
const POSSE_JAR = OLD_POSSE ?? POSSE
const PORT = Number(process.env.MK_TEST_PORT ?? 25618), LK_WEB = 25692, MAP_WEB = 25694, BLUEMAP = 25695, CADDY = 25696
// Browsers reach the map through Caddy in proxy mode, straight otherwise.
const MAP_PORT = PROXY ? CADDY : MAP_WEB
const PLAY = 'https://play.example.test', MAP = 'https://map.example.test'
const COOKIE_NAME = '__Host-bluemapauth'
const sleep = ms => new Promise(r => setTimeout(r, ms))
const jar = re => { const f = readdirSync(JARS).find(n => re.test(n)); if (!f) throw new Error('No jar matching ' + re); return path.join(JARS, f) }

const results = []
function check(name, ok, detail = '') {
  results.push({ name, ok })
  console.log(`${ok ? 'PASS' : 'FAIL'}  ${name}${detail ? '  (' + detail + ')' : ''}`)
  return ok
}

/** The offline-mode uuid Paper gives a name. */
function offlineUuid(name) {
  const h = createHash('md5').update('OfflinePlayer:' + name).digest()
  h[6] = (h[6] & 0x0f) | 0x30; h[8] = (h[8] & 0x3f) | 0x80
  const x = h.toString('hex')
  return `${x.slice(0, 8)}-${x.slice(8, 12)}-${x.slice(12, 16)}-${x.slice(16, 20)}-${x.slice(20)}`
}
const KID = offlineUuid('Kid'), MUM = offlineUuid('Mum'), ADULT = offlineUuid('Adult'), GUEST = offlineUuid('Guest')
// WelcomeWagon 0.7.0 (K1165) ends the browser session of a player in game without welcomewagon.signin (default: op),
// so everyone gets it, as players on a real server with browser sign-in do.
const SIGNIN = [KID, MUM, ADULT, GUEST].map(u => [u, 'welcomewagon.signin'])

// --- the server ---

const dir = path.join(RUN, 'bluemapauth-' + VERSION)
rmSync(dir, { recursive: true, force: true })
for (const p of ['WelcomeWagon', 'LuckPerms', ...(WITH_POSSE ? ['Posse'] : []), 'BlueMapAuth', ...(MISSING && OLD_MAYOR ? ['Mayor'] : [])]) mkdirSync(path.join(dir, 'plugins', p), { recursive: true })
copyFileSync(jar(new RegExp('^paper-' + VERSION.replaceAll('.', '\\.') + '\\.jar$')), path.join(dir, 'paper.jar'))
// mineflayer speaks 26.1 and 1.21.11 only, so 26.2 and 26.3 get ViaVersion and ViaBackwards and a 1.21.11 bot.
if (VERSION !== '26.1.2') for (const re of [/^ViaVersion-.*\.jar$/, /^ViaBackwards-.*\.jar$/]) copyFileSync(jar(re), path.join(dir, 'plugins', jar(re).split('/').pop()))
copyFileSync(EULA, path.join(dir, 'eula.txt'))
if (!MISSING) copyFileSync(jar(/^LuckPerms-Bukkit-.*\.jar$/), path.join(dir, 'plugins/LuckPerms.jar'))
copyFileSync(jar(/^bluemap-.*-paper\.jar$/), path.join(dir, 'plugins/BlueMap.jar'))
const POSSE_FILE = OLD_POSSE ? 'AA-Posse.jar' : 'zz-Posse.jar'
if (WITH_POSSE) copyFileSync(POSSE_JAR, path.join(dir, 'plugins', POSSE_FILE))
if (MISSING && OLD_MAYOR) copyFileSync(OLD_MAYOR, path.join(dir, 'plugins/Mayor.jar'))
copyFileSync(WELCOMEWAGON, path.join(dir, 'plugins/WelcomeWagon.jar'))
copyFileSync(path.join(LIBS, MK[0]), path.join(dir, 'plugins/BlueMapAuth.jar'))
writeFileSync(path.join(dir, 'plugins/LuckPerms/config.yml'), 'server: global\nstorage-method: yaml\nwatch-files: false\n')
writeFileSync(path.join(dir, 'server.properties'), [
  'server-ip=127.0.0.1', `server-port=${PORT}`, 'online-mode=false', 'white-list=true', 'enforce-whitelist=true',
  'level-type=minecraft\\:flat', 'generate-structures=false', 'spawn-protection=0', 'enable-query=false', 'enable-rcon=false',
  'view-distance=4', 'simulation-distance=4', 'difficulty=peaceful', 'spawn-monsters=false', 'motd=BlueMapAuth test'].join('\n') + '\n')

/** A plugin's shipped config with some lines replaced; each must still be there, so a changed default is noticed. */
function configFrom(src, dest, pairs) {
  let t = readFileSync(src, 'utf8')
  for (const [a, b] of pairs) {
    if (!t.includes(a)) throw new Error(path.basename(dest) + ': the default config no longer has: ' + a)
    t = t.replace(a, b)
  }
  writeFileSync(dest, t)
}
const fromJar = async (j, file) => (await import('node:child_process')).execFileSync('unzip', ['-p', j, file], { encoding: 'utf8' })
writeFileSync(path.join(dir, 'lk.yml'), await fromJar(WELCOMEWAGON, 'config.yml'))
configFrom(path.join(dir, 'lk.yml'), path.join(dir, 'plugins/WelcomeWagon/config.yml'), [
  // WelcomeWagon 0.6 has three switches: the landing page, invites and browser sign-in (sessions), in that order.
  ['enabled: false', 'enabled: true'], ['enabled: false', 'enabled: true'], ['enabled: false', 'enabled: true'],
  ['port: 25680', 'port: ' + LK_WEB], ['public-url: ""', 'public-url: "' + PLAY + '"'],
  ['map-address: ""', 'map-address: "' + MAP + '"']])
writeFileSync(path.join(dir, 'hr.yml'), await fromJar(POSSE_JAR, 'config.yml'))
const POSSE_CONF = path.join(dir, 'plugins/Posse/config.yml')
/** Posse's config with the test's circles and home worlds; with none, no circles at all. */
function posseConfig(circles = true) {
  configFrom(path.join(dir, 'hr.yml'), POSSE_CONF, circles ? [['circles: []', 'circles:\n  - family\n  - grownups'],
    ['home-worlds: {}', 'home-worlds:\n  family:\n    worlds: [world, world_nether]\n  grownups:\n    unlimited: true\n  no-circle:\n    worlds: [world]'],
    ['lobby-world: ""', 'lobby-world: world']] : [])
}
if (WITH_POSSE) posseConfig()
const BMA_CONF = path.join(dir, 'plugins/BlueMapAuth/config.yml'), SHIPPED = path.join(ROOT, 'src/main/resources/config.yml')
/** The test's BlueMapAuth settings, with without-posse lines if given. */
const bmaConfig = (withoutPosse = []) => configFrom(SHIPPED, BMA_CONF, [...withoutPosse,
  ['enabled: false', 'enabled: true'], ['port: 8180', 'port: ' + MAP_WEB], ['public-url: ""', 'public-url: "' + MAP + '"'],
  ['bluemap-url: "http://127.0.0.1:8100"', 'bluemap-url: "http://127.0.0.1:' + BLUEMAP + '"'],
  ['sign-in-url: ""', 'sign-in-url: "' + PLAY + '"'], ['world-permission: "multiverse.access.{world}"', 'world-permission: "mktest.world.{world}"'],
  ['per-ip-per-10-minutes: 10', 'per-ip-per-10-minutes: 20']])
const unset = [], choose = (players, worlds) => [['players: ""', `players: "${players}"`], ['worlds: ""', `worlds: "${worlds}"`]]
// Without Posse, the first start is a fresh install: BlueMapAuth writes its own default config, untouched.
if (!NO_POSSE) bmaConfig(unset)
else rmSync(path.join(dir, 'plugins/BlueMapAuth'), { recursive: true, force: true })

const log = []
let proc, exited
async function start(done = /Done \(\d/) {
  const from = log.length
  proc = spawn(JAVA, ['-Xms1536M', '-Xmx1536M', '-Dterminal.jline=false', '-Dterminal.ansi=false', '-Dwelcomewagon.allowOfflineForTesting=true',
    '-jar', 'paper.jar', 'nogui'], { cwd: dir, stdio: ['pipe', 'pipe', 'pipe'] })
  exited = new Promise(r => proc.on('exit', r))
  process.on('exit', () => { if (proc.exitCode === null) proc.kill('SIGKILL') })
  const add = d => { for (const l of d.toString().split('\n')) if (l.trim()) log.push(l) }
  proc.stdout.on('data', add); proc.stderr.on('data', add)
  await waitFor(done, 300000, from)
  await sleep(1500)
}
async function waitFor(re, ms = 15000, from = 0) {
  const end = Date.now() + ms
  while (Date.now() < end) {
    const hit = log.slice(from).find(l => re.test(l))
    if (hit) return hit
    if (proc.exitCode !== null) throw new Error('Server exited while waiting for ' + re + ':\n  ' + log.slice(-5).join('\n  '))
    await sleep(50)
  }
  throw new Error('Timed out waiting for ' + re)
}
const send = c => proc.stdin.write(c + '\n')
async function stop() {
  send('stop')
  const done = await Promise.race([exited.then(() => true), sleep(90000).then(() => false)])
  if (!done) { proc.kill('SIGKILL'); await exited }
}

// --- bots and browsers ---

const bots = {}
async function bot(username) {
  const b = mineflayer.createBot({ host: '127.0.0.1', port: PORT, username, version: VERSION === '26.1.2' ? '26.1' : '1.21.11', auth: 'offline', viewDistance: 'tiny',
    hideErrors: true, physicsEnabled: false })
  b.on('error', () => {})
  if (VERSION !== '26.1.2') { // through ViaBackwards, position replies can get the bot kicked, so they're dropped
    const c = b._client, write = c.write.bind(c)
    c.write = (n, params) => { if (!['position', 'position_look', 'look', 'flying'].includes(n)) write(n, params) }
  }
  await new Promise((resolve, reject) => {
    b.once('spawn', resolve)
    b.once('kicked', r => reject(new Error(username + ' kicked: ' + (typeof r === 'string' ? r : JSON.stringify(r)))))
    b.once('end', r => reject(new Error(username + ' disconnected before spawning: ' + r)))
    setTimeout(() => reject(new Error(username + ' spawn timeout')), 60000)
  })
  await sleep(1000)
  bots[username] = b
  return b
}
async function leave(name) { bots[name]?.quit(); delete bots[name]; await sleep(1500) }

class Browser {
  jar = new Map()
  constructor(port) { this.port = port }
  async req(p, { method = 'GET', form, body, headers = {} } = {}) {
    const h = { ...headers }
    if (this.jar.size) h.cookie = [...this.jar].map(([k, v]) => k + '=' + v).join('; ')
    if (form) { body = new URLSearchParams(form).toString(); h['content-type'] = 'application/x-www-form-urlencoded' }
    const r = await fetch(`http://127.0.0.1:${this.port}${p}`, { method, headers: h, body, redirect: 'manual' })
    for (const sc of r.headers.getSetCookie()) {
      const [kv] = sc.split(';'); const i = kv.indexOf('=')
      const k = kv.slice(0, i), v = kv.slice(i + 1)
      if (!v || /Max-Age=0/.test(sc)) this.jar.delete(k); else this.jar.set(k, v)
    }
    return { status: r.status, headers: r.headers, body: await r.text() }
  }
  async csrf(p) {
    const r = await this.req(p)
    const m = /name="csrf" value="([^"]+)"/.exec(r.body)
    if (!m) throw new Error(`no form on ${p} (${r.status}): ${r.body.replace(/\s+/g, ' ').slice(0, 300)}`)
    return m[1]
  }
}

/** A GET sent exactly as written, with no URL clean-up (fetch would resolve dots and could re-encode). */
function rawGet(port, rawPath, cookieJar) {
  return new Promise((resolve, reject) => {
    const headers = cookieJar?.size ? { cookie: [...cookieJar].map(([k, v]) => k + '=' + v).join('; ') } : {}
    const req = http.request({ host: '127.0.0.1', port, path: rawPath, method: 'GET', headers }, res => {
      let body = ''; res.setEncoding('utf8'); res.on('data', d => { body += d }); res.on('end', () => resolve({ status: res.statusCode, body }))
    })
    req.on('error', reject); req.end()
  })
}

/** Proxy mode: the staged site block, its host swapped for a local http address and its upstream for this test's map. */
let caddy = null
async function startCaddy() {
  const draft = readFileSync(DRAFT, 'utf8')
  const start = draft.search(/^[^#\s][^\n]*\{\s*$/m)
  if (start < 0) throw new Error('no site block in ' + DRAFT)
  const end = draft.indexOf('\n}', start)
  const body = draft.slice(draft.indexOf('{', start) + 1, end)
  if (!/reverse_proxy 127\.0\.0\.1:8180/.test(body)) throw new Error('the draft no longer proxies 127.0.0.1:8180')
  const conf = `{\n\tadmin off\n\tauto_https off\n\tstorage file_system ${path.join(RUN, 'caddy-data')}\n}\nhttp://127.0.0.1:${CADDY} {${body.replace('127.0.0.1:8180', '127.0.0.1:' + MAP_WEB)}\n}\n`
  writeFileSync(path.join(RUN, 'Caddyfile'), conf)
  caddy = spawn('caddy', ['run', '--config', path.join(RUN, 'Caddyfile'), '--adapter', 'caddyfile'], { stdio: 'ignore' })
  for (let i = 0; i < 50; i++) { try { await rawGet(CADDY, '/'); return } catch { await sleep(200) } }
  throw new Error('Caddy did not start')
}

/** A WelcomeWagon session file as WelcomeWagon writes it, for a cookie the test made. Like having used an invite. */
function plantSession(uuid, name) {
  const cookie = randomBytes(32).toString('base64url')
  const now = Math.floor(Date.now() / 1000)
  const f = path.join(dir, 'plugins/WelcomeWagon/sessions', createHash('sha256').update(cookie).digest('hex') + '.json')
  mkdirSync(path.dirname(f), { recursive: true, mode: 0o700 })
  writeFileSync(f, JSON.stringify({ uuid, name, expires: now + 3600, since: now }) + '\n', { mode: 0o600 })
  return cookie
}

/** The whole hand-off as a browser does it: WelcomeWagon's welcome view, "Open the map", then the map's hand-off page. */
async function openMap(uuid, name) {
  const lk = new Browser(LK_WEB)
  lk.jar.set('welcomewagon_session', plantSession(uuid, name))
  const csrf = await lk.csrf('/')
  const r = await lk.req('/map', { method: 'POST', form: { csrf }, headers: { origin: PLAY } })
  const where = r.headers.get('location') ?? ''
  if (r.status !== 303 || !where.startsWith(MAP + '/handoff#')) throw new Error(name + ': Open the map gave ' + r.status + ' ' + where)
  const token = where.slice(where.indexOf('#') + 1)
  const map = new Browser(MAP_PORT)
  const h = await map.req('/handoff', { method: 'POST', body: 'token=' + token, headers: { origin: MAP, 'content-type': 'application/x-www-form-urlencoded' } })
  return { lk, map, token, status: h.status, setCookie: h.headers.get('set-cookie') ?? '' }
}

const mapsIn = s => { try { return JSON.parse(s).maps ?? [] } catch { return null } }
const playersIn = s => { try { return (JSON.parse(s).players ?? []).map(p => p.uuid) } catch { return null } }

/**
 * Without Posse and LuckPerms (MK_TEST_MISSING=1). Every missing piece answers no: without Posse nobody gets a map,
 * not even an operator in game, and nobody is shown but the viewer. Adult is an operator here, so has every world's
 * permission while in game.
 */
async function missingPieces() {
  send('op Adult')
  await sleep(1000)
  await bot('Mum'); await bot('Adult'); await bot('Guest')
  const kid = await openMap(KID, 'Kid')
  check('without LuckPerms or Posse, the hand-off still works', kid.status === 204, String(kid.status))
  const kidMaps = mapsIn((await kid.map.req('/settings.json')).body)
  check('an away kid gets no maps: there\'s no LuckPerms to read their permissions', Array.isArray(kidMaps) && kidMaps.length === 0, JSON.stringify(kidMaps))
  check('and no players either', (await kid.map.req('/maps/world/live/players.json')).status === 404)
  const adult = await openMap(ADULT, 'Adult')
  const adultMaps = mapsIn((await adult.map.req('/settings.json')).body)
  check('without Posse and with without-posse unset, even an operator in game gets no maps' + (OLD_MAYOR ? ', and an old Mayor jar on the server is ignored' : ''), Array.isArray(adultMaps) && adultMaps.length === 0, JSON.stringify(adultMaps))
  const status = log.length
  send('bluemapauth status')
  await sleep(800)
  const said = log.slice(status).join('\n')
  check('/bluemapauth status names what\'s missing and what that means', /LuckPerms: missing, so someone who isn't in game sees no maps/.test(said)
    && /Posse: not installed, so without-posse in config\.yml decides/.test(said) && /Without Posse: not set, so no maps are listed\. To open the map without Posse, set without-posse\.players/.test(said))
}

/** With Posse 0.12.0, which has no mayBeIn (MK_TEST_OLD_POSSE). Nobody gets a map, and the status says why. */
async function oldPosse() {
  const perms = [[ADULT, 'mktest.world.world'], [ADULT, 'mktest.world.world_the_end'], [ADULT, 'posse.circle.grownups'], [MUM, 'posse.circle.grownups'], ...SIGNIN]
  for (const [u, node] of perms) { send(`lp user ${u} permission set ${node} true`); await sleep(250) }
  await sleep(2000)
  await bot('Adult'); await bot('Mum')
  const adult = await openMap(ADULT, 'Adult')
  check('with Posse 0.12.0 the hand-off still works', adult.status === 204, String(adult.status))
  const maps = mapsIn((await adult.map.req('/settings.json')).body)
  check('but an adult in game with both worlds\' permission gets no maps', Array.isArray(maps) && maps.length === 0, JSON.stringify(maps))
  check('and no players', (await adult.map.req('/maps/world/live/players.json')).status === 404)
  const status = log.length
  send('bluemapauth status')
  await sleep(800)
  const said = log.slice(status).join('\n')
  check('/bluemapauth status says Posse is too old and what to do', /Posse: too old for the map \(it needs 0\.13\.0 or newer\), so no maps are listed/.test(said), said.split('\n').find(l => /Posse:/.test(l)))
}

/** Sends /bluemapauth status and returns what it said. */
async function status() {
  const at = log.length
  send('bluemapauth status')
  await sleep(800)
  return log.slice(at).join('\n')
}
/** Rewrites BlueMapAuth's config with these without-posse choices and reloads. */
async function reloadWith(lines) {
  bmaConfig(lines)
  const at = log.length
  send('bluemapauth reload')
  await waitFor(/BlueMapAuth reloaded/, 20000, at).catch(() => {})
  return log.slice(at).join('\n')
}

/**
 * Without Posse, with LuckPerms (MK_TEST_NO_POSSE=1). The admin decides who sees what in without-posse, and until they
 * do nothing is shown (owner, 2026-12-04). Kid, Mum and Guest have the overworld's permission; Adult the overworld's
 * and the End's. Kid stays away; the others are in game.
 */
async function withoutPosse(fresh, blueMaps) {
  check('a fresh install leaves BlueMapAuth\'s config exactly as shipped', fresh.untouched)
  check('and with that default config the map isn\'t served at all', fresh.port !== 200 && fresh.port !== 401, String(fresh.port))
  check('/bluemapauth status says it\'s off and how to turn it on', /Not serving the map/.test(fresh.said) && /It's off \(enabled: false in config\.yml\)/.test(fresh.said),
    fresh.said.split('\n').filter(l => /Not serving|It's off/.test(l)).join(' | ').replace(/^.*?INFO\]: /, ''))
  check('and how to choose who sees what without Posse', /Posse: not installed/.test(fresh.said) && /Without Posse: not set, so no maps are listed\. To open the map without Posse, set without-posse\.players \(self or everyone\) and without-posse\.worlds/.test(fresh.said))

  const perms = [[KID, 'mktest.world.world'], [MUM, 'mktest.world.world'], [GUEST, 'mktest.world.world'], [ADULT, 'mktest.world.world'], [ADULT, 'mktest.world.world_the_end'], ...SIGNIN]
  for (const [u, node] of perms) { send(`lp user ${u} permission set ${node} true`); await sleep(250) }
  await sleep(2000)
  await bot('Mum'); await bot('Adult'); await bot('Guest')

  // Enabled, without-posse still unset: the sign-in works, and nothing is shown.
  let said = await reloadWith(unset)
  check('enabled with without-posse unset, BlueMapAuth serves and warns that nothing is chosen', /Serving the map/.test(said) && /Without Posse: not set/.test(said))
  // A reload restarts the map server, which ends its sessions, so each step signs in again.
  let adult = await openMap(ADULT, 'Adult'), kid = await openMap(KID, 'Kid')
  const signIn = async () => { adult = await openMap(ADULT, 'Adult'); kid = await openMap(KID, 'Kid') }
  check('the hand-off works', adult.status === 204 && kid.status === 204, adult.status + ' ' + kid.status)
  let maps = mapsIn((await adult.map.req('/settings.json')).body)
  check('but an adult in game with both worlds\' permission gets no maps', Array.isArray(maps) && maps.length === 0, JSON.stringify(maps))
  check('and no players', (await adult.map.req('/maps/world/live/players.json')).status === 404)

  // self, auto, no Multiverse-Core: every map, only themselves.
  said = await reloadWith(choose('self', 'auto'))
  await signIn()
  check('opted in to self and auto, BlueMapAuth says what that means', /Without Posse: each viewer sees only themselves, and maps follow world-permission while Multiverse is installed/.test(said))
  maps = mapsIn((await kid.map.req('/settings.json')).body)
  check('without Multiverse-Core, auto skips the world check: the away kid gets every map', maps?.length === blueMaps.length, JSON.stringify(maps))
  const over = maps?.find(m => /world$|overworld/.test(m)) ?? maps?.[0]
  const adultMaps = mapsIn((await adult.map.req('/settings.json')).body)
  const end = adultMaps?.find(m => /end/.test(m))
  let seen = await seenBy(adult.map, over)
  check('players: self, so the adult in game sees only themselves', seen?.length === 1 && seen[0] === ADULT, JSON.stringify(seen))
  seen = await seenBy(kid.map, over)
  check('and the away kid sees no one, not even the adult in the same world', Array.isArray(seen) && seen.length === 0, JSON.stringify(seen))
  said = await status()
  check('/bluemapauth status says Multiverse-Core isn\'t installed and what that means', /Multiverse-Core: not installed, so every world's map is listed/.test(said))
  check('and says what a server with kids should use instead, without refusing', /On a server with kids, set without-posse\.players: self and without-posse\.worlds: permission, or install Posse/.test(said))

  // Multiverse-Core installed (its plugins folder, so it counts even if it didn't load): auto follows world-permission.
  const mv = path.join(dir, 'plugins/Multiverse-Core')
  mkdirSync(mv)
  await reloadWith(choose('self', 'auto'))
  await signIn()
  maps = mapsIn((await kid.map.req('/settings.json')).body)
  check('with Multiverse-Core installed, auto follows world-permission: the away kid (via LuckPerms) gets only the overworld', maps?.length === 1 && maps[0] === over, JSON.stringify(maps))
  check('and the End\'s map is a 404 for the kid', end && (await kid.map.req(`/maps/${end}/settings.json`)).status === 404)
  maps = mapsIn((await adult.map.req('/settings.json')).body)
  check('while the adult gets the overworld and the End', maps?.length === 2 && maps.includes(end), JSON.stringify(maps))
  said = await status()
  check('/bluemapauth status says Multiverse-Core is installed', /Multiverse-Core: installed, so maps follow world-permission/.test(said))
  rmSync(mv, { recursive: true, force: true })

  // permission: always follows world-permission, Multiverse or not.
  await reloadWith(choose('self', 'permission'))
  await signIn()
  maps = mapsIn((await kid.map.req('/settings.json')).body)
  check('worlds: permission follows world-permission without Multiverse-Core too', maps?.length === 1 && maps[0] === over, JSON.stringify(maps))

  // everyone: the admin's choice for an adults-only server.
  await reloadWith(choose('everyone', 'everyone'))
  await signIn()
  seen = await seenBy(kid.map, over)
  check('players: everyone, so the away kid sees every player on the map', [MUM, ADULT, GUEST].every(u => seen?.includes(u)), JSON.stringify(seen))
  maps = mapsIn((await kid.map.req('/settings.json')).body)
  check('and worlds: everyone lists every map', maps?.length === blueMaps.length, JSON.stringify(maps))

  // A value it doesn't know: refused, never guessed.
  said = await reloadWith(choose('all', 'auto'))
  check('a without-posse value it doesn\'t know stops the map and says which', /without-posse\.players is "all"/.test(said) && /didn't start/.test(said))
  check('and the map isn\'t served', await new Browser(MAP_PORT).req('/').then(r => r.status, () => 'no answer') !== 401)
}

/**
 * BlueMap's own web app as a signed-in browser loads it (K1300): its page, the files the page names, its language list
 * and a map's settings and textures, none with a query string, since BlueMapAuth refuses any. The live event stream is
 * refused, and BlueMap answers that by polling players.json. With MK_TEST_CHROME, the real app in a headless Chrome too.
 */
async function webApp(viewer, map) {
  const page = await viewer.map.req('/')
  // The files BlueMap's page loads from this site: every quoted ./assets/ name.
  const files = page.body.split('"').filter(s => s.startsWith('./assets/')).map(s => s.slice(1))
  check('a signed-in browser gets BlueMap\'s own page' + (PROXY ? ' through Caddy' : ''), page.status === 200 && /<title>BlueMap<\/title>/.test(page.body), String(page.status))
  const missing = []
  for (const p of [...files, '/lang/settings.conf', `/maps/${map}/settings.json`, `/maps/${map}/textures.json`]) {
    const r = await viewer.map.req(p)
    if (r.status !== 200) missing.push(p + ' ' + r.status)
  }
  check(`and every file the page names (${files.length}), its language list and the map's settings and textures, with no query string`, files.length >= 2 && missing.length === 0, missing.join(', '))
  const asked = await viewer.map.req('/settings.json?' + Date.now())
  check('a query string is still refused for a signed-in viewer', asked.status === 400, String(asked.status))
  const sse = await viewer.map.req(`/maps/${map}/live/sse`)
  check('and the live event stream is refused, so BlueMap polls players.json instead', sse.status === 404, String(sse.status))
  if (CHROME) await inChrome(viewer, map)
}

/** BlueMap's real web app in a headless Chrome, signed in with the viewer's cookie, every request to the map recorded. */
let chromeProc = null
async function inChrome(viewer, map) {
  const profile = path.join(RUN, 'chrome-profile')
  rmSync(profile, { recursive: true, force: true }); mkdirSync(profile)
  chromeProc = spawn(CHROME, ['--headless=new', '--remote-debugging-port=0', '--user-data-dir=' + profile, '--no-first-run',
    '--no-default-browser-check', '--disable-extensions', '--enable-unsafe-swiftshader', '--window-size=1280,800', 'about:blank'], { stdio: 'ignore' })
  const gone = new Promise(r => chromeProc.on('exit', r))
  let ws = null
  try {
    let port = null
    for (let i = 0; i < 150 && !port; i++) { try { port = readFileSync(path.join(profile, 'DevToolsActivePort'), 'utf8').split('\n')[0] } catch {} ; if (!port) await sleep(100) }
    if (!port) throw new Error('Chrome did not open its debugging port')
    const target = (await (await fetch(`http://127.0.0.1:${port}/json/list`)).json()).find(t => t.type === 'page')
    ws = new WebSocket(target.webSocketDebuggerUrl)
    await new Promise((ok, no) => { ws.onopen = ok; ws.onerror = no })
    let id = 0
    const waiting = new Map(), events = []
    ws.onmessage = e => { const m = JSON.parse(e.data); if (m.id && waiting.has(m.id)) { waiting.get(m.id)(m); waiting.delete(m.id) } else events.push(m) }
    const cdp = (method, params = {}) => new Promise(r => { const i = ++id; waiting.set(i, r); ws.send(JSON.stringify({ id: i, method, params })) })
    await cdp('Network.enable'); await cdp('Runtime.enable'); await cdp('Page.enable')
    const origin = `http://127.0.0.1:${MAP_PORT}`
    const cookie = viewer.map.jar.get(COOKIE_NAME)
    const set = await cdp('Network.setCookie', { name: COOKIE_NAME, value: cookie ?? '', url: origin + '/', path: '/', secure: true, httpOnly: true, sameSite: 'Strict' })
    check('Chrome takes the __Host- cookie for the map on 127.0.0.1', !!cookie && set.result?.success !== false && !set.error, JSON.stringify(set.error ?? set.result))
    await cdp('Page.navigate', { url: origin + '/' })
    const state = 'JSON.stringify({ canvas: !!document.querySelector("canvas"), map: window.bluemap?.mapViewer?.map?.data?.id ?? null, loaded: !!window.bluemap?.mapViewer?.map?.isLoaded })'
    let seen = {}
    for (let i = 0; i < 60 && !seen.loaded; i++) {
      await sleep(1000)
      try { seen = JSON.parse((await cdp('Runtime.evaluate', { expression: state, returnByValue: true })).result?.result?.value ?? '{}') } catch {}
    }
    await sleep(8000) // a few seconds for tiles and two player polls
    const shot = await cdp('Page.captureScreenshot', { format: 'png' })
    if (shot.result?.data) writeFileSync(path.join(RUN, 'bluemapauth-chrome.png'), Buffer.from(shot.result.data, 'base64'))
    // The made-up world is small, so a second picture from close up, where its few rendered tiles fill the view.
    await cdp('Runtime.evaluate', { expression: 'if (window.bluemap) bluemap.mapViewer.controlsManager.distance = 80' })
    await sleep(8000)
    const near = await cdp('Page.captureScreenshot', { format: 'png' })
    if (near.result?.data) writeFileSync(path.join(RUN, 'bluemapauth-chrome-near.png'), Buffer.from(near.result.data, 'base64'))
    const gl = await cdp('Runtime.evaluate', { expression: '!!document.createElement("canvas").getContext("webgl2")', returnByValue: true })
    console.log('NOTE  Chrome has WebGL 2: ' + gl.result?.result?.value)
    const sent = events.filter(m => m.method === 'Network.requestWillBeSent').map(m => m.params.request.url).filter(u => u.startsWith(origin + '/'))
    const answers = new Map(events.filter(m => m.method === 'Network.responseReceived' && m.params.response.url.startsWith(origin + '/'))
      .map(m => [m.params.response.url.slice(origin.length), m.params.response.status]))
    check('in Chrome, BlueMap\'s app loads a map through ' + (PROXY ? 'Caddy' : 'BlueMapAuth'), seen.canvas && !!seen.map && seen.loaded, JSON.stringify(seen))
    const withQuery = sent.filter(u => u.includes('?'))
    check(`and none of its ${sent.length} requests to the map has a query string`, sent.length > 0 && withQuery.length === 0, withQuery.slice(0, 5).join(', '))
    const refused = [...answers].filter(([p, s]) => s === 400 || s === 401 || s >= 500)
    check('and none is refused as a bad request, signed out or failed', refused.length === 0, refused.slice(0, 5).map(([p, s]) => p + ' ' + s).join(', '))
    const tiles = [...answers].filter(([p]) => /\/tiles\//.test(p))
    const shown = seen.map ?? map
    const players = [...answers].filter(([p]) => p === `/maps/${shown}/live/players.json`)
    console.log(`NOTE  Chrome: ${sent.length} requests to the map, ${tiles.filter(([, s]) => s === 200).length} of ${tiles.length} tiles answered 200, players.json polled ${events.filter(m => m.method === 'Network.requestWillBeSent' && m.params.request.url === origin + `/maps/${shown}/live/players.json`).length} times (last ${players.at(-1)?.[1]}), live/sse ${answers.get(`/maps/${shown}/live/sse`) ?? 'not asked'}`)
    const errors = events.filter(m => m.method === 'Runtime.consoleAPICalled' && m.params.type === 'error').map(m => m.params.args.map(a => a.value ?? a.description ?? '').join(' '))
    if (errors.length) console.log('NOTE  Chrome console errors:\n  ' + errors.slice(0, 8).join('\n  '))
    // For comparison only: BlueMap's own server (this machine only, no sign-in) in the same Chrome, from close up. If this
    // picture is as empty as the one through BlueMapAuth, the empty terrain is the made-up world or headless Chrome.
    await cdp('Page.navigate', { url: `http://127.0.0.1:${BLUEMAP}/` })
    for (let i = 0; i < 30; i++) { await sleep(1000); if ((await cdp('Runtime.evaluate', { expression: '!!window.bluemap?.mapViewer?.map?.isLoaded', returnByValue: true })).result?.result?.value) break }
    await cdp('Runtime.evaluate', { expression: 'if (window.bluemap) bluemap.mapViewer.controlsManager.distance = 80' })
    await sleep(8000)
    const direct = await cdp('Page.captureScreenshot', { format: 'png' })
    if (direct.result?.data) writeFileSync(path.join(RUN, 'bluemapauth-chrome-direct.png'), Buffer.from(direct.result.data, 'base64'))
  } finally {
    try { ws?.close() } catch {}
    if (chromeProc.exitCode === null) chromeProc.kill()
    await Promise.race([gone, sleep(10000)])
    if (chromeProc.exitCode === null && chromeProc.signalCode === null) { chromeProc.kill('SIGKILL'); await gone }
    rmSync(profile, { recursive: true, force: true })
  }
}

/** Players listed on a map for a viewer's browser, after the once-a-second snapshot has caught up. */
async function seenBy(browser, map) {
  await sleep(2500)
  return playersIn((await browser.req(`/maps/${map}/live/players.json`)).body)
}

// --- the run ---

let crashed = null
try {
  // First start: BlueMap writes its configs and Paper the worlds. Then BlueMap may download the client's resources, on
  // its own web port, bound to this machine only.
  await start()
  let fresh = null
  if (NO_POSSE) {
    const untouched = readFileSync(BMA_CONF, 'utf8') === readFileSync(SHIPPED, 'utf8')
    const port = await new Browser(MAP_PORT).req('/').then(r => r.status, () => 'no answer')
    fresh = { untouched, port, said: await status() }
    bmaConfig(unset) // the admin turns the map on, still without choosing anything for without-posse
  }
  if (WITH_POSSE) {
    const order = n => log.findIndex(l => new RegExp('Enabling ' + n + ' v').test(l))
    check('Paper reports no load-order loop', !log.some(l => /circular|cyclic|dependency cycle/i.test(l)), log.find(l => /circular|cyclic|dependency cycle/i.test(l)) ?? '')
    check(`Posse (as ${POSSE_FILE}) is enabled before BlueMapAuth, whichever way the jars sort`, order('Posse') >= 0 && order('Posse') < order('BlueMapAuth'), order('Posse') + ' < ' + order('BlueMapAuth'))
  }
  await stop()
  const bm = path.join(dir, 'plugins/BlueMap')
  configFrom(path.join(bm, 'core.conf'), path.join(bm, 'core.conf'), [['accept-download: false', 'accept-download: true']])
  const web = readFileSync(path.join(bm, 'webserver.conf'), 'utf8').replace(/^port: .*$/m, 'port: ' + BLUEMAP)
  writeFileSync(path.join(bm, 'webserver.conf'), web + '\nip: "127.0.0.1"\n')

  await start()
  // BlueMap loads its maps after Paper says Done; wait until its web server lists them.
  let blueMaps = null
  for (let i = 0; i < 180 && !(blueMaps?.length >= 3); i++) {
    try { blueMaps = mapsIn(await (await fetch(`http://127.0.0.1:${BLUEMAP}/settings.json`)).text()) } catch {}
    await sleep(1000)
  }
  check('BlueMap lists the three dimensions\' maps', blueMaps?.length >= 3, JSON.stringify(blueMaps))
  send('bluemapauth reload')
  await waitFor(/Serving the map on 127\.0\.0\.1:\d+ .* [1-9]\d* map\(s\) known/, 20000, log.length - 1).catch(() => {})
  const serving = log.filter(l => /Serving the map/.test(l)).pop() ?? ''
  check('BlueMapAuth serves the map, bound to this machine, and knows BlueMap\'s maps', /127\.0\.0\.1:25694 .* [3-9] map\(s\) known/.test(serving), serving.replace(/^.*Serving/, 'Serving'))

  if (PROXY) { await startCaddy(); check('the staged map site block runs in a throwaway Caddy in front of the map', true) }
  for (const n of ['Kid', 'Mum', 'Adult', 'Guest']) send('whitelist add ' + n)
  if (MISSING) { await missingPieces(); throw 'done' }
  if (NO_POSSE) { await withoutPosse(fresh, blueMaps); throw 'done' }
  if (OLD_POSSE) { await oldPosse(); throw 'done' }
  const perms = [[KID, 'posse.circle.family'], [MUM, 'posse.circle.family'], [ADULT, 'posse.circle.grownups'],
    [KID, 'mktest.world.world'], [MUM, 'mktest.world.world'], [GUEST, 'mktest.world.world'],
    [ADULT, 'mktest.world.world'], [ADULT, 'mktest.world.world_the_end'], [KID, 'mktest.world.world_the_end'], ...SIGNIN]
  for (const [u, node] of perms) { send(`lp user ${u} permission set ${node} true`); await sleep(250) }
  await sleep(2000)

  // Which BlueMap map shows which world: ask as the adult, who may see two of them.
  await bot('Mum'); await bot('Adult'); await bot('Guest')

  // --- 1. a visitor who isn't signed in gets nothing ---
  const stranger = new Browser(MAP_PORT)
  const home = await stranger.req('/')
  check('a visitor who isn\'t signed in gets the sign-in page, not the map', home.status === 401 && /Sign in to see the map/.test(home.body) && !/BlueMap/.test(home.body))
  let leaked = false
  for (const p of ['/settings.json', ...blueMaps.map(m => `/maps/${m}/live/players.json`), ...blueMaps.map(m => `/maps/${m}/settings.json`)]) {
    const r = await stranger.req(p)
    if (r.status !== 401 || /uuid|"maps"|hires/.test(r.body)) leaked = true
  }
  check('nor the map list, a map\'s settings or its players', !leaked)

  // --- 2. an away kid: the hand-off, then only their world and their circle (D54) ---
  const kid = await openMap(KID, 'Kid')
  check('the hand-off signs the kid\'s browser in to the map', kid.status === 204, String(kid.status))
  check('with a host-only, HttpOnly, Secure, Strict cookie', /^__Host-bluemapauth=/.test(kid.setCookie) && /HttpOnly/.test(kid.setCookie)
    && /Secure/.test(kid.setCookie) && /SameSite=Strict/.test(kid.setCookie) && !/domain=/i.test(kid.setCookie), kid.setCookie.replace(/=[^;]+/, '=…'))
  const again = await new Browser(MAP_PORT).req('/handoff', { method: 'POST', body: 'token=' + kid.token, headers: { origin: MAP, 'content-type': 'application/x-www-form-urlencoded' } })
  check('the same hand-off link doesn\'t work twice', again.status === 403, String(again.status))

  const adult = await openMap(ADULT, 'Adult')
  const adultMaps = mapsIn((await adult.map.req('/settings.json')).body)
  const kidMaps = mapsIn((await kid.map.req('/settings.json')).body)
  const endMaps = adultMaps.filter(m => !kidMaps.includes(m))
  check('the adult sees the overworld\'s and the End\'s maps', adultMaps.length === 2 && endMaps.length === 1, JSON.stringify(adultMaps))
  check('the kid sees only the overworld\'s map, though they also have the End\'s permission', kidMaps.length === 1 && adultMaps.includes(kidMaps[0]), JSON.stringify(kidMaps))
  const over = kidMaps[0], end = endMaps[0]

  let endLeak = []
  for (const p of [`/maps/${end}/settings.json`, `/maps/${end}/live/players.json`, `/maps/${end}/live/markers.json`, `/maps/${end}/textures.json`]) {
    const r = await kid.map.req(p)
    if (r.status !== 404) endLeak.push(p + ' ' + r.status)
  }
  check('the kid has the End\'s permission but their home worlds leave it out, so its map isn\'t there at all (404)', endLeak.length === 0, endLeak.join(', '))
  check('while the adult gets it', (await adult.map.req(`/maps/${end}/settings.json`)).status === 200)

  // --- 2b. BlueMap's real web app loads for a signed-in viewer, with query strings refused (K1300) ---
  await webApp(adult, over)

  // K70 security review, 2026-11-24: encoded, dot and capitalised paths, the live event stream and markers, sent
  // exactly as written. BlueMap itself would decode and normalise these, so BlueMapAuth must refuse them first.
  const variants = [`/%6Daps/${end}/settings.json`, `/m%61ps/${end}/live/players.json`, `/maps/${over}/live/player%73.json`,
    `/./maps/${end}/settings.json`, `/maps/./${end}/settings.json`, `/maps/${over}/../${end}/settings.json`,
    `/Maps/${end}/settings.json`, `/MAPS/${end}/live/players.json`, `/maps//${end}/settings.json`,
    `/maps/${over}/live/sse`, `/maps/${end}/live/sse`, `/maps/${end}/live/markers.json`,
    `/maps/${over}/Live/players.json`, `/maps/${over}/LIVE/sse`, `/maps/${over}/assets/playerheads/${ADULT}.png`]
  const through = []
  for (const p of variants) {
    const r = await rawGet(MAP_PORT, p, kid.map.jar)
    if (!(r.status === 400 || r.status === 404) || /hires|"uuid"|lowres|"players"/.test(r.body)) through.push(`${p} ${r.status}`)
  }
  check(`none of ${variants.length} encoded, dot, capitalised or live-stream paths reach the End's map or live data for the kid`, through.length === 0, through.join(', '))
  const markers = await kid.map.req(`/maps/${over}/live/markers.json`)
  check('live markers are never passed on, even for the kid\'s own map', markers.status === 200 && markers.body === '{}', markers.body.slice(0, 80))

  const awayKid = playersIn((await kid.map.req(`/maps/${over}/live/players.json`)).body)
  check('an away kid sees Mum, who shares their circle', awayKid?.includes(MUM), JSON.stringify(awayKid))
  check('and not the adult or the guest, though they\'re in the same world (D54)', !awayKid?.includes(ADULT) && !awayKid?.includes(GUEST))

  // --- 3. in game, the same rule: a shared circle only (K907) ---
  const inGameAdult = await seenBy(adult.map, over)
  check('an adult in game sees only themselves: nobody else is in their circle', inGameAdult?.length === 1 && inGameAdult[0] === ADULT, JSON.stringify(inGameAdult))
  await bot('Kid')
  const inGameKid = await seenBy(kid.map, over)
  check('the kid in game sees Mum and themselves', inGameKid?.includes(MUM) && inGameKid?.includes(KID), JSON.stringify(inGameKid))
  check('and never the adult or the guest from another circle, though they\'re in the same world', !inGameKid?.includes(ADULT) && !inGameKid?.includes(GUEST))
  const adultNow = await seenBy(adult.map, over)
  check('nor does the adult see the kid in game', adultNow && !adultNow.includes(KID), JSON.stringify(adultNow))

  // --- 3b. no circles set up: everyone sees only themselves ---
  posseConfig(false)
  send('posse reload')
  const noCircles = await seenBy(kid.map, over)
  check('with no circles, the kid in game sees only themselves', noCircles?.length === 1 && noCircles[0] === KID, JSON.stringify(noCircles))
  const noCirclesAdult = await seenBy(adult.map, over)
  check('and the adult only themselves', noCirclesAdult?.length === 1 && noCirclesAdult[0] === ADULT, JSON.stringify(noCirclesAdult))
  posseConfig()
  send('posse reload')
  const circlesBack = await seenBy(kid.map, over)
  check('with the circles back, the kid sees Mum again', circlesBack?.includes(MUM), JSON.stringify(circlesBack))
  await leave('Kid')
  const awayAgain = await seenBy(kid.map, over)
  check('back out of the game, still only the circle', awayAgain?.includes(MUM) && !awayAgain?.includes(ADULT) && !awayAgain?.includes(GUEST), JSON.stringify(awayAgain))

  // --- 4. losing the circle, or the world, reaches the map ---
  send(`lp user ${KID} permission unset posse.circle.family`)
  await sleep(31000) // LuckPerms answers for an away player are kept for 30 seconds
  const noCircle = playersIn((await kid.map.req(`/maps/${over}/live/players.json`)).body)
  check('out of the circle, an away kid sees no one else', noCircle && !noCircle.includes(MUM) && !noCircle.includes(ADULT), JSON.stringify(noCircle))
  send(`lp user ${KID} permission unset mktest.world.world`)
  await sleep(31000)
  const noWorld = mapsIn((await kid.map.req('/settings.json')).body)
  check('without the world\'s permission, its map is gone from the kid\'s list', Array.isArray(noWorld) && noWorld.length === 0, JSON.stringify(noWorld))
  check('and its players too', (await kid.map.req(`/maps/${over}/live/players.json`)).status === 404)

  // --- 5. signing out of WelcomeWagon ends the map ---
  const out = await adult.lk.req('/signout', { method: 'POST', form: { csrf: await adult.lk.csrf('/') }, headers: { origin: PLAY } })
  check('the adult signs out on the invite page', out.status === 303, String(out.status))
  await sleep(31000)
  check('and within 30 seconds the map signs them out too', (await adult.map.req('/settings.json')).status === 401)
  // Taken off the whitelist: WelcomeWagon ends their sessions, so the map ends within 30 seconds; and even a session
  // planted afterwards (which WelcomeWagon would never issue) can't be handed to the map.
  const mum = await openMap(MUM, 'Mum')
  check('Mum, on the whitelist, opens the map', mum.status === 204 && (await mum.map.req('/settings.json')).status === 200, String(mum.status))
  send('whitelist remove Mum')
  await sleep(31000)
  check('taken off the whitelist, her map session ends within 30 seconds', (await mum.map.req('/settings.json')).status === 401)
  const planted = await openMap(MUM, 'Mum').catch(e => ({ status: 'refused before the hand-off' }))
  check('and she can\'t open the map again, even with a session planted on disk', planted.status !== 204, String(planted.status))

  // --- 6. BlueMap's own server stays on this machine, or the map isn't served (K907) ---
  const bound = readFileSync(path.join(bm, 'webserver.conf'), 'utf8')
  check('BlueMap\'s web server is set to 127.0.0.1 only', /\nip: "127\.0\.0\.1"\s*$/.test(bound))
  // Written only, never loaded into BlueMap: the test never opens BlueMap to the network.
  writeFileSync(path.join(bm, 'webserver.conf'), bound + 'ip: "0.0.0.0"\n')
  let at = log.length
  send('bluemapauth reload')
  await sleep(1500)
  send('bluemapauth status')
  await sleep(800)
  let said = log.slice(at).join('\n')
  check('set to every address, BlueMapAuth refuses to serve and says why', /Not serving the map/.test(said) && /listens on every address, so anyone could skip the sign-in/.test(said),
    said.split('\n').filter(l => /Not serving|listens on/.test(l)).join(' | ').replace(/^.*?INFO\]: /, ''))
  const refused = await new Browser(MAP_PORT).req('/').then(r => r.status, () => 'no answer')
  check('and the map port no longer answers with the map', refused !== 200 && refused !== 401, String(refused))
  writeFileSync(path.join(bm, 'webserver.conf'), bound)
  at = log.length
  send('bluemapauth reload')
  await waitFor(/Serving the map on 127\.0\.0\.1/, 20000, at).catch(() => {})
  check('back on 127.0.0.1, a reload serves the map again', log.slice(at).some(l => /Serving the map on 127\.0\.0\.1/.test(l)))

  // --- 7. Posse paused (its config broken at startup): no maps, and nobody but the viewer ---
  for (const n of Object.keys(bots)) await leave(n)
  await stop()
  writeFileSync(POSSE_CONF, 'circles: [family\n  this isn\'t yaml: [\n')
  await start()
  // As at the first start: wait until BlueMap lists its maps, then reload, so no maps below means refused, not unknown.
  for (let i = 0, n = 0; i < 180 && n < 3; i++) { try { n = mapsIn(await (await fetch(`http://127.0.0.1:${BLUEMAP}/settings.json`)).text())?.length ?? 0 } catch {} ; await sleep(1000) }
  at = log.length
  send('bluemapauth reload')
  await waitFor(/Serving the map on 127\.0\.0\.1:\d+ .* [1-9]\d* map\(s\) known/, 20000, at).catch(() => {})
  check('with Posse paused, BlueMapAuth still serves and knows BlueMap\'s maps', log.slice(at).some(l => /[1-9]\d* map\(s\) known/.test(l)))
  const pausedAdult = await openMap(ADULT, 'Adult')
  const pausedMaps = mapsIn((await pausedAdult.map.req('/settings.json')).body)
  check('with Posse paused, an adult with both worlds\' permission gets no maps', pausedAdult.status === 204 && Array.isArray(pausedMaps) && pausedMaps.length === 0, pausedAdult.status + ' ' + JSON.stringify(pausedMaps))
  check('and no players', (await pausedAdult.map.req(`/maps/${over}/live/players.json`)).status === 404)
  at = log.length
  send('bluemapauth status')
  await sleep(800)
  said = log.slice(at).join('\n')
  check('/bluemapauth status says Posse is paused or not running', /Posse: (paused|installed but not running), so no maps are listed/.test(said), said.split('\n').find(l => /Posse:/.test(l)))
} catch (e) {
  if (e === 'done') e = null
  crashed = e
  if (e)
  console.log('CRASHED  ' + (e.stack ?? e))
} finally {
  for (const n of Object.keys(bots)) bots[n].quit()
  if (caddy && caddy.exitCode === null) caddy.kill()
  if (chromeProc && chromeProc.exitCode === null) chromeProc.kill('SIGKILL')
  rmSync(path.join(RUN, 'chrome-profile'), { recursive: true, force: true })
  if (proc && proc.exitCode === null) await stop().catch(() => proc.kill('SIGKILL'))
  const problems = log.filter(l => /BlueMapAuth|bluemapauth/.test(l) && /WARN|ERROR|SEVERE|Exception/.test(l))
  if (problems.length) console.log('BlueMapAuth log lines worth a look:\n  ' + problems.slice(0, 10).join('\n  '))
  writeFileSync(path.join(RUN, 'bluemapauth-server.log'), log.join('\n') + '\n')
  rmSync(dir, { recursive: true, force: true })
  rmSync(path.join(RUN, 'Caddyfile'), { force: true }); rmSync(path.join(RUN, 'caddy-data'), { recursive: true, force: true })
}
const failed = results.filter(r => !r.ok).length
console.log(`SUMMARY  ${results.length - failed}/${results.length} passed${crashed ? ', CRASHED' : ''}. Server deleted; log in ${path.join(RUN, 'bluemapauth-server.log')}`)
process.exit(failed || crashed ? 1 : 0)
