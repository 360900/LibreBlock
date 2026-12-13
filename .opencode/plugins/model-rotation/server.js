// Moves sessions off a model that hit its usage limit: requests go to the next model in the rotation with quota left,
// and an interactive session where every model is out continues by itself once the first one resets.
// Limits are shared with util/cleanroom/dirtyroom.py through ~/.local/state/libreblock/limits.json.
import fs from "node:fs"
import os from "node:os"
import path from "node:path"

const ROTATION = [JSON.parse(fs.readFileSync(new URL("../../opencode.json", import.meta.url), "utf8")).model]
const LAST_RESORT = []
const LIMIT = /(hit|reached) your [^\n]*limit|usage limit|quota|credit balance/i
const LIMITS = path.join(process.env.XDG_STATE_HOME || path.join(os.homedir(), ".local/state"), "libreblock/limits.json")

const key = (m) => `${m.providerID}/${m.id}${m.variant && m.variant !== "default" ? `#${m.variant}` : ""}`
const ref = (k) => {
  const [model, variant] = k.split("#")
  const i = model.indexOf("/")
  return { providerID: model.slice(0, i), id: model.slice(i + 1), ...(variant ? { variant } : {}) }
}
const read = () => {
  try {
    return JSON.parse(fs.readFileSync(LIMITS, "utf8"))
  } catch {
    return {}
  }
}
const now = () => Date.now() / 1000
const free = (k, limits = read()) => (limits[k] || 0) <= now()

export function resetTime(message, at = new Date()) {
  let m
  if ((m = message.match(/resets at (\d{4}-\d\d-\d\dT[\d:.]+Z)/))) return Date.parse(m[1]) / 1000
  if ((m = message.match(/resets (\d{1,2})(?::(\d\d))?\s*([ap]m)/i))) {
    const t = new Date(at)
    t.setHours((+m[1] % 12) + (m[3].toLowerCase() === "pm" ? 12 : 0), +(m[2] || 0), 0, 0)
    if (t <= at) t.setDate(t.getDate() + 1)
    return t / 1000
  }
  if ((m = message.match(/resets in (?:(\d+)h)?\s*(?:(\d+)m)?\s*(?:(\d+)s)?/i)) && (m[1] || m[2] || m[3]))
    return at / 1000 + 3600 * (+m[1] || 0) + 60 * (+m[2] || 0) + (+m[3] || 0)
  return at / 1000 + 1800
}

function mark(k, reset) {
  fs.mkdirSync(path.dirname(LIMITS), { recursive: true })
  const limits = Object.fromEntries(Object.entries(read()).filter(([, r]) => r > now()))
  const temp = `${LIMITS}.${process.pid}`
  fs.writeFileSync(temp, JSON.stringify({ ...limits, [k]: Math.max(reset, now() + 60) }))
  fs.renameSync(temp, LIMITS)
}

// the requested model while it has quota, else the next rotation model after it with quota, else a last resort one
export function choose(requested, limits = read(), rotation = ROTATION, lastResort = LAST_RESORT) {
  if (!rotation.includes(requested) && !lastResort.includes(requested)) return requested
  if (free(requested, limits) && !lastResort.includes(requested)) return requested
  const start = Math.max(rotation.indexOf(requested), 0)
  const order = [...rotation.slice(start), ...rotation.slice(0, start), ...lastResort]
  return order.find((k) => free(k, limits)) ?? null
}

export default {
  id: "libreblock.model-rotation",
  async setup(ctx) {
    const rotation = ctx.options?.rotation ?? ROTATION, lastResort = ctx.options?.lastResort ?? LAST_RESORT // options: tests
    const pick = (k) => choose(k, read(), rotation, lastResort)
    const waiting = new Map() // interactive session: timer that continues it after a reset
    const interactive = async (sessionID) => {
      const session = await ctx.session.get({ sessionID }).catch(() => undefined)
      return session && !session.parentID && !session.time?.archived
    }
    const resume = (sessionID) => {
      if (waiting.has(sessionID)) return
      const limits = read()
      const at = Math.min(...[...rotation, ...lastResort].map((k) => limits[k] || 0))
      waiting.set(sessionID, setTimeout(async () => {
        waiting.delete(sessionID)
        await ctx.session.wait({ sessionID }).catch(() => {})
        await ctx.session.prompt({ sessionID, text: "Continue where you left off: every model was out of quota and one has reset." })
      }, Math.max(at - now(), 60) * 1000))
    }
    // opencode 2.5 can't move a session to another provider ("Model unavailable"): runners rerun those on the new model
    const next = (model) => {
      const picked = pick(key(model))
      return picked && ref(picked).providerID === model.providerID ? picked : null
    }
    await ctx.session.hook("experimental.model.resolve", (event) => {
      if (event.kind !== "primary") return
      const picked = next(event.model)
      if (picked && picked !== key(event.model)) event.model = ref(picked)
    })
    await ctx.session.hook("retry", async (event) => {
      if (!LIMIT.test(event.error.message || "")) return
      if (!rotation.includes(key(event.model)) && !lastResort.includes(key(event.model))) return
      mark(key(event.model), resetTime(event.error.message))
      if (next(event.model)) {
        event.decision = { retry: true, delay: 0 }
        return
      }
      event.decision = { retry: false } // fail, so agent runners can move on
      if (!pick(key(event.model)) && (await interactive(event.sessionID))) resume(event.sessionID)
    })
    return () => waiting.forEach(clearTimeout)
  },
}
