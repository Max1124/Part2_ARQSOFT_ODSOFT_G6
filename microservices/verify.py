"""Black-box checks of the six services, each one with Command (C) and Query (Q), their JWTs and real RabbitMQ deliveries."""
import base64
import json
import os
import time
import uuid
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
from urllib.error import HTTPError, URLError
from urllib.parse import urlencode, quote
from urllib.request import Request, urlopen

BASE = 'http://gateway'
SERVICES = ('users', 'authors', 'genres', 'books', 'readers', 'lending')
INSTANCES = [service + role for service in SERVICES for role in ('-c', '-q')]
STATE = Path('/state/scenario.json')
TOKEN = None
ISBN = '9780132350884'


def call(method, path, body=None, headers=None, token=None):
    url = path if path.startswith('http') else BASE + path
    final = dict(headers or {})
    auth = token if token is not None else TOKEN
    if auth and 'Authorization' not in final:
        final['Authorization'] = 'Bearer ' + auth
    if isinstance(body, dict):
        final['Content-Type'] = 'application/json'
        body = json.dumps(body).encode()
    try:
        response = urlopen(Request(url, data=body, headers=final, method=method), timeout=140)
    except HTTPError as error:
        response = error
    data = response.read()
    try:
        value = json.loads(data) if data else None
    except json.JSONDecodeError:
        value = data.decode()
    return response.status, response.headers, value


def check(condition, text):
    if not condition:
        raise AssertionError(text)
    print('PASS ' + text, flush=True)


def eventually(operation, label, timeout=100):
    deadline = time.monotonic() + timeout
    last = None
    while time.monotonic() < deadline:
        try:
            value = operation()
            if value:
                check(True, label)
                return value
        except (HTTPError, URLError) as error:
            last = type(error).__name__
        time.sleep(1)
    raise AssertionError(label + ' timed out; last=' + str(last))


def login(username='demo@example.com', password='DemoLocal!123'):
    status, headers, data = call('POST', '/api/public/login', {'username': username, 'password': password}, token='')
    check(status == 200, 'Users/Auth issues JWT for ' + username)
    return headers['Authorization'].removeprefix('Bearer ')


def form(method, path, data, headers=None, token=None):
    return call(method, path, urlencode(data, doseq=True).encode(),
                {'Content-Type': 'application/x-www-form-urlencoded', **(headers or {})}, token)


def items(body):
    return body if isinstance(body, list) else next(value for value in body.values() if isinstance(value, list))


def drained(instances=None):
    # Two readings, because a message can be between the outbox of one service and the inbox of another.
    for reading in range(2):
        for instance in instances or INSTANCES:
            status, _, info = call('GET', 'http://' + instance + ':8080/api/system/status')
            if status != 200 or info['pendingInbox'] or info['pendingOutbox']:
                return False
        if reading == 0:
            time.sleep(0.5)
    return True


def answered_by(headers):
    return headers['X-LMS-Instance'] or ''


def same_answers(service, paths, token=None):
    """C and Q have different databases, so equal answers mean that the events carried everything."""
    for path in paths:
        name = path.split('?')[0]
        ranking = name.endswith(('/top5', '/top5ByGenre', '/suggestions'))

        def equal():
            # The same Host, because the links and the ETag of the answers contain it.
            answers = [call('GET', 'http://' + service + role + ':8080' + path, headers={'Host': 'gateway'}, token=token)
                       for role in ('-c', '-q')]
            if not answers[0][0] == answers[1][0] == 200:
                return False
            bodies = [body for _, _, body in answers]
            # The rankings do not define an order for equal values, so only the size is compared.
            return (len(items(bodies[0])) == len(items(bodies[1])) if ranking
                    else bodies[0] == bodies[1] and answers[0][1]['ETag'] == answers[1][1]['ETag'])

        text = 'C and Q give ' + ('rankings of the same size: ' if ranking else 'the same answer: ') + path
        # Q keeps these answers for one minute (ReportCache), so they can take that time to be equal.
        if ranking or name.endswith(('/lendings/avgDuration', 'LastTwelveMonths', 'PerMonth')):
            eventually(equal, text)
        else:
            check(equal(), text)


def new_book(genre, title):
    _, _, authors = call('GET', '/api/authors?' + urlencode({'name': 'Robert C. Martin'}))
    isbn = new_isbn()
    status, _, _ = call('POST', '/api/bibliographic/' + isbn + '/registration',
                        {'title': title, 'authorIds': [items(authors)[0]['authorNumber']], 'genre': genre})
    return status, isbn


