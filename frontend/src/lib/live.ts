import { Client, type StompHeaders } from '@stomp/stompjs'
import { useEffect, useEffectEvent, useSyncExternalStore } from 'react'

import { api } from './api/client'

interface Topic {
  destination: string
  headers?: StompHeaders
  listeners: Set<() => void>
  stop?: () => void
}

/**
 * One connection for the whole app. Messages only say that something changed; the screens then read it through the API.
 * Screens also check by themselves from time to time, so a lost connection costs speed and never correctness.
 */
let client: Client | null = null
let connected = false
const topics = new Map<string, Topic>()
const watchers = new Set<() => void>()

function setConnected(value: boolean) {
  connected = value
  watchers.forEach((watcher) => watcher())
}

function subscribe(topic: Topic) {
  const subscription = client?.subscribe(
    topic.destination,
    () => topic.listeners.forEach((listener) => listener()),
    topic.headers,
  )
  topic.stop = () => subscription?.unsubscribe()
}

function connect() {
  if (client || typeof WebSocket === 'undefined') return
  const mine = new Client({
    brokerURL: `${location.protocol === 'https:' ? 'wss' : 'ws'}://${location.host}/api/ws`,
    // Spread out, so that a restarted server is not met by everybody at once.
    reconnectDelay: 3_000 + Math.random() * 5_000,
    heartbeatIncoming: 20_000,
    heartbeatOutgoing: 20_000,
    // The connection is opened with the session cookie, which this renews if it has expired.
    beforeConnect: async () => {
      if (![...topics.values()].every((topic) => topic.headers)) await api.get('/me').catch(() => undefined)
    },
    onConnect: () => {
      topics.forEach(subscribe)
      setConnected(true)
      // Something may have changed while there was no connection.
      topics.forEach((topic) => topic.listeners.forEach((listener) => listener()))
    },
    onWebSocketClose: () => {
      if (client === mine) setConnected(false)
    },
  })
  client = mine
  mine.activate()
}

/** Ends the connection, because it belongs to the person and role that opened it. */
export function resetLive() {
  const old = client
  client = null
  setConnected(false)
  void old?.deactivate()
  if (topics.size > 0) connect()
}

export function useLiveConnection() {
  return useSyncExternalStore(
    (watcher) => {
      watchers.add(watcher)
      return () => watchers.delete(watcher)
    },
    () => connected,
  )
}

/** Runs the callback whenever the topic says something changed. Null listens to nothing. */
export function useLive(destination: string | null, onChange: () => void, displayKey?: string) {
  const changed = useEffectEvent(onChange)
  useEffect(() => {
    if (!destination) return
    let topic = topics.get(destination)
    if (!topic) {
      topic = {
        destination,
        headers: displayKey ? { 'display-key': displayKey } : undefined,
        listeners: new Set(),
      }
      topics.set(destination, topic)
      if (connected) subscribe(topic)
    }
    const current = topic
    const listener = () => changed()
    current.listeners.add(listener)
    connect()
    return () => {
      current.listeners.delete(listener)
      if (current.listeners.size > 0) return
      topics.delete(destination)
      if (connected) current.stop?.()
    }
  }, [destination, displayKey])
}
