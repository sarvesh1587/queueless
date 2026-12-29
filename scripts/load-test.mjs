// Sends the mix of requests of a busy morning to a running stack and reports how long the answers take.
// It works in the sample hospital, so start the stack with SAMPLE_DATA_PASSWORD set, during opening hours.
//
//   BASE_URL=http://localhost:3000 SAMPLE_DATA_PASSWORD=... node scripts/load-test.mjs [requests per second] [seconds]
//
// Requests start on a fixed clock whether or not earlier ones have ended, so a slow server cannot hide by slowing us down.

const base = (process.env.BASE_URL ?? 'http://localhost:3000') + '/api/v1'
const rate = Number(process.argv[2] ?? 100)
const seconds = Number(process.argv[3] ?? 60)
const target = 300

async function signIn(name) {
  const cookies = new Map()
  const send = async (method, path, body) => {
    const response = await fetch(base + path, {
      method,
      headers: {
        Cookie: [...cookies].map(([key, value]) => `${key}=${value}`).join('; '),
        'X-XSRF-TOKEN': cookies.get('XSRF-TOKEN') ?? '',
        ...(method === 'POST' && { 'Content-Type': 'application/json', 'Idempotency-Key': crypto.randomUUID() }),
      },
      body: body && JSON.stringify(body),
    })
    for (const line of response.headers.getSetCookie()) {
      const [pair] = line.split(';')
      cookies.set(pair.slice(0, pair.indexOf('=')), pair.slice(pair.indexOf('=') + 1))
    }
    const content = await response.text()
    return { status: response.status, body: content ? JSON.parse(content) : undefined }
  }
  await send('GET', '/auth/csrf')
  const { status } = await send('POST', '/auth/login', {
    email: `${name}@sample.queueless.local`,
    password: process.env.SAMPLE_DATA_PASSWORD,
  })
  if (status !== 204 && status !== 200) throw new Error(`${name} cannot sign in: ${status}`)
  return send
}

const [reception, patient, admin] = [await signIn('reception'), await signIn('patient'), await signIn('admin')]
const branch = (await reception('GET', '/branches')).body[0]
const queues = (await reception('GET', `/queues/live?branchId=${branch.id}`)).body
// People who hold a token already would rightly be refused a second one in the same queue.
const waiting = new Set(queues.flatMap((queue) => queue.tokens.map((token) => token.patientId)))
const found = await Promise.all(['de', 'na', 'pa', 're', 'ra', 'jo', 'kh'].map((start) => reception('GET', `/patients?query=${start}&size=100`)))
const people = found.flatMap((page) => page.body.items).filter((one) => !waiting.has(one.id))
let turn = 0
const pick = (list) => list[Math.floor(Math.random() * list.length)]
const day = (offset) => new Date(Date.now() + offset * 86_400_000).toISOString().slice(0, 10)
const visitType = (await reception('GET', '/consultation-types')).body[0]
const doctor = (await reception('GET', '/doctors')).body.find((one) => one.departmentId === visitType.departmentId)

/** A token is given and cancelled again, so that the queues keep their length during the test. */
async function walkIn() {
  const token = await reception('POST', `/queues/${pick(queues).queueId}/tokens`, {
    patientId: people[turn++ % people.length].id,
    urgency: 'ROUTINE',
  })
  if (token.status === 201) void timed('cancel token', () => reception('POST', `/tokens/${token.body.id}/cancel`, {}))
  return token
}

const mix = [
  [40, 'own token', () => patient('GET', '/me/tokens')],
  [25, 'live board', () => reception('GET', `/queues/live?branchId=${branch.id}`)],
  [10, 'free times', () => patient('GET', `/slots?doctorId=${doctor.id}&consultationTypeId=${visitType.id}&date=${day(2)}`)],
  [10, 'find patient', () => reception('GET', `/patients?query=${pick(people).fullName.slice(0, 4)}&size=8`)],
  [10, 'walk-in token', walkIn],
  [3, 'appointments', () => reception('GET', `/appointments?branchId=${branch.id}&date=${day(0)}`)],
  [2, 'report, 30 days', () => admin('GET', `/analytics/report?from=${day(-29)}&to=${day(0)}`)],
]

const results = []
let measuring = false

async function timed(name, run) {
  const from = performance.now()
  const counted = measuring
  const status = await run().then(
    (reply) => reply.status,
    () => 0,
  )
  if (counted) results.push({ name, status, took: performance.now() - from })
}

function next() {
  let point = Math.random() * 100
  const [, name, run] = mix.find(([share]) => (point -= share) < 0) ?? mix[0]
  return timed(name, run)
}

// Java compiles the busy code while it runs, so the first seconds after a start say little.
const warmUp = 15
const running = new Set()
const start = performance.now()
for (let sent = 0; sent < rate * (warmUp + seconds); sent++) {
  const due = start + (sent * 1000) / rate
  const wait = due - performance.now()
  if (wait > 0) await new Promise((resolve) => setTimeout(resolve, wait))
  measuring = sent >= rate * warmUp
  const one = next().finally(() => running.delete(one))
  running.add(one)
}
await Promise.all(running)

const percentile = (list, part) => list[Math.min(list.length - 1, Math.floor(list.length * part))]
function line(name, list) {
  const took = list.map((one) => one.took).sort((a, b) => a - b)
  const failed = list.filter((one) => one.status === 0 || one.status >= 400).length
  const ms = [0.5, 0.95, 0.99, 1].map((part) => `${percentile(took, part).toFixed(0).padStart(6)}`)
  console.log(`${name.padEnd(18)}${String(list.length).padStart(7)}${String(failed).padStart(8)}${ms.join('')}`)
  return { failed, p95: percentile(took, 0.95) }
}
console.log(`${rate} requests per second for ${seconds} seconds, times in milliseconds\n`)
console.log(`${'request'.padEnd(18)}  count  failed   50%   95%   99%   max`)
for (const name of new Set(results.map((one) => one.name))) line(name, results.filter((one) => one.name === name))
const all = line('all', results)
const failures = {}
for (const one of results) if (one.status === 0 || one.status >= 400) failures[`${one.name} ${one.status}`] = (failures[`${one.name} ${one.status}`] ?? 0) + 1
if (all.failed) console.log(failures)
const passed = all.p95 < target && all.failed === 0
console.log(`\n${passed ? 'Passed' : 'Failed'}: 95% should take less than ${target} ms, with no failures.`)
process.exit(passed ? 0 : 1)