def new_reader(prefix, interests):
    email, password = prefix + '-' + uuid.uuid4().hex[:8] + '@example.com', 'ReaderLocal!123'
    status, _, reader = form('POST', '/api/readers', {'username': email, 'password': password, 'fullName': 'Interested Reader',
        'birthDate': '2000-01-01', 'phoneNumber': '912345678', 'gdpr': 'true', 'marketing': 'false', 'thirdParty': 'false',
        'interestList': interests}, token='')
    check(status == 201, 'Reader created with the interests ' + ', '.join(interests))
    return email


def consolidate(source, target, token=None):
    return call('POST', '/api/genres/' + quote(source) + '/consolidation', {'target': target}, token=token)


def consolidation_status(source):
    status, headers, state = call('GET', '/api/genres/' + quote(source) + '/consolidation')
    check(status == 200 and answered_by(headers) == 'genres-c', 'The state of the consolidation is read from GenresC: ' + state['status'])
    return state


def member(prefix):
    email = prefix + '-' + uuid.uuid4().hex[:8] + '@example.com'
    status, _, reader = form('POST', '/api/readers', {'username': email, 'password': 'ReaderLocal!123', 'fullName': 'Closing Reader',
        'birthDate': '2000-01-01', 'phoneNumber': '912345678', 'gdpr': 'true', 'marketing': 'false', 'thirdParty': 'false'}, token='')
    check(status == 201, 'Reader created: ' + prefix)
    eventually(drained, 'The reader reaches every service')
    return email, reader['readerNumber']


def close_membership(number, token=None):
    return call('POST', '/api/readers/' + number + '/closure', token=token)


def closure_status(number):
    return call('GET', '/api/readers/' + number + '/closure')[2]['status']


def lend(isbn, number):
    return call('POST', '/api/lendings', {'isbn': isbn, 'readerNumber': number})


def two_genres():
    suffix = uuid.uuid4().hex[:6]
    source, target = 'Sci-Fi ' + suffix, 'Ficção Científica ' + suffix
    for genre in (source, target):
        status, _, _ = call('POST', '/api/genres', {'genre': genre})
        check(status == 201, 'Genre created: ' + genre)
    eventually(drained, 'The genres reach Books and Readers')
    return source, target


def genre_of(isbn, host=''):
    return call('GET', (host or '') + '/api/books/' + isbn)[2]['genre']


def compare_all(state, reader_token):
    year = state['readerNumber'].split('/')[0]
    today = time.strftime('%Y-%m-%d')
    same_answers('authors', ['/api/authors/' + str(state['author']), '/api/authors?name=Domain'])
    same_answers('authors', ['/api/authors/top5', '/api/authors/' + str(state['author']) + '/books',
                             '/api/authors/' + str(state['author']) + '/coauthors'], reader_token)
    same_answers('genres', ['/api/genres', '/api/genres/top5', '/api/genres/lendingsPerMonthLastTwelveMonths',
                            '/api/genres/lendingsAverageDurationPerMonth?startDate=' + year + '-01-01&endDate=' + today])
    same_answers('books', ['/api/books/' + state['isbn'], '/api/books?title=Domain', '/api/books/top5',
                           '/api/books/' + state['isbn'] + '/avgDuration'])
    same_answers('books', ['/api/books/suggestions'], reader_token)
    same_answers('readers', ['/api/readers?name=Reader', '/api/readers?phoneNumber=923456789', '/api/readers/top5',
                             '/api/readers/top5ByGenre?genre=' + quote(state['genre']) + '&startDate=' + year + '-01-01&endDate=' + today])
    same_answers('readers', ['/api/readers', '/api/readers/' + state['readerNumber'] + '/lendings?isbn=' + state['isbn']], reader_token)
    same_answers('lending', ['/api/lendings/' + state['lending'], '/api/lendings/avgDuration'])
    _, _, user = call('GET', '/api/readers', token=reader_token)
    admin = login('admin@example.com', 'AdminLocal!123')
    _, _, users = call('POST', '/api/admin/users/search', {'page': {'number': 1, 'limit': 5}, 'query': {'username': state['readerEmail']}}, token=admin)
    same_answers('users', ['/api/admin/users/' + str(items(users)[0]['id'])], admin)


def projection_has(isbn, author_name):
    status, _, book = call('GET', '/api/books/' + isbn)
    return status == 200 and author_name in book['authors']


def patch_author(state, name):
    status, headers, _ = call('GET', '/api/authors/' + str(state['author']))
    check(status == 200, 'Author exists in Authors database')
    status, _, data = form('PATCH', '/api/authors/' + str(state['author']), {'name': name}, {'If-Match': headers['ETag']})
    check(status == 200 and data['name'] == name, 'Authors commits its own update')
    state['authorName'] = name
    STATE.write_text(json.dumps(state))


