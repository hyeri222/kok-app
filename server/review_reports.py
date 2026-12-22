"""오판 신고 검토 도구 (오탐 개선).

  python review_reports.py                  신고를 도메인별로 묶어 보여 준다(검토 안 한 것 먼저)
  python review_reports.py --all            검토한 것까지 모두
  python review_reports.py --allow 도메인     정상으로 확인 → data/allow_reviewed.txt (다음 판정부터 '안전')
  python review_reports.py --block 도메인     피싱으로 확인 → data/block_reviewed.txt (다음 판정부터 '위험')
  python review_reports.py --undo 도메인      위 두 목록에서 뺀다

반영하려면 검사 서버를 다시 켠다(목록은 켤 때 읽음).
주의: 신고된 주소를 브라우저로 직접 열어 보지 말 것. 도메인 이름·등록일·공식 사이트 여부로 판단한다.
"""
import argparse
import os
import sys
from collections import defaultdict
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from app.lists import DATA_DIR, Lists, _read  # noqa: E402
from app.normalize import registered_domain  # noqa: E402
from app.reports import KINDS, read_reports  # noqa: E402
from app.rules import is_shortener  # noqa: E402

REPORTS = Path(os.getenv('REPORTS_PATH', DATA_DIR / 'reports.jsonl'))  # 서버와 같은 설정
ALLOW = DATA_DIR / 'allow_reviewed.txt'
BLOCK = DATA_DIR / 'block_reviewed.txt'


def defang(url: str) -> str:
    return url.replace('http', 'hxxp', 1).replace('.', '[.]')


def add_line(path: Path, domain: str):
    if domain in _read(path.name):
        print(f'이미 {path.name}에 있습니다: {defang(domain)}')
        return
    with path.open('a', encoding='utf-8') as f:
        f.write(domain + '\n')
    print(f'{path.name}에 넣었습니다: {defang(domain)}  → 검사 서버를 다시 켜면 반영됩니다')


def remove_line(path: Path, domain: str) -> bool:
    if not path.exists():
        return False
    lines = path.read_text(encoding='utf-8').splitlines()
    keep = [l for l in lines if l.strip().lower() != domain]
    if len(keep) == len(lines):
        return False
    path.write_text('\n'.join(keep) + '\n', encoding='utf-8')
    return True


def summary(show_all: bool):
    rows = read_reports(REPORTS)
    if not rows:
        print('아직 들어온 신고가 없습니다.')
        return
    allow, block = _read(ALLOW.name), _read(BLOCK.name)
    by = defaultdict(lambda: {'too_strict': 0, 'too_loose': 0, 'last': '', 'urls': set(), 'verdicts': set()})
    for r in rows:
        d = by[r.get('domain') or '?']
        d[r.get('kind', 'too_strict')] = d.get(r.get('kind', 'too_strict'), 0) + 1
        d['last'] = max(d['last'], r.get('time', ''))
        d['urls'].add(r.get('url', ''))
        d['verdicts'].add(r.get('verdict', '?'))
    items = []
    for dom, d in by.items():
        status = '정상 확인' if dom in allow else '피싱 확인' if dom in block else '검토 전'
        if show_all or status == '검토 전':
            items.append((status != '검토 전', -(d['too_strict'] + d['too_loose']), dom, d, status))
    items.sort()
    print(f'신고 {len(rows)}건 · 도메인 {len(by)}개 (아래는 {"전체" if show_all else "검토 전"} {len(items)}개)\n')
    for _, _, dom, d, status in items:
        print(f'[{status}] {defang(dom)}   {KINDS["too_strict"]} {d["too_strict"]}건 · '
              f'{KINDS["too_loose"]} {d["too_loose"]}건 · KoK 판정 {"/".join(sorted(d["verdicts"]))} · 최근 {d["last"][:16]}')
        for u in sorted(d['urls'])[:3]:
            print(f'      {defang(u)}')
    print('\n정상이면 --allow 도메인, 피싱이면 --block 도메인')


def main():
    ap = argparse.ArgumentParser(description='오판 신고 검토')
    ap.add_argument('--all', action='store_true')
    ap.add_argument('--allow')
    ap.add_argument('--block')
    ap.add_argument('--undo')
    ap.add_argument('--force', action='store_true', help='피싱 목록에 있는 도메인도 정상으로 넣기')
    a = ap.parse_args()

    if a.allow:
        dom = registered_domain(a.allow.strip().lower())
        if is_shortener(dom):
            print('단축 주소 서비스는 정상 목록에 넣지 않습니다(목적지마다 따로 판정해야 함).')
            return
        lists = Lists()
        if dom in lists.black_domains and not a.force:
            print(f'{defang(dom)}는 피싱 목록에 있습니다. 정상 목록에 넣어도 피싱 목록이 우선합니다. (--force로 그래도 기록)')
            return
        remove_line(BLOCK, dom)
        add_line(ALLOW, dom)
    elif a.block:
        dom = registered_domain(a.block.strip().lower())
        remove_line(ALLOW, dom)
        add_line(BLOCK, dom)
    elif a.undo:
        dom = registered_domain(a.undo.strip().lower())
        hit = remove_line(ALLOW, dom) | remove_line(BLOCK, dom)
        print(f'{"뺐습니다" if hit else "목록에 없습니다"}: {defang(dom)}')
    else:
        summary(a.all)


if __name__ == '__main__':
    main()
