"""Controlled provider fixtures for the Docker demonstration, never enabled in live mode."""
import json
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import parse_qs, urlparse

ISBN = "9780132350884"


class Handler(BaseHTTPRequestHandler):
    def do_GET(self):
        request = urlparse(self.path)
        query = parse_qs(request.query)
        if request.path == "/health":
            body = {"status": "UP"}
        elif request.path == "/google":
            body = {"totalItems": 0}
            if query.get("q") == ["isbn:" + ISBN]:
                body = {"totalItems": 1, "items": [{"volumeInfo": {
                    "title": "Clean Code", "authors": ["Robert C. Martin"],
                    "industryIdentifiers": [{"identifier": ISBN}]
                }}]}
        elif request.path == "/open-library":
            body = {}
            if query.get("bibkeys") == ["ISBN:" + ISBN]:
                body = {"ISBN:" + ISBN: {
                    "title": "Clean Code from second source",
                    "description": "A handbook of agile software craftsmanship.",
                    "authors": [{"name": "Robert C. Martin"}],
                    "subjects": [{"name": "Computers"}]
                }}
        else:
            self.send_error(404)
            return
        data = json.dumps(body).encode()
        self.send_response(200)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(data)))
        self.end_headers()
        self.wfile.write(data)


ThreadingHTTPServer(("0.0.0.0", 8000), Handler).serve_forever()