def broker(method, path, body=None):
    auth = base64.b64encode(('lms:' + os.getenv('RABBITMQ_PASSWORD', 'lms-local-demo')).encode()).decode()
    return call(method, 'http://rabbitmq:15672/api/' + path, body, {'Authorization': 'Basic ' + auth})


def new_isbn():
    prefix = '978' + str(uuid.uuid4().int % 1000000000).zfill(9)
    checksum = (-sum(int(digit) * (1 if index % 2 == 0 else 3) for index, digit in enumerate(prefix))) % 10
    return prefix + str(checksum)


mode = os.getenv('VERIFY_MODE', 'full')
# With UsersC stopped there is no login, so this scenario uses the token that the previous one saved.
TOKEN = json.loads(STATE.read_text())['closure']['token'] if mode == 'closure-stopped' else login()
if mode != 'full':
    # The first scenario of the closure creates its own data, so it can run without the full one.
    state = json.loads(STATE.read_text()) if mode != 'notifications' and (mode != 'closure' or STATE.exists()) else {}
    if mode == 'query-offline':
        status, headers, _ = call('GET', '/api/books/' + state['isbn'])
        check(status == 200 and answered_by(headers) == 'books-c', 'With BooksQ stopped, BooksC answers the reads')
        patch_author(state, 'Query recovery ' + state['suffix'])
        eventually(lambda: broker('GET', 'queues/%2F/lms.books.query.1.v1')[2].get('messages_ready', 0) > 0,
                   'The queue of BooksQ keeps the events while it is stopped')
    elif mode == 'command-offline':
        status, headers, _ = call('GET', '/api/books/' + state['isbn'])
        check(status == 200 and answered_by(headers) == 'books-q1', 'With BooksC stopped, BooksQ still answers the reads')
        status, _, _ = form('PATCH', '/api/books/' + state['isbn'], {'title': 'Must fail'}, {'If-Match': headers['ETag']})
        check(status in (502, 503, 504), 'With BooksC stopped, a change of a book is refused')
        patch_author(state, 'Command recovery ' + state['suffix'])
        eventually(lambda: projection_has(state['isbn'], state['authorName']), 'BooksQ receives an author change without BooksC')
        eventually(lambda: broker('GET', 'queues/%2F/lms.books.events.v1')[2].get('messages_ready', 0) > 0,
                   'The queue of BooksC keeps the events while it is stopped')
    elif mode == 'query-rebuilt':
        eventually(drained, 'The new BooksQ received the history of the six services')
        _, headers, _ = call('GET', '/api/books/' + state['isbn'])
        check(answered_by(headers) == 'books-q1', 'The new BooksQ answers the reads')
        compare_all(state, login(state['readerEmail'], state['readerPassword']))
    elif mode == 'broker-offline':
        patch_author(state, 'Broker recovery ' + state['suffix'])
        status, _, info = call('GET', 'http://authors-c:8080/api/system/status')
        check(status == 200 and info['pendingOutbox'] > 0, 'Outbox commits author event with RabbitMQ offline')
    elif mode in ('query-recovered', 'command-recovered', 'broker-recovered', 'persistence'):
        eventually(lambda: projection_has(state['isbn'], state['authorName']), 'Books read projection contains recovered author update')
        eventually(drained, 'All services drain durable inboxes/outboxes')
        if mode == 'persistence':
            login(state['readerEmail'], state['readerPassword'])
            status, _, loan = call('GET', '/api/lendings/' + state['lending'])
            check(status == 200 and loan['returnedDate'] is not None, 'Lending return survives restart with its own database')
    elif mode == 'replay':
        admin = login('admin@example.com', 'AdminLocal!123')
        for service in SERVICES:
            status, _, _ = call('POST', 'http://' + service + '-c:8080/api/system/replay', token=admin)
            check(status == 200, service + ' republishes its committed event history')
        eventually(drained, 'Replay completes with duplicate-safe receivers')
        check(projection_has(state['isbn'], state['authorName']), 'Replay preserves current aggregate state')
    elif mode == 'contracts':
        event = {'schemaVersion': 1, 'eventId': str(uuid.uuid4()), 'owner': 'authors', 'kind': 'author',
                 'aggregateId': state['author'], 'revision': 1, 'deleted': False,
                 'data': {'author_number': state['author'], 'version': 0, 'name': 'Older snapshot', 'bio': 'Stale data'}}
        def publish(value):
            status, _, response = broker('POST', 'exchanges/%2F/LMS.events/publish',
                {'properties': {'content_type': 'application/json', 'delivery_mode': 2},
                 'routing_key': 'authors.author.changed.v1', 'payload': json.dumps(value), 'payload_encoding': 'string'})
            check(status == 200 and response['routed'], 'Real broker routes contract test event')
        publish(event)
        time.sleep(2)
        eventually(drained, 'Older snapshot was processed')
        check(projection_has(state['isbn'], state['authorName']), 'Older revision cannot overwrite current author projection')
        _, _, before = broker('GET', 'queues/%2F/lms.books.dead.v1')
        previous_count = before.get('messages_ready', 0)
        event['schemaVersion'] = 999
        event['eventId'] = str(uuid.uuid4())
        publish(event)
        eventually(lambda: broker('GET', 'queues/%2F/lms.books.dead.v1')[2].get('messages_ready', 0) > previous_count,
                   'Unsupported event contract reaches dead-letter queue')
    elif mode == 'race':
        genre = 'Concurrent Genre ' + uuid.uuid4().hex[:8]
        status, _, _ = call('POST', '/api/genres', {'genre': genre})
        check(status == 201, 'Concurrent scenario creates genre')
        eventually(drained, 'Concurrent genre reaches Books')
        isbn = new_isbn()
        with ThreadPoolExecutor(max_workers=2) as pool:
            registration = pool.submit(call, 'POST', '/api/bibliographic/' + isbn + '/registration',
                {'title': 'Concurrent Book', 'authorIds': [state['author']], 'genre': genre})
            deletion = pool.submit(call, 'DELETE', '/api/genres/' + quote(genre))
            book_status = registration.result()[0]
            genre_status = deletion.result()[0]
        check((book_status == 201 and genre_status == 409)
              or (book_status in (409, 422) and genre_status == 204),
              'Concurrent registration and genre deletion preserve reference integrity')
        status, _, _ = call('GET', '/api/books/' + isbn)
        check(status == (200 if book_status == 201 else 404), 'Rejected concurrent registration leaves no partial book')
        eventually(drained, 'Concurrent changes converge without orphaned projections')
    elif mode == 'consolidation':
        source, target = two_genres()
        moved = [new_book(source, 'Moved book')[1] for _ in range(2)]
        kept = new_book(target, 'Book that already had the target')[1]
        only_source, both = new_reader('source', [source]), new_reader('both', [source, target])
        eventually(drained, 'Books and readers reach Genres')
        reader_token = login(only_source, 'ReaderLocal!123')
        check(consolidate(source, target, reader_token)[0] == 403, 'A reader cannot consolidate genres')
        check(consolidate('Unknown genre', target)[0] == 404, 'Unknown source: 404')
        check(consolidate(source, 'Unknown genre')[0] == 404, 'Unknown target: 404')
        check(consolidate(source, source)[0] == 400, 'A genre into itself: 400')
        started = time.monotonic()
        status, headers, result = consolidate(source, target)
        print('INFO Consolidation answered in %.1f seconds' % (time.monotonic() - started), flush=True)
        check(status == 200 and answered_by(headers) == 'genres-c' and result['status'] == 'COMPLETED', 'One request consolidates the genre')
        check(result['booksReclassified'] == 2 and result['readersUpdated'] == 2, 'It changed 2 books and 2 readers')
        check(consolidation_status(source)['status'] == 'COMPLETED', 'The state can be read after the source was deleted')
        eventually(drained, 'The changes reach every service')
        names = [genre['genre'] for genre in items(call('GET', '/api/genres')[2])]
        check(source not in names and target in names, 'Only the target genre exists')
        check(all(genre_of(isbn) == target for isbn in moved + [kept]), 'All the books have the target')
        for email in (only_source, both):
            _, _, reader = call('GET', '/api/readers', token=login(email, 'ReaderLocal!123'))
            check(reader['interestList'] == [target], 'The reader has the target only once')
        same_answers('genres', ['/api/genres'])
        same_answers('books', ['/api/books/' + isbn for isbn in moved])
        check(consolidate(source, target)[0] == 404, 'Repeating the request: the source does not exist any more')
        status, _, _ = call('DELETE', '/api/genres/' + quote(target))
        check(status == 409, 'The target is protected by its new books')
    elif mode == 'consolidation-prepare':
        source, target = two_genres()
        isbn, email = new_book(source, 'Book that must return')[1], new_reader('returned', [source])
        eventually(drained, 'Books and readers reach Genres')
        state['consolidation'] = {'source': source, 'target': target, 'isbn': isbn, 'email': email}
        STATE.write_text(json.dumps(state))
    elif mode == 'consolidation-stopped':
        source, target, isbn = (state['consolidation'][key] for key in ('source', 'target', 'isbn'))
        status, _, result = consolidate(source, target)
        check(status == 202 and result['status'] == 'RUNNING', 'With ReadersC stopped, the answer is 202 and the process continues')
        check(genre_of(isbn, 'http://books-c:8080') == target, 'BooksC already moved the book')
        check(new_book(source, 'Must fail')[0] == 409, 'The closed genre cannot be used in a new book')
        check(consolidate(source, target)[0] == 409, 'A second consolidation is refused')
        status, _, _ = call('PUT', '/api/genres/' + quote(source), {'genre': source + ' renamed'})
        check(status == 409, 'The genre cannot be renamed during the process')
        status, _, _ = call('DELETE', '/api/genres/' + quote(target))
        check(status == 409, 'The target cannot be deleted during the process')
        eventually(lambda: genre_of(isbn, 'http://books-c:8080') == source, 'After the time limit, BooksC returns the book to its genre')
        check(consolidation_status(source)['status'] == 'UNDOING', 'The process waits for ReadersC to confirm')
    elif mode == 'consolidation-undone':
        source, target, isbn, email = (state['consolidation'][key] for key in ('source', 'target', 'isbn', 'email'))
        eventually(lambda: consolidation_status(source)['status'] == 'UNDONE', 'After ReadersC returns and GenresC restarts, the process ends undone')
        eventually(drained, 'The changes reach every service')
        check(genre_of(isbn) == source, 'The book has its original genre')
        _, _, reader = call('GET', '/api/readers', token=login(email, 'ReaderLocal!123'))
        check(reader['interestList'] == [source], 'The reader has the original interest')
        check(new_book(source, 'Allowed again')[0] == 201, 'The genre is open again')
        eventually(drained, 'The new book reaches Genres')
        status, _, result = consolidate(source, target)
        check(status == 200 and result['booksReclassified'] == 2 and result['readersUpdated'] == 1, 'A new attempt completes')
    elif mode == 'closure':
        status, isbn = new_book('Computers', 'Book of a closing reader')
        check(status == 201, 'Book created for the closure')
        email, number = member('closure')
        reader_token = login(email, 'ReaderLocal!123')
        check(close_membership(number, reader_token)[0] == 403, 'A reader cannot close a membership')
        check(close_membership('1999/999999')[0] == 404, 'Unknown reader: 404')
        status, _, loan = lend(isbn, number)
        check(status == 201, 'Loan created for the reader')
        status, _, _ = close_membership(number)
        check(status == 409 and closure_status(number) == 'UNDONE', 'With an active loan, the closure is refused')
        login(email, 'ReaderLocal!123')
        eventually(drained, 'The loan reaches LendingQ')
        path = '/api/lendings/' + loan['lendingNumber']
        _, headers, _ = call('GET', path, token=reader_token)
        status, _, _ = call('PATCH', path, {'commentary': 'Returned before leaving.'}, {'If-Match': headers['ETag']}, token=reader_token)
        check(status == 200, 'The reader returns the book')
        status, headers, result = close_membership(number)
        check(status == 200 and answered_by(headers) == 'readers-c' and result['status'] == 'COMPLETED', 'One request closes the membership')
        status, _, _ = call('POST', '/api/public/login', {'username': email, 'password': 'ReaderLocal!123'}, token='')
        check(status == 401, 'The account is disabled')
        check(lend(isbn, number)[0] == 403, 'New loans are refused')
        check(close_membership(number)[0] == 409, 'A closed membership cannot be closed again')
        eventually(drained, 'The closure reaches every service')
        status, _, kept = call('GET', path)
        check(status == 200 and kept['returnedDate'] is not None, 'The loan history is preserved')
        same_answers('readers', ['/api/readers?name=Closing'])
        email, number = member('returned')
        state['closure'] = {'token': TOKEN, 'isbn': isbn, 'email': email, 'number': number}
        STATE.write_text(json.dumps(state))
    elif mode == 'closure-stopped':
        isbn, number = state['closure']['isbn'], state['closure']['number']
        status, _, result = close_membership(number)
        check(status == 202 and result['status'] == 'RUNNING', 'With UsersC stopped, the answer is 202 and the process continues')
        check(lend(isbn, number)[0] == 403, 'LendingC already blocked the reader')
        check(close_membership(number)[0] == 409, 'A second closure is refused')
        eventually(lambda: lend(isbn, number)[0] == 201, 'After the time limit, LendingC accepts loans of the reader again')
        check(closure_status(number) == 'UNDOING', 'The process waits for UsersC to confirm')
    elif mode == 'closure-undone':
        number = state['closure']['number']
        eventually(lambda: closure_status(number) == 'UNDONE', 'After UsersC returns, the process ends undone')
        login(state['closure']['email'], 'ReaderLocal!123')
        check(close_membership(number)[0] == 409, 'A new attempt is refused because of the new loan')
    elif mode == 'lost-copy':
        suffix = uuid.uuid4().hex[:8]
        email, password = 'loss-' + suffix + '@example.com', 'ReaderLocal!123'
        status, _, reader = form('POST', '/api/readers', {'username': email, 'password': password, 'fullName': 'Loss Reader ' + suffix,
            'birthDate': '2000-01-01', 'phoneNumber': '912345678', 'gdpr': 'true', 'marketing': 'false', 'thirdParty': 'false',
            'interestList': ['Computers']}, token='')
        check(status == 201, 'Reader created for the lost copy')
        eventually(drained, 'The reader reaches Lending')
        status, _, loan = call('POST', '/api/lendings', {'isbn': state['isbn'], 'readerNumber': reader['readerNumber']})
        check(status == 201, 'Loan created for the lost copy')
        path = '/api/lendings/' + loan['lendingNumber']
        eventually(drained, 'The loan reaches LendingQ')
        _, headers, _ = call('GET', path)
        status, answer, loss = call('POST', path + '/loss', {'commentary': 'Lost in the verification.'}, {'If-Match': headers['ETag']})
        check(status == 200 and answered_by(answer) == 'lending-c' and loss['copyMarkedLost'] and loss['readerBlocked'],
              'Books, Readers and Lending complete the lost copy process')
        status, answer, loss = call('GET', path + '/loss')
        check(status == 200 and answered_by(answer) == 'lending-c' and loss['status'] == 'COMPLETED', 'The state of the process is read from LendingC')
        status, _, _ = call('POST', '/api/lendings', {'isbn': state['isbn'], 'readerNumber': reader['readerNumber']})
        check(status == 403, 'The reader cannot have new loans')
        eventually(drained, 'The closed loan reaches LendingQ')
        status, answer, closed = call('GET', path)
        check(status == 200 and answered_by(answer) == 'lending-q1' and closed['returnedDate'] is not None, 'LendingQ shows the loan closed')
    elif mode == 'notifications':
        eventually(drained, 'Services are ready for the notification scenario')
        suffix = uuid.uuid4().hex[:8]
        _, _, authors = call('GET', '/api/authors?' + urlencode({'name': 'Robert C. Martin'}))
        isbn = new_isbn()
        status, _, _ = call('POST', '/api/bibliographic/' + isbn + '/registration',
            {'title': 'Notified Book ' + suffix, 'authorIds': [items(authors)[0]['authorNumber']], 'genre': 'Computers'})
        check(status == 201, 'Notification scenario registers a book')
        loans, tokens = {}, {}
        for choice in ('email', 'none'):
            email, password = choice + '-' + suffix + '@example.com', 'ReaderLocal!123'
            status, _, reader = form('POST', '/api/readers', {'username': email, 'password': password,
                'fullName': 'Notified Reader ' + suffix, 'birthDate': '2000-01-01', 'phoneNumber': '912345678',
                'gdpr': 'true', 'marketing': 'false', 'thirdParty': 'false', 'interestList': ['Computers']}, token='')
            check(status == 201, 'Reader created: ' + choice)
            eventually(drained, 'Account of the reader converges: ' + choice)
            tokens[email] = login(email, password)
            if choice == 'email':
                status, _, view = call('PUT', '/api/readers/notification-channels', {'channels': ['email']}, token=tokens[email])
                check(status == 200, 'Readers stores the choice of channel')
                eventually(drained, 'The choice of channel reaches Lending through RabbitMQ')
            status, _, loan = call('POST', '/api/lendings', {'isbn': isbn, 'readerNumber': reader['readerNumber']})
            check(status == 201, 'Loan due on the notice day: ' + choice)
            loans[email] = loan['lendingNumber']
        chosen, silent = loans

        def inbox(address):
            status, _, box = call('GET', 'http://mailpit:8025/api/v1/messages?limit=500', token='')
            return [m['Subject'] for m in box['messages'] if any(to['Address'] == address for to in m['To'])] if status == 200 else []

        eventually(lambda: any(loans[chosen] + ' is due on' in subject for subject in inbox(chosen)),
                   'The scheduled check in Lending delivers the email of the loan', 60)
        check(not inbox(silent), 'A reader without a chosen channel receives nothing')
        # Closes the loans, so later checks have nothing to notify.
        for email, number in loans.items():
            _, headers, _ = call('GET', '/api/lendings/' + number, token=tokens[email])
            status, _, _ = call('PATCH', '/api/lendings/' + number, {'commentary': 'Returned after the notification check.'},
                                {'If-Match': headers['ETag']}, token=tokens[email])
            check(status == 200, 'Loan returned after the check')
    print('SCENARIO PASSED: ' + mode, flush=True)
    raise SystemExit(0)

