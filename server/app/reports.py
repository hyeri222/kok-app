"""오판 신고: 사용자가 '판정이 틀렸다'고 보낸 주소를 검토용으로 모은다.

- 사용자가 직접 [신고]를 누른 주소만 저장한다(검사한 주소는 저장하지 않음).
- 문자 내용·전화번호·IP 주소는 저장하지 않는다.
- 신고만으로 판정이 바뀌지 않는다. 사람이 review_reports.py로 확인한 뒤
  allow_reviewed.txt(정상 확인) / block_reviewed.txt(피싱 확인)에 넣어야 반영된다.
  (공격자가 자기 피싱 주소를 '안전'이라고 대량 신고해 통과시키는 것을 막기 위해)
"""
import json
import threading
import time
from collections import deque
from datetime import datetime, timezone
from pathlib import Path

from .normalize import host_of, normalize, registered_domain

KINDS = {
    'too_strict': '안전한데 막았어요',     # 오탐(정상 → 주의·위험·확인 못 함)
    'too_loose': '피싱인데 통과했어요',    # 미탐(피싱 → 안전)
}
VERDICTS = {'safe', 'caution', 'danger', 'unknown', 'official'}


class ReportStore:
    def __init__(self, path: Path, per_client_hour: int = 20):
        self.path = path
        self.per_client_hour = per_client_hour
        self._lock = threading.Lock()
        self._recent: dict[str, deque] = {}       # 클라이언트별 최근 신고 시각(메모리에만, 1시간)
        self._seen: dict[tuple, float] = {}       # (클라이언트, 주소, 종류) 중복 신고 막기(하루)

    def _limited(self, client: str, key: tuple, now: float) -> str | None:
        q = self._recent.setdefault(client, deque())
        while q and now - q[0] > 3600:
            q.popleft()
        if len(q) >= self.per_client_hour:
            return '신고가 너무 많아요. 잠시 뒤에 다시 해 주세요.'
        if now - self._seen.get(key, -1e9) < 86400:
            return '이미 신고한 주소예요. 고마워요!'
        q.append(now)
        self._seen[key] = now
        if len(self._seen) > 20000:  # 오래된 것 정리
            self._seen = {k: t for k, t in self._seen.items() if now - t < 86400}
        return None

    def add(self, url: str, kind: str, verdict: str, score: int | None, note: str, via: str, client: str) -> dict:
        if kind not in KINDS:
            raise ValueError('신고 종류가 올바르지 않습니다')
        if verdict not in VERDICTS:
            raise ValueError('판정 값이 올바르지 않습니다')
        u = normalize(url)  # 잘못된 주소면 ValueError
        now = time.time()
        with self._lock:
            msg = self._limited(client, (client, u, kind), now)
            if msg:
                return {'ok': False, 'message': msg}
            row = {
                'time': datetime.now(timezone.utc).isoformat(timespec='seconds'),
                'url': u, 'domain': registered_domain(host_of(u)),
                'kind': kind, 'verdict': verdict, 'score': score,
                'note': (note or '').strip()[:200], 'via': via if via in ('app', 'web') else 'other',
            }
            self.path.parent.mkdir(parents=True, exist_ok=True)
            with self.path.open('a', encoding='utf-8') as f:
                f.write(json.dumps(row, ensure_ascii=False) + '\n')
        return {'ok': True, 'message': '신고했어요. 검토한 뒤 판정에 반영할게요.'}


def read_reports(path: Path) -> list[dict]:
    if not path.exists():
        return []
    out = []
    for line in path.read_text(encoding='utf-8').splitlines():
        try:
            out.append(json.loads(line))
        except json.JSONDecodeError:
            continue
    return out
