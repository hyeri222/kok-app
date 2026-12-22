"""검사 서버 (FastAPI)."""
import os
from pathlib import Path

from fastapi import FastAPI, HTTPException, Request
from fastapi.responses import FileResponse
from fastapi.middleware.cors import CORSMiddleware
from pydantic import BaseModel, Field

from .checker import Checker
from .lists import DATA_DIR
from .reports import KINDS, ReportStore
from .normalize import extract_urls

app = FastAPI(title='스미싱 URL 탐색기 API', version='0.1.0')
app.add_middleware(
    CORSMiddleware,
    allow_origins=[o for o in os.getenv('CORS_ORIGINS', '*').split(',') if o],
    allow_methods=['GET', 'POST'],
    allow_headers=['*'],
)
checker = Checker()
reports = ReportStore(Path(os.getenv('REPORTS_PATH', DATA_DIR / 'reports.jsonl')))


@app.on_event('startup')
async def _warm_domain_lookup():
    # 서버를 켜자마자 들어온 첫 검사에서 도메인 조회가 시간 초과로 빠지지 않게 미리 준비해 둔다
    from .domaininfo import _get_client
    _get_client()
STATIC = Path(__file__).parent / 'static'
DEMO = STATIC / 'demo.html'


@app.get('/', include_in_schema=False)
def demo():
    """웹 데모: 화면 속 휴대폰에서 문자 링크를 눌러 KoK 검사를 체험"""
    return FileResponse(DEMO, headers={'Cache-Control': 'no-cache'})


@app.get('/check', include_in_schema=False)
def check_page():
    """보조 웹: 카카오톡처럼 앱이 가로챌 수 없는 링크를 붙여넣어 검사"""
    return FileResponse(STATIC / 'check.html', headers={'Cache-Control': 'no-cache'})


class CheckIn(BaseModel):
    url: str = Field(..., max_length=2048, description='검사할 링크')


class TextIn(BaseModel):
    text: str = Field(..., max_length=5000, description='문자 전체(보조 웹용)')


@app.get('/health')
def health():
    s = checker.scorer
    return {'ok': True, 'model': s.model_id if s.ready else None, 'model_error': s.error or None,
            'lists': checker.lists.stats()}


@app.post('/api/check')
async def check(body: CheckIn):
    try:
        return await checker.check(body.url)
    except ValueError as e:
        raise HTTPException(400, str(e))


@app.post('/api/check-text')
async def check_text(body: TextIn):
    """문자 전체를 받아 링크마다 검사(원문은 저장하지 않음)."""
    urls = extract_urls(body.text)[:5]
    if not urls:
        raise HTTPException(400, '링크를 찾지 못했습니다')
    results = []
    for u in urls:
        try:
            results.append(await checker.check(u))
        except ValueError:
            continue
    return {'results': results}


class ReportIn(BaseModel):
    url: str = Field(..., max_length=2048, description='판정이 틀렸다고 생각하는 링크')
    kind: str = Field(..., description='too_strict(안전한데 막음) | too_loose(피싱인데 통과)')
    verdict: str = Field(..., max_length=16, description='KoK이 내린 판정')
    score: int | None = Field(None, ge=0, le=100)
    note: str = Field('', max_length=200)
    via: str = Field('other', max_length=8, description='app | web')


@app.post('/api/report')
def report(body: ReportIn, request: Request):
    """오판 신고. 사람이 검토하기 전에는 판정을 바꾸지 않는다(신고 악용 방지)."""
    # 신고 횟수 제한에만 쓰고 저장하지 않는다(터널 뒤라 실제 주소는 CF-Connecting-IP)
    client = request.headers.get('cf-connecting-ip') or (request.client.host if request.client else '?')
    try:
        return reports.add(body.url, body.kind, body.verdict, body.score, body.note, body.via, client)
    except ValueError as e:
        raise HTTPException(400, str(e))


@app.get('/api/report-kinds', include_in_schema=False)
def report_kinds():
    return KINDS
