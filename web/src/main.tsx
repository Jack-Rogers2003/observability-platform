import * as echarts from 'echarts';
import { type FormEvent, useCallback, useEffect, useRef, useState } from 'react';
import { createRoot } from 'react-dom/client';
import { type Api, type Change, type Event, isDemo, type Rule, signIn } from './api';
import './index.css';

const panel = 'rounded-lg border border-slate-200 bg-white p-4 dark:border-slate-700 dark:bg-slate-900';
const field = 'rounded border border-slate-300 bg-transparent px-3 py-2 dark:border-slate-600';
const button = 'rounded bg-indigo-600 px-4 py-2 font-medium text-white hover:bg-indigo-500';

function Chart({ data, limit }: { data: [number, number][]; limit?: number }) {
  const el = useRef<HTMLDivElement>(null),
    chart = useRef<echarts.ECharts | null>(null);
  useEffect(() => {
    const node = el.current;
    if (!node) return;
    const instance = echarts.init(node);
    chart.current = instance;
    const observer = new ResizeObserver(() => instance.resize());
    observer.observe(node);
    return () => {
      observer.disconnect();
      instance.dispose();
    };
  }, []);
  useEffect(() => {
    chart.current?.setOption({
      animation: false,
      grid: { left: 40, right: 10, top: 12, bottom: 24 },
      tooltip: { trigger: 'axis' },
      xAxis: { type: 'time' },
      yAxis: { splitLine: { lineStyle: { opacity: 0.2 } } },
      series: [
        {
          type: 'line',
          showSymbol: false,
          data,
          color: '#6366f1',
          areaStyle: { opacity: 0.12 },
          markLine: {
            silent: true,
            symbol: 'none',
            data: limit ? [{ yAxis: limit }] : [],
            lineStyle: { color: '#e11d48' },
          },
        },
      ],
    });
  }, [data, limit]);
  return <div ref={el} className="h-52" />;
}

