"""Experiment E4 of the ADD: what users see while something stops.

Sends reads and changes through the gateway, stops something, starts it again, and counts the answers.
Run it in the root of the repository, with the demo running (see microservices/README.md):

    python microservices/ADD/Evidence/Failures/probe.py books-q
    python microservices/ADD/Evidence/Failures/probe.py books-c
    python microservices/ADD/Evidence/Failures/probe.py books-c books-q
    python microservices/ADD/Evidence/Failures/probe.py rabbitmq
"""
import json
import os
import subprocess
import sys
import threading
import time
from collections import Counter
from urllib.error import HTTPError, URLError
from urllib.parse import urlencode
from urllib.request import Request, urlopen

BASE = os.getenv('BASE_URL', 'http://localhost:8080')
COMPOSE = 'docker compose -f compose.yaml -f compose.demo.yaml'
STOP, START = os.getenv('STOP', COMPOSE + ' stop'), os.getenv('START', COMPOSE + ' start')
BEFORE, STOPPED = 15, int(os.getenv('SECONDS_STOPPED', '60'))
stopped = sys.argv[1:]
results, lock, running = [], threading.Lock(), True


def call(method, path, body=None, headers=None):
    """Status (0 when there is no answer), headers, body and seconds of one request."""
    begin = time.monotonic()
    try:
        try:
            answer = urlopen(Request(BASE + path, data=body, headers=headers or {}, method=method), timeout=30)
        except HTTPError as error:
            answer = error
        data = answer.read()
        return answer.status, answer.headers, data, time.monotonic() - begin
    except (URLError, OSError):
        return 0, {}, b'', time.monotonic() - begin


def get(path):
    status, headers, data, _ = call('GET', path, headers=auth)
    if status != 200:
        raise SystemExit(f'GET {path} answered {status}. Run verify.ps1 first, or wait until everything is ready.')
    return json.loads(data), headers


def record(kind, service, answer):
    status, headers, _, seconds = answer
    with lock:
        results.append((time.monotonic() - seconds - zero, kind, service, status, headers.get('X-LMS-Instance') or '', seconds))


def read():
    while running:
        for service, path in reads.items():
            record('read', service, call('GET', path, headers=auth))
            time.sleep(0.1)


def change(service, path, field):
    """One change each second. The confirmed ones are counted, to compare with the version at the end."""
    etag, number = versions[service][0], 0
    while running:
        number += 1
        body = urlencode({field: f'Probe {number}'}).encode()
        answer = call('PATCH', path, body, {**auth, 'If-Match': etag, 'Content-Type': 'application/x-www-form-urlencoded'})
        record('change', service, answer)
        if answer[0] == 200:
            confirmed[service] += 1
            etag = answer[1].get('ETag') or etag
        time.sleep(1)


def report(label, chosen):
    for kind in ('read', 'change'):
        for service in reads if kind == 'read' else paths:
            rows = [r for r in chosen if r[1] == kind and r[2] == service]
            good = [r for r in rows if r[3] == 200]
            slow = max((r[5] for r in rows), default=0)
            who = ', '.join(f'{name or "gateway"} {count}' for name, count in Counter(r[4] for r in rows).most_common())
            errors = dict(Counter(r[3] for r in rows if r[3] != 200))
            print(f'{label:8} | {kind:6} | {service:8} | {len(good):4}/{len(rows):<4} | {slow:6.2f} s | {who} {errors or ""}')


zero = time.monotonic()
token = call('POST', '/api/public/login', json.dumps({'username': 'demo@example.com', 'password': 'DemoLocal!123'}).encode(),
             {'Content-Type': 'application/json'})[1].get('Authorization')
if not token:
    raise SystemExit('The login failed. Is the demo running?')
auth = {'Authorization': 'Bearer ' + token.removeprefix('Bearer ')}
# The book and the author of the demo. verify.ps1 creates the book. Their names are restored at the end.
paths = {'books': ('/api/books/9780132350884', 'title'), 'authors': ('/api/authors/1', 'name')}
reads = {**{service: path for service, (path, _) in paths.items()},
         'genres': '/api/genres', 'readers': '/api/readers?name=Reader', 'lending': '/api/lendings/avgDuration'}
for path in reads.values():
    get(path)
original = {service: get(path)[0][field] for service, (path, field) in paths.items()}
versions = {service: [get(path)[1]['ETag']] for service, (path, _) in paths.items()}
confirmed = Counter()


def version(etag):
    return int(etag.strip('"'))


threads = [threading.Thread(target=read) for _ in range(2)]
threads += [threading.Thread(target=change, args=(service, *paths[service])) for service in paths]
for thread in threads:
    thread.start()
time.sleep(BEFORE)
stop_at = time.monotonic() - zero
subprocess.run(f'{STOP} {" ".join(stopped)}', shell=True, check=True, stdout=subprocess.DEVNULL)
down_at = time.monotonic() - zero
time.sleep(STOPPED)
start_at = time.monotonic() - zero
subprocess.run(f'{START} {" ".join(stopped)}', shell=True, check=True, stdout=subprocess.DEVNULL)
time.sleep(BEFORE + 60)
running = False
for thread in threads:
    thread.join()

print(f'Stopped: {" ".join(stopped)}, for {start_at - stop_at:.0f} seconds, on {time.strftime("%Y-%m-%d %H:%M")}')
print('phase    | kind   | service  | answered  | slowest  | who answered {other status: count}')
report('before', [r for r in results if r[0] < stop_at])
report('stopped', [r for r in results if stop_at <= r[0] < start_at])
report('after', [r for r in results if r[0] >= start_at])
everything = [r for r in results if r[1] == 'read']
print(f'All reads: {sum(r[3] == 200 for r in everything)} of {len(everything)} answered '
      f'({100 * sum(r[3] == 200 for r in everything) / len(everything):.2f}%)')
for service, (path, field) in paths.items():
    failed = [r[0] for r in results if r[1] == 'change' and r[2] == service and r[3] != 200 and r[0] >= start_at]
    first = [r[0] for r in results if r[1] == 'change' and r[2] == service and r[3] == 200 and r[0] >= max(failed, default=start_at)]
    print(f'Changes of {service}: accepted {first[0] - start_at:.0f} s after the start command' if first else f'Changes of {service}: not accepted again')
for service, (path, field) in paths.items():
    # A change also works as a read of the C, because it needs the newest version.
    for _ in range(60):
        data, headers = get(path)
        saved = version(headers['ETag']) - version(versions[service][0])
        if saved >= confirmed[service]:
            break
        time.sleep(1)
    print(f'{service}: {confirmed[service]} changes confirmed, {saved} saved (read from {headers["X-LMS-Instance"]})')
    body = urlencode({field: original[service]}).encode()
    call('PATCH', path, body, {**auth, 'If-Match': headers['ETag'], 'Content-Type': 'application/x-www-form-urlencoded'})
