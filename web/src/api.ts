export type Event = {
  type: string;
  service: string;
  name: string;
  value: number;
  level: string;
  message: string;
  traceId: string;
  spanId: string;
  parentId: string;
  ts: number;
};
export type Change = { service: string; metric: string; state: string; value: number; at: string };
export type Rule = { service: string; metric: string; threshold: number };
export interface Api {
  load(): Promise<Event[]>;
  trace(id: string): Promise<Event[]>;
  dashboard(): Promise<string[]>;
  save(s: string[]): Promise<unknown>;
  history(): Promise<Change[]>;
  rules(): Promise<Rule[]>;
  addRule(r: Rule): Promise<unknown>;
  subscribe(onEvents: (e: Event[]) => void, onStatus: (s: string) => void): () => void;
  outage?: () => void;
}
export const isDemo = import.meta.env.MODE === 'demo';

async function server(username: string, password: string): Promise<Api> {
  const json = { 'Content-Type': 'application/json' };
  const res = await fetch('/api/login', {
    method: 'POST',
    headers: json,
    body: JSON.stringify({ username, password }),
  });
  if (!res.ok) throw new Error('Sign-in failed. Check your details and that the backend is running.');
  const { token } = (await res.json()) as { token: string };
  const call = async <T>(url: string, method = 'GET', body?: unknown): Promise<T> => {
    const r = await fetch(`/api${url}`, {
      method,
      body: body ? JSON.stringify(body) : undefined,
      headers: { ...json, Authorization: `Bearer ${token}` },
    });
    if (!r.ok) throw new Error(`Request failed (${r.status})`);
    const text = await r.text();
    return (text ? JSON.parse(text) : null) as T;
  };
  return {
    load: async () =>
      (await Promise.all(['metric', 'log', 'span'].map((t) => call<Event[]>(`/events?type=${t}`)))).flat(),
    trace: (id) => call(`/traces/${encodeURIComponent(id)}`),
    dashboard: () => call('/dashboard'),
    save: (s) => call('/dashboard', 'PUT', s),
    history: () => call('/alerts/history'),
    rules: () => call('/rules'),
    addRule: (r) => call('/rules', 'POST', r),
    subscribe(onEvents, onStatus) {
      const ws = new WebSocket(
        `${location.protocol === 'https:' ? 'wss' : 'ws'}://${location.host}/live?token=${token}`,
      );
      ws.onopen = () => onStatus('Live');
      ws.onclose = () => onStatus('Disconnected. Reload to reconnect.');
      ws.onmessage = (m) => {
        const e = JSON.parse(String(m.data)) as Event;
        if (e.type !== 'alert') onEvents([e]);
      };
      return () => {
        ws.onclose = null;
        ws.close();
      };
    },
  };
}

/** The same interface as the server, simulated in the browser for GitHub Pages. */
function demo(): Api {
  const all: Event[] = [],
    changes: Change[] = [],
    firing = new Set<string>();
  let rules: Rule[] = ['checkout', 'payments', 'search'].map((service) => ({
    service,
    metric: 'latency_ms',
    threshold: 400,
  }));
  let outage = 0;
  const tick = (ts: number) => {
    const out: Event[] = [];
    for (const { service } of rules) {
      const bad = service === 'checkout' && outage > 0;
      const ms = Math.round(110 + Math.random() * 120 + (bad ? 600 : 0));
      const base = {
        service,
        ts,
        traceId: Math.random().toString(16).slice(2, 14),
        name: '',
        value: 0,
        level: '',
        message: '',
        spanId: '',
        parentId: '',
      };
      out.push(
        { ...base, type: 'metric', name: 'latency_ms', value: ms },
        {
          ...base,
          type: 'log',
          level: bad ? 'ERROR' : 'INFO',
          message: bad ? 'Database timeout, retrying' : 'Request completed',
        },
        { ...base, type: 'span', name: `POST /${service}`, spanId: 'a', value: ms },
        { ...base, type: 'span', name: 'authorise', spanId: 'b', parentId: 'a', value: ms * 0.12, ts: ts + 5 },
        {
          ...base,
          type: 'span',
          name: 'database query',
          spanId: 'c',
          parentId: 'a',
          value: ms * (bad ? 0.8 : 0.45),
          ts: ts + ms * 0.15,
        },
      );
    }
    if (outage > 0) outage--;
    all.push(...out);
    all.splice(0, all.length - 3000);
    for (const r of rules) {
      const recent = all.filter((e) => e.type === 'metric' && e.service === r.service && e.ts > ts - 10000);
      const avg = recent.reduce((a, e) => a + e.value, 0) / (recent.length || 1);
      if (avg > r.threshold !== firing.has(r.service)) {
        const state = firing.has(r.service) ? 'resolved' : 'firing';
        if (state === 'firing') firing.add(r.service);
        else firing.delete(r.service);
        changes.unshift({ ...r, state, value: avg, at: new Date(ts).toISOString() });
      }
    }
    return out;
  };
  for (let i = 90; i > 0; i--) tick(Date.now() - i * 1000);
  const stored = (): string[] => {
    try {
      return JSON.parse(localStorage.getItem('dash') ?? '["checkout","payments"]') as string[];
    } catch {
      return ['checkout'];
    }
  };
  return {
    load: () => Promise.resolve([...all]),
    trace: (id) => Promise.resolve(all.filter((e) => e.type === 'span' && e.traceId === id)),
    dashboard: () => Promise.resolve(stored()),
    save: (s) => {
      try {
        localStorage.setItem('dash', JSON.stringify(s));
      } catch {
        /* storage blocked */
      }
      return Promise.resolve();
    },
    history: () => Promise.resolve([...changes]),
    rules: () => Promise.resolve(rules),
    addRule: (r) => {
      rules = [...rules.filter((x) => x.service !== r.service), r];
      return Promise.resolve();
    },
    subscribe(onEvents, onStatus) {
      onStatus('Simulated data');
      const timer = setInterval(() => onEvents(tick(Date.now())), 1000);
      return () => clearInterval(timer);
    },
    outage: () => {
      outage = 20;
    },
  };
}
export async function signIn(u: string, p: string): Promise<Api> {
  if (isDemo && (u !== 'demo' || p !== 'demo')) throw new Error('Use demo / demo for this demo.');
  return isDemo ? demo() : await server(u, p);
}