suffix = uuid.uuid4().hex[:8]
eventually(drained, 'Initial domain events replicated')
for instance in INSTANCES:
    service, role = instance.split('-')
    status, _, data = call('GET', 'http://' + instance + ':8080/api/system/status')
    check(status == 200 and data['database'] == service and data['role'] == {'c': 'command', 'q': 'query'}[role],
          instance + ' has its own database and role')
    check((data['storedCredentialCount'] > 0) == (instance == 'users-c'), 'Credentials owned only by UsersC: ' + instance)
    check(data['privateSigningKeyAvailable'] == (instance == 'users-c'), 'JWT private key belongs only to UsersC: ' + instance)
    status, _, spec = call('GET', 'http://' + instance + ':8080/api-docs')
    forbidden_path = '/api/authors' if service != 'authors' else '/api/books'
    check(forbidden_path not in spec['paths'], instance + ' exposes only its domain controllers')
own_path = {'users': '/api/admin/users', 'lending': '/api/lendings'}
for service in SERVICES:
    status, headers, _ = call('POST', 'http://' + service + '-q:8080' + own_path.get(service, '/api/' + service), {})
    check(status == 405 and answered_by(headers) == service + '-q1', service + '-q refuses changes')

status, _, _ = call('GET', '/api/bibliographic/not-an-isbn')
check(status == 400, 'Books rejects invalid ISBN')
status, _, _ = call('DELETE', '/api/genres/' + quote('Missing Genre ' + suffix))
check(status == 404, 'Unknown genre deletion preserves the existing 404 contract')
status, _, preview = call('GET', '/api/bibliographic/' + ISBN)
check(status == 200 and preview['lookup']['data']['title'] == 'Clean Code', 'Books owns ISBN providers and merge')
check(preview['lookup']['data']['provenance']['description'] == 'open-library', 'Second provider fills missing description')
status, _, authors = call('GET', '/api/authors?' + urlencode({'name': 'Robert C. Martin'}))
robert = next(author['authorNumber'] for author in items(authors) if author['name'] == 'Robert C. Martin')
status, _, _ = call('PUT', '/api/bibliographic/' + ISBN + '/author-confirmations',
                    {'source': 'google-books', 'externalName': 'Robert C. Martin', 'authorId': robert})
