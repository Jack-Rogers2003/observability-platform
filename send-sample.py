import json, random, time, urllib.request, uuid
while True:
    t = uuid.uuid4().hex
    ms = random.randint(100, 800)
    base = {"service": "checkout", "traceId": t}
    events = [
        {**base, "type": "metric", "name": "latency_ms", "value": ms},
        {**base, "type": "log", "level": "ERROR" if ms > 600 else "INFO", "message": f"order handled in {ms} ms"},
        {**base, "type": "span", "name": "POST /orders", "spanId": "a", "value": ms},
        {**base, "type": "span", "name": "db.insert", "spanId": "b", "parentId": "a", "value": ms * 0.6},
    ]
    urllib.request.urlopen(urllib.request.Request("http://localhost:8080/api/ingest",
        json.dumps(events).encode(), {"Content-Type": "application/json", "X-API-Key": "dev-key"}))
    time.sleep(1)