function Dashboard({ api }: { api: Api }) {
  const [events, setEvents] = useState<Event[]>([]);
  const [shown, setShown] = useState<string[]>([]);
  const [rules, setRules] = useState<Rule[]>([]);
  const [history, setHistory] = useState<Change[]>([]);
  const [spans, setSpans] = useState<Event[]>([]);
  const [query, setQuery] = useState('');
  const [status, setStatus] = useState('Connecting');
  const [error, setError] = useState('');
  const fail = useCallback((e: Error) => setError(e.message), []);
  const refresh = useCallback(() => {
    Promise.all([api.rules(), api.history()])
      .then(([r, h]) => {
        setRules(r);
        setHistory(h);
      })
      .catch(fail);
  }, [api, fail]);
  useEffect(() => {
    api
      .load()
      .then((e) => setEvents((old) => [...e, ...old]))
      .catch(fail);
    api.dashboard().then(setShown).catch(fail);
    refresh();
    const stop = api.subscribe((e) => setEvents((old) => [...old, ...e].slice(-3000)), setStatus);
    const timer = setInterval(refresh, 3000);
    return () => {
      stop();
      clearInterval(timer);
    };
  }, [api, fail, refresh]);

  const services = [...new Set(events.map((e) => e.service))].sort();
  const metrics = (s: string) =>
    events.filter((e) => e.type === 'metric' && e.service === s && e.name === 'latency_ms').sort((a, b) => a.ts - b.ts);
  const limit = (s: string) => rules.find((r) => r.service === s && r.metric === 'latency_ms')?.threshold;
  const toggle = (s: string) => {
    const next = shown.includes(s) ? shown.filter((x) => x !== s) : [...shown, s];
    setShown(next);
    api.save(next).catch(fail);
  };
  const logs = events
    .filter(
      (e) => e.type === 'log' && `${e.service} ${e.level} ${e.message}`.toLowerCase().includes(query.toLowerCase()),
    )
    .sort((a, b) => b.ts - a.ts)
    .slice(0, 12);
  const start = Math.min(...spans.map((s) => s.ts));
  const total = Math.max(1, ...spans.map((s) => s.ts - start + s.value));

  return (
    <div className="space-y-4">
      <div className="flex items-center justify-between">
        <output className="text-slate-500">{status}</output>
        {api.outage && (
          <button type="button" className={button} onClick={api.outage}>
            Simulate checkout outage
          </button>
        )}
      </div>
      {error && (
        <p role="alert" className="text-rose-600">
          {error}
        </p>
      )}
      <div className="grid gap-3 sm:grid-cols-3">
        {services.map((s) => {
          const recent = metrics(s)
            .slice(-20)
            .map((e) => e.value)
            .sort((a, b) => a - b);
          const p95 = Math.round(recent[Math.floor((recent.length - 1) * 0.95)] ?? 0);
          const bad = p95 > (limit(s) ?? Infinity);
          return (
            <button
              type="button"
              key={s}
              aria-pressed={shown.includes(s)}
              onClick={() => toggle(s)}
              className={`${panel} border-l-4 text-left ${bad ? '!border-l-rose-500' : '!border-l-emerald-500'}`}
            >
              <span className="block font-semibold">{s}</span>
              <span className="block text-3xl tabular-nums">{recent.length ? `${p95} ms` : 'No latency data'}</span>
              <span className="text-sm text-slate-500">
                95th percentile, {bad ? 'slow' : 'healthy'}. {shown.includes(s) ? 'On dashboard' : 'Add to dashboard'}
              </span>
            </button>
          );
        })}
      </div>
      <div className="grid gap-4 lg:grid-cols-2">
        {shown.map((s) => (
          <section key={s} className={panel}>
            <div className="flex justify-between">
              <h2 className="font-semibold">{s} latency</h2>
              <label className="text-sm">
                Alert above{' '}
                <input
                  key={limit(s)}
                  type="number"
                  min="1"
                  defaultValue={limit(s)}
                  className="w-20 border-b bg-transparent"
                  onBlur={(e) => {
                    const threshold = Number(e.target.value);
                    if (threshold > 0)
                      api.addRule({ service: s, metric: 'latency_ms', threshold }).then(refresh).catch(fail);
                  }}
                />{' '}
                ms
              </label>
            </div>
            <Chart limit={limit(s)} data={metrics(s).map((e) => [e.ts, e.value])} />
          </section>
        ))}
      </div>
      <div className="grid gap-4 lg:grid-cols-2">
        <section className={panel}>
          <h2 className="mb-2 font-semibold">Logs</h2>
          <input
            aria-label="Filter logs"
            placeholder="Filter by service, level or message"
            className={`${field} w-full`}
            value={query}
            onChange={(e) => setQuery(e.target.value)}
          />
          {logs.map((l) => (
            <button
              type="button"
              key={`${l.ts}-${l.service}-${l.traceId}-${l.spanId}-${l.message}`}
              disabled={!l.traceId}
              onClick={() => {
                api.trace(l.traceId).then(setSpans).catch(fail);
              }}
              className="flex w-full gap-3 border-b border-slate-100 py-1.5 text-left text-sm hover:bg-indigo-500/10 dark:border-slate-800"
            >
              <time>{new Date(l.ts).toLocaleTimeString()}</time>
              <b className={l.level === 'ERROR' ? 'text-rose-600' : ''}>{l.level}</b>
              <span>
                {l.service}: {l.message}
              </span>
            </button>
          ))}
        </section>
        <section className={panel}>
          <h2 className="mb-2 font-semibold">Trace waterfall</h2>
          {!spans.length && <p className="text-slate-500">Select a log line to see where its request spent time.</p>}
          {[...spans]
            .sort((a, b) => a.ts - b.ts)
            .map((s) => (
              <div key={s.spanId} className="mb-2 text-sm">
                {s.name}, {Math.round(s.value)} ms
                <div className="h-3 rounded bg-slate-100 dark:bg-slate-800">
                  <div
                    className="h-3 rounded bg-indigo-500"
                    style={{ marginLeft: `${((s.ts - start) / total) * 100}%`, width: `${(s.value / total) * 100}%` }}
                  />
                </div>
              </div>
            ))}
        </section>
      </div>
      <section className={panel}>
        <h2 className="mb-2 font-semibold">Alert history</h2>
        {!history.length && <p className="text-slate-500">No alerts yet.</p>}
        {history.slice(0, 8).map((h) => (
          <p
            key={`${h.at}-${h.service}-${h.metric}-${h.state}`}
            className={h.state === 'firing' ? 'text-rose-600' : 'text-emerald-600'}
          >
            {new Date(h.at).toLocaleTimeString()} {h.service} {h.state} at {Math.round(h.value)} ms
          </p>
        ))}
      </section>
    </div>
  );
}

function App() {
  const [api, setApi] = useState<Api>();
  const [error, setError] = useState('');
  const submit = (e: FormEvent<HTMLFormElement>) => {
    e.preventDefault();
    const f = new FormData(e.currentTarget);
    signIn(f.get('user') as string, f.get('password') as string)
      .then(setApi)
      .catch((x: Error) => setError(x.message));
  };
  return (
    <main className="mx-auto max-w-6xl p-4 sm:p-8">
      <header className="mb-4 flex justify-between">
        <h1 className="text-2xl font-bold tracking-tight">Observability Platform</h1>
        {api && (
          <button type="button" onClick={() => setApi(undefined)}>
            Sign out
          </button>
        )}
      </header>
      {api ? (
        <Dashboard api={api} />
      ) : (
        <form onSubmit={submit} className={`${panel} mx-auto mt-16 flex max-w-sm flex-col gap-3`}>
          <p>Metrics, logs, traces and alerts in one place.</p>
          <label className="flex flex-col">
            Username
            <input name="user" required className={field} defaultValue={isDemo ? 'demo' : ''} />
          </label>
          <label className="flex flex-col">
            Password
            <input name="password" type="password" required className={field} defaultValue={isDemo ? 'demo' : ''} />
          </label>
          <button type="submit" className={button}>
            Sign in
          </button>
          {isDemo && (
            <p className="text-sm text-slate-500">Demo with simulated data. The details are filled in for you.</p>
          )}
          <p role="alert" className="text-rose-600">
            {error}
          </p>
        </form>
      )}
    </main>
  );
}
const root = document.getElementById('root');
if (root) createRoot(root).render(<App />);