check(status == 204, 'Books confirms a replicated catalogue author')
status, _, _ = call('POST', '/api/bibliographic/' + ISBN + '/registration', {})
check(status in (201, 409), 'ISBN-only registration with Authors and Genres projections')
status, _, _ = call('POST', '/api/bibliographic/' + ISBN + '/registration', {})
check(status == 409, 'Duplicate ISBN rejected')

status, headers, author = form('POST', '/api/authors', {'name': 'Domain Author ' + suffix, 'bio': 'Created in Authors service.'})
check(status == 201 and answered_by(headers) == 'authors-c', 'AuthorsC creates the author')
author_id = author['authorNumber']
status, headers, _ = call('GET', '/api/authors/' + str(author_id))
check(status == 200, 'An author can be read immediately after it is created (by ' + answered_by(headers) + ')')
genre_name = 'Domain Genre ' + suffix
status, _, _ = call('POST', '/api/genres', {'genre': genre_name})
check(status == 201, 'Genres creates genre')
renamed = 'Renamed Genre ' + suffix
status, _, _ = call('PUT', '/api/genres/' + quote(genre_name), {'genre': renamed})
check(status == 200, 'Genres renames its aggregate')
eventually(drained, 'Author and genre events arrive at Books')
status, headers, _ = call('GET', '/api/authors/' + str(author_id))
check(status == 200 and answered_by(headers) == 'authors-q1', 'AuthorsQ answers after it receives the event of AuthorsC')
isbn = new_isbn()
status, _, incomplete = call('POST', '/api/bibliographic/' + isbn + '/registration', {})
check(status == 422 and incomplete['book'] is None, 'Incomplete book is not persisted')
status, _, _ = call('GET', '/api/books/' + isbn)
check(status == 404, 'Incomplete registration wrote no Books row')
status, _, book = call('POST', '/api/bibliographic/' + isbn + '/registration',
                       {'title': 'Domain Book ' + suffix, 'authorIds': [author_id], 'genre': renamed})
