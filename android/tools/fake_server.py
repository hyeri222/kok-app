"""화면 확인용 시험 서버(127.0.0.1:8000). 주소에 든 낱말로 정해진 판정을 천천히 돌려준다.
에뮬레이터: adb reverse tcp:8000 tcp:8000, 앱은 -Ppublic 없이 빌드(API_BASE=127.0.0.1:8000)
 - 주소에 'haru'가 있으면 주의 45, 그 밖은 3.2초 뒤 안전 3 (검사 중 화면을 찍기 위해 일부러 늦춤)
"""
import json
import time
from http.server import BaseHTTPRequestHandler, HTTPServer

R = {
    'safe': {'verdict': 'safe', 'score': 3, 'source': 'canine', 'reasons': []},
    'caution': {'verdict': 'caution', 'score': 45, 'source': 'canine+rules',
                'reasons': [{'text': '인터넷에 등록되지 않은 주소 — 이미 막혔거나 가짜 주소일 수 있음'}]},
}


class H(BaseHTTPRequestHandler):
    def do_POST(self):
        body = json.loads(self.rfile.read(int(self.headers.get('Content-Length', 0))) or b'{}')
        url = body.get('url', '')
        kind = 'caution' if 'haru' in url else 'safe'
        time.sleep(3.2 if kind == 'safe' else 0.5)
        out = dict(R[kind], url=url, final_url=url, chain=[url])
        data = json.dumps(out, ensure_ascii=False).encode()
        self.send_response(200)
        self.send_header('Content-Type', 'application/json; charset=utf-8')
        self.send_header('Content-Length', str(len(data)))
        self.end_headers()
        self.wfile.write(data)


HTTPServer(('127.0.0.1', 8000), H).serve_forever()