check(status == 201, 'Books registers using author and genre from other services')
eventually(drained, 'Book event reaches dependent domains')
status, _, _ = call('DELETE', '/api/genres/' + quote(renamed))
check(status == 409, 'Genres detects book references through its local projection')

reader_email = 'reader-' + suffix + '@example.com'
reader_password = 'ReaderLocal!123'
status, _, _ = call('POST', '/api/public/register', {'username': reader_email, 'password': reader_password,
                                                   'name': 'Domain Reader ' + suffix, 'role': 'LIBRARIAN'})
check(status == 201 or status == 200, 'Users/Auth registers an account')
reader_token = login(reader_email, reader_password)
status, _, _ = form('POST', '/api/authors', {'name': 'Forbidden Author', 'bio': 'Must fail.'}, token=reader_token)
check(status == 403, 'Public registration cannot escalate to Librarian')
status, _, reader = form('POST', '/api/readers', {'username': reader_email, 'password': reader_password,
    'fullName': 'Domain Reader ' + suffix, 'birthDate': '2000-01-01', 'phoneNumber': '912345678',
    'gdpr': 'true', 'marketing': 'false', 'thirdParty': 'false', 'interestList': ['Computers']}, token='')
check(status == 201, 'Readers creates profile with an idempotent Users/Auth account command')
reader_number = reader['readerNumber']
eventually(drained, 'Reader and account events arrive at Lending')
status, _, identity = call('GET', '/api/readers', token=reader_token)
check(status == 200 and identity['readerNumber'] == reader_number, 'Reader JWT resolves through public account projection')
status, _, loan = call('POST', '/api/lendings', {'isbn': isbn, 'readerNumber': reader_number})
check(status == 201, 'Lending applies existing policy and creates loan from local book/reader projections')
lending_number = loan['lendingNumber']
status, headers, loan = call('GET', '/api/lendings/' + lending_number, token=reader_token)
check(status == 200, 'Reader can view own loan with token from Users/Auth')
old_limit = loan['limitDate']
old_etag = headers['ETag']
status, headers, loan = call('POST', '/api/lendings/' + lending_number + '/renewal', headers={'If-Match': old_etag}, token=reader_token)
check(status == 200 and loan['limitDate'] > old_limit, 'Lending renews under the existing policy')
status, _, _ = call('POST', '/api/lendings/' + lending_number + '/renewal', headers={'If-Match': old_etag}, token=reader_token)
check(status == 409, 'Stale lending version rejected')
eventually(drained, 'The renewal reaches LendingQ')
status, headers, _ = call('GET', '/api/lendings/' + lending_number, token=reader_token)
status, _, returned = call('PATCH', '/api/lendings/' + lending_number, {'commentary': 'Returned during distributed verification.'},
                           {'If-Match': headers['ETag']}, token=reader_token)
check(status == 200 and returned['returnedDate'] is not None, 'Lending records return in its database')
eventually(drained, 'Lending events reach the other domain projections')

status, headers, _ = call('GET', '/api/books/' + isbn)
updated_title = 'Updated Domain Book ' + suffix
status, _, _ = form('PATCH', '/api/books/' + isbn, {'title': updated_title}, {'If-Match': headers['ETag']})
check(status == 200, 'Books publishes its update')
eventually(lambda: call('GET', '/api/lendings/' + lending_number, token=reader_token)[2].get('bookTitle') == updated_title,
           'Lending receives updated book title through RabbitMQ')

status, headers, _ = call('GET', '/api/readers', token=reader_token)
new_password = 'ReaderUpdated!123'
status, _, updated_reader = form('PATCH', '/api/readers', {'password': new_password, 'fullName': 'Updated Reader ' + suffix,
    'phoneNumber': '923456789'}, {'If-Match': headers['ETag']}, token=reader_token)
check(status == 200 and updated_reader['phoneNumber'] == '923456789', 'Readers updates local profile and delegates credentials to Users/Auth')
login(reader_email, new_password)
status, _, _ = call('POST', '/api/public/login', {'username': reader_email, 'password': reader_password}, token='')
check(status == 401, 'Previous password no longer authenticates')
eventually(drained, 'Account/profile updates converge')
for service in INSTANCES:
    status, _, info = call('GET', 'http://' + service + ':8080/api/system/status')
    check((info['storedCredentialCount'] > 0) == (service == 'users-c'), 'Updated password never enters replicas: ' + service)

unused_genre = 'Unused Genre ' + suffix
status, _, _ = call('POST', '/api/genres', {'genre': unused_genre})
check(status == 201, 'Unused genre created')
status, _, _ = call('DELETE', '/api/genres/' + quote(unused_genre))
check(status == 204, 'Unused genre deletion succeeds')
eventually(drained, 'Deletion event converges')
state = {'suffix': suffix, 'isbn': isbn, 'author': author_id, 'authorName': author['name'],
         'readerNumber': reader_number, 'genre': renamed, 'readerEmail': reader_email, 'readerPassword': new_password, 'lending': lending_number}
_, headers, _ = call('GET', '/api/books/' + isbn)
check(answered_by(headers) == 'books-q1', 'Reads go to the Q')
_, headers, _ = call('GET', '/api/bibliographic/' + ISBN)
check(answered_by(headers) == 'books-c', 'The lookup of an ISBN goes to BooksC')
compare_all(state, login(reader_email, new_password))
STATE.parent.mkdir(exist_ok=True)
STATE.write_text(json.dumps(state))
print('ALL SIX-DOMAIN CHECKS PASSED', flush=True)
